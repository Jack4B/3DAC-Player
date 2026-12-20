package pl.radiodrive.app

import android.net.Uri
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.BaseDataSource
import androidx.media3.datasource.DataSource
import androidx.media3.datasource.DataSpec
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import pl.radiodrive.app.audio.youtube.WavHeader
import java.util.concurrent.CopyOnWriteArrayList
import kotlin.math.sin

/**
 * The YouTube audio path hands ExoPlayer a WAV stream whose byte offsets are the video's time.
 * This checks, without YouTube, that ExoPlayer reads that header, shows the declared length and
 * turns a seek into a re-open at the matching byte offset (which the engine turns into a YouTube seek).
 */
@UnstableApi
@RunWith(AndroidJUnit4::class)
class YouTubeWavStreamTest {
    private val rate = 48_000
    private val declaredSec = 60L
    private val opens = CopyOnWriteArrayList<Long>()

    private inner class SyntheticSource : BaseDataSource(false) {
        private var pos = 0L
        private var uri: Uri? = null
        private val header = WavHeader.build(rate, 2, declaredSec * WavHeader.bytesPerSecond(rate, 2))
        private val total = WavHeader.SIZE + declaredSec * WavHeader.bytesPerSecond(rate, 2)

        override fun open(dataSpec: DataSpec): Long {
            opens += dataSpec.position
            uri = dataSpec.uri
            pos = dataSpec.position
            return total - pos
        }

        override fun read(buffer: ByteArray, offset: Int, length: Int): Int {
            if (pos >= total) return C.RESULT_END_OF_INPUT
            val n = minOf(length.toLong(), total - pos).toInt()
            for (i in 0 until n) {
                val p = pos + i
                buffer[offset + i] = if (p < WavHeader.SIZE) header[p.toInt()] else {
                    // 440 Hz tone, 16-bit little endian, both channels
                    val sample = (8_000 * sin(2 * Math.PI * 440 * ((p - WavHeader.SIZE) / 4) / rate)).toInt()
                    if ((p - WavHeader.SIZE) % 2 == 0L) sample.toByte() else (sample shr 8).toByte()
                }
            }
            pos += n
            return n
        }

        override fun getUri(): Uri? = uri
        override fun close() { uri = null }
    }

    private fun waitFor(player: ExoPlayer, timeoutMs: Long, cond: (ExoPlayer) -> Boolean): Boolean {
        val inst = InstrumentationRegistry.getInstrumentation()
        val end = System.currentTimeMillis() + timeoutMs
        while (System.currentTimeMillis() < end) {
            var ok = false
            inst.runOnMainSync { ok = cond(player) }
            if (ok) return true
            Thread.sleep(50)
        }
        return false
    }

    @Test
    fun wavStreamHasDurationAndSeeksByOffset() {
        val inst = InstrumentationRegistry.getInstrumentation()
        lateinit var player: ExoPlayer
        inst.runOnMainSync {
            val factory = DefaultMediaSourceFactory(DataSource.Factory { SyntheticSource() })
            player = ExoPlayer.Builder(inst.targetContext).setMediaSourceFactory(factory).build()
            player.volume = 0f
            player.setMediaItem(MediaItem.fromUri("ytaudio://tjB_fvQs0VI"))
            player.prepare()
        }
        try {
            assertTrue("not ready", waitFor(player, 15_000) { it.playbackState == Player.STATE_READY })
            var duration = 0L
            inst.runOnMainSync { duration = player.duration }
            assertEquals((declaredSec * 1000).toDouble(), duration.toDouble(), 50.0)
            assertEquals(0L, opens.first())

            inst.runOnMainSync { player.seekTo(30_000) }
            assertTrue("not ready after seek", waitFor(player, 15_000) { it.playbackState == Player.STATE_READY && it.currentPosition >= 29_900 })
            val expected = WavHeader.SIZE + 30L * WavHeader.bytesPerSecond(rate, 2)
            val seekOpen = opens.drop(1).firstOrNull { it > WavHeader.SIZE }
            assertTrue("no re-open after seek: $opens", seekOpen != null)
            // within a frame-aligned few milliseconds of 30 s
            assertEquals(expected.toDouble(), seekOpen!!.toDouble(), 2_000.0)
            assertEquals(30.0, WavHeader.secondsAt(seekOpen, rate, 2), 0.05)
        } finally {
            inst.runOnMainSync { player.release() }
        }
    }
}
