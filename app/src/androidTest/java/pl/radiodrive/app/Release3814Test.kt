package pl.radiodrive.app

import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsOn
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTouchInput
import androidx.test.ext.junit.runners.AndroidJUnit4
import java.time.LocalDate
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import pl.radiodrive.app.data.AsleepPlace
import pl.radiodrive.app.data.ExtrasSettings
import pl.radiodrive.app.data.ListeningStats
import pl.radiodrive.app.data.Place
import pl.radiodrive.app.data.PodcastEpisode
import pl.radiodrive.app.data.PodcastLibraryState
import pl.radiodrive.app.data.PodcastQueue
import pl.radiodrive.app.data.PodcastSubscription
import pl.radiodrive.app.data.QueuedEpisode
import pl.radiodrive.app.model.AppThemeMode
import pl.radiodrive.app.model.PlayerUiState
import pl.radiodrive.app.ui.screens.AlarmSettings
import pl.radiodrive.app.ui.screens.AsleepDialog
import pl.radiodrive.app.ui.screens.JumpBackPill
import pl.radiodrive.app.ui.screens.ListeningStatsDetails
import pl.radiodrive.app.ui.screens.LyricsOffsetRow
import pl.radiodrive.app.ui.screens.PlacesList
import pl.radiodrive.app.ui.screens.PodcastActions
import pl.radiodrive.app.ui.screens.PodcastBrowseState
import pl.radiodrive.app.ui.screens.PodcastTabModel
import pl.radiodrive.app.ui.screens.PremiereBell
import pl.radiodrive.app.ui.screens.StatsPeriodCard
import pl.radiodrive.app.ui.screens.podcastsTabItems
import pl.radiodrive.app.ui.screens.rememberQueueDrag
import pl.radiodrive.app.ui.screens.seriesColors
import pl.radiodrive.app.ui.theme.RadioDriveTheme

/** 3.8.14: dragging the list "Do posłuchania", going back after a jump and after sleep, statistics by period, words in time. */
@RunWith(AndroidJUnit4::class)
class Release3814Test {
    @get:Rule
    val compose = createAndroidComposeRule<ComponentActivity>()

    private val done = mutableListOf<String>()
    private val hour = 3_600_000L

    private fun show(content: @Composable () -> Unit) = compose.setContent { RadioDriveTheme(themeMode = AppThemeMode.DARK, content = content) }

    private fun top(title: String) = compose.onNodeWithText(title).fetchSemanticsNode().positionInRoot.y

    private fun showQueue() = show {
        val sub = PodcastSubscription("https://x.pl/rss", "Podcast")
        var queue by remember { mutableStateOf((1..3).map { QueuedEpisode(sub, PodcastEpisode("$it", "Odcinek $it", "https://x.pl/$it.mp3")) }) }
        val model = PodcastTabModel(
            subscriptions = emptyList(), progress = emptyMap(), browse = PodcastBrowseState(), library = PodcastLibraryState(),
            extras = ExtrasSettings(podcastQueue = queue),
            actions = PodcastActions(
                search = {}, addByUrl = {}, open = {}, closeFeed = {}, subscribe = {}, unsubscribe = {}, play = { _, _ -> }, markPlayed = { _, _ -> },
                playQueue = { done += "play $it" },
                placeInQueue = { url, before ->
                    done += "place ${url.takeLast(5)} ${before?.takeLast(5)}"
                    queue = PodcastQueue.place(queue, url, before)
                }
            )
        )
        val list = rememberLazyListState()
        val drag = rememberQueueDrag(list)
        val whole = remember { mutableStateOf(false) }
        LazyColumn(state = list) { podcastsTabItems(model, 2, whole, drag) }
    }

    @Test
    fun anEpisodeIsDraggedByItsHandle() {
        showQueue()
        compose.onAllNodesWithTag("queue_handle", useUnmergedTree = true).onFirst().performTouchInput {
            down(center)
            advanceEventTime(350L)
            repeat(12) { moveBy(Offset(0f, height / 4f)) }
            up()
        }
        compose.waitForIdle()
        assertEquals(listOf("place 1.mp3 null"), done)
        assertTrue(top("Odcinek 1") > top("Odcinek 3"))
        assertTrue(top("Odcinek 2") < top("Odcinek 3"))
    }

    @Test
    fun aLongPressOnTheRowDragsItToo() {
        showQueue()
        val rowPx = top("Odcinek 2") - top("Odcinek 1")
        compose.onNodeWithText("Odcinek 3").performTouchInput {
            down(center)
            advanceEventTime(1_000L)
            repeat(10) { moveBy(Offset(0f, -rowPx * 0.11f)) }
            up()
        }
        compose.waitForIdle()
        assertEquals(listOf("place 3.mp3 2.mp3"), done)
        assertTrue(top("Odcinek 3") < top("Odcinek 2"))
    }

    @Test
    fun statisticsChangeWithThePeriod() {
        val days = (29 downTo 0).map { ListeningStats.DayStat(LocalDate.now().minusDays(it.toLong()), hour, 0L, 0L, 0L) }
        val details = ListeningStatsDetails(
            days = days,
            comparisons = mapOf(7 to "O 2 h więcej niż tydzień wcześniej"),
            hours = mapOf(7 to List(24) { if (it == 21) 3 * hour else 0L }, 30 to List(24) { if (it == 8) 5 * hour else 0L })
        )
        show { Column(Modifier.verticalScroll(rememberScrollState())) { StatsPeriodCard(details, seriesColors()) } }
        compose.onNodeWithText("Ostatnie 7 dni").assertIsDisplayed()
        compose.onNodeWithText("O 2 h więcej niż tydzień wcześniej").assertIsDisplayed()
        compose.onNodeWithText("Pora dnia").performScrollTo().assertIsDisplayed()
        compose.onNodeWithContentDescription("Godzina 21–22: 3 h 0 min").performScrollTo().performClick()
        compose.onNodeWithText("Godzina 21–22: 3 h 0 min").assertExists()
        compose.onNodeWithText("30 dni").performScrollTo().performClick()
        compose.onNodeWithText("Ostatnie 30 dni").assertIsDisplayed()
        // the sum and the radio in the legend
        compose.onAllNodesWithText("30 h 0 min", substring = true).onFirst().assertIsDisplayed()
        compose.onNodeWithText("O 2 h więcej niż tydzień wcześniej").assertDoesNotExist()
    }

    @Test
    fun aJumpAndANightCanBeUndone() {
        val place = Place("b1", isBook = true, title = "Lód", positionMs = 4_350_000L, wholeMs = 13_267_000L, chapterIndex = 3, chapter = "Rozdział 4", atMs = 1L)
        var asleep by mutableStateOf(false)
        show {
            Column {
                JumpBackPill(place, onClick = { done += "back" })
                PlacesList(listOf(place.copy(positionMs = 60_000L, wholeMs = 60_000L)), onGo = { done += "place ${it.positionMs}" })
            }
            if (asleep) {
                AsleepDialog(
                    AsleepPlace(place, touchedAtMs = 1L, heardMs = 6_000_000L, endedAtMs = 2L, untilTouched = false),
                    onGoBack = { done += "night"; asleep = false },
                    onStay = { done += "stay"; asleep = false }
                )
            }
        }
        compose.onNodeWithText("Wróć: Rozdział 4, 1:12:30").performClick()
        compose.onNodeWithText("Rozdział 4, 1:00").performClick()
        compose.runOnUiThread { asleep = true }
        compose.onNodeWithText("1 h 40 min", substring = true).assertIsDisplayed()
        compose.onNodeWithText("Wróć do 1:12:30").performClick()
        compose.runOnUiThread { asleep = true }
        compose.onNodeWithText("Zostań tu").performClick()
        assertEquals(listOf("back", "place 60000", "night", "stay"), done)
    }

    @Test
    fun wordsBellAndNightQuestionAreSwitched() {
        show {
            var offset by remember { mutableIntStateOf(0) }
            var on by remember { mutableStateOf(false) }
            Column(Modifier.verticalScroll(rememberScrollState())) {
                LyricsOffsetRow(offset, onMove = { offset = if (it == 0) 0 else offset + it })
                PremiereBell(on, onToggle = { on = !on })
                AlarmSettings(PlayerUiState(), "", {}, {}, askAfterSleep = true, onAskAfterSleepChange = { done += "ask $it" })
            }
        }
        compose.onNodeWithContentDescription("Tekst o pół sekundy później").performClick().performClick()
        compose.onNodeWithText("1,0 s później · Cofnij").performClick()
        compose.onNodeWithText("Tekst nie w porę? Przesuń").assertIsDisplayed()
        compose.onNodeWithContentDescription("Przypomnij, gdy się zacznie").performClick()
        compose.onNodeWithContentDescription("Nie przypominaj o premierze").assertIsDisplayed()
        compose.onNodeWithText("Rano zapytaj o miejsce sprzed snu").performScrollTo().assertIsOn().performClick()
        assertEquals(listOf("ask false"), done)
    }
}
