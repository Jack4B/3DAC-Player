package pl.radiodrive.app.data

import org.json.JSONObject
import pl.radiodrive.app.util.AppHttp
import java.io.ByteArrayOutputStream
import java.net.HttpURLConnection
import java.net.URI
import java.net.URL
import java.net.URLEncoder
import java.text.Normalizer

data class YouTubeLinkMeta(
    val videoId: String?,
    val canonicalUrl: String,
    val title: String,
    val authorName: String,
    val authorUrl: String = "",
    val thumbnailUrl: String = ""
)

/**
 * Recognises YouTube video/channel links (pasted in Podcasts or shared via Android's Share sheet),
 * fetches public metadata via the official YouTube oEmbed endpoint, and helps locate the creator's
 * official audio RSS podcast feed (plus matching episode) without scraping or bypassing YouTube.
 */
object YouTubeLinkResolver {

    private val URL_REGEX = Regex("""https?://[^\s<>"]+""", RegexOption.IGNORE_CASE)
    private val VIDEO_ID_REGEX = Regex("""^[A-Za-z0-9_-]{11}$""")
    private val NON_ALNUM_REGEX = Regex("""[^a-z0-9]+""")
    private val BRACKET_NOISE_REGEX = Regex("""[\[\(][^\]\)]{1,40}[\]\)]""")
    private val STOP_WORDS = setOf(
        "the", "and", "for", "with", "from", "this", "that", "official", "video", "podcast",
        "odcinek", "odc", "czesc", "część", "feat", "live", "full", "hd", "4k", "pl", "eng"
    )

    fun extractFirstUrl(rawText: String): String? {
        val m = URL_REGEX.find(rawText.trim()) ?: return null
        return m.value.trimEnd('.', ',', ';', ')', ']', '>', '!', '?')
    }

    fun isYouTubeUrl(raw: String): Boolean {
        val url = extractFirstUrl(raw) ?: raw.trim()
        val host = runCatching { URI(url).host?.lowercase() }.getOrNull() ?: return false
        return host == "youtu.be" ||
            host == "youtube.com" ||
            host.endsWith(".youtube.com")
    }

    fun extractVideoId(raw: String): String? {
        val url = extractFirstUrl(raw) ?: raw.trim()
        val uri = runCatching { URI(url) }.getOrNull() ?: return null
        val host = uri.host?.lowercase() ?: return null
        val segments = uri.path.orEmpty().split('/').filter { it.isNotBlank() }

        val candidate = when {
            host == "youtu.be" -> segments.firstOrNull()
            host == "youtube.com" || host.endsWith(".youtube.com") -> {
                val first = segments.firstOrNull()?.lowercase()
                when (first) {
                    "watch" -> queryParam(uri.rawQuery, "v")
                    "shorts", "live", "embed", "v" -> segments.getOrNull(1)
                    else -> queryParam(uri.rawQuery, "v")
                }
            }
            else -> null
        }?.trim()

        return candidate?.takeIf { VIDEO_ID_REGEX.matches(it) }
    }

    fun canonicalVideoUrl(raw: String): String {
        val url = extractFirstUrl(raw) ?: raw.trim()
        val videoId = extractVideoId(url)
        return if (videoId != null) "https://www.youtube.com/watch?v=$videoId" else url
    }

    fun parseOEmbedJson(json: String, canonicalUrl: String, videoId: String?): YouTubeLinkMeta? = runCatching {
        val o = JSONObject(json)
        val title = o.optString("title").trim()
        val author = o.optString("author_name").trim()
        if (title.isBlank() && author.isBlank()) return null
        YouTubeLinkMeta(
            videoId = videoId,
            canonicalUrl = canonicalUrl,
            title = title.ifBlank { author },
            authorName = author,
            authorUrl = o.optString("author_url").trim(),
            thumbnailUrl = o.optString("thumbnail_url").trim()
        )
    }.getOrNull()

    /** Public YouTube oEmbed lookup (no API key, no HTML scraping). */
    fun fetchMetadata(rawUrl: String): YouTubeLinkMeta? {
        val canonical = canonicalVideoUrl(rawUrl)
        val videoId = extractVideoId(canonical)
        val encoded = URLEncoder.encode(canonical, "UTF-8")
        val endpoint = "https://www.youtube.com/oembed?url=$encoded&format=json"
        val conn = (URL(endpoint).openConnection() as HttpURLConnection).apply {
            connectTimeout = 8_000
            readTimeout = 10_000
            setRequestProperty("User-Agent", AppHttp.USER_AGENT)
            setRequestProperty("Accept", "application/json")
        }
        return try {
            if (conn.responseCode != 200) return fallbackMetaFromChannelUrl(canonical, videoId)
            val body = conn.inputStream.use { input ->
                val out = ByteArrayOutputStream()
                val buf = ByteArray(8 * 1024)
                while (true) {
                    val n = input.read(buf)
                    if (n < 0) break
                    out.write(buf, 0, n)
                    if (out.size() > 256 * 1024) return null
                }
                out.toString("UTF-8")
            }
            parseOEmbedJson(body, canonical, videoId) ?: fallbackMetaFromChannelUrl(canonical, videoId)
        } finally {
            conn.disconnect()
        }
    }

    /** Handles direct channel handle URLs like `https://www.youtube.com/@NaukowyBelkot` where oEmbed returns 400. */
    internal fun fallbackMetaFromChannelUrl(canonicalUrl: String, videoId: String?): YouTubeLinkMeta? {
        val uri = runCatching { URI(canonicalUrl) }.getOrNull() ?: return null
        val first = uri.path.orEmpty().split('/').firstOrNull { it.isNotBlank() } ?: return null
        if (!first.startsWith("@") || first.length < 3) return null
        val handle = first.removePrefix("@").replace('_', ' ').replace('-', ' ').trim()
        if (handle.length < 2) return null
        return YouTubeLinkMeta(
            videoId = videoId,
            canonicalUrl = canonicalUrl,
            title = handle,
            authorName = handle,
            authorUrl = canonicalUrl
        )
    }

    /** Ordered list of search queries to find the creator's official audio podcast in Apple Podcasts. */
    fun buildPodcastSearchQueries(meta: YouTubeLinkMeta): List<String> {
        val queries = linkedSetOf<String>()
        val authorClean = meta.authorName.trim()
        if (authorClean.length >= 2) {
            queries.add(authorClean)
            // Also try without trailing "TV" / "Official" / "PL"
            val strippedAuthor = authorClean
                .replace(Regex("""\s+(official|tv|pl|channel|podcast)$""", RegexOption.IGNORE_CASE), "")
                .trim()
            if (strippedAuthor.length >= 3) queries.add(strippedAuthor)
        }
        val titleCore = BRACKET_NOISE_REGEX.replace(meta.title, " ")
            .substringBefore('|')
            .substringBefore(" - ")
            .replace(Regex("""#\d+"""), " ")
            .replace(Regex("""\s+"""), " ")
            .trim()
        if (titleCore.length >= 4 && !titleCore.equals(authorClean, ignoreCase = true)) {
            queries.add(titleCore.take(64))
        }
        return queries.toList()
    }

    /** Matches a YouTube video title to the closest episode inside an opened podcast feed, or -1 if none fits. */
    fun findMatchingEpisodeIndex(episodes: List<PodcastEpisode>, videoTitle: String): Int {
        val videoTokens = significantTokens(videoTitle)
        if (videoTokens.size < 2 || episodes.isEmpty()) return -1
        var bestIdx = -1
        var bestScore = 0.0
        episodes.forEachIndexed { idx, ep ->
            val epTokens = significantTokens(ep.title)
            if (epTokens.isEmpty()) return@forEachIndexed
            val shared = videoTokens.intersect(epTokens).size
            if (shared < 2) return@forEachIndexed
            val score = shared.toDouble() / minOf(videoTokens.size, epTokens.size).coerceAtLeast(1)
            if (score > bestScore) {
                bestScore = score
                bestIdx = idx
            }
        }
        return if (bestScore >= 0.5) bestIdx else -1
    }

    private fun significantTokens(raw: String): Set<String> {
        val norm = Normalizer.normalize(raw.lowercase(), Normalizer.Form.NFD)
            .replace(Regex("\\p{InCombiningDiacriticalMarks}+"), "")
            .replace('ł', 'l')
        return NON_ALNUM_REGEX.split(norm)
            .asSequence()
            .filter { it.length >= 3 && it !in STOP_WORDS }
            .toSet()
    }

    private fun queryParam(rawQuery: String?, key: String): String? {
        if (rawQuery.isNullOrBlank()) return null
        return rawQuery.split('&').firstNotNullOfOrNull { pair ->
            val eq = pair.indexOf('=')
            if (eq <= 0) null
            else if (pair.substring(0, eq).equals(key, ignoreCase = true)) {
                pair.substring(eq + 1)
            } else null
        }
    }
}
