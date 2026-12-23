package pl.radiodrive.app.audio

import androidx.annotation.OptIn
import androidx.media3.common.PlaybackParameters
import androidx.media3.common.audio.AudioProcessor
import androidx.media3.common.audio.AudioProcessorChain
import androidx.media3.common.audio.SonicAudioProcessor
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.audio.SilenceSkippingAudioProcessor

/**
 * Custom Media3 AudioProcessorChain that places [SilenceSkippingAudioProcessor] and
 * [SonicAudioProcessor] BEFORE [SonoraAudiophileProcessor]:
 *  - Audiobooks with speed (0.6x..2.5x) and Skip Silence receive native PCM_16BIT directly from
 *    the decoder (zero UnhandledAudioFormatException!), then flow into our 64-bit DSP.
 *  - Hi-Res 24-bit FLAC music (speed = 1.0x, skipSilence = false) automatically bypasses both
 *    upstream processors with zero copy and feeds native PCM_24BIT/FLOAT straight into 64-bit DSP!
 */
@OptIn(UnstableApi::class)
class AudiophileAudioProcessorChain(
    private val audiophileProcessor: SonoraAudiophileProcessor,
    /** 16-bit analysers that must see the decoder output first (e.g. the radio ad detector). */
    leadingProcessors: List<AudioProcessor> = emptyList(),
    /** Adds up the silence left out, for "Zaoszczędzono". */
    private val silenceMeter: SkippedSilenceMeter? = null
) : AudioProcessorChain {

    private val silenceSkipping = SilenceSkippingAudioProcessor()
    private val sonic = SonicAudioProcessor()
    // The DSP may output float, so it must stay last: silence skipping and Sonic only take 16-bit PCM.
    private val allProcessors: Array<AudioProcessor> =
        (leadingProcessors + listOf(silenceSkipping, sonic, audiophileProcessor)).toTypedArray()

    override fun getAudioProcessors(): Array<AudioProcessor> = allProcessors

    override fun applyPlaybackParameters(playbackParameters: PlaybackParameters): PlaybackParameters {
        sonic.setSpeed(playbackParameters.speed)
        sonic.setPitch(playbackParameters.pitch)
        return playbackParameters
    }

    override fun applySkipSilenceEnabled(skipSilenceEnabled: Boolean): Boolean {
        silenceSkipping.setEnabled(skipSilenceEnabled)
        return skipSilenceEnabled
    }

    override fun getMediaDuration(playoutDuration: Long): Long =
        sonic.getMediaDuration(playoutDuration)

    /** Asked for on the playback thread with every position, so the meter keeps up. */
    override fun getSkippedOutputFrameCount(): Long =
        silenceSkipping.skippedFrames.also { silenceMeter?.update(it, audiophileProcessor.inputSampleRateHz) }
}
