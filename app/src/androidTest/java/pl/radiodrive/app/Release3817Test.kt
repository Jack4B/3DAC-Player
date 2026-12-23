package pl.radiodrive.app

import androidx.activity.ComponentActivity
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.longClick
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTouchInput
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import pl.radiodrive.app.data.EpisodeList
import pl.radiodrive.app.data.ExtrasSettings
import pl.radiodrive.app.data.PodcastCodec
import pl.radiodrive.app.data.PodcastEpisode
import pl.radiodrive.app.data.PodcastFeed
import pl.radiodrive.app.data.PodcastLibraryState
import pl.radiodrive.app.data.PodcastPage
import pl.radiodrive.app.data.PodcastQueue
import pl.radiodrive.app.data.PodcastSubscription
import pl.radiodrive.app.data.QueuedEpisode
import pl.radiodrive.app.model.AppThemeMode
import pl.radiodrive.app.ui.screens.EpisodeListActions
import pl.radiodrive.app.ui.screens.EpisodeSelectionActions
import pl.radiodrive.app.ui.screens.EpisodeSelectionBar
import pl.radiodrive.app.ui.screens.PodcastActions
import pl.radiodrive.app.ui.screens.PodcastBrowseState
import pl.radiodrive.app.ui.screens.PodcastTabModel
import pl.radiodrive.app.ui.screens.TrackActionsMenu
import pl.radiodrive.app.ui.screens.podcastsTabItems
import pl.radiodrive.app.ui.screens.rememberQueueDrag
import pl.radiodrive.app.ui.screens.startListItems
import pl.radiodrive.app.ui.theme.RadioDriveTheme

/** 3.8.17: the three parts of the Podcasts tab, ticking several episodes, own lists on Start, the same menus. */
@RunWith(AndroidJUnit4::class)
class Release3817Test {
    @get:Rule
    val compose = createAndroidComposeRule<ComponentActivity>()

    private val done = mutableListOf<String>()
    private val sub = PodcastSubscription("https://x.pl/rss", "Podcast")
    private fun ep(i: Int) = PodcastEpisode("$i", "Odcinek $i", "https://x.pl/$i.mp3", pubDateMs = System.currentTimeMillis() - i * 3_600_000L)
    private fun q(i: Int) = QueuedEpisode(sub, ep(i))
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
            lists = EpisodeListActions(open = { done += "open $it" }, play = { id, _ -> done += "list $id" }, showOnStart = { id, on -> done += "start $id $on" })
        )
    )

    private fun showTab(extras: ExtrasSettings) = show {
        val list = rememberLazyListState()
        val drag = rememberQueueDrag(list)
        val whole = remember { mutableStateOf(false) }
        LazyColumn(state = list) { podcastsTabItems(model(extras), 2, whole, drag) }
    }

    @Test
    fun oneTapLeadsToEachPartOfTheTab() {
        showTab(ExtrasSettings(podcastQueue = listOf(q(1))))
        compose.onNodeWithText("Do słuchania").assertIsSelected()
        compose.onNodeWithText("Do posłuchania (1)").assertIsDisplayed()
        compose.onNodeWithText("Odcinek 2").assertDoesNotExist()
        compose.onNodeWithText("Podcasty").performClick()
        compose.onNodeWithText("Twoje podcasty (1)").assertIsDisplayed()
        compose.onNodeWithText("Do posłuchania (1)").assertDoesNotExist()
        compose.onNodeWithText("Do słuchania").performClick()
        compose.onNodeWithText("Do posłuchania (1)").assertIsDisplayed()
    }

    @Test
    fun theTabOpensWhereItWasLeft() {
        showTab(ExtrasSettings(podcastPage = PodcastPage.SHOWS))
        compose.onNodeWithText("Podcasty").assertIsSelected()
        compose.onNodeWithText("Twoje podcasty (1)").assertIsDisplayed()
    }

    @Test
    fun holdingAnEpisodeTicksItAndThenTapsTick() {
        browse = PodcastBrowseState(feed = PodcastFeed(sub, (1..3).map(::ep)))
        showTab(ExtrasSettings())
        compose.onNodeWithText("Odcinek 1").performClick()
        compose.onNodeWithText("Odcinek 1").performTouchInput { longClick() }
        compose.waitForIdle()
        compose.onNodeWithText("Odcinek 2").performClick()
        compose.onNodeWithText("Odcinek 1").assertIsSelected().performClick()
        compose.waitForIdle()
        assertEquals(listOf("2"), browse.selected.map { it.episode.guid })
        assertEquals(listOf("play 0"), done)
        // the circle for "wysłuchany" is only in the menu now
        compose.onNodeWithContentDescription("Oznacz jako wysłuchany").assertDoesNotExist()
    }

    @Test
    fun theBarSaysHowManyAndWhatToDo() {
        show {
            EpisodeSelectionBar(3, EpisodeSelectionActions(clear = { done += "clear" }, queue = { done += "queue" }, pickLists = { done += "lists" }, markPlayed = { done += "played" }))
        }
        compose.onNodeWithText("Zaznaczono: 3 odcinki").assertIsDisplayed()
        listOf("Do posłuchania", "Do listy…", "Wysłuchane").forEach { compose.onNodeWithText(it).performClick() }
        compose.onNodeWithContentDescription("Zakończ zaznaczanie").performClick()
        assertEquals(listOf("queue", "lists", "played", "clear"), done)
    }

    @Test
    fun aListOnStartPlaysAndOpens() {
        val lists = listOf(EpisodeList(7L, "Na podróż", listOf(q(1), q(2)), onStart = true), EpisodeList(8L, "Do snu", listOf(q(3))), EpisodeList(9L, "Pusta", onStart = true))
        show { LazyColumn { startListItems(model(ExtrasSettings(podcastLists = lists), mapOf(q(1).audioUrl to PodcastCodec.FINISHED)), onOpenTab = { done += "tab" }) } }
        compose.onNodeWithText("1 odcinek").assertIsDisplayed()
        compose.onNodeWithText("Do snu").assertDoesNotExist()
        compose.onNodeWithText("Pusta").assertDoesNotExist()
        compose.onNodeWithContentDescription("Graj listę: Na podróż").performClick()
        compose.onNodeWithText("Na podróż").performClick()
        assertEquals(listOf("list 7", "open 7", "tab"), done)
    }

    @Test
    fun aListIsPutOnStartFromItsMenu() {
        browse = PodcastBrowseState(listOpen = 7L)
        showTab(ExtrasSettings(podcastLists = listOf(EpisodeList(7L, "Na podróż", listOf(q(1))))))
        compose.onNodeWithContentDescription("Opcje listy").performClick()
        compose.onNodeWithText("Pokaż na Starcie").performClick()
        assertEquals(listOf("start 7 true"), done)
    }

    @Test
    fun aMenuEndsWithWhatRemoves() {
        show { TrackActionsMenu(expanded = true, onDismiss = {}, onPlayNext = {}, onAddToQueue = {}, onDelete = {}) }
        fun top(text: String) = compose.onNodeWithText(text).fetchSemanticsNode().positionOnScreen.y
        assert(top("Zagraj następne") < top("Dodaj do kolejki"))
        assert(top("Dodaj do kolejki") < top("Usuń…"))
    }
}
