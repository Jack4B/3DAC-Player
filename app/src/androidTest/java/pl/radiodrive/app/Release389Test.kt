package pl.radiodrive.app

import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.graphics.layer.GraphicsLayer
import androidx.compose.ui.graphics.rememberGraphicsLayer
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsNotSelected
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.unit.dp
import androidx.test.ext.junit.runners.AndroidJUnit4
import kotlin.math.abs
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import pl.radiodrive.app.data.LyricLine
import pl.radiodrive.app.data.YearStats
import pl.radiodrive.app.model.AppThemeMode
import pl.radiodrive.app.model.OfflineTrack
import pl.radiodrive.app.model.PlaybackSource
import pl.radiodrive.app.model.PlayerUiState
import pl.radiodrive.app.ui.PowerState
import pl.radiodrive.app.ui.components.LocalPlaybackPositionMs
import pl.radiodrive.app.ui.screens.DeskModeScreen
import pl.radiodrive.app.ui.screens.LocalMixFromTrack
import pl.radiodrive.app.ui.screens.LyricsFullScreen
import pl.radiodrive.app.ui.screens.TrackActionsMenu
import pl.radiodrive.app.ui.screens.YearCard
import pl.radiodrive.app.ui.theme.RadioDriveTheme
import java.time.LocalDateTime

/** Words on the whole screen, the desk mode, the yearly cards, the mix from a song. */
@RunWith(AndroidJUnit4::class)
class Release389Test {
    @get:Rule
    val compose = createAndroidComposeRule<ComponentActivity>()

    private val track = OfflineTrack("content://t", "Arahja", "Kult", "Spokojnie", folderUriString = "f", folderName = "f", durationMs = 240_000L)
    private val music = PlayerUiState(
        activeSource = PlaybackSource.OFFLINE, currentTrack = track, liveTitle = "Arahja", liveSubtitle = "Kult", durationMs = 240_000L
    )

    private fun show(content: @Composable () -> Unit) = compose.setContent { RadioDriveTheme(themeMode = AppThemeMode.DARK, content = content) }

    @Test
    fun theLineBeingSungIsMarkedAndATapGoesToALine() {
        val lines = (0 until 30).map { LyricLine(it * 5_000L, "Wers numer $it") }
        val position = mutableLongStateOf(0L)
        var sought = -1L
        show {
            CompositionLocalProvider(LocalPlaybackPositionMs provides position) {
                LyricsFullScreen(music, lines, onClose = {}, onSeekTo = { sought = it }, onTogglePlayPause = {}, onSkipPrevious = {}, onSkipNext = {})
            }
        }
        compose.onNodeWithText("Wers numer 0").assertIsSelected()
        compose.runOnIdle { position.longValue = 101_000L }
        compose.waitForIdle()
        // the text followed the song to a line that was far below
        compose.onNodeWithText("Wers numer 20").assertIsDisplayed().assertIsSelected()
        compose.onNodeWithText("Wers numer 21").assertIsDisplayed().assertIsNotSelected().performClick()
        assertEquals(105_000L, sought)
    }

    @Test
    fun aSongWithoutTimedWordsSaysSo() {
        show { LyricsFullScreen(music, emptyList(), onClose = {}, onSeekTo = {}, onTogglePlayPause = {}, onSkipPrevious = {}, onSkipNext = {}) }
        compose.onNodeWithText("Ten utwór nie ma tekstu", substring = true).assertIsDisplayed()
    }

    @Test
    fun theDeskShowsTheTimeAndMovesWithinABook() {
        val state = mutableStateOf(music)
        val now = mutableStateOf(LocalDateTime.of(2026, 12, 22, 13, 5))
        var skipped = 0
        var moved = 0L
        show {
            DeskModeScreen(
                state.value, PowerState(true, 84), alarmTime = "7:00", onClose = {}, onTogglePlayPause = {}, onSkipPrevious = {},
                onSkipNext = { skipped++ }, onSeekDelta = { moved += it }, banner = { Text("Budzik dzwoni") }, now = now
            )
        }
        compose.onNodeWithText(":05", substring = true).assertIsDisplayed()
        compose.onNodeWithText("Wtorek, 22 grudnia").assertIsDisplayed()
        compose.onNodeWithText("84%").assertIsDisplayed()
        compose.onNodeWithText("7:00").assertIsDisplayed()
        compose.onNodeWithText("Budzik dzwoni").assertIsDisplayed()
        compose.onNodeWithContentDescription("Następny").performClick()
        assertEquals(1, skipped)
        compose.runOnIdle { state.value = music.copy(activeSource = PlaybackSource.AUDIOBOOK) }
        compose.onNodeWithContentDescription("Do przodu 30s").performClick()
        assertEquals(30_000L, moved)
        compose.onNodeWithContentDescription("Przyciemnij na noc").performClick()
        compose.onNodeWithContentDescription("Rozjaśnij").assertIsDisplayed()
    }

    @Test
    fun aYearlyCardBecomesAPicture() {
        lateinit var layer: GraphicsLayer
        val summary = YearStats.Summary(2026, artists = listOf(YearStats.Entry("Kult", "", 120), YearStats.Entry("Hey", "", 80)))
        show {
            layer = rememberGraphicsLayer()
            Box { YearCard(YearStats.Card.ARTISTS, summary, layer, Modifier.width(280.dp).height(350.dp)) }
        }
        compose.onNodeWithText("Kult").assertIsDisplayed()
        compose.onNodeWithText("120 razy").assertIsDisplayed()
        // makes sure that the card has been drawn
        compose.onNodeWithText("Kult").captureToImage()
        val picture = compose.runOnIdle { runBlocking { layer.toImageBitmap() } }
        assertTrue("${picture.width} x ${picture.height}", abs(picture.width * 1.25f - picture.height) <= 2f)
        val plain = picture.asAndroidBitmap().copy(android.graphics.Bitmap.Config.ARGB_8888, false)
        // filled to the corners, and with something on it
        assertEquals(255, android.graphics.Color.alpha(plain.getPixel(0, 0)))
        val colours = (0 until plain.height step 3).flatMap { y -> (0 until plain.width step 3).map { x -> plain.getPixel(x, y) } }.toSet()
        assertTrue("${colours.size}", colours.size > 50)
    }

    @Test
    fun theMenuOfASongStartsAMix() {
        var seed: OfflineTrack? = null
        show {
            CompositionLocalProvider(LocalMixFromTrack provides { seed = it }) {
                TrackActionsMenu(expanded = true, onDismiss = {}, onPlayNext = null, onAddToQueue = null, onDelete = null, tracksForPlaylist = listOf(track))
            }
        }
        compose.onNodeWithText("Miks z tego utworu").performClick()
        compose.runOnIdle { assertEquals(track, seed) }
    }
}
