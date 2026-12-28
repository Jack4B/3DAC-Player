package pl.radiodrive.app.audio

import android.os.Handler
import android.os.SystemClock
import androidx.annotation.OptIn
import androidx.media3.common.PlaybackException
import androidx.media3.common.PlaybackParameters
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.ExoPlayer
import kotlin.math.abs
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import pl.radiodrive.app.RadioDriveApp
import pl.radiodrive.app.audio.youtube.YouTubeAudioDataSource
import pl.radiodrive.app.audio.youtube.YouTubeAudioEngine
import pl.radiodrive.app.data.EpisodeBookmark
import pl.radiodrive.app.data.EpisodeBookmarks
import pl.radiodrive.app.data.EpisodeTrouble
import pl.radiodrive.app.data.ExtrasSettings
import pl.radiodrive.app.data.PodcastAutomation
import pl.radiodrive.app.data.PodcastCodec
import pl.radiodrive.app.data.PodcastResume
import pl.radiodrive.app.data.PodcastStore
import pl.radiodrive.app.data.SponsorBlock
import pl.radiodrive.app.data.YouTubeChannels
import pl.radiodrive.app.model.OfflineTrack
import pl.radiodrive.app.model.PlaybackSource
import pl.radiodrive.app.util.AppLog
import pl.radiodrive.app.util.TimeFormatters

/**
 * How podcast episodes play on the local player: the podcast's speed, skipping its intro, ending
 * and sponsor reads, the episode's own time (a YouTube stream has another one) and the progress.
 * Everything runs on the main thread.
 */
@OptIn(UnstableApi::class)
internal class EpisodePlayback(private val host: Host) {

    /** What it needs from the service; read each time, because the queue and settings change. */
    interface Host {
        val app: RadioDriveApp
        val player: ExoPlayer
        val queue: List<OfflineTrack>
        val extras: ExtrasSettings
        val progress: Map<String, Long>
        /** When each episode was last played. */
        val lastPlayed: Map<String, Long>
        val handler: Handler
        val scope: CoroutineScope
        /** The sleep timer waits for the end of this episode. */
        var sleepAtEnd: Boolean
        /** Told of every move and stop that nobody asked for. */
        val places: PlaceTracker
    }

    private var sleepChapterUri: String? = null
    private var sleepChapterStarts: List<Long> = emptyList()
    private var sleepChapterLastMs = 0L

    /** The sleep timer waits for the end of the chapter of the episode playing now. */
    fun sleepAtChapterEnd(trackUri: String, chapterStartsMs: List<Long>) {
        sleepChapterUri = trackUri
        sleepChapterStarts = chapterStartsMs
        sleepChapterLastMs = currentMediaPositionMs(host.queue.getOrNull(host.player.currentMediaItemIndex))
    }

    fun cancelSleepAtChapterEnd() { sleepChapterUri = null }

    fun sleepAtChapterEndIfNeeded() {
        val uri = sleepChapterUri ?: return
        val episodeNow = PlaybackEngineBridge.snapshot.value.activeSource == PlaybackSource.OFFLINE
        val track = host.queue.getOrNull(host.player.currentMediaItemIndex).takeIf { episodeNow }
        if (track?.uriString != uri) {
            // Something else plays now, whose chapters are not known: stop at its end.
            cancelSleepAtChapterEnd()
            host.sleepAtEnd = true
            PlaybackEngineBridge.updateSnapshot { it.copy(sleepTimerRemainingSec = SleepTimer.END_OF_ITEM) }
            return
        }
        val pos = currentMediaPositionMs(track)
        val before = sleepChapterLastMs
        sleepChapterLastMs = pos
        if (host.player.isPlaying && PodcastAutomation.endsChapter(sleepChapterStarts, before, pos)) sleepNow()
    }

    private fun sleepNow() {
        cancelSleepAtChapterEnd()
        host.sleepAtEnd = false
        host.places.stoppedByApp()
        host.player.pause()
        PlaybackEngineBridge.updateSnapshot { it.copy(sleepTimerRemainingSec = 0) }
    }

    private var outroTrackUri: String? = null
    private var outroLastMs = 0L

    /**
     * "Pomijaj końcówkę": ends the episode the chosen time before its end and goes on to the next.
     * Only when playing runs into that part; moving there on purpose plays it.
     */
    fun skipOutroIfNeeded() {
        val track = host.queue.getOrNull(host.player.currentMediaItemIndex)
        val feedUrl = PodcastCodec.feedUrlOf(track)
        if (track == null || feedUrl == null || !host.player.isPlaying) { outroTrackUri = null; return }
        val outroMs = host.extras.prefsFor(feedUrl).skipOutroSec * 1000L
        val pos = currentMediaPositionMs(track)
        val before = if (outroTrackUri == track.uriString) outroLastMs else pos
        outroTrackUri = track.uriString
        outroLastMs = pos
        if (!PodcastAutomation.entersOutro(before, pos, currentMediaDurationMs(track), outroMs)) return
        AppLog.i("Podcasty", "końcówka pominięta (${outroMs / 1000} s): ${track.title}")
        PlaybackEngineBridge.postUserMessage("Pominięto końcówkę odcinka")
        finishedPodcastDownloads += track.uriString
        host.app.applicationScope.launch { host.app.preferencesRepository.finishPodcastEpisode(track.uriString) }
        endEpisode()
    }

    /** The episode is over: on to the next one, or stop when nothing follows or the sleep timer waited for it. */
    private fun endEpisode() {
        if (host.sleepAtEnd || sleepChapterUri != null || !host.player.hasNextMediaItem()) {
            sleepNow()
        } else {
            host.player.seekToNextMediaItem()
            applyPodcastSpeedIfNeeded()
            skipPodcastIntroIfNeeded()
        }
    }

    /** The YouTube episode has been heard to its end, although the stream declares more (room for adverts). */
    private fun youTubeEpisodeOver(track: OfflineTrack): Boolean {
        val endMs = YouTubeChannels.videoIdOf(track.uriString)?.let { YouTubeAudioEngine.streamEndMs(it) } ?: return false
        currentMediaPositionMs(track) // settles a seek the page has caught up with
        return pendingSeek == null && host.player.currentPosition >= endMs - STREAM_END_MARGIN_MS
    }

    fun goOnAfterYouTubeEpisode() {
        val track = host.queue.getOrNull(host.player.currentMediaItemIndex) ?: return
        if (!isYouTubeTrack(track) || !host.player.playWhenReady || !youTubeEpisodeOver(track)) return
        AppLog.i("YouTubeAudio", "${track.uriString}: koniec odcinka, " + if (host.player.hasNextMediaItem()) "gra następny" else "nic dalej na liście")
        if (host.progress[track.uriString] != PodcastCodec.FINISHED) {
            host.app.applicationScope.launch { host.app.preferencesRepository.finishPodcastEpisode(track.uriString) }
        }
        endEpisode()
    }

    /** Per-podcast speed and silence skipping for the episode now playing (music keeps 1.0x). */
    fun applyPodcastSpeedIfNeeded() {
        if (PlaybackEngineBridge.snapshot.value.activeSource != PlaybackSource.OFFLINE) return
        val track = host.queue.getOrNull(host.player.currentMediaItemIndex)
        val prefs = PodcastCodec.feedUrlOf(track)?.let { host.extras.prefsFor(it) }
        val podcastSpeed = prefs?.speed ?: 1.0f
        val youTube = isYouTubeTrack(track)
        // A YouTube stream has to stay in step with its page, so nothing may be cut out of it.
        val skipSilence = prefs?.skipSilence == true && !youTube && PodcastCodec.isEpisode(track)
        if (host.player.skipSilenceEnabled != skipSilence) host.player.skipSilenceEnabled = skipSilence
        // YouTube's own player speeds up (keeping the voice's pitch); ExoPlayer stays at 1x then.
        val playerSpeed = if (youTube) 1.0f else podcastSpeed
        if (host.player.playbackParameters.speed != playerSpeed) {
            host.player.playbackParameters = PlaybackParameters(playerSpeed)
        }
        if (youTube && abs(YouTubeAudioEngine.speed - podcastSpeed) > 0.01f) {
            // The stream's timeline depends on the speed: open it again at the same moment of the video.
            val mediaMs = currentMediaPositionMs(track)
            YouTubeAudioEngine.setSpeed(podcastSpeed)
            if (host.player.mediaItemCount > 0 && host.player.playbackState != Player.STATE_IDLE) {
                val items = (0 until host.player.mediaItemCount).map { host.player.getMediaItemAt(it) }
                val index = host.player.currentMediaItemIndex
                val playing = host.player.playWhenReady
                val streamMs = (mediaMs / podcastSpeed).toLong()
                // until the page has caught up, the clock still describes the stream at the old speed
                YouTubeChannels.videoIdOf(track?.uriString.orEmpty())?.let { id ->
                    pendingSeek = PendingSeek(id, streamMs, mediaMs, YouTubeAudioEngine.streamOpens, SystemClock.elapsedRealtime())
                }
                host.player.setMediaItems(items, index, streamMs)
                host.player.prepare()
                host.player.playWhenReady = playing
            } else if (host.player.mediaItemCount > 0) {
                // waiting, not opened yet: only the place to start from moves
                host.player.seekTo((mediaMs / podcastSpeed).toLong())
            }
        }
        val snap = PlaybackEngineBridge.snapshot.value
        if (snap.playbackSpeed != podcastSpeed || snap.skipSilence != skipSilence) {
            PlaybackEngineBridge.updateSnapshot { it.copy(playbackSpeed = podcastSpeed, skipSilence = skipSilence) }
        }
    }

    // ---------- SponsorBlock: skipping marked sponsor reads etc. in YouTube episodes ----------

    private var sponsorVideoId: String? = null
    private var sponsorCategoriesKey: Set<String> = emptySet()
    private var sponsorSegments: List<SponsorBlock.Segment> = emptyList()
    private val sponsorSkipped = mutableSetOf<Pair<Long, Long>>()
    private var sponsorNextCheckAt = 0L
    private var sponsorMisses = 0

    /** A marked part to jump over, the end of a chapter or of the episode is only seconds away. */
    fun exactMomentNear(track: OfflineTrack?): Boolean {
        if (track == null || sleepChapterUri != null || pendingSeek != null) return true
        val pos = currentMediaPositionMs(track)
        val soon = (NEAR_MS * mediaTimeFactor(track) * host.player.playbackParameters.speed).toLong()
        val end = currentMediaDurationMs(track)
        val outro = PodcastCodec.feedUrlOf(track)?.let { host.extras.prefsFor(it).skipOutroSec * 1000L } ?: 0L
        return listOf(end, end - outro).any { end > 0L && pos in (it - soon)..(it + soon) } ||
            isYouTubeTrack(track) && SponsorBlock.startsWithin(sponsorSegments, pos, soon)
    }

    fun skipSponsorSegmentIfNeeded() {
        val track = host.queue.getOrNull(host.player.currentMediaItemIndex)
        if (!isYouTubeTrack(track) || track == null || !host.extras.sponsorBlock || !host.player.playWhenReady) return
        val videoId = YouTubeChannels.videoIdOf(track.uriString) ?: return
        val categories = host.extras.sponsorBlockCategories.toSet()
        if (videoId != sponsorVideoId || categories != sponsorCategoriesKey) {
            sponsorVideoId = videoId
            sponsorCategoriesKey = categories
            sponsorSegments = emptyList()
            sponsorSkipped.clear()
            sponsorMisses = 0
            checkSponsorSegments(videoId, categories, first = true)
            return
        }
        if (SystemClock.elapsedRealtime() >= sponsorNextCheckAt) checkSponsorSegments(videoId, categories, first = false)
        if (sponsorSegments.isEmpty() || !host.player.isPlaying) return
        val mediaMs = currentMediaPositionMs(track)
        val segment = SponsorBlock.segmentAt(sponsorSegments, mediaMs) ?: return
        if (sleepChapterUri == track.uriString && sleepChapterStarts.any { it in (mediaMs + 1)..segment.endMs }) {
            // only the advert was left of the chapter the sleep timer waits for
            sleepNow()
            return
        }
        // once per fragment: going back into it on purpose plays it, also when its ends were corrected meanwhile
        if (sponsorSkipped.any { (start, end) -> start < segment.endMs && segment.startMs < end }) return
        sponsorSkipped += segment.startMs to segment.endMs
        host.places.movedByApp()
        softSeek { seekToMediaMs(track, segment.endMs) }
        val seconds = (segment.endMs - maxOf(segment.startMs, mediaMs)) / 1000
        val what = SponsorBlock.label(segment)
        PlaybackEngineBridge.postUserMessage("Pominięto: $what ($seconds s)")
        // with the time, so a click someone heard can be matched to a jump
        AppLog.i("SponsorBlock", "$videoId: pominięto $what, ${mediaMs / 1000}→${segment.endMs / 1000} s")
    }

    /** Asks for the marked parts; without an answer the ones known so far stay. */
    private fun checkSponsorSegments(videoId: String, categories: Set<String>, first: Boolean) {
        sponsorNextCheckAt = SystemClock.elapsedRealtime() + SponsorBlock.nextCheckMs(0)
        host.scope.launch(Dispatchers.IO) {
            val found = SponsorBlock.fetch(videoId, categories)
            host.handler.post {
                if (sponsorVideoId != videoId || sponsorCategoriesKey != categories) return@post
                sponsorMisses = if (found == null) sponsorMisses + 1 else 0
                sponsorNextCheckAt = SystemClock.elapsedRealtime() + SponsorBlock.nextCheckMs(sponsorMisses)
                if (first || (found != null && found != sponsorSegments) || sponsorMisses == 1) {
                    AppLog.i(
                        "SponsorBlock",
                        "$videoId: " + when {
                            found == null -> "brak odpowiedzi"
                            found.isEmpty() -> "brak zaznaczonych fragmentów"
                            else -> found.joinToString { "${it.category} ${it.startMs / 1000}–${it.endMs / 1000} s" }
                        }
                    )
                }
                if (found != null) sponsorSegments = found
            }
        }
    }

    /**
     * A jump without a click: the sound is turned down over ~60 ms, then [seek] runs (the DSP
     * fades the new spot in). Skipped when the user moved to another item meanwhile.
     */
    fun softSeek(seek: () -> Unit) {
        val index = host.player.currentMediaItemIndex
        val volume = host.player.volume
        val steps = 4
        for (i in 1..steps) {
            host.handler.postDelayed({
                if (host.player.currentMediaItemIndex == index) host.player.volume = volume * (1f - i.toFloat() / steps)
            }, i * SOFT_SEEK_STEP_MS)
        }
        host.handler.postDelayed({
            if (host.player.currentMediaItemIndex == index) seek()
            host.player.volume = volume
        }, steps * SOFT_SEEK_STEP_MS + 5L)
    }

    /** A YouTube seek the page has not caught up with yet: the clock still describes the old spot. */
    private class PendingSeek(val videoId: String, val streamMs: Long, val mediaMs: Long, val opens: Int, val atMs: Long)

    private var pendingSeek: PendingSeek? = null

    /**
     * Seeks to [mediaMs] of the episode's own time. A YouTube stream opened again at x starts at
     * x × speed of the video, while audio already buffered may be shifted by adverts: the target is
     * looked up in the buffer first, and otherwise the stream is opened at the right moment.
     */
    fun seekToMediaMs(track: OfflineTrack?, mediaMs: Long) {
        val id = track?.takeIf { isYouTubeTrack(it) }?.let { YouTubeChannels.videoIdOf(it.uriString) }
        if (id == null) {
            host.player.seekTo(mediaMs.coerceAtLeast(0L))
            return
        }
        val engine = YouTubeAudioEngine
        val target = mediaMs.coerceAtLeast(0L)
        val now = host.player.currentPosition
        val buffered = host.player.bufferedPosition
        val inBuffer = if (pendingSeek == null) engine.bufferedPositionFor(id, target, now, buffered - 500L) else null
        if (inBuffer != null) {
            host.player.seekTo(inBuffer)
            return
        }
        val streamMs = (target / mediaTimeFactor(track)).toLong()
        pendingSeek = PendingSeek(id, streamMs, target, engine.streamOpens, SystemClock.elapsedRealtime())
        if (streamMs in now..buffered && host.player.mediaItemCount > 0) {
            // That position is buffered but holds another moment of the video (adverts): drop the buffer.
            val items = (0 until host.player.mediaItemCount).map { host.player.getMediaItemAt(it) }
            val playing = host.player.playWhenReady
            host.player.setMediaItems(items, host.player.currentMediaItemIndex, streamMs)
            host.player.prepare()
            host.player.playWhenReady = playing
        } else {
            host.player.seekTo(streamMs)
        }
    }

    /** Read by the load control on the playback thread: the current item is a YouTube stream. */
    @Volatile
    var youTubeBuffering = false
        private set

    private var stallStartedMs = 0L
    private var wasReady = false

    /**
     * "Zgłoś problem": when a YouTube episode stops to buffer while playing, notes where, what the
     * page was doing and how long it took, so stalls can be told apart (advert, network, page).
     */
    fun noteYouTubeStall(state: Int) {
        val track = host.queue.getOrNull(host.player.currentMediaItemIndex)
        youTubeBuffering = isYouTubeTrack(track)
        if (!youTubeBuffering || track == null) { wasReady = false; return }
        val id = YouTubeChannels.videoIdOf(track.uriString) ?: return
        val now = SystemClock.elapsedRealtime()
        when (state) {
            Player.STATE_BUFFERING -> if (wasReady && host.player.playWhenReady) {
                stallStartedMs = now
                val at = TimeFormatters.formatTimestamp(currentMediaPositionMs(track))
                AppLog.w("YouTubeAudio", "$id: buforowanie w $at (${YouTubeAudioEngine.describeState()})")
            }
            Player.STATE_READY -> {
                if (stallStartedMs > 0L) {
                    AppLog.i("YouTubeAudio", "$id: gra dalej po ${(now - stallStartedMs) / 100 / 10.0} s")
                    stallStartedMs = 0L
                }
            }
        }
        wasReady = state == Player.STATE_READY
    }

    fun isYouTubeTrack(track: OfflineTrack?): Boolean =
        track != null && YouTubeChannels.isYouTubeAudio(track.uriString)

    /**
     * Player time to the episode's own time: a sped-up YouTube stream is shorter than the video
     * (1 h at 1.5x plays for 40 min), so positions are scaled for saving, resuming and skipping.
     */
    fun mediaTimeFactor(track: OfflineTrack? = host.queue.getOrNull(host.player.currentMediaItemIndex)): Float =
        if (isYouTubeTrack(track)) YouTubeAudioEngine.speed else 1f

    /** Real episode position in media ms (for YouTube uses the video's own clock, immune to ads). */
    fun currentMediaPositionMs(track: OfflineTrack?): Long {
        if (track != null && isYouTubeTrack(track)) {
            val id = YouTubeChannels.videoIdOf(track.uriString)
            if (id != null) {
                pendingSeek?.let { p ->
                    val waiting = p.videoId == id && p.opens == YouTubeAudioEngine.streamOpens &&
                        SystemClock.elapsedRealtime() - p.atMs < 10_000L
                    if (waiting) return p.mediaMs + ((host.player.currentPosition - p.streamMs).coerceAtLeast(0L) * mediaTimeFactor(track)).toLong()
                    pendingSeek = null
                }
                // what is heard now, not where the page already is (it runs ahead by the buffer)
                YouTubeAudioEngine.mediaTimeMsAt(id, host.player.currentPosition)?.let { return it }
            }
        }
        return (host.player.currentPosition.coerceAtLeast(0L) * mediaTimeFactor(track)).toLong()
    }

    /**
     * What the seek bars show for a YouTube episode (app, notification, Android Auto): the video's
     * time at the speed it plays. Null for anything else, where the player's own time is right.
     */
    fun shownPositionMs(track: OfflineTrack?): Long? {
        if (!isYouTubeTrack(track)) return null
        val pos = (currentMediaPositionMs(track) / mediaTimeFactor(track)).toLong()
        return shownDurationMs(track)?.let { pos.coerceAtMost(it) } ?: pos
    }

    fun shownDurationMs(track: OfflineTrack?): Long? =
        if (!isYouTubeTrack(track)) null
        else (currentMediaDurationMs(track) / mediaTimeFactor(track)).toLong().takeIf { it > 0L }

    /** Real episode duration in media ms (for YouTube excludes the WAV container's ad headroom). */
    fun currentMediaDurationMs(track: OfflineTrack?): Long {
        if (track != null && isYouTubeTrack(track)) {
            val id = YouTubeChannels.videoIdOf(track.uriString)
            if (id != null) {
                YouTubeAudioEngine.loadedDurationMs(id)?.let { return it }
            }
            val f = mediaTimeFactor(track).toDouble()
            return host.player.duration.takeIf { it > 0L }
                ?.let { (YouTubeAudioDataSource.videoSecondsFor(it / 1000.0, f) * 1000.0).toLong() }
                ?.takeIf { it > 0L } ?: track.durationMs
        }
        return host.player.duration.takeIf { it > 0L } ?: (track?.durationMs ?: 0L)
    }

    /** After moving to another episode of the queue: on from where it was left, or past its intro. */
    fun skipPodcastIntroIfNeeded() {
        val track = host.queue.getOrNull(host.player.currentMediaItemIndex) ?: return
        if (!PodcastCodec.isPodcastTrack(track)) return
        val skip = host.extras.prefsFor(track.folderUriString.removePrefix(PodcastCodec.FOLDER_PREFIX)).skipIntroSec
        val target = PodcastResume.startMs(
            host.progress[track.uriString] ?: 0L, host.lastPlayed[track.uriString], System.currentTimeMillis(), skip, track.durationMs
        )
        val f = mediaTimeFactor(track)
        if (target > host.player.currentPosition * f + 1_000L) {
            host.places.movedByApp()
            host.player.seekTo((target / f).toLong())
        }
    }

    /** Picked by hand (not reached by itself), played since it became current, and tried again after an error. */
    private var chosenUri: String? = null
    private var playedUri: String? = null
    private var retriedUri: String? = null
    private var retriedAtMs = 0L
    private var skippedInRow = 0

    fun onEpisodeChosen(uri: String) {
        chosenUri = uri
        playedUri = null
        retriedUri = null
        skippedInRow = 0
    }

    fun onPlaying() {
        val uri = host.queue.getOrNull(host.player.currentMediaItemIndex)?.uriString ?: return
        if (playedUri != uri) retriedUri = null
        playedUri = uri
        skippedInRow = 0
    }

    /** An episode does not play. True when something plays on; otherwise the caller says what is wrong. */
    fun onEpisodeError(errorCode: Int, online: Boolean): Boolean {
        val track = host.queue.getOrNull(host.player.currentMediaItemIndex) ?: return false
        if (!PodcastCodec.isPodcastTrack(track)) return false
        val duration = currentMediaDurationMs(track)
        val position = currentMediaPositionMs(track)
        val action = EpisodeTrouble.decide(
            // reading, understanding or decoding the file; not the sound output or anything else
            aboutTheFile = errorCode in PlaybackException.ERROR_CODE_IO_UNSPECIFIED until PlaybackException.ERROR_CODE_AUDIO_TRACK_INIT_FAILED,
            online = online,
            nearEnd = playedUri == track.uriString && duration > 0L && duration - position < EpisodeTrouble.END_MS,
            played = playedUri == track.uriString,
            // breaking off again much later is a new trouble
            retried = retriedUri == track.uriString && position - retriedAtMs < EpisodeTrouble.SAME_PLACE_MS,
            chosen = chosenUri == track.uriString,
            canGoOn = host.player.playWhenReady && host.player.hasNextMediaItem() && !host.sleepAtEnd && sleepChapterUri == null,
            skippedInRow = skippedInRow
        )
        AppLog.i("Podcasty", "${track.uriString.substringBefore('?').take(120)}: nie gra, $action")
        when (action) {
            EpisodeTrouble.Action.STOP -> return false
            EpisodeTrouble.Action.RETRY -> {
                retriedUri = track.uriString
                retriedAtMs = position
            }
            EpisodeTrouble.Action.MOVE_ON, EpisodeTrouble.Action.SKIP -> {
                if (action == EpisodeTrouble.Action.SKIP) {
                    skippedInRow++
                    PlaybackEngineBridge.postUserMessage("Nie udało się odtworzyć „${track.title}”. Gram następny.")
                }
                host.player.seekToNextMediaItem()
            }
        }
        host.player.prepare()
        return true
    }

    private var pausedUri: String? = null
    private var pausedAtMs = 0L

    /**
     * Playing again after a long pause goes back a little, however it was started (app, notification,
     * headphones, car). Short pauses go on from the same word.
     */
    fun onPlayWhenReadyChanged(playWhenReady: Boolean) {
        val track = host.queue.getOrNull(host.player.currentMediaItemIndex)
        if (track == null || !PodcastCodec.isPodcastTrack(track)) { pausedUri = null; return }
        val now = SystemClock.elapsedRealtime()
        if (!playWhenReady) {
            pausedUri = track.uriString
            pausedAtMs = now
            return
        }
        if (isYouTubeTrack(track) && youTubeEpisodeOver(track)) {
            // play pressed after the end of the last episode: from its beginning
            pausedUri = null
            seekToMediaMs(track, 0L)
            return
        }
        val back = if (pausedUri == track.uriString) PodcastResume.rewindAfterPauseMs(now - pausedAtMs, isYouTubeTrack(track)) else 0L
        pausedUri = null
        if (back <= 0L) return
        seekToMediaMs(track, (currentMediaPositionMs(track) - back).coerceAtLeast(0L))
        if (back >= PodcastResume.TELL_FROM_MS) PlaybackEngineBridge.postUserMessage(PodcastResume.message(back))
    }

    /** The place to play from was just chosen: nothing to go back from. */
    fun forgetPause() { pausedUri = null }

    /** Speed button while an episode plays: the next step, kept for that podcast. */
    fun cyclePodcastSpeed() {
        val feedUrl = PodcastCodec.feedUrlOf(host.queue.getOrNull(host.player.currentMediaItemIndex)) ?: return
        val next = SessionButtons.nextSpeed(host.extras.prefsFor(feedUrl).speed)
        host.app.applicationScope.launch {
            host.app.preferencesRepository.updateExtras { it.copy(podcastPrefs = it.podcastPrefs + (feedUrl to it.prefsFor(feedUrl).copy(speed = next))) }
        }
    }

    private var podcastProgressTick = 0

    /** Podcast episodes remember where you stopped (every ~5 s) and are marked finished near the end. */
    fun savePodcastProgressIfDue(force: Boolean = false) {
        val track = host.queue.getOrNull(host.player.currentMediaItemIndex)
        if (!PodcastCodec.isPodcastTrack(track) || track == null) return
        if (!force && ++podcastProgressTick % 20 != 0) return
        val pos = currentMediaPositionMs(track)
        val dur = currentMediaDurationMs(track)
        // within the last half a minute, or in the ending this podcast skips
        val outroMs = host.extras.prefsFor(PodcastCodec.feedUrlOf(track).orEmpty()).skipOutroSec * 1000L
        val ending = if (dur >= outroMs * 3) maxOf(30_000L, outroMs + 1_000L) else 30_000L
        val value = if (dur > 0L && dur - pos < ending) PodcastCodec.FINISHED else pos
        if (value == PodcastCodec.FINISHED) {
            if (host.progress[track.uriString] == value) return
            finishedPodcastDownloads += track.uriString
            host.app.applicationScope.launch { host.app.preferencesRepository.finishPodcastEpisode(track.uriString) }
        } else {
            host.app.applicationScope.launch { host.app.preferencesRepository.setPodcastProgress(track.uriString, value) }
        }
    }

    /** Downloaded copies of finished episodes, deleted once they stop playing. */
    private val finishedPodcastDownloads = mutableSetOf<String>()

    fun deleteFinishedPodcastDownloads(keepCurrent: Boolean = true) {
        if (finishedPodcastDownloads.isEmpty()) return
        val current = if (keepCurrent) host.queue.getOrNull(host.player.currentMediaItemIndex)?.uriString else null
        val toDelete = finishedPodcastDownloads.filter { it != current }
        if (toDelete.isEmpty()) return
        finishedPodcastDownloads.removeAll(toDelete.toSet())
        val ctx = host.app.applicationContext
        host.app.applicationScope.launch(Dispatchers.IO) {
            toDelete.forEach { url -> PodcastStore.deleteDownload(ctx, url) }
        }
    }

    private companion object {
        const val SOFT_SEEK_STEP_MS = 15L
        const val STREAM_END_MARGIN_MS = 100L
        const val NEAR_MS = 3_000L
    }

    /** Marks this moment of the episode. */
    fun addBookmark(note: String) {
        val track = host.queue.getOrNull(host.player.currentMediaItemIndex) ?: return
        val feedUrl = PodcastCodec.feedUrlOf(track) ?: return
        val bookmark = EpisodeBookmark(
            audioUrl = track.uriString,
            feedUrl = feedUrl,
            podcast = track.artist,
            title = track.title,
            image = track.artworkPath,
            positionMs = currentMediaPositionMs(track),
            note = note.trim(),
            createdAtMs = System.currentTimeMillis()
        )
        host.app.applicationScope.launch {
            host.app.preferencesRepository.updateEpisodeBookmarks { EpisodeBookmarks.add(it, bookmark) }
        }
        PlaybackEngineBridge.postUserMessage("Zapisano zakładkę: ${TimeFormatters.formatTimestamp(bookmark.positionMs)}")
    }
}
