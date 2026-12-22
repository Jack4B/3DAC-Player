package pl.radiodrive.app.data

import java.net.URLDecoder
import org.json.JSONArray
import org.json.JSONObject
import pl.radiodrive.app.audio.LibrarySearch
import pl.radiodrive.app.model.OfflineTrack

/**
 * One playlist entry. Besides the (device-bound) SAF uri it keeps title/artist/album, so a playlist
 * restored from a backup on another phone, or imported from M3U, can be matched to that library.
 */
data class PlaylistEntry(
    val uri: String,
    val title: String = "",
    val artist: String = "",
    val album: String = "",
    val durationMs: Long = 0L
)

data class UserPlaylist(
    val id: String,
    val name: String,
    val entries: List<PlaylistEntry> = emptyList(),
    val createdAtMs: Long = 0L,
    val updatedAtMs: Long = 0L
)

object PlaylistCodec {
    const val MAX_ENTRIES = 5000

    fun entryOf(track: OfflineTrack) = PlaylistEntry(
        uri = track.uriString,
        title = track.title,
        artist = track.artist,
        album = track.album,
        durationMs = track.durationMs
    )

    fun encode(playlists: List<UserPlaylist>): String = JSONArray().apply {
        playlists.forEach { p ->
            put(JSONObject().apply {
                put("id", p.id)
                put("name", p.name)
                put("createdAt", p.createdAtMs)
                put("updatedAt", p.updatedAtMs)
                put("entries", JSONArray().apply {
                    p.entries.forEach { e ->
                        put(JSONObject().apply {
                            put("uri", e.uri)
                            put("title", e.title)
                            put("artist", e.artist)
                            put("album", e.album)
                            put("durationMs", e.durationMs)
                        })
                    }
                })
            })
        }
    }.toString()

    fun decode(json: String): List<UserPlaylist> {
        if (json.isBlank()) return emptyList()
        val arr = runCatching { JSONArray(json) }.getOrNull() ?: return emptyList()
        return (0 until arr.length()).mapNotNull { i ->
            val o = arr.optJSONObject(i) ?: return@mapNotNull null
            val id = o.optString("id").ifBlank { return@mapNotNull null }
            val entriesArr = o.optJSONArray("entries") ?: JSONArray()
            UserPlaylist(
                id = id,
                name = o.optString("name").ifBlank { "Playlista" },
                createdAtMs = o.optLong("createdAt"),
                updatedAtMs = o.optLong("updatedAt"),
                entries = (0 until minOf(entriesArr.length(), MAX_ENTRIES)).mapNotNull { j ->
                    val e = entriesArr.optJSONObject(j) ?: return@mapNotNull null
                    PlaylistEntry(
                        uri = e.optString("uri"),
                        title = e.optString("title"),
                        artist = e.optString("artist"),
                        album = e.optString("album"),
                        durationMs = e.optLong("durationMs")
                    )
                }
            )
        }
    }

    /**
     * Resolves entries against the current library: exact uri, then file name / path suffix,
     * then normalised "artist + title". Unresolvable entries are dropped (and counted by the caller).
     */
    fun resolve(entries: List<PlaylistEntry>, library: List<OfflineTrack>): List<OfflineTrack> =
        resolveEach(entries, library).filterNotNull()

    /** Like [resolve] but keeps positions: null where an entry has no match in the library. */
    fun resolveEach(entries: List<PlaylistEntry>, library: List<OfflineTrack>): List<OfflineTrack?> {
        if (entries.isEmpty()) return emptyList()
        if (library.isEmpty()) return entries.map { null }
        val byUri = library.associateBy { it.uriString }
        val byFileName = library.groupBy { it.fileName.lowercase() }
        val byArtistTitle = library.groupBy { key(it.artist, it.title) }
        val byTitle = library.groupBy { LibrarySearch.normalize(it.title) }
        return entries.map { e ->
            byUri[e.uri]
                ?: fileNameOf(e.uri)?.let { byFileName[it.lowercase()]?.firstOrNull() }
                ?: byArtistTitle[key(e.artist, e.title)]?.firstOrNull()
                ?: if (e.artist.isBlank() && e.title.isNotBlank()) byTitle[LibrarySearch.normalize(e.title)]?.firstOrNull() else null
        }
    }

    private fun key(artist: String, title: String) = LibrarySearch.normalize(artist) + "\u0001" + LibrarySearch.normalize(title)

    /** Last path segment of a file path, URL or SAF document uri ("primary:Music/a/b.flac"). */
    fun fileNameOf(uriOrPath: String): String? {
        val decoded = runCatching { URLDecoder.decode(uriOrPath.replace("+", "%2B"), "UTF-8") }.getOrDefault(uriOrPath)
        val name = decoded.substringAfterLast('/').substringAfterLast('\\').substringAfterLast(':')
        return name.takeIf { it.contains('.') && it.length > 2 }
    }

    // ------------------------------------------------------------------ M3U

    fun toM3u(name: String, tracks: List<OfflineTrack>): String = buildString {
        append("#EXTM3U\n")
        append("#PLAYLIST:").append(name.replace('\n', ' ')).append('\n')
        tracks.forEach { t ->
            val secs = if (t.durationMs > 0) t.durationMs / 1000 else -1
            val label = listOf(t.artist, t.title).filter { it.isNotBlank() }.joinToString(" - ")
            append("#EXTINF:").append(secs).append(',').append(label.replace('\n', ' ')).append('\n')
            // Relative-friendly path: sub folder + file name works for players that open the
            // playlist next to the music; the full uri is kept in a comment for this app.
            append("#3DAC-URI:").append(t.uriString).append('\n')
            val rel = listOf(t.subFolderName, t.fileName).filter { it.isNotBlank() }.joinToString("/")
            append(rel.ifBlank { t.fileName }).append('\n')
        }
    }

    data class M3uParse(val name: String, val entries: List<PlaylistEntry>)

    fun parseM3u(text: String, fallbackName: String): M3uParse {
        var name = fallbackName
        val entries = ArrayList<PlaylistEntry>()
        var pendingArtist = ""
        var pendingTitle = ""
        var pendingDuration = 0L
        var pendingUri = ""
        text.removePrefix("\uFEFF").lineSequence().map { it.trim() }.forEach { line ->
            when {
                line.isEmpty() -> Unit
                line.startsWith("#PLAYLIST:", ignoreCase = true) -> name = line.substringAfter(':').trim().ifBlank { name }
                line.startsWith("#EXTINF:", ignoreCase = true) -> {
                    val body = line.substringAfter(':')
                    pendingDuration = body.substringBefore(',').trim().substringBefore(' ').toLongOrNull()?.takeIf { it > 0 }?.times(1000) ?: 0L
                    val label = body.substringAfter(',', "").trim()
                    if (label.contains(" - ")) {
                        pendingArtist = label.substringBefore(" - ").trim()
                        pendingTitle = label.substringAfter(" - ").trim()
                    } else {
                        pendingArtist = ""
                        pendingTitle = label
                    }
                }
                line.startsWith("#3DAC-URI:") -> pendingUri = line.substringAfter(':')
                line.startsWith("#") -> Unit
                else -> {
                    if (entries.size < MAX_ENTRIES) {
                        entries += PlaylistEntry(
                            uri = pendingUri.ifBlank { line },
                            title = pendingTitle.ifBlank { fileNameOf(line)?.substringBeforeLast('.').orEmpty() },
                            artist = pendingArtist,
                            durationMs = pendingDuration
                        )
                    }
                    pendingArtist = ""; pendingTitle = ""; pendingDuration = 0L; pendingUri = ""
                }
            }
        }
        return M3uParse(name, entries)
    }
}
