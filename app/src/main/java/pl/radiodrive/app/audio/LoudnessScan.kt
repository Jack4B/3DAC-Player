package pl.radiodrive.app.audio

import android.content.Context
import android.media.AudioFormat
import android.media.MediaCodec
import android.media.MediaExtractor
import android.media.MediaFormat
import android.net.Uri
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.log10
import pl.radiodrive.app.data.SilenceChapters
import pl.radiodrive.app.util.quietly

/** Decodes a whole audio file as fast as the phone can, only to know how loud it is moment by moment. */
internal object LoudnessScan {
    private const val TIMEOUT_US = 10_000L
    private const val STUCK_AFTER_MS = 20_000L

    /**
     * The level in dBFS of each [SilenceChapters.WINDOW_MS] of [uri]. [onProgress] gets 0..1 and
     * returns false to stop, which gives null.
     */
    fun levels(context: Context, uri: Uri, durationMs: Long, onProgress: (Float) -> Boolean): FloatArray? {
        val extractor = MediaExtractor()
        var codec: MediaCodec? = null
        try {
            extractor.setDataSource(context, uri, null)
            val track = (0 until extractor.trackCount).firstOrNull {
                extractor.getTrackFormat(it).getString(MediaFormat.KEY_MIME)?.startsWith("audio/") == true
            } ?: error("Brak ścieżki dźwiękowej.")
            extractor.selectTrack(track)
            val format = extractor.getTrackFormat(track)
            val decoder = MediaCodec.createDecoderByType(format.getString(MediaFormat.KEY_MIME)!!)
            codec = decoder
            decoder.configure(format, null, null, 0)
            decoder.start()

            val meter = Meter(durationMs)
            var rate = format.getInteger(MediaFormat.KEY_SAMPLE_RATE)
            var channels = format.getInteger(MediaFormat.KEY_CHANNEL_COUNT)
            var isFloat = false
            val info = MediaCodec.BufferInfo()
            var inputDone = false
            var lastOutputAt = System.nanoTime()
            var lastReported = -1
            while (true) {
                if (!inputDone) {
                    val index = decoder.dequeueInputBuffer(TIMEOUT_US)
                    if (index >= 0) {
                        val size = extractor.readSampleData(decoder.getInputBuffer(index)!!, 0)
                        if (size < 0) {
                            decoder.queueInputBuffer(index, 0, 0, 0L, MediaCodec.BUFFER_FLAG_END_OF_STREAM)
                            inputDone = true
                        } else {
                            decoder.queueInputBuffer(index, 0, size, extractor.sampleTime, 0)
                            extractor.advance()
                        }
                    }
                }
                val index = decoder.dequeueOutputBuffer(info, if (inputDone) TIMEOUT_US else 0L)
                if (index == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED) {
                    val out = decoder.outputFormat
                    rate = out.getInteger(MediaFormat.KEY_SAMPLE_RATE)
                    channels = out.getInteger(MediaFormat.KEY_CHANNEL_COUNT)
                    isFloat = out.containsKey(MediaFormat.KEY_PCM_ENCODING) &&
                        out.getInteger(MediaFormat.KEY_PCM_ENCODING) == AudioFormat.ENCODING_PCM_FLOAT
                } else if (index >= 0) {
                    lastOutputAt = System.nanoTime()
                    if (info.size > 0) {
                        val pcm = decoder.getOutputBuffer(index)!!.order(ByteOrder.nativeOrder())
                        pcm.position(info.offset).limit(info.offset + info.size)
                        meter.add(pcm, info.presentationTimeUs, rate, channels, isFloat)
                    }
                    decoder.releaseOutputBuffer(index, false)
                    val percent = if (durationMs > 0L) (info.presentationTimeUs / 10L / durationMs).toInt().coerceIn(0, 100) else 0
                    if (percent != lastReported) {
                        lastReported = percent
                        if (!onProgress(percent / 100f)) return null
                    }
                    if (info.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM != 0) break
                } else if ((System.nanoTime() - lastOutputAt) / 1_000_000L > STUCK_AFTER_MS) {
                    error("Telefon nie potrafi odczytać tego pliku.")
                }
            }
            return meter.levels()
        } finally {
            quietly { codec?.stop() }
            quietly { codec?.release() }
            extractor.release()
        }
    }

    private class Meter(durationMs: Long) {
        private var sums = DoubleArray((durationMs / SilenceChapters.WINDOW_MS).toInt() + 64)
        private var counts = IntArray(sums.size)
        private var used = 0

        fun add(pcm: ByteBuffer, startUs: Long, rate: Int, channels: Int, isFloat: Boolean) {
            if (rate <= 0 || channels <= 0) return
            val floats = if (isFloat) pcm.asFloatBuffer() else null
            val shorts = if (isFloat) null else pcm.asShortBuffer()
            val frames = (floats?.remaining() ?: shorts!!.remaining()) / channels
            // every fourth sample of one channel is plenty to tell speech from silence
            for (frame in 0 until frames step 4) {
                val window = ((startUs.coerceAtLeast(0L) + frame * 1_000_000L / rate) / 1_000L / SilenceChapters.WINDOW_MS).toInt()
                if (window >= sums.size) {
                    sums = sums.copyOf(maxOf(window + 1, sums.size * 3 / 2))
                    counts = counts.copyOf(sums.size)
                }
                val value = if (floats != null) floats.get(frame * channels).toDouble() else shorts!!.get(frame * channels) / 32768.0
                sums[window] += value * value
                counts[window]++
                if (window >= used) used = window + 1
            }
        }

        fun levels() = FloatArray(used) { i ->
            val mean = if (counts[i] == 0) 0.0 else sums[i] / counts[i]
            if (mean <= 1e-10) -100f else (10.0 * log10(mean)).toFloat()
        }
    }
}
