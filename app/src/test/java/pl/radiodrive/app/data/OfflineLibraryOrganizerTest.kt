package pl.radiodrive.app.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import pl.radiodrive.app.model.OfflineSortOrder
import pl.radiodrive.app.model.OfflineTrack

class OfflineLibraryOrganizerTest {

    private val sampleTracks = listOf(
        OfflineTrack("u1", "Arahja", "Kult", "Spokojnie", 2, "f1", "Polski Rock", durationMs = 240_000),
        OfflineTrack("u2", "Do Ani", "Kult", "Spokojnie", 1, "f1", "Polski Rock", durationMs = 210_000),
        OfflineTrack("u3", "Sultans of Swing", "Dire Straits", "", 0, "f2", "Single", durationMs = 350_000),
        OfflineTrack("u4", "One-Off Promo", "Męskie Granie", "2024 Single", 1, "f2", "Trasa", durationMs = 190_000),
        OfflineTrack("u5", "Solo Track", "Dawid Podsiadło", "Lata Dwudzieste", 1, "f3", "Pop", durationMs = 200_000)
    )

    @Test
    fun groupsAlbumsOnlyForMultiTrackReleasesSortedByTrackNumber() {
        val albums = OfflineLibraryOrganizer.groupByAlbums(sampleTracks, OfflineSortOrder.NAME_ASC)
        assertEquals(1, albums.size)
        assertEquals("Spokojnie", albums.first().title)
        assertEquals(listOf("Do Ani", "Arahja"), albums.first().tracks.map { it.title })
    }

    @Test
    fun extractsSinglesFromUntaggedSingleMarkedAndOneTrackAlbums() {
        val singles = OfflineLibraryOrganizer.extractSingles(sampleTracks, OfflineSortOrder.NAME_ASC)
        val titles = singles.map { it.title }.toSet()
        assertEquals(setOf("Sultans of Swing", "One-Off Promo", "Solo Track"), titles)
    }

    @Test
    fun groupsByArtistsAndSortsByTrackCountDescending() {
        val artists = OfflineLibraryOrganizer.groupByArtists(sampleTracks, OfflineSortOrder.COUNT_DESC)
        assertEquals("Kult", artists.first().title)
        assertEquals(2, artists.first().trackCount)
    }

    @Test
    fun filtersByArtistAlbumOrTitleCaseInsensitive() {
        val filtered = OfflineLibraryOrganizer.filterTracks(sampleTracks, "spokoj")
        assertEquals(2, filtered.size)
        assertTrue(filtered.all { it.artist == "Kult" })
    }
}
