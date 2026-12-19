package pl.radiodrive.app.data

import org.json.JSONArray
import org.json.JSONObject
import org.w3c.dom.Element
import org.w3c.dom.Node
import pl.radiodrive.app.model.OfflineTrack
import pl.radiodrive.app.util.AppHttp
import java.io.ByteArrayInputStream
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import java.text.SimpleDateFormat
import java.util.Locale
import javax.xml.parsers.DocumentBuilderFactory

data class PodcastSubscription(
    val feedUrl: String,
    val title: String,
    val author: String = "",
    val imageUrl: String = ""
)

data class PodcastEpisode(
    val guid: String,
    val title: String,
    val audioUrl: String,
    val pubDateMs: Long = 0L,
    val durationMs: Long = 0L,
    val description: String = ""
)

data class PodcastFeed(val subscription: PodcastSubscription, val episodes: List<PodcastEpisode>)

/** RSS / iTunes parsing, JSON storage and the mapping of episodes onto the offline player queue. */
object PodcastCodec {
    const val FOLDER_PREFIX = "podcast:"
    /** Stored position for a finished episode. */
    const val FINISHED = -1L
    private const val MAX_EPISODES = 300
    private const val MAX_PROGRESS = 1000

    fun isPodcastTrack(track: OfflineTrack?): Boolean = track?.folderUriString?.startsWith(FOLDER_PREFIX) == true

    fun toTrack(sub: PodcastSubscription, ep: PodcastEpisode): OfflineTrack = OfflineTrack(
        uriString = ep.audioUrl,
        title = ep.title,
        artist = sub.title,
        album = sub.title,
        folderUriString = FOLDER_PREFIX + sub.feedUrl,
        folderName = sub.title,
        durationMs = ep.durationMs,
        artworkPath = sub.imageUrl,
        lastModified = ep.pubDateMs
    )

    // ---------- subscriptions & progress ----------

    fun encodeSubs(subs: List<PodcastSubscription>): String = JSONArray().apply {
        subs.forEach { put(JSONObject().put("url", it.feedUrl).put("title", it.title).put("author", it.author).put("image", it.imageUrl)) }
    }.toString()

    fun decodeSubs(raw: String): List<PodcastSubscription> = runCatching {
        val arr = JSONArray(raw)
        (0 until arr.length()).mapNotNull { i ->
            val o = arr.optJSONObject(i) ?: return@mapNotNull null
            val url = o.optString("url")
            if (!isHttpUrl(url)) null else PodcastSubscription(url, o.optString("title").ifBlank { url }, o.optString("author"), o.optString("image"))
        }
    }.getOrDefault(emptyList())

    fun encodeProgress(map: Map<String, Long>): String =
        JSONObject().apply { map.entries.toList().takeLast(MAX_PROGRESS).forEach { put(it.key, it.value) } }.toString()

    fun decodeProgress(raw: String): Map<String, Long> = runCatching {
        val o = JSONObject(raw)
        o.keys().asSequence().associateWith { o.optLong(it) }
    }.getOrDefault(emptyMap())

    /** Compact JSON of the newest episodes, cached on disk for Android Auto and the background worker. */
    fun encodeEpisodes(feed: PodcastFeed, limit: Int = 60): String = JSONObject()
        .put("url", feed.subscription.feedUrl)
        .put("title", feed.subscription.title)
        .put("author", feed.subscription.author)
        .put("image", feed.subscription.imageUrl)
        .put("eps", JSONArray().apply {
            feed.episodes.take(limit).forEach { e ->
                put(JSONObject().put("g", e.guid).put("t", e.title).put("u", e.audioUrl).put("d", e.pubDateMs).put("l", e.durationMs))
            }
        }).toString()

    fun decodeEpisodes(raw: String): PodcastFeed? = runCatching {
        val o = JSONObject(raw)
        val url = o.optString("url")
        if (!isHttpUrl(url)) return null
        val arr = o.optJSONArray("eps") ?: JSONArray()
        val eps = (0 until arr.length()).mapNotNull { i ->
            val e = arr.optJSONObject(i) ?: return@mapNotNull null
            val audio = e.optString("u")
            if (!isHttpUrl(audio)) null else PodcastEpisode(
                guid = e.optString("g").ifBlank { audio },
                title = e.optString("t").ifBlank { "Odcinek" },
                audioUrl = audio,
                pubDateMs = e.optLong("d"),
                durationMs = e.optLong("l")
            )
        }
        PodcastFeed(PodcastSubscription(url, o.optString("title").ifBlank { url }, o.optString("author"), o.optString("image")), eps)
    }.getOrNull()

    // ---------- RSS ----------

    fun parseRss(bytes: ByteArray, feedUrl: String): PodcastFeed? = runCatching {
        val factory = DocumentBuilderFactory.newInstance().apply {
            isNamespaceAware = true
            isExpandEntityReferences = false
            // No DTDs / external entities: a feed is untrusted input.
            runCatching { setFeature("http://apache.org/xml/features/disallow-doctype-decl", true) }
            runCatching { setFeature("http://xml.org/sax/features/external-general-entities", false) }
            runCatching { setFeature("http://xml.org/sax/features/external-parameter-entities", false) }
        }
        val doc = factory.newDocumentBuilder().parse(ByteArrayInputStream(bytes))
        val channel = doc.getElementsByTagName("channel").item(0) as? Element ?: return null
        val title = childText(channel, "title").ifBlank { feedUrl }
        val author = childText(channel, "author", ITUNES_NS).ifBlank { childText(channel, "managingEditor") }
        val image = (firstChild(channel, "image", ITUNES_NS)?.getAttribute("href")).orEmpty()
            .ifBlank { firstChild(channel, "image")?.let { childText(it, "url") }.orEmpty() }
        val sub = PodcastSubscription(feedUrl, title.trim(), author.trim(), image.trim())
        val items = channel.getElementsByTagName("item")
        val episodes = (0 until items.length).mapNotNull { i ->
            val item = items.item(i) as? Element ?: return@mapNotNull null
            val enclosure = firstChild(item, "enclosure") ?: return@mapNotNull null
            val url = enclosure.getAttribute("url").trim()
            val type = enclosure.getAttribute("type")
            if (!isHttpUrl(url) || (type.isNotBlank() && !type.startsWith("audio") && !type.contains("mpeg"))) return@mapNotNull null
            PodcastEpisode(
                guid = childText(item, "guid").ifBlank { url },
                title = childText(item, "title").ifBlank { "Odcinek" }.trim(),
                audioUrl = url,
                pubDateMs = parseRfc822(childText(item, "pubDate")),
                durationMs = parseDuration(childText(item, "duration", ITUNES_NS)),
                description = stripHtml(childText(item, "summary", ITUNES_NS).ifBlank { childText(item, "description") }).take(600)
            )
        }.sortedByDescending { it.pubDateMs }.take(MAX_EPISODES)
        PodcastFeed(sub, episodes)
    }.getOrNull()

    /** "3723", "62:03" or "1:02:03" -> milliseconds. */
    fun parseDuration(raw: String): Long {
        val parts = raw.trim().split(':').map { it.trim().toLongOrNull() ?: return 0L }
        val sec = when (parts.size) {
            1 -> parts[0]
            2 -> parts[0] * 60 + parts[1]
            3 -> parts[0] * 3600 + parts[1] * 60 + parts[2]
            else -> 0L
        }
        return sec.coerceAtLeast(0L) * 1000L
    }

    fun parseRfc822(raw: String): Long {
        val s = raw.trim()
        if (s.isEmpty()) return 0L
        for (pattern in listOf("EEE, dd MMM yyyy HH:mm:ss Z", "EEE, d MMM yyyy HH:mm:ss Z", "dd MMM yyyy HH:mm:ss Z", "EEE, dd MMM yyyy HH:mm:ss zzz", "EEE, dd MMM yyyy HH:mm Z")) {
            runCatching { SimpleDateFormat(pattern, Locale.US).apply { isLenient = true }.parse(s)?.time }.getOrNull()?.let { return it }
        }
        return 0L
    }

    // ---------- iTunes directory search ----------

    fun parseItunesSearch(json: String): List<PodcastSubscription> = runCatching {
        val results = JSONObject(json).optJSONArray("results") ?: return emptyList()
        (0 until results.length()).mapNotNull { i ->
            val o = results.optJSONObject(i) ?: return@mapNotNull null
            val feed = o.optString("feedUrl")
            if (!isHttpUrl(feed)) null
            else PodcastSubscription(feed, o.optString("collectionName"), o.optString("artistName"), o.optString("artworkUrl600").ifBlank { o.optString("artworkUrl100") })
        }
    }.getOrDefault(emptyList())

    fun isHttpUrl(url: String): Boolean = url.startsWith("https://") || url.startsWith("http://")

    private const val ITUNES_NS = "http://www.itunes.com/dtds/podcast-1.0.dtd"

    private fun firstChild(parent: Element, name: String, ns: String? = null): Element? {
        val children = parent.childNodes
        for (i in 0 until children.length) {
            val n = children.item(i)
            if (n.nodeType != Node.ELEMENT_NODE) continue
            val el = n as Element
            val local = el.localName ?: el.nodeName.substringAfter(':')
            if (local != name) continue
            if (ns == null && el.namespaceURI == null) return el
            if (ns != null && el.namespaceURI == ns) return el
        }
        return null
    }

    private fun childText(parent: Element, name: String, ns: String? = null): String =
        firstChild(parent, name, ns)?.textContent?.trim().orEmpty()

    private fun stripHtml(s: String): String =
        s.replace(Regex("<[^>]+>"), " ").replace("&nbsp;", " ").replace("&amp;", "&").replace(Regex("\\s+"), " ").trim()
}

/** Network side: feed download (with size cap) and iTunes podcast directory search. */
object PodcastClient {
    private const val MAX_FEED_BYTES = 12 * 1024 * 1024

    fun fetchFeed(feedUrl: String): PodcastFeed? {
        var url = feedUrl
        repeat(5) {
            val conn = (URL(url).openConnection() as HttpURLConnection).apply {
                connectTimeout = 8_000
                readTimeout = 15_000
                instanceFollowRedirects = false
                setRequestProperty("User-Agent", AppHttp.USER_AGENT)
                setRequestProperty("Accept", "application/rss+xml, application/xml, text/xml, */*")
            }
            try {
                val code = conn.responseCode
                if (code in 300..399) {
                    val next = conn.getHeaderField("Location") ?: return null
                    url = URL(URL(url), next).toString()
                    if (!PodcastCodec.isHttpUrl(url)) return null
                    return@repeat
                }
                if (code != 200) return null
                val bytes = conn.inputStream.use { input ->
                    val out = java.io.ByteArrayOutputStream()
                    val buf = ByteArray(16 * 1024)
                    while (true) {
                        val n = input.read(buf)
                        if (n < 0) break
                        out.write(buf, 0, n)
                        if (out.size() > MAX_FEED_BYTES) return null
                    }
                    out.toByteArray()
                }
                return PodcastCodec.parseRss(bytes, feedUrl)
            } finally {
                conn.disconnect()
            }
        }
        return null
    }

    fun search(term: String): List<PodcastSubscription> {
        val q = URLEncoder.encode(term.trim(), "UTF-8")
        val conn = (URL("https://itunes.apple.com/search?media=podcast&entity=podcast&limit=25&country=PL&term=$q").openConnection() as HttpURLConnection).apply {
            connectTimeout = 8_000
            readTimeout = 10_000
            setRequestProperty("User-Agent", AppHttp.USER_AGENT)
        }
        return try {
            if (conn.responseCode != 200) emptyList()
            else PodcastCodec.parseItunesSearch(conn.inputStream.bufferedReader().use { it.readText() })
        } finally {
            conn.disconnect()
        }
    }
}
