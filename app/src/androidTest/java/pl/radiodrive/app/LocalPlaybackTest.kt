package pl.radiodrive.app

import android.content.ComponentName
import android.content.Context
import android.net.Uri
import android.os.SystemClock
import androidx.media3.session.MediaController
import androidx.media3.session.SessionToken
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.concurrent.TimeUnit
import kotlin.math.PI
import kotlin.math.sin
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import pl.radiodrive.app.audio.PlaybackEngineBridge
import pl.radiodrive.app.audio.RadioMediaService
import pl.radiodrive.app.audio.ServiceCommandReceiver
import pl.radiodrive.app.model.Audiobook
import pl.radiodrive.app.model.AudiobookChapter
import pl.radiodrive.app.model.OfflineTrack
import pl.radiodrive.app.model.PlaybackSource

/** Music and an audiobook really played by the service, from files made for the test. */
@RunWith(AndroidJUnit4::class)
class LocalPlaybackTest {
    private val ctx: Context = ApplicationProvider.getApplicationContext()
    private val instrumentation = InstrumentationRegistry.getInstrumentation()
    private val dir = File(ctx.cacheDir, "local-playback-test")
    private lateinit var controller: MediaController
    private val now get() = PlaybackEngineBridge.snapshot.value

    @Before
    fun connect() {
        dir.mkdirs()
        val token = SessionToken(ctx, ComponentName(ctx, RadioMediaService::class.java))
        controller = MediaController.Builder(ctx, token).buildAsync().get(30, TimeUnit.SECONDS)
        assertTrue("service command receiver missing", waitFor(10_000) { PlaybackEngineBridge.commandReceiver != null })
    }

    @After
    fun cleanUp() {
        instrumentation.runOnMainSync {
            PlaybackEngineBridge.commandReceiver?.pausePlayback()
            controller.release()
        }
        dir.deleteRecursively()
    }

    private fun waitFor(timeoutMs: Long, condition: () -> Boolean): Boolean {
        val end = SystemClock.elapsedRealtime() + timeoutMs
        while (SystemClock.elapsedRealtime() < end) {
            if (condition()) return true
            SystemClock.sleep(100)
        }
        return condition()
    }

    private fun tell(command: ServiceCommandReceiver.() -> Unit) =
        instrumentation.runOnMainSync { PlaybackEngineBridge.commandReceiver!!.command() }

    /** A quiet tone as a 16-bit mono WAV file. */
    private fun tone(name: String, seconds: Int): String {
        val rate = 22_050
        val samples = rate * seconds
        val data = ByteBuffer.allocate(44 + samples * 2).order(ByteOrder.LITTLE_ENDIAN)
        data.put("RIFF".toByteArray()).putInt(36 + samples * 2).put("WAVEfmt ".toByteArray()).putInt(16)
        data.putShort(1).putShort(1).putInt(rate).putInt(rate * 2).putShort(2).putShort(16)
        data.put("data".toByteArray()).putInt(samples * 2)
        repeat(samples) { data.putShort((sin(2 * PI * 440 * it / rate) * 2_000).toInt().toShort()) }
        return Uri.fromFile(File(dir, "$name.wav").apply { writeBytes(data.array()) }).toString()
    }

    private fun track(name: String) = OfflineTrack(
        uriString = tone(name, 20), title = name, artist = "Test", album = "Płyta $name", folderUriString = "test:folder", folderName = "Test",
        durationMs = 20_000L, fileName = "$name.wav"
    )

    private fun plays(source: PlaybackSource, title: String) =
        waitFor(20_000) { now.activeSource == source && now.isPlaying && now.liveTitle == title && now.positionMs > 0L }

    @Test
    fun aQueuePlaysAndCanBeMovedIn() {
        tell { playOfflineQueue("Kolejka testowa", listOf(track("A"), track("B"))) }
        assertTrue("A does not play: ${now.errorMessage}", plays(PlaybackSource.OFFLINE, "A"))
        val before = now.positionMs
        assertTrue("the sound stands still", waitFor(10_000) { now.positionMs > before + 1_000L })

        tell { seekTo(10_000L) }
        assertTrue("not moved: ${now.positionMs}", waitFor(5_000) { now.positionMs >= 10_000L })
        tell { skipNext() }
        assertTrue("B does not follow", plays(PlaybackSource.OFFLINE, "B"))
        assertEquals(1, now.currentQueueIndex)

        tell { enqueueTracks(listOf(track("C")), playNext = true) }
        assertEquals(listOf("A", "B", "C"), now.currentQueueTracks.map { it.title })

        tell { togglePlayPause() }
        assertTrue("does not pause", waitFor(5_000) { !now.isPlaying })
        tell { resumePlayback() }
        assertTrue("does not go on", waitFor(5_000) { now.isPlaying })
    }

    @Test
    fun theQueueIsChangedWhileItPlays() {
        fun titles() = now.currentQueueTracks.map { it.title }
        fun inPlayer(): List<String> {
            var ids = emptyList<String>()
            instrumentation.runOnMainSync { ids = (0 until controller.mediaItemCount).map { controller.getMediaItemAt(it).mediaMetadata.title.toString() } }
            return ids
        }
        val all = listOf("A", "B", "C", "D").map(::track)
        tell { playOfflineQueue("Kolejka testowa", all, 1) }
        assertTrue("B does not play: ${now.errorMessage}", plays(PlaybackSource.OFFLINE, "B"))

        // from above the one that plays: its place changes, the sound does not
        tell { removeFromQueue(0, all[0].uriString) }
        assertEquals(listOf("B", "C", "D"), titles())
        assertEquals(0, now.currentQueueIndex)
        tell { removeFromQueue(0, all[1].uriString) }
        assertEquals("what plays stays", listOf("B", "C", "D"), titles())
        tell { putBackInQueue(all[0], 0, 0) }
        assertEquals(listOf("A", "B", "C", "D"), titles())
        tell { moveInQueue(3, 2, all[3].uriString) }
        assertEquals(listOf("A", "B", "D", "C"), titles())
        assertTrue("the player has another queue: ${inPlayer()}", waitFor(5_000) { inPlayer() == titles() })
        assertTrue("stopped", now.isPlaying && now.liveTitle == "B")

        // files deleted from the phone
        tell { stopIfDeleted(setOf(all[0].uriString), null) }
        assertEquals(listOf("B", "D", "C"), titles())
        tell { skipNext() }
        assertTrue("D does not follow", plays(PlaybackSource.OFFLINE, "D"))
    }

    @Test
    fun aShuffledQueuePlaysWhatWasAsked() {
        val all = (1..6).map { track("T$it") }
        tell { playOfflineQueue("Kolejka testowa", all, 3) }
        assertTrue("T4 does not play: ${now.errorMessage}", plays(PlaybackSource.OFFLINE, "T4"))
        tell { setShuffle(true) }
        try {
            assertTrue("no order", waitFor(5_000) { now.queuePlayOrder.size == 6 })
            assertEquals("what plays is not first", 3, now.queuePlayOrder.first())
            tell { enqueueTracks(listOf(track("X")), playNext = true) }
            assertEquals("X", now.currentQueueTracks[now.queuePlayOrder[1]].title)
            tell { enqueueTracks(listOf(track("Y")), playNext = false) }
            assertEquals("Y", now.currentQueueTracks[now.queuePlayOrder.last()].title)
            tell { moveInQueue(7, 2, now.currentQueueTracks[now.queuePlayOrder[7]].uriString) }
            assertEquals("Y", now.currentQueueTracks[now.queuePlayOrder[2]].title)
            tell { skipNext() }
            assertTrue("X does not follow", plays(PlaybackSource.OFFLINE, "X"))
            tell { skipNext() }
            assertTrue("Y does not follow", plays(PlaybackSource.OFFLINE, "Y"))
        } finally {
            tell { setShuffle(false) }
        }
    }

    @Test
    fun aShuffledQueueGoesRoundInItsOwnOrder() {
        tell { playOfflineQueue("Kolejka testowa", (1..5).map { track("T$it") }, 2) }
        assertTrue("T3 does not play: ${now.errorMessage}", plays(PlaybackSource.OFFLINE, "T3"))
        tell { setShuffle(true) }
        try {
            assertTrue("no order", waitFor(5_000) { now.queuePlayOrder.size == 5 && now.queuePlayOrder.first() == 2 })
            val last = now.currentQueueTracks[now.queuePlayOrder.last()].title
            tell {
                seekTo(0L)
                skipPrevious()
            }
            assertTrue("the last of the order ($last) does not play but ${now.liveTitle}", plays(PlaybackSource.OFFLINE, last))
            tell { skipNext() }
            assertTrue("the first of the order does not play but ${now.liveTitle}", plays(PlaybackSource.OFFLINE, "T3"))
        } finally {
            tell { setShuffle(false) }
        }
    }

    @Test
    fun damagedFilesDoNotStopTheMusic() {
        val damaged = track("Uszkodzony").also { File(dir, "Uszkodzony.wav").writeText("to nie jest dźwięk") }
        val missing = track("Brak").also { File(dir, "Brak.wav").delete() }
        tell { playOfflineQueue("Kolejka testowa", listOf(damaged, missing, track("A"))) }
        assertTrue("A does not play: ${now.errorMessage}", plays(PlaybackSource.OFFLINE, "A"))
        assertEquals(2, now.currentQueueIndex)
    }

    @Test
    fun aBookGoesOnAfterMusic() {
        val id = "test-book"
        val book = Audiobook(
            id = id, title = "Książka testowa", author = "Test", rootFolderUri = "test:book", rootFolderName = "Test",
            chapters = List(2) { AudiobookChapter(tone("rozdzial$it", 20), id, "Rozdział ${it + 1}", it, 20_000L) }
        )
        tell { playAudiobook(book, 1, 5_000L, applyAutoRewind = false) }
        assertTrue("the book does not play: ${now.errorMessage}", plays(PlaybackSource.AUDIOBOOK, book.title))
        assertEquals(1, now.currentChapterIndex)
        assertTrue("wrong place: ${now.positionMs}", now.positionMs >= 5_000L)
        tell { setAudiobookPlaybackSpeed(1.5f) }
        assertEquals(1.5f, now.playbackSpeed, 0.01f)
        tell { seekTo(12_000L) }

        // music in between: at its own speed, and the book remembers its place
        tell { playOfflineQueue("Kolejka testowa", listOf(track("A"))) }
        assertTrue("music does not play: ${now.errorMessage}", plays(PlaybackSource.OFFLINE, "A"))
        assertEquals(1.0f, now.playbackSpeed, 0.01f)
        val left = now.currentAudiobook!!
        assertEquals(1, left.currentChapterIndex)
        assertTrue("place not kept: ${left.currentPositionMs}", left.currentPositionMs >= 12_000L)

        tell { resumeLatestAudiobook() }
        assertTrue("the book does not go on: ${now.errorMessage}", plays(PlaybackSource.AUDIOBOOK, book.title))
        assertEquals(1, now.currentChapterIndex)
        assertEquals(1.5f, now.playbackSpeed, 0.01f)
    }
}
