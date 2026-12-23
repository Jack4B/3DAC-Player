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
import androidx.compose.ui.test.assertIsOff
import androidx.compose.ui.test.assertIsOn
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextInput
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import pl.radiodrive.app.data.EpisodeList
import pl.radiodrive.app.data.EpisodeLists
import pl.radiodrive.app.data.ExtrasSettings
import pl.radiodrive.app.data.PodcastChapter
import pl.radiodrive.app.data.PodcastCodec
import pl.radiodrive.app.data.PodcastEpisode
import pl.radiodrive.app.data.PodcastFeed
import pl.radiodrive.app.data.PodcastLibraryState
import pl.radiodrive.app.data.PodcastPage
import pl.radiodrive.app.data.PodcastSubscription
import pl.radiodrive.app.data.QueuedEpisode
import pl.radiodrive.app.model.AppThemeMode
import pl.radiodrive.app.ui.podcast.EpisodeDetailsLoader
import pl.radiodrive.app.ui.screens.EpisodeAbout
import pl.radiodrive.app.ui.screens.EpisodeListActions
import pl.radiodrive.app.ui.screens.EpisodeListChoices
import pl.radiodrive.app.ui.screens.EpisodeListPicker
import pl.radiodrive.app.ui.screens.PodcastActions
import pl.radiodrive.app.ui.screens.PodcastBrowseState
import pl.radiodrive.app.ui.screens.PodcastTabModel
import pl.radiodrive.app.ui.screens.podcastsTabItems
import pl.radiodrive.app.ui.screens.rememberQueueDrag
import pl.radiodrive.app.ui.theme.RadioDriveTheme

/** 3.8.16: the menu of an episode, its description and the user's own lists. */
@RunWith(AndroidJUnit4::class)
class Release3816Test {
    @get:Rule
    val compose = createAndroidComposeRule<ComponentActivity>()

    private val done = mutableListOf<String>()
    private val sub = PodcastSubscription("https://x.pl/rss", "Podcast")
    private fun ep(i: Int) = PodcastEpisode("$i", "Odcinek $i", "https://x.pl/$i.mp3", pubDateMs = System.currentTimeMillis() - i * 3_600_000L)
    private fun q(i: Int) = QueuedEpisode(sub, ep(i))

    private fun show(content: @Composable () -> Unit) = compose.setContent { RadioDriveTheme(themeMode = AppThemeMode.DARK, content = content) }

    private fun showTab(extras: ExtrasSettings, browse: PodcastBrowseState = PodcastBrowseState(), episodes: Int = 0, progress: Map<String, Long> = emptyMap()) = show {
        val feed = PodcastFeed(sub, (1..episodes).map(::ep))
        val model = PodcastTabModel(
            subscriptions = listOf(sub), progress = progress, browse = browse, library = PodcastLibraryState(mapOf(sub.feedUrl to feed)), extras = extras,
            actions = PodcastActions(
                search = {}, addByUrl = {}, open = { done += "podcast" }, closeFeed = {}, subscribe = {}, unsubscribe = {}, play = { _, i -> done += "play $i" }, markPlayed = { _, _ -> },
                markPlayedMany = { done += "played ${it.single().takeLast(5)}" },
                showInfo = { _, e -> done += "info ${e.guid}" },
                pickLists = { _, e -> done += "lists ${e.guid}" },
                lists = EpisodeListActions(
                    open = { done += "open $it" }, close = { done += "close" }, play = { id, url -> done += "play $id ${url?.takeLast(5)}" },
                    remove = { id, url -> done += "remove $id ${url.takeLast(5)}" }, rename = { done += "rename $it" }, delete = { done += "delete $it" }
                )
            )
        )
        val list = rememberLazyListState()
        val drag = rememberQueueDrag(list)
        val whole = remember { mutableStateOf(false) }
        LazyColumn(state = list) { podcastsTabItems(model, 2, whole, drag) }
    }

    private fun choose(menu: String, line: String) {
        compose.onNodeWithContentDescription(menu).performClick()
        compose.onNodeWithText(line).performClick()
        compose.waitForIdle()
    }

    @Test
    fun aNewEpisodeHasItsMenu() {
        showTab(ExtrasSettings(podcastPage = PodcastPage.NEW, podcastInboxSinceMs = 1L, podcastSubscribedAt = mapOf(sub.feedUrl to 1L)), episodes = 1)
        choose("Więcej: Odcinek 1", "Opis odcinka")
        choose("Więcej: Odcinek 1", "Dodaj do listy…")
        choose("Więcej: Odcinek 1", "Oznacz jako wysłuchany")
        assertEquals(listOf("info 1", "lists 1", "played 1.mp3"), done)
    }

    @Test
    fun anEpisodeToListenToHasItsMenu() {
        showTab(ExtrasSettings(podcastQueue = listOf(q(1))))
        choose("Opcje odcinka na liście", "Opis odcinka")
        choose("Opcje odcinka na liście", "Dodaj do listy…")
        assertEquals(listOf("info 1", "lists 1"), done)
    }

    @Test
    fun anEpisodeOfAPodcastHasItsMenu() {
        showTab(ExtrasSettings(), PodcastBrowseState(feed = PodcastFeed(sub, listOf(ep(1)))))
        compose.onNodeWithText("Subskrybujesz").assertIsDisplayed()
        choose("Więcej: Odcinek 1", "Opis odcinka")
        assertEquals(listOf("info 1"), done)
    }

    @Test
    fun aListOpensFromTheTab() {
        showTab(ExtrasSettings(podcastLists = listOf(EpisodeList(7L, "Na podróż", listOf(q(1), q(2))))))
        compose.onNodeWithText("Twoje listy (1)").assertIsDisplayed()
        compose.onNodeWithText("2 odcinki").assertIsDisplayed()
        compose.onNodeWithText("Na podróż").performClick()
        assertEquals(listOf("open 7"), done)
    }

    @Test
    fun aListPlaysAndIsEditedOnItsPage() {
        val list = EpisodeList(7L, "Na podróż", listOf(q(1), q(2)))
        showTab(ExtrasSettings(podcastLists = listOf(list)), PodcastBrowseState(listOpen = 7L), progress = mapOf(q(1).audioUrl to PodcastCodec.FINISHED))
        compose.onNodeWithText("Podcast · wysłuchany").assertIsDisplayed()
        compose.onNodeWithText("Graj").performClick()
        compose.onNodeWithText("Odcinek 2").performClick()
        choose("Opcje listy", "Usuń listę")
        choose("Opcje listy", "Zmień nazwę")
        compose.onNodeWithContentDescription("Wróć").performClick()
        assertEquals(listOf("play 7 null", "play 7 2.mp3", "delete 7", "rename 7", "close"), done)
    }

    @Test
    fun anEpisodeIsPutOnAnExistingAndANewList() {
        var lists by mutableStateOf(listOf(EpisodeList(7L, "Na podróż")))
        show {
            var name by remember { mutableStateOf<String?>(null) }
            EpisodeListChoices(
                items = listOf(q(1)), queue = listOf(q(1)), lists = lists, onToggleQueue = { done += "queue" }, onToggle = { lists = EpisodeLists.toggle(lists, it, listOf(q(1))) },
                name = name, onName = { name = it }, onCreate = { lists = EpisodeLists.create(lists, name.orEmpty(), listOf(q(1)), 9L); name = null }
            )
        }
        compose.onNodeWithText("Do posłuchania").assertIsOn().performClick()
        compose.onNodeWithText("Na podróż").assertIsOff().performClick()
        compose.onNodeWithText("Na podróż").assertIsOn()
        compose.onNodeWithText("Nowa lista…").performClick()
        compose.onNode(hasSetTextAction()).performTextInput("Do snu")
        compose.onNodeWithText("Utwórz listę").performClick()
        compose.onNodeWithText("Do snu").assertIsOn()
        assertEquals(listOf("queue"), done)
        assertEquals(listOf("Na podróż", "Do snu"), lists.map { it.name })
    }

    @Test
    fun thePickerCloses() {
        show { EpisodeListPicker(listOf(q(1)), emptyList(), emptyList(), {}, {}, { done += "new" }, { done += "closed" }) }
        compose.onNodeWithText("Do posłuchania").assertIsOff()
        compose.onNodeWithText("Gotowe").performClick()
        assertEquals(listOf("closed"), done)
    }

    @Test
    fun theDescriptionTellsWhatTheEpisodeIsAbout() {
        show {
            EpisodeAbout(
                EpisodeDetailsLoader.EpisodeInfo(sub, ep(1).copy(description = "Rozmowa o książkach.", chapters = listOf(PodcastChapter(0L, "Wstęp"), PodcastChapter(60_000L, "Gość")))),
                stored = null, onPlay = { done += "play $it" }, onPickLists = { done += "lists" }, onOpenPodcast = { done += "podcast" }
            )
        }
        compose.onNodeWithText("Rozmowa o książkach.").assertIsDisplayed()
        compose.onNodeWithText("Odtwórz").performClick()
        compose.onNodeWithText("Dodaj do listy…").performClick()
        compose.onNodeWithText("Gość").performClick()
        assertEquals(listOf("play null", "lists", "play 60000"), done)
    }
}
