package pl.radiodrive.app.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import pl.radiodrive.app.model.OfflineSortOrder
import pl.radiodrive.app.model.OfflineTrack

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

    @Test
    fun wikiBioGuardRejectsMaxSkladanowskyAndAcceptsGenuineMusicArticles() {
        val badExtract = "Max Skladanowsky – niemiecki wynalazca, pionier kinematografii. Razem z bratem Emilem wynalazł bioskop, rodzaj wczesnego projektora dla filmów, pierwszy raz zaprezentowany 1 listopada 1895 roku."
        assertFalse(
            "Must NEVER accept Max Skladanowsky biography for 25lp trójki!",
            AlbumInfoRepository.isRelevantMusicWikiArticle(
                expectedTitle = "25 lat Listy Przebojów Trójki",
                pageTitle = "Max Skladanowsky",
                descriptionAndExtract = badExtract,
                isArtistView = false
            )
        )
        assertFalse(
            AlbumInfoRepository.isRelevantMusicWikiArticle(
                expectedTitle = "1985",
                pageTitle = "Max Skladanowsky",
                descriptionAndExtract = badExtract,
                isArtistView = false
            )
        )

        val goodExtract = "The Dark Side of the Moon – ósmy album studyjny brytyjskiego zespołu rockowego Pink Floyd, wydany w 1973 roku."
        assertTrue(
            AlbumInfoRepository.isRelevantMusicWikiArticle(
                expectedTitle = "The Dark Side of the Moon",
                pageTitle = "The Dark Side of the Moon",
                descriptionAndExtract = goodExtract,
                isArtistView = false
            )
        )

        val georgeMichael25Live = "25 Live was a concert tour by English singer-songwriter George Michael. The tour was the most commercially successful tour of 2006-2007 in Europe."
        assertFalse(
            "Numeric token '25' alone must NEVER match George Michael's '25 Live'!",
            AlbumInfoRepository.isRelevantMusicWikiArticle(
                expectedTitle = "25 lat lista przebojow programu 3",
                pageTitle = "25 Live",
                descriptionAndExtract = georgeMichael25Live,
                isArtistView = false
            )
        )
        assertFalse(
            AlbumInfoRepository.isRelevantMusicWikiArticle(
                expectedTitle = "25 lp",
                pageTitle = "25 Live",
                descriptionAndExtract = georgeMichael25Live,
                isArtistView = false
            )
        )
        assertTrue(AlbumInfoRepository.looksLikePolishTitle("25 lat lista przebojow programu 3"))
        assertFalse(AlbumInfoRepository.looksLikePolishTitle("The Dark Side of the Moon"))
    }

    @Test
    fun collapsesMultiYearBoxsetIntoSingleCollectionWithChronologicalYears() {
        fun mkTrack(uri: String, title: String, artist: String, album: String, folder: String, subFolder: String) =
            OfflineTrack(
                uriString = uri,
                title = title,
                artist = artist,
                album = album,
                folderUriString = "content://root/$folder",
                folderName = folder,
                subFolderName = subFolder,
                durationMs = 240_000L
            )

        val tracks = listOf(
            // 3 yearly subfolders inside "25 lat Listy Przebojów Trójki"
            mkTrack("u1", "Autobiografia", "Perfect", "1982", "Muzyka", "25 lat Listy Przebojów Trójki / 1982"),
            mkTrack("u2", "51", "TSA", "1982", "Muzyka", "25 lat Listy Przebojów Trójki / 1982"),
            mkTrack("u3", "Nie płacz Ewka", "Perfect", "1985", "Muzyka", "25 lat Listy Przebojów Trójki / 1985"),
            mkTrack("u4", "Arahja", "Kult", "1985", "Muzyka", "25 lat Listy Przebojów Trójki / 1985"),
            mkTrack("u5", "Kocham Cię jak Irlandię", "Kobranocka", "1983", "Muzyka", "25 lat Listy Przebojów Trójki / 1983"),
            mkTrack("u6", "Szklana pogoda", "Lombard", "1983", "Muzyka", "25 lat Listy Przebojów Trójki / 1983"),
            // Regular standalone album in same generic "Muzyka" folder
            mkTrack("p1", "Time", "Pink Floyd", "The Dark Side of the Moon", "Muzyka", "Pink Floyd"),
            mkTrack("p2", "Money", "Pink Floyd", "The Dark Side of the Moon", "Muzyka", "Pink Floyd")
        )

        val groups = OfflineLibraryOrganizer.groupByAlbums(tracks, OfflineSortOrder.NAME_ASC)
        assertEquals("Should produce 1 collapsed boxset + 1 standalone album = 2 tiles", 2, groups.size)

        val boxset = groups.first { it.title == "25 lat Listy Przebojów Trójki" }
        assertTrue(boxset.isCollection)
        assertEquals(6, boxset.trackCount)
        assertEquals(listOf("1982", "1983", "1985"), boxset.subGroups.map { it.title })

        val pinkFloyd = groups.first { it.title == "The Dark Side of the Moon" }
        assertFalse(pinkFloyd.isCollection)
        assertEquals(2, pinkFloyd.trackCount)
    }

    @Test
    fun peelsMultiSuffixId3TagsLikeCd1YearAndGroupsIntoSingleChronologicalBoxset() {
        fun mkTrack(uri: String, title: String, artist: String, albumTag: String) =
            OfflineTrack(
                uriString = uri,
                title = title,
                artist = artist,
                album = albumTag,
                folderUriString = "content://root/music",
                folderName = "Muzyka",
                subFolderName = "",
                durationMs = 220_000L
            )

        // Exact real-world ID3 album tags from user's MP3s (including mixed Polish diacritics & CD10)
        val tracks = listOf(
            mkTrack("a1", "I'll Find My Way Home", "Jon Anderson & Vangelis", "Skladanka 25 lat listy przebojow Trojki CD1 1982"),
            mkTrack("a2", "Autobiografia", "Perfect", "Skladanka 25 lat listy przebojow Trojki CD1 1982"),
            mkTrack("b1", "Kocham Cię jak Irlandię", "Kobranocka", "Składanka 25 lat listy przebojów Trójki CD10 1991"),
            mkTrack("b2", "Losing My Religion", "R.E.M.", "Składanka 25 lat listy przebojów Trójki CD10 1991"),
            mkTrack("c1", "Szklana pogoda", "Lombard", "Skladanka 25 lat listy przebojow Trojki CD2 1983"),
            mkTrack("c2", "Billie Jean", "Michael Jackson", "Skladanka 25 lat listy przebojow Trojki CD2 1983"),
            // Multi-disc album (CD 1/2 + CD 2/2)
            mkTrack("w1", "In The Flesh?", "Pink Floyd", "The Wall (CD 1/2)"),
            mkTrack("w2", "Another Brick in the Wall", "Pink Floyd", "The Wall (CD 1/2)"),
            mkTrack("w3", "Hey You", "Pink Floyd", "The Wall (CD 2/2)"),
            mkTrack("w4", "Comfortably Numb", "Pink Floyd", "The Wall (CD 2/2)")
        )

        val groups = OfflineLibraryOrganizer.groupByAlbums(tracks, OfflineSortOrder.NAME_ASC)
        assertEquals(2, groups.size)

        val trojka = groups.first { it.title.contains("25 lat", ignoreCase = true) }
        assertTrue(trojka.isCollection)
        // Prefers the clean Polish diacritics variant as series display title
        assertEquals("Składanka 25 lat listy przebojów Trójki", trojka.title)
        assertEquals(listOf("1982 · CD1", "1983 · CD2", "1991 · CD10"), trojka.subGroups.map { it.title })

        val wall = groups.first { it.title == "The Wall" }
        assertTrue(wall.isCollection)
        assertEquals(listOf("CD 1/2", "CD 2/2"), wall.subGroups.map { it.title })
    }

    @Test
    fun unifiesMixedCdYearAndCdOnlyTagsInsideSameBoxsetFolderInExactDiscOrder() {
        fun mkTrack(uri: String, title: String, artist: String, albumTag: String, subFolder: String) =
            OfflineTrack(
                uriString = uri,
                title = title,
                artist = artist,
                album = albumTag,
                folderUriString = "content://root/music",
                folderName = "Muzyka",
                subFolderName = subFolder,
                durationMs = 230_000L
            )

        // Exact scenario from user screenshots:
        // Odd discs tagged "Skladanka 25 lat listy przebojow Trojki CD1 1982", "CD03 1984"
        // Even discs tagged "25 lat Listy Przebojów Trójki (25CDs) CD2", "CD4" inside same parent folder!
        val tracks = listOf(
            mkTrack("t1", "Song 1", "A1", "Skladanka 25 lat listy przebojow Trojki CD1 1982", "25 lat Listy Przebojów Trójki (25CDs) / CD1"),
            mkTrack("t2", "Song 2", "A2", "Skladanka 25 lat listy przebojow Trojki CD1 1982", "25 lat Listy Przebojów Trójki (25CDs) / CD1"),
            mkTrack("t3", "Song 3", "A3", "25 lat Listy Przebojów Trójki (25CDs) CD2", "25 lat Listy Przebojów Trójki (25CDs) / CD2"),
            mkTrack("t4", "Song 4", "A4", "25 lat Listy Przebojów Trójki (25CDs) CD2", "25 lat Listy Przebojów Trójki (25CDs) / CD2"),
            mkTrack("t5", "Song 5", "A5", "Skladanka 25 lat listy przebojow Trojki CD03 1984", "25 lat Listy Przebojów Trójki (25CDs) / CD03"),
            mkTrack("t6", "Song 6", "A6", "Skladanka 25 lat listy przebojow Trojki CD03 1984", "25 lat Listy Przebojów Trójki (25CDs) / CD03"),
            mkTrack("t7", "Song 7", "A7", "25 lat Listy Przebojów Trójki (25CDs) CD4", "25 lat Listy Przebojów Trójki (25CDs) / CD4"),
            mkTrack("t8", "Song 8", "A8", "25 lat Listy Przebojów Trójki (25CDs) CD4", "25 lat Listy Przebojów Trójki (25CDs) / CD4")
        )

        val groups = OfflineLibraryOrganizer.groupByAlbums(tracks, OfflineSortOrder.NAME_ASC)
        assertEquals("ALL discs MUST merge into ONE single collection, never split into 2!", 1, groups.size)

        val collection = groups.single()
        assertEquals("25 lat Listy Przebojów Trójki", collection.title)
        assertEquals(
            listOf("1982 · CD1", "1983 · CD2", "1984 · CD03", "1985 · CD4"),
            collection.subGroups.map { it.title }
        )
    }

    @Test
    fun inferMissingSeriesYearsHandlesYearlyBoxsetsWithoutFalsePositives() {
        // 25-disc yearly boxset where only odd discs have years -> infers every even disc & CD25 cleanly
        val trojka = listOf("1982 · CD1", "CD2", "1984 · CD03", "CD4", "1986 · CD05", "CD6", "CD25")
        assertEquals(
            listOf("1982 · CD1", "1983 · CD2", "1984 · CD03", "1985 · CD4", "1986 · CD05", "1987 · CD6", "2006 · CD25"),
            OfflineLibraryOrganizer.inferMissingSeriesYears(trojka)
        )

        // Regular double album with NO years -> never invents years
        val wall = listOf("CD 1/2", "CD 2/2")
        assertEquals(wall, OfflineLibraryOrganizer.inferMissingSeriesYears(wall))

        // Only 1 anchored disc -> never assumes 1-year-per-disc (could be 1999 CD1 + 1999 CD2)
        val singleAnchor = listOf("1999 · CD1", "CD2")
        assertEquals(singleAnchor, OfflineLibraryOrganizer.inferMissingSeriesYears(singleAnchor))

        // Non-linear year spacing (offsets differ: 1999 vs 2002) -> never guesses
        val irregular = listOf("2000 · CD1", "CD2", "2005 · CD3")
        assertEquals(irregular, OfflineLibraryOrganizer.inferMissingSeriesYears(irregular))
    }
}
