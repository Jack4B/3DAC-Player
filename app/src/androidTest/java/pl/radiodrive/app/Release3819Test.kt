package pl.radiodrive.app

import androidx.activity.ComponentActivity
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.test.TouchInjectionScope
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipe
import androidx.compose.ui.test.swipeLeft
import androidx.compose.ui.test.swipeRight
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import pl.radiodrive.app.data.EpisodeList
import pl.radiodrive.app.data.EpisodeRule
import pl.radiodrive.app.data.ExtrasSettings
import pl.radiodrive.app.data.PodcastEpisode
import pl.radiodrive.app.data.PodcastFeed
import pl.radiodrive.app.data.PodcastLibraryState
import pl.radiodrive.app.data.PodcastPage
import pl.radiodrive.app.data.PodcastQueue
import pl.radiodrive.app.data.PodcastSubscription
import pl.radiodrive.app.data.QueuedEpisode
import pl.radiodrive.app.model.AppThemeMode
import pl.radiodrive.app.ui.screens.EpisodeListActions
import pl.radiodrive.app.ui.screens.PodcastActions
import pl.radiodrive.app.ui.screens.PodcastBrowseState
import pl.radiodrive.app.ui.screens.PodcastTabModel
import pl.radiodrive.app.ui.screens.podcastsTabItems
import pl.radiodrive.app.ui.screens.rememberQueueDrag
import pl.radiodrive.app.ui.theme.RadioDriveTheme

/** 3.8.19: episodes taken off a list by moving them sideways. */
@RunWith(AndroidJUnit4::class)
class Release3819Test {
    @get:Rule
    val compose = createAndroidComposeRule<ComponentActivity>()

    private val done = mutableListOf<String>()
    private val sub = PodcastSubscription("https://x.pl/rss", "Podcast")
    private fun ep(i: Int) = PodcastEpisode("$i", "Odcinek $i", "https://x.pl/$i.mp3", pubDateMs = System.currentTimeMillis() - i * 3_600_000L)
    private fun q(i: Int) = QueuedEpisode(sub, ep(i))
    private var queue by mutableStateOf(listOf(q(1), q(2)))
    private var browse by mutableStateOf(PodcastBrowseState())

    private fun show(content: @Composable () -> Unit) = compose.setContent { RadioDriveTheme(themeMode = AppThemeMode.DARK, content = content) }

    private fun model(extras: ExtrasSettings, progress: Map<String, Long> = emptyMap()) = PodcastTabModel(
        subscriptions = listOf(sub), progress = progress, browse = browse,
        library = PodcastLibraryState(mapOf(sub.feedUrl to PodcastFeed(sub, (1..3).map(::ep)))),
        extras = extras.copy(podcastInboxSinceMs = 1L, podcastSubscribedAt = mapOf(sub.feedUrl to 1L)),
        actions = PodcastActions(
            search = {}, addByUrl = {}, open = {}, closeFeed = {}, subscribe = {}, unsubscribe = {}, play = { _, i -> done += "play $i" }, markPlayed = { _, _ -> },
            openPage = { browse = browse.copy(page = it) },
            select = { s, e -> browse = browse.copy(selected = PodcastQueue.toggle(browse.selected, QueuedEpisode(s, e))) },
            lists = EpisodeListActions(open = { done += "open $it" }, play = { id, _ -> done += "list $id" }, edit = { done += "edit $it" }, hide = { id, url -> done += "hide $id $url" }, remove = { id, url -> done += "remove $id $url" }),
            removeFromQueue = { url -> done += "off $url"; queue = queue.filterNot { it.audioUrl == url } },
            forgetStarted = { done += "forget $it" },
            markPlayedMany = { done += "played $it" },
            queueMany = { l -> done += "queue ${l.map { it.episode.audioUrl }}" }
        )
    )

    private fun showTab(extras: ExtrasSettings, progress: Map<String, Long> = emptyMap()) = show {
        val list = rememberLazyListState()
        val drag = rememberQueueDrag(list)
        val whole = remember { mutableStateOf(false) }
        LazyColumn(state = list) { podcastsTabItems(model(extras, progress), 2, whole, drag) }
    }

    private fun url(i: Int) = q(i).audioUrl
    private fun swipe(title: String, move: TouchInjectionScope.() -> Unit) {
        compose.onNodeWithText(title).performTouchInput(move)
        compose.waitForIdle()
    }

    @Test
    fun anEpisodeLeavesTheQueueAndComesBack() {
        show {
            val list = rememberLazyListState()
            val drag = rememberQueueDrag(list)
            val whole = remember { mutableStateOf(false) }
            LazyColumn(state = list) { podcastsTabItems(model(ExtrasSettings(podcastQueue = queue)), 2, whole, drag) }
        }
        swipe("Odcinek 1") { swipeLeft(startX = centerX, endX = centerX - 1_200f) }
        compose.onNodeWithText("Odcinek 1").assertDoesNotExist()
        // "Cofnij": in its place, not moved away
        compose.runOnUiThread { queue = listOf(q(1), q(2)) }
        compose.onNodeWithText("Odcinek 1").assertIsDisplayed()
        swipe("Odcinek 2") { swipeRight(startX = centerX, endX = centerX + 1_200f) }
        assertEquals(listOf("off ${url(1)}", "played [${url(2)}]"), done)
    }

    @Test
    fun aSlipOfTheFingerTakesNothing() {
        showTab(ExtrasSettings(podcastQueue = queue))
        swipe("Odcinek 1") { swipe(center, center - Offset(60f, 0f), durationMillis = 600) }
        compose.onNodeWithText("Odcinek 1").assertIsDisplayed()
        assertEquals(emptyList<String>(), done)
    }

    @Test
    fun aStartedEpisodeIsForgotten() {
        showTab(ExtrasSettings(), mapOf(url(1) to 60_000L, url(2) to 60_000L))
        compose.onNodeWithText("W trakcie (2)").assertIsDisplayed()
        swipe("Odcinek 1") { swipeLeft(startX = centerX, endX = centerX - 1_200f) }
        compose.onNodeWithContentDescription("Więcej: Odcinek 2").performClick()
        compose.onNodeWithText("Usuń z „W trakcie”").performClick()
        assertEquals(listOf("forget ${url(1)}", "forget ${url(2)}"), done)
    }

    @Test
    fun onThePageOfNewOnesItDependsOnWhatIsShown() {
        browse = PodcastBrowseState(page = PodcastPage.NEW)
        showTab(ExtrasSettings(), mapOf(url(1) to 60_000L))
        swipe("Odcinek 2") { swipeLeft(startX = centerX, endX = centerX - 1_200f) }
        compose.runOnUiThread { browse = browse.copy(inboxInProgress = true) }
        swipe("Odcinek 1") { swipeLeft(startX = centerX, endX = centerX - 1_200f) }
        assertEquals(listOf("queue [${url(2)}]", "forget ${url(1)}"), done)
    }

    @Test
    fun ownListsHaveItToo() {
        browse = PodcastBrowseState(listOpen = 7L)
        showTab(ExtrasSettings(podcastLists = listOf(EpisodeList(7L, "Na podróż", listOf(q(1))), EpisodeList(8L, "Świeże", rule = EpisodeRule()))))
        swipe("Odcinek 1") { swipeLeft(startX = centerX, endX = centerX - 1_200f) }
        compose.runOnUiThread { browse = PodcastBrowseState(listOpen = 8L) }
        swipe("Odcinek 2") { swipeLeft(startX = centerX, endX = centerX - 1_200f) }
        assertEquals(listOf("remove 7 ${url(1)}", "hide 8 ${url(2)}"), done)
    }
}
