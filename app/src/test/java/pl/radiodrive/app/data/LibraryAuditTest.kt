package pl.radiodrive.app.data

import org.junit.Assert.assertEquals
import org.junit.Test
import pl.radiodrive.app.model.OfflineTrack

class LibraryAuditTest {
    private fun t(title: String, artist: String, dur: Long, album: String = "A", file: String = "$title.flac", art: String = "x", size: Long = dur * 120) =
        OfflineTrack(uriString = "u/$file/$dur/$artist", title = title, artist = artist, album = album, folderUriString = "f", folderName = "Muzyka",
            durationMs = dur, fileName = file, artworkPath = art, fileSize = size)

    @Test
    fun findsDuplicatesByNormalizedNameAndLength() {
        val tracks = listOf(
            t("Małomiasteczkowy", "Dawid Podsiadło", 200_000),
            t("Malomiasteczkowy (Remastered 2020)", "dawid podsiadlo", 201_500, file = "b.mp3"),
            t("Małomiasteczkowy", "Dawid Podsiadło", 320_000, file = "live.flac"), // live take, much longer
            t("Inny", "Ktoś", 100_000)
        )
        val r = LibraryAudit.run(tracks)
        assertEquals(1, r.duplicates.size)
        assertEquals(2, r.duplicates[0].size)
        assertEquals("dawid podsiadlo", LibraryAudit.normalize("Dawid Podsiadło!"))
    }

    @Test
    fun findsMissingArtTagsUnreadableAndLowQuality() {
        val tracks = listOf(
            t("Song", "Artist", 180_000, album = "NoArt", art = ""),
            t("Track01", "", 180_000, file = "Track01.mp3"),
            t("Broken", "Artist", 0),
            t("Low", "Artist", 100_000, file = "low.mp3", size = 100_000L * 96 / 8)
        )
        val r = LibraryAudit.run(tracks)
        assertEquals(listOf("NoArt"), r.missingArtwork.map { it.title })
        assertEquals(listOf("Track01"), r.missingTags.map { it.title })
        assertEquals(listOf("Broken"), r.unreadable.map { it.title })
        assertEquals(listOf("Low"), r.lowQuality.map { it.title })
        assertEquals(96, LibraryAudit.kbps(tracks[3]))
        assertEquals(4, r.issueCount)
    }
}
