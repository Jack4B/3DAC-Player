package pl.radiodrive.app.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import pl.radiodrive.app.model.OfflineTrack
import kotlin.random.Random

class MusicMixTest {
    private fun t(artist: String, n: Int, album: String = "Album $artist") = OfflineTrack(
        uriString = "$artist/$n", title = "Utwór $n $artist", artist = artist, album = album, folderUriString = "f", folderName = "f"
    )

    /** 30 artists of 20 songs; "Kult" and "Hey" are listened to. */
    private val library = (1..28).flatMap { a -> (1..20).map { t("Artysta $a", it) } } + (1..20).map { t("Kult", it) } + (1..20).map { t("Hey", it) }
    private val tops = run {
        var json = ""
        (1..8).forEach { n -> repeat(5) { json = ListeningStats.recordPlay(json, "Kult", "", "Utwór $n Kult") } }
        (1..8).forEach { n -> repeat(3) { json = ListeningStats.recordPlay(json, "HEY", "", "utwór $n hey") } }
        json
    }

    private fun mix(seed: OfflineTrack? = null, tops: String = this.tops, favorites: Set<String> = emptySet(), library: List<OfflineTrack> = this.library, r: Int = 1) =
        MusicMix.build(library, tops, favorites, seed, Random(r))

    @Test
    fun hasTheRightLengthAndNoRepeats() {
        val m = mix()
        assertEquals(MusicMix.SIZE, m.size)
        assertEquals(m.size, m.distinctBy { it.uriString }.size)
    }

    @Test
    fun whatIsListenedToComesUpMuchMoreThanByChance() {
        // by chance: 2 of 30 artists in 60 songs = 4
        val liked = (1..10).map { r -> mix(r = r).count { it.artist == "Kult" || it.artist == "Hey" } }
        assertTrue("$liked", liked.all { it >= 10 })
        // but not only them
        assertTrue("$liked", liked.all { it <= 40 })
    }

    @Test
    fun hasNeverPlayedSongsOfLikedArtists() {
        val played = SmartPlaylists.playCounts(tops)
        val fresh = mix().filter { it.artist == "Kult" || it.artist == "Hey" }.count { SmartPlaylists.keyOf(it.title, it.artist) !in played }
        assertTrue("$fresh", fresh >= 2)
    }

    @Test
    fun anArtistDoesNotPlayTwiceInARow() {
        (1..10).forEach { r -> mix(r = r).zipWithNext().forEach { (a, b) -> assertTrue("${a.artist} twice, $r", a.artist != b.artist) } }
    }

    @Test
    fun startsWithTheChosenSongAndLeansTowardsItsArtist() {
        val seed = t("Artysta 5", 3)
        val m = mix(seed)
        assertEquals(seed, m.first())
        assertEquals(MusicMix.SIZE, m.size)
        assertEquals(1, m.count { it.uriString == seed.uriString })
        assertTrue(m.count { it.artist == "Artysta 5" } >= 4)
    }

    @Test
    fun aSmallLibraryIsPlayedWhole() {
        val small = (1..12).map { t("Kult", it) }
        assertEquals(small.toSet(), mix(library = small).toSet())
        assertEquals(emptyList<OfflineTrack>(), mix(library = emptyList()))
        assertEquals(listOf(small[0]), mix(seed = small[0], library = small.take(1)))
    }

    @Test
    fun worksWithoutAnyHistory() = assertEquals(MusicMix.SIZE, mix(tops = "").size)

    @Test
    fun theSameSongFromTwoAlbumsIsPlayedOnce() {
        val twice = listOf(t("Kult", 1), t("Kult", 1, "Składanka").copy(uriString = "other"), t("Hey", 2))
        assertEquals(2, mix(library = twice).size)
    }

    @Test
    fun songsPlayedAMomentAgoWait() {
        // equally played; the last ten of them just now
        val songs = (1..40).map { t("Artysta $it", 1) }
        var json = ""
        songs.forEach { json = ListeningStats.recordPlay(json, it.artist, "", it.title) }
        json = org.json.JSONObject(json).apply { put("rec", org.json.JSONArray((31..40).map { "Utwór 1 Artysta $it\u0001Artysta $it" })) }.toString()
        val justPlayed = (31..40).map { "Artysta $it/1" }.toSet()
        val count = (1..20).sumOf { r -> MusicMix.build(songs, json, emptySet(), null, Random(r), 20).count { it.uriString in justPlayed } }
        // by chance: a quarter of 400
        assertTrue("$count", count < 40)
    }

    @Test
    fun spreadKeepsUnknownArtistsAndEverySong() {
        val songs = (1..5).map { t("", it) } + (1..6).map { t("Kult", it) } + (1..4).map { t("Hey", it) }
        val out = MusicMix.spread(songs)
        assertEquals(songs.toSet(), out.toSet())
        out.zipWithNext().forEach { (a, b) -> assertTrue(a.artist.isBlank() || a.artist != b.artist) }
    }

    @Test
    fun namesTheArtists() {
        assertEquals("Kult, Hey i Dżem", MusicMix.artistsLabel(listOf(t("Kult", 1), t("Kult", 2), t("Kult", 3), t("Hey", 1), t("Hey", 2), t("Dżem", 1), t("", 1))))
        assertEquals("Kult", MusicMix.artistsLabel(listOf(t("Kult", 1))))
        assertEquals("", MusicMix.artistsLabel(emptyList()))
    }
}
