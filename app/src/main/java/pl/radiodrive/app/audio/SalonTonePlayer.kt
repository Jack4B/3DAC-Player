package pl.radiodrive.app.audio

import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioTrack
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.pow
import kotlin.math.sin
import pl.radiodrive.app.util.quietly

/**
 * Calibration tones for Salon mode: three short sine pulses at an exact level (dBFS), played
 * outside the DSP chain so no EQ, limiter or Salon correction changes them.
 */
object SalonTonePlayer {
    private const val SAMPLE_RATE = 48_000
    /** Bluetooth headphones often swallow the first moments after silence. */
    private const val LEAD_IN_MS = 400
    private const val PULSE_MS = 320
    private const val GAP_MS = 180
    private const val RAMP_MS = 20
    private const val PULSES = 3

    /** Builds the stereo float buffer (exposed for tests). */
    const val BOTH = 0
    const val LEFT = 1
    const val RIGHT = 2

    /** [channel]: [BOTH], or only the [LEFT] / [RIGHT] ear (hearing test). */
    fun buildPulses(freqHz: Double, levelDbfs: Double, sampleRate: Int = SAMPLE_RATE, channel: Int = BOTH): FloatArray {
        val amp = 10.0.pow(levelDbfs.coerceIn(-120.0, -6.0) / 20.0)
        val lead = sampleRate * LEAD_IN_MS / 1000
        val pulse = sampleRate * PULSE_MS / 1000
        val gap = sampleRate * GAP_MS / 1000
        val ramp = sampleRate * RAMP_MS / 1000
        val frames = lead + PULSES * pulse + (PULSES - 1) * gap + gap
        val out = FloatArray(frames * 2)
        for (p in 0 until PULSES) {
            val start = lead + p * (pulse + gap)
            for (i in 0 until pulse) {
                // Raised-cosine edges: no click, no spectral splatter into other bands.
                val env = when {
                    i < ramp -> 0.5 - 0.5 * cos(PI * i / ramp)
                    i >= pulse - ramp -> 0.5 - 0.5 * cos(PI * (pulse - 1 - i) / ramp)
                    else -> 1.0
                }
                val s = (amp * env * sin(2.0 * PI * freqHz * i / sampleRate)).toFloat()
                if (channel != RIGHT) out[(start + i) * 2] = s
                if (channel != LEFT) out[(start + i) * 2 + 1] = s
            }
        }
        return out
    }

    /** Plays one tone burst and returns when it has finished. */
    suspend fun play(freqHz: Double, levelDbfs: Double, channel: Int = BOTH) {
        val data = buildPulses(freqHz, levelDbfs, channel = channel)
        val track = withContext(Dispatchers.IO) {
            runCatching {
                AudioTrack.Builder()
                    .setAudioAttributes(
                        AudioAttributes.Builder()
                            .setUsage(AudioAttributes.USAGE_MEDIA)
                            .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC)
                            .build()
                    )
                    .setAudioFormat(
                        AudioFormat.Builder()
                            .setEncoding(AudioFormat.ENCODING_PCM_FLOAT)
                            .setSampleRate(SAMPLE_RATE)
                            .setChannelMask(AudioFormat.CHANNEL_OUT_STEREO)
                            .build()
                    )
                    .setTransferMode(AudioTrack.MODE_STATIC)
                    .setBufferSizeInBytes(data.size * 4)
                    .build()
                    .also { it.write(data, 0, data.size, AudioTrack.WRITE_BLOCKING) }
            }.getOrNull()
        } ?: return
        try {
            track.play()
            delay(data.size / 2 * 1000L / SAMPLE_RATE + 60L)
        } finally {
            quietly { track.stop() }
            track.release()
        }
    }
}
