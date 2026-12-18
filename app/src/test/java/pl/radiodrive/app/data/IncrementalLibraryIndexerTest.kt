package pl.radiodrive.app.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import pl.radiodrive.app.model.Audiobook
import pl.radiodrive.app.model.AudiobookChapter

class IncrementalLibraryIndexerTest {

    @Test
    fun incrementalDiffSkipsUnchangedDetectsNewModifiedAndRemoved() {
        val cached = mapOf(
            "u1" to CachedFileFingerprint("u1", lastModified = 100L, fileSize = 5000L, artworkPath = ""),
            "u2" to CachedFileFingerprint("u2", lastModified = 200L, fileSize = 6000L, artworkPath = ""),
            "u_deleted" to CachedFileFingerprint("u_deleted", lastModified = 300L, fileSize = 7000L, artworkPath = "")
        )

        val discovered = listOf(
            // Unchanged
            DiscoveredAudioFile("u1", "01.mp3", 100L, 5000L, "root", "Music", ""),
            // Modified timestamp
            DiscoveredAudioFile("u2", "02.mp3", 250L, 6000L, "root", "Music", ""),
            // Newly added
            DiscoveredAudioFile("u3", "03.mp3", 400L, 8000L, "root", "Music", "")
        )

        val diff = IncrementalLibraryIndexer.computeIncrementalDiff(discovered, cached)
        assertEquals(1, diff.unchangedCount)
        assertEquals(setOf("u2", "u3"), diff.toIndex.map { it.uriString }.toSet())
        assertEquals(setOf("u_deleted"), diff.toRemoveUris)
    }

    @Test
    fun naturalSortOrdersChapter2BeforeChapter10() {
        val files = listOf(
            DiscoveredAudioFile("a", "Rozdzial 10.mp3", 0, 0, "r", "Books", ""),
            DiscoveredAudioFile("b", "Rozdzial 2.mp3", 0, 0, "r", "Books", ""),
            DiscoveredAudioFile("c", "Rozdzial 1.mp3", 0, 0, "r", "Books", "")
        )
        val sorted = files.sortedWith(IncrementalLibraryIndexer.naturalFileNameComparator)
        assertEquals(listOf("Rozdzial 1.mp3", "Rozdzial 2.mp3", "Rozdzial 10.mp3"), sorted.map { it.fileName })
    }

    @Test
    fun audiobookComputesTotalElapsedProgressAndRemainingAcrossChapters() {
        val book = Audiobook(
            id = "b1",
            title = "Wiedźmin",
            author = "Andrzej Sapkowski",
            rootFolderUri = "r",
            rootFolderName = "Audiobooki",
            chapters = listOf(
                AudiobookChapter("c0", "b1", "Rozdział 1", 0, 600_000L),
                AudiobookChapter("c1", "b1", "Rozdział 2", 1, 600_000L)
            ),
            currentChapterIndex = 1,
            currentPositionMs = 300_000L
        )
        assertEquals(1_200_000L, book.totalDurationMs)
        assertEquals(900_000L, book.elapsedTotalMs)
        assertEquals(300_000L, book.remainingMs)
        assertTrue(kotlin.math.abs(book.progressFraction - 0.75f) < 0.001f)
        assertTrue(book.isStarted)

        val finished = book.copy(isCompleted = true)
        assertEquals(0L, finished.remainingMs)
        assertEquals(1f, finished.progressFraction, 0.001f)
    }

    @Test
    fun resolveBestFolderCoverPrefersStandardCoverNameOverArbitraryImage() {
        val entries = listOf(
            SafChildEntry("d1", "u://d1", "cover.jpg", "vnd.android.document/directory", 0L, 0L),
            SafChildEntry("h1", "u://h1", ".cover.jpg", "image/jpeg", 0L, 100L),
            SafChildEntry("a1", "u://a1", "01.flac", "audio/flac", 0L, 5000L),
            SafChildEntry("i1", "u://i1", "booklet_page1.jpg", "image/jpeg", 0L, 300L),
            SafChildEntry("i2", "u://i2", "Folder.PNG", "image/png", 0L, 400L)
        )
        val best = IncrementalLibraryIndexer.resolveBestFolderCover(entries)
        assertEquals("u://i2", best?.uriString)

        val fallbackOnly = listOf(
            SafChildEntry("a1", "u://a1", "track.mp3", "audio/mpeg", 0L, 5000L),
            SafChildEntry("i1", "u://i1", "scan_front.webp", "image/webp", 0L, 300L)
        )
        assertEquals("u://i1", IncrementalLibraryIndexer.resolveBestFolderCover(fallbackOnly)?.uriString)

        val audioOnly = listOf(
            SafChildEntry("a1", "u://a1", "track.mp3", "audio/mpeg", 0L, 5000L)
        )
        assertNull(IncrementalLibraryIndexer.resolveBestFolderCover(audioOnly))
    }

    @Test
    fun negativeMissCacheRespectsSevenDayTtl() {
        val ttl = ArtworkCacheManager.NEGATIVE_CACHE_TTL_MS
        val now = 1_750_000_000_000L

        assertTrue(ArtworkCacheManager.isMissStillFresh(now - 60_000L, now, ttl))
        assertTrue(ArtworkCacheManager.isMissStillFresh(now - ttl + 1_000L, now, ttl))
        assertFalse(ArtworkCacheManager.isMissStillFresh(now - ttl, now, ttl))
        assertFalse(ArtworkCacheManager.isMissStillFresh(now - ttl - 10_000L, now, ttl))
        assertFalse(ArtworkCacheManager.isMissStillFresh(0L, now, ttl))
        assertFalse(ArtworkCacheManager.isMissStillFresh(now + 10_000L, now, ttl))
    }

    @Test
    fun coverFileNameHelpersClassifyCaseInsensitively() {
        assertTrue(ArtworkCacheManager.isPreferredCoverFileName("COVER.JPG"))
        assertTrue(ArtworkCacheManager.isPreferredCoverFileName("artwork.png"))
        assertFalse(ArtworkCacheManager.isPreferredCoverFileName("random.jpg"))
        assertTrue(ArtworkCacheManager.isImageFileName("random.JPEG"))
        assertTrue(ArtworkCacheManager.isImageFileName("photo.webp"))
        assertFalse(ArtworkCacheManager.isImageFileName("song.flac"))
    }
}
