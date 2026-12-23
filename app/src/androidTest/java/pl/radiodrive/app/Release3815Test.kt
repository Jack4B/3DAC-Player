package pl.radiodrive.app

import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.unit.dp
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import pl.radiodrive.app.data.ExtrasSettings
import pl.radiodrive.app.data.PodcastEpisode
import pl.radiodrive.app.data.PodcastLibraryState
import pl.radiodrive.app.data.PodcastSubscription
import pl.radiodrive.app.data.QueuedEpisode
import pl.radiodrive.app.model.AppThemeMode
import pl.radiodrive.app.ui.screens.PodcastActions
import pl.radiodrive.app.ui.screens.PodcastBrowseState
import pl.radiodrive.app.ui.screens.PodcastTabModel
import pl.radiodrive.app.ui.screens.podcastsTabItems
import pl.radiodrive.app.ui.screens.rememberQueueDrag
import pl.radiodrive.app.ui.theme.RadioDriveTheme

/** 3.8.15: scrolling with the thumb over the arrows of "Do posłuchania" scrolls; only a held row moves. */
@RunWith(AndroidJUnit4::class)
class Release3815Test {
    @get:Rule
    val compose = createAndroidComposeRule<ComponentActivity>()

    private val done = mutableListOf<String>()
    private var scrolledPx = { 0 }

    private fun show() = compose.setContent {
        val sub = PodcastSubscription("https://x.pl/rss", "Podcast")
        val queue = remember { (1..12).map { QueuedEpisode(sub, PodcastEpisode("$it", "Odcinek nr $it.", "https://x.pl/$it.mp3")) } }
        val model = PodcastTabModel(
            subscriptions = emptyList(), progress = emptyMap(), browse = PodcastBrowseState(), library = PodcastLibraryState(),
            extras = ExtrasSettings(podcastQueue = queue),
            actions = PodcastActions(
                search = {}, addByUrl = {}, open = {}, closeFeed = {}, subscribe = {}, unsubscribe = {}, play = { _, _ -> }, markPlayed = { _, _ -> },
                playQueue = { done += "play $it" }, placeInQueue = { url, before -> done += "place $url $before" }
            )
        )
        val list = rememberLazyListState()
        val drag = rememberQueueDrag(list)
        val whole = remember { mutableStateOf(true) }
        scrolledPx = { list.firstVisibleItemIndex * 10_000 + list.firstVisibleItemScrollOffset }
        RadioDriveTheme(themeMode = AppThemeMode.DARK) {
            LazyColumn(state = list, modifier = Modifier.height(500.dp).testTag("list")) { podcastsTabItems(model, 2, whole, drag) }
        }
    }

    /** Up over the arrows of the third episode, after the finger has rested there for [restMs]. */
    private fun swipeOverTheArrows(restMs: Long) {
        compose.onAllNodesWithTag("queue_handle", useUnmergedTree = true)[2].performTouchInput {
            down(center)
            advanceEventTime(restMs)
            repeat(10) { moveBy(Offset(0f, -height / 5f)) }
            up()
        }
        compose.waitForIdle()
    }

    @Test
    fun aSwipeOverTheArrowsScrollsTheList() {
        show()
        swipeOverTheArrows(restMs = 0L)
        assertEquals(emptyList<String>(), done)
        assertTrue(scrolledPx() > 0)
    }

    @Test
    fun aShortRestBeforeASwipeStillScrolls() {
        show()
        swipeOverTheArrows(restMs = 180L)
        assertEquals(emptyList<String>(), done)
        assertTrue(scrolledPx() > 0)
    }

    @Test
    fun aSlowSwipeOverARowScrolls() {
        show()
        compose.onNodeWithText("Odcinek nr 3.").performTouchInput {
            down(center)
            // a finger that sets off slowly: 1 dp in every frame
            repeat(70) { moveBy(Offset(0f, -1.dp.toPx()), delayMillis = 16L) }
            up()
        }
        compose.waitForIdle()
        assertEquals(emptyList<String>(), done)
        assertTrue(scrolledPx() > 0)
    }

    @Test
    fun aLazyStartOfAScrollDoesNotLiftARow() {
        show()
        compose.onNodeWithText("Odcinek nr 3.").performTouchInput {
            down(center)
            // creeps for half a second, less than the list needs to start scrolling
            repeat(35) { moveBy(Offset(0f, -0.2.dp.toPx()), delayMillis = 16L) }
            repeat(20) { moveBy(Offset(0f, -6.dp.toPx()), delayMillis = 16L) }
            up()
        }
        compose.waitForIdle()
        assertEquals(emptyList<String>(), done)
        assertTrue(scrolledPx() > 0)
    }

    @Test
    fun heldArrowsMoveTheEpisode() {
        show()
        swipeOverTheArrows(restMs = 350L)
        assertEquals(1, done.size)
        assertTrue(done.single().startsWith("place https://x.pl/3.mp3"))
    }

    @Test
    fun aTouchThatStopsAMovingListDoesNotLiftARow() {
        show()
        compose.mainClock.autoAdvance = false
        compose.onNodeWithTag("list").performTouchInput {
            down(Offset(width / 2f, height * 0.8f))
            repeat(4) { moveBy(Offset(0f, -height / 25f), delayMillis = 8L) }
            up()
        }
        // the list still runs
        compose.mainClock.advanceTimeBy(48L)
        compose.onNodeWithTag("list").performTouchInput {
            down(Offset(width / 2f, height / 2f))
            advanceEventTime(900L)
            repeat(5) { moveBy(Offset(0f, height / 20f)) }
            up()
        }
        compose.mainClock.autoAdvance = true
        compose.waitForIdle()
        assertEquals(emptyList<String>(), done)
    }

    @Test
    fun aRowHeldAndLetGoStaysAndDoesNotPlay() {
        show()
        compose.onNodeWithText("Odcinek nr 2.").performTouchInput {
            down(center)
            advanceEventTime(900L)
            up()
        }
        compose.waitForIdle()
        assertEquals(emptyList<String>(), done)
    }
}
