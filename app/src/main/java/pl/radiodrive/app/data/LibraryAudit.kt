package pl.radiodrive.app.data

import pl.radiodrive.app.model.OfflineTrack
import java.text.Normalizer
import java.util.Locale

/** One album (folder + album tag) without any cover art. */
data class AuditAlbum(val title: String, val artist: String, val tracks: List<OfflineTrack>)

/** Findings of a library audit. */
data class LibraryAuditReport(
    /** Same song more than once (same artist and title, similar length). */
    val duplicates: List<List<OfflineTrack>> = emptyList(),
    val missingArtwork: List<AuditAlbum> = emptyList(),
    /** No artist, no album, or a placeholder title such as "Track 01". */
    val missingTags: List<OfflineTrack> = emptyList(),
    /** Length unknown: the file could not be read. */
    val unreadable: List<OfflineTrack> = emptyList(),
    /** Lossy files below 128 kbps. */
    val lowQuality: List<OfflineTrack> = emptyList()
) {
    val issueCount: Int get() = duplicates.sumOf { it.size - 1 } + missingArtwork.size + missingTags.size + unreadable.size + lowQuality.size
}

object LibraryAudit {
    private val LOSSY = setOf("mp3", "aac", "m4a", "ogg", "opus", "wma")
    private const val DUPLICATE_LENGTH_TOLERANCE_MS = 3_000L
    /** "Track 01", "Utwór 3", "07" and similar placeholder titles. */
    private val GENERIC_TITLE = Regex("(?i)^(track|utw[oó]r|audio|nagranie|unknown)?[ _-]*\\d{0,3}$")

    /** Lowercase, no accents, no "(Remastered …)" / "[Live]" style suffixes, no punctuation. */
    fun normalize(s: String): String {
        val noBrackets = s.replace(Regex("[(\\[][^)\\]]*[)\\]]"), " ")
        val ascii = Normalizer.normalize(noBrackets, Normalizer.Form.NFD).replace(Regex("\\p{M}+"), "")
            .replace('ł', 'l').replace('Ł', 'L')
        return ascii.lowercase(Locale.ROOT).replace(Regex("[^\\p{L}\\p{N}]+"), " ").trim()
    }

    fun kbps(track: OfflineTrack): Int =
        if (track.durationMs <= 0L || track.fileSize <= 0L) 0 else (track.fileSize * 8 / track.durationMs).toInt()

    fun run(tracks: List<OfflineTrack>): LibraryAuditReport {
        val duplicates = tracks
            .filter { it.title.isNotBlank() && it.artist.isNotBlank() }
            .groupBy { normalize(it.artist) + "\u0000" + normalize(it.title) }
            .values
            .flatMap { group -> clusterByLength(group) }
            .filter { it.size > 1 }
            .sortedByDescending { it.size }

        val missingArtwork = tracks
            .groupBy { it.folderUriString + "\u0000" + it.subFolderName + "\u0000" + it.album }
            .values
            .filter { g -> g.all { it.artworkPath.isBlank() } }
            .map { g -> AuditAlbum(g.first().album.ifBlank { g.first().subFolderName.ifBlank { g.first().folderName } }, g.first().artist, g) }
            .sortedBy { it.title.lowercase(Locale.ROOT) }

        val missingTags = tracks.filter { t ->
            t.artist.isBlank() || t.artist.equals("<unknown>", true) || t.album.isBlank() || GENERIC_TITLE.matches(t.title.trim())
        }

        val unreadable = tracks.filter { it.durationMs <= 0L }

        val lowQuality = tracks.filter { t ->
            t.fileName.substringAfterLast('.', "").lowercase(Locale.ROOT) in LOSSY && kbps(t) in 1 until 128
        }

        return LibraryAuditReport(duplicates, missingArtwork, missingTags, unreadable, lowQuality)
    }

    /** Splits same-name tracks into groups of similar length (a live and a studio take are not duplicates). */
    private fun clusterByLength(group: List<OfflineTrack>): List<List<OfflineTrack>> {
        if (group.size < 2) return listOf(group)
        val sorted = group.sortedBy { it.durationMs }
        val out = mutableListOf(mutableListOf(sorted.first()))
        for (t in sorted.drop(1)) {
            val last = out.last()
            if (t.durationMs - last.last().durationMs <= DUPLICATE_LENGTH_TOLERANCE_MS) last += t else out += mutableListOf(t)
        }
        return out
    }
}
