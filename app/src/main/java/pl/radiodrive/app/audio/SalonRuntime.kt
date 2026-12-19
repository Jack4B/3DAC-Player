package pl.radiodrive.app.audio

import android.Manifest
import android.annotation.SuppressLint
import android.content.Context
import android.content.pm.PackageManager
import android.media.AudioFormat
import android.media.AudioManager
import android.media.AudioRecord
import android.media.MediaRecorder
import androidx.core.content.ContextCompat
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlin.math.log10
import kotlin.math.sqrt
import pl.radiodrive.app.util.quietly

/** Process-wide live state of Salon mode, shared by the listener service, the player and the UI. */
object SalonRuntime {
    private val _dryerDetected = MutableStateFlow(false)
    /** The phone's microphone hears the dryer (automatic mode). */
    val dryerDetected: StateFlow<Boolean> = _dryerDetected.asStateFlow()

    private val _micLevelDb = MutableStateFlow<Double?>(null)
    /** Last microphone level (dBFS, ~4 readings per second) while the microphone is open. */
    val micLevelDb: StateFlow<Double?> = _micLevelDb.asStateFlow()

    private val _listening = MutableStateFlow(false)
    /** The automatic-detection listener service is running. */
    val listening: StateFlow<Boolean> = _listening.asStateFlow()

    internal fun setDryerDetected(value: Boolean) { _dryerDetected.value = value }
    internal fun setMicLevel(value: Double?) { _micLevelDb.value = value }
    internal fun setListening(value: Boolean) { _listening.value = value }
}

/**
 * Shared microphone for Salon mode: the listener service and the calibration wizard can both ask
 * for levels, but only one [AudioRecord] is ever open. Levels go to [SalonRuntime.micLevelDb].
 */
object SalonMic {
    private val holders = mutableSetOf<String>()
    private var meter: MicLevelMeter? = null

    fun hasPermission(context: Context): Boolean =
        ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED

    /** Opens the microphone for [holder]; false when there is no permission or it cannot be opened. */
    @Synchronized
    fun acquire(context: Context, holder: String): Boolean {
        if (!hasPermission(context)) return false
        if (meter == null) {
            val m = MicLevelMeter(MicLevelMeter.preferredSource(context))
            if (!m.start { SalonRuntime.setMicLevel(it) }) return false
            meter = m
        }
        holders += holder
        return true
    }

    @Synchronized
    fun release(holder: String) {
        holders -= holder
        if (holders.isEmpty()) {
            meter?.stop()
            meter = null
            SalonRuntime.setMicLevel(null)
        }
    }
}

/** Reads the phone microphone on a background thread and reports its RMS level every 250 ms. */
class MicLevelMeter(private val audioSource: Int) {
    @Volatile
    private var running = false
    private var thread: Thread? = null

    @SuppressLint("MissingPermission") // checked by SalonMic.acquire
    fun start(onLevel: (Double) -> Unit): Boolean {
        val minBuf = AudioRecord.getMinBufferSize(SAMPLE_RATE, AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT)
        if (minBuf <= 0) return false
        val record = try {
            AudioRecord(audioSource, SAMPLE_RATE, AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT, maxOf(minBuf, BLOCK * 4))
        } catch (_: Exception) {
            return false
        }
        if (record.state != AudioRecord.STATE_INITIALIZED) {
            record.release()
            return false
        }
        try {
            record.startRecording()
        } catch (_: Exception) {
            record.release()
            return false
        }
        running = true
        thread = Thread({
            val buf = ShortArray(BLOCK)
            try {
                while (running) {
                    var filled = 0
                    while (running && filled < BLOCK) {
                        val n = record.read(buf, filled, BLOCK - filled)
                        if (n <= 0) break
                        filled += n
                    }
                    if (!running || filled < BLOCK) break
                    onLevel(rmsDbfs(buf, filled))
                }
            } finally {
                quietly { record.stop() }
                record.release()
            }
        }, "SalonMic").apply { isDaemon = true; start() }
        return true
    }

    fun stop() {
        running = false
        thread = null
    }

    companion object {
        /** Raw microphone (no noise suppression or AGC, which would hide the dryer) where available. */
        fun preferredSource(context: Context): Int {
            val am = context.getSystemService(AudioManager::class.java)
            val unprocessed = am?.getProperty(AudioManager.PROPERTY_SUPPORT_AUDIO_SOURCE_UNPROCESSED) == "true"
            return if (unprocessed) MediaRecorder.AudioSource.UNPROCESSED else MediaRecorder.AudioSource.VOICE_RECOGNITION
        }

        const val SAMPLE_RATE = 16_000
        const val BLOCK = SAMPLE_RATE / 4

        fun rmsDbfs(samples: ShortArray, count: Int): Double {
            if (count <= 0) return -120.0
            var sum = 0.0
            for (i in 0 until count) {
                val s = samples[i] / 32768.0
                sum += s * s
            }
            val rms = sqrt(sum / count)
            return if (rms < 1e-6) -120.0 else 20.0 * log10(rms)
        }
    }
}
