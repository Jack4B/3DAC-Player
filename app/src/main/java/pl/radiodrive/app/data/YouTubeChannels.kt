package pl.radiodrive.app.data

import java.io.ByteArrayOutputStream
import java.net.HttpURLConnection
import java.net.URI
import java.net.URL
import java.text.Normalizer
import java.time.OffsetDateTime
import org.json.JSONArray
import pl.radiodrive.app.util.AppHttp

/**
 * YouTube channels followed like podcasts. The episode list is the channel's public RSS feed
 * (youtube.com/feeds/videos.xml), which YouTube publishes for feed readers. An episode's audio url
 * is `ytaudio://<videoId>`: the app plays it through YouTube's own web player and only processes
 * the sound that player outputs (see YouTubeAudioEngine). Nothing is downloaded from YouTube.
 */
object YouTubeChannels {
    const val SCHEME = "ytaudio"
    /** Guid of a Short in a parsed YouTube feed. */
    const val SHORT_GUID_PREFIX = "yt:short:"
    private const val FEED_PREFIX = "https://www.youtube.com/feeds/videos.xml?channel_id="
    private val VIDEO_ID = Regex("""^[A-Za-z0-9_-]{11}$""")
    private val CHANNEL_ID = Regex("""^UC[A-Za-z0-9_-]{22}$""")
    private val FEED_LINK = Regex("""feeds/videos\.xml\?channel_id=(UC[A-Za-z0-9_-]{22})""")
    private val CHANNEL_ID_IN_PAGE = Regex(""""(?:externalId|channelId|browseId)"\s*:\s*"(UC[A-Za-z0-9_-]{22})"""")
    private val CANONICAL = Regex("""<link[^>]+rel="canonical"[^>]+href="https://www\.youtube\.com/channel/(UC[A-Za-z0-9_-]{22})"""")
    private val OG_TITLE = Regex("""<meta[^>]+property="og:title"[^>]+content="([^"]{1,200})"""")
    private val OG_IMAGE = Regex("""<meta[^>]+property="og:image"[^>]+content="(https://[^"]{1,500})"""")

    fun audioUrlFor(videoId: String): String = "$SCHEME://$videoId"

    fun isYouTubeAudio(url: String): Boolean = videoIdOf(url) != null

    fun videoIdOf(url: String): String? {
        if (!url.startsWith("$SCHEME://")) return null
        return url.removePrefix("$SCHEME://").substringBefore('?').substringBefore('/').takeIf { VIDEO_ID.matches(it) }
    }

    fun watchUrl(videoId: String) = "https://www.youtube.com/watch?v=$videoId"

    fun feedUrlFor(channelId: String): String = FEED_PREFIX + channelId

    fun isChannelFeed(url: String): Boolean = url.startsWith(FEED_PREFIX)

    private const val PLAYLIST_FEED_PREFIX = "https://www.youtube.com/feeds/videos.xml?playlist_id="
    private val PLAYLIST_ID = Regex("""^[A-Za-z0-9_-]{12,64}$""")

    /** A YouTube playlist (e.g. one show of a channel) followed like a podcast. */
    fun playlistFeedUrl(playlistId: String): String = PLAYLIST_FEED_PREFIX + playlistId

    fun isYouTubeFeed(url: String): Boolean = isChannelFeed(url) || url.startsWith(PLAYLIST_FEED_PREFIX)

    fun channelIdOfFeed(url: String): String? =
        url.takeIf { isChannelFeed(it) }?.removePrefix(FEED_PREFIX)?.substringBefore('&')?.takeIf { CHANNEL_ID.matches(it) }

    /**
     * Next to the uploads list YouTube keeps one list per kind of upload: "UULF" full videos,
     * "UULV" past live streams (not in the full-videos list) and "UUSH" Shorts. Each feed shows
     * the newest 15, so following only the wanted kinds also gives more episodes of them.
     */
    fun videosFeedUrl(channelId: String): String = playlistFeedUrl("UULF" + channelId.removePrefix("UC"))
    fun liveFeedUrl(channelId: String): String = playlistFeedUrl("UULV" + channelId.removePrefix("UC"))
    fun shortsFeedUrl(channelId: String): String = playlistFeedUrl("UUSH" + channelId.removePrefix("UC"))

    /** Feed of a playlist link (`youtube.com/playlist?list=…`), not mixes. */
    fun playlistFeedFromLink(url: String): String? {
        val id = YouTubeTrackImport.playlistIdOf(url) ?: return null
        if (!PLAYLIST_ID.matches(id)) return null
        return playlistFeedUrl(id)
    }

    /** `/channel/UC…` links carry the id directly; @handle, /c/ and /user/ links need the page. */
    fun channelIdFromUrl(url: String): String? {
        val uri = runCatching { URI(url.trim()) }.getOrNull() ?: return null
        val segs = uri.path.orEmpty().split('/').filter { it.isNotBlank() }
        return segs.getOrNull(1)?.takeIf { segs.firstOrNull() == "channel" && CHANNEL_ID.matches(it) }
    }

    fun isChannelPageUrl(url: String): Boolean {
        val uri = runCatching { URI(url.trim()) }.getOrNull() ?: return false
        val first = uri.path.orEmpty().split('/').firstOrNull { it.isNotBlank() } ?: return false
        return first.startsWith("@") || first in setOf("channel", "c", "user")
    }

    /** A shared YouTube video as a one-episode "podcast", played as audio through the 3DAC engine. */
    fun singleVideoFeed(meta: YouTubeLinkMeta, videoId: String): PodcastFeed = PodcastFeed(
        PodcastSubscription(
            feedUrl = watchUrl(videoId),
            title = meta.authorName.ifBlank { "YouTube" },
            author = "YouTube",
            imageUrl = meta.thumbnailUrl
        ),
        listOf(
            PodcastEpisode(
                guid = videoId,
                title = meta.title,
                audioUrl = audioUrlFor(videoId),
                imageUrl = meta.thumbnailUrl
            )
        )
    )

    /**
     * An announcement shows a handful of "views" in the feed (Rymanowski Live: 2), real videos of
     * any size channel quickly more; below this a recent video's page is checked.
     */
    const val UPCOMING_MAX_VIEWS = 100L
    private val LENGTH_SECONDS = Regex(""""lengthSeconds"\s*:\s*"(\d+)"""")
    private const val BROWSER_UA = "Mozilla/5.0 (Linux; Android 14) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/131.0.0.0 Mobile Safari/537.36"
    private val UPCOMING = Regex(""""isUpcoming"\s*:\s*true""")
    private val SCHEDULED_START = Regex(""""scheduledStartTime"\s*:\s*"(\d{9,11})"""")
    private val START_TIMESTAMP = Regex(""""startTimestamp"\s*:\s*"([0-9T:+\-.Z]{19,32})"""")

    /**
     * From a video's public page: its start time (ms) when it is an announced premiere or live
     * stream, [PodcastEpisode.UPCOMING_UNKNOWN] when announced without a time, 0 when it is not upcoming.
     */
    fun parseUpcomingStart(html: String): Long {
        if (!UPCOMING.containsMatchIn(html)) return 0L
        SCHEDULED_START.find(html)?.groupValues?.get(1)?.toLongOrNull()?.let { return it * 1000L }
        START_TIMESTAMP.find(html)?.groupValues?.get(1)?.let { iso ->
            runCatching { OffsetDateTime.parse(iso).toInstant().toEpochMilli() }.getOrNull()?.let { return it }
        }
        return PodcastEpisode.UPCOMING_UNKNOWN
    }

    /** What a video's page says: announced (start time, see [parseUpcomingStart]) and its length. */
    data class VideoInfo(val upcomingStartMs: Long, val durationMs: Long)

    fun parseVideoInfo(html: String): VideoInfo? {
        // a page without the player data (consent, captcha…) says nothing
        val length = LENGTH_SECONDS.find(html)?.groupValues?.get(1)?.toLongOrNull()
        if (length == null && !UPCOMING.containsMatchIn(html)) return null
        return VideoInfo(parseUpcomingStart(html), (length ?: 0L) * 1000L)
    }

    /** [parseVideoInfo] for one video, or null when YouTube did not answer usefully. */
    fun fetchVideoInfo(videoId: String): VideoInfo? {
        // The player data (with "lengthSeconds") comes early; the page is read only that far.
        val html = fetchPage(watchUrl(videoId), stopWhen = LENGTH_SECONDS, userAgent = BROWSER_UA) ?: return null
        return parseVideoInfo(html)
    }

    private const val DESCRIPTION_KEY = "\"shortDescription\":\""
    private val DESCRIPTION_START = Regex(Regex.escape(DESCRIPTION_KEY))

    /** The whole description from a video's page (the feed only has it for the newest 15), or null. */
    fun parseDescription(html: String): String? {
        val from = html.indexOf(DESCRIPTION_KEY).takeIf { it >= 0 }?.plus(DESCRIPTION_KEY.length) ?: return null
        var i = from
        while (i < html.length && html[i] != '"') i += if (html[i] == '\\') 2 else 1
        if (i >= html.length) return null // cut off in the middle
        return runCatching { JSONArray("[\"" + html.substring(from, i) + "\"]").getString(0) }.getOrNull()
    }

    fun fetchDescription(videoId: String): String? =
        fetchPage(watchUrl(videoId), stopWhen = DESCRIPTION_START, userAgent = BROWSER_UA)?.let(::parseDescription)

    data class ChannelPage(val channelId: String, val title: String, val imageUrl: String)

    /** Reads the channel id, name and avatar from a channel page (the RSS link every channel page carries). */
    fun parseChannelPage(html: String): ChannelPage? {
        val id = FEED_LINK.find(html)?.groupValues?.get(1)
            ?: CANONICAL.find(html)?.groupValues?.get(1)
            ?: CHANNEL_ID_IN_PAGE.find(html)?.groupValues?.get(1)
            ?: return null
        val title = OG_TITLE.find(html)?.groupValues?.get(1)?.let(::unescape).orEmpty()
        val image = OG_IMAGE.find(html)?.groupValues?.get(1)?.let(::unescape).orEmpty()
        return ChannelPage(id, title, image)
    }

    private fun unescape(s: String) = s.replace("&amp;", "&").replace("&quot;", "\"").replace("&#39;", "'").replace("&lt;", "<").replace("&gt;", ">")

    /**
     * Turns a channel link, or a video link (via its channel), into a subscription for the channel feed.
     * Returns null when YouTube does not answer or the link is neither.
     */
    fun resolveSubscription(rawUrl: String): PodcastSubscription? {
        val url = YouTubeLinkResolver.extractFirstUrl(rawUrl) ?: rawUrl.trim()
        val channelUrl = when {
            isChannelPageUrl(url) -> url
            YouTubeLinkResolver.extractVideoId(url) != null ->
                YouTubeLinkResolver.fetchMetadata(url)?.authorUrl?.takeIf { it.startsWith("https://") } ?: return null
            else -> return null
        }
        val page = fetchPage(channelUrl)?.let(::parseChannelPage)
        val id = page?.channelId ?: channelIdFromUrl(channelUrl) ?: return null
        val feed = PodcastClient.fetchFeed(feedUrlFor(id))
        val title = page?.title?.ifBlank { null } ?: feed?.subscription?.title ?: "YouTube"
        return PodcastSubscription(
            feedUrl = feedUrlFor(id),
            title = title,
            author = "YouTube",
            imageUrl = page?.imageUrl?.ifBlank { null } ?: feed?.episodes?.firstOrNull()?.imageUrl.orEmpty()
        )
    }

    /** "Kanał Zero" -> "kanalzero": how a name compares with a channel's title or @handle. */
    fun nameKey(name: String): String =
        Normalizer.normalize(name.lowercase().replace('ł', 'l'), Normalizer.Form.NFD)
            .replace(Regex("\\p{Mn}+"), "")
            .replace(Regex("[^a-z0-9]"), "")

    /** @handles worth trying for a typed channel name, most likely first. */
    fun handleCandidates(query: String): List<String> {
        val base = nameKey(query)
        if (base.length < 3 || base.length > 40) return emptyList()
        return listOf(base, base + "pl", base + "official", base + "tv").distinct()
    }

    /**
     * Finds YouTube channels whose name is exactly the typed one by trying the usual @handles
     * (YouTube has no search API without a key). Only channels named like the query are returned.
     */
    fun findByName(query: String): List<PodcastSubscription> {
        val wanted = nameKey(query)
        val found = LinkedHashMap<String, PodcastSubscription>()
        for (handle in handleCandidates(query)) {
            val page = runCatching { fetchPage("https://www.youtube.com/@$handle") }.getOrNull()?.let(::parseChannelPage) ?: continue
            if (nameKey(page.title) != wanted) continue
            found.putIfAbsent(
                page.channelId,
                PodcastSubscription(feedUrlFor(page.channelId), page.title, "YouTube · @$handle", page.imageUrl)
            )
        }
        return found.values.toList()
    }

    /**
     * A YouTube page, read only as far as needed: a channel page until its RSS link and og: tags
     * (about 300 kB in), a video page until [stopWhen] matches. At most 1.5 MB either way.
     */
    private fun fetchPage(url: String, stopWhen: Regex? = null, userAgent: String = AppHttp.USER_AGENT): String? {
        if (!url.startsWith("https://")) return null
        val host = runCatching { URI(url).host?.lowercase() }.getOrNull() ?: return null
        if (host != "youtube.com" && !host.endsWith(".youtube.com")) return null
        val conn = (URL(url).openConnection() as HttpURLConnection).apply {
            connectTimeout = 8_000
            readTimeout = 12_000
            setRequestProperty("User-Agent", userAgent)
            setRequestProperty("Accept-Language", "pl,en;q=0.8")
            // Decline YouTube's cookie consent so EU requests get the page, not the consent screen.
            setRequestProperty("Cookie", "SOCS=CAI")
        }
        return try {
            if (conn.responseCode != 200) return null
            conn.inputStream.use { input ->
                val out = ByteArrayOutputStream()
                val buf = ByteArray(16 * 1024)
                var stopAtByte = -1
                while (true) {
                    val n = input.read(buf)
                    if (n < 0) break
                    out.write(buf, 0, n)
                    if (out.size() > 1_500_000) break
                    // check every 64 kB
                    if (stopAtByte < 0 && out.size() % (64 * 1024) < n) {
                        val text = out.toString("UTF-8")
                        val found = if (stopWhen != null) stopWhen.containsMatchIn(text)
                        else text.contains("og:image") && text.contains("feeds/videos.xml")
                        if (found) stopAtByte = out.size() + 32 * 1024 // a little more, so the match is complete
                    }
                    if (stopAtByte in 0..out.size()) break
                }
                out.toString("UTF-8")
            }
        } finally {
            conn.disconnect()
        }
    }
}
