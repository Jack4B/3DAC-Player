package pl.radiodrive.app

import androidx.activity.ComponentActivity
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.hasScrollToNodeAction
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performTextInput
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import pl.radiodrive.app.data.EpisodeSearch
import pl.radiodrive.app.data.ExtrasSettings
import pl.radiodrive.app.data.PodcastChapter
import pl.radiodrive.app.data.PodcastEpisode
import pl.radiodrive.app.data.PodcastFeed
import pl.radiodrive.app.data.PodcastLibraryState
import pl.radiodrive.app.data.PodcastSubscription
import pl.radiodrive.app.model.AppThemeMode
import pl.radiodrive.app.ui.screens.ListenNextCard
import pl.radiodrive.app.ui.screens.PodcastActions
import pl.radiodrive.app.ui.screens.PodcastBrowseState
import pl.radiodrive.app.ui.screens.PodcastTabModel
import pl.radiodrive.app.ui.screens.podcastsTabItems
import pl.radiodrive.app.ui.screens.rememberQueueDrag
import pl.radiodrive.app.ui.theme.RadioDriveTheme

/** Searching in own episodes, also inside one podcast, and "Słuchaj dalej". */
@RunWith(AndroidJUnit4::class)
class EpisodeSearchTest {
    @get:Rule
    val compose = createAndroidComposeRule<ComponentActivity>()

    private val hour = 3_600_000L
    private val now = System.currentTimeMillis()
    private val sub = PodcastSubscription("https://zero.pl/rss", "Kanał Zero")
    private val feed = PodcastFeed(
        sub,
        (1..20).map {
            PodcastEpisode(
                "$it", "Odcinek $it", "https://zero.pl/$it.mp3", now - it * hour, hour,
                chapters = if (it == 7) listOf(PodcastChapter(0, "Wstęp"), PodcastChapter(120_000, "Żużel w Lesznie")) else emptyList()
            )
        }
    )

    private val wholeQueue = mutableStateOf(false)
    private val playedAt = mutableListOf<Pair<Int, Long>>()

    private fun show(open: PodcastFeed?) = compose.setContent {
        var browse by remember { mutableStateOf(PodcastBrowseState(feed = open)) }
        val model = PodcastTabModel(
            subscriptions = listOf(sub), progress = emptyMap(), browse = browse,
            library = PodcastLibraryState(feeds = mapOf(sub.feedUrl to feed)), extras = ExtrasSettings(),
            actions = PodcastActions(
                search = {}, addByUrl = {}, open = {}, closeFeed = {}, subscribe = {}, unsubscribe = {}, play = { _, _ -> }, markPlayed = { _, _ -> },
                playAt = { _, i, ms -> playedAt += i to ms },
                searchEpisodes = { browse = browse.copy(episodesFound = EpisodeSearch.search(it, listOf(feed))) },
                filterFeed = { browse = browse.copy(feedFound = if (it.isBlank()) null else EpisodeSearch.search(it, listOf(feed))) }
            )
        )
        val list = rememberLazyListState()
        val drag = rememberQueueDrag(list)
        RadioDriveTheme(themeMode = AppThemeMode.DARK) { LazyColumn(state = list) { podcastsTabItems(model, 2, wholeQueue, drag) } }
    }

    @Test
    fun aChapterIsFoundAndPlayed() {
        show(open = null)
        // one row until it is used
        compose.onNodeWithText("Moje odcinki").assertDoesNotExist()
        compose.onNode(hasSetTextAction()).performClick()
        compose.onNodeWithText("Moje odcinki").performClick()
        compose.onNode(hasSetTextAction()).performTextInput("zuzel")
        compose.onNodeWithText("Szukaj w odcinkach").performClick()
        compose.onAllNodes(hasScrollToNodeAction()).onFirst().performScrollToNode(hasText("2:00 Żużel w Lesznie"))
        compose.onNodeWithText("2:00 Żużel w Lesznie").performClick()
        assertEquals(listOf(6 to 120_000L), playedAt)
    }

    @Test
    fun anOpenPodcastIsFiltered() {
        show(open = feed)
        val list = compose.onAllNodes(hasScrollToNodeAction()).onFirst()
        list.performScrollToNode(hasSetTextAction())
        compose.onNode(hasSetTextAction()).performTextInput("żużel")
        list.performScrollToNode(hasText("Znalezione (1)"))
        list.performScrollToNode(hasText("Odcinek 7"))
    }

    @Test
    fun listenNextSaysWhatPlaysAndPlays() {
        val items = feed.episodes.take(3).map { pl.radiodrive.app.data.QueuedEpisode(sub, it) }
        var plays = 0
        compose.setContent {
            RadioDriveTheme(themeMode = AppThemeMode.DARK) { ListenNextCard(items, mapOf(items[0].audioUrl to hour / 2), onPlay = { plays++ }) }
        }
        compose.onNodeWithText("Odcinek 1").assertExists()
        compose.onNodeWithText("zostało 30m · potem 2 odcinki").assertExists()
        compose.onNodeWithContentDescription("Graj: Słuchaj dalej").performClick()
        assertEquals(1, plays)
    }
}
