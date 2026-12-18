package pl.radiodrive.app.data

import pl.radiodrive.app.model.OfflineFolder
import pl.radiodrive.app.model.OfflineGroup
import pl.radiodrive.app.model.OfflineSortOrder
import pl.radiodrive.app.model.OfflineTrack

/**
 * Pure Kotlin organizer for large multi-folder offline audio libraries.
 * Supports grouping by Albums, Artists, Folders, Singles, and All Tracks,
 * carrying cached cover art paths into Spotify/Tidal-style tiles.
 */
object OfflineLibraryOrganizer {

    private const val UNKNOWN_ARTIST = "Nieznany wykonawca"

    fun allTracks(folders: List<OfflineFolder>): List<OfflineTrack> =
        folders.flatMap { it.tracks }

    fun filterTracks(tracks: List<OfflineTrack>, query: String): List<OfflineTrack> {
        val q = query.trim().lowercase()
        if (q.isEmpty()) return tracks
        return tracks.filter { t ->
            t.title.lowercase().contains(q) ||
                t.artist.lowercase().contains(q) ||
                t.album.lowercase().contains(q) ||
                t.folderName.lowercase().contains(q) ||
                t.subFolderName.lowercase().contains(q)
        }
    }

    fun sortFolders(
        folders: List<OfflineFolder>,
        sortOrder: OfflineSortOrder,
        query: String
    ): List<OfflineFolder> {
        val q = query.trim().lowercase()
        val filtered = if (q.isEmpty()) {
            folders
        } else {
            folders.mapNotNull { folder ->
                if (folder.displayName.lowercase().contains(q)) {
                    folder
                } else {
                    val matchingTracks = filterTracks(folder.tracks, q)
                    if (matchingTracks.isNotEmpty()) folder.copy(tracks = matchingTracks) else null
                }
            }
        }
        return when (sortOrder) {
            OfflineSortOrder.NAME_DESC -> filtered.sortedByDescending { it.displayName.lowercase() }
            OfflineSortOrder.COUNT_DESC -> filtered.sortedByDescending { it.trackCount }
            else -> filtered.sortedBy { it.displayName.lowercase() }
        }
    }

    fun groupByArtists(
        tracks: List<OfflineTrack>,
        sortOrder: OfflineSortOrder
    ): List<OfflineGroup> {
        val grouped = tracks.groupBy { normalizeArtist(it.artist) }
        val groups = grouped.map { (artist, list) ->
            val albumCount = list.map { it.album.trim() }.filter { it.isNotEmpty() }.distinct().size
            val sortedTracks = list.sortedWith(
                compareBy<OfflineTrack>({ it.album.lowercase() }, { it.trackNumber }, { it.title.lowercase() })
            )
            val subtitle = buildString {
                append("${list.size} ")
                append(polishTrackPlural(list.size))
                if (albumCount > 0) {
                    append(" · $albumCount ")
                    append(if (albumCount == 1) "album" else "albumy")
                }
            }
            OfflineGroup(
                id = "artist:$artist",
                title = artist,
                subtitle = subtitle,
                tracks = sortedTracks,
                artworkPath = sortedTracks.firstOrNull { it.artworkPath.isNotBlank() }?.artworkPath ?: ""
            )
        }
        return sortGroups(groups, sortOrder)
    }

    fun groupByAlbums(
        tracks: List<OfflineTrack>,
        sortOrder: OfflineSortOrder
    ): List<OfflineGroup> {
        val candidates = tracks.filter { t ->
            val albumClean = t.album.trim()
            albumClean.isNotEmpty() && !looksLikeSingleMarker(albumClean)
        }
        val grouped = candidates.groupBy { it.album.trim().lowercase() }
        val groups = grouped.values
            .filter { it.size >= 2 }
            .map { list ->
                val albumTitle = list.first().album.trim()
                val artists = list.map { normalizeArtist(it.artist) }.distinct()
                val artistLabel = if (artists.size == 1) artists.first() else "Różni wykonawcy"
                val sortedTracks = list.sortedWith(
                    compareBy<OfflineTrack>(
                        { if (it.trackNumber > 0) it.trackNumber else Int.MAX_VALUE },
                        { it.title.lowercase() }
                    )
                )
                OfflineGroup(
                    id = "album:${albumTitle.lowercase()}",
                    title = albumTitle,
                    subtitle = "$artistLabel · ${list.size} ${polishTrackPlural(list.size)}",
                    tracks = sortedTracks,
                    artworkPath = sortedTracks.firstOrNull { it.artworkPath.isNotBlank() }?.artworkPath ?: ""
                )
            }
        return sortGroups(groups, sortOrder)
    }

    fun extractSingles(
        tracks: List<OfflineTrack>,
        sortOrder: OfflineSortOrder
    ): List<OfflineTrack> {
        val albumCounts = tracks
            .map { it.album.trim().lowercase() }
            .filter { it.isNotEmpty() }
            .groupingBy { it }
            .eachCount()

        val singles = tracks.filter { t ->
            val albumKey = t.album.trim().lowercase()
            albumKey.isEmpty() ||
                looksLikeSingleMarker(albumKey) ||
                looksLikeSingleMarker(t.folderName) ||
                looksLikeSingleMarker(t.subFolderName) ||
                (albumCounts[albumKey] ?: 0) == 1
        }
        return sortTracks(singles, sortOrder)
    }

    fun sortTracks(
        tracks: List<OfflineTrack>,
        sortOrder: OfflineSortOrder
    ): List<OfflineTrack> {
        return when (sortOrder) {
            OfflineSortOrder.NAME_ASC -> tracks.sortedBy { it.title.lowercase() }
            OfflineSortOrder.NAME_DESC -> tracks.sortedByDescending { it.title.lowercase() }
            OfflineSortOrder.ARTIST_ASC -> tracks.sortedWith(
                compareBy({ normalizeArtist(it.artist).lowercase() }, { it.album.lowercase() }, { it.title.lowercase() })
            )
            OfflineSortOrder.ALBUM_ASC -> tracks.sortedWith(
                compareBy({ it.album.ifBlank { "zzz" }.lowercase() }, { it.trackNumber }, { it.title.lowercase() })
            )
            OfflineSortOrder.DURATION_DESC -> tracks.sortedByDescending { it.durationMs }
            OfflineSortOrder.COUNT_DESC -> tracks.sortedBy { it.title.lowercase() }
        }
    }

    private fun sortGroups(
        groups: List<OfflineGroup>,
        sortOrder: OfflineSortOrder
    ): List<OfflineGroup> {
        return when (sortOrder) {
            OfflineSortOrder.NAME_DESC -> groups.sortedByDescending { it.title.lowercase() }
            OfflineSortOrder.COUNT_DESC -> groups.sortedByDescending { it.trackCount }
            OfflineSortOrder.ARTIST_ASC -> groups.sortedBy { it.subtitle.lowercase() }
            OfflineSortOrder.DURATION_DESC -> groups.sortedByDescending { g -> g.tracks.sumOf { it.durationMs } }
            else -> groups.sortedBy { it.title.lowercase() }
        }
    }

    private fun normalizeArtist(raw: String): String =
        raw.trim().ifBlank { UNKNOWN_ARTIST }

    private fun looksLikeSingleMarker(text: String): Boolean {
        val lower = text.lowercase()
        return lower == "single" ||
            lower == "singles" ||
            lower.contains("single") ||
            lower.contains("singiel") ||
            lower.contains("luźne") ||
            lower.contains("luzne")
    }

    private fun polishTrackPlural(count: Int): String {
        val mod10 = count % 10
        val mod100 = count % 100
        return when {
            count == 1 -> "utwór"
            mod10 in 2..4 && mod100 !in 12..14 -> "utwory"
            else -> "utworów"
        }
    }
}
