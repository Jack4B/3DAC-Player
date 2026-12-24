package pl.radiodrive.app

import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performScrollToNode
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import pl.radiodrive.app.data.ExtrasSettings
import pl.radiodrive.app.data.InboxLayout
import pl.radiodrive.app.data.PodcastEpisode
import pl.radiodrive.app.data.PodcastFeed
import pl.radiodrive.app.data.PodcastLibraryState
import pl.radiodrive.app.data.PodcastPage
import pl.radiodrive.app.data.PodcastSubscription
import pl.radiodrive.app.data.SilentInstall
import pl.radiodrive.app.data.UpdateMode
import pl.radiodrive.app.data.UpdateSettings
import pl.radiodrive.app.model.AppThemeMode
import pl.radiodrive.app.system.AppUpdateUiState
import pl.radiodrive.app.ui.screens.NewVersionBar
import pl.radiodrive.app.ui.screens.PodcastActions
import pl.radiodrive.app.ui.screens.PodcastBrowseState
import pl.radiodrive.app.ui.screens.PodcastSettingsSection
import pl.radiodrive.app.ui.screens.PodcastTabModel
import pl.radiodrive.app.ui.screens.UpdateOptions
import pl.radiodrive.app.ui.screens.UpdatesSettings
import pl.radiodrive.app.ui.screens.podcastsTabItems
import pl.radiodrive.app.ui.screens.rememberQueueDrag
import pl.radiodrive.app.ui.theme.RadioDriveTheme

/** 3.8.23: the look of "Nowe" is set in the settings, and new versions of the app say that they are there. */
@RunWith(AndroidJUnit4::class)
class Release3823Test {
    @get:Rule
    val compose = createAndroidComposeRule<ComponentActivity>()

    private val dayMs = 86_400_000L
    private val now = System.currentTimeMillis()
    private var extras by mutableStateOf(ExtrasSettings(podcastInboxSinceMs = 1L, podcastSubscribedAt = mapOf("https://x.pl/Zero" to 1L, "https://x.pl/Sport" to 1L)))

    private fun podcast(name: String, vararg agesInDays: Int) = PodcastSubscription("https://x.pl/$name", name).let { sub ->
        PodcastFeed(sub, agesInDays.mapIndexed { i, age -> PodcastEpisode("$name$i", "$name odcinek ${i + 1}", "https://x.pl/$name$i.mp3", pubDateMs = now - age * dayMs - i) })
    }

    private val actions = PodcastActions(
        search = {}, addByUrl = {}, open = {}, closeFeed = {}, subscribe = {}, unsubscribe = {}, play = { _, _ -> }, markPlayed = { _, _ -> },
        setInboxLayout = { extras = extras.copy(inboxLayout = it) }
    )

    private fun show(content: @Composable () -> Unit) = compose.setContent { RadioDriveTheme(themeMode = AppThemeMode.DARK) { content() } }

    private fun showNew(vararg feeds: PodcastFeed) = show {
        val list = rememberLazyListState()
        val model = PodcastTabModel(
            subscriptions = feeds.map { it.subscription }, progress = emptyMap(), browse = PodcastBrowseState(page = PodcastPage.NEW),
            library = PodcastLibraryState(feeds.associateBy { it.subscription.feedUrl }), extras = extras, actions = actions
        )
        val drag = rememberQueueDrag(list)
        val whole = remember { mutableStateOf(false) }
        LazyColumn(state = list, modifier = Modifier.testTag("list")) { podcastsTabItems(model, 2, whole, drag) }
    }

    private fun scrollTo(text: String) = compose.onNodeWithTag("list").performScrollToNode(hasText(text, substring = true))

    private fun scrollToDay(name: String) = compose.onNodeWithTag("list").performScrollToNode(hasContentDescription(name, substring = true))

    @Test
    fun fiveOfADayUnlessSetOtherwise() {
        showNew(podcast("Zero", *IntArray(9)), podcast("Sport", 1, 2))
        scrollTo("Zero odcinek 5")
        scrollTo("Pokaż wszystkie z tego dnia (9)")
        compose.onNodeWithText("Zero odcinek 6").assertDoesNotExist()

        // only the days
        extras = extras.copy(inboxLayout = InboxLayout(perSection = 0))
        compose.waitForIdle()
        scrollToDay("Wczoraj, ")
        compose.onNodeWithText("Zero odcinek 1").assertDoesNotExist()
        compose.onNodeWithText("Sport odcinek 1").assertDoesNotExist()

        // only today has its episodes on the list
        extras = extras.copy(inboxLayout = InboxLayout(openDays = 1))
        compose.waitForIdle()
        scrollTo("Wcześniej")
        scrollToDay("Wczoraj, ")
        compose.onNodeWithText("Sport odcinek 1").assertDoesNotExist()
    }

    @Test
    fun theLookIsChosenInTheSettings() {
        show { Column(Modifier.verticalScroll(rememberScrollState())) { PodcastSettingsSection(extras, actions) } }
        compose.onNodeWithText("Same dni").performScrollTo().performClick()
        assertEquals(0, extras.inboxLayout.perSection)
        compose.onNodeWithText("Według podcastu").performScrollTo().performClick()
        compose.onNodeWithText("Same nazwy").performScrollTo().assertIsDisplayed()
        assertEquals(InboxLayout(perSection = 0, byPodcast = true), extras.inboxLayout)
    }

    @Test
    fun aNewVersionIsInstalledTheWayItIsSet() {
        var settings by mutableStateOf(UpdateSettings(found = BuildConfig.VERSION_NAME, notes = "• Krótsza lista"))
        var checks = 0
        show {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                UpdatesSettings(
                    AppUpdateUiState.Idle, settings, UpdateOptions(SilentInstall.SHIZUKU, setMode = { settings = settings.copy(mode = it) }),
                    onCheckForUpdates = { checks++ }, onDownloadUpdate = {}, onInstallUpdate = {}, onOpenGitHubReleases = {}
                )
            }
        }
        compose.onNodeWithText("• Krótsza lista").performScrollTo().assertIsDisplayed()
        compose.onNodeWithText("Instaluj w tle").performScrollTo().performClick()
        assertEquals(UpdateMode.AUTO, settings.mode)
        compose.onNodeWithText("Instalacja bez klikania: gotowa, przez Shizuku.").performScrollTo().assertIsDisplayed()
        compose.onNodeWithText("Nie sprawdzaj").performScrollTo().performClick()
        compose.onNodeWithText("Instalacja bez klikania: gotowa, przez Shizuku.").assertDoesNotExist()
        assertEquals("nothing newer is known: no look on its own", 0, checks)
    }

    @Test
    fun theStartScreenNamesTheNewVersion() {
        var opened = 0
        var hidden = 0
        show { NewVersionBar("3.8.24", onOpen = { opened++ }, onHide = { hidden++ }) }
        compose.onNodeWithText("Jest nowa wersja 3.8.24").performClick()
        compose.onNodeWithContentDescription("Ukryj informację o nowej wersji").performClick()
        assertEquals(1 to 1, opened to hidden)
    }
}
