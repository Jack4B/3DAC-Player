package pl.radiodrive.app.audio.youtube

import androidx.media3.common.Timeline
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.DefaultLoadControl
import androidx.media3.exoplayer.LoadControl
import androidx.media3.exoplayer.analytics.PlayerId
import androidx.media3.exoplayer.source.MediaSource
import androidx.media3.exoplayer.source.TrackGroupArray
import androidx.media3.exoplayer.trackselection.ExoTrackSelection
import androidx.media3.exoplayer.upstream.Allocator

/**
 * The local player's buffering rules, with their own thresholds while a YouTube episode plays.
 *
 * A YouTube stream arrives in real time (it is the sound of YouTube's own player), so ExoPlayer's
 * buffer only holds what piled up while it waited: after a gap on YouTube's side (an advert
 * loading, a moment without network) a 3-second cushion runs out at the next gap, and playback
 * stops again and again. After such a stall the player waits for [youTubeAfterRebufferMs], so
 * the cushion it plays on is big enough for the next one. Files keep starting at once.
 */
@UnstableApi
class YouTubeAwareLoadControl(
    private val base: DefaultLoadControl,
    private val youTubeActive: () -> Boolean,
    private val youTubeStartMs: Long = 2_000L,
    private val youTubeAfterRebufferMs: Long = 6_000L
) : LoadControl {

    override fun shouldStartPlayback(parameters: LoadControl.Parameters): Boolean {
        if (!youTubeActive()) return base.shouldStartPlayback(parameters)
        return shouldStartYouTube(parameters.bufferedDurationUs, parameters.playbackSpeed, parameters.rebuffering)
    }

    /** Pure rule, for the unit test. */
    fun shouldStartYouTube(bufferedUs: Long, speed: Float, rebuffering: Boolean): Boolean {
        val needMs = if (rebuffering) youTubeAfterRebufferMs else youTubeStartMs
        val bufferedMs = bufferedUs / 1000 / speed.coerceAtLeast(0.1f)
        return bufferedMs >= needMs
    }

    override fun shouldContinueLoading(parameters: LoadControl.Parameters): Boolean = base.shouldContinueLoading(parameters)
    override fun onPrepared(playerId: PlayerId) = base.onPrepared(playerId)
    override fun onTracksSelected(
        parameters: LoadControl.Parameters,
        trackGroups: TrackGroupArray,
        trackSelections: Array<out ExoTrackSelection?>
    ) = base.onTracksSelected(parameters, trackGroups, trackSelections)
    override fun onStopped(playerId: PlayerId) = base.onStopped(playerId)
    override fun onReleased(playerId: PlayerId) = base.onReleased(playerId)
    override fun getAllocator(playerId: PlayerId): Allocator = base.getAllocator(playerId)
    override fun getBackBufferDurationUs(playerId: PlayerId): Long = base.getBackBufferDurationUs(playerId)
    override fun retainBackBufferFromKeyframe(playerId: PlayerId): Boolean = base.retainBackBufferFromKeyframe(playerId)
    override fun shouldContinuePreloading(
        playerId: PlayerId,
        timeline: Timeline,
        mediaPeriodId: MediaSource.MediaPeriodId,
        bufferedDurationUs: Long
    ): Boolean = base.shouldContinuePreloading(playerId, timeline, mediaPeriodId, bufferedDurationUs)
}
