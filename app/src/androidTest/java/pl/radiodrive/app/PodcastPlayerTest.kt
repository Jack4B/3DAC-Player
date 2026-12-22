package pl.radiodrive.app

import androidx.activity.ComponentActivity
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import pl.radiodrive.app.data.EpisodeBookmark
import pl.radiodrive.app.data.PodcastChapter
import pl.radiodrive.app.model.AppThemeMode
import pl.radiodrive.app.model.PlaybackSource
import pl.radiodrive.app.model.PlayerUiState
import pl.radiodrive.app.ui.components.LocalPlaybackPositionMs
import pl.radiodrive.app.ui.screens.PlayerPodcastInfo
import pl.radiodrive.app.ui.screens.UnifiedPlayerScreen
import pl.radiodrive.app.ui.theme.RadioDriveTheme

/** A YouTube episode in the player: seek buttons, speed and chapters fit on the screen and work. */
@RunWith(AndroidJUnit4::class)
class PodcastPlayerTest {
    @get:Rule
    val compose = createAndroidComposeRule<ComponentActivity>()

    private val deltas = mutableListOf<Long>()
    private val seeks = mutableListOf<Long>()
    private val speeds = mutableListOf<Float>()
    private val notes = mutableListOf<String>()
    private val sleepChapters = mutableListOf<List<Long>>()
    private var skips = 0

    @Test
    fun episodeControls() {
        // 10 minutes of playing at 1.5x: 15 minutes into the video
        val position = mutableLongStateOf(600_000L)
        compose.setContent {
            RadioDriveTheme(themeMode = AppThemeMode.DARK) {
                CompositionLocalProvider(LocalPlaybackPositionMs provides position) {
                    UnifiedPlayerScreen(
                        state = PlayerUiState(
                            activeSource = PlaybackSource.OFFLINE,
                            liveTitle = "Bankructwo Rosji? Koszta wojny rosną! Brakuje ludzi i benzyny",
                            liveSubtitle = "Historia Realna",
                            liveArtworkPath = "https://i4.ytimg.com/vi/LfKEECWV0-A/hqdefault.jpg",
                            durationMs = 3_386_000L
                        ),
                        podcastInfo = PlayerPodcastInfo(
                            podcastTitle = "Historia Realna", description = "", pubDateMs = 0L, isSingleVideo = false,
                            isYouTube = true, speed = 1.5f,
                            chapters = listOf(PodcastChapter(0L, "Wstęp"), PodcastChapter(840_000L, "Gospodarka"), PodcastChapter(1_800_000L, "Pytania"))
                        ),
                        onOpenPodcast = {},
                        onSetPodcastSpeed = { speeds += it },
                        onSleepAtEpisodeChapterEnd = { sleepChapters += it },
                        episodeBookmarks = listOf(
                            EpisodeBookmark("ytaudio://LfKEECWV0-A", "f", "Historia Realna", "Bankructwo", positionMs = 1_500_000L, note = "ważne", createdAtMs = 1L)
                        ),
                        onAddEpisodeBookmark = { notes += it },
                        onCollapse = {}, onEnterCarMode = {}, onTogglePlayPause = {},
                        onSkipNext = { skips++ }, onSkipPrevious = {},
                        onSeekTo = { seeks += it }, onSeekDelta = { deltas += it },
                        onToggleShuffle = {}, onCycleRepeatMode = {}, onJumpToQueueIndex = { _, _ -> }, onOpenEqualizer = {}, onOpenLyrics = {},
                        onOpenCurrentAlbum = null, onOpenCurrentBookDetail = null, onToggleCurrentFavorite = {},
                        onTriggerManualAdSkip = {}, onCancelAdSkip = {}, onPlayAudiobookChapter = { _, _, _ -> },
                        onSetAudiobookSpeed = {}, onSetAudiobookAudioFx = { _, _, _ -> }, onSetSleepTimerMinutes = {},
                        onAddBookmark = {}, onDeleteBookmark = {}, onOpenBookOptions = {}, onOpenSettings = {}
                    )
                }
            }
        }
        compose.onNodeWithText("YOUTUBE").assertIsDisplayed()
        compose.onNodeWithText("Dźwięk z YouTube", substring = true).assertIsDisplayed()
        compose.onNodeWithText("Opis").assertIsDisplayed()

        compose.onNodeWithContentDescription("Cofnij 15 s", useUnmergedTree = true).assertIsDisplayed().performClick()
        compose.onNodeWithContentDescription("Do przodu 30 s", useUnmergedTree = true).assertIsDisplayed().performClick()
        assertEquals(listOf(-15_000L, 30_000L), deltas)
        compose.onNodeWithContentDescription("Następny odcinek", useUnmergedTree = true).assertIsDisplayed().performClick()
        assertEquals(1, skips)

        // 15 min of video is in the second chapter; the third starts at 30 min = 20 min of playing
        compose.onNodeWithText("2/3 · Gospodarka").assertIsDisplayed()
        compose.onNodeWithContentDescription("Następny rozdział", useUnmergedTree = true).performClick()
        assertEquals(listOf(1_200_000L), seeks)

        // the sleep timer can wait for the end of this chapter
        compose.onNodeWithContentDescription("Wyłącznik czasowy", useUnmergedTree = true).performClick()
        compose.waitUntil(5_000) { compose.onAllNodes(hasText("Koniec rozdziału")).fetchSemanticsNodes().isNotEmpty() }
        compose.onNodeWithText("Koniec odcinka").assertIsDisplayed()
        compose.onNodeWithText("Koniec rozdziału").performClick()
        assertEquals(listOf(listOf(0L, 840_000L, 1_800_000L)), sleepChapters)
        compose.waitUntil(5_000) { compose.onAllNodes(hasText("Koniec odcinka")).fetchSemanticsNodes().isEmpty() }

        // bookmarks: save this moment, go to a saved one (25 min of video = 16:40 of playing)
        compose.onNodeWithText("Więcej").assertIsDisplayed().performClick()
        compose.waitUntil(5_000) { compose.onAllNodes(hasText("Zakładki (1)")).fetchSemanticsNodes().isNotEmpty() }
        compose.onNodeWithText("Zakładki (1)").performClick()
        compose.waitUntil(5_000) { compose.onAllNodes(hasText("25:00 · ważne")).fetchSemanticsNodes().isNotEmpty() }
        compose.onNodeWithText("Zapisz").performClick()
        assertEquals(listOf(""), notes)
        compose.onNodeWithText("25:00 · ważne").performClick()
        assertEquals(listOf(1_200_000L, 1_000_000L), seeks)
        compose.waitUntil(5_000) { compose.onAllNodes(hasText("25:00 · ważne")).fetchSemanticsNodes().isEmpty() }

        compose.onNodeWithText("Prędkość 1,5×").assertIsDisplayed().performClick()
        compose.waitUntil(5_000) { compose.onAllNodes(hasText("2,0×")).fetchSemanticsNodes().isNotEmpty() }
        compose.onNodeWithText("2,0×").performClick()
        assertEquals(listOf(2.0f), speeds)
    }
}
