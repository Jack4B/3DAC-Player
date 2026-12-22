package pl.radiodrive.app

import android.content.ComponentName
import android.content.Context
import android.os.SystemClock
import androidx.activity.ComponentActivity
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.core.net.toUri
import androidx.media3.session.MediaController
import androidx.media3.session.SessionToken
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import java.io.File
import java.net.ServerSocket
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.concurrent.TimeUnit
import kotlin.math.sin
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import pl.radiodrive.app.audio.LoudnessScan
import pl.radiodrive.app.audio.PlaybackEngineBridge
import pl.radiodrive.app.audio.RadioMediaService
import pl.radiodrive.app.data.BookPosition
import pl.radiodrive.app.data.SilenceChapters
import pl.radiodrive.app.model.AppThemeMode
import pl.radiodrive.app.model.AudiobookChapter
import pl.radiodrive.app.model.RadioStation
import pl.radiodrive.app.ui.screens.AlarmRingingCard
import pl.radiodrive.app.ui.screens.StationRowCard
import pl.radiodrive.app.ui.theme.RadioDriveTheme

/** Pausing a station that is still connecting, chapters from pauses, the alarm's buttons. */
@RunWith(AndroidJUnit4::class)
class Release386Test {
    @get:Rule
    val compose = createAndroidComposeRule<ComponentActivity>()

    private val ctx: Context = ApplicationProvider.getApplicationContext()
    private val instrumentation = InstrumentationRegistry.getInstrumentation()

    private fun waitFor(timeoutMs: Long, condition: () -> Boolean): Boolean {
        val end = SystemClock.elapsedRealtime() + timeoutMs
        while (SystemClock.elapsedRealtime() < end) {
            if (condition()) return true
            SystemClock.sleep(100)
        }
        return condition()
    }

    @Test
    fun aStationThatIsConnectingCanBePaused() {
        val token = SessionToken(ctx, ComponentName(ctx, RadioMediaService::class.java))
        val controller = MediaController.Builder(ctx, token).buildAsync().get(30, TimeUnit.SECONDS)
        // accepts the connection and never answers, so the station keeps connecting
        ServerSocket(0).use { silent ->
            val station = STATION.copy(streamUrl = "https://127.0.0.1:${silent.localPort}/radio")
            try {
                assertTrue(waitFor(10_000) { PlaybackEngineBridge.commandReceiver != null })
                fun playWhenReady(): Boolean { var p = false; instrumentation.runOnMainSync { p = controller.playWhenReady }; return p }
                instrumentation.runOnMainSync { PlaybackEngineBridge.commandReceiver!!.playStation(station) }
                assertTrue("not connecting", waitFor(10_000) { PlaybackEngineBridge.snapshot.value.isBuffering && playWhenReady() })
                instrumentation.runOnMainSync { PlaybackEngineBridge.commandReceiver!!.togglePlayPause() }
                assertTrue("still wants to play", waitFor(10_000) { !playWhenReady() })
                assertFalse("still shows loading", PlaybackEngineBridge.snapshot.value.isBuffering)
                // the same button starts it again
                instrumentation.runOnMainSync { PlaybackEngineBridge.commandReceiver!!.togglePlayPause() }
                assertTrue("did not start again", waitFor(10_000) { playWhenReady() })
            } finally {
                instrumentation.runOnMainSync {
                    PlaybackEngineBridge.commandReceiver?.pausePlayback()
                    controller.release()
                }
            }
        }
    }

    @Test
    fun aLongFileIsDividedAtItsPauses() {
        val rate = 8_000
        val seconds = 21 * 60
        val pauses = listOf(7 * 60 to 3, 14 * 60 to 3)
        val file = File(ctx.cacheDir, "silence-test.wav")
        try {
            file.outputStream().buffered().use { out ->
                val header = ByteBuffer.allocate(44).order(ByteOrder.LITTLE_ENDIAN)
                val bytes = rate * 2 * seconds
                header.put("RIFF".toByteArray()).putInt(36 + bytes).put("WAVEfmt ".toByteArray()).putInt(16)
                    .putShort(1).putShort(1).putInt(rate).putInt(rate * 2).putShort(2).putShort(16)
                    .put("data".toByteArray()).putInt(bytes)
                out.write(header.array())
                val tone = ByteBuffer.allocate(rate * 2).order(ByteOrder.LITTLE_ENDIAN)
                // sentences: 0.9 s of sound, 0.1 s of nothing
                repeat(rate) { i -> tone.putShort(if (i < rate * 9 / 10) (sin(i * 0.3) * 8_000).toInt().toShort() else 0) }
                val nothing = ByteArray(rate * 2)
                for (s in 0 until seconds) out.write(if (pauses.any { (from, length) -> s in from until from + length }) nothing else tone.array())
            }
            val levels = LoudnessScan.levels(ctx, file.toUri(), seconds * 1000L) { true }
            assertNotNull(levels)
            assertEquals(seconds * 1000.0 / SilenceChapters.WINDOW_MS, levels!!.size.toDouble(), 4.0)
            val parts = SilenceChapters.split(AudiobookChapter(file.toUri().toString(), "b", "Plik", 0, seconds * 1000L), levels)
            assertEquals(3, parts.size)
            assertEquals((7 * 60 + 3) * 1000.0, parts[0].durationMs.toDouble(), 500.0)
        } finally {
            file.delete()
        }
    }

    @Test
    fun dividingABookKeepsThePlaceAndTheBookmarks() {
        val db = (ctx as RadioDriveApp).libraryDatabase
        val id = "test-386"
        val root = "content://test/386"
        fun load() = db.loadAudiobooks(setOf(root)).first { it.id == id }
        val whole = AudiobookChapter("$root/a.mp3", id, "Plik", 0, 60 * 60_000L)
        try {
            db.upsertAudiobookPreservingProgress(id, "Lalka", "Prus", root, "Książki", "", listOf(whole))
            db.updateAudiobookProgress(id, 0, 40 * 60_000L, 1f)
            db.addAudiobookBookmark(id, 0, "Plik", 10 * 60_000L, "tu")
            val parts = listOf(0 to 25, 25 to 60).mapIndexed { i, (from, to) ->
                whole.copy(
                    uriString = pl.radiodrive.app.data.EmbeddedChapters.virtualUri(whole.uriString, from * 60_000L, to * 60_000L),
                    title = "Część ${i + 1}", chapterIndex = i, durationMs = (to - from) * 60_000L
                )
            }
            db.replaceAudiobookChapters(load(), parts)
            val split = load()
            assertEquals(2, split.chapters.size)
            assertEquals(1 to 15 * 60_000L, split.currentChapterIndex to split.currentPositionMs)
            assertEquals("Część 1", split.bookmarks.single().chapterTitle)

            db.replaceAudiobookChapters(split, SilenceChapters.join(split))
            val joined = load()
            assertEquals(1, joined.chapters.size)
            assertEquals(40 * 60_000L, BookPosition.whole(joined.chapters, joined.currentChapterIndex, joined.currentPositionMs))
            assertEquals(10 * 60_000L, joined.bookmarks.single().positionMs)
        } finally {
            db.deleteAudiobookById(id)
        }
    }

    @Test
    fun theAlarmCanBePutOffOrStopped() {
        val pressed = mutableListOf<String>()
        compose.setContent { RadioDriveTheme(themeMode = AppThemeMode.DARK) { AlarmRingingCard({ pressed += "snooze" }, { pressed += "stop" }) } }
        compose.onNodeWithText("Drzemka").performClick()
        compose.onNodeWithText("Zatrzymaj").performClick()
        assertEquals(listOf("snooze", "stop"), pressed)
    }

    @Test
    fun aStationIsRemovedFromItsMenu() {
        var removed = 0
        compose.setContent {
            RadioDriveTheme(themeMode = AppThemeMode.DARK) {
                StationRowCard(STATION, isSelected = true, isPlaying = false, isFavorite = false, onClick = {}, onToggleFavorite = {}, onDelete = { removed++ })
            }
        }
        compose.onNodeWithText("Usuń stację").assertDoesNotExist()
        compose.onNodeWithContentDescription("Więcej: Testowe").performClick()
        compose.onNodeWithText("Usuń stację").assertIsDisplayed().performClick()
        assertEquals(1, removed)
    }

    private companion object {
        val STATION = RadioStation(id = "test386", code = "T", name = "Testowe", streamUrl = "https://127.0.0.1/radio", subtitle = "Test")
    }
}
