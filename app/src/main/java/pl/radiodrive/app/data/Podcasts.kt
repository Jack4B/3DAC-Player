package pl.radiodrive.app.data

import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import java.text.SimpleDateFormat
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.temporal.ChronoUnit
import java.util.Locale
import javax.xml.parsers.DocumentBuilderFactory
import org.json.JSONArray
import org.json.JSONObject
import org.w3c.dom.Element
import org.w3c.dom.Node
import pl.radiodrive.app.model.OfflineTrack
import pl.radiodrive.app.util.AppHttp
import pl.radiodrive.app.util.quietly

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
    val description: String = "",
    /** Podcasting 2.0 chapters JSON (`<podcast:chapters>`), fetched when the list is opened. */
    val chaptersUrl: String = "",
    /** The episode's transcript (`<podcast:transcript>`), in the best of the formats the feed offers. */
    val transcriptUrl: String = "",
    /** Chapters written straight into the feed (Podlove Simple Chapters). */
    val chapters: List<PodcastChapter> = emptyList(),
    /** Episode artwork (`<itunes:image>` on the item); empty means "use the podcast cover". */
    val imageUrl: String = "",
    /**
     * YouTube premieres and scheduled live streams: when it starts (ms), [UPCOMING_UNKNOWN] when it is
     * announced but the time is not known yet, 0 for an ordinary episode. Kept after the start, when
     * it is the episode's air time.
     */
    val scheduledMs: Long = 0L
) {
    /** Announced, not started yet ("Wkrótce"): not new, not playable. */
    fun isUpcoming(nowMs: Long): Boolean = scheduledMs == UPCOMING_UNKNOWN || scheduledMs > nowMs

    companion object {
        const val UPCOMING_UNKNOWN = -1L
    }

    val hasChapters: Boolean get() = chapters.isNotEmpty() || chaptersUrl.isNotBlank()
}

data class PodcastChapter(val startMs: Long, val title: String)

data class PodcastFeed(
    val subscription: PodcastSubscription,
    val episodes: List<PodcastEpisode>,
    /** Channel description (`<itunes:summary>` / `<description>`), plain text. */
    val description: String = ""
)

/** The cover to show for an episode: its own artwork, else the podcast's. */
fun PodcastEpisode.coverFor(sub: PodcastSubscription): String = imageUrl.ifBlank { sub.imageUrl }

/** RSS / iTunes parsing, JSON storage and the mapping of episodes onto the offline player queue. */
object PodcastCodec {
    const val FOLDER_PREFIX = "podcast:"
    /** Stored position for a finished episode. */
    const val FINISHED = -1L
    /** Episodes kept per podcast: long-running shows have hundreds. */
    const val MAX_EPISODES = 1_000
    /** Episode descriptions in the on-phone cache are shortened, so a big feed stays small. */
    private const val CACHED_DESCRIPTION_CHARS = 400
    private const val SHORT_DESCRIPTION_CHARS = 600
    private const val MAX_PROGRESS = 1000

    /** "Wkrótce · dziś 19:00", "Wkrótce · jutro 8:30", "Wkrótce · 24 gru 19:00" or just "Wkrótce". */
    fun upcomingLabel(scheduledMs: Long, nowMs: Long, zone: ZoneId = ZoneId.systemDefault()): String {
        if (scheduledMs <= 0L) return "Wkrótce"
        val at = Instant.ofEpochMilli(scheduledMs).atZone(zone)
        val today = Instant.ofEpochMilli(nowMs).atZone(zone).toLocalDate()
        val time = "%d:%02d".format(at.hour, at.minute)
        val day = when (ChronoUnit.DAYS.between(today, at.toLocalDate())) {
            0L -> "dziś"
            1L -> "jutro"
            else -> DateTimeFormatter.ofPattern("d MMM", Locale.forLanguageTag("pl-PL")).format(at)
        }
        return "Wkrótce · $day $time"
    }

    fun isPodcastTrack(track: OfflineTrack?): Boolean = track?.folderUriString?.startsWith(FOLDER_PREFIX) == true

    fun feedUrlOf(track: OfflineTrack?): String? =
        track?.folderUriString?.takeIf { it.startsWith(FOLDER_PREFIX) }?.removePrefix(FOLDER_PREFIX)

    /**
     * One YouTube video played from a shared link (e.g. a music video): unlike podcast episodes it
     * may have lyrics. Its "feed" is the video's own page.
     */
    fun isSingleYouTubeVideo(track: OfflineTrack?): Boolean =
        feedUrlOf(track)?.startsWith("https://www.youtube.com/watch") == true

    /** An episode one listens through: skips within it and a speed make sense, shuffle does not. */
    fun isEpisode(track: OfflineTrack?): Boolean = isPodcastTrack(track) && !isSingleYouTubeVideo(track)

    fun toTrack(sub: PodcastSubscription, ep: PodcastEpisode): OfflineTrack = OfflineTrack(
        uriString = ep.audioUrl,
        title = ep.title,
        artist = sub.title,
        album = sub.title,
        folderUriString = FOLDER_PREFIX + sub.feedUrl,
        folderName = sub.title,
        durationMs = ep.durationMs,
        artworkPath = ep.coverFor(sub),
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
    fun encodeEpisodes(feed: PodcastFeed, limit: Int = MAX_EPISODES): String = JSONObject()
        .put("url", feed.subscription.feedUrl)
        .put("title", feed.subscription.title)
        .put("author", feed.subscription.author)
        .put("image", feed.subscription.imageUrl)
        .put("desc", feed.description.take(1_200))
        .put("eps", JSONArray().apply {
            feed.episodes.take(limit).forEach { e ->
                val o = JSONObject().put("g", e.guid).put("t", e.title).put("u", e.audioUrl).put("d", e.pubDateMs).put("l", e.durationMs)
                if (e.chaptersUrl.isNotBlank()) o.put("cu", e.chaptersUrl)
                if (e.transcriptUrl.isNotBlank()) o.put("tr", e.transcriptUrl)
                if (e.chapters.isNotEmpty()) o.put("ch", encodeChapters(e.chapters))
                if (e.imageUrl.isNotBlank()) o.put("im", e.imageUrl)
                if (e.description.isNotBlank()) o.put("ds", e.description.take(CACHED_DESCRIPTION_CHARS))
                if (e.scheduledMs != 0L) o.put("sch", e.scheduledMs)
                put(o)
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
            if (!isEpisodeUrl(audio)) null else PodcastEpisode(
                guid = e.optString("g").ifBlank { audio },
                title = e.optString("t").ifBlank { "Odcinek" },
                audioUrl = audio,
                pubDateMs = e.optLong("d"),
                durationMs = e.optLong("l"),
                chaptersUrl = e.optString("cu").takeIf { isHttpUrl(it) }.orEmpty(),
                transcriptUrl = e.optString("tr").takeIf { isHttpUrl(it) }.orEmpty(),
                chapters = decodeChapters(e.optJSONArray("ch")),
                imageUrl = e.optString("im").takeIf { isHttpUrl(it) }.orEmpty(),
                description = e.optString("ds"),
                scheduledMs = e.optLong("sch")
            )
        }
        PodcastFeed(
            PodcastSubscription(url, o.optString("title").ifBlank { url }, o.optString("author"), o.optString("image")),
            eps,
            o.optString("desc")
        )
    }.getOrNull()

    // ---------- RSS ----------

    /** [wholeDescriptions]: with paragraphs and links, for reading one of them; otherwise shortened to a line of text. */
    fun parseRss(bytes: ByteArray, feedUrl: String, wholeDescriptions: Boolean = false): PodcastFeed? = runCatching {
        val factory = DocumentBuilderFactory.newInstance().apply {
            isNamespaceAware = true
            isExpandEntityReferences = false
            // No DTDs / external entities: a feed is untrusted input.
            quietly { setFeature("http://apache.org/xml/features/disallow-doctype-decl", true) }
            quietly { setFeature("http://xml.org/sax/features/external-general-entities", false) }
            quietly { setFeature("http://xml.org/sax/features/external-parameter-entities", false) }
        }
        val doc = factory.newDocumentBuilder().parse(ByteArrayInputStream(bytes))
        val channel = doc.getElementsByTagName("channel").item(0) as? Element
            ?: return parseAtomFeed(doc.documentElement, feedUrl)
        val title = childText(channel, "title").ifBlank { feedUrl }
        val author = childText(channel, "author", ITUNES_NS).ifBlank { childText(channel, "managingEditor") }
        val image = (firstChild(channel, "image", ITUNES_NS)?.getAttribute("href")).orEmpty()
            .ifBlank { firstChild(channel, "image")?.let { childText(it, "url") }.orEmpty() }
        val sub = PodcastSubscription(feedUrl, title.trim(), author.trim(), image.trim())
        val channelDescription = stripHtml(childText(channel, "summary", ITUNES_NS).ifBlank { childText(channel, "description") }).take(1_200)
        val items = channel.getElementsByTagName("item")
        val episodes = (0 until items.length).mapNotNull { i ->
            val item = items.item(i) as? Element ?: return@mapNotNull null
            val enclosure = firstChild(item, "enclosure") ?: return@mapNotNull null
            val url = enclosure.getAttribute("url").trim()
            val type = enclosure.getAttribute("type")
            if (!isHttpUrl(url) || (type.isNotBlank() && !type.startsWith("audio") && !type.contains("mpeg"))) return@mapNotNull null
            val chaptersUrl = (firstChild(item, "chapters", PODCAST_NS) ?: firstChild(item, "chapters", PODCAST_NS_OLD))?.getAttribute("url")?.trim()?.takeIf { isHttpUrl(it) }.orEmpty()
            val duration = parseDuration(childText(item, "duration", ITUNES_NS))
            // The feed's own chapters first; else the ones typed into the description (before it is shortened).
            val chapters = firstChild(item, "chapters", PSC_NS)?.let { pscChapters(it) }.orEmpty().ifEmpty {
                if (chaptersUrl.isNotBlank()) emptyList()
                else listOf(childText(item, "encoded", CONTENT_NS), childText(item, "description"), childText(item, "summary", ITUNES_NS))
                    .firstNotNullOfOrNull { raw -> DescriptionChapters.parse(raw, duration).takeIf { it.isNotEmpty() } }.orEmpty()
            }
            PodcastEpisode(
                guid = childText(item, "guid").ifBlank { url },
                title = childText(item, "title").ifBlank { "Odcinek" }.trim(),
                audioUrl = url,
                pubDateMs = parseRfc822(childText(item, "pubDate")),
                durationMs = duration,
                description = if (wholeDescriptions) DescriptionText.longest(
                    childText(item, "encoded", CONTENT_NS), childText(item, "description"), childText(item, "summary", ITUNES_NS)
                ) else stripHtml(childText(item, "summary", ITUNES_NS).ifBlank { childText(item, "description") }).take(SHORT_DESCRIPTION_CHARS),
                chaptersUrl = chaptersUrl,
                transcriptUrl = transcriptUrl(item),
                chapters = chapters,
                imageUrl = firstChild(item, "image", ITUNES_NS)?.getAttribute("href")?.trim()?.takeIf { isHttpUrl(it) }.orEmpty()
            )
        }.sortedByDescending { it.pubDateMs }.take(MAX_EPISODES)
        PodcastFeed(sub, episodes, channelDescription)
    }.getOrNull()

    /** An episode may have several transcripts: the one with times that is easiest to read. */
    private fun transcriptUrl(item: Element): String {
        val nodes = item.childNodes
        return (0 until nodes.length).mapNotNull { nodes.item(it) as? Element }
            .filter { (it.localName ?: it.nodeName.substringAfter(':')) == "transcript" && (it.namespaceURI == PODCAST_NS || it.namespaceURI == PODCAST_NS_OLD) }
            .mapNotNull { el ->
                val url = el.getAttribute("url").trim()
                if (!isHttpUrl(url)) null else Transcripts.rank(el.getAttribute("type"), url)?.let { it to url }
            }
            .minByOrNull { it.first }?.second.orEmpty()
    }

    /** Standard Atom podcast feeds (`<feed>` -> `<entry>` -> `<link rel="enclosure" type="audio/...">`). */
    private fun parseAtomFeed(root: Element?, feedUrl: String): PodcastFeed? {
        if (root == null) return null
        val local = root.localName ?: root.nodeName.substringAfter(':')
        if (local != "feed") return null
        val ns = root.namespaceURI
        val title = childText(root, "title", ns).ifBlank { childText(root, "title") }.ifBlank { feedUrl }
        val author = firstChild(root, "author", ns)?.let { childText(it, "name", ns).ifBlank { childText(it, "name") } }.orEmpty()
        val image = childText(root, "logo", ns).ifBlank { childText(root, "icon", ns) }
        val sub = PodcastSubscription(feedUrl, title.trim(), author.trim(), image.trim())
        val entries = root.getElementsByTagNameNS("*", "entry")
        val episodes = (0 until entries.length).mapNotNull { i ->
            val entry = entries.item(i) as? Element ?: return@mapNotNull null
            val links = entry.getElementsByTagNameNS("*", "link")
            var audioUrl = ""
            for (k in 0 until links.length) {
                val link = links.item(k) as? Element ?: continue
                val rel = link.getAttribute("rel").lowercase()
                val type = link.getAttribute("type").lowercase()
                val href = link.getAttribute("href").trim()
                if (rel == "enclosure" && isHttpUrl(href) && (type.isBlank() || type.startsWith("audio") || type.contains("mpeg"))) {
                    audioUrl = href
                    break
                }
            }
            // YouTube channel feed: no enclosure, but a video id the app can play as audio
            val videoId = childText(entry, "videoId", YT_NS)
            var thumbnail = ""
            var ytDescription = ""
            var ytViews = -1L
            if (audioUrl.isBlank() && videoId.isNotBlank()) {
                audioUrl = YouTubeChannels.audioUrlFor(videoId)
                if (!YouTubeChannels.isYouTubeAudio(audioUrl)) return@mapNotNull null
                firstChild(entry, "group", MEDIA_NS)?.let { group ->
                    thumbnail = firstChild(group, "thumbnail", MEDIA_NS)?.getAttribute("url")?.trim()?.takeIf { isHttpUrl(it) }.orEmpty()
                    ytDescription = childText(group, "description", MEDIA_NS)
                    ytViews = firstChild(group, "community", MEDIA_NS)
                        ?.let { firstChild(it, "statistics", MEDIA_NS) }
                        ?.getAttribute("views")?.toLongOrNull() ?: -1L
                }
            }
            if (audioUrl.isBlank()) return@mapNotNull null
            val epTitle = childText(entry, "title", ns).ifBlank { childText(entry, "title") }.ifBlank { "Odcinek" }
            // YouTube marks Shorts by their link; the guid carries that so filters work on cached feeds.
            val isShort = videoId.isNotBlank() && (0 until links.length).any { k ->
                (links.item(k) as? Element)?.getAttribute("href")?.contains("/shorts/") == true
            }
            val guid = if (isShort) "${YouTubeChannels.SHORT_GUID_PREFIX}$videoId" else childText(entry, "id", ns).ifBlank { audioUrl }
            val dateRaw = childText(entry, "published", ns).ifBlank { childText(entry, "updated", ns) }
            val desc = stripHtml(childText(entry, "summary", ns).ifBlank { childText(entry, "content", ns) }.ifBlank { ytDescription }).take(SHORT_DESCRIPTION_CHARS)
            PodcastEpisode(
                guid = guid,
                title = epTitle.trim(),
                audioUrl = audioUrl,
                pubDateMs = parseIso8601(dateRaw),
                description = desc,
                chapters = DescriptionChapters.parse(ytDescription),
                imageUrl = thumbnail,
                // Hardly any views: possibly an announced premiere or live stream (checked on its page).
                scheduledMs = if (ytViews in 0 until YouTubeChannels.UPCOMING_MAX_VIEWS) PodcastEpisode.UPCOMING_UNKNOWN else 0L
            )
        }.sortedByDescending { it.pubDateMs }.take(MAX_EPISODES)
        if (episodes.isEmpty()) return null
        // YouTube feeds have no artwork of their own: the newest video's picture stands in.
        val withCover = if (sub.imageUrl.isBlank()) sub.copy(imageUrl = episodes.firstOrNull { it.imageUrl.isNotBlank() }?.imageUrl.orEmpty()) else sub
        return PodcastFeed(withCover, episodes)
    }

    private fun parseIso8601(raw: String): Long {
        if (raw.isBlank()) return 0L
        val cleaned = raw.trim().replace("Z", "+0000")
        for (pattern in listOf("yyyy-MM-dd'T'HH:mm:ssZ", "yyyy-MM-dd'T'HH:mm:ss.SSSZ", "yyyy-MM-dd'T'HH:mm:ssXXX")) {
            val ms = runCatching { SimpleDateFormat(pattern, Locale.US).parse(cleaned)?.time }.getOrNull()
            if (ms != null) return ms
        }
        return 0L
    }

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

    // ---------- chapters ----------

    private const val MAX_CHAPTERS = 300

    fun encodeChapters(list: List<PodcastChapter>): JSONArray = JSONArray().apply {
        list.forEach { put(JSONObject().put("s", it.startMs).put("t", it.title)) }
    }

    fun decodeChapters(arr: JSONArray?): List<PodcastChapter> {
        if (arr == null) return emptyList()
        return (0 until arr.length()).mapNotNull { i ->
            val o = arr.optJSONObject(i) ?: return@mapNotNull null
            PodcastChapter(o.optLong("s").coerceAtLeast(0L), o.optString("t"))
        }
    }

    /** Podcasting 2.0 chapters file: `{"chapters":[{"startTime":12.5,"title":"…","toc":false}]}`. */
    fun parseChaptersJson(json: String): List<PodcastChapter> = runCatching {
        val arr = JSONObject(json).optJSONArray("chapters") ?: return emptyList()
        (0 until arr.length()).mapNotNull { i ->
            val o = arr.optJSONObject(i) ?: return@mapNotNull null
            if (o.has("toc") && !o.optBoolean("toc", true)) return@mapNotNull null
            val start = o.optDouble("startTime", Double.NaN)
            if (start.isNaN() || start < 0) return@mapNotNull null
            PodcastChapter((start * 1000).toLong(), o.optString("title").trim())
        }.let(::tidyChapters)
    }.getOrDefault(emptyList())

    /** Podlove Simple Chapters: `<psc:chapter start="00:01:02.500" title="…"/>`. */
    private fun pscChapters(parent: Element): List<PodcastChapter> {
        val nodes = parent.childNodes
        val out = mutableListOf<PodcastChapter>()
        for (i in 0 until nodes.length) {
            val el = nodes.item(i) as? Element ?: continue
            if ((el.localName ?: el.nodeName.substringAfter(':')) != "chapter") continue
            val start = parseNormalPlayTime(el.getAttribute("start")) ?: continue
            out += PodcastChapter(start, el.getAttribute("title").trim())
        }
        return tidyChapters(out)
    }

    /** "12", "01:02", "1:02:03" and "1:02:03.250" -> milliseconds; null when it is not a time. */
    fun parseNormalPlayTime(raw: String): Long? {
        val s = raw.trim()
        if (s.isEmpty()) return null
        val parts = s.split(':')
        if (parts.size > 3) return null
        var seconds = 0.0
        for (p in parts) {
            val v = p.toDoubleOrNull() ?: return null
            if (v < 0) return null
            seconds = seconds * 60 + v
        }
        return (seconds * 1000).toLong()
    }

    /** Sorted by start, duplicates of the same start dropped, untitled ones numbered. */
    fun tidyChapters(list: List<PodcastChapter>): List<PodcastChapter> =
        list.sortedBy { it.startMs }
            .distinctBy { it.startMs }
            .take(MAX_CHAPTERS)
            .mapIndexed { i, c -> if (c.title.isBlank()) c.copy(title = "Rozdział ${i + 1}") else c }

    /** Index of the chapter that plays at [positionMs], or -1 before the first one. */
    fun chapterAt(chapters: List<PodcastChapter>, positionMs: Long): Int =
        chapters.indexOfLast { it.startMs <= positionMs }

    // ---------- iTunes directory search ----------

    fun parseItunesSearch(json: String): List<PodcastSubscription> = runCatching {
        val results = JSONObject(json).optJSONArray("results") ?: return emptyList()
        (0 until results.length()).mapNotNull { i ->
            val o = results.optJSONObject(i) ?: return@mapNotNull null
            val feed = o.optString("feedUrl")
            if (!isHttpUrl(feed)) null
            else PodcastSubscription(feed, o.optString("collectionName"), o.optString("artistName"), o.optString("artworkUrl600").ifBlank { o.optString("artworkUrl100") })
        }.distinctBy { it.feedUrl } // Apple sometimes lists the same show twice
    }.getOrDefault(emptyList())

    /** Apple top-chart RSS (`/rss/toppodcasts/…/json`): podcast ids in chart order. */
    fun parseTopChartIds(json: String): List<String> = runCatching {
        val entries = JSONObject(json).optJSONObject("feed")?.optJSONArray("entry") ?: return emptyList()
        (0 until entries.length()).mapNotNull { i ->
            entries.optJSONObject(i)?.optJSONObject("id")?.optJSONObject("attributes")?.optString("im:id")
                ?.takeIf { id -> id.isNotBlank() && id.all { it.isDigit() } }
        }.distinct()
    }.getOrDefault(emptyList())

    /** Lookup results keep the chart order (the lookup API returns them in any order). */
    fun orderByIds(results: List<Pair<String, PodcastSubscription>>, ids: List<String>): List<PodcastSubscription> {
        val byId = results.toMap()
        return ids.mapNotNull { byId[it] }
    }

    fun parseItunesLookup(json: String): List<Pair<String, PodcastSubscription>> = runCatching {
        val results = JSONObject(json).optJSONArray("results") ?: return emptyList()
        (0 until results.length()).mapNotNull { i ->
            val o = results.optJSONObject(i) ?: return@mapNotNull null
            val feed = o.optString("feedUrl")
            val id = o.optLong("collectionId").takeIf { it > 0 }?.toString() ?: return@mapNotNull null
            if (!isHttpUrl(feed)) null
            else id to PodcastSubscription(feed, o.optString("collectionName"), o.optString("artistName"), o.optString("artworkUrl600").ifBlank { o.optString("artworkUrl100") })
        }
    }.getOrDefault(emptyList())

    fun isHttpUrl(url: String): Boolean = url.startsWith("https://") || url.startsWith("http://")

    /** An episode plays from a web address or, for followed YouTube channels, from `ytaudio://<id>`. */
    fun isEpisodeUrl(url: String): Boolean = isHttpUrl(url) || YouTubeChannels.isYouTubeAudio(url)

    private const val ITUNES_NS = "http://www.itunes.com/dtds/podcast-1.0.dtd"
    private const val YT_NS = "http://www.youtube.com/xml/schemas/2015"
    private const val MEDIA_NS = "http://search.yahoo.com/mrss/"
    private const val PODCAST_NS = "https://podcastindex.org/namespace/1.0"
    private const val PODCAST_NS_OLD = "https://github.com/Podcastindex-org/podcast-namespace/blob/main/docs/1.0.md"
    private const val PSC_NS = "http://podlove.org/simple-chapters"
    private const val CONTENT_NS = "http://purl.org/rss/1.0/modules/content/"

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

    fun fetchFeed(feedUrl: String, wholeDescriptions: Boolean = false): PodcastFeed? {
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
                    val out = ByteArrayOutputStream()
                    val buf = ByteArray(16 * 1024)
                    while (true) {
                        val n = input.read(buf)
                        if (n < 0) break
                        out.write(buf, 0, n)
                        if (out.size() > MAX_FEED_BYTES) return null
                    }
                    out.toByteArray()
                }
                return PodcastCodec.parseRss(bytes, feedUrl, wholeDescriptions)
            } finally {
                conn.disconnect()
            }
        }
        return null
    }

    /** A text file, following redirects (also between http and https); null when it fails or is too big. */
    fun fetchText(address: String, maxBytes: Int): String? {
        var url = address
        repeat(5) {
            if (!PodcastCodec.isHttpUrl(url)) return null
            val conn = (URL(url).openConnection() as HttpURLConnection).apply {
                connectTimeout = 8_000
                readTimeout = 15_000
                instanceFollowRedirects = false
                setRequestProperty("User-Agent", AppHttp.USER_AGENT)
            }
            try {
                val code = conn.responseCode
                if (code in 300..399) {
                    url = URL(URL(url), conn.getHeaderField("Location") ?: return null).toString()
                    return@repeat
                }
                return if (code == 200) readCapped(conn, maxBytes) else null
            } finally {
                conn.disconnect()
            }
        }
        return null
    }

    /** Chapters JSON of one episode (small file, size-capped). */
    fun fetchChapters(url: String): List<PodcastChapter> {
        if (!PodcastCodec.isHttpUrl(url)) return emptyList()
        val conn = (URL(url).openConnection() as HttpURLConnection).apply {
            connectTimeout = 8_000
            readTimeout = 10_000
            setRequestProperty("User-Agent", AppHttp.USER_AGENT)
            setRequestProperty("Accept", "application/json+chapters, application/json, */*")
        }
        return try {
            if (conn.responseCode != 200) return emptyList()
            val text = readCapped(conn, 2 * 1024 * 1024) ?: return emptyList()
            PodcastCodec.parseChaptersJson(text)
        } finally {
            conn.disconnect()
        }
    }

    /** Polish top chart of an Apple Podcasts category ([PodcastDirectory]); feed urls via the lookup API. */
    fun topChart(genreId: Int?, limit: Int = 30): List<PodcastSubscription> {
        val genre = genreId?.let { "/genre=$it" }.orEmpty()
        val ids = httpText("https://itunes.apple.com/pl/rss/toppodcasts/limit=$limit$genre/json")
            ?.let(PodcastCodec::parseTopChartIds).orEmpty()
        if (ids.isEmpty()) return emptyList()
        val lookup = httpText("https://itunes.apple.com/lookup?entity=podcast&country=PL&id=" + ids.joinToString(","))
            ?.let(PodcastCodec::parseItunesLookup).orEmpty()
        return PodcastCodec.orderByIds(lookup, ids)
    }

    private fun httpText(url: String): String? {
        val conn = (URL(url).openConnection() as HttpURLConnection).apply {
            connectTimeout = 8_000
            readTimeout = 12_000
            setRequestProperty("User-Agent", AppHttp.USER_AGENT)
        }
        return try {
            if (conn.responseCode != 200) null else readCapped(conn, 4 * 1024 * 1024)
        } finally {
            conn.disconnect()
        }
    }

    private fun readCapped(conn: HttpURLConnection, max: Int): String? = conn.inputStream.use { input ->
        val out = ByteArrayOutputStream()
        val buf = ByteArray(16 * 1024)
        while (true) {
            val n = input.read(buf)
            if (n < 0) break
            out.write(buf, 0, n)
            if (out.size() > max) return null
        }
        out.toString("UTF-8")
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

/** Categories of the Apple Podcasts chart shown in the "Przeglądaj" view. */
object PodcastDirectory {
    data class Category(val genreId: Int?, val label: String)

    val categories = listOf(
        Category(null, "Najpopularniejsze"),
        Category(1489, "Wiadomości"),
        Category(1488, "Kryminalne"),
        Category(1303, "Komedia"),
        Category(1324, "Społeczeństwo"),
        Category(1487, "Historia"),
        Category(1533, "Nauka"),
        Category(1321, "Biznes"),
        Category(1304, "Edukacja"),
        Category(1512, "Zdrowie"),
        Category(1318, "Technologia"),
        Category(1545, "Sport"),
        Category(1301, "Sztuka"),
        Category(1310, "Muzyka"),
        Category(1305, "Dzieci i rodzina")
    )
}
