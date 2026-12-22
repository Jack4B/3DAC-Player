package pl.radiodrive.app.audio

import android.os.Handler
import android.os.SystemClock
import androidx.media3.common.C
import androidx.media3.common.Player
import androidx.media3.exoplayer.ExoPlayer
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin
import pl.radiodrive.app.util.quietly

/** When to get the second player ready and when to start the overlap. Pure, unit-tested. */
object CrossfadePlanner {
    enum class Step { IDLE, PREPARE, START }

    /** The tail player is buffered this long before the overlap starts. */
    const val PREPARE_AHEAD_MS = 6_000L
    /** START is reported slightly early so the exact moment can be scheduled on the handler. */
    const val START_LEAD_MS = 400L

    fun step(positionMs: Long, durationMs: Long, fadeMs: Long, eligible: Boolean): Step {
        if (!eligible || fadeMs <= 0L || durationMs <= 0L) return Step.IDLE
        // Short tracks keep the simple fade: an overlap longer than a third of the song sounds messy.
        if (durationMs < fadeMs * 3 + 5_000L) return Step.IDLE
        val remaining = durationMs - positionMs
        return when {
            remaining <= 0L -> Step.IDLE
            remaining <= fadeMs + START_LEAD_MS -> Step.START
            remaining <= fadeMs + PREPARE_AHEAD_MS -> Step.PREPARE
            else -> Step.IDLE
        }
    }

    /** Equal-power curves: (outgoing, incoming) volumes at progress [t] in 0..1, constant loudness. */
    fun gains(t: Float): Pair<Float, Float> {
        val x = t.coerceIn(0f, 1f) * (PI / 2).toFloat()
        return cos(x) to sin(x)
    }
}

/**
 * True crossfade with two players. The main player always owns the queue, the session and the
 * notification; the tail player only replays the last seconds of the outgoing track while the main
 * player has already moved on and fades in. Any user seek, skip or pause cancels the overlap.
 */
class TrueCrossfadeController(
    private val main: ExoPlayer,
    private val tail: ExoPlayer,
    private val handler: Handler,
    private val mainProcessor: SonoraAudiophileProcessor,
    private val tailProcessor: SonoraAudiophileProcessor
) {
    var isFading: Boolean = false
        private set

    private var preparedForIndex = NONE
    /** The track for which the overlap was given up (not buffered in time / jumped past it). */
    private var skippedIndex = NONE
    private var targetMs = 0L
    private var startScheduled = false
    private var ownSeekPending = false
    private var fadeStartedAt = 0L
    private var fadeMs = 0L

    private val fadeStep = object : Runnable {
        override fun run() {
            if (!isFading) return
            val t = ((SystemClock.elapsedRealtime() - fadeStartedAt).toFloat() / fadeMs).coerceIn(0f, 1f)
            val (outVol, inVol) = CrossfadePlanner.gains(t)
            tail.volume = outVol
            main.volume = inVol
            if (t >= 1f) finish() else handler.postDelayed(this, STEP_MS)
        }
    }

    private val startOverlap = Runnable { start() }

    init {
        main.addListener(object : Player.Listener {
            override fun onPositionDiscontinuity(oldPosition: Player.PositionInfo, newPosition: Player.PositionInfo, reason: Int) {
                if (reason != Player.DISCONTINUITY_REASON_SEEK && reason != Player.DISCONTINUITY_REASON_SEEK_ADJUSTMENT) return
                if (ownSeekPending) {
                    ownSeekPending = false
                } else if (isFading || preparedForIndex != NONE || startScheduled) {
                    cancel()
                }
            }

            override fun onPlayWhenReadyChanged(playWhenReady: Boolean, reason: Int) {
                if (!playWhenReady) cancel()
            }

            // A call or navigation prompt (transient focus loss) suppresses the main player only.
            override fun onPlaybackSuppressionReasonChanged(playbackSuppressionReason: Int) {
                if (playbackSuppressionReason != Player.PLAYBACK_SUPPRESSION_REASON_NONE) cancel()
            }
        })
    }

    /** Called from the service's progress ticker (main thread). */
    fun tick(fadeMs: Long, eligible: Boolean) {
        if (isFading) return
        val idx = main.currentMediaItemIndex
        val dur = main.duration.takeIf { it != C.TIME_UNSET } ?: 0L
        val pos = main.currentPosition
        val hasNext = main.nextMediaItemIndex != C.INDEX_UNSET
        when (CrossfadePlanner.step(pos, dur, fadeMs, eligible && hasNext && main.isPlaying)) {
            CrossfadePlanner.Step.IDLE -> {
                if (preparedForIndex != NONE) releaseTail()
                if (skippedIndex != idx) skippedIndex = NONE
            }
            CrossfadePlanner.Step.PREPARE -> if (preparedForIndex != idx && skippedIndex != idx) prepareTail(idx, dur - fadeMs)
            CrossfadePlanner.Step.START -> {
                if (preparedForIndex != idx || startScheduled) return
                if (tail.playbackState != Player.STATE_READY || pos > targetMs + 300L) {
                    // Not buffered in time, or the user jumped past the overlap point: plain change this time.
                    releaseTail()
                    skippedIndex = idx
                    return
                }
                this.fadeMs = fadeMs
                val speed = main.playbackParameters.speed.coerceAtLeast(0.1f)
                val delay = ((targetMs - pos).coerceAtLeast(0L) / speed).toLong()
                startScheduled = true
                handler.postDelayed(startOverlap, delay)
            }
        }
    }

    private fun prepareTail(index: Int, overlapStartMs: Long) {
        val item = main.currentMediaItem ?: return
        if (item.localConfiguration == null) return
        tailProcessor.updateConfig(mainProcessor.dspCore.getConfig())
        targetMs = overlapStartMs.coerceAtLeast(0L)
        tail.volume = 1f
        tail.playbackParameters = main.playbackParameters
        tail.setMediaItem(item, targetMs)
        tail.playWhenReady = false
        tail.prepare()
        preparedForIndex = index
    }

    private fun start() {
        startScheduled = false
        val next = main.nextMediaItemIndex
        if (!main.isPlaying || next == C.INDEX_UNSET || main.currentMediaItemIndex != preparedForIndex) {
            cancel()
            return
        }
        tail.play()
        isFading = true
        ownSeekPending = true
        main.volume = 0f
        main.seekTo(next, 0L)
        fadeStartedAt = SystemClock.elapsedRealtime()
        handler.post(fadeStep)
    }

    private fun finish() {
        isFading = false
        main.volume = 1f
        releaseTail()
    }

    /** Stops any overlap now and gives the main player full volume back. */
    fun cancel() {
        handler.removeCallbacks(startOverlap)
        handler.removeCallbacks(fadeStep)
        startScheduled = false
        ownSeekPending = false
        if (isFading) {
            isFading = false
            main.volume = 1f
        }
        releaseTail()
    }

    private fun releaseTail() {
        if (preparedForIndex == NONE && tail.mediaItemCount == 0) return
        preparedForIndex = NONE
        quietly {
            tail.stop()
            tail.clearMediaItems()
        }
    }

    fun release() {
        cancel()
        quietly { tail.release() }
    }

    private companion object {
        const val NONE = -1
        const val STEP_MS = 40L
    }
}
