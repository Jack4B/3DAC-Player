package pl.radiodrive.app

import androidx.activity.BackEventCompat
import androidx.activity.ComponentActivity
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material3.Text
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.hapticfeedback.HapticFeedback
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsOff
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.isToggleable
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipe
import androidx.compose.ui.test.swipeLeft
import androidx.compose.ui.test.swipeRight
import androidx.compose.ui.unit.dp
import androidx.test.ext.junit.runners.AndroidJUnit4
import kotlin.math.abs
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import pl.radiodrive.app.data.PodcastCodec
import pl.radiodrive.app.data.PodcastEpisode
import pl.radiodrive.app.data.PodcastSubscription
import pl.radiodrive.app.model.AppThemeMode
import pl.radiodrive.app.model.OfflineTrack
import pl.radiodrive.app.model.PlaybackSource
import pl.radiodrive.app.model.PlayerUiState
import pl.radiodrive.app.ui.components.LocalPlaybackPositionMs
import pl.radiodrive.app.ui.components.AppHaptics
import pl.radiodrive.app.ui.components.CoverPager
import pl.radiodrive.app.ui.components.HeroScreen
import pl.radiodrive.app.ui.components.HeroState
import pl.radiodrive.app.ui.components.LocalHeroState
import pl.radiodrive.app.ui.components.PrecisionSeekBar
import pl.radiodrive.app.ui.components.UniversalHeroPlayerCard
import pl.radiodrive.app.ui.components.heroSource
import pl.radiodrive.app.ui.components.heroTarget
import pl.radiodrive.app.ui.screens.SettingsSwitchRow
import pl.radiodrive.app.ui.screens.UnifiedPlayerScreen
import pl.radiodrive.app.ui.theme.RadioDriveTheme

/** Movement: screens that grow out of covers, covers moved with a finger, the wave, vibrations. */
@RunWith(AndroidJUnit4::class)
class Release388Test {
    @get:Rule
    val compose = createAndroidComposeRule<ComponentActivity>()

    private var open by mutableStateOf(false)
    private var scrolledAway by mutableStateOf(false)

    /** A small red cover at the bottom left; the blue page shows it large at the top right. */
    private fun library(heroKey: String? = "album:1") = compose.setContent {
        CompositionLocalProvider(LocalHeroState provides remember { HeroState() }) {
            Box(Modifier.fillMaxSize().background(Color.White).testTag("screen")) {
                if (!scrolledAway) Box(
                    Modifier.align(Alignment.BottomStart).size(60.dp).heroSource("album:1", 0.dp).background(Color.Red)
                )
                HeroScreen(visible = open, heroKey = heroKey, onBack = { open = false }) {
                    Box(Modifier.fillMaxSize().background(Color.Blue)) {
                        Box(Modifier.align(Alignment.TopEnd).size(200.dp).heroTarget(0.dp).background(Color.Red))
                        Text("page")
                    }
                }
            }
        }
    }

    private fun screen(): ImageBitmap = compose.onNodeWithTag("screen").captureToImage()

    /** The middle of everything red, as a part of the screen's width and height, and how much there is of it. */
    private fun red(image: ImageBitmap): Triple<Float, Float, Int> {
        val bitmap = image.asAndroidBitmap()
        var x = 0L; var y = 0L; var n = 0
        for (i in 0 until bitmap.width step 4) for (j in 0 until bitmap.height step 4) {
            val c = Color(bitmap.getPixel(i, j))
            if (c.red > 0.5f && c.green < 0.3f && c.blue < 0.3f) { x += i; y += j; n++ }
        }
        return if (n == 0) Triple(-1f, -1f, 0) else Triple(x.toFloat() / n / bitmap.width, y.toFloat() / n / bitmap.height, n)
    }

    /** The change is taken in and the movement begins; the clock is stopped otherwise. */
    private fun settle() = repeat(3) {
        compose.waitForIdle()
        compose.mainClock.advanceTimeByFrame()
    }

    @Test
    fun aPageGrowsOutOfItsCoverAndGoesBackIntoIt() {
        library()
        val start = red(screen())
        compose.mainClock.autoAdvance = false
        compose.runOnUiThread { open = true }
        settle()
        compose.mainClock.advanceTimeBy(150)
        val way = red(screen())
        compose.mainClock.advanceTimeBy(1_000)
        val end = red(screen())
        // one cover all the time, on its way from the corner to the other one, growing
        assertTrue("$start $way $end", start.first < way.first && way.first < end.first)
        assertTrue("$start $way $end", start.second > way.second && way.second > end.second)
        assertTrue("$start $way $end", start.third < way.third && way.third < end.third)

        compose.runOnUiThread { compose.activity.onBackPressedDispatcher.onBackPressed() }
        settle()
        compose.mainClock.advanceTimeBy(130)
        val back = red(screen())
        assertTrue("$back $end", back.third in (start.third + 1) until end.third)
        compose.mainClock.advanceTimeBy(1_000)
        compose.mainClock.autoAdvance = true
        compose.onNodeWithText("page").assertDoesNotExist()
        assertEquals(start, red(screen()))
    }

    @Test
    fun withoutACoverThePageSlidesIn() {
        scrolledAway = true
        library()
        compose.runOnUiThread { open = true }
        compose.onNodeWithText("page").assertIsDisplayed()
        compose.runOnUiThread { open = false }
        compose.onNodeWithText("page").assertDoesNotExist()
    }

    @Test
    fun theBackGestureShowsWhatIsBehind() {
        open = true
        library()
        compose.waitForIdle()
        fun corner() = screen().asAndroidBitmap().let { Color(it.getPixel(it.width / 2, it.height - 3)) }
        val dispatcher = compose.activity.onBackPressedDispatcher
        fun event(progress: Float) = BackEventCompat(5f, 500f, progress, BackEventCompat.EDGE_LEFT)
        assertTrue("${corner()}", corner().blue > 0.9f && corner().red < 0.1f)

        // half way and back to the edge: nothing happens
        compose.runOnUiThread { dispatcher.dispatchOnBackStarted(event(0f)); dispatcher.dispatchOnBackProgressed(event(0.6f)) }
        compose.waitForIdle()
        assertTrue("the page did not get smaller: ${corner()}", corner().red > 0.3f)
        compose.runOnUiThread { dispatcher.dispatchOnBackCancelled() }
        compose.waitForIdle()
        assertTrue(open)
        assertTrue("${corner()}", corner().red < 0.1f)

        compose.runOnUiThread { dispatcher.dispatchOnBackStarted(event(0f)); dispatcher.dispatchOnBackProgressed(event(0.9f)) }
        compose.waitForIdle()
        compose.runOnUiThread { dispatcher.onBackPressed() }
        compose.waitForIdle()
        assertTrue(!open)
        compose.onNodeWithText("page").assertDoesNotExist()
    }

    @Test
    fun aCoverIsMovedToTheNextOne() {
        var item by mutableStateOf(1)
        var last by mutableStateOf(3)
        var answers by mutableStateOf(true)
        val steps = mutableListOf<Int>()
        compose.setContent {
            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                CoverPager(
                    itemKey = item, hasPrevious = item > 1, hasNext = item < last,
                    onStep = { steps += it; if (answers) item += it },
                    neighbour = { step -> Text("side ${item + step}") },
                    modifier = Modifier.size(200.dp).testTag("cover")
                ) { Text("item $item") }
            }
        }
        val cover = compose.onNodeWithTag("cover")
        cover.performTouchInput { swipeLeft() }
        compose.runOnIdle { assertEquals(listOf(1), steps) }
        compose.onNodeWithText("item 2").assertIsDisplayed()
        cover.performTouchInput { swipeRight() }
        compose.runOnIdle { assertEquals(listOf(1, -1), steps) }
        // slowly and not far: it goes back
        cover.performTouchInput { swipe(center, center - Offset(width * 0.2f, 0f), durationMillis = 900) }
        compose.runOnIdle { assertEquals(listOf(1, -1), steps) }
        // nothing before the first
        cover.performTouchInput { swipeRight() }
        compose.runOnIdle { assertEquals(listOf(1, -1), steps) }
        // the player does not follow: the cover returns and can be moved again
        answers = false
        cover.performTouchInput { swipeLeft() }
        compose.mainClock.advanceTimeBy(3_000)
        compose.onNodeWithText("item 1").assertIsDisplayed()
        answers = true
        cover.performTouchInput { swipeLeft() }
        compose.onNodeWithText("item 2").assertIsDisplayed()
        compose.runOnIdle { assertEquals(listOf(1, -1, 1, 1), steps) }
    }

    private fun track(n: Int) = OfflineTrack(uriString = "u$n", title = "Utwór $n", artist = "Zespół", folderUriString = "f", folderName = "F")

    @Test
    fun aSwipeInThePlayerFollowsTheQueue() {
        var index by mutableStateOf(1)
        var nexts = 0
        val jumps = mutableListOf<Pair<Int, Boolean>>()
        val tracks = List(5, ::track)
        val position = mutableLongStateOf(60_000L)
        compose.setContent {
            RadioDriveTheme(themeMode = AppThemeMode.DARK) {
                CompositionLocalProvider(LocalPlaybackPositionMs provides position) {
                    UnifiedPlayerScreen(
                        state = PlayerUiState(
                            activeSource = PlaybackSource.OFFLINE, isPlaying = true, liveTitle = tracks[index].title, liveSubtitle = "Zespół",
                            durationMs = 240_000L, currentTrack = tracks[index], currentQueueTracks = tracks, currentQueueIndex = index,
                            nextQueueIndex = 4, previousQueueIndex = 0
                        ),
                        onCollapse = {}, onEnterCarMode = {}, onTogglePlayPause = {},
                        onSkipNext = { nexts++; index = 4 }, onSkipPrevious = {}, onSeekTo = {}, onSeekDelta = {},
                        onToggleShuffle = {}, onCycleRepeatMode = {}, onJumpToQueueIndex = { i, play -> jumps += i to play; index = i },
                        onOpenEqualizer = {}, onOpenLyrics = {},
                        onOpenCurrentAlbum = null, onOpenCurrentBookDetail = null, onToggleCurrentFavorite = {},
                        onTriggerManualAdSkip = {}, onCancelAdSkip = {}, onPlayAudiobookChapter = { _, _, _ -> },
                        onSetAudiobookSpeed = {}, onSetAudiobookAudioFx = { _, _, _ -> }, onSetSleepTimerMinutes = {},
                        onAddBookmark = {}, onDeleteBookmark = {}, onOpenBookOptions = {}, onOpenSettings = {}
                    )
                }
            }
        }
        compose.onNodeWithTag("player_cover").performTouchInput { swipeLeft() }
        compose.onNodeWithText("Utwór 4").assertIsDisplayed()
        assertEquals(1, nexts)
        // back to the song before, not to the beginning of this one
        compose.onNodeWithTag("player_cover").performTouchInput { swipeRight() }
        compose.onNodeWithText("Utwór 0").assertIsDisplayed()
        assertEquals(listOf(0 to false), jumps)
    }

    /** On the Start tab: no lyrics, album or "music" for a podcast, and its buttons move in time. */
    @Test
    fun aPodcastOnTheStartCardIsNotMusic() {
        val pressed = mutableListOf<String>()
        val position = mutableLongStateOf(60_000L)
        val sub = PodcastSubscription("https://example.com/feed", "Rymanowski Live")
        val episode = PodcastEpisode(guid = "1", title = "Odcinek 1", audioUrl = "ytaudio://abcdefghijk")
        compose.setContent {
            RadioDriveTheme(themeMode = AppThemeMode.DARK) {
                CompositionLocalProvider(LocalPlaybackPositionMs provides position) {
                    UniversalHeroPlayerCard(
                        state = PlayerUiState(
                            activeSource = PlaybackSource.OFFLINE, liveTitle = "Odcinek 1", durationMs = 3_600_000L,
                            currentTrack = PodcastCodec.toTrack(sub, episode)
                        ),
                        onExpandPlayer = {}, onTogglePlayPause = {}, onSkipPrevious = { pressed += "previous" }, onSkipNext = { pressed += "next" },
                        onSeekTo = {}, onSeekDelta = { pressed += "$it" }, onTriggerManualAdSkip = {}, onCancelAdSkip = {}, onOpenEqualizer = {},
                        onOpenLyrics = {}, onOpenCurrentAlbum = {}, onOpenRadioHistory = {}, onQuickBookmark = { pressed += "bookmark" },
                        onOpenCurrentPodcast = { pressed += "podcast" }
                    )
                }
            }
        }
        compose.onNodeWithText("YOUTUBE").assertIsDisplayed()
        compose.onNodeWithText("Rymanowski Live").assertIsDisplayed() // once, not "name · name"
        listOf("MUZYKA", "Tekst", "Album").forEach { compose.onNodeWithText(it).assertDoesNotExist() }
        compose.onNodeWithContentDescription("Cofnij 15 s").performClick()
        compose.onNodeWithContentDescription("Do przodu 30 s").performClick()
        compose.onNodeWithText("Zakładka").performClick()
        compose.onNodeWithText("Podcast").performClick()
        assertEquals(listOf("-15000", "30000", "bookmark", "podcast"), pressed)
    }

    /** The straight and the waving line differ, and both seek where they are touched. */
    @Test
    fun theWavingLineSeeks() {
        var playing by mutableStateOf(false)
        val seeks = mutableListOf<Long>()
        compose.setContent {
            RadioDriveTheme(themeMode = AppThemeMode.DARK) {
                Box(Modifier.fillMaxSize()) {
                    PrecisionSeekBar(
                        positionMs = 60_000L, durationMs = 100_000L, onSeekCommitted = { seeks += it }, isPlaying = playing,
                        modifier = Modifier.fillMaxWidth().testTag("bar")
                    )
                }
            }
        }
        fun pixels() = compose.onNodeWithTag("bar").captureToImage().asAndroidBitmap().let { b -> IntArray(b.width * b.height).also { b.getPixels(it, 0, b.width, 0, 0, b.width, b.height) } }
        val straight = pixels()
        playing = true
        compose.waitForIdle()
        assertTrue(!straight.contentEquals(pixels()))
        listOf(true, false).forEach { on ->
            playing = on
            seeks.clear()
            compose.onNodeWithTag("bar").performTouchInput { down(Offset(width * 0.25f, 20.dp.toPx())); up() }
            compose.waitForIdle()
            assertEquals(1, seeks.size)
            assertTrue("$seeks", abs(seeks[0] - 25_000L) < 6_000L)
        }
    }

    @Test
    fun vibrationsCanBeSwitchedOff() {
        var on by mutableStateOf(true)
        val felt = mutableListOf<HapticFeedbackType>()
        val phone = object : HapticFeedback {
            override fun performHapticFeedback(hapticFeedbackType: HapticFeedbackType) { felt += hapticFeedbackType }
        }
        compose.setContent {
            RadioDriveTheme(themeMode = AppThemeMode.DARK) {
                CompositionLocalProvider(LocalHapticFeedback provides phone) {
                    AppHaptics(on) {
                        LazyColumn {
                            item { SettingsSwitchRow("Wibracje przy dotyku", "opis", checked = on, onCheckedChange = { on = it }) }
                        }
                    }
                }
            }
        }
        compose.onNodeWithText("Wibracje przy dotyku").performClick()
        compose.runOnIdle { assertEquals(1, felt.size) }
        compose.onNode(isToggleable()).assertIsOff().performClick()
        compose.runOnIdle { assertTrue(on); assertEquals(1, felt.size) }
    }
}
