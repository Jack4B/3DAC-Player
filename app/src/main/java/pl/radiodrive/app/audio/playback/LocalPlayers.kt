package pl.radiodrive.app.audio.playback

import android.content.Context
import android.os.SystemClock
import androidx.annotation.OptIn
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.DefaultDataSource
import androidx.media3.exoplayer.DefaultLoadControl
import androidx.media3.exoplayer.DefaultRenderersFactory
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.analytics.AnalyticsListener
import androidx.media3.exoplayer.audio.AudioSink
import androidx.media3.exoplayer.audio.DefaultAudioSink
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import androidx.media3.extractor.DefaultExtractorsFactory
import pl.radiodrive.app.audio.AudiophileAudioProcessorChain
import pl.radiodrive.app.audio.AudiophileHiResAudioSink
import pl.radiodrive.app.audio.SkippedSilenceMeter
import pl.radiodrive.app.audio.SonoraAudiophileProcessor
import pl.radiodrive.app.audio.youtube.SchemeRoutingDataSource
import pl.radiodrive.app.audio.youtube.YouTubeAwareLoadControl
import pl.radiodrive.app.util.AppLog

/** Builds the players of the service, with the app's own sound path in each. */
@OptIn(UnstableApi::class)
internal object LocalPlayers {

    val audioAttributes: AudioAttributes = AudioAttributes.Builder()
        .setUsage(C.USAGE_MEDIA)
        .setContentType(C.AUDIO_CONTENT_TYPE_MUSIC)
        .build()

    /** Music, episodes and audiobooks. */
    fun main(context: Context, processor: SonoraAudiophileProcessor, silenceMeter: SkippedSilenceMeter, youTubeBuffering: () -> Boolean): ExoPlayer {
        // Flagship Hi-Res FLAC + Audiobook RenderersFactory:
        // - AudiophileHiResAudioSink intercepts 24-bit/32-bit/Float FLAC directly (bypassing Media3's
        //   DefaultAudioSink audioProcessorChain skip!) so 64-bit DSP + Live FLAC Auditor ALWAYS run
        //   with ZERO 16-bit truncation!
        // - AudiophileAudioProcessorChain handles 16-bit PCM (MP3/AAC/16-bit FLAC/Audiobooks with speed & skip-silence).
        val localAudiophileRenderersFactory = object : DefaultRenderersFactory(context) {
            override fun buildAudioSink(
                context: Context,
                enableFloatOutput: Boolean,
                enableAudioTrackPlaybackParams: Boolean
            ): AudioSink {
                val delegate = DefaultAudioSink.Builder(context)
                    .setEnableFloatOutput(true)
                    .setEnableAudioOutputPlaybackParameters(false)
                    .setAudioProcessorChain(AudiophileAudioProcessorChain(processor, silenceMeter = silenceMeter))
                    .build()
                return AudiophileHiResAudioSink(delegate, processor)
            }
        }.setExtensionRendererMode(DefaultRenderersFactory.EXTENSION_RENDERER_MODE_PREFER)

        // Files start at once; YouTube episodes get their own start / after-stall thresholds.
        val hiResLocalLoadControl = YouTubeAwareLoadControl(
            DefaultLoadControl.Builder()
                .setBufferDurationsMs(20_000, 60_000, 1_000, 2_500)
                .setPrioritizeTimeOverSizeThresholds(false)
                .build(),
            youTubeActive = { youTubeBuffering() }
        )

        // ytaudio:// (YouTube channels) is the PCM of YouTube's own player, piped in as WAV;
        // everything else goes through the usual file / content / http sources.
        val localSourceFactory = DefaultMediaSourceFactory(
            SchemeRoutingDataSource.Factory(DefaultDataSource.Factory(context)),
            // files without a seek table (raw AAC, some MP3) can still be moved in, and divided into parts
            DefaultExtractorsFactory().setConstantBitrateSeekingEnabled(true)
        )
        return ExoPlayer.Builder(context, localAudiophileRenderersFactory)
            .setMediaSourceFactory(localSourceFactory)
            .setLoadControl(hiResLocalLoadControl)
            .setAudioAttributes(audioAttributes, true)
            .setHandleAudioBecomingNoisy(true)
            .setWakeMode(C.WAKE_MODE_LOCAL)
            .build()
    }

    /** Notes each time the sound card runs dry. */
    fun underrunLog(youTube: () -> Boolean): AnalyticsListener {
        return object : AnalyticsListener {
            private var lastLogMs = 0L
            private var count = 0

            override fun onAudioUnderrun(
                eventTime: AnalyticsListener.EventTime,
                bufferSize: Int,
                bufferSizeMs: Long,
                elapsedSinceLastFeedMs: Long
            ) {
                // The sound card ran dry (heard as a crackle): note it for "Zgłoś problem".
                count++
                val now = SystemClock.elapsedRealtime()
                if (now - lastLogMs < 10_000L) return
                lastLogMs = now
                val what = if (youTube()) "YouTube" else "lokalne"
                AppLog.w("Player", "przerwa w wyjściu audio ($what): $count×, bufor $bufferSizeMs ms, ${elapsedSinceLastFeedMs} ms bez danych")
                count = 0
            }
        }
    }

    fun crossfadeTail(context: Context, processor: SonoraAudiophileProcessor): ExoPlayer {
        // Second local player for true crossfades: same DSP, no audio focus of its own.
        val crossfadeRenderersFactory = object : DefaultRenderersFactory(context) {
            override fun buildAudioSink(
                context: Context,
                enableFloatOutput: Boolean,
                enableAudioTrackPlaybackParams: Boolean
            ): AudioSink {
                val delegate = DefaultAudioSink.Builder(context)
                    .setEnableFloatOutput(true)
                    .setEnableAudioOutputPlaybackParameters(false)
                    .setAudioProcessorChain(AudiophileAudioProcessorChain(processor))
                    .build()
                return AudiophileHiResAudioSink(delegate, processor)
            }
        }.setExtensionRendererMode(DefaultRenderersFactory.EXTENSION_RENDERER_MODE_PREFER)
        return ExoPlayer.Builder(context, crossfadeRenderersFactory)
            .setAudioAttributes(audioAttributes, false)
            .setHandleAudioBecomingNoisy(false)
            .setWakeMode(C.WAKE_MODE_LOCAL)
            .build()
    }
}
