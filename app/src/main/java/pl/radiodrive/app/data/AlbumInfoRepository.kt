package pl.radiodrive.app.data

import android.content.Context
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject
import pl.radiodrive.app.model.OfflineGroup
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import java.security.MessageDigest

data class AlbumRichInfo(
    val title: String,
    val artist: String,
    val releaseYear: String = "",
    val genre: String = "",
    val labelOrCopyright: String = "",
    val summary: String = "",
    val wikiSourceLabel: String = "",
    val formatsSummary: String = "",
    val totalDurationMs: Long = 0L,
    val folderSummary: String = ""
)

/**
 * Fetches & caches rich album/artist metadata (release year, genre, label via iTunes +
 * Polish/English Wikipedia editorial summary) with zero API keys, layered on top of
 * immediate local file stats (total duration, formats, folder path).
 */
class AlbumInfoRepository(context: Context) {

    private val cacheDir = File(context.cacheDir, "album_info_cache").apply { mkdirs() }
    private val memoryCache = LinkedHashMap<String, AlbumRichInfo>(40, 0.75f, true)

    fun buildLocalInfo(group: OfflineGroup): AlbumRichInfo {
        val artists = group.tracks
            .map { it.artist.trim() }
            .filter { it.isNotBlank() && !it.equals("Nieznany wykonawca", ignoreCase = true) }
            .distinct()
        val artistLabel = when {
            artists.isEmpty() -> "Nieznany wykonawca"
            artists.size == 1 -> artists.first()
            else -> artists.take(2).joinToString(", ") + if (artists.size > 2) " i inni" else ""
        }
        val formats = group.tracks
            .mapNotNull { t ->
                val ext = t.fileName.substringAfterLast('.', "").uppercase()
                ext.takeIf { it.length in 2..5 }
            }
            .distinct()
            .joinToString(" / ")
        val folders = group.tracks.map { it.folderName }.filter { it.isNotBlank() }.distinct().joinToString(", ")
        val totalDuration = group.tracks.sumOf { it.durationMs.coerceAtLeast(0L) }

        return AlbumRichInfo(
            title = group.title,
            artist = artistLabel,
            formatsSummary = formats,
            totalDurationMs = totalDuration,
            folderSummary = folders
        )
    }

    suspend fun fetchEnrichedInfo(group: OfflineGroup): AlbumRichInfo = withContext(Dispatchers.IO) {
        val local = buildLocalInfo(group)
        val isArtistView = group.id.startsWith("artist:")
        val key = cacheKey(local.artist, local.title)

        synchronized(memoryCache) {
            memoryCache[key]?.let { cached ->
                return@withContext cached.copy(
                    formatsSummary = local.formatsSummary,
                    totalDurationMs = local.totalDurationMs,
                    folderSummary = local.folderSummary
                )
            }
        }

        val cacheFile = File(cacheDir, "$key.json")
        if (cacheFile.exists()) {
            parseCache(cacheFile, local)?.let { cached ->
                synchronized(memoryCache) { memoryCache[key] = cached }
                return@withContext cached
            }
        }

        var year = ""
        var genre = ""
        var copyright = ""

        if (!isArtistView) {
            val itunes = fetchItunesAlbumMeta(local.artist, local.title)
            if (itunes != null) {
                year = itunes.first
                genre = itunes.second
                copyright = itunes.third
            }
        }

        val wikiPair = fetchWikipediaSummary(
            primaryQuery = if (isArtistView) local.title else "${local.title} ${local.artist}",
            fallbackQuery = local.title,
            artistFallback = local.artist
        )

        val enriched = local.copy(
            releaseYear = year,
            genre = genre,
            labelOrCopyright = copyright,
            summary = wikiPair?.first.orEmpty(),
            wikiSourceLabel = wikiPair?.second.orEmpty()
        )

        if (enriched.releaseYear.isNotBlank() || enriched.genre.isNotBlank() || enriched.summary.isNotBlank()) {
            writeCache(cacheFile, enriched)
            synchronized(memoryCache) { memoryCache[key] = enriched }
        }
        enriched
    }

    private fun fetchItunesAlbumMeta(artist: String, album: String): Triple<String, String, String>? = runCatching {
        val term = if (artist.equals("Nieznany wykonawca", ignoreCase = true) || artist.contains("Różni")) {
            album
        } else "$artist $album"
        val url = "https://itunes.apple.com/search?term=${encode(term)}&entity=album&limit=5"
        val body = httpGet(url) ?: return null
        val results = JSONObject(body).optJSONArray("results") ?: return null
        if (results.length() == 0) return null

        val targetLower = album.lowercase()
        var bestObj = results.optJSONObject(0)
        for (i in 0 until results.length()) {
            val obj = results.optJSONObject(i) ?: continue
            val colName = obj.optString("collectionName", "").lowercase()
            if (colName == targetLower || colName.contains(targetLower)) {
                bestObj = obj
                break
            }
        }
        val obj = bestObj ?: return null
        val releaseDate = obj.optString("releaseDate", "").take(4)
        val genre = obj.optString("primaryGenreName", "")
        val copyright = obj.optString("copyright", "")
        Triple(releaseDate, genre, copyright)
    }.getOrNull()

    private fun fetchWikipediaSummary(
        primaryQuery: String,
        fallbackQuery: String,
        artistFallback: String
    ): Pair<String, String>? {
        val langs = listOf("pl" to "Wikipedia PL", "en" to "Wikipedia EN")
        val queries = listOf(primaryQuery, fallbackQuery, artistFallback)
            .map { it.trim() }
            .filter { it.length >= 2 && !it.equals("Nieznany wykonawca", ignoreCase = true) }
            .distinct()

        for ((lang, label) in langs) {
            for (q in queries) {
                val extract = queryWikiSearchAndSummary(lang, q)
                if (!extract.isNullOrBlank() && extract.length >= 60) {
                    return extract to label
                }
            }
        }
        return null
    }

    private fun queryWikiSearchAndSummary(lang: String, query: String): String? = runCatching {
        val searchUrl = "https://$lang.wikipedia.org/w/api.php?action=opensearch&search=${encode(query)}&limit=3&namespace=0&format=json"
        val searchBody = httpGet(searchUrl) ?: return null
        val arr = org.json.JSONArray(searchBody)
        val titles = arr.optJSONArray(1) ?: return null
        if (titles.length() == 0) return null
        val pageTitle = titles.optString(0, "").trim()
        if (pageTitle.isBlank()) return null

        val encodedTitle = URLEncoder.encode(pageTitle.replace(' ', '_'), "UTF-8").replace("+", "%20")
        val summaryUrl = "https://$lang.wikipedia.org/api/rest_v1/page/summary/$encodedTitle"
        val summaryBody = httpGet(summaryUrl) ?: return null
        val obj = JSONObject(summaryBody)
        if (obj.optString("type") == "disambiguation") return null
        obj.optString("extract", "").trim().takeIf { it.isNotBlank() }
    }.getOrNull()

    private fun writeCache(file: File, info: AlbumRichInfo) {
        runCatching {
            val obj = JSONObject().apply {
                put("year", info.releaseYear)
                put("genre", info.genre)
                put("copyright", info.labelOrCopyright)
                put("summary", info.summary)
                put("wikiSource", info.wikiSourceLabel)
            }
            file.writeText(obj.toString())
        }
    }

    private fun parseCache(file: File, local: AlbumRichInfo): AlbumRichInfo? = runCatching {
        val obj = JSONObject(file.readText())
        local.copy(
            releaseYear = obj.optString("year", ""),
            genre = obj.optString("genre", ""),
            labelOrCopyright = obj.optString("copyright", ""),
            summary = obj.optString("summary", ""),
            wikiSourceLabel = obj.optString("wikiSource", "")
        )
    }.getOrNull()

    private fun httpGet(urlStr: String): String? {
        val conn = (URL(urlStr).openConnection() as HttpURLConnection).apply {
            connectTimeout = 5_000
            readTimeout = 6_000
            requestMethod = "GET"
            setRequestProperty("User-Agent", "RadioDrive357/1.0 (Android Audio Player)")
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
