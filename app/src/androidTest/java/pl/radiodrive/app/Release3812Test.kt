package pl.radiodrive.app

import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Text
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsOff
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import pl.radiodrive.app.data.GlobalSearchResults
import pl.radiodrive.app.model.AppThemeMode
import pl.radiodrive.app.model.Audiobook
import pl.radiodrive.app.model.AudiobookChapter
import pl.radiodrive.app.model.MainTab
import pl.radiodrive.app.model.OfflineSortOrder
import pl.radiodrive.app.model.OfflineTrack
import pl.radiodrive.app.model.PlayerUiState
import pl.radiodrive.app.model.RadioStation
import pl.radiodrive.app.ui.screens.AlarmSettings
import pl.radiodrive.app.ui.screens.GlobalSearchActions
import pl.radiodrive.app.ui.screens.GlobalSearchSheet
import pl.radiodrive.app.ui.screens.LibraryFilter
import pl.radiodrive.app.ui.screens.LibraryToolbar
import pl.radiodrive.app.ui.screens.LocalSettingsTarget
import pl.radiodrive.app.ui.screens.SettingsAdvanced
import pl.radiodrive.app.ui.screens.SettingsSwitchRow
import pl.radiodrive.app.ui.screens.radioTabItems
import pl.radiodrive.app.ui.theme.RadioDriveTheme

/** 3.8.12: one search, covers higher up, plain words, rare settings out of the way. */
@RunWith(AndroidJUnit4::class)
class Release3812Test {
    @get:Rule
    val compose = createAndroidComposeRule<ComponentActivity>()

    private val pressed = mutableListOf<String>()
    private val station = RadioStation(id = "357", code = "357", name = "Radio 357", streamUrl = "", subtitle = "Muzyka i rozmowy", isAdFree = true)
    private val track = OfflineTrack("u1", "Arahja", "Kult", "Spokojnie", 1, "f", "Muzyka", durationMs = 240_000L)
    private val book = Audiobook("b", "Kult i inne", "Lem", "r", "Książki", chapters = listOf(AudiobookChapter("c", "b", "1", 0, 1_000L)))

    private fun waitFor(text: String) = compose.waitUntil(5_000) { compose.onAllNodesWithText(text).fetchSemanticsNodes().isNotEmpty() }

    @Test
    fun theSearchStartsWithTheTabItWasOpenedFrom() {
        val shown = mutableListOf<LibraryFilter>()
        val actions = GlobalSearchActions(
            playStation = {}, openGroup = {}, playTrack = { pressed += it.title }, openAudiobook = {}, playBookmark = { _, _ -> },
            playPlaylist = {}, openPodcast = {}, playEpisode = { _, _ -> }, showInTab = { shown += it }
        )
        val results = GlobalSearchResults(stations = listOf(station), tracks = listOf(track), audiobooks = listOf(book))
        compose.setContent {
            RadioDriveTheme(themeMode = AppThemeMode.DARK) {
                GlobalSearchSheet("kult", results, {}, actions, onDismiss = { pressed += "closed" }, openedFrom = MainTab.AUDIOBOOKS)
            }
        }
        waitFor("Audiobooki")
        fun top(text: String) = compose.onNodeWithText(text).fetchSemanticsNode().boundsInRoot.top
        val tops = listOf("Audiobooki", "Radio", "Utwory").map(::top)
        assertEquals(tops.sorted(), tops)
        compose.onNodeWithText("Pokaż wszystkie w Muzyce").performClick()
        compose.onNodeWithText("Pokaż wszystkie w Książkach").performClick()
        assertEquals(listOf(LibraryFilter(MainTab.MUSIC, "kult"), LibraryFilter(MainTab.AUDIOBOOKS, "kult")), shown)
        assertEquals(listOf("closed", "closed"), pressed)
    }

    @Test
    fun theLibraryRowHasSortingTheMenuAndWhatIsLookedFor() {
        compose.setContent {
            RadioDriveTheme(themeMode = AppThemeMode.DARK) {
                LibraryToolbar(
                    sortOptions = OfflineSortOrder.entries, sortOrder = OfflineSortOrder.NAME_ASC, sortLabel = { it.labelPl },
                    onSort = { pressed += it.name }, query = "kult", onClearQuery = { pressed += "clear" }, syncing = "Szukam nowych plików…",
                    menu = { close -> DropdownMenuItem(text = { Text("Dodaj folder") }, onClick = { close(); pressed += "folder" }) }
                ) {}
            }
        }
        compose.onNodeWithText("Szukam nowych plików…").assertIsDisplayed()
        compose.onNodeWithText("„kult”").performClick()
        compose.onNodeWithContentDescription("Sortuj").performClick()
        compose.onNodeWithText("Z–A").performClick()
        compose.onNodeWithContentDescription("Więcej opcji biblioteki").performClick()
        compose.onNodeWithText("Dodaj folder").performClick()
        assertEquals(listOf("clear", "NAME_DESC", "folder"), pressed)
    }

    @Test
    fun rareSettingsWaitUntilAskedFor() {
        val target = mutableStateOf<String?>(null)
        compose.setContent {
            RadioDriveTheme(themeMode = AppThemeMode.DARK) {
                CompositionLocalProvider(LocalSettingsTarget provides target.value) {
                    Column(Modifier.verticalScroll(rememberScrollState())) {
                        SettingsAdvanced("rzadkie") { SettingsSwitchRow("Ochrona przed przesterem", "", false) {} }
                        AlarmSettings(PlayerUiState(), "", { pressed += "alarm" }, { pressed += "shake $it" }, askAfterSleep = true, onAskAfterSleepChange = {})
                    }
                }
            }
        }
        compose.onNodeWithText("Ochrona przed przesterem").assertDoesNotExist()
        compose.onNodeWithText("Zaawansowane").performClick()
        compose.onNodeWithText("Ochrona przed przesterem").assertIsDisplayed().assertIsOff()
        compose.onNodeWithText("Zaawansowane").performClick()
        compose.onNodeWithText("Ochrona przed przesterem").assertDoesNotExist()
        // picked in the search
        compose.runOnUiThread { target.value = "Ochrona przed przesterem" }
        compose.onNodeWithText("Ochrona przed przesterem").assertIsDisplayed()

        compose.onNodeWithText("Wyłączony").performScrollTo().assertIsDisplayed()
        compose.onNodeWithText("Ustaw budzik z radiem lub playlistą").performScrollTo().performClick()
        compose.onNodeWithText("Potrząśnij, aby przedłużyć minutnik snu").performScrollTo().performClick()
        assertEquals("alarm", pressed.first())
        assertEquals(2, pressed.size)
    }

    @Test
    fun theStationOnAirShowsItsSong() {
        val withAds = station.copy(id = "z", name = "Radio ZET", subtitle = "Przeboje", isAdFree = false)
        val state = PlayerUiState(isPlaying = true, currentStation = station, stations = listOf(station, withAds), liveSubtitle = "Kult · Arahja")
        compose.setContent {
            RadioDriveTheme(themeMode = AppThemeMode.DARK) {
                LazyColumn {
                    radioTabItems(
                        state = state, onToggleFavoriteStation = {}, onPlayStation = {}, orderedStations = state.stations,
                        displayedStations = state.stations, isLandscape = false, radioFilterModeState = mutableIntStateOf(0),
                        showAddStationSheetState = mutableStateOf(false), showRadioHistorySheetState = mutableStateOf(false),
                        pendingRemoveStationState = mutableStateOf(null)
                    )
                }
            }
        }
        compose.onNodeWithText("Kult · Arahja").assertIsDisplayed()
        compose.onNodeWithText("Muzyka i rozmowy").assertDoesNotExist()
        compose.onNodeWithText("Przeboje").assertIsDisplayed()
        compose.onNodeWithText("Pomija reklamy").assertIsDisplayed()
    }
}
