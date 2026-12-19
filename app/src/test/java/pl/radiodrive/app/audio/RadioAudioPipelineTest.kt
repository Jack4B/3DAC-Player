package pl.radiodrive.app.audio

import androidx.media3.common.C
import androidx.media3.common.audio.AudioProcessingPipeline
import androidx.media3.common.audio.AudioProcessor
import com.google.common.collect.ImmutableList
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Test

/**
 * The radio sink runs [AcousticAdAnalyzerProcessor] + [SonoraAudiophileProcessor]. Phones decode
 * AAC to float, but a 16-bit stream earlier in the same process left the analyzer "active" with a
 * NOT_SET output, and Media3 then refused every following stream (no station would start).
 */
class RadioAudioPipelineTest {
    private val pcm16 = AudioProcessor.AudioFormat(48_000, 2, C.ENCODING_PCM_16BIT)
    private val float = AudioProcessor.AudioFormat(44_100, 2, C.ENCODING_PCM_FLOAT)

    private fun pipeline(acoustic: AcousticAdAnalyzerProcessor) =
        AudioProcessingPipeline(ImmutableList.of<AudioProcessor>(acoustic, SonoraAudiophileProcessor()))

    @Test
    fun floatStreamAfterPcm16StreamConfigures() {
        val acoustic = AcousticAdAnalyzerProcessor({ true }, {})
        val pipeline = pipeline(acoustic)
        pipeline.configure(pcm16)
        pipeline.flush(AudioProcessor.StreamMetadata.DEFAULT)
        val out = pipeline.configure(float)
        pipeline.flush(AudioProcessor.StreamMetadata.DEFAULT)
        assertFalse(acoustic.isActive)
        assertEquals(44_100, out.sampleRate)
    }

    @Test
    fun pcm16StreamAfterFloatStreamConfigures() {
        val acoustic = AcousticAdAnalyzerProcessor({ true }, {})
        val pipeline = pipeline(acoustic)
        pipeline.configure(float)
        pipeline.flush(AudioProcessor.StreamMetadata.DEFAULT)
        pipeline.configure(pcm16)
        pipeline.flush(AudioProcessor.StreamMetadata.DEFAULT)
        assert(acoustic.isActive)
    }

    @Test
    fun oldRadioChainRejectedPcm16Stereo() {
        // The 2.8.0 radio sink used setAudioProcessors(): Media3 appends silence skipping + Sonic
        // after our DSP, and they reject its float output (the error seen on the phone).
        val chain = androidx.media3.exoplayer.audio.DefaultAudioSink.DefaultAudioProcessorChain(
            AcousticAdAnalyzerProcessor({ true }, {}), SonoraAudiophileProcessor()
        )
        val pipeline = AudioProcessingPipeline(ImmutableList.copyOf(chain.audioProcessors))
        val r = runCatching { pipeline.configure(AudioProcessor.AudioFormat(44_100, 2, C.ENCODING_PCM_16BIT)) }
        assert(r.exceptionOrNull() is AudioProcessor.UnhandledAudioFormatException)
    }

    @Test
    fun radioChainAcceptsEvery16BitDecoderOutput() {
        val formats = listOf(
            AudioProcessor.AudioFormat(44_100, 2, C.ENCODING_PCM_16BIT),
            AudioProcessor.AudioFormat(48_000, 2, C.ENCODING_PCM_16BIT),
            AudioProcessor.AudioFormat(22_050, 2, C.ENCODING_PCM_16BIT),
            AudioProcessor.AudioFormat(22_050, 1, C.ENCODING_PCM_16BIT),
            AudioProcessor.AudioFormat(44_100, 2, C.ENCODING_PCM_16BIT)
        )
        // Float decoder output never reaches this chain: DefaultAudioSink sends high-resolution PCM
        // through its float path, and AudiophileHiResAudioSink intercepts it before that.
        val chain = AudiophileAudioProcessorChain(
            SonoraAudiophileProcessor(),
            listOf(AcousticAdAnalyzerProcessor({ true }, {}))
        )
        val pipeline = AudioProcessingPipeline(ImmutableList.copyOf(chain.audioProcessors))
        for (f in formats) {
            val out = pipeline.configure(f)
            pipeline.flush(AudioProcessor.StreamMetadata.DEFAULT)
            assertEquals(f.sampleRate, out.sampleRate)
            assertEquals(f.channelCount, out.channelCount)
        }
    }
}
