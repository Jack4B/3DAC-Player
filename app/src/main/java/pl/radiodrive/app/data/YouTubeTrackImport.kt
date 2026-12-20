package pl.radiodrive.app.data

import org.w3c.dom.Element
import pl.radiodrive.app.audio.LibrarySearch
import pl.radiodrive.app.model.OfflineTrack
import pl.radiodrive.app.util.AppHttp
import pl.radiodrive.app.util.quietly
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.net.HttpURLConnection
import java.net.URI
import java.net.URL
import javax.xml.parsers.DocumentBuilderFactory

/** One song the user wants, as YouTube (or a pasted list) names it. */
data class WantedTrack(
    val artist: String,
    val title: String,
    /** YouTube video id, when the source had one. A blank title means "look the id up first". */
    val videoId: String = ""
) {
    val label: String get() = listOf(artist, title).filter { it.isNotBlank() }.joinToString(" – ").ifBlank { videoId }
}

/** Result of matching one [WantedTrack] against the local library. */
data class TrackMatch(val wanted: WantedTrack, val track: OfflineTrack?, val confidence: Int) {
    val found: Boolean get() = track != null
}

/** What a CSV file, a pasted text or a link turned into, before any network lookup. */
data class ParsedTrackList(
    val name: String = "",
    val tracks: List<WantedTrack> = emptyList(),
    /** YouTube / YouTube Music playlist ids found in pasted links. */
    val playlistIds: List<String> = emptyList()
)

/** Progress and result of one import, shown in the "Import z YouTube" sheet. */
data class YouTubeImportState(
    val working: Boolean = false,
    val stage: String = "",
    val progress: Int = 0,
    val total: Int = 0,
    val name: String = "",
    val matches: List<TrackMatch> = emptyList(),
    /** Videos YouTube would not name (private, removed) or that were over the lookup limit. */
    val unnamed: Int = 0,
    val note: String = "",
    val error: String = ""
) {
    val hasResult: Boolean get() = !working && matches.isNotEmpty()
    val foundCount: Int get() = matches.count { it.found }
    val missing: List<TrackMatch> get() = matches.filterNot { it.found }
}

/**
 * Imports a YouTube / YouTube Music playlist as a list of song names and matches it to music files
 * the user already has. No audio is ever downloaded from YouTube: the app reads only titles, from
 * a Google Takeout CSV, a pasted list, or YouTube's public oEmbed and playlist-feed endpoints.
 */
object YouTubeTrackImport {
    const val MAX_TRACKS = 1000
    /** Video ids are looked up one by one over oEmbed; keep a playlist import polite. */
    const val MAX_LOOKUPS = 400

    private val VIDEO_ID = Regex("""^[A-Za-z0-9_-]{11}$""")
    private val PLAYLIST_ID = Regex("""^[A-Za-z0-9_-]{12,64}$""")
    private val SEPARATORS = listOf(" - ", " – ", " — ", " -- ", " ~ ", "\t")
    private val LEADING_NUMBER = Regex("""^\s*\d{1,4}\s*[.)\]:-]\s*""")
    private val BRACKETS = Regex("""[\[(【][^\])】]{0,80}[\])】]""")
    private val NOISE = Regex(
        """\b(official|oficjaln\w*|video|teledysk|clip|audio|lyrics?|tekst|visuali[sz]er|hd|hq|4k|mv|m/v|remaster\w*|""" +
            """explicit|topic|full album|music video|lyric video|napisy|prod\.?.*)\b""",
        RegexOption.IGNORE_CASE
    )
    private val TRAILING_NOISE = Regex(
        """\s*[-|•]?\s*(official\s+(music\s+)?(video|audio|lyric video|visuali[sz]er)|""" +
            """teledysk|oficjalny teledysk|lyrics?|tekst|audio|hd|4k)\s*$""",
        RegexOption.IGNORE_CASE
    )
    private val FEAT = Regex("""\s+(feat\.?|ft\.?|featuring)\s+.*$""", RegexOption.IGNORE_CASE)
    private val CHANNEL_SUFFIX = Regex("""(\s*-\s*topic|vevo|\s+official|\s+oficjalny|\s+music|\s+tv)$""", RegexOption.IGNORE_CASE)
    private val NON_ALNUM = Regex("""[^a-z0-9]+""")

    // ------------------------------------------------------------------ titles

    /** "Artist - Song (Official Video) [HD]" -> "Artist - Song". */
    fun cleanVideoTitle(raw: String): String {
        var t = raw.trim()
        t = BRACKETS.replace(t) { m -> if (NOISE.containsMatchIn(m.value)) " " else m.value }
        // "Song | Album 2020 | Label" -> keep the first part when it already names artist and title
        if (t.contains(" | ")) {
            val first = t.substringBefore(" | ").trim()
            if (first.length >= 3) t = first
        }
        repeat(2) { t = TRAILING_NOISE.replace(t, "") }
        return t.replace(Regex("\\s+"), " ").trim().trim('-', '|', '•', ' ')
    }

    /** "Artist - Topic", "ArtistVEVO", "Artist Official" -> "Artist". */
    fun cleanChannelName(raw: String): String {
        var c = raw.trim()
        repeat(3) { c = CHANNEL_SUFFIX.replace(c, "").trim() }
        return c
    }

    /** Splits a YouTube title into artist and song; falls back to the channel name for the artist. */
    fun fromVideo(title: String, channel: String, videoId: String = ""): WantedTrack {
        val cleaned = cleanVideoTitle(title)
        val sep = SEPARATORS.firstOrNull { cleaned.contains(it) }
        return if (sep != null) {
            WantedTrack(cleaned.substringBefore(sep).trim(), cleaned.substringAfter(sep).trim(), videoId)
        } else {
            WantedTrack(cleanChannelName(channel), cleaned, videoId)
        }
    }

    // ------------------------------------------------------------------ pasted text

    /**
     * One entry per line: a YouTube / YouTube Music video link, a playlist link, or "Artist - Title".
     * Numbering ("1.", "01)") and empty lines are ignored.
     */
    fun parseText(text: String): ParsedTrackList {
        val tracks = ArrayList<WantedTrack>()
        val playlists = LinkedHashSet<String>()
        text.removePrefix("\uFEFF").lineSequence().map { it.trim() }.filter { it.isNotEmpty() }.forEach { line ->
            if (tracks.size >= MAX_TRACKS) return@forEach
            val url = YouTubeLinkResolver.extractFirstUrl(line)
            if (url != null && YouTubeLinkResolver.isYouTubeUrl(url)) {
                val videoId = YouTubeLinkResolver.extractVideoId(url)
                val listId = playlistIdOf(url)
                when {
                    listId != null && (videoId == null || isPlaylistPage(url)) -> playlists += listId
                    videoId != null -> tracks += WantedTrack("", "", videoId)
                }
                return@forEach
            }
            if (url != null) return@forEach // some other site: nothing to read
            val entry = LEADING_NUMBER.replace(line, "").trim()
            if (entry.isEmpty()) return@forEach
            val sep = SEPARATORS.firstOrNull { entry.contains(it) }
            tracks += if (sep != null) {
                WantedTrack(entry.substringBefore(sep).trim(), cleanVideoTitle(entry.substringAfter(sep)))
            } else {
                WantedTrack("", cleanVideoTitle(entry))
            }
        }
        return ParsedTrackList(tracks = tracks, playlistIds = playlists.toList())
    }

    fun playlistIdOf(url: String): String? {
        val uri = runCatching { URI(url.trim()) }.getOrNull() ?: return null
        val id = uri.rawQuery.orEmpty().split('&')
            .firstOrNull { it.substringBefore('=') == "list" }
            ?.substringAfter('=', "")
            ?.trim()
        // "RD…" are auto-generated mixes: personal and endless, with no public feed
        return id?.takeIf { PLAYLIST_ID.matches(it) && !it.startsWith("RD") }
    }

    /** A shared link that is a whole playlist (not a single video playing inside one). */
    fun isPlaylistShare(url: String): Boolean =
        YouTubeLinkResolver.isYouTubeUrl(url) && playlistIdOf(url) != null &&
            (isPlaylistPage(url) || YouTubeLinkResolver.extractVideoId(url) == null)

    private fun isPlaylistPage(url: String): Boolean =
        runCatching { URI(url).path.orEmpty().trim('/').equals("playlist", ignoreCase = true) }.getOrDefault(false)

    // ------------------------------------------------------------------ CSV (Google Takeout and friends)

    /**
     * Reads the CSV files Google Takeout exports for YouTube and YouTube Music:
     * playlist files (a "Video ID" column, optionally after a playlist header block) and
     * "music library songs.csv" (Song Title / Artist Name 1). Other exports with a title and an
     * artist column (e.g. "Track Name", "Artist Name(s)") work too.
     */
    fun parseCsv(text: String, fallbackName: String): ParsedTrackList {
        val rows = csvRows(text.removePrefix("\uFEFF"))
        var name = ""
        val tracks = ArrayList<WantedTrack>()
        var header: List<String>? = null
        var playlistHeader: List<String>? = null
        for (row in rows) {
            if (row.all { it.isBlank() }) {
                header = null
                continue
            }
            val lower = row.map { it.trim().lowercase() }
            val looksLikeHeader = lower.any { it in VIDEO_ID_COLUMNS || it in TITLE_COLUMNS || it == "playlist id" }
            if (header == null && playlistHeader == null && looksLikeHeader) {
                if ("playlist id" in lower && lower.none { it in VIDEO_ID_COLUMNS }) playlistHeader = lower else header = lower
                continue
            }
            val ph = playlistHeader
            if (ph != null) {
                val titleIdx = ph.indexOfFirst { it == "title" || it.startsWith("playlist title") }
                if (titleIdx >= 0) name = row.getOrNull(titleIdx)?.trim().orEmpty()
                playlistHeader = null
                continue
            }
            val h = header ?: continue
            if (tracks.size >= MAX_TRACKS) break
            val idIdx = h.indexOfFirst { it in VIDEO_ID_COLUMNS }
            val titleIdx = h.indexOfFirst { it in TITLE_COLUMNS }
            val artistIdx = h.indexOfFirst { it in ARTIST_COLUMNS }
            val videoId = row.getOrNull(idIdx)?.trim()?.takeIf { VIDEO_ID.matches(it) }.orEmpty()
            val title = row.getOrNull(titleIdx)?.trim().orEmpty()
            // Takeout puts each artist in its own column; other exports join them with ";"
            val artist = row.getOrNull(artistIdx)?.trim().orEmpty().substringBefore(';').trim()
            when {
                title.isNotBlank() -> tracks += WantedTrack(artist, cleanVideoTitle(title), videoId)
                videoId.isNotBlank() -> tracks += WantedTrack("", "", videoId)
            }
        }
        return ParsedTrackList(name = name.ifBlank { fallbackName }, tracks = tracks.distinct())
    }

    private val VIDEO_ID_COLUMNS = setOf("video id", "video_id", "videoid")
    private val TITLE_COLUMNS = setOf("song title", "track name", "track title", "title", "tytuł", "tytul", "song", "name")
    private val ARTIST_COLUMNS = setOf("artist name 1", "artist name(s)", "artist name", "artist", "artists", "wykonawca", "artist names")

    /** Minimal RFC 4180 reader: quoted fields, doubled quotes, commas and newlines inside quotes. */
    internal fun csvRows(text: String): List<List<String>> {
        val rows = ArrayList<List<String>>()
        var row = ArrayList<String>()
        val field = StringBuilder()
        var quoted = false
        var i = 0
        while (i < text.length) {
            val c = text[i]
            when {
                quoted && c == '"' && i + 1 < text.length && text[i + 1] == '"' -> { field.append('"'); i++ }
                c == '"' -> quoted = !quoted
                !quoted && c == ',' -> { row += field.toString(); field.clear() }
                !quoted && (c == '\n' || c == '\r') -> {
                    if (c == '\r' && i + 1 < text.length && text[i + 1] == '\n') i++
                    row += field.toString(); field.clear()
                    rows += row; row = ArrayList()
                }
                else -> field.append(c)
            }
            i++
        }
        if (field.isNotEmpty() || row.isNotEmpty()) { row += field.toString(); rows += row }
        return rows
    }

    // ------------------------------------------------------------------ YouTube playlist feed

    /** Public playlist feed: title plus the first entries of the playlist (YouTube serves about 15). */
    fun parsePlaylistFeed(bytes: ByteArray): ParsedTrackList? = runCatching {
        val factory = DocumentBuilderFactory.newInstance().apply {
            isNamespaceAware = true
            isExpandEntityReferences = false
            quietly { setFeature("http://apache.org/xml/features/disallow-doctype-decl", true) }
            quietly { setFeature("http://xml.org/sax/features/external-general-entities", false) }
        }
        val root = factory.newDocumentBuilder().parse(ByteArrayInputStream(bytes)).documentElement
        if ((root.localName ?: root.nodeName) != "feed") return null
        val name = directChildText(root, "title")
        val entries = root.getElementsByTagNameNS("*", "entry")
        val tracks = (0 until entries.length).mapNotNull { i ->
            val e = entries.item(i) as? Element ?: return@mapNotNull null
            val title = directChildText(e, "title")
            val videoId = directChildText(e, "videoId")
            val channel = (e.getElementsByTagNameNS("*", "author").item(0) as? Element)?.let { directChildText(it, "name") }.orEmpty()
            if (title.isBlank()) null else fromVideo(title, channel, videoId)
        }
        ParsedTrackList(name = name, tracks = tracks)
    }.getOrNull()

    private fun directChildText(parent: Element, localName: String): String {
        val kids = parent.childNodes
        for (i in 0 until kids.length) {
            val n = kids.item(i) as? Element ?: continue
            if ((n.localName ?: n.nodeName.substringAfter(':')) == localName) return n.textContent.trim()
        }
        return ""
    }

    fun fetchPlaylist(playlistId: String): ParsedTrackList? {
        val conn = (URL("https://www.youtube.com/feeds/videos.xml?playlist_id=$playlistId").openConnection() as HttpURLConnection).apply {
            connectTimeout = 8_000
            readTimeout = 12_000
            setRequestProperty("User-Agent", AppHttp.USER_AGENT)
            setRequestProperty("Accept", "application/atom+xml, application/xml, text/xml")
        }
        return try {
            if (conn.responseCode != 200) return null
            val bytes = conn.inputStream.use { input ->
                val out = ByteArrayOutputStream()
                val buf = ByteArray(16 * 1024)
                while (true) {
                    val n = input.read(buf)
                    if (n < 0) break
                    out.write(buf, 0, n)
                    if (out.size() > 2 * 1024 * 1024) return null
                }
                out.toByteArray()
            }
            parsePlaylistFeed(bytes)
        } finally {
            conn.disconnect()
        }
    }

    /** Title and channel of one video over the official oEmbed endpoint; null if private or removed. */
    fun lookupVideo(videoId: String): WantedTrack? {
        val meta = YouTubeLinkResolver.fetchMetadata("https://www.youtube.com/watch?v=$videoId") ?: return null
        if (meta.title.isBlank()) return null
        return fromVideo(meta.title, meta.authorName, videoId)
    }

    // ------------------------------------------------------------------ matching

    private class Indexed(val track: OfflineTrack, val title: Set<String>, val titleKey: String, val artist: Set<String>, val artistKey: String)

    private fun tokens(s: String): Set<String> =
        NON_ALNUM.split(LibrarySearch.normalize(s)).filter { it.isNotEmpty() }.toSet()

    private fun key(s: String): String = NON_ALNUM.replace(LibrarySearch.normalize(s), "")

    /** Song title without "(Remastered 2011)", "[Radio Edit]", "feat. X" so tags and YouTube titles compare. */
    private fun coreTitle(s: String): String =
        FEAT.replace(BRACKETS.replace(cleanVideoTitle(s), " "), "").trim().ifBlank { s }

    private fun dice(a: Set<String>, b: Set<String>): Double {
        if (a.isEmpty() || b.isEmpty()) return 0.0
        val common = a.count { it in b }
        return 2.0 * common / (a.size + b.size)
    }

    private fun titleSimilarity(wantedKey: String, wanted: Set<String>, c: Indexed): Double = when {
        wantedKey.isNotEmpty() && wantedKey == c.titleKey -> 1.0
        else -> {
            val d = dice(wanted, c.title)
            val (small, big) = if (wanted.size <= c.title.size) wanted to c.title else c.title to wanted
            // "Song" vs "Song (Radio Edit)": every word of a two-word-or-longer title is there
            if (small.size >= 2 && big.containsAll(small)) maxOf(d, 0.85) else d
        }
    }

    private fun artistSimilarity(wantedKey: String, wanted: Set<String>, c: Indexed): Double = when {
        wantedKey.isEmpty() || c.artistKey.isEmpty() -> 0.0
        wantedKey == c.artistKey -> 1.0
        wantedKey.length >= 3 && (c.artistKey.contains(wantedKey) || wantedKey.contains(c.artistKey) && c.artistKey.length >= 3) -> 0.9
        else -> dice(wanted, c.artist)
    }

    /**
     * Best library file for each wanted song, or null. Confidence is 0–100; an artist that matches
     * is required unless the song title is exact and unique in the library (YouTube channels of
     * labels and "Topic" pages often do not name the artist).
     */
    fun match(wanted: List<WantedTrack>, library: List<OfflineTrack>): List<TrackMatch> {
        if (library.isEmpty()) return wanted.map { TrackMatch(it, null, 0) }
        val indexed = library.map { t ->
            val core = coreTitle(t.title)
            Indexed(t, tokens(core), key(core), tokens(t.artist), key(t.artist))
        }
        val byToken = HashMap<String, MutableList<Int>>()
        indexed.forEachIndexed { i, ix -> ix.title.forEach { byToken.getOrPut(it) { ArrayList() } += i } }
        val titleKeyCount = indexed.groupingBy { it.titleKey }.eachCount()

        return wanted.map { w ->
            if (w.title.isBlank()) return@map TrackMatch(w, null, 0)
            // Try "Artist - Title" and the swapped "Title - Artist" some uploads use.
            val orientations = listOf(w.artist to w.title, w.title to w.artist).filter { it.second.isNotBlank() }
            var best: Indexed? = null
            var bestScore = 0.0
            for ((artist, title) in orientations) {
                val core = coreTitle(title)
                val tTokens = tokens(core)
                val tKey = key(core)
                val aTokens = tokens(artist)
                val aKey = key(artist)
                val candidates = tTokens.flatMap { byToken[it].orEmpty() }.toSet()
                for (ci in candidates) {
                    val c = indexed[ci]
                    val ts = titleSimilarity(tKey, tTokens, c)
                    if (ts < 0.75) continue
                    val asim = artistSimilarity(aKey, aTokens, c)
                    val score = when {
                        asim >= 0.5 -> 0.65 * ts + 0.35 * asim
                        // unknown or unrelated artist: only an exact, unique title is good enough
                        ts == 1.0 && (titleKeyCount[c.titleKey] ?: 0) == 1 && tKey.length >= 4 -> 0.7
                        else -> 0.0
                    }
                    if (score > bestScore) {
                        bestScore = score
                        best = c
                    }
                }
            }
            if (best != null && bestScore >= 0.7) TrackMatch(w, best.track, (bestScore * 100).toInt().coerceAtMost(100))
            else TrackMatch(w, null, 0)
        }
    }
}
