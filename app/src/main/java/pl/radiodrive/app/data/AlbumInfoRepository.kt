package pl.radiodrive.app.data

import android.content.Context
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import java.security.MessageDigest
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import pl.radiodrive.app.model.OfflineGroup
import pl.radiodrive.app.util.AppHttp
import pl.radiodrive.app.util.quietly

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
            artists.size == 2 -> artists.joinToString(", ")
            else -> "Różni wykonawcy (${artists.size})"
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
        val isCompilation = local.artist.startsWith("Różni wykonawcy") ||
            group.tracks.map { it.artist.trim().lowercase() }.filter { it.isNotBlank() }.distinct().size >= 3
        val key = cacheKey(if (isCompilation) "various" else local.artist, local.title)

        synchronized(memoryCache) {
            memoryCache[key]?.let { cached ->
                return@withContext cached.copy(
                    formatsSummary = local.formatsSummary,
                    totalDurationMs = local.totalDurationMs,
                    folderSummary = local.folderSummary
                )
            }
        }

        val cacheFile = File(cacheDir, "v3_$key.json")
        if (cacheFile.exists()) {
            parseCache(cacheFile, local)?.let { cached ->
                synchronized(memoryCache) { memoryCache[key] = cached }
                return@withContext cached
            }
        }

        var year = ""
        var genre = ""
        var copyright = ""

        if (!isArtistView && !ArtworkCacheManager.isGenericOrBareYearAlbumName(local.title)) {
            val itunes = fetchItunesAlbumMeta(if (isCompilation) "" else local.artist, local.title)
            if (itunes != null) {
                year = itunes.first
                genre = itunes.second
                copyright = itunes.third
            }
        }

        val wikiPair = if (ArtworkCacheManager.isGenericOrBareYearAlbumName(local.title)) {
            null
        } else {
            fetchWikipediaSummary(
                expectedTitle = local.title,
                expectedArtist = if (isCompilation) "" else local.artist,
                isArtistView = isArtistView
            )
        }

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
        val term = if (artist.isBlank() || artist.equals("Nieznany wykonawca", ignoreCase = true) || artist.contains("Różni")) {
            album
        } else "$artist $album"
        val url = "https://itunes.apple.com/search?term=${encode(term)}&entity=album&limit=6"
        val body = httpGet(url) ?: return null
        val results = JSONObject(body).optJSONArray("results") ?: return null
        if (results.length() == 0) return null

        var bestObj: JSONObject? = null
        for (i in 0 until results.length()) {
            val obj = results.optJSONObject(i) ?: continue
            val colName = obj.optString("collectionName", "")
            if (ArtworkCacheManager.isRelevantAlbumMatch(album, colName)) {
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
        expectedTitle: String,
        expectedArtist: String,
        isArtistView: Boolean
    ): Pair<String, String>? {
        val langs = if (looksLikePolishTitle(expectedTitle)) {
            // Never fall back to English Wikipedia for Polish compilation/album titles
            // (avoids English hallucinated matches like George Michael's "25 Live"!)
            listOf("pl" to "Wikipedia PL")
        } else {
            listOf("pl" to "Wikipedia PL", "en" to "Wikipedia EN")
        }
        val cleanArtist = expectedArtist
            .takeIf { it.isNotBlank() && !it.equals("Nieznany wykonawca", ignoreCase = true) && !it.startsWith("Różni wykonawcy") }
            .orEmpty()
        val queries = buildList {
            if (isArtistView) {
                add(expectedTitle)
            } else {
                if (cleanArtist.isNotBlank()) add("$expectedTitle $cleanArtist")
                add("$expectedTitle album")
                add(expectedTitle)
            }
        }.map { it.trim() }.filter { it.length >= 3 }.distinct()

        for ((lang, label) in langs) {
            for (q in queries) {
                val extract = queryWikiSearchAndSummary(lang, q, expectedTitle, isArtistView)
                if (!extract.isNullOrBlank() && extract.length >= 60) {
                    return extract to label
                }
            }
        }
        return null
    }

    private fun queryWikiSearchAndSummary(
        lang: String,
        query: String,
        expectedTitle: String,
        isArtistView: Boolean
    ): String? = runCatching {
        val searchUrl = "https://$lang.wikipedia.org/w/api.php?action=opensearch&search=${encode(query)}&limit=5&namespace=0&format=json"
        val searchBody = httpGet(searchUrl) ?: return null
        val arr = JSONArray(searchBody)
        val titles = arr.optJSONArray(1) ?: return null
        if (titles.length() == 0) return null

        for (i in 0 until titles.length()) {
            val pageTitle = titles.optString(i, "").trim()
            if (pageTitle.isBlank()) continue
            if (!isRelevantWikiTitle(expectedTitle, pageTitle)) continue

            val encodedTitle = URLEncoder.encode(pageTitle.replace(' ', '_'), "UTF-8").replace("+", "%20")
            val summaryUrl = "https://$lang.wikipedia.org/api/rest_v1/page/summary/$encodedTitle"
            val summaryBody = httpGet(summaryUrl) ?: continue
            val obj = JSONObject(summaryBody)
            if (obj.optString("type") == "disambiguation") continue
            val extract = obj.optString("extract", "").trim()
            val description = obj.optString("description", "").trim()
            if (extract.length >= 60 && isRelevantMusicWikiArticle(expectedTitle, pageTitle, "$description $extract", isArtistView)) {
                return extract
            }
        }
        null
    }.getOrNull()

    companion object {
        private val POLISH_TITLE_HINTS = setOf(
            "lat", "lata", "lista", "listy", "przebojow", "przeboje", "trojki", "trojka",
            "programu", "polskie", "polska", "polski", "piosenki", "piosenka", "skladanka",
            "muzyka", "plyta", "plyty", "najwieksze", "najlepsze", "zlote", "utwory"
        )

        internal fun looksLikePolishTitle(title: String): Boolean {
            if (title.any { it in "ąćęłńóśźżĄĆĘŁŃÓŚŹŻ" }) return true
            val tokens = title.lowercase().split(Regex("[^a-z0-9]+")).filter { it.length >= 3 }
            return tokens.any { it in POLISH_TITLE_HINTS }
        }

        private val MUSIC_TOPIC_KEYWORDS = listOf(
            "album", "płyt", "plyt", "muzy", "zespół", "zespol", "piosenk", "utwor",
            "składank", "skladank", "przeboj", "lista przeboj", "trójk", "trojk",
            "wykonawc", "wokal", "piosenkar", "kompozyt", "gitar", "singiel", "single",
            "wytwórn", "wytworn", "dyskografi", "koncert", "band", "singer", "musician",
            "rock", "pop", "jazz", "metal", "hip-hop", "rap", "blues", "folk", "electronic",
            "record", "compilation", "soundtrack", "discography", "studio", "track", "song",
            "radio", "audycj"
        )

        internal fun isRelevantWikiTitle(expectedTitle: String, pageTitle: String): Boolean {
            return ArtworkCacheManager.isRelevantAlbumMatch(expectedTitle, pageTitle)
        }

        /**
         * Strict guard ensuring Wikipedia editorial summaries are genuinely about the requested
         * music album / compilation / artist (never unrelated historical biographies like Max Skladanowsky!).
         */
        internal fun isRelevantMusicWikiArticle(
            expectedTitle: String,
            pageTitle: String,
            descriptionAndExtract: String,
            isArtistView: Boolean
        ): Boolean {
            if (!isRelevantWikiTitle(expectedTitle, pageTitle)) return false
            val lowerText = descriptionAndExtract.lowercase()
            val hasMusicTopic = MUSIC_TOPIC_KEYWORDS.any { lowerText.contains(it) }
            if (!hasMusicTopic) return false
            if (!isArtistView && lowerText.contains("wynalazc") && !lowerText.contains("album") && !lowerText.contains("muzy")) {
                return false
            }
            return true
        }
    }

    private fun writeCache(file: File, info: AlbumRichInfo) {
        quietly {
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
