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
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeLeft
import androidx.compose.ui.test.swipeRight
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import pl.radiodrive.app.data.ExtrasSettings
import pl.radiodrive.app.data.PlayOrder
import pl.radiodrive.app.data.PodcastCodec
import pl.radiodrive.app.data.PodcastEpisode
import pl.radiodrive.app.data.PodcastFeed
import pl.radiodrive.app.data.PodcastLibraryState
import pl.radiodrive.app.data.PodcastSubscription
import pl.radiodrive.app.model.AppThemeMode
import pl.radiodrive.app.model.OfflineTrack
import pl.radiodrive.app.model.PlaybackSource
import pl.radiodrive.app.model.PlayerUiState
import pl.radiodrive.app.ui.screens.MusicQueue
import pl.radiodrive.app.ui.screens.PodcastActions
import pl.radiodrive.app.ui.screens.PodcastBrowseState
import pl.radiodrive.app.ui.screens.PodcastTabModel
import pl.radiodrive.app.ui.screens.QueueActions
import pl.radiodrive.app.ui.screens.TrackListItemCard
import pl.radiodrive.app.ui.screens.podcastsTabItems
import pl.radiodrive.app.ui.screens.rememberQueueDrag
import pl.radiodrive.app.ui.theme.RadioDriveTheme

/** 3.8.20: the music queue can be changed, songs join it by moving them sideways, "W trakcie" tidied up. */
@RunWith(AndroidJUnit4::class)
class Release3820Test {
    @get:Rule
    val compose = createAndroidComposeRule<ComponentActivity>()

    private val done = mutableListOf<String>()

    private fun show(content: @Composable () -> Unit) = compose.setContent { RadioDriveTheme(themeMode = AppThemeMode.DARK, content = content) }

    private fun track(name: String) = OfflineTrack(
        uriString = "u:$name", title = "Utwór $name", artist = "Wykonawca", album = "Płyta", folderUriString = "f", folderName = "F", durationMs = 180_000L, fileName = "$name.mp3"
    )

    private var state by mutableStateOf(PlayerUiState(activeSource = PlaybackSource.OFFLINE, currentQueueTitle = "Na drogę", currentQueueTracks = listOf("A", "B", "C", "D").map(::track)))

    private fun showQueue() = show {
        MusicQueue(
            state,
            QueueActions(
                remove = { i, uri -> done += "remove $i $uri"; state = state.copy(currentQueueTracks = state.currentQueueTracks.filterIndexed { n, _ -> n != i }) },
                move = { from, to, uri -> done += "move $from $to $uri"; state = state.copy(currentQueueTracks = PlayOrder.moved(state.currentQueueTracks, from, to)) },
                putBack = { t, i, at -> done += "back $i $at ${t.uriString}"; state = state.copy(currentQueueTracks = state.currentQueueTracks.toMutableList().apply { add(i, t) }) }
            ),
            onPlay = { done += "play $it" },
            onSaveAsPlaylist = { done += "save ${it.size}" }
        )
    }

    private fun toLeft(text: String) {
        compose.onNodeWithText(text).performTouchInput { swipeLeft(startX = centerX, endX = centerX - 1_200f) }
        compose.waitForIdle()
    }

    private fun toRight(text: String) {
        compose.onNodeWithText(text).performTouchInput { swipeRight(startX = centerX, endX = centerX + 1_200f) }
        compose.waitForIdle()
    }

    @Test
    fun aTrackLeavesTheQueueAndComesBack() {
        showQueue()
        compose.onNodeWithText("4 utwory · do końca 12m").assertIsDisplayed()
        toLeft("2. Utwór B")
        compose.onNodeWithText("2. Utwór C").assertIsDisplayed()
        compose.onNodeWithText("Cofnij").performClick()
        compose.onNodeWithText("2. Utwór B").assertIsDisplayed()
        // what plays stays
        toLeft("1. Utwór A")
        compose.onNodeWithText("1. Utwór A").assertIsDisplayed()
        assertEquals(listOf("remove 1 u:B", "back 1 1 u:B"), done)
    }

    @Test
    fun aTrackIsMovedInTheQueue() {
        showQueue()
        toRight("4. Utwór D")
        compose.onNodeWithText("2. Utwór D").assertIsDisplayed()
        compose.onAllNodesWithTag("queue_handle", useUnmergedTree = true).onFirst().performTouchInput {
            down(center)
            advanceEventTime(350L)
            repeat(20) { moveBy(Offset(0f, height / 3f)) }
            up()
        }
        compose.waitForIdle()
        compose.onNodeWithText("4. Utwór A").assertIsDisplayed()
        compose.onNodeWithText("Zapisz jako playlistę").performClick()
        compose.onNodeWithText("1. Utwór D").performClick()
        assertEquals(listOf("move 3 1 u:D", "move 0 3 u:A", "save 4", "play 0"), done)
    }

    @Test
    fun aShuffledQueueIsShownInTheOrderItPlays() {
        state = state.copy(currentQueueIndex = 2, queuePlayOrder = listOf(2, 0, 3, 1))
        showQueue()
        compose.onNodeWithText("4 utwory · do końca 12m · losowo").assertIsDisplayed()
        compose.onNodeWithText("1. Utwór C").assertIsDisplayed()
        compose.onNodeWithText("3. Utwór D").performClick()
        toLeft("4. Utwór B")
        assertEquals(listOf("play 3", "remove 1 u:B"), done)
    }

    @Test
    fun aQueueOfEpisodesIsOnlyShown() {
        val feed = PodcastSubscription("https://x.pl/rss", "Podcast")
        state = state.copy(currentQueueTracks = (1..2).map { PodcastCodec.toTrack(feed, PodcastEpisode("$it", "Odcinek $it", "https://x.pl/$it.mp3", durationMs = 600_000L)) })
        showQueue()
        compose.onNodeWithText("2 odcinki · razem 20m").assertIsDisplayed()
        toLeft("2. Odcinek 2")
        compose.onNodeWithText("2. Odcinek 2").performClick()
        compose.onNodeWithText("Zapisz jako playlistę").assertDoesNotExist()
        assertEquals(listOf("play 1"), done)
    }

    @Test
    fun aSongOfTheLibraryJoinsTheQueue() {
        show {
            TrackListItemCard(
                track("A"), isActive = false, isPlaying = false, isFavorite = false, onToggleFavorite = {},
                onPlayNext = { done += "next" }, onAddToQueue = { done += "queue" }, onClick = { done += "play" }
            )
        }
        toRight("Utwór A")
        compose.onNodeWithText("Utwór A").assertIsDisplayed()
        toLeft("Utwór A")
        compose.onNodeWithText("Utwór A").performClick()
        assertEquals(listOf("next", "queue", "play"), done)
    }

    @Test
    fun whatWasLeftLongAgoIsTidiedUpAtOnce() {
        val day = 86_400_000L
        val now = System.currentTimeMillis()
        val sub = PodcastSubscription("https://x.pl/rss", "Podcast")
        val eps = (1..4).map { PodcastEpisode("$it", "Odcinek $it", "https://x.pl/$it.mp3", pubDateMs = now - 90 * day) }
        var browse by mutableStateOf(PodcastBrowseState())
        show {
            val list = rememberLazyListState()
            val drag = rememberQueueDrag(list)
            val whole = remember { mutableStateOf(false) }
            val model = PodcastTabModel(
                subscriptions = listOf(sub), progress = eps.associate { it.audioUrl to 60_000L }, browse = browse,
                library = PodcastLibraryState(mapOf(sub.feedUrl to PodcastFeed(sub, eps))),
                extras = ExtrasSettings(podcastInboxSinceMs = 1L, podcastSubscribedAt = mapOf(sub.feedUrl to 1L)),
                heardAt = mapOf(eps[3].audioUrl to now - day),
                actions = PodcastActions(
                    search = {}, addByUrl = {}, open = {}, closeFeed = {}, subscribe = {}, unsubscribe = {}, play = { _, _ -> }, markPlayed = { _, _ -> },
                    openPage = { browse = browse.copy(page = it) },
                    setInboxView = { inProgress, _ -> browse = browse.copy(inboxInProgress = inProgress) },
                    forgetStartedMany = { done += "forget ${it.size}" }
                )
            )
            LazyColumn(state = list) { podcastsTabItems(model, 2, whole, drag) }
        }
        compose.onNodeWithText("3 zaczęte odcinki czekają od dawna.").assertIsDisplayed()
        compose.onNodeWithText("Usuń wszystkie").performClick()
        compose.onNodeWithText("Zobacz").performClick()
        compose.onNodeWithText("Odcinek 4").assertIsDisplayed()
        compose.onNodeWithText("Zaczęte dawno temu (3)").assertIsDisplayed()
        assertEquals(listOf("forget 3"), done)
    }
}
