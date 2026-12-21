package pl.radiodrive.app.audio.youtube

import java.io.InterruptedIOException
import java.util.concurrent.TimeUnit
import java.util.concurrent.locks.ReentrantLock
import kotlin.concurrent.withLock

/**
 * Byte FIFO between the WebView (writer, main thread, must never block) and ExoPlayer's loader
 * thread (reader, blocks until data). Fixed capacity; [write] drops what does not fit, which the
 * engine avoids by pausing the YouTube player well before the pipe is full.
 */
class PcmPipe(capacityBytes: Int) {
    private val buf = ByteArray(capacityBytes)
    private val lock = ReentrantLock()
    private val hasData = lock.newCondition()
    private var readPos = 0
    private var size = 0
    private var ended = false

    val capacity: Int get() = buf.size

    fun available(): Int = lock.withLock { size }

    /** Appends what fits; returns the number of bytes stored. */
    fun write(src: ByteArray, off: Int = 0, len: Int = src.size): Int = lock.withLock {
        val n = minOf(len, buf.size - size)
        var writePos = (readPos + size) % buf.size
        var done = 0
        while (done < n) {
            val chunk = minOf(n - done, buf.size - writePos)
            System.arraycopy(src, off + done, buf, writePos, chunk)
            writePos = (writePos + chunk) % buf.size
            done += chunk
        }
        size += n
        if (n > 0) hasData.signalAll()
        n
    }

    /** Stores all of [src] or nothing, so a full pipe never splits an audio frame. */
    fun writeWhole(src: ByteArray): Boolean = lock.withLock {
        if (buf.size - size < src.size) false else write(src) == src.size
    }

    /** No more data will come: readers drain what is left, then see end of input. */
    fun end() = lock.withLock {
        ended = true
        hasData.signalAll()
    }

    /** Drops buffered audio (after a seek) and wakes a waiting reader of the old position. */
    fun clear() = lock.withLock {
        readPos = 0
        size = 0
        ended = false
        hasData.signalAll()
    }

    /**
     * Reads at least one byte, waiting up to [timeoutMs]. Returns -1 at the end, 0 on timeout.
     * Throws [InterruptedIOException] when the loader cancels the read.
     */
    fun read(dst: ByteArray, off: Int, len: Int, timeoutMs: Long): Int = lock.withLock {
        val deadline = System.currentTimeMillis() + timeoutMs
        while (size == 0) {
            if (ended) return -1
            val left = deadline - System.currentTimeMillis()
            if (left <= 0) return 0
            try {
                hasData.await(left, TimeUnit.MILLISECONDS)
            } catch (e: InterruptedException) {
                Thread.currentThread().interrupt()
                throw InterruptedIOException("odczyt przerwany")
            }
        }
        val n = minOf(len, size)
        var done = 0
        while (done < n) {
            val chunk = minOf(n - done, buf.size - readPos)
            System.arraycopy(buf, readPos, dst, off + done, chunk)
            readPos = (readPos + chunk) % buf.size
            done += chunk
        }
        size -= n
        n
    }
}

/** RIFF/WAVE header for 16-bit PCM, so ExoPlayer's WAV extractor can play the piped audio. */
object WavHeader {
    const val SIZE = 44
    /** The largest data chunk a classic WAV header can describe. */
    const val MAX_DATA_BYTES = 0xFFFFFFFFL - 36

    fun bytesPerSecond(sampleRate: Int, channels: Int) = sampleRate * channels * 2

    fun build(sampleRate: Int, channels: Int, dataBytes: Long): ByteArray {
        val data = dataBytes.coerceIn(0, MAX_DATA_BYTES)
        val out = ByteArray(SIZE)
        fun str(at: Int, s: String) = s.forEachIndexed { i, c -> out[at + i] = c.code.toByte() }
        fun u32(at: Int, v: Long) { for (i in 0 until 4) out[at + i] = (v ushr (8 * i)).toByte() }
        fun u16(at: Int, v: Int) { out[at] = v.toByte(); out[at + 1] = (v ushr 8).toByte() }
        str(0, "RIFF"); u32(4, data + 36); str(8, "WAVE")
        str(12, "fmt "); u32(16, 16); u16(20, 1); u16(22, channels)
        u32(24, sampleRate.toLong()); u32(28, bytesPerSecond(sampleRate, channels).toLong())
        u16(32, channels * 2); u16(34, 16)
        str(36, "data"); u32(40, data)
        return out
    }

    /** Media time of a byte offset in the WAV stream (header included), frame-aligned. */
    fun secondsAt(position: Long, sampleRate: Int, channels: Int): Double {
        if (position <= SIZE) return 0.0
        val frame = channels * 2
        val aligned = (position - SIZE) / frame * frame
        return aligned.toDouble() / bytesPerSecond(sampleRate, channels)
    }

    /** Short linear fade-in on 16-bit little-endian stereo PCM to prevent clicks after seek/resume. */
    fun applyFadeIn16BitStereo(bytes: ByteArray, fadeFrames: Int) {
        val totalFrames = bytes.size / 4
        val count = minOf(totalFrames, fadeFrames)
        if (count <= 0) return
        for (i in 0 until count) {
            val gain = i.toFloat() / count.toFloat()
            scaleSampleLe16(bytes, i * 4, gain)
            scaleSampleLe16(bytes, i * 4 + 2, gain)
        }
    }

    /** Short linear fade-out on the tail of 16-bit little-endian stereo PCM before backpressure pause. */
    fun applyFadeOut16BitStereo(bytes: ByteArray, fadeFrames: Int) {
        val totalFrames = bytes.size / 4
        val count = minOf(totalFrames, fadeFrames)
        if (count <= 0) return
        val start = totalFrames - count
        for (i in 0 until count) {
            val gain = (count - 1 - i).toFloat() / count.toFloat()
            val pos = (start + i) * 4
            scaleSampleLe16(bytes, pos, gain)
            scaleSampleLe16(bytes, pos + 2, gain)
        }
    }

    private fun scaleSampleLe16(bytes: ByteArray, offset: Int, gain: Float) {
        val lo = bytes[offset].toInt() and 0xFF
        val hi = bytes[offset + 1].toInt()
        val sample = (hi shl 8) or lo
        val scaled = (sample * gain).toInt().coerceIn(-32768, 32767)
        bytes[offset] = (scaled and 0xFF).toByte()
        bytes[offset + 1] = ((scaled ushr 8) and 0xFF).toByte()
    }
}
