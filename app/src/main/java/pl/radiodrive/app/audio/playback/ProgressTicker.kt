package pl.radiodrive.app.audio.playback

import android.content.Context
import android.os.PowerManager
import android.os.SystemClock
import androidx.annotation.OptIn
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import kotlin.math.abs
import kotlinx.coroutines.Job
import kotlinx.coroutines.cancel
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import pl.radiodrive.app.audio.GaplessPolicy
import pl.radiodrive.app.audio.PlaybackEngineBridge
import pl.radiodrive.app.data.PodcastCodec
import pl.radiodrive.app.model.PlaybackSource

/**
 * Runs a few times a second while something plays: the position on the screen, crossfades,
 * skipping in episodes, saving the place and the statistics.
 */
@OptIn(UnstableApi::class)
internal class ProgressTicker(parts: PlaybackParts) : PlaybackPart(parts) {
    private var progressJob: Job? = null
    private val power by lazy { service.getSystemService(Context.POWER_SERVICE) as? PowerManager }

    /** Something moved while nothing played: the position on the screen must follow at once. */
    private val progressWake = Channel<Unit>(Channel.CONFLATED)

    fun start() {
        progressJob?.cancel()
        progressJob = serviceScope.launch {
            var tickCount = 0
            var lastTickAt = 0L
            var heardThen = false
            while (isActive) {
                val src = PlaybackEngineBridge.snapshot.value.activeSource
                val audible = if (src == PlaybackSource.RADIO) radioPlayer.isPlaying else localPlayer.isPlaying
                val now = SystemClock.elapsedRealtime()
                if (audible) listening.tick(src, radio.current, books.currentAudiobook, TickPace.heardMs(now - lastTickAt, heardThen))
                lastTickAt = now
                heardThen = audible
                if (audible && tickCount % 2 == 0) sound.followVolume()
                if (tickCount % 120 == 0) listening.flush() // every ~30 s
                if (tickCount % 4 == 0) sound.salonWatch.tick(saved.currentExtras.salon, audible)
                if (tickCount % 4 == 0) places.tick(transport.placeNow(), audible, byHand = !alarm.isFading)
                if (src == PlaybackSource.RADIO) {
                    radio.tickTimeshift()
                    if (tickCount % 4 == 0) radio.updateTimeshiftStatus()
                }
                if (src == PlaybackSource.OFFLINE || src == PlaybackSource.AUDIOBOOK) {
                    val rawPos = localPlayer.currentPosition.coerceAtLeast(0L)
                    val rawDur = localPlayer.duration.takeIf { it > 0L } ?: 0L
                    val chIdx = localPlayer.currentMediaItemIndex.coerceAtLeast(0)
                    val curTrack = if (src == PlaybackSource.OFFLINE) queue.currentOfflineQueue.getOrNull(chIdx) else null
                    // For YouTube, hide the WAV ad-headroom slack from the UI seek bar so 0..100% maps to the video.
                    val dur = episodes.shownDurationMs(curTrack) ?: rawDur
                    // Adverts lengthen the stream, not the video: show the video's time (at the played speed).
                    val pos = episodes.shownPositionMs(curTrack) ?: rawPos

                    // A-B Repeat Loop check (auto-loops smoothly between A and B)
                    val loopStart = abLoop.abLoopStartMs
                    val loopEnd = abLoop.abLoopEndMs
                    if (loopStart != null && loopEnd != null && localPlayer.isPlaying && pos >= loopEnd) {
                        places.movedByApp()
                        if (episodes.isYouTubeTrack(curTrack)) episodes.seekToMediaMs(curTrack, (loopStart * episodes.mediaTimeFactor(curTrack)).toLong())
                        else localPlayer.seekTo(loopStart)
                    }

                    PlaybackEngineBridge.updateSnapshot {
                        it.copy(
                            positionMs = pos,
                            durationMs = if (dur > 0L) dur else it.durationMs,
                            currentChapterIndex = if (src == PlaybackSource.AUDIOBOOK) chIdx else it.currentChapterIndex
                        )
                    }
                    // Smooth Crossfade envelope for Offline Music (disabled during Bit-Perfect Direct or active Sleep Fade!)
                    val inSleepFade = PlaybackEngineBridge.snapshot.value.sleepTimerRemainingSec in 1..30 || alarm.isFading
                    // True crossfade (two players) replaces the volume envelope below when switched on.
                    val trueXfadeOn = saved.currentExtras.trueCrossfade && currentSettings.crossfadeSeconds > 0
                    if (trueXfadeOn && !inSleepFade && !currentSettings.bitPerfectDirect && src == PlaybackSource.OFFLINE) {
                        val thisTrack = queue.currentOfflineQueue.getOrNull(localPlayer.currentMediaItemIndex)
                        val nextTrack = queue.currentOfflineQueue.getOrNull(localPlayer.nextMediaItemIndex)
                        val eligible = localPlayer.repeatMode != Player.REPEAT_MODE_ONE &&
                            !GaplessPolicy.isContinuous(thisTrack, nextTrack) &&
                            !PodcastCodec.isPodcastTrack(thisTrack)
                        trueCrossfade.tick(currentSettings.crossfadeSeconds * 1000L, eligible)
                    } else if (trueCrossfade.isFading) {
                        trueCrossfade.cancel()
                    }
                    if (!trueXfadeOn && !inSleepFade && !currentSettings.bitPerfectDirect && src == PlaybackSource.OFFLINE &&
                        currentSettings.crossfadeSeconds > 0 && dur > 15_000L && localPlayer.isPlaying
                    ) {
                        val fadeMs = currentSettings.crossfadeSeconds * 1000L
                        val remainingMs = (dur - pos).coerceAtLeast(0L)
                        // Keep native gapless playback between consecutive tracks of the same album.
                        val thisTrack = queue.currentOfflineQueue.getOrNull(localPlayer.currentMediaItemIndex)
                        val gaplessOut = GaplessPolicy.isContinuous(thisTrack, queue.currentOfflineQueue.getOrNull(localPlayer.nextMediaItemIndex))
                        val gaplessIn = GaplessPolicy.isContinuous(queue.currentOfflineQueue.getOrNull(localPlayer.previousMediaItemIndex), thisTrack)
                        val targetVol = when {
                            remainingMs in 1L..fadeMs && !gaplessOut -> (remainingMs.toFloat() / fadeMs.toFloat()).coerceIn(0.12f, 1f)
                            pos < 1_500L && !gaplessIn -> (0.25f + 0.75f * (pos.toFloat() / 1_500f)).coerceIn(0.25f, 1f)
                            else -> 1f
                        }
                        if (abs(localPlayer.volume - targetVol) > 0.03f) {
                            localPlayer.volume = targetVol
                        }
                    } else if (!inSleepFade && src == PlaybackSource.OFFLINE && localPlayer.volume < 0.99f && !trueCrossfade.isFading) {
                        localPlayer.volume = 1f
                    }
                    if (src == PlaybackSource.AUDIOBOOK && tickCount % SAVE_EVERY_TICKS == 0) {
                        books.persistCurrentAudiobookProgress(force = false)
                    }
                    if (tickCount % SAVE_EVERY_TICKS == 0 && localPlayer.isPlaying) {
                        lastSession.persistLastSessionSnapshot(force = false)
                    }
                    if (src == PlaybackSource.OFFLINE) episodes.goOnAfterYouTubeEpisode()
                    if (src == PlaybackSource.OFFLINE && tickCount % 2 == 0) {
                        episodes.skipSponsorSegmentIfNeeded()
                        episodes.skipOutroIfNeeded()
                    }
                    if (tickCount % 2 == 0) episodes.sleepAtChapterEndIfNeeded()
                }
                if (audible || transport.isAnythingPlaying() || transport.isAnythingStarting() || trueCrossfade.isFading || alarm.isFading) {
                    val pace = TickPace.delayMs(screenOn = power?.isInteractive != false, exactMomentNear = exactMomentNear(src))
                    tickCount = TickPace.next(tickCount, pace)
                    if (pace < TickPace.RELAXED_MS) delay(pace) else withTimeoutOrNull(pace) { progressWake.receive() }
                } else {
                    // Nothing plays: once a second is enough, unless something is moved by hand.
                    tickCount = TickPace.next(tickCount, TickPace.RELAXED_MS)
                    withTimeoutOrNull(TickPace.RELAXED_MS) { progressWake.receive() }
                }
            }
        }
    }

    /** Something here has to happen at an exact moment soon: a fade, a jump, a stop. */
    private fun exactMomentNear(src: PlaybackSource?): Boolean = when {
        trueCrossfade.isFading || alarm.isFading || abLoop.abLoopEndMs != null -> true
        src == PlaybackSource.RADIO -> radio.isRewindable
        src == PlaybackSource.OFFLINE -> {
            val track = queue.currentOfflineQueue.getOrNull(localPlayer.currentMediaItemIndex)
            if (PodcastCodec.isPodcastTrack(track)) episodes.exactMomentNear(track) else currentSettings.crossfadeSeconds > 0
        }
        else -> false
    }

    /** Something moved: the position on the screen follows at once, also when nothing plays. */
    fun wake() {
        progressWake.trySend(Unit)
    }

    fun stop() {
        progressJob?.cancel()
    }

    private companion object {
        /** 5 s; pausing, moving and leaving save at once. */
        const val SAVE_EVERY_TICKS = 20
    }
}
