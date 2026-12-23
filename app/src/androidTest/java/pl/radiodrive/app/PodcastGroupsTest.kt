package pl.radiodrive.app

import androidx.activity.ComponentActivity
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.hasScrollToNodeAction
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToNode
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import pl.radiodrive.app.data.ExtrasSettings
import pl.radiodrive.app.data.PodcastEpisode
import pl.radiodrive.app.data.PodcastFeed
import pl.radiodrive.app.data.PodcastGroups
import pl.radiodrive.app.data.PodcastLibraryState
import pl.radiodrive.app.data.PodcastSubscription
import pl.radiodrive.app.model.AppThemeMode
import pl.radiodrive.app.ui.screens.PodcastActions
import pl.radiodrive.app.ui.screens.PodcastBrowseState
import pl.radiodrive.app.ui.screens.PodcastTabModel
import pl.radiodrive.app.ui.screens.podcastsTabItems
import pl.radiodrive.app.ui.screens.rememberQueueDrag
import pl.radiodrive.app.ui.theme.RadioDriveTheme

/** The Podcasts tab with groups: "Dla Ciebie", choosing a group, playing its new episodes, last searches. */
@RunWith(AndroidJUnit4::class)
class PodcastGroupsTest {
    @get:Rule
    val compose = createAndroidComposeRule<ComponentActivity>()

    private val played = mutableListOf<List<String>>()
    private val searched = mutableListOf<String>()

    @Test
    fun aGroupNarrowsTheTab() {
        val hour = 3_600_000L
        val now = System.currentTimeMillis()
        val subs = listOf("Alfa", "Beta", "Gamma").map { PodcastSubscription("https://$it.pl/rss", it) }
        val feeds = subs.associate { s ->
            s.feedUrl to PodcastFeed(s, (1..2).map { PodcastEpisode("$it", "${s.title} odc $it", "https://${s.title}.pl/$it.mp3", now - it * hour, hour) })
        }
        var extras = ExtrasSettings(podcastInboxSinceMs = now - 100 * hour, podcastSearches = listOf("p|kryminał", "y|kanał zero"))
        extras = PodcastGroups.assign(extras, listOf(subs[0].feedUrl), "Historia")
        extras = PodcastGroups.assign(extras, listOf(subs[1].feedUrl), "AI")
        compose.setContent {
            var browse by remember { mutableStateOf(PodcastBrowseState()) }
            val model = PodcastTabModel(
                subscriptions = subs, progress = emptyMap(), browse = browse, library = PodcastLibraryState(feeds = feeds), extras = extras,
                actions = PodcastActions(
                    search = { searched += it }, addByUrl = {}, open = {}, closeFeed = {}, subscribe = {}, unsubscribe = {}, play = { _, _ -> }, markPlayed = { _, _ -> },
                    setGroup = { browse = browse.copy(group = it) },
                    openPage = { browse = browse.copy(page = it) },
                    playSet = { l, _ -> played += l.map { it.episode.title } }
                ),
                listenedMs = mapOf(subs[0].feedUrl to 5 * hour, subs[1].feedUrl to 2 * hour),
                bookmarkCount = 2
            )
            val list = rememberLazyListState()
            val drag = rememberQueueDrag(list)
            RadioDriveTheme(themeMode = AppThemeMode.DARK) { LazyColumn(state = list) { podcastsTabItems(model, 2, mutableStateOf(false), drag) } }
        }
        val list = compose.onAllNodes(hasScrollToNodeAction()).onFirst()
        // the last searches come with the search field in use
        compose.onNodeWithText("kryminał").assertDoesNotExist()
        compose.onNode(hasSetTextAction()).performClick()
        compose.onNodeWithText("kryminał").performClick()
        assertEquals(listOf("kryminał"), searched)
        list.performScrollToNode(hasText("Dla Ciebie"))
        list.performScrollToNode(hasText("Zakładki w odcinkach (2)"))

        // the podcasts, by group
        list.performScrollToNode(hasText("Do słuchania"))
        compose.onNode(hasText("Podcasty") and SemanticsMatcher.expectValue(SemanticsProperties.Role, Role.RadioButton)).performClick()
        list.performScrollToNode(hasText("Historia (2)"))
        compose.onNodeWithText("Historia (2)").performClick()
        list.performScrollToNode(hasText("Historia (1)"))
        compose.onAllNodes(hasText("Beta", substring = true)).assertCountEquals(0)
        // and what is new in that group
        list.performScrollToNode(hasText("Nowe (6)"))
        compose.onAllNodes(hasText("Nowe (6)")).onFirst().performClick()
        list.performScrollToNode(hasText("Graj nowe: Historia (2)"))
        compose.onNodeWithText("Graj nowe: Historia (2)").performClick()
        assertEquals(listOf(listOf("Alfa odc 1", "Alfa odc 2")), played)
    }
}
