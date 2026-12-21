package pl.radiodrive.app.audio

import androidx.media3.common.C
import androidx.media3.common.audio.AudioProcessingPipeline
import androidx.media3.common.audio.AudioProcessor
import com.google.common.collect.ImmutableList
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.PI
import kotlin.math.sin

/** "Pomijaj ciszę": the time saved is counted from what the player really left out. */
class SkippedSilenceTest {
    private val rate = 44_100

    @Test
    fun countsAcrossJumps() {
        val m = SkippedSilenceMeter()
        m.update(0, rate)
        m.update(rate.toLong(), rate)
        m.update(rate.toLong(), rate)
        assertEquals(1_000_000L, m.totalUs)
        m.update(0, rate) // a jump: the player starts counting again
        m.update(rate * 2L, rate)
        assertEquals(3_000_000L, m.totalUs)
        m.update(rate.toLong(), rate) // jumped and already skipped a second
        assertEquals(4_000_000L, m.totalUs)
        m.update(rate * 5L, 0) // format not known yet
        assertEquals(4_000_000L, m.totalUs)
    }

    /** 1 s of a tone, 4 s of silence, 1 s of a tone, mono 16-bit. */
    private fun speechWithPause(): ByteBuffer {
        val frames = rate * 6
        val b = ByteBuffer.allocateDirect(frames * 2).order(ByteOrder.nativeOrder())
        for (i in 0 until frames) {
            val sec = i / rate
            b.putShort(if (sec == 0 || sec == 5) (sin(2 * PI * 440 * i / rate) * 12_000).toInt().toShort() else 0)
        }
        b.flip()
        return b
    }

    private fun play(skip: Boolean): Pair<Int, SkippedSilenceMeter> {
        val meter = SkippedSilenceMeter()
        val chain = AudiophileAudioProcessorChain(SonoraAudiophileProcessor(), silenceMeter = meter)
        chain.applySkipSilenceEnabled(skip)
        val pipeline = AudioProcessingPipeline(ImmutableList.copyOf(chain.audioProcessors))
        val out = pipeline.configure(AudioProcessor.AudioFormat(rate, 1, C.ENCODING_PCM_16BIT))
        pipeline.flush(AudioProcessor.StreamMetadata.DEFAULT)
        val input = speechWithPause()
        var bytes = 0
        fun drain() {
            while (true) {
                val o = pipeline.output
                if (!o.hasRemaining()) return
                bytes += o.remaining()
                o.position(o.limit())
            }
        }
        while (input.hasRemaining()) {
            pipeline.queueInput(input)
            drain()
            chain.skippedOutputFrameCount
        }
        pipeline.queueEndOfStream()
        repeat(100) { drain() }
        chain.skippedOutputFrameCount
        return bytes / out.bytesPerFrame to meter
    }

    @Test
    fun longPauseIsShortenedAndCounted() {
        val (all, none) = play(skip = false)
        assertEquals(0L, none.totalUs)
        val (played, meter) = play(skip = true)
        val savedSec = (all - played) / rate.toDouble()
        assertTrue("saved $savedSec s", savedSec in 1.5..4.0)
        assertEquals(savedSec, meter.totalUs / 1e6, 0.1)
    }
}
