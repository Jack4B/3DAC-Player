package pl.radiodrive.app

import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsOff
import androidx.compose.ui.test.assertIsOn
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.longClick
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performTouchInput
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import pl.radiodrive.app.data.HomeLayout
import pl.radiodrive.app.data.HomeSection
import pl.radiodrive.app.data.RecentKind
import pl.radiodrive.app.data.RecentPlay
import pl.radiodrive.app.model.AppThemeMode
import pl.radiodrive.app.model.Audiobook
import pl.radiodrive.app.model.AudiobookChapter
import pl.radiodrive.app.model.OfflineTrack
import pl.radiodrive.app.model.PlaybackSource
import pl.radiodrive.app.model.PlayerUiState
import pl.radiodrive.app.model.RadioStation
import pl.radiodrive.app.ui.components.LocalPlaybackPositionMs
import pl.radiodrive.app.ui.screens.HomeSectionsEditor
import pl.radiodrive.app.ui.screens.UnifiedPlayerScreen
import pl.radiodrive.app.ui.screens.homeSectionItems
import pl.radiodrive.app.ui.screens.radioTabItems
import pl.radiodrive.app.ui.theme.RadioDriveTheme

/** 3.8.11: the same places for the same buttons, a shorter Start screen. */
@RunWith(AndroidJUnit4::class)
class Release3811Test {
    @get:Rule
    val compose = createAndroidComposeRule<ComponentActivity>()

    private val pressed = mutableListOf<String>()
    private val deltas = mutableListOf<Long>()
    private var state by mutableStateOf(PlayerUiState())

    private val station = RadioStation(id = "357", code = "357", name = "Radio 357", streamUrl = "", subtitle = "Dobre radio", isAdFree = true)
    private val track = OfflineTrack("u1", "Arahja", "Kult", "Spokojnie", 1, "f", "Muzyka", durationMs = 240_000L)
    private val book = Audiobook(
        "b", "Solaris", "Stanisław Lem", "r", "Książki",
        chapters = List(3) { AudiobookChapter("c$it", "b", "Rozdział ${it + 1}", it, 2_400_000L) }, currentPositionMs = 60_000L
    )
    private val radio = PlayerUiState(isPlaying = true, currentStation = station, stations = listOf(station), liveTitle = "Radio 357")
    private val music = PlayerUiState(
        activeSource = PlaybackSource.OFFLINE, isPlaying = true, currentTrack = track, currentQueueTracks = listOf(track),
        currentQueueTitle = "Spokojnie", liveTitle = "Arahja", liveSubtitle = "Kult", durationMs = 240_000L
    )
    private val reading = PlayerUiState(
        activeSource = PlaybackSource.AUDIOBOOK, isPlaying = true, currentAudiobook = book, audiobooks = listOf(book),
        liveTitle = "Solaris", durationMs = 2_400_000L
    )

    private fun showPlayer(first: PlayerUiState) {
        state = first
        val position = mutableLongStateOf(600_000L)
        compose.setContent {
            RadioDriveTheme(themeMode = AppThemeMode.DARK) {
                CompositionLocalProvider(LocalPlaybackPositionMs provides position) {
                    UnifiedPlayerScreen(
                        state = state,
                        onCycleAbLoop = { pressed += "loop" },
                        onCollapse = {}, onEnterCarMode = { pressed += "car" }, onTogglePlayPause = {},
                        onSkipNext = { pressed += "next" }, onSkipPrevious = {}, onSeekTo = {}, onSeekDelta = { deltas += it },
                        onToggleShuffle = { pressed += "shuffle" }, onCycleRepeatMode = { pressed += "repeat" }, onJumpToQueueIndex = { _, _ -> },
                        onOpenEqualizer = { pressed += "eq" }, onOpenLyrics = { pressed += "lyrics" },
                        onOpenCurrentAlbum = { pressed += "album" }, onOpenCurrentBookDetail = { pressed += "book" }, onToggleCurrentFavorite = {},
                        onTriggerManualAdSkip = { pressed += "ad" }, onCancelAdSkip = {}, onPlayAudiobookChapter = { _, _, _ -> },
                        onSetAudiobookSpeed = {}, onSetAudiobookAudioFx = { _, _, _ -> }, onSetSleepTimerMinutes = {},
                        onAddBookmark = {}, onDeleteBookmark = {}, onOpenBookOptions = { pressed += "options" }, onOpenSettings = { pressed += "settings" }
                    )
                }
            }
        }
    }

    private fun waitFor(text: String) = compose.waitUntil(5_000) { compose.onAllNodesWithText(text).fetchSemanticsNodes().isNotEmpty() }

    private fun more(action: String) {
        compose.onNodeWithText("Więcej").performClick()
        waitFor(action)
        compose.onNodeWithText(action).performClick()
        compose.waitUntil(5_000) { compose.onAllNodesWithText("Ustawienia").fetchSemanticsNodes().isEmpty() }
    }

    /** Where each button of the bar is, from the left. */
    private fun left(text: String) = compose.onNodeWithText(text).assertIsDisplayed().fetchSemanticsNode().boundsInRoot.left

    @Test
    fun theBarKeepsItsPlaces() {
        showPlayer(radio)
        val places = listOf("Tekst", "EQ", "Historia", "Auto", "Więcej").map(::left)
        assertEquals(places.sorted(), places)

        compose.runOnUiThread { state = music }
        assertEquals(places, listOf("Tekst", "EQ", "Kolejka", "Auto", "Więcej").map(::left))
        compose.onNodeWithContentDescription("Losowo").performClick()
        compose.onNodeWithContentDescription("Powtarzanie").performClick()

        compose.runOnUiThread { state = reading }
        assertEquals(places, listOf("1.0x", "EQ", "Zakładki", "Auto", "Więcej").map(::left))
        compose.onNodeWithContentDescription("Losowo").assertDoesNotExist()
        compose.onNodeWithText("Auto").performClick()
        assertEquals(listOf("shuffle", "repeat", "car"), pressed)
    }

    @Test
    fun rareThingsAreUnderMore() {
        showPlayer(music)
        compose.onNodeWithText("Pętla A–B").assertDoesNotExist()
        more("Pętla A–B")
        more("Album")
        // a loop that was started is on the screen, to end it with one touch
        compose.runOnUiThread { state = music.copy(abLoopStartMs = 45_000L) }
        compose.onNodeWithText("→ B", substring = true).assertIsDisplayed().performClick()

        compose.runOnUiThread { state = reading }
        more("Opis i rozdziały")
        more("Opcje książki")
        assertEquals(listOf("loop", "album", "loop", "book", "options"), pressed)
    }

    @Test
    fun holdingASkipMovesAMinute() {
        showPlayer(reading)
        compose.onNodeWithText("+1 min").assertDoesNotExist()
        compose.onNodeWithContentDescription("Cofnij 15 s").performClick()
        compose.onNodeWithContentDescription("Cofnij 15 s").performTouchInput { longClick() }
        compose.onNodeWithContentDescription("Do przodu 30 s").performTouchInput { longClick() }
        assertEquals(listOf(-15_000L, -60_000L, 60_000L), deltas)
        // music has no such thing: held or not, it is the next song
        compose.runOnUiThread { state = music }
        compose.onNodeWithContentDescription("Następny").performClick()
        assertEquals(listOf("next"), pressed)
    }

    @Test
    fun noAdButtonForAStationWithoutAds() {
        showPlayer(radio)
        compose.onNodeWithText("Pomiń reklamę", substring = true).assertDoesNotExist()
        more("Pomiń reklamę")
        assertEquals(listOf("ad"), pressed)
        compose.runOnUiThread { state = radio.copy(currentStation = station.copy(isAdFree = false)) }
        compose.onNodeWithText("Pomiń reklamę →", substring = true).assertIsDisplayed()
    }

    @Test
    fun startShowsWhatWasChosen() {
        var layout by mutableStateOf(HomeLayout())
        var editing by mutableStateOf(false)
        val recents = listOf(
            RecentPlay(RecentKind.AUDIOBOOK, "Solaris", audiobookId = "b", playedAtMs = 2L),
            RecentPlay(RecentKind.RADIO, "Trójka", stationId = "3", playedAtMs = 1L)
        )
        compose.setContent {
            RadioDriveTheme(themeMode = AppThemeMode.DARK) {
                if (editing) {
                    Column(Modifier.verticalScroll(rememberScrollState())) { HomeSectionsEditor(layout) { layout = it } }
                } else LazyColumn(Modifier.testTag("start")) {
                    homeSectionItems(
                        layout = layout, compact = false, state = reading.copy(stations = listOf(station)), continueWith = recents,
                        onResumeRecent = { pressed += it.id }, onRemoveRecent = {}, onClearRecent = {},
                        onOpenAudiobookDetail = { pressed += "page of ${it.id}" }, onPlayAudiobookQuick = {},
                        podcastTab = null, podcastCount = 3, onPlayMix = {}, selectedCommuteMin = null, onSelectCommuteMin = {},
                        commutePlan = null, podcastCommutePlan = null, orderedStations = listOf(station), onPlayStation = {},
                        albumGroups = emptyList(), onOpenAlbumDetail = {}, onPlayQueue = { _, _, _ -> }, onAddFolderClick = {},
                        onAddAudiobookFolderClick = {}, onOpenRadioHistory = {}, onOpenTab = {}, onEditSections = { editing = true }
                    )
                }
            }
        }
        compose.onNodeWithText("Kontynuuj").assertIsDisplayed()
        compose.onNodeWithContentDescription("Radio: Trójka. Wznów").performClick()
        compose.onNodeWithContentDescription("Audiobook: Solaris. Wznów").performTouchInput { longClick() }
        compose.onNodeWithText("Opis i rozdziały").performClick()
        assertEquals(listOf("radio:3", "page of b"), pressed)
        compose.onNodeWithText("Podcasty (3)").assertDoesNotExist()

        compose.onNodeWithTag("start").performScrollToNode(hasText("Dostosuj Start"))
        compose.onNodeWithText("Dostosuj Start").performClick()
        compose.onNodeWithText("Stacje radiowe").performScrollTo().assertIsOn().performClick().assertIsOff()
        compose.onNodeWithText("Skrót do podcastów").performScrollTo().assertIsOff().performClick()
        compose.onNodeWithContentDescription("Wyżej: Skrót do podcastów").performScrollTo().performClick()
        assertEquals(setOf(HomeSection.STATIONS), layout.hidden)
        assertEquals(HomeSection.PODCASTS, layout.order[layout.order.lastIndex - 1])

        compose.runOnUiThread { editing = false }
        compose.onNodeWithText("Twoje stacje radiowe").assertDoesNotExist()
        compose.onNodeWithTag("start").performScrollToNode(hasText("Podcasty (3)"))
    }

    @Test
    fun addingAStationIsASmallPlus() {
        val add = mutableStateOf(false)
        val history = mutableStateOf(false)
        compose.setContent {
            RadioDriveTheme(themeMode = AppThemeMode.DARK) {
                LazyColumn {
                    radioTabItems(
                        state = radio, onToggleFavoriteStation = {}, onPlayStation = {}, orderedStations = listOf(station), displayedStations = listOf(station),
                        isLandscape = false, radioFilterModeState = mutableIntStateOf(0), showAddStationSheetState = add,
                        showRadioHistorySheetState = history, pendingRemoveStationState = mutableStateOf(null)
                    )
                }
            }
        }
        compose.onAllNodesWithText("Radio 357").onFirst().assertIsDisplayed()
        compose.onNodeWithText("Dodaj stację").assertDoesNotExist()
        compose.onNodeWithContentDescription("Dodaj stację").performClick()
        compose.onNodeWithContentDescription("Historia i zapisane utwory").performClick()
        assertTrue(add.value && history.value)
    }
}
