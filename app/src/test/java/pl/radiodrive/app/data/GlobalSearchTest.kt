package pl.radiodrive.app.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import pl.radiodrive.app.model.Audiobook
import pl.radiodrive.app.model.AudiobookBookmark
import pl.radiodrive.app.model.OfflineTrack
import pl.radiodrive.app.model.RadioStation

class GlobalSearchTest {

    private fun track(title: String, artist: String, album: String) =
        OfflineTrack(uriString = "content://$title", title = title, artist = artist, album = album, folderUriString = "f", folderName = "F")

    private val input = GlobalSearchInput(
        stations = listOf(
            RadioStation("357", "357", "Radio 357", "https://s", subtitle = "Kultura i muzyka"),
            RadioStation("nowy", "RNS", "Radio Nowy Świat", "https://s", subtitle = "Muzyka")
        ),
        tracks = listOf(
            track("Świat się kręci", "Kult", "Ostateczny krach"),
            track("Arahja", "Kult", "Spokojnie"),
            track("Nowy świat", "Inny", "Płyta")
        ),
        audiobooks = listOf(
            Audiobook(
                id = "b1", title = "Wiedźmin", author = "Sapkowski", rootFolderUri = "r", rootFolderName = "R",
                bookmarks = listOf(AudiobookBookmark(1, "b1", 2, "Rozdział 3", 61_000L, "Świetna scena", 0L))
            )
        ),
        playlists = listOf(UserPlaylist("p1", "Świat w aucie")),
        podcasts = listOf(
            PodcastFeed(
                PodcastSubscription("https://f.example/rss", "Raport o stanie świata", "Dariusz"),
                listOf(PodcastEpisode("g", "Kult na żywo", "https://f.example/1.mp3"))
            )
        )
    )

    @Test
    fun shortQueryFindsNothing() {
        assertTrue(GlobalSearch.search("s", input).isEmpty)
        assertTrue(GlobalSearch.search("  ", input).isEmpty)
    }

    @Test
    fun matchesEverySourceIgnoringPolishDiacritics() {
        val r = GlobalSearch.search("swiat", input)
        assertEquals(listOf("nowy"), r.stations.map { it.id })
        assertEquals(listOf("Świat się kręci", "Nowy świat"), r.tracks.map { it.title })
        assertTrue(r.bookmarks.isEmpty()) // "świetna" is not "świat"
        assertEquals(listOf("p1"), r.playlists.map { it.id })
        assertEquals(1, r.podcasts.size)
        // An episode also matches through its podcast's title.
        assertEquals(1, r.episodes.size)
    }

    @Test
    fun artistsAlbumsBooksAndEpisodes() {
        val r = GlobalSearch.search("kult", input)
        assertEquals(listOf("Kult"), r.artists.map { it.title })
        assertEquals(2, r.tracks.size)
        assertEquals(1, r.episodes.size)
        assertEquals("Kult na żywo", r.episodes.single().episode.title)
        assertEquals(listOf("b1"), GlobalSearch.search("sapkowski", input).audiobooks.map { it.id })
        assertEquals(1, GlobalSearch.search("scena", input).bookmarks.size)
    }

    @Test
    fun prefixMatchesComeFirst() {
        assertEquals(0, GlobalSearch.rank("nowy", "Nowy świat"))
        assertEquals(1, GlobalSearch.rank("swiat", "Nowy świat"))
        assertEquals(2, GlobalSearch.rank("wia", "Nowy świat"))
        val r = GlobalSearch.search("radio", input)
        assertEquals(2, r.stations.size)
    }

    @Test
    fun sectionsAreCapped() {
        val many = GlobalSearchInput(tracks = (1..30).map { track("Piosenka $it", "A", "B") })
        assertEquals(5, GlobalSearch.search("piosenka", many, limitPerSection = 5).tracks.size)
    }
}
