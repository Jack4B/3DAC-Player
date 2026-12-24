package pl.radiodrive.app

import androidx.activity.ComponentActivity
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isToggleable
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToIndex
import androidx.compose.ui.test.performScrollToNode
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import pl.radiodrive.app.data.ExtrasSettings
import pl.radiodrive.app.data.PodcastEpisode
import pl.radiodrive.app.data.PodcastFeed
import pl.radiodrive.app.data.PodcastLibraryState
import pl.radiodrive.app.data.PodcastPage
import pl.radiodrive.app.data.PodcastSubscription
import pl.radiodrive.app.model.AppThemeMode
import pl.radiodrive.app.ui.screens.InboxDayActions
import pl.radiodrive.app.ui.screens.PodcastActions
import pl.radiodrive.app.ui.screens.PodcastBrowseState
import pl.radiodrive.app.ui.screens.PodcastTabModel
import pl.radiodrive.app.ui.screens.podcastsTabItems
import pl.radiodrive.app.ui.screens.rememberQueueDrag
import pl.radiodrive.app.ui.theme.RadioDriveTheme

/** 3.8.22: "Nowe" shows a few episodes of each day, and a day has its own page with its podcasts to pick from. */
@RunWith(AndroidJUnit4::class)
class Release3822Test {
    @get:Rule
    val compose = createAndroidComposeRule<ComponentActivity>()

    private val dayMs = 86_400_000L
    private val now = System.currentTimeMillis()
    private val played = mutableListOf<Int>()
    private var browse by mutableStateOf(PodcastBrowseState(page = PodcastPage.NEW))

    private fun podcast(name: String, vararg agesInDays: Int) = PodcastSubscription("https://x.pl/$name", name).let { sub ->
        PodcastFeed(sub, agesInDays.mapIndexed { i, age -> PodcastEpisode("$name$i", "$name odcinek ${i + 1}", "https://x.pl/$name$i.mp3", pubDateMs = now - age * dayMs - i) })
    }

    private fun showNew(vararg feeds: PodcastFeed) = compose.setContent {
        RadioDriveTheme(themeMode = AppThemeMode.DARK) {
            val list = rememberLazyListState()
            val drag = rememberQueueDrag(list)
            val whole = remember { mutableStateOf(false) }
            val model = PodcastTabModel(
                subscriptions = feeds.map { it.subscription }, progress = emptyMap(), browse = browse,
                library = PodcastLibraryState(feeds.associateBy { it.subscription.feedUrl }),
                extras = ExtrasSettings(podcastInboxSinceMs = 1L, podcastSubscribedAt = feeds.associate { it.subscription.feedUrl to 1L }),
                actions = PodcastActions(
                    search = {}, addByUrl = {}, open = {}, closeFeed = {}, subscribe = {}, unsubscribe = {}, play = { _, _ -> }, markPlayed = { _, _ -> },
                    day = InboxDayActions(
                        open = { day, picked -> browse = browse.copy(inboxDay = day, inboxDayPicked = picked) },
                        close = { browse = browse.copy(inboxDay = null) },
                        pick = { browse = browse.copy(inboxDayPicked = it) }
                    ),
                    playSet = { eps, _ -> played += eps.size }
                )
            )
            LazyColumn(state = list, modifier = Modifier.testTag("list")) { podcastsTabItems(model, 2, whole, drag) }
        }
    }

    private fun toTop() = compose.onNodeWithTag("list").performScrollToIndex(0)

    private fun scrollTo(text: String) = compose.onNodeWithTag("list").performScrollToNode(hasText(text, substring = true))

    private fun scrollToDay(name: String) = compose.onNodeWithTag("list").performScrollToNode(hasContentDescription(name, substring = true))

    @Test
    fun aBusyDayShowsAFewAndOpensWhole() {
        showNew(podcast("Zero", *IntArray(20) { 0 }), podcast("Sport", 0, 0, 1))
        scrollToDay("Dzisiaj, ")
        compose.onNode(hasContentDescription("22 nowe odcinki", substring = true)).assertIsDisplayed()
        scrollTo("Pokaż wszystkie z tego dnia (22)")
        compose.onNodeWithText("Zero odcinek 20").assertDoesNotExist()
        compose.onNodeWithText("Pokaż wszystkie z tego dnia (22)").performClick()

        toTop()
        compose.onNodeWithText("22 nowe odcinki · 2 podcasty").assertIsDisplayed()
        compose.onNode(hasText("Sport") and isToggleable()).performClick()
        compose.onNodeWithText("Wybrane: 1 z 2").assertIsDisplayed()
        compose.onNodeWithText("Graj wybrane (2)").performClick()
        compose.onNodeWithText("Wyczyść").performClick()
        compose.onNodeWithText("Graj wszystkie (22)").performClick()
        assertEquals(listOf(2, 22), played)
        scrollTo("Zero odcinek 20")

        toTop()
        compose.onNodeWithContentDescription("Wróć").performClick()
        scrollToDay("Wczoraj, ")
    }

    @Test
    fun onlyPodcastsOfThatDayCanBePicked() {
        showNew(podcast("Zero", 0, 0), podcast("Sport", 1), podcast("Auto", 1, 1))
        scrollToDay("Wczoraj, ")
        compose.onNode(hasContentDescription("Wczoraj, ", substring = true)).performClick()
        compose.onNodeWithText("3 nowe odcinki · 2 podcasty").assertIsDisplayed()
        compose.onNodeWithText("Zero").assertDoesNotExist()
        compose.onNodeWithText("Wybierz podcasty, których chcesz posłuchać").assertIsDisplayed()
    }

    @Test
    fun olderDaysAreOnlyNamed() {
        showNew(podcast("Zero", 0, 10, 10, 12))
        scrollTo("Wcześniej")
        compose.onNodeWithText("Zero odcinek 2").assertDoesNotExist()
        // a page of the calendar
        scrollToDay(", 2 nowe odcinki")
        compose.onNode(hasContentDescription(", 2 nowe odcinki", substring = true)).performClick()
        compose.onNodeWithText("Graj wszystkie (2)").assertIsDisplayed()
        compose.onNodeWithText("Zero odcinek 2").assertIsDisplayed()
    }
}
