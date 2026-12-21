package pl.radiodrive.app.audio.youtube

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Test
import java.nio.ByteBuffer
import java.nio.ByteOrder

class YouTubeAudioPipeTest {

    @Test
    fun pipeKeepsOrderAcrossWrapAround() {
        val pipe = PcmPipe(10)
        assertEquals(6, pipe.write(byteArrayOf(1, 2, 3, 4, 5, 6)))
        val out = ByteArray(4)
        assertEquals(4, pipe.read(out, 0, 4, 10))
        assertArrayEquals(byteArrayOf(1, 2, 3, 4), out)
        // 2 left + 8 written = full; the 9th byte does not fit
        assertEquals(8, pipe.write(byteArrayOf(7, 8, 9, 10, 11, 12, 13, 14, 15)))
        val rest = ByteArray(10)
        assertEquals(10, pipe.read(rest, 0, 10, 10))
        assertArrayEquals(byteArrayOf(5, 6, 7, 8, 9, 10, 11, 12, 13, 14), rest)
    }

    @Test
    fun pipeTimesOutEndsAndClears() {
        val pipe = PcmPipe(16)
        val out = ByteArray(4)
        assertEquals(0, pipe.read(out, 0, 4, 20))
        pipe.write(byteArrayOf(1, 2))
        pipe.end()
        assertEquals(2, pipe.read(out, 0, 4, 20))
        assertEquals(-1, pipe.read(out, 0, 4, 20))
        pipe.clear()
        assertEquals(0, pipe.available())
        assertEquals(0, pipe.read(out, 0, 4, 20))
    }

    @Test
    fun wholeWritesNeverSplitFrames() {
        val pipe = PcmPipe(8)
        assertEquals(true, pipe.writeWhole(byteArrayOf(1, 2, 3, 4, 5, 6)))
        assertEquals(false, pipe.writeWhole(byteArrayOf(7, 8, 9, 10)))
        assertEquals(6, pipe.available())
    }

    @Test
    fun readerWakesWhenDataArrives() {
        val pipe = PcmPipe(16)
        Thread { Thread.sleep(50); pipe.write(byteArrayOf(9)) }.start()
        val out = ByteArray(1)
        assertEquals(1, pipe.read(out, 0, 1, 2_000))
        assertEquals(9, out[0].toInt())
    }

    @Test
    fun wavHeaderDescribes16BitPcm() {
        val h = ByteBuffer.wrap(WavHeader.build(48_000, 2, 1_000_000)).order(ByteOrder.LITTLE_ENDIAN)
        assertEquals("RIFF", String(WavHeader.build(48_000, 2, 1).copyOfRange(0, 4)))
        assertEquals(1_000_036, h.getInt(4))
        assertEquals(1, h.getShort(20).toInt()) // PCM
        assertEquals(2, h.getShort(22).toInt())
        assertEquals(48_000, h.getInt(24))
        assertEquals(192_000, h.getInt(28))
        assertEquals(4, h.getShort(32).toInt())
        assertEquals(16, h.getShort(34).toInt())
        assertEquals(1_000_000, h.getInt(40))
        // a live stream gets the largest size a WAV header can hold
        val live = ByteBuffer.wrap(WavHeader.build(48_000, 2, Long.MAX_VALUE)).order(ByteOrder.LITTLE_ENDIAN)
        assertEquals(WavHeader.MAX_DATA_BYTES, live.getInt(40).toLong() and 0xFFFFFFFFL)
    }

    @Test
    fun byteOffsetsMapToFrameAlignedSeconds() {
        assertEquals(0.0, WavHeader.secondsAt(0, 48_000, 2), 0.0)
        assertEquals(0.0, WavHeader.secondsAt(44, 48_000, 2), 0.0)
        assertEquals(10.0, WavHeader.secondsAt(44 + 1_920_000L, 48_000, 2), 1e-9)
        // a half frame rounds down
        assertEquals(10.0, WavHeader.secondsAt(44 + 1_920_002L, 48_000, 2), 1e-9)
    }

    @Test
    fun fadeInAndFadeOutRamp16BitStereoWithoutOverflow() {
        val frames = 10
        val buf = ByteBuffer.allocate(frames * 4).order(ByteOrder.LITTLE_ENDIAN)
        for (i in 0 until frames) {
            buf.putShort(32767.toShort())
            buf.putShort((-32768).toShort())
        }
        val fadeInBytes = buf.array().copyOf()
        WavHeader.applyFadeIn16BitStereo(fadeInBytes, 4)
        val inView = ByteBuffer.wrap(fadeInBytes).order(ByteOrder.LITTLE_ENDIAN)
        // Frame 0 starts at silence (0, 0); frame 4+ is untouched full scale
        assertEquals(0, inView.getShort(0).toInt())
        assertEquals(0, inView.getShort(2).toInt())
        assertEquals(16383, inView.getShort(8).toInt())
        assertEquals(-16384, inView.getShort(10).toInt())
        assertEquals(32767, inView.getShort(16).toInt())
        assertEquals(-32768, inView.getShort(18).toInt())

        val fadeOutBytes = buf.array().copyOf()
        WavHeader.applyFadeOut16BitStereo(fadeOutBytes, 4)
        val outView = ByteBuffer.wrap(fadeOutBytes).order(ByteOrder.LITTLE_ENDIAN)
        // Early frames untouched; final frame ends at silence (0, 0)
        assertEquals(32767, outView.getShort(0).toInt())
        assertEquals(-32768, outView.getShort(2).toInt())
        assertEquals(0, outView.getShort((frames - 1) * 4).toInt())
        assertEquals(0, outView.getShort((frames - 1) * 4 + 2).toInt())
    }
}
