package pl.radiodrive.app

import android.os.Handler
import android.os.Looper
import androidx.media3.common.MediaItem
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.exoplayer.ExoPlayer
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import java.net.InetAddress
import java.net.ServerSocket
import java.util.concurrent.CopyOnWriteArrayList
import kotlin.concurrent.thread
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import pl.radiodrive.app.audio.AdDetector
import pl.radiodrive.app.audio.AdSignal
import pl.radiodrive.app.audio.RadioTimeshiftController

/** 3.8.26: the real player jumps over adverts in the recorded part of a station. */
@RunWith(AndroidJUnit4::class)
class Release3826Test {
    private val instrumentation = InstrumentationRegistry.getInstrumentation()
    private val server = ServerSocket(0, 5, InetAddress.getByName("127.0.0.1"))
    private lateinit var player: ExoPlayer
    private lateinit var timeshift: RadioTimeshiftController

    @After
    fun tearDown() {
        server.close()
        onMain {
            timeshift.stop()
            player.release()
        }
    }

    private fun <T> onMain(block: () -> T): T {
        var result: Result<T>? = null
        instrumentation.runOnMainSync { result = runCatching(block) }
        return result!!.getOrThrow()
    }

    /** A station in MP3, 4000 bytes a second, that says every second what is on: [title] of the second. */
    private fun broadcast(title: (second: Int) -> String) = thread(isDaemon = true) {
        val tone = instrumentation.context.assets.open("tone.mp3").use { it.readBytes() }
        runCatching {
            while (true) server.accept().use { socket ->
                val out = socket.getOutputStream()
                out.write("HTTP/1.0 200 OK\r\nContent-Type: audio/mpeg\r\nicy-metaint: $RATE\r\n\r\n".toByteArray())
                var said = ""
                val start = System.currentTimeMillis()
                for (second in 0 until 120) {
                    out.write(ByteArray(RATE) { tone[(second * RATE + it) % tone.size] })
                    val now = title(second)
                    val meta = if (now == said) ByteArray(0) else "StreamTitle='$now';".toByteArray()
                    said = now
                    val blocks = (meta.size + 15) / 16
                    out.write(blocks)
                    out.write(meta.copyOf(blocks * 16))
                    out.flush()
                    // three seconds at once, as stations do, then at the speed of playing
                    Thread.sleep((start + (second - 3) * 1_000L - System.currentTimeMillis()).coerceAtLeast(0L))
                }
            }
        }
    }

    @Test
    fun advertsFromAPauseAreJumpedOver() {
        broadcast { if (it < 20) "Artysta - Pierwsza" else if (it < 30) "START_AD_BREAK" else "Artysta - Druga" }
        val told = CopyOnWriteArrayList<String>()
        val errors = CopyOnWriteArrayList<String>()
        onMain {
            player = ExoPlayer.Builder(instrumentation.targetContext).build()
            player.addListener(object : Player.Listener {
                override fun onPlayerError(error: PlaybackException) {
                    errors += error.errorCodeName
                }
            })
            timeshift = RadioTimeshiftController(
                context = instrumentation.targetContext, player = player, mainHandler = Handler(Looper.getMainLooper()),
                stripPreRoll = { true }, onPreRollState = { _, _ -> }, skipAds = { true },
                onTitle = { _, title, verdict -> told += if (verdict.signal == AdSignal.AD_START) "ads" else title.orEmpty() },
                onAdsSkipped = { told += "skipped" }
            )
            val detector = AdDetector()
            val url = "http://127.0.0.1:${server.localPort}/radio"
            player.setMediaSource(
                timeshift.start(url, MediaItem.fromUri(url), { raw, title -> detector.evaluate("Test", false, title, null, "reklama", raw) }, { 60_000L })
            )
            player.prepare()
            player.play()
        }
        waitFor("it plays", 20) { player.isPlaying }
        waitFor("the first title", 5) { "Artysta - Pierwsza" in told }
        onMain { player.pause() }
        // the adverts come and go meanwhile
        repeat(32) {
            Thread.sleep(1_000)
            onMain { timeshift.tick() }
        }
        assertEquals(listOf("Artysta - Pierwsza"), told.distinct())
        val lag = onMain { timeshift.status()!!.first }
        assertTrue("behind live: $lag", lag > 15_000L)

        onMain { player.play() }
        waitFor("the second song, right after the first", 40) { "Artysta - Druga" in told }
        assertEquals(listOf("Artysta - Pierwsza", "skipped", "Artysta - Druga"), told.distinct())
        val before = onMain { player.currentPosition }
        Thread.sleep(3_000)
        assertTrue("it goes on playing", onMain { player.isPlaying && player.currentPosition > before + 1_500 })
        assertEquals(emptyList<String>(), errors)
        val after = onMain { timeshift.status()!!.first }
        assertTrue("closer to live: $lag, $after", after < lag - 5_000L)
    }

    private fun waitFor(what: String, seconds: Int, condition: () -> Boolean) {
        val end = System.currentTimeMillis() + seconds * 1_000L
        while (System.currentTimeMillis() < end) {
            if (onMain { if (::timeshift.isInitialized) timeshift.tick(); condition() }) return
            Thread.sleep(200)
        }
        throw AssertionError("Not in time: $what")
    }

    private companion object {
        const val RATE = 4_000
    }
}
