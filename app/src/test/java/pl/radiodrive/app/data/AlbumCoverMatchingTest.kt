package pl.radiodrive.app.data

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class AlbumCoverMatchingTest {

    @Test
    fun rejectsUnrelatedArtistCoverOnPolishCompilationAlbums() {
        assertFalse(
            "Must NEVER stamp Michael Bublé onto Polish LP3 compilation",
            ArtworkCacheManager.isRelevantAlbumMatch(
                requestedAlbum = "25 lat Listy Przebojów Trójki 1985",
                candidateTitle = "Call Me Irresponsible"
            )
        )
        assertFalse(
            ArtworkCacheManager.isRelevantAlbumMatch(
                requestedAlbum = "25 lat Listy Przebojów Trójki 1982",
                candidateTitle = "It's Time (Michael Bublé)"
            )
        )
        assertTrue(
            ArtworkCacheManager.isRelevantAlbumMatch(
                requestedAlbum = "25 lat Listy Przebojów Trójki 1985",
                candidateTitle = "25 lat Listy Przebojów Trójki - 1985"
            )
        )
        assertTrue(
            ArtworkCacheManager.isRelevantAlbumMatch(
                requestedAlbum = "The Dark Side of the Moon",
                candidateTitle = "The Dark Side of the Moon (50th Anniversary Remastered)"
            )
        )
    }

    @Test
    fun genericBareYearFoldersAreBlockedFromBlindLookupAndNeverInheritParentCovers() {
        assertTrue(ArtworkCacheManager.isGenericOrBareYearAlbumName("1982"))
        assertTrue(ArtworkCacheManager.isGenericOrBareYearAlbumName("2006"))
        assertTrue(ArtworkCacheManager.isGenericOrBareYearAlbumName("CD1"))
        assertTrue(ArtworkCacheManager.isGenericOrBareYearAlbumName("Muzyka"))
        assertFalse(ArtworkCacheManager.isGenericOrBareYearAlbumName("25 lat Listy Przebojów Trójki · 1982"))

        assertTrue(ArtworkCacheManager.isMultiDiscSubFolder("CD1"))
        assertTrue(ArtworkCacheManager.isMultiDiscSubFolder("Disc 2"))
        assertTrue(ArtworkCacheManager.isMultiDiscSubFolder("Płyta 1"))
        assertFalse("Yearly compilation subfolder must NOT inherit parent folder cover",
            ArtworkCacheManager.isMultiDiscSubFolder("1982"))
        assertFalse(ArtworkCacheManager.isMultiDiscSubFolder("Michael Buble"))
    }
}
