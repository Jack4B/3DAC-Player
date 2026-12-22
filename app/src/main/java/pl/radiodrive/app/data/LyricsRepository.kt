package pl.radiodrive.app.data

import android.content.Context
import android.provider.DocumentsContract
import androidx.core.net.toUri
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import java.security.MessageDigest
import kotlin.math.abs
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import pl.radiodrive.app.util.AppHttp
import pl.radiodrive.app.util.quietly

data class LyricsResult(
    val trackTitle: String,
    val artistName: String,
    val albumName: String = "",
    val syncedLines: List<LyricLine> = emptyList(),
    val plainLyrics: String = "",
    val isInstrumental: Boolean = false,
    val sourceLabel: String = ""
) {
    val hasSynced: Boolean get() = syncedLines.isNotEmpty()
    val hasAnyLyrics: Boolean get() = syncedLines.isNotEmpty() || plainLyrics.isNotBlank() || isInstrumental
}

/**
 * Zero-API-key Lyrics repository powered by open LRCLIB (synced LRC + plain lyrics)
 * with local disk caching for instant offline re-opening.
 */
class LyricsRepository(context: Context) {

    private val appContext = context.applicationContext

    private val cacheDir = File(context.cacheDir, "lyrics_cache").apply { mkdirs() }
    private val memoryCache = LinkedHashMap<String, LyricsResult>(64, 0.75f, true)

    suspend fun fetchLyrics(
        rawTitle: String,
        rawArtist: String = "",
        albumName: String = "",
        durationMs: Long = 0L,
        localTrackUri: String? = null
    ): LyricsResult? = withContext(Dispatchers.IO) {
        val (artist, title) = LrcParser.parseArtistAndTitle(rawTitle, rawArtist)

        // 0. A sidecar "<track>.lrc" next to the audio file always wins (offline, user-curated)
        if (!localTrackUri.isNullOrBlank()) {
            readSidecarLrc(localTrackUri, title.ifBlank { rawTitle }, artist, albumName)?.let { return@withContext it }
        }
        if (title.isBlank()) return@withContext null

        val key = cacheKey(artist, title)
        synchronized(memoryCache) {
            memoryCache[key]?.let { return@withContext it }
        }

        // 1. Check disk cache
        val cacheFile = File(cacheDir, "$key.json")
        if (cacheFile.exists()) {
            parseCachedJson(cacheFile)?.let { cached ->
                synchronized(memoryCache) { memoryCache[key] = cached }
                return@withContext cached
            }
        }

        // 2. Try exact LRCLIB /api/get when artist & title are known
        val fetched = if (artist.isNotBlank()) {
            queryLrcLibExact(artist, title, albumName, durationMs)
                ?: queryLrcLibSearch("$artist $title", durationMs)
        } else {
            queryLrcLibSearch(title, durationMs)
        }

        if (fetched != null && fetched.hasAnyLyrics) {
            writeCache(cacheFile, fetched)
            synchronized(memoryCache) {
                if (memoryCache.size > 60) {
                    val firstKey = memoryCache.keys.firstOrNull()
                    if (firstKey != null) memoryCache.remove(firstKey)
                }
                memoryCache[key] = fetched
            }
        }
        fetched
    }

    /**
     * Looks for "Song.lrc" / "Song.LRC" beside "Song.flac" inside the same SAF tree. Works for
     * path-based document IDs (internal storage & SD cards via ExternalStorageProvider), which is
     * where local music folders live; opaque-ID providers simply return null.
     */
    private fun readSidecarLrc(trackUri: String, title: String, artist: String, album: String): LyricsResult? = runCatching {
        val uri = trackUri.toUri()
        if (!DocumentsContract.isDocumentUri(appContext, uri)) return null
        val docId = DocumentsContract.getDocumentId(uri)
        val treeId = runCatching { DocumentsContract.getTreeDocumentId(uri) }.getOrNull() ?: return null
        val base = LrcSidecar.siblingBaseId(docId) ?: return null
        val treeUri = DocumentsContract.buildTreeDocumentUri(uri.authority, treeId)
        for (candidateId in listOf("$base.lrc", "$base.LRC")) {
            val candidate = DocumentsContract.buildDocumentUriUsingTree(treeUri, candidateId)
            val raw = runCatching {
                appContext.contentResolver.openInputStream(candidate)?.use { it.readBytes() }
            }.getOrNull() ?: continue
            return LrcSidecar.toResult(LrcSidecar.decode(raw), title, artist, album)
        }
        null
    }.getOrNull()

    private fun queryLrcLibExact(
        artist: String,
        title: String,
        album: String,
        durationMs: Long
    ): LyricsResult? = runCatching {
        val params = buildList {
            add("artist_name=${encode(artist)}")
            add("track_name=${encode(title)}")
            if (album.isNotBlank()) add("album_name=${encode(album)}")
            if (durationMs >= 10_000L) add("duration=${durationMs / 1000L}")
        }.joinToString("&")
        val body = httpGet("https://lrclib.net/api/get?$params") ?: return null
        parseLrcLibObject(JSONObject(body))
    }.getOrNull()

    private fun queryLrcLibSearch(query: String, durationMs: Long): LyricsResult? = runCatching {
        val body = httpGet("https://lrclib.net/api/search?q=${encode(query)}") ?: return null
        val arr = JSONArray(body)
        if (arr.length() == 0) return null

        val targetSec = if (durationMs >= 10_000L) (durationMs / 1000L).toDouble() else -1.0
        var best: LyricsResult? = null
        var bestScore = Int.MIN_VALUE

        for (i in 0 until minOf(arr.length(), 10)) {
            val obj = arr.optJSONObject(i) ?: continue
            val candidate = parseLrcLibObject(obj) ?: continue
            if (!candidate.hasAnyLyrics) continue

            var score = 0
            if (candidate.hasSynced) score += 100
            if (candidate.plainLyrics.isNotBlank()) score += 30
            if (targetSec > 0) {
                val candDur = obj.optDouble("duration", -1.0)
                if (candDur > 0) {
                    val diff = abs(candDur - targetSec)
                    if (diff <= 3.0) score += 60
                    else if (diff <= 8.0) score += 25
                    else score -= 20
                }
            }
            if (score > bestScore) {
                bestScore = score
                best = candidate
            }
        }
        best
    }.getOrNull()

    private fun parseLrcLibObject(obj: JSONObject): LyricsResult? {
        val track = obj.optString("trackName", "").trim()
        val artist = obj.optString("artistName", "").trim()
        val album = obj.optString("albumName", "").trim()
        val instrumental = obj.optBoolean("instrumental", false)
        val syncedRaw = obj.optString("syncedLyrics", "").takeUnless { it == "null" }.orEmpty()
        val plainRaw = obj.optString("plainLyrics", "").takeUnless { it == "null" }.orEmpty().trim()
        val syncedLines = LrcParser.parseLrc(syncedRaw)

        if (!instrumental && syncedLines.isEmpty() && plainRaw.isBlank()) return null

        val source = when {
            syncedLines.isNotEmpty() -> "LRCLIB · Tekst zsynchronizowany (LRC)"
            instrumental -> "LRCLIB · Utwór instrumentalny"
            else -> "LRCLIB · Tekst utworu"
        }
        return LyricsResult(
            trackTitle = track,
            artistName = artist,
            albumName = album,
            syncedLines = syncedLines,
            plainLyrics = plainRaw,
            isInstrumental = instrumental,
            sourceLabel = source
        )
    }

    private fun writeCache(file: File, result: LyricsResult) {
        quietly {
            val obj = JSONObject().apply {
                put("trackTitle", result.trackTitle)
                put("artistName", result.artistName)
                put("albumName", result.albumName)
                put("plainLyrics", result.plainLyrics)
                put("isInstrumental", result.isInstrumental)
                put("sourceLabel", result.sourceLabel)
                val syncedArr = JSONArray()
                result.syncedLines.forEach { line ->
                    val item = JSONObject().put("t", line.timeMs).put("s", line.text)
                    if (line.words.isNotEmpty()) item.put("w", JSONArray(line.words.flatMap { listOf(it.timeMs, it.start.toLong()) }))
                    syncedArr.put(item)
                }
                put("synced", syncedArr)
            }
            file.writeText(obj.toString())
        }
    }

    private fun parseCachedJson(file: File): LyricsResult? = runCatching {
        val obj = JSONObject(file.readText())
        val syncedArr = obj.optJSONArray("synced") ?: JSONArray()
        val lines = buildList {
            for (i in 0 until syncedArr.length()) {
                val item = syncedArr.optJSONObject(i) ?: continue
                val w = item.optJSONArray("w")
                val words = (0 until (w?.length() ?: 0) / 2).map { LyricWord(w!!.optLong(it * 2), w.optInt(it * 2 + 1)) }
                add(LyricLine(item.optLong("t", 0L), item.optString("s", ""), words))
            }
        }
        LyricsResult(
            trackTitle = obj.optString("trackTitle", ""),
            artistName = obj.optString("artistName", ""),
            albumName = obj.optString("albumName", ""),
            syncedLines = lines,
            plainLyrics = obj.optString("plainLyrics", ""),
            isInstrumental = obj.optBoolean("isInstrumental", false),
            sourceLabel = obj.optString("sourceLabel", "Pamięć offline")
        )
    }.getOrNull()

    private fun httpGet(urlStr: String): String? {
        val conn = (URL(urlStr).openConnection() as HttpURLConnection).apply {
            connectTimeout = 6_000
            readTimeout = 7_000
            requestMethod = "GET"
            setRequestProperty("User-Agent", AppHttp.USER_AGENT)
            setRequestProperty("Accept", "application/json")
        }
        return try {
            if (conn.responseCode in 200..299) {
                conn.inputStream.bufferedReader().use { it.readText() }
            } else null
        } finally {
            conn.disconnect()
        }
    }

    private fun encode(s: String): String = URLEncoder.encode(s, "UTF-8")

    private fun cacheKey(artist: String, title: String): String {
        val md = MessageDigest.getInstance("SHA-256")
        val bytes = md.digest("${artist.lowercase()}|${title.lowercase()}".toByteArray())
        return bytes.take(12).joinToString("") { "%02x".format(it) }
    }
}
