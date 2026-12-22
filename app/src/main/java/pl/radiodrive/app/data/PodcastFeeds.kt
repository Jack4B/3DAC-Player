package pl.radiodrive.app.data

import java.io.ByteArrayInputStream
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import java.util.Date
import javax.xml.parsers.DocumentBuilderFactory
import org.json.JSONArray
import org.json.JSONObject
import org.w3c.dom.Element
import pl.radiodrive.app.util.AppHttp
import pl.radiodrive.app.util.AppLog
import pl.radiodrive.app.util.quietly

/**
 * Fetching a subscription with its own preferences applied: YouTube channels without Shorts use
 * the channel's full-videos list, and title filters hide episodes the user does not want.
 * The cached feed is the filtered one, so every list (tab, Android Auto, notifications) agrees.
 */
object PodcastFeeds {

    /** The lists actually downloaded for [feedUrl] (the subscription keeps its own address as its id). */
    fun fetchUrlsFor(feedUrl: String, prefs: PodcastPrefs): List<String> {
        val channelId = YouTubeChannels.channelIdOfFeed(feedUrl) ?: return listOf(feedUrl)
        val urls = buildList {
            if (prefs.ytVideos) add(YouTubeChannels.videosFeedUrl(channelId))
            if (prefs.ytLive) add(YouTubeChannels.liveFeedUrl(channelId))
            if (prefs.ytShorts) add(YouTubeChannels.shortsFeedUrl(channelId))
        }
        // everything chosen, or (by mistake) nothing: the plain channel feed
        return if (urls.isEmpty() || urls.size == 3) listOf(feedUrl) else urls
    }

    /** Video pages checked per refresh for announced premieres and live streams. */
    private const val MAX_UPCOMING_CHECKS = 6
    private const val HOUR_MS = 60L * 60 * 1000

    /** Recent low-view videos only: an announcement is made a few days before at most. */
    private const val UPCOMING_WINDOW_MS = 14L * 24 * HOUR_MS

    /**
     * YouTube lists announced premieres and live streams like videos, with a handful of views and no
     * start time. Recent low-view videos are checked once on their page (a few per refresh), which
     * also gives their length; "Wkrótce" needs the page to confirm it. A known start time is carried
     * over from [previous] and, once it has passed, becomes the episode's date, so a stream counts as
     * new when it actually happened.
     */
    fun resolveUpcoming(
        feed: PodcastFeed,
        previous: PodcastFeed?,
        nowMs: Long,
        lookup: (String) -> YouTubeChannels.VideoInfo? = { id ->
            YouTubeChannels.fetchVideoInfo(id).also { info ->
                AppLog.i(
                    "Wkrótce",
                    "$id: " + when {
                        info == null -> "strona filmu nie odpowiedziała"
                        info.upcomingStartMs > 0L -> "zapowiedź, start ${Date(info.upcomingStartMs)}"
                        info.upcomingStartMs == PodcastEpisode.UPCOMING_UNKNOWN -> "zapowiedź bez godziny"
                        else -> "zwykły film, ${info.durationMs / 1000} s"
                    }
                )
            }
        }
    ): PodcastFeed {
        val known = previous?.episodes?.associateBy { it.audioUrl }.orEmpty()
        var checks = 0
        val episodes = feed.episodes.map { fresh ->
            val prev = known[fresh.audioUrl]
            val before = prev?.scheduledMs ?: 0L
            // a length found earlier stays (YouTube's feed has none)
            val ep = if (fresh.durationMs == 0L && prev != null && prev.durationMs > 0L) fresh.copy(durationMs = prev.durationMs) else fresh
            val candidate = ep.scheduledMs == PodcastEpisode.UPCOMING_UNKNOWN
            when {
                candidate && before == 0L && ep.durationMs > 0L -> ep.copy(scheduledMs = 0L) // checked earlier: an ordinary video
                candidate && nowMs - ep.pubDateMs > UPCOMING_WINDOW_MS -> ep.copy(scheduledMs = 0L)
                candidate -> {
                    val videoId = YouTubeChannels.videoIdOf(ep.audioUrl)
                    // a start time far ahead is reused; near or past it, look again
                    val info = when {
                        before > nowMs + HOUR_MS -> YouTubeChannels.VideoInfo(before, 0L)
                        videoId != null && checks < MAX_UPCOMING_CHECKS -> { checks++; lookup(videoId) }
                        else -> null
                    }
                    when {
                        // no answer: as before, else an ordinary video (never a guessed "Wkrótce")
                        info == null -> ep.copy(scheduledMs = before)
                        info.upcomingStartMs != 0L -> ep.copy(scheduledMs = info.upcomingStartMs)
                        // it started: live now or over; its start becomes its date
                        before > 0L -> ep.copy(scheduledMs = before, pubDateMs = maxOf(ep.pubDateMs, before), durationMs = info.durationMs)
                        else -> ep.copy(scheduledMs = 0L, durationMs = info.durationMs)
                    }
                }
                before > 0L -> ep.copy(scheduledMs = before, pubDateMs = maxOf(ep.pubDateMs, minOf(before, nowMs)))
                else -> ep
            }
        }.sortedByDescending { it.pubDateMs }
        return feed.copy(episodes = episodes)
    }

    fun fetch(sub: PodcastSubscription, prefs: PodcastPrefs, previous: PodcastFeed? = null): PodcastFeed? {
        val urls = fetchUrlsFor(sub.feedUrl, prefs)
        val parts = urls.mapNotNull { runCatching { PodcastClient.fetchFeed(it) }.getOrNull() }
        val fetched = when {
            parts.isNotEmpty() -> merge(sub, parts)
            // the per-kind lists did not answer: the plain channel feed (Shorts filtered below)
            urls != listOf(sub.feedUrl) -> PodcastClient.fetchFeed(sub.feedUrl) ?: return null
            else -> return null
        }
        val feed = if (fetched.subscription.feedUrl != sub.feedUrl || urls != listOf(sub.feedUrl)) {
            fetched.copy(
                subscription = fetched.subscription.copy(
                    feedUrl = sub.feedUrl,
                    // the per-kind lists are titled "Videos", "Live"…: keep the channel's name
                    title = sub.title.ifBlank { fetched.subscription.title }
                )
            )
        } else fetched
        val resolved = if (YouTubeChannels.isYouTubeFeed(sub.feedUrl)) resolveUpcoming(feed, previous, System.currentTimeMillis()) else feed
        return applyFilters(resolved, prefs)
    }

    /** Several lists of one channel as one feed, newest first. */
    internal fun merge(sub: PodcastSubscription, parts: List<PodcastFeed>): PodcastFeed {
        if (parts.size == 1) return parts.first()
        val episodes = parts.flatMap { it.episodes }.distinctBy { it.audioUrl }.sortedByDescending { it.pubDateMs }
        val first = parts.first()
        return first.copy(
            subscription = first.subscription.copy(imageUrl = first.subscription.imageUrl.ifBlank { sub.imageUrl }),
            episodes = episodes
        )
    }

    fun applyFilters(feed: PodcastFeed, prefs: PodcastPrefs): PodcastFeed {
        val include = words(prefs.include)
        val exclude = words(prefs.exclude)
        val noShorts = !prefs.ytShorts && YouTubeChannels.isYouTubeFeed(feed.subscription.feedUrl)
        if (include.isEmpty() && exclude.isEmpty() && !noShorts) return feed
        return feed.copy(episodes = feed.episodes.filter { ep ->
            !(noShorts && ep.guid.startsWith(YouTubeChannels.SHORT_GUID_PREFIX)) && matchesTitle(ep.title, include, exclude)
        })
    }

    fun words(raw: String): List<String> =
        raw.split(',', ';', '\n').map { YouTubeChannels.nameKey(it) }.filter { it.isNotEmpty() }.distinct()

    /** Case and accent blind: "Dwóch Typów" matches "dwoch typow". */
    fun matchesTitle(title: String, include: List<String>, exclude: List<String>): Boolean {
        val key = YouTubeChannels.nameKey(title)
        if (exclude.any { key.contains(it) }) return false
        return include.isEmpty() || include.any { key.contains(it) }
    }
}

/** OPML, the file podcast apps (AntennaPod, Pocket Casts, …) use to move subscriptions around. */
object Opml {
    fun export(subs: List<PodcastSubscription>, nowRfc822: String = ""): String = buildString {
        append("<?xml version=\"1.0\" encoding=\"UTF-8\"?>\n")
        append("<opml version=\"2.0\">\n  <head>\n    <title>3DAC Player – podcasty</title>\n")
        if (nowRfc822.isNotBlank()) append("    <dateCreated>").append(esc(nowRfc822)).append("</dateCreated>\n")
        append("  </head>\n  <body>\n")
        subs.forEach { s ->
            append("    <outline type=\"rss\" text=\"").append(esc(s.title)).append("\" title=\"").append(esc(s.title))
                .append("\" xmlUrl=\"").append(esc(s.feedUrl)).append('"')
            if (s.imageUrl.isNotBlank()) append(" imageUrl=\"").append(esc(s.imageUrl)).append('"')
            append("/>\n")
        }
        append("  </body>\n</opml>\n")
    }

    /** Every outline with a web feed address, at any depth (folders are flattened). */
    fun parse(bytes: ByteArray): List<PodcastSubscription> = runCatching {
        val factory = DocumentBuilderFactory.newInstance().apply {
            isExpandEntityReferences = false
            quietly { setFeature("http://apache.org/xml/features/disallow-doctype-decl", true) }
            quietly { setFeature("http://xml.org/sax/features/external-general-entities", false) }
        }
        val doc = factory.newDocumentBuilder().parse(ByteArrayInputStream(bytes))
        val outlines = doc.getElementsByTagName("outline")
        (0 until outlines.length).mapNotNull { i ->
            val o = outlines.item(i) as? Element ?: return@mapNotNull null
            val url = o.getAttribute("xmlUrl").trim()
            if (!PodcastCodec.isHttpUrl(url)) return@mapNotNull null
            val title = o.getAttribute("title").ifBlank { o.getAttribute("text") }.trim().ifBlank { url }
            PodcastSubscription(url, title.take(200), "", o.getAttribute("imageUrl").trim().takeIf { PodcastCodec.isHttpUrl(it) }.orEmpty())
        }.distinctBy { it.feedUrl }
    }.getOrDefault(emptyList())

    private fun esc(s: String) = s.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;").replace("\"", "&quot;")
}

/** One channel from a Google Takeout `subscriptions.csv`. */
data class YouTubeChannelRow(val channelId: String, val title: String, val imageUrl: String = "") {
    val feedUrl: String get() = YouTubeChannels.feedUrlFor(channelId)
}

object YouTubeSubscriptionsImport {
    private val CHANNEL_ID = Regex("""^UC[A-Za-z0-9_-]{22}$""")

    /**
     * Takeout's subscriptions list (Channel Id, Channel Url, Channel Title – the header is translated
     * in some languages, so the columns are recognised by their content).
     */
    fun parseCsv(text: String): List<YouTubeChannelRow> =
        YouTubeTrackImport.csvRows(text.removePrefix("\uFEFF")).mapNotNull { row ->
            val cells = row.map { it.trim() }
            val id = cells.firstOrNull { CHANNEL_ID.matches(it) }
                ?: cells.firstNotNullOfOrNull { YouTubeChannels.channelIdFromUrl(it) }
                ?: return@mapNotNull null
            val title = cells.firstOrNull { it.isNotEmpty() && it != id && !it.startsWith("http") } ?: id
            YouTubeChannelRow(id, title)
        }.distinctBy { it.channelId }
}

/**
 * The signed-in user's YouTube subscriptions over the official YouTube Data API (read-only scope).
 * The access token comes from Google sign-in on the phone; nothing is stored but the channel list.
 */
object YouTubeApi {
    const val SCOPE = "https://www.googleapis.com/auth/youtube.readonly"
    private const val MAX_PAGES = 20 // 1000 channels

    class NotAuthorized : Exception("not authorized")

    data class Page(val rows: List<YouTubeChannelRow>, val nextPageToken: String?)

    fun parsePage(json: String): Page {
        val o = JSONObject(json)
        val items = o.optJSONArray("items") ?: JSONArray()
        val rows = (0 until items.length()).mapNotNull { i ->
            val snippet = items.optJSONObject(i)?.optJSONObject("snippet") ?: return@mapNotNull null
            val id = snippet.optJSONObject("resourceId")?.optString("channelId").orEmpty()
            if (!Regex("""^UC[A-Za-z0-9_-]{22}$""").matches(id)) return@mapNotNull null
            val thumbs = snippet.optJSONObject("thumbnails")
            val image = listOf("medium", "high", "default").firstNotNullOfOrNull { k ->
                thumbs?.optJSONObject(k)?.optString("url")?.takeIf { it.startsWith("https://") }
            }.orEmpty()
            YouTubeChannelRow(id, snippet.optString("title").ifBlank { id }, image)
        }
        return Page(rows, o.optString("nextPageToken").ifBlank { null })
    }

    /** All subscriptions, A–Z as YouTube sorts them. Throws [NotAuthorized] on 401/403. */
    fun fetchSubscriptions(accessToken: String): List<YouTubeChannelRow> {
        val all = ArrayList<YouTubeChannelRow>()
        var token: String? = null
        repeat(MAX_PAGES) {
            val url = "https://www.googleapis.com/youtube/v3/subscriptions?part=snippet&mine=true&maxResults=50&order=alphabetical" +
                (token?.let { "&pageToken=" + URLEncoder.encode(it, "UTF-8") } ?: "")
            val conn = (URL(url).openConnection() as HttpURLConnection).apply {
                connectTimeout = 8_000
                readTimeout = 12_000
                setRequestProperty("Authorization", "Bearer $accessToken")
                setRequestProperty("Accept", "application/json")
                setRequestProperty("User-Agent", AppHttp.USER_AGENT)
            }
            try {
                when (conn.responseCode) {
                    200 -> Unit
                    401, 403 -> throw NotAuthorized()
                    else -> error("YouTube API: HTTP ${conn.responseCode}")
                }
                val page = parsePage(conn.inputStream.bufferedReader().use { it.readText() })
                all += page.rows
                token = page.nextPageToken ?: return all.distinctBy { it.channelId }
            } finally {
                conn.disconnect()
            }
        }
        return all.distinctBy { it.channelId }
    }
}
