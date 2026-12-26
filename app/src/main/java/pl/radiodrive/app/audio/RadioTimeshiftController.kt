package pl.radiodrive.app.audio

import android.content.Context
import android.os.Handler
import androidx.annotation.OptIn
import androidx.core.net.toUri
import androidx.media3.common.MediaItem
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.DataSpec
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.source.MediaSource
import androidx.media3.exoplayer.source.ProgressiveMediaSource
import java.io.File

/**
 * Radio timeshift for the radio player: a recorder thread keeps the live stream in a ring file and
 * the player reads from that file, so it can lag behind live. Adverts are marked while recording, so
 * a player that lags behind jumps over them. ICY titles are queued in the ring and reported when they
 * are heard. All calls on the main thread.
 */
@OptIn(UnstableApi::class)
class RadioTimeshiftController(
    private val context: Context,
    private val player: ExoPlayer,
    private val mainHandler: Handler,
    private val stripPreRoll: () -> Boolean,
    private val onPreRollState: (isSkipping: Boolean, reason: String?) -> Unit,
    private val skipAds: () -> Boolean,
    private val onTitle: (rawMetadata: String, streamTitle: String?, verdict: AdDetectionResult) -> Unit,
    /** Adverts this long were jumped over just now. */
    private val onAdsSkipped: (ms: Long) -> Unit,
    /** A new title reached the buffer (the previous song is now complete). */
    private val onTitleMarked: () -> Unit = {}
) {
    /** A finished session; released once the player has moved on to its new source. */
    class Retired internal constructor(private val ring: TimeshiftRing?, private val recorder: TimeshiftRecorder?) {
        fun release() {
            recorder?.stop()
            ring?.close()
        }
    }

    private var ring: TimeshiftRing? = null
    private var recorder: TimeshiftRecorder? = null
    private var mediaItem: MediaItem? = null
    private val cursor = TimeshiftCursor(skipAds)
    private var seq = 0

    /** Read already, but still ahead of the listener: [position] in the ring and what to do there. */
    private class Ahead(val position: Long, val action: () -> Unit)

    private val ahead = ArrayList<Ahead>()

    val isActive: Boolean get() = ring != null

    /** Ends the current session without releasing it yet (the player may still be reading). */
    fun detach(): Retired {
        val retired = Retired(ring, recorder)
        ring = null
        recorder = null
        mediaItem = null
        ahead.clear()
        return retired
    }

    /**
     * Starts recording [url] and returns the media source that plays from the recording. [judge]
     * tells adverts by the stream's metadata (on the recording thread), [adLimitMs] how long they
     * may last when nothing says that they ended.
     */
    fun start(
        url: String,
        item: MediaItem,
        judge: (rawMetadata: String, streamTitle: String?) -> AdDetectionResult,
        adLimitMs: (AdDetectionResult) -> Long
    ): MediaSource {
        val dir = File(context.cacheDir, "radio_timeshift").apply { mkdirs() }
        dir.listFiles()?.forEach { it.delete() } // leftovers from a killed process
        val newRing = TimeshiftRing(File(dir, "ring_${++seq}.bin"), RING_BYTES)
        val upstream = AdStrippingIcyDataSource.Factory(
            stripPreRoll = stripPreRoll,
            listener = object : IcyStreamEventListener {
                override fun onPreRollSkipState(isSkipping: Boolean, reason: String?, estimatedDurationMs: Long?) {
                    mainHandler.post { if (ring === newRing) onPreRollState(isSkipping, reason) }
                }

                override fun onIcyMetadataReceived(rawMetadata: String, streamTitle: String?) {
                    if (!streamTitle.isNullOrBlank()) {
                        newRing.markTitle(streamTitle)
                        mainHandler.post { if (ring === newRing) onTitleMarked() }
                    }
                    val verdict = judge(rawMetadata, streamTitle)
                    val tell = { at: Long -> whenHeard(newRing, at) { onTitle(rawMetadata, streamTitle, verdict) } }
                    if (verdict.signal == AdSignal.AD_START) newRing.markAdStart(adLimitMs(verdict), tell)
                    else {
                        if (verdict.signal == AdSignal.AD_END) newRing.markAdEnd()
                        newRing.markEvent(action = tell)
                    }
                }
            }
        )
        val newRecorder = TimeshiftRecorder(upstream, newRing) { it.open(DataSpec(url.toUri())) }
        readFrom(newRing, 0L)
        ring = newRing
        recorder = newRecorder
        mediaItem = item
        newRecorder.start()
        return sourceFor(newRing, item)
    }

    fun stop() = detach().release()

    /** Runs [action] once the listener gets to [position], which was read just now. */
    private fun whenHeard(r: TimeshiftRing, position: Long, action: () -> Unit) {
        mainHandler.post {
            if (ring !== r) return@post
            ahead += Ahead(position, action)
            tick()
        }
    }

    /** Several times a second while the radio plays. */
    fun tick() {
        val r = ring ?: return
        cursor.bufferedMs = player.totalBufferedDuration.coerceAtLeast(0L)
        cursor.paused = !player.playWhenReady
        if (ahead.isEmpty()) return
        val heard = r.positionForBehindMs(behindMs(r))
        val due = ahead.filter { it.position <= heard }
        ahead.removeAll(due)
        due.forEach { it.action() }
    }

    /** Adverts jumped over before are being played, because someone went back into them. */
    val playsAdsOnPurpose: Boolean
        get() = ring?.let { cursor.onPurpose >= 0L && it.skippedAdvertsAt(it.positionForBehindMs(behindMs(it))) == cursor.onPurpose } == true

    /** How far behind live the audible radio is: the lag of what was read plus what the player holds. */
    private fun behindMs(r: TimeshiftRing): Long = r.heardBehindMs(cursor.readPos, player.totalBufferedDuration)

    /** Behind-live (0 = live, small player buffers count as live) and buffer depth, or null when off. */
    fun status(): Pair<Long, Long>? {
        val r = ring ?: return null
        val behind = behindMs(r)
        return (if (behind < LIVE_SLACK_MS) 0L else behind) to r.maxBehindMs()
    }

    /**
     * Moves playback by [deltaMs] (negative = back); returns the new lag, or null when off. Back into
     * adverts that were jumped over plays them (the station may have marked something else as
     * adverts); others do not count on the way back.
     */
    fun seekBy(deltaMs: Long): Long? {
        val r = ring ?: return null
        var target = (behindMs(r) - deltaMs).coerceIn(0L, r.maxBehindMs())
        var onPurpose = -1L
        if (deltaMs < 0L && skipAds()) {
            val at = r.positionForBehindMs(target)
            onPurpose = r.skippedAdvertsAt(at)
            if (onPurpose < 0L) target = (target + r.advertsMsAt(at)).coerceAtMost(r.maxBehindMs())
        }
        return if (target < LIVE_SLACK_MS) {
            restartAt(r, r.writePos)
            0L
        } else {
            restartAt(r, r.positionForBehindMs(target), onPurpose)
            target
        }
    }

    /** The ring of the running session (to copy a song out of it), or null when off. */
    val currentRing: TimeshiftRing? get() = ring

    /** The song that is audible right now, by its ICY title, or null when unknown / off. */
    fun audibleSong(): TimeshiftSong? {
        val r = ring ?: return null
        return r.songAt(r.positionForBehindMs(behindMs(r)))
    }

    /** Jumps to the live edge; false when timeshift is off. */
    fun goLive(): Boolean {
        val r = ring ?: return false
        restartAt(r, r.writePos)
        return true
    }

    private fun readFrom(r: TimeshiftRing, position: Long, onPurpose: Long = -1L) {
        r.forgetJumps()
        ahead.clear()
        cursor.bufferedMs = 0L
        cursor.paused = false
        cursor.announced = -1L
        cursor.onPurpose = onPurpose
        cursor.startAt = position
        cursor.readPos = position
    }

    private fun restartAt(r: TimeshiftRing, position: Long, onPurpose: Long = -1L) {
        val item = mediaItem ?: return
        readFrom(r, position, onPurpose)
        player.setMediaSource(sourceFor(r, item))
        player.prepare()
    }

    private fun sourceFor(r: TimeshiftRing, item: MediaItem): MediaSource =
        ProgressiveMediaSource.Factory(
            TimeshiftDataSource.Factory(r, cursor) { at, ms -> whenHeard(r, at) { onAdsSkipped(ms) } }
        ).createMediaSource(item)

    private companion object {
        /** About 70 min of a 128 kbps stream, 27 min at 320 kbps. */
        const val RING_BYTES = 64L * 1024 * 1024
        const val LIVE_SLACK_MS = 12_000L
    }
}
