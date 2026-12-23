package pl.radiodrive.app.audio

import androidx.annotation.OptIn
import androidx.media3.common.C
import androidx.media3.common.audio.AudioProcessor
import androidx.media3.common.audio.AudioProcessor.AudioFormat
import androidx.media3.common.audio.BaseAudioProcessor
import androidx.media3.common.util.UnstableApi
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.roundToInt

/**
 * Media3 ExoPlayer BaseAudioProcessor hosting [SonoraAudiophileDspCore].
 * Built on [BaseAudioProcessor] for rock-solid format-transition lifecycle across
 * stereo Hi-Res FLAC (24-bit / 192 kHz) <-> mono low-rate Audiobooks (22.05 kHz MP3/M4B).
 */
@OptIn(UnstableApi::class)
class SonoraAudiophileProcessor : BaseAudioProcessor() {

    val dspCore = SonoraAudiophileDspCore()
    private var workArray = DoubleArray(4096)

    /** Same as at the silence skipping before it: speed changes keep the rate. */
    @Volatile
    var inputSampleRateHz = 0
        private set

    fun updateConfig(config: AudiophileDspConfig) {
        dspCore.updateConfig(config)
    }

    override fun onConfigure(inputAudioFormat: AudioFormat): AudioFormat {
        inputSampleRateHz = inputAudioFormat.sampleRate
        val supported = inputAudioFormat.encoding == C.ENCODING_PCM_16BIT ||
            inputAudioFormat.encoding == C.ENCODING_PCM_24BIT ||
            inputAudioFormat.encoding == C.ENCODING_PCM_32BIT ||
            inputAudioFormat.encoding == C.ENCODING_PCM_FLOAT
        if (!supported || inputAudioFormat.channelCount !in 1..2 || inputAudioFormat.sampleRate <= 0) {
            return AudioFormat.NOT_SET
        }
        val outEncoding = SonoraAudiophileDspCore.selectOutputEncoding(
            sampleRateHz = inputAudioFormat.sampleRate,
            channelCount = inputAudioFormat.channelCount,
            inputEncoding = inputAudioFormat.encoding
        )
        return AudioFormat(inputAudioFormat.sampleRate, inputAudioFormat.channelCount, outEncoding)
    }

    override fun onFlush(streamMetadata: AudioProcessor.StreamMetadata) {
        if (inputAudioFormat.sampleRate > 0) {
            dspCore.configureSampleRate(inputAudioFormat.sampleRate)
        } else {
            dspCore.resetStates()
        }
    }

    override fun onReset() {
        dspCore.resetStates()
    }

    override fun queueInput(inputBuffer: ByteBuffer) {
        val remaining = inputBuffer.remaining()
        if (remaining <= 0) return

        val channels = inputAudioFormat.channelCount
        val inEnc = inputAudioFormat.encoding
        val outEnc = outputAudioFormat.encoding
        if (channels !in 1..2) return

        val inBytesPerSample = when (inEnc) {
            C.ENCODING_PCM_16BIT -> 2
            C.ENCODING_PCM_24BIT -> 3
            C.ENCODING_PCM_32BIT, C.ENCODING_PCM_FLOAT -> 4
            else -> return
        }
        val bytesPerFrame = inBytesPerSample * channels
        val frameCount = remaining / bytesPerFrame
        if (frameCount <= 0) return

        val sampleCount = frameCount * channels

        // Fast zero-modification copy when Bit-Perfect Direct & matching encoding
        if (dspCore.getConfig().bitPerfectDirect && inEnc == outEnc) {
            val outBytes = frameCount * bytesPerFrame
            val outBuf = replaceOutputBuffer(outBytes)
            val slice = inputBuffer.slice().order(ByteOrder.nativeOrder())
            slice.limit(outBytes)
            outBuf.put(slice)

            // Read-only tap for Live Spectrum & Mastering/Fake-FLAC Auditor without altering a single output bit!
            if (dspCore.onSpectrumFrame != null || dspCore.onMasteringTelemetry != null) {
                val tap = inputBuffer.slice().order(ByteOrder.nativeOrder())
                tap.limit(outBytes)
                if (workArray.size < sampleCount) workArray = DoubleArray(sampleCount)
                when (inEnc) {
                    C.ENCODING_PCM_16BIT -> for (i in 0 until sampleCount) workArray[i] = tap.short.toDouble() / 32768.0
                    C.ENCODING_PCM_FLOAT -> for (i in 0 until sampleCount) workArray[i] = tap.float.toDouble()
                    else -> {}
                }
                if (channels == 2) dspCore.processStereoFrames(workArray, frameCount)
                else dspCore.processMonoFrames(workArray, frameCount)
            }

            inputBuffer.position(inputBuffer.position() + outBytes)
            outBuf.flip()
            return
        }

        if (workArray.size < sampleCount) {
            workArray = DoubleArray(sampleCount)
        }

        // Decode input PCM -> 64-bit Double [-1.0 .. 1.0]
        when (inEnc) {
            C.ENCODING_PCM_16BIT -> {
                for (i in 0 until sampleCount) {
                    workArray[i] = inputBuffer.short.toDouble() / 32768.0
                }
            }
            C.ENCODING_PCM_24BIT -> {
                for (i in 0 until sampleCount) {
                    val b0 = inputBuffer.get().toInt() and 0xFF
                    val b1 = inputBuffer.get().toInt() and 0xFF
                    val b2 = inputBuffer.get().toInt()
                    val sample24 = (b2 shl 16) or (b1 shl 8) or b0
                    workArray[i] = sample24.toDouble() / 8388608.0
                }
            }
            C.ENCODING_PCM_32BIT -> {
                for (i in 0 until sampleCount) {
                    workArray[i] = inputBuffer.int.toDouble() / 2147483648.0
                }
            }
            C.ENCODING_PCM_FLOAT -> {
                for (i in 0 until sampleCount) {
                    workArray[i] = inputBuffer.float.toDouble()
                }
            }
            // Other encodings are rejected in onConfigure(); never decode garbage, output silence.
            else -> workArray.fill(0.0, 0, sampleCount)
        }

        // Process internally in 64-bit Double precision (no-op if bitPerfectDirect)
        if (channels == 2) {
            dspCore.processStereoFrames(workArray, frameCount)
        } else {
            dspCore.processMonoFrames(workArray, frameCount)
        }

        // Emit output PCM (32-bit Float for stereo CD/Hi-Res FLAC, 16-bit PCM for mono/low-rate audiobooks)
        if (outEnc == C.ENCODING_PCM_FLOAT) {
            val outBuf = replaceOutputBuffer(sampleCount * 4)
            for (i in 0 until sampleCount) {
                outBuf.putFloat(workArray[i].toFloat())
            }
            outBuf.flip()
        } else {
            val outBuf = replaceOutputBuffer(sampleCount * 2)
            for (i in 0 until sampleCount) {
                val pcm16 = (workArray[i] * 32767.0).roundToInt().coerceIn(-32768, 32767).toShort()
                outBuf.putShort(pcm16)
            }
            outBuf.flip()
        }
    }
}
