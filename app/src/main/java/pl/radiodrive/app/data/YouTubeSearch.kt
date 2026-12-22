package pl.radiodrive.app.data

import java.io.ByteArrayOutputStream
import java.io.IOException
import java.io.InputStream
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import java.time.Instant
import java.util.Locale
import org.json.JSONArray
import org.json.JSONObject
import pl.radiodrive.app.util.AppHttp

/** A channel found by a YouTube search. */
data class YouTubeChannelHit(
    val channelId: String,
    val title: String,
    val thumbnailUrl: String = "",
    /** "1,2 mln subskrybentów", "@kanalzero" or empty. */
    val detail: String = ""
) {
    fun toSubscription() = PodcastSubscription(
        feedUrl = YouTubeChannels.feedUrlFor(channelId),
        title = title,
        author = "YouTube",
        imageUrl = thumbnailUrl
    )
}

/** A video found by a YouTube search. */
data class YouTubeVideoHit(
    val videoId: String,
    val title: String,
    val channelId: String = "",
    val channelTitle: String = "",
    val thumbnailUrl: String = "",
    /** -1 when unknown (live). */
    val durationSec: Long = -1,
    /** Shown as is: "3 dni temu" from the page or a formatted date from the API. */
    val published: String = "",
    val publishedMs: Long = 0L,
    val live: Boolean = false,
    val upcoming: Boolean = false,
    /** Start of an announced stream or premiere, when the page says. */
    val startsAtMs: Long = 0L
) {
    /** The video as a one-episode "podcast" of its channel: plays, queues and keeps that channel's settings. */
    fun toFeed(): PodcastFeed {
        val sub = PodcastSubscription(
            feedUrl = if (channelId.isNotBlank()) YouTubeChannels.feedUrlFor(channelId) else YouTubeChannels.watchUrl(videoId),
            title = channelTitle.ifBlank { "YouTube" },
            author = "YouTube",
            imageUrl = thumbnailUrl
        )
        val ep = PodcastEpisode(
            guid = videoId,
            title = title,
            audioUrl = YouTubeChannels.audioUrlFor(videoId),
            pubDateMs = publishedMs,
            durationMs = if (durationSec > 0) durationSec * 1000 else 0L,
            imageUrl = thumbnailUrl,
            scheduledMs = if (upcoming) startsAtMs.takeIf { it > 0L } ?: PodcastEpisode.UPCOMING_UNKNOWN else 0L
        )
        return PodcastFeed(sub, listOf(ep))
    }
}

data class YouTubeSearchResults(
    val channels: List<YouTubeChannelHit> = emptyList(),
    val videos: List<YouTubeVideoHit> = emptyList(),
    /** "api" or "strona". */
    val source: String = ""
) {
    val isEmpty: Boolean get() = channels.isEmpty() && videos.isEmpty()
}

/**
 * Finds YouTube videos and channels by words. With an API key (Settings → Podcasty i YouTube, or
 * built in) it asks the official YouTube Data API; without one, or when the day's quota is used
 * up, it reads YouTube's public results page, like a browser would. Nothing is downloaded but
 * titles, names and thumbnails.
 */
object YouTubeSearch {
    private const val API = "https://www.googleapis.com/youtube/v3/"
    private const val DESKTOP_UA = "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/131.0.0.0 Safari/537.36"
    /** The app's identity for an API key restricted to Android apps. */
    private const val PACKAGE = "pl.radiodrive.app"
    private const val CERT_SHA1 = "486B27066AC51ADEB13EE806C807C3CCCB6EB4AD"

    class QuotaExceeded : Exception("limit API YouTube na dziś wyczerpany")

    /** API first when a key is set, the results page otherwise or when the API fails. */
    fun search(query: String, apiKey: String, log: (String) -> Unit = {}): YouTubeSearchResults {
        val q = query.trim()
        if (q.length < 2) return YouTubeSearchResults()
        if (apiKey.isNotBlank()) {
            try {
                return searchApi(q, apiKey)
            } catch (e: Exception) {
                log("wyszukiwanie przez API nie powiodło się (${e.message}), używam strony wyników")
            }
        }
        val html = fetchResultsPage(q) ?: return YouTubeSearchResults(source = "strona")
        return parseResultsPage(html)
    }

    // ------------------------------------------------------------------ official API

    private fun searchApi(q: String, key: String): YouTubeSearchResults {
        val enc = URLEncoder.encode(q, "UTF-8")
        val search = apiGet("search?part=snippet&type=video,channel&maxResults=25&regionCode=PL&relevanceLanguage=pl&q=$enc&key=$key")
        val items = search.optJSONArray("items") ?: JSONArray()
        val channels = mutableListOf<YouTubeChannelHit>()
        val videos = mutableListOf<YouTubeVideoHit>()
        for (i in 0 until items.length()) {
            val it = items.optJSONObject(i) ?: continue
            val id = it.optJSONObject("id") ?: continue
            val sn = it.optJSONObject("snippet") ?: continue
            val thumb = bestThumb(sn.optJSONObject("thumbnails"))
            when (id.optString("kind")) {
                "youtube#channel" -> channels += YouTubeChannelHit(id.optString("channelId"), unescape(sn.optString("title")), thumb)
                "youtube#video" -> {
                    val published = sn.optString("publishedAt")
                    val ms = runCatching { Instant.parse(published).toEpochMilli() }.getOrDefault(0L)
                    val state = sn.optString("liveBroadcastContent")
                    videos += YouTubeVideoHit(
                        videoId = id.optString("videoId"),
                        title = unescape(sn.optString("title")),
                        channelId = sn.optString("channelId"),
                        channelTitle = unescape(sn.optString("channelTitle")),
                        thumbnailUrl = thumb,
                        publishedMs = ms,
                        live = state == "live",
                        upcoming = state == "upcoming"
                    )
                }
            }
        }
        // Lengths of the videos and audiences of the channels: one unit each, against 100 for the search.
        val withLengths = if (videos.isEmpty()) videos else runCatching {
            val ids = videos.joinToString(",") { it.videoId }
            val details = apiGet("videos?part=contentDetails&id=$ids&key=$key").optJSONArray("items") ?: JSONArray()
            val byId = (0 until details.length()).mapNotNull { details.optJSONObject(it) }
                .associate { it.optString("id") to parseIsoDuration(it.optJSONObject("contentDetails")?.optString("duration").orEmpty()) }
            videos.map { v -> byId[v.videoId]?.takeIf { it > 0 }?.let { v.copy(durationSec = it) } ?: v }
        }.getOrDefault(videos)
        val withAudience = if (channels.isEmpty()) channels else runCatching {
            val ids = channels.joinToString(",") { it.channelId }
            val details = apiGet("channels?part=statistics&id=$ids&key=$key").optJSONArray("items") ?: JSONArray()
            val byId = (0 until details.length()).mapNotNull { details.optJSONObject(it) }
                .associate { it.optString("id") to it.optJSONObject("statistics")?.optLong("subscriberCount", -1L) }
            channels.map { c -> byId[c.channelId]?.takeIf { it >= 0 }?.let { c.copy(detail = formatSubscribers(it)) } ?: c }
        }.getOrDefault(channels)
        return YouTubeSearchResults(withAudience, withLengths.filter { it.videoId.isNotBlank() }, "api")
    }

    private fun apiGet(path: String): JSONObject {
        val conn = (URL(API + path).openConnection() as HttpURLConnection).apply {
            connectTimeout = 8_000
            readTimeout = 10_000
            setRequestProperty("User-Agent", AppHttp.USER_AGENT)
            // for a key restricted to this app
            setRequestProperty("X-Android-Package", PACKAGE)
            setRequestProperty("X-Android-Cert", CERT_SHA1)
        }
        try {
            val code = conn.responseCode
            val body = (if (code in 200..299) conn.inputStream else conn.errorStream)?.use { readCapped(it, 2_000_000) }.orEmpty()
            if (code == 403 && body.contains("quotaExceeded")) throw QuotaExceeded()
            if (code !in 200..299) throw IOException("HTTP $code")
            return JSONObject(body)
        } finally {
            conn.disconnect()
        }
    }

    private fun bestThumb(t: JSONObject?): String {
        if (t == null) return ""
        for (k in listOf("medium", "high", "default")) t.optJSONObject(k)?.optString("url")?.takeIf { it.isNotBlank() }?.let { return it }
        return ""
    }

    /** "PT1H24M40S" -> 5080 */
    fun parseIsoDuration(s: String): Long {
        val m = Regex("""P(?:(\d+)D)?T?(?:(\d+)H)?(?:(\d+)M)?(?:(\d+)S)?""").matchEntire(s) ?: return -1
        val (d, h, min, sec) = m.destructured
        return (d.toLongOrNull() ?: 0) * 86_400 + (h.toLongOrNull() ?: 0) * 3_600 + (min.toLongOrNull() ?: 0) * 60 + (sec.toLongOrNull() ?: 0)
    }

    fun formatSubscribers(n: Long): String = when {
        n >= 1_000_000 -> "%.1f mln subskrybentów".format(Locale.forLanguageTag("pl"), n / 1_000_000.0).replace(",0 ", " ")
        n >= 1_000 -> "${n / 1_000} tys. subskrybentów"
        else -> "$n subskrybentów"
    }

    private fun unescape(s: String) = s.replace("&amp;", "&").replace("&quot;", "\"").replace("&#39;", "'").replace("&lt;", "<").replace("&gt;", ">")

    // ------------------------------------------------------------------ public results page

    private fun fetchResultsPage(q: String): String? {
        val url = "https://www.youtube.com/results?search_query=" + URLEncoder.encode(q, "UTF-8") + "&hl=pl&gl=PL"
        val conn = (URL(url).openConnection() as HttpURLConnection).apply {
            connectTimeout = 8_000
            readTimeout = 12_000
            setRequestProperty("User-Agent", DESKTOP_UA)
            setRequestProperty("Accept-Language", "pl,en;q=0.8")
            // Decline YouTube's cookie consent so EU requests get the page, not the consent screen.
            setRequestProperty("Cookie", "SOCS=CAI")
        }
        return try {
            if (conn.responseCode != 200) null else conn.inputStream.use { readCapped(it, 4_000_000) }
        } catch (_: Exception) {
            null
        } finally {
            conn.disconnect()
        }
    }

    private fun readCapped(input: InputStream, max: Int): String {
        val out = ByteArrayOutputStream()
        val buf = ByteArray(16 * 1024)
        while (true) {
            val n = input.read(buf)
            if (n < 0) break
            out.write(buf, 0, n)
            if (out.size() > max) break
        }
        return out.toString("UTF-8")
    }

    /** The results page's `ytInitialData` object, read the same way whatever its layout. */
    fun parseResultsPage(html: String): YouTubeSearchResults {
        val marker = listOf("var ytInitialData = ", "ytInitialData = ", "ytInitialData\"] = ")
            .map { html.indexOf(it) }.firstOrNull { it >= 0 } ?: -1
        if (marker < 0) return YouTubeSearchResults(source = "strona")
        val start = html.indexOf('{', marker)
        val end = html.indexOf(";</script>", start)
        if (start < 0 || end < 0) return YouTubeSearchResults(source = "strona")
        val root = runCatching { JSONObject(html.substring(start, end)) }.getOrNull() ?: return YouTubeSearchResults(source = "strona")
        val channels = mutableListOf<YouTubeChannelHit>()
        val videos = mutableListOf<YouTubeVideoHit>()
        walk(root) { key, obj ->
            when (key) {
                "videoRenderer" -> videoFrom(obj)?.let { videos += it }
                "channelRenderer" -> channelFrom(obj)?.let { channels += it }
            }
        }
        return YouTubeSearchResults(
            channels.distinctBy { it.channelId },
            videos.distinctBy { it.videoId },
            "strona"
        )
    }

    private fun walk(node: Any?, visit: (String, JSONObject) -> Unit) {
        when (node) {
            is JSONObject -> {
                val keys = node.keys()
                while (keys.hasNext()) {
                    val k = keys.next()
                    val v = node.opt(k)
                    if (v is JSONObject && (k == "videoRenderer" || k == "channelRenderer")) visit(k, v) else walk(v, visit)
                }
            }
            is JSONArray -> for (i in 0 until node.length()) walk(node.opt(i), visit)
        }
    }

    private fun text(o: JSONObject?): String {
        if (o == null) return ""
        o.optString("simpleText").takeIf { it.isNotBlank() }?.let { return it }
        val runs = o.optJSONArray("runs") ?: return ""
        return (0 until runs.length()).joinToString("") { runs.optJSONObject(it)?.optString("text").orEmpty() }
    }

    private fun thumbOf(o: JSONObject?): String {
        val list = o?.optJSONObject("thumbnail")?.optJSONArray("thumbnails") ?: return ""
        val url = list.optJSONObject(list.length() - 1)?.optString("url").orEmpty()
        return if (url.startsWith("//")) "https:$url" else url
    }

    private fun videoFrom(o: JSONObject): YouTubeVideoHit? {
        val id = o.optString("videoId").takeIf { it.length == 11 } ?: return null
        val owner = o.optJSONObject("ownerText") ?: o.optJSONObject("longBylineText")
        val channelId = owner?.optJSONArray("runs")?.optJSONObject(0)
            ?.optJSONObject("navigationEndpoint")?.optJSONObject("browseEndpoint")?.optString("browseId").orEmpty()
        val badges = o.optJSONArray("badges")?.toString().orEmpty() + o.optJSONArray("thumbnailOverlays")?.toString().orEmpty()
        return YouTubeVideoHit(
            videoId = id,
            title = text(o.optJSONObject("title")),
            channelId = channelId,
            channelTitle = text(owner),
            thumbnailUrl = thumbOf(o),
            durationSec = parseClock(text(o.optJSONObject("lengthText"))),
            // "Transmisja odbyła się 3 godz. temu" -> "3 godz. temu"
            published = text(o.optJSONObject("publishedTimeText")).removePrefix("Transmisja odbyła się ").removePrefix("Streamed "),
            live = badges.contains("BADGE_STYLE_TYPE_LIVE_NOW") || badges.contains("\"LIVE\""),
            upcoming = o.has("upcomingEventData"),
            startsAtMs = (o.optJSONObject("upcomingEventData")?.optString("startTime")?.toLongOrNull() ?: 0L) * 1000
        )
    }

    private fun channelFrom(o: JSONObject): YouTubeChannelHit? {
        val id = o.optString("channelId").takeIf { it.startsWith("UC") } ?: return null
        // YouTube shows the @handle in one field and the audience in the other, in either order.
        val detail = listOf(text(o.optJSONObject("videoCountText")), text(o.optJSONObject("subscriberCountText")))
            .firstOrNull { it.contains("subskryb", ignoreCase = true) || it.contains("subscriber", ignoreCase = true) }
            ?: text(o.optJSONObject("subscriberCountText"))
        return YouTubeChannelHit(id, text(o.optJSONObject("title")), thumbOf(o), detail)
    }

    /** "1:24:40" -> 5080, "" -> -1 */
    fun parseClock(s: String): Long {
        val parts = s.trim().split(":").mapNotNull { it.toLongOrNull() }
        if (parts.isEmpty() || parts.size != s.trim().split(":").size) return -1
        return parts.fold(0L) { acc, p -> acc * 60 + p }
    }
}
