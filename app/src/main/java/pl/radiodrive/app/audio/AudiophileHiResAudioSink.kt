package pl.radiodrive.app.audio

import androidx.annotation.OptIn
import androidx.media3.common.C
import androidx.media3.common.MimeTypes
import androidx.media3.common.util.UnstableApi
import androidx.media3.common.util.Util
import androidx.media3.exoplayer.audio.AudioSink
import androidx.media3.exoplayer.audio.ForwardingAudioSink
import java.nio.ByteBuffer
import java.nio.ByteOrder

/**
 * Crucial Hi-Res FLAC ForwardingAudioSink solving Media3 DefaultAudioSink's built-in bypass:
 *
 * In Media3 1.6+, when `enableFloatOutput = true` AND the FLAC decoder (`c2.android.flac.decoder`)
 * outputs high-resolution PCM (`PCM_FLOAT`, `PCM_24BIT`, `PCM_32BIT`), `DefaultAudioSink.configure()`
 * takes its `shouldUseFloatOutput` branch and SKIPS `audioProcessorChain` entirely!
 *
 * [AudiophileHiResAudioSink] intercepts those high-resolution PCM streams BEFORE `DefaultAudioSink`:
 *  - Decodes raw 24-bit / 32-bit / Float PCM directly to 64-bit Double (ZERO 16-bit truncation!)
 *  - Runs [SonoraAudiophileDspCore] (64-bit EQ, GPS Road-Noise DSP, Tube, 3D, Crossfeed,
 *    Live 16-band FFT Spectrum, Studio Mastering HUD & Fake-FLAC Spectral Auditor!)
 *  - Emits 32-bit Float PCM straight into `DefaultAudioSink(enableFloatOutput = true)` -> `AudioTrack(PCM_FLOAT)`.
 *  - Standard 16-bit PCM streams (MP3, AAC, Audiobooks with speed/skip-silence) pass through untouched
 *    to `AudiophileAudioProcessorChain` inside `DefaultAudioSink`.
 */
@OptIn(UnstableApi::class)
class AudiophileHiResAudioSink(
    delegate: AudioSink,
    private val audiophileProcessor: SonoraAudiophileProcessor
) : ForwardingAudioSink(delegate) {

    private var activeHiResIntercept = false
    private var interceptEncoding = C.ENCODING_INVALID
    private var interceptChannels = 0
    private var workArray = DoubleArray(4096)
    private var floatOutBuffer: ByteBuffer = ByteBuffer.allocateDirect(0).order(ByteOrder.nativeOrder())

    // Backpressure state: if delegate.handleBuffer returns false, we MUST retry the EXACT same
    // already-processed float buffer without running DSP a second time!
    private var pendingFloatBuffer: ByteBuffer? = null
    private var pendingConsumedSourceBytes: Int = 0

    override fun configure(config: AudioSink.AudioSinkConfig) {
        val inputFormat = config.format
        pendingFloatBuffer = null
        pendingConsumedSourceBytes = 0

        val isHiResPcm = inputFormat.sampleMimeType == MimeTypes.AUDIO_RAW &&
            Util.isEncodingHighResolutionPcm(inputFormat.pcmEncoding) &&
            inputFormat.channelCount in 1..2 &&
            inputFormat.sampleRate > 0 &&
            HiResPcmDecoder.bytesPerSample(inputFormat.pcmEncoding) > 0

        if (isHiResPcm) {
            activeHiResIntercept = true
            interceptEncoding = inputFormat.pcmEncoding
            interceptChannels = inputFormat.channelCount
            audiophileProcessor.dspCore.configureSampleRate(inputFormat.sampleRate)
            val floatFormat = inputFormat.buildUpon()
                .setPcmEncoding(C.ENCODING_PCM_FLOAT)
                .build()
            // Same stream context, but the sink now receives float PCM at the default buffer size.
            val floatConfig = AudioSink.AudioSinkConfig.Builder(floatFormat)
                .setOutputChannelMapping(config.outputChannelMapping)
                .setTimeline(config.timeline)
                .setMediaPeriodId(config.mediaPeriodId)
                .build()
            super.configure(floatConfig)
        } else {
            activeHiResIntercept = false
            interceptEncoding = C.ENCODING_INVALID
            interceptChannels = 0
            super.configure(config)
        }
    }

    override fun handleBuffer(
        buffer: ByteBuffer,
        presentationTimeUs: Long,
        encodedAccessUnitCount: Int
    ): Boolean {
        if (!activeHiResIntercept) {
            return super.handleBuffer(buffer, presentationTimeUs, encodedAccessUnitCount)
        }

        val existingPending = pendingFloatBuffer
        if (existingPending != null) {
            val handled = super.handleBuffer(existingPending, presentationTimeUs, encodedAccessUnitCount)
            if (handled) {
                buffer.position((buffer.position() + pendingConsumedSourceBytes).coerceAtMost(buffer.limit()))
                pendingFloatBuffer = null
                pendingConsumedSourceBytes = 0
            }
            return handled
        }

        val remaining = buffer.remaining()
        if (remaining <= 0) return true

        val bytesPerSample = HiResPcmDecoder.bytesPerSample(interceptEncoding)
        val channels = interceptChannels
        val bytesPerFrame = bytesPerSample * channels
        if (bytesPerFrame <= 0) {
            return super.handleBuffer(buffer, presentationTimeUs, encodedAccessUnitCount)
        }

        val frameCount = remaining / bytesPerFrame
        if (frameCount <= 0) return true

        val consumedBytes = frameCount * bytesPerFrame
        val sampleCount = frameCount * channels
        val outBytes = sampleCount * 4

        if (floatOutBuffer.capacity() < outBytes) {
            floatOutBuffer = ByteBuffer.allocateDirect(outBytes).order(ByteOrder.nativeOrder())
        } else {
            floatOutBuffer.clear()
        }

        val dup = buffer.duplicate().order(ByteOrder.nativeOrder())
        dup.limit(buffer.position() + consumedBytes)

        // Pure Bit-Perfect Direct pass-through when already PCM_FLOAT: emit untouched bytes + read-only tap!
        if (audiophileProcessor.dspCore.getConfig().bitPerfectDirect && interceptEncoding == C.ENCODING_PCM_FLOAT) {
            floatOutBuffer.put(dup)
            floatOutBuffer.flip()

            if (audiophileProcessor.dspCore.onSpectrumFrame != null ||
                audiophileProcessor.dspCore.onMasteringTelemetry != null
            ) {
                if (workArray.size < sampleCount) workArray = DoubleArray(sampleCount)
                val tap = buffer.duplicate().order(ByteOrder.nativeOrder())
                tap.limit(buffer.position() + consumedBytes)
                HiResPcmDecoder.decodeToDouble(tap, C.ENCODING_PCM_FLOAT, sampleCount, workArray)
                if (channels == 2) audiophileProcessor.dspCore.processStereoFrames(workArray, frameCount)
                else audiophileProcessor.dspCore.processMonoFrames(workArray, frameCount)
            }
        } else {
            if (workArray.size < sampleCount) workArray = DoubleArray(sampleCount)
            HiResPcmDecoder.decodeToDouble(dup, interceptEncoding, sampleCount, workArray)
            if (channels == 2) {
                audiophileProcessor.dspCore.processStereoFrames(workArray, frameCount)
            } else {
                audiophileProcessor.dspCore.processMonoFrames(workArray, frameCount)
            }
            for (i in 0 until sampleCount) {
                floatOutBuffer.putFloat(workArray[i].toFloat())
            }
            floatOutBuffer.flip()
        }

        val handled = super.handleBuffer(floatOutBuffer, presentationTimeUs, encodedAccessUnitCount)
        if (handled) {
            buffer.position(buffer.position() + consumedBytes)
        } else {
            pendingFloatBuffer = floatOutBuffer
            pendingConsumedSourceBytes = consumedBytes
        }
        return handled
    }

    override fun flush() {
        pendingFloatBuffer = null
        pendingConsumedSourceBytes = 0
        if (activeHiResIntercept) {
            audiophileProcessor.dspCore.resetStates()
        }
        super.flush()
    }

    override fun reset() {
        pendingFloatBuffer = null
        pendingConsumedSourceBytes = 0
        activeHiResIntercept = false
        audiophileProcessor.dspCore.resetStates()
        super.reset()
    }
}
