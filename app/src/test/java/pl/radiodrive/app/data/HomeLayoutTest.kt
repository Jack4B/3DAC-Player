package pl.radiodrive.app.data

import org.json.JSONArray
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import pl.radiodrive.app.model.AdGuardStatus
import pl.radiodrive.app.model.Audiobook
import pl.radiodrive.app.model.OfflineTrack
import pl.radiodrive.app.model.PlaybackSource
import pl.radiodrive.app.model.PlayerUiState
import pl.radiodrive.app.model.RadioStation

class HomeLayoutTest {
    private fun recent(kind: RecentKind, id: String, at: Long) = when (kind) {
        RecentKind.RADIO -> RecentPlay(kind, id, stationId = id, playedAtMs = at)
        RecentKind.MUSIC -> RecentPlay(kind, id, queueTitle = id, playedAtMs = at)
        RecentKind.AUDIOBOOK -> RecentPlay(kind, id, audiobookId = id, playedAtMs = at)
        RecentKind.PODCAST -> RecentPlay(kind, id, trackUri = id, playedAtMs = at)
    }

    private val recents = listOf(
        recent(RecentKind.RADIO, "357", 40), recent(RecentKind.PODCAST, "ep", 30),
        recent(RecentKind.AUDIOBOOK, "diuna", 20), recent(RecentKind.MUSIC, "Kult", 10)
    )

    private fun row(shown: Set<String> = emptySet(), finished: Set<String> = emptySet(), book: RecentPlay? = null, note: String = "") =
        HomeContinue.entries(recents, shown, finished, book, note).map { it.id }

    @Test
    fun movingStopsAtTheEnds() {
        val first = HomeSection.entries.first()
        val last = HomeSection.entries.last()
        assertEquals(HomeLayout(), HomeLayout().move(first, -1))
        assertEquals(HomeLayout(), HomeLayout().move(last, 1))
        val moved = HomeLayout().move(first, 1)
        assertEquals(first, moved.order[1])
        assertEquals(HomeSection.entries.toSet(), moved.order.toSet())
        assertEquals(HomeLayout(), moved.move(first, -1))
    }

    @Test
    fun hiddenSectionsKeepTheirPlace() {
        val hidden = HomeLayout().show(HomeSection.MIX, false)
        assertFalse(HomeSection.MIX in hidden.visible)
        assertEquals(HomeLayout().order, hidden.order)
        assertEquals(HomeLayout(), hidden.show(HomeSection.MIX, true))
        // repeats the tab at the bottom: off until it is wanted
        assertFalse(HomeSection.PODCASTS in HomeLayout().visible)
    }

    @Test
    fun layoutSurvivesSavingAndNewSections() {
        val mine = HomeLayout().move(HomeSection.STATIONS, -1).show(HomeSection.PODCASTS, true).show(HomeSection.ALBUMS, false)
        assertEquals(mine, ExtrasSettings.decode(ExtrasSettings(home = mine).encode()).home)
        assertEquals(HomeLayout(), ExtrasSettings.decode("{}").home)
        // everything shown is a choice too, not a missing one
        val all = HomeLayout(hidden = emptySet())
        assertEquals(all, ExtrasSettings.decode(ExtrasSettings(home = all).encode()).home)

        val older = HomeLayout.decode(JSONArray(listOf("STATIONS", "GONE", "MIX", "STATIONS")), JSONArray(listOf("MIX", "GONE")))
        assertEquals(listOf(HomeSection.STATIONS, HomeSection.MIX), older.order.take(2))
        assertEquals(HomeSection.entries.size, older.order.distinct().size)
        assertEquals(setOf(HomeSection.MIX), older.hidden)
    }

    @Test
    fun nothingIsShownTwice() {
        assertEquals(listOf("radio:357", "podcast:ep", "book:diuna", "music:Kult"), row())
        assertEquals(listOf("book:diuna", "music:Kult"), row(shown = setOf("radio:357", "podcast:ep")))
        assertEquals(listOf("radio:357", "podcast:ep", "music:Kult"), row(finished = setOf("diuna")))
        val diuna = recent(RecentKind.AUDIOBOOK, "diuna", 20)
        assertEquals(row(), row(book = diuna))
        assertEquals(row(shown = setOf("book:diuna")), row(shown = setOf("book:diuna"), book = diuna))
    }

    @Test
    fun theNextVolumeComesFirst() {
        val next = recent(RecentKind.AUDIOBOOK, "mesjasz", 0)
        val row = HomeContinue.entries(recents, emptySet(), setOf("diuna"), next, "Następny tom cyklu · Tom 2")
        assertEquals(listOf("book:mesjasz", "radio:357", "podcast:ep", "music:Kult"), row.map { it.id })
        assertEquals("Następny tom cyklu · Tom 2", row.first().subtitle)
        // playing already
        assertEquals(listOf("radio:357", "podcast:ep", "music:Kult"), row(setOf("book:mesjasz"), setOf("diuna"), next, "Tom 2"))
    }

    @Test
    fun aBookOlderThanTheHistoryIsAddedButARemovedOneIsNot() {
        val old = recent(RecentKind.AUDIOBOOK, "solaris", 5)
        assertEquals("book:solaris", row(book = old).last())
        assertFalse("book:solaris" in row(book = old.copy(playedAtMs = 35)))
        assertFalse("book:solaris" in row(book = old.copy(playedAtMs = 0))) // never started
        assertEquals(listOf("book:solaris"), HomeContinue.entries(emptyList(), emptySet(), emptySet(), old, "").map { it.id })
    }

    @Test
    fun theEntryOfThePlayer() {
        val station = RadioStation(id = "357", name = "Radio 357", code = "357", streamUrl = "", subtitle = "")
        val track = OfflineTrack(uriString = "file:///a.flac", title = "Arahja", artist = "Kult", folderUriString = "", folderName = "")
        assertEquals("radio:357", RecentPlays.idOf(PlayerUiState(currentStation = station)))
        val music = PlayerUiState(activeSource = PlaybackSource.OFFLINE, currentTrack = track, currentQueueTitle = "Kult")
        assertEquals("music:Kult", RecentPlays.idOf(music))
        assertEquals("music:file:///a.flac", RecentPlays.idOf(music.copy(currentQueueTitle = "")))
        assertNull(RecentPlays.idOf(PlayerUiState(activeSource = PlaybackSource.AUDIOBOOK)))
        val book = Audiobook("diuna", "Diuna", "Herbert", "", "", currentPositionMs = 60_000L, lastPlayedAtMs = 7L)
        assertEquals(7L, RecentPlays.of(book).playedAtMs)
        assertEquals(0L, RecentPlays.of(book.copy(currentPositionMs = 0L)).playedAtMs)
    }

    @Test
    fun skippingAnAdIsNotOfferedWithoutAds() {
        val station = RadioStation(id = "357", name = "Radio 357", code = "357", streamUrl = "", subtitle = "", isAdFree = true)
        assertFalse(PlayerUiState(currentStation = station).offersAdSkip)
        assertTrue(PlayerUiState(currentStation = station.copy(isAdFree = false)).offersAdSkip)
        assertTrue(PlayerUiState(currentStation = station, adGuard = AdGuardStatus(isSkippingAd = true)).offersAdSkip)
    }
}
