package pl.radiodrive.app

import androidx.activity.ComponentActivity
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onLast
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performImeAction
import androidx.compose.ui.test.performTextInput
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.Assert.assertEquals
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

/** 3.8.13: the Podcasts tab without the big search card and with a short list "Do posłuchania". */
@RunWith(AndroidJUnit4::class)
class Release3813Test {
    @get:Rule
    val compose = createAndroidComposeRule<ComponentActivity>()

    private val done = mutableListOf<String>()

    private fun show(queued: Int) = compose.setContent {
        val sub = PodcastSubscription("https://x.pl/rss", "Podcast")
        val queue = (1..queued).map { QueuedEpisode(sub, PodcastEpisode("$it", "Odcinek $it", "https://x.pl/$it.mp3")) }
        val model = PodcastTabModel(
            subscriptions = emptyList(), progress = emptyMap(), browse = PodcastBrowseState(), library = PodcastLibraryState(),
            extras = ExtrasSettings(podcastQueue = queue),
            actions = PodcastActions(
                search = { done += "search $it" }, addByUrl = { done += "url $it" }, open = {}, closeFeed = {}, subscribe = {}, unsubscribe = {},
                play = { _, _ -> }, markPlayed = { _, _ -> }, browseCategory = { done += "catalog" },
                playQueue = { done += "play $it" }, placeInQueue = { url, before -> done += "place ${url.takeLast(5)} ${before?.takeLast(5)}" }, removeFromQueue = { done += "remove ${it.takeLast(5)}" }
            )
        )
        val whole = remember { mutableStateOf(false) }
        val list = rememberLazyListState()
        val drag = rememberQueueDrag(list)
        RadioDriveTheme(themeMode = AppThemeMode.DARK) { LazyColumn(state = list) { podcastsTabItems(model, 2, whole, drag) } }
    }

    @Test
    fun searchIsOneRowUntilItIsUsed() {
        show(queued = 0)
        compose.onNodeWithText("Znajdź podcast lub film").assertIsDisplayed()
        compose.onNodeWithText("YouTube").assertDoesNotExist()
        compose.onNodeWithContentDescription("Katalog podcastów").performClick()
        val field = compose.onNode(hasSetTextAction())
        field.performClick()
        compose.onNodeWithText("YouTube").assertIsDisplayed()
        field.performTextInput("dukaj")
        // the keyboard's own search key
        field.performImeAction()
        compose.onNodeWithText("Szukaj").assertIsDisplayed()
        assertEquals(listOf("catalog", "search dukaj"), done)
        compose.onNodeWithContentDescription("Zamknij szukanie").performClick()
        compose.onNodeWithText("YouTube").assertDoesNotExist()
    }

    @Test
    fun theListIsShortAndPlaysAsAWhole() {
        show(queued = 6)
        compose.onNodeWithText("Graj").performClick()
        compose.onNodeWithText("Odcinek 4").assertDoesNotExist()
        val menus = compose.onAllNodesWithContentDescription("Opcje odcinka na liście")
        menus.assertCountEquals(3)
        // the first one cannot go higher
        menus.onFirst().performClick()
        compose.onNodeWithText("Wyżej").assertDoesNotExist()
        compose.onNodeWithText("Niżej").performClick()
        menus.onLast().performClick()
        compose.onNodeWithText("Na początek").performClick()
        menus.onLast().performClick()
        compose.onNodeWithText("Usuń z listy").performClick()
        assertEquals(listOf("play 0", "place 1.mp3 3.mp3", "place 3.mp3 1.mp3", "remove 3.mp3"), done)
        compose.onNodeWithText("Pokaż całą listę (6)").performClick()
        compose.onNodeWithText("Odcinek 4").assertExists()
    }
}
