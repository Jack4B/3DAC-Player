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
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextInput
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import pl.radiodrive.app.data.EpisodeList
import pl.radiodrive.app.data.EpisodeRule
import pl.radiodrive.app.data.ExtrasSettings
import pl.radiodrive.app.data.PodcastCodec
import pl.radiodrive.app.data.PodcastEpisode
import pl.radiodrive.app.data.PodcastFeed
import pl.radiodrive.app.data.PodcastLibraryState
import pl.radiodrive.app.data.PodcastQueue
import pl.radiodrive.app.data.PodcastSubscription
import pl.radiodrive.app.data.QueuedEpisode
import pl.radiodrive.app.model.AppThemeMode
import pl.radiodrive.app.ui.screens.EpisodeListActions
import pl.radiodrive.app.ui.screens.EpisodeListEditorContent
import pl.radiodrive.app.ui.screens.PodcastActions
import pl.radiodrive.app.ui.screens.PodcastBrowseState
import pl.radiodrive.app.ui.screens.PodcastTabModel
import pl.radiodrive.app.ui.screens.podcastsTabItems
import pl.radiodrive.app.ui.screens.rememberQueueDrag
import pl.radiodrive.app.ui.screens.startListItems
import pl.radiodrive.app.ui.theme.RadioDriveTheme

/** 3.8.18: lists of episodes that fill themselves. */
@RunWith(AndroidJUnit4::class)
class Release3818Test {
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
            lists = EpisodeListActions(open = { done += "open $it" }, play = { id, _ -> done += "list $id" }, edit = { done += "edit $it" }, hide = { id, url -> done += "hide $id $url" })
        )
    )

    private fun showTab(extras: ExtrasSettings, progress: Map<String, Long> = emptyMap()) = show {
        val list = rememberLazyListState()
        val drag = rememberQueueDrag(list)
        val whole = remember { mutableStateOf(false) }
        LazyColumn(state = list) { podcastsTabItems(model(extras, progress), 2, whole, drag) }
    }

    private fun auto(rule: EpisodeRule = EpisodeRule(), onStart: Boolean = false) = ExtrasSettings(podcastLists = listOf(EpisodeList(7L, "Świeże", onStart = onStart, rule = rule)))

    @Test
    fun aListFillsItselfWithoutWhatIsPlayed() {
        browse = PodcastBrowseState(listOpen = 7L)
        showTab(auto(), mapOf(q(1).audioUrl to PodcastCodec.FINISHED))
        compose.onNodeWithText("wszystkie podcasty · od najnowszych").assertIsDisplayed()
        compose.onNodeWithText("Odcinek 1").assertDoesNotExist()
        compose.onNodeWithText("Odcinek 2").assertIsDisplayed()
        compose.onNodeWithText("Odcinek 3").performClick()
        compose.onNodeWithContentDescription("Więcej: Odcinek 2").performClick()
        compose.onNodeWithText("Ukryj na tej liście").performClick()
        assertEquals(listOf("list 7", "hide 7 https://x.pl/2.mp3"), done)
    }

    @Test
    fun itsRulesAreInTheMenu() {
        browse = PodcastBrowseState(listOpen = 7L)
        showTab(auto(EpisodeRule(maxMinutes = 20)))
        compose.onNodeWithText("Teraz nic tu nie pasuje.", substring = true).assertIsDisplayed()
        compose.onNodeWithContentDescription("Opcje listy").performClick()
        compose.onNodeWithText("Zmień nazwę i zasady").performClick()
        assertEquals(listOf("edit 7"), done)
    }

    @Test
    fun itCanBeOnStart() {
        show { LazyColumn { startListItems(model(auto(onStart = true)), onOpenTab = {}) } }
        compose.onNodeWithText("3 odcinki").assertIsDisplayed()
        compose.onNodeWithContentDescription("Graj listę: Świeże").performClick()
        assertEquals(listOf("list 7"), done)
    }

    private val saved = mutableListOf<Pair<String, EpisodeRule?>>()
    private fun showEditor(list: EpisodeList?) = show {
        val m = model(auto())
        EpisodeListEditorContent(list, m.subscriptions, m.library.feeds, m.extras, emptyMap(), onSave = { name, rule -> saved += name to rule })
    }

    @Test
    fun aNewListGetsItsRules() {
        showEditor(null)
        compose.onNodeWithText("Utwórz listę").assertIsNotEnabled()
        compose.onNodeWithText("Nazwa listy").performTextInput("Krótkie")
        compose.onNodeWithText("Układa się sama").performClick()
        compose.onNodeWithText("Teraz pasuje: 3 odcinki.").assertIsDisplayed()
        compose.onNodeWithText("Do 40 min").performScrollTo().performClick()
        compose.onNodeWithText("Bez podanej długości, więc pominięte: 3.", substring = true).assertIsDisplayed()
        compose.onNodeWithText("Od najkrótszych").performScrollTo().performClick()
        compose.onNodeWithText("Wybrane podcasty").performScrollTo().performClick()
        compose.onNodeWithText("Utwórz listę").assertIsNotEnabled()
        compose.onNodeWithText("Podcast").performScrollTo().performClick()
        compose.onNodeWithText("Utwórz listę").performClick()
        assertEquals(listOf("Krótkie" to EpisodeRule(feeds = listOf(sub.feedUrl), maxMinutes = 40, order = EpisodeRule.Order.SHORTEST)), saved)
    }

    @Test
    fun aListFilledByHandHasNoRules() {
        showEditor(null)
        compose.onNodeWithText("Nazwa listy").performTextInput("świeże")
        compose.onNodeWithText("Masz już listę o tej nazwie.").assertIsDisplayed()
        compose.onNodeWithText("Utwórz listę").assertIsNotEnabled()
        compose.onNodeWithText("Nazwa listy").performTextInput("Na podróż ")
        compose.onNodeWithText("Utwórz listę").performClick()
        assertEquals(null, saved.single().second)
    }

    @Test
    fun hiddenEpisodesComeBack() {
        showEditor(EpisodeList(7L, "Świeże", rule = EpisodeRule(hidden = listOf(q(1).audioUrl))))
        compose.onNodeWithText("Teraz pasuje: 2 odcinki.").assertIsDisplayed()
        compose.onNodeWithText("Przywróć 1 ukryty odcinek").performScrollTo().performClick()
        compose.onNodeWithText("Zapisz").performClick()
        assertEquals(listOf("Świeże" to EpisodeRule()), saved)
    }
}
