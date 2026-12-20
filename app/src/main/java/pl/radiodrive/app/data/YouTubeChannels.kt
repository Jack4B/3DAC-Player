package pl.radiodrive.app.data

import pl.radiodrive.app.util.AppHttp
import java.io.ByteArrayOutputStream
import java.net.HttpURLConnection
import java.net.URI
import java.net.URL

/**
 * YouTube channels followed like podcasts. The episode list is the channel's public RSS feed
 * (youtube.com/feeds/videos.xml), which YouTube publishes for feed readers. An episode's audio url
 * is `ytaudio://<videoId>`: the app plays it through YouTube's own web player and only processes
 * the sound that player outputs (see YouTubeAudioEngine). Nothing is downloaded from YouTube.
 */
object YouTubeChannels {
    const val SCHEME = "ytaudio"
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

    private fun fetchPage(url: String): String? {
        if (!url.startsWith("https://")) return null
        val host = runCatching { URI(url).host?.lowercase() }.getOrNull() ?: return null
        if (host != "youtube.com" && !host.endsWith(".youtube.com")) return null
        val conn = (URL(url).openConnection() as HttpURLConnection).apply {
            connectTimeout = 8_000
            readTimeout = 12_000
            setRequestProperty("User-Agent", AppHttp.USER_AGENT)
            setRequestProperty("Accept-Language", "pl,en;q=0.8")
            // Decline YouTube's cookie consent so EU requests get the page, not the consent screen.
            setRequestProperty("Cookie", "SOCS=CAI")
        }
        return try {
            if (conn.responseCode != 200) return null
            conn.inputStream.use { input ->
                val out = ByteArrayOutputStream()
                val buf = ByteArray(16 * 1024)
                while (true) {
                    val n = input.read(buf)
                    if (n < 0) break
                    out.write(buf, 0, n)
                    // the RSS link and og: tags sit in <head>
                    if (out.size() > 1_500_000) break
                }
                out.toString("UTF-8")
            }
        } finally {
            conn.disconnect()
        }
    }
}
