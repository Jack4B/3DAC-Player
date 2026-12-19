package pl.radiodrive.app.audio

import androidx.annotation.OptIn
import androidx.media3.common.C
import androidx.media3.common.audio.AudioProcessor
import androidx.media3.common.audio.AudioProcessor.AudioFormat
import androidx.media3.common.util.UnstableApi
import java.nio.ByteBuffer
import kotlin.math.abs
import kotlin.math.log10
import kotlin.math.sqrt

/**
 * Pure Kotlin acoustic frame feature classifier (unit-testable, zero Android dependencies).
 *
 * Based on proven open-source radio ad-detection techniques (adblockradio, Adetector, auditok):
 * Commercial ad blocks on music radio stations exhibit a distinct acoustic pattern:
 *  - High brickwalled loudness (RMS > -14 dBFS) with low dynamic crest factor (< 9.5 dB)
 *  - Repeated sharp spot-boundary micro-silences (120-800 ms drops below -38 dBFS) between
 *    15-30s voiceover spots, whereas music tracks maintain continuous harmonic energy.
 *  - Return to sustained continuous music energy (>= 12s without spot-cuts) signals ad-block end.
 */
class AcousticAdClassifier {

    private var inSilence = false
    private var silenceRunMs = 0L
    private var continuousMusicMs = 0L
    private var compressedSpeechFrames = 0
    private var totalWindowFrames = 0
    private val spotCutTimestampsMs = ArrayDeque<Long>()
    private var elapsedMs = 0L
    private var adActive = false

    fun reset() {
        inSilence = false
        silenceRunMs = 0L
        continuousMusicMs = 0L
        compressedSpeechFrames = 0
        totalWindowFrames = 0
        spotCutTimestampsMs.clear()
        elapsedMs = 0L
        adActive = false
    }

    /**
     * Feeds one ~100ms analysis window.
     * @return AdSignal.AD_START when commercial-break signature locks in,
     *         AdSignal.AD_END when sustained clean music resumes,
     *         AdSignal.NEUTRAL otherwise.
     */
    fun onWindowMetrics(
        windowMs: Long,
        rmsDb: Double,
        peakDb: Double,
        zeroCrossingRate: Double
    ): AdSignal {
        elapsedMs += windowMs
        val crestDb = (peakDb - rmsDb).coerceAtLeast(0.0)
        val isSilentFrame = rmsDb < -38.0

        if (isSilentFrame) {
            if (!inSilence) {
                inSilence = true
                silenceRunMs = windowMs
            } else {
                silenceRunMs += windowMs
            }
            continuousMusicMs = 0L
        } else {
            if (inSilence) {
                // Sharp spot-to-spot cut: 100ms..850ms silence dip between loud ads
                if (silenceRunMs in 100L..850L) {
                    spotCutTimestampsMs.addLast(elapsedMs)
                }
                inSilence = false
                silenceRunMs = 0L
            }

            // Prune cuts older than 35 seconds
            while (spotCutTimestampsMs.isNotEmpty() && elapsedMs - spotCutTimestampsMs.first() > 35_000L) {
                spotCutTimestampsMs.removeFirst()
            }

            // Heavily compressed ad voiceover profile: loud, low crest factor, elevated speech ZCR
            val isCompressedAdProfile = rmsDb > -16.0 && crestDb < 10.5 && zeroCrossingRate in 0.04..0.28
            totalWindowFrames++
            if (isCompressedAdProfile) compressedSpeechFrames++

            if (totalWindowFrames > 120) {
                // Decay window smoothly
                compressedSpeechFrames = (compressedSpeechFrames * 3) / 4
                totalWindowFrames = (totalWindowFrames * 3) / 4
            }

            val compressedRatio = if (totalWindowFrames > 0) {
                compressedSpeechFrames.toDouble() / totalWindowFrames.toDouble()
            } else 0.0

            if (!adActive) {
                // Trigger AD_START when >= 3 spot-boundary cuts occur within 35s alongside high compression
                if (spotCutTimestampsMs.size >= 3 && compressedRatio >= 0.35) {
                    adActive = true
                    continuousMusicMs = 0L
                    return AdSignal.AD_START
                }
            } else {
                // Look for sustained steady music (>= 12s with no spot cuts) to exit ad block
                if (rmsDb > -30.0) {
                    continuousMusicMs += windowMs
                }
                if (continuousMusicMs >= 12_000L && spotCutTimestampsMs.size <= 1) {
                    adActive = false
                    return AdSignal.AD_END
                }
            }
        }

        return AdSignal.NEUTRAL
    }

    companion object {
        fun computePcm16Metrics(
            samples: ShortArray,
            count: Int,
            channelCount: Int
        ): Triple<Double, Double, Double> {
            if (count <= 0) return Triple(-96.0, -96.0, 0.0)
            var sumSq = 0.0
            var peak = 0
            var zeroCrossings = 0
            var prevSign = 0
            val step = channelCount.coerceAtLeast(1)
            var monoCount = 0

            var i = 0
            while (i < count) {
                val s = samples[i].toInt()
                val absS = abs(s)
                if (absS > peak) peak = absS
                val norm = s / 32768.0
                sumSq += norm * norm
                val sign = if (s >= 0) 1 else -1
                if (prevSign != 0 && sign != prevSign) zeroCrossings++
                prevSign = sign
                monoCount++
                i += step
            }

            val rms = sqrt((sumSq / monoCount.coerceAtLeast(1)).coerceAtLeast(1e-12))
            val rmsDb = 20.0 * log10(rms)
            val peakDb = 20.0 * log10((peak / 32768.0).coerceAtLeast(1e-6))
            val zcr = zeroCrossings.toDouble() / monoCount.coerceAtLeast(1).toDouble()
            return Triple(rmsDb, peakDb, zcr)
        }
    }
}

/**
 * Pass-through ExoPlayer AudioProcessor that taps 16-bit PCM audio frames in real time
 * and feeds 100ms windows into AcousticAdClassifier without altering playback audio.
 */
@OptIn(UnstableApi::class)
class AcousticAdAnalyzerProcessor(
    private val isAnalysisEnabled: () -> Boolean,
    private val onAcousticSignal: (AdSignal) -> Unit
) : AudioProcessor {

    private val classifier = AcousticAdClassifier()
    private var inputFormat = AudioFormat.NOT_SET
    private var outputBuffer: ByteBuffer = AudioProcessor.EMPTY_BUFFER
    private var inputEnded = false

    private var windowBuffer = ShortArray(4800)
    private var windowPos = 0
    private var samplesPerWindow = 4410

    fun resetAnalyzer() {
        classifier.reset()
        windowPos = 0
    }

    override fun configure(inputAudioFormat: AudioFormat): AudioFormat {
        if (inputAudioFormat.encoding != C.ENCODING_PCM_16BIT) {
            // Must also report inactive: after a 16-bit stream, a float stream used to leave
            // isActive() == true with a NOT_SET output, which Media3's audio pipeline rejects
            // (IllegalStateException), so every following radio station failed to start.
            inputFormat = AudioFormat.NOT_SET
            return AudioFormat.NOT_SET
        }
        inputFormat = inputAudioFormat
        // 100ms window across all interleaved channels
        samplesPerWindow = ((inputAudioFormat.sampleRate * inputAudioFormat.channelCount) / 10)
            .coerceAtLeast(800)
        if (windowBuffer.size < samplesPerWindow) {
            windowBuffer = ShortArray(samplesPerWindow)
        }
        windowPos = 0
        classifier.reset()
        return inputAudioFormat
    }

    override fun isActive(): Boolean = inputFormat != AudioFormat.NOT_SET

    override fun queueInput(inputBuffer: ByteBuffer) {
        if (isAnalysisEnabled() && inputBuffer.hasRemaining()) {
            val dup = inputBuffer.duplicate().order(inputBuffer.order())
            while (dup.remaining() >= 2) {
                windowBuffer[windowPos++] = dup.short
                if (windowPos >= samplesPerWindow) {
                    val (rmsDb, peakDb, zcr) = AcousticAdClassifier.computePcm16Metrics(
                        windowBuffer,
                        windowPos,
                        inputFormat.channelCount
                    )
                    windowPos = 0
                    val signal = classifier.onWindowMetrics(100L, rmsDb, peakDb, zcr)
                    if (signal != AdSignal.NEUTRAL) {
                        onAcousticSignal(signal)
                    }
                }
            }
        }
        // Pass-through: expose original buffer directly with zero copy
        outputBuffer = inputBuffer
    }

    override fun queueEndOfStream() {
        inputEnded = true
    }

    override fun getOutput(): ByteBuffer {
        val out = outputBuffer
        outputBuffer = AudioProcessor.EMPTY_BUFFER
        return out
    }

    override fun isEnded(): Boolean = inputEnded && outputBuffer === AudioProcessor.EMPTY_BUFFER

    override fun flush(streamMetadata: AudioProcessor.StreamMetadata) {
        outputBuffer = AudioProcessor.EMPTY_BUFFER
        inputEnded = false
        windowPos = 0
    }

    override fun reset() {
        flush(AudioProcessor.StreamMetadata.DEFAULT)
        inputFormat = AudioFormat.NOT_SET
        classifier.reset()
    }
}
