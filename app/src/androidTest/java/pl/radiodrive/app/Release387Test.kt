package pl.radiodrive.app

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.os.Build
import androidx.activity.ComponentActivity
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import coil3.SingletonImageLoader
import coil3.request.ErrorResult
import coil3.request.ImageRequest
import coil3.request.SuccessResult
import dev.chrisbanes.haze.HazeState
import dev.chrisbanes.haze.hazeSource
import java.io.File
import java.io.IOException
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import pl.radiodrive.app.model.AppThemeMode
import pl.radiodrive.app.model.GlassEffects
import pl.radiodrive.app.model.MainTab
import pl.radiodrive.app.model.PlaybackSource
import pl.radiodrive.app.model.PlayerUiState
import pl.radiodrive.app.ui.components.CoverTheme
import pl.radiodrive.app.ui.components.LocalGlassEffects
import pl.radiodrive.app.ui.screens.BatteryHintBar
import pl.radiodrive.app.ui.screens.FloatingBottomBar
import pl.radiodrive.app.ui.screens.GlassEffectsRow
import pl.radiodrive.app.ui.screens.MiniPlayer
import pl.radiodrive.app.ui.theme.RadioDriveTheme

/** The floating glass bar, the player in the colours of the cover, covers loaded by Coil 3. */
@RunWith(AndroidJUnit4::class)
class Release387Test {
    @get:Rule
    val compose = createAndroidComposeRule<ComponentActivity>()

    private val ctx: Context = ApplicationProvider.getApplicationContext()
    private val cover = File(ctx.cacheDir, "cover-387.png")

    @After
    fun tidy() {
        cover.delete()
    }

    private fun blueCover() {
        val bitmap = Bitmap.createBitmap(200, 200, Bitmap.Config.ARGB_8888)
        Canvas(bitmap).apply {
            drawColor(0xFF1430A0.toInt())
            drawCircle(100f, 100f, 60f, Paint().apply { color = 0xFF3C82E6.toInt() })
        }
        cover.outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }

    private fun playing() = PlayerUiState(
        activeSource = PlaybackSource.OFFLINE, isPlaying = false, liveTitle = "Autobiografia", liveSubtitle = "Perfect",
        durationMs = 240_000L, liveArtworkPath = cover.absolutePath
    )

    /** Every kind of glass is drawn over moving content, and its buttons work. */
    @Test
    fun theBottomBarWorksWithEveryGlass() {
        var glass by mutableStateOf(GlassEffects.FULL)
        var tab by mutableStateOf(MainTab.HOME)
        var mini by mutableStateOf(true)
        var heights = 0 to 0
        val pressed = mutableListOf<String>()
        val haze = HazeState()
        compose.setContent {
            CompositionLocalProvider(LocalGlassEffects provides glass) {
                RadioDriveTheme(themeMode = AppThemeMode.DARK) {
                    Box(Modifier.fillMaxSize().testTag("screen")) {
                        Box(Modifier.fillMaxSize().hazeSource(haze).background(Color.White))
                        FloatingBottomBar(
                            tabOrder = MainTab.defaultOrder, selectedTab = tab, hazeState = haze, onSelectTab = { tab = it },
                            showMiniPlayer = mini, modifier = Modifier.align(Alignment.BottomCenter),
                            onHeights = { m, t -> heights = (m ?: heights.first) to (t ?: heights.second) }
                        ) {
                            MiniPlayer(playing(), onExpand = { pressed += "open" }, onTogglePlayPause = { pressed += "play" },
                                onSwipeNext = {}, onSwipePrevious = {}, onSecondaryAction = { pressed += "next" })
                        }
                    }
                }
            }
        }
        GlassEffects.entries.forEach { choice ->
            glass = choice
            pressed.clear()
            mini = true
            compose.onNodeWithText("Autobiografia").assertIsDisplayed()
            compose.onNodeWithTag("screen").captureToImage() // really drawn, shaders included
            compose.onNodeWithContentDescription("Odtwarzaj").performClick()
            compose.onNodeWithContentDescription("Następny utwór").performClick()
            compose.onNodeWithText("Autobiografia").performClick()
            assertEquals(choice.name, listOf("play", "next", "open"), pressed)
            compose.onNodeWithText(MainTab.RADIO.labelPl).performClick().assertIsDisplayed()
            compose.runOnIdle { assertEquals(MainTab.RADIO, tab) }
            mini = false
            compose.onNodeWithText("Autobiografia").assertDoesNotExist()
            compose.onNodeWithText(MainTab.HOME.labelPl).performClick()
            compose.runOnIdle { assertEquals(MainTab.HOME, tab) }
        }
        assertTrue("$heights", heights.first > 0 && heights.second > 0)
    }

    @Test
    fun thePlayerTakesTheColoursOfTheCover() {
        blueCover()
        var inside = Color.Unspecified
        var app = Color.Unspecified
        compose.setContent {
            RadioDriveTheme(themeMode = AppThemeMode.DARK) {
                app = MaterialTheme.colorScheme.primary
                CoverTheme(playing()) { inside = MaterialTheme.colorScheme.primary; Text("x") }
            }
        }
        compose.waitUntil(10_000) { inside != app && inside != Color.Unspecified }
        assertTrue("$inside", inside.blue > inside.red && inside.blue > inside.green)
    }

    @Test
    fun coilReadsFilesAndHasANetworkFetcher() {
        blueCover()
        val loader = SingletonImageLoader.get(ctx)
        val file = runBlocking { loader.execute(ImageRequest.Builder(ctx).data(cover).build()) }
        assertTrue("$file", file is SuccessResult && file.image.width == 200)
        // nothing listens there: it has to fail on the connection, not on "no fetcher for https"
        val web = runBlocking { loader.execute(ImageRequest.Builder(ctx).data("https://127.0.0.1:9/cover.png").build()) }
        assertTrue("$web", (web as ErrorResult).throwable is IOException)
    }

    @Test
    fun theBatteryWarningCanBeClosed() {
        val pressed = mutableListOf<String>()
        compose.setContent { RadioDriveTheme(themeMode = AppThemeMode.DARK) { BatteryHintBar({ pressed += "open" }, { pressed += "hide" }) } }
        compose.onNodeWithText("Ustaw").performClick()
        compose.onNodeWithContentDescription("Ukryj ostrzeżenie o baterii").performClick()
        assertEquals(listOf("open", "hide"), pressed)
    }

    @Test
    fun glassIsChosenInTheSettings() {
        var glass by mutableStateOf(GlassEffects.FULL)
        var sdk by mutableStateOf(Build.VERSION_CODES.UPSIDE_DOWN_CAKE)
        compose.setContent {
            CompositionLocalProvider(LocalGlassEffects provides glass) {
                RadioDriveTheme(themeMode = AppThemeMode.DARK) { GlassEffectsRow(onChange = { glass = it }, sdk = sdk) }
            }
        }
        compose.onNodeWithText("Pełne").assertIsSelected()
        compose.onNodeWithText("Lekkie").performClick().assertIsSelected()
        compose.runOnIdle { assertEquals(GlassEffects.LIGHT, glass) }
        sdk = Build.VERSION_CODES.R // cannot show any: nothing to choose
        compose.onNodeWithText("Lekkie").assertDoesNotExist()
        assertNotNull(compose.onNodeWithText("Efekty szkła").fetchSemanticsNode())
    }
}
