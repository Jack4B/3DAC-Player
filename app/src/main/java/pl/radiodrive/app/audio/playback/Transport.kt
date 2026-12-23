package pl.radiodrive.app.audio.playback

import androidx.annotation.OptIn
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import kotlinx.coroutines.cancel
import pl.radiodrive.app.audio.AlarmPlayback
import pl.radiodrive.app.audio.PlaceNow
import pl.radiodrive.app.audio.PlaybackEngineBridge
import pl.radiodrive.app.data.Place
import pl.radiodrive.app.data.PodcastCodec
import pl.radiodrive.app.model.PlaybackSource
import pl.radiodrive.app.model.RadioStation

/** Play, pause, next, moving within what plays; whichever player it is. */
@OptIn(UnstableApi::class)
internal class Transport(parts: PlaybackParts) : PlaybackPart(parts) {
    /** Of whatever starts now: quiet while the alarm fades in. */
    val startVolume: Float get() = if (alarm.isFading) AlarmPlayback.FADE_FROM else 1f

    fun isAnythingPlaying() = radio.isPlaying || localPlayer.isPlaying

    /** Wants to play, but the sound is still loading. */
    fun isLocalStarting() = localPlayer.playWhenReady && localPlayer.playbackState == Player.STATE_BUFFERING

    fun isAnythingStarting() = radio.isStarting || isLocalStarting()

    /** For everything that means "play" (Bluetooth, voice): never pauses what is only connecting. */
    fun resumeIfSilent() {
        if (!isAnythingPlaying() && !isAnythingStarting()) togglePlayPause()
    }

    fun togglePlayPause() {
        val src = PlaybackEngineBridge.snapshot.value.activeSource
        if (src == PlaybackSource.OFFLINE || src == PlaybackSource.AUDIOBOOK) {
            if (localPlayer.isPlaying || isLocalStarting()) {
                pausePlayback()
            } else {
                val finishedBook = books.currentAudiobook?.takeIf { src == PlaybackSource.AUDIOBOOK && localPlayer.playbackState == Player.STATE_ENDED }
                if (finishedBook != null) {
                    books.playAudiobook(finishedBook, 0, 0L)
                    return
                }
                if (localPlayer.playbackState == Player.STATE_ENDED) {
                    localPlayer.seekTo(0, 0L)
                } else if (src == PlaybackSource.AUDIOBOOK && currentSettings.audiobookAutoRewindSec > 0) {
                    val back = (localPlayer.currentPosition - currentSettings.audiobookAutoRewindSec * 1000L)
                        .coerceAtLeast(0L)
                    localPlayer.seekTo(back)
                }
                if (localPlayer.playbackState == Player.STATE_IDLE) localPlayer.prepare()
                localPlayer.play()
                if (isLocalStarting()) PlaybackEngineBridge.updateSnapshot { it.copy(isBuffering = true) }
            }
        } else {
            radio.togglePlayPause()
        }
    }

    fun pausePlayback() {
        radio.pause()
        if (localPlayer.playWhenReady) {
            localPlayer.pause()
            if (PlaybackEngineBridge.snapshot.value.activeSource == PlaybackSource.AUDIOBOOK) books.persistCurrentAudiobookProgress(force = true)
        }
        if (PlaybackEngineBridge.snapshot.value.activeSource != PlaybackSource.RADIO) {
            PlaybackEngineBridge.updateSnapshot { it.copy(isBuffering = false) }
        }
    }

    fun skipNext() {
        PlaybackEngineBridge.touched()
        val src = PlaybackEngineBridge.snapshot.value.activeSource
        if (src == PlaybackSource.OFFLINE || src == PlaybackSource.AUDIOBOOK) {
            if (localPlayer.hasNextMediaItem()) localPlayer.seekToNextMediaItem()
            else if (src == PlaybackSource.OFFLINE && localPlayer.mediaItemCount > 0) localPlayer.seekTo(0, 0L)
        } else {
            radio.neighbour(1)?.let { playStation(it) }
        }
    }

    fun skipPrevious() {
        PlaybackEngineBridge.touched()
        val src = PlaybackEngineBridge.snapshot.value.activeSource
        if (src == PlaybackSource.OFFLINE || src == PlaybackSource.AUDIOBOOK) {
            if (localPlayer.currentPosition > 4000L) localPlayer.seekTo(0L)
            else if (localPlayer.hasPreviousMediaItem()) localPlayer.seekToPreviousMediaItem()
            else if (src == PlaybackSource.OFFLINE && localPlayer.mediaItemCount > 0) {
                localPlayer.seekTo(localPlayer.mediaItemCount - 1, 0L)
            }
        } else {
            radio.neighbour(-1)?.let { playStation(it) }
        }
    }

    fun seekTo(positionMs: Long) {
        PlaybackEngineBridge.touched()
        val src = PlaybackEngineBridge.snapshot.value.activeSource
        if (src == PlaybackSource.OFFLINE || src == PlaybackSource.AUDIOBOOK) {
            // The seek bar shows the episode's time at the played speed (see the ticker).
            val track = if (src == PlaybackSource.OFFLINE) queue.currentOfflineQueue.getOrNull(localPlayer.currentMediaItemIndex) else null
            if (episodes.isYouTubeTrack(track)) episodes.seekToMediaMs(track, (positionMs.coerceAtLeast(0L) * episodes.mediaTimeFactor(track)).toLong())
            else localPlayer.seekTo(positionMs.coerceAtLeast(0L))
            if (src == PlaybackSource.AUDIOBOOK) books.persistCurrentAudiobookProgress(force = true)
        }
    }

    fun seekByDelta(deltaMs: Long) {
        PlaybackEngineBridge.touched()
        val src = PlaybackEngineBridge.snapshot.value.activeSource
        if (src == PlaybackSource.OFFLINE || src == PlaybackSource.AUDIOBOOK) {
            // In the episode's own time: 30 s are 30 s of the episode at any speed, and adverts do not count.
            val track = if (src == PlaybackSource.OFFLINE) queue.currentOfflineQueue.getOrNull(localPlayer.currentMediaItemIndex) else null
            val dur = (if (episodes.isYouTubeTrack(track)) episodes.currentMediaDurationMs(track) else localPlayer.duration).takeIf { it > 0L } ?: Long.MAX_VALUE
            val from = if (episodes.isYouTubeTrack(track)) episodes.currentMediaPositionMs(track) else localPlayer.currentPosition
            val target = (from + deltaMs).coerceIn(0L, dur)
            // an audiobook's position is saved right below, so it seeks at once
            if (src == PlaybackSource.OFFLINE && localPlayer.isPlaying) episodes.softSeek { episodes.seekToMediaMs(track, target) } else episodes.seekToMediaMs(track, target)
            if (src == PlaybackSource.AUDIOBOOK) books.persistCurrentAudiobookProgress(force = true)
        } else if (src == PlaybackSource.RADIO) {
            radio.seekBy(deltaMs)
        }
    }

    /** The present place of the book or episode in the player. */
    fun placeNow(): Place? {
        val index = localPlayer.currentMediaItemIndex
        return when (PlaybackEngineBridge.snapshot.value.activeSource) {
            PlaybackSource.AUDIOBOOK -> books.currentAudiobook?.takeIf { localPlayer.mediaItemCount == it.chapters.size }
                ?.let { PlaceNow.of(it, index, localPlayer.currentPosition.coerceAtLeast(0L)) }
            PlaybackSource.OFFLINE -> queue.currentOfflineQueue.getOrNull(index)?.takeIf { PodcastCodec.isPodcastTrack(it) }
                ?.let { PlaceNow.of(it, episodes.currentMediaPositionMs(it), episodes.currentMediaDurationMs(it)) }
            PlaybackSource.RADIO -> null
        }
    }

    fun goToPlace(place: Place) {
        if (placeNow()?.id != place.id) return
        PlaybackEngineBridge.touched()
        if (place.isBook) {
            val (chapter, positionMs) = place.inBook(books.currentAudiobook?.chapters.orEmpty())
            localPlayer.seekTo(chapter, positionMs)
            books.persistCurrentAudiobookProgress(force = true)
        } else {
            episodes.seekToMediaMs(queue.currentOfflineQueue.getOrNull(localPlayer.currentMediaItemIndex), place.positionMs)
        }
        ticker.wake()
    }

    fun setAllPlayersVolume(volume: Float) {
        localPlayer.volume = volume
        radio.setVolume(volume)
    }

    fun playStation(station: RadioStation) {
        lastSession.hasUserInitiatedPlayback = true
        trueCrossfade.cancel()
        abLoop.clearAbLoop()
        sound.clearSpectrum()
        radio.play(station)
        sound.applyEffectiveDspForActiveSource()
        lastSession.persistLastSessionSnapshot(force = true)
    }

    /** Files or a book were deleted: they must not go on playing or stay in the queue. */
    fun stopIfDeleted(deletedTrackUris: Set<String>, deletedAudiobookId: String?) {
        val snap = PlaybackEngineBridge.snapshot.value
        val activeTrackDeleted = snap.activeSource == PlaybackSource.OFFLINE &&
            snap.currentTrack?.uriString in deletedTrackUris
        val activeBookDeleted = snap.activeSource == PlaybackSource.AUDIOBOOK &&
            deletedAudiobookId != null &&
            snap.currentAudiobook?.id == deletedAudiobookId

        if (activeTrackDeleted || activeBookDeleted) {
            localPlayer.stop()
            localPlayer.clearMediaItems()
            abLoop.clearAbLoop()
            sound.clearSpectrum()
            PlaybackEngineBridge.clearMasteringTelemetry()
            if (activeTrackDeleted) {
                queue.currentOfflineQueue = emptyList()
                queue.currentQueueTitle = ""
            }
            if (activeBookDeleted) {
                books.currentAudiobook = null
            }
            PlaybackEngineBridge.updateSnapshot {
                it.copy(
                    isPlaying = false,
                    isBuffering = false,
                    currentTrack = if (activeTrackDeleted) null else it.currentTrack,
                    currentQueueTracks = if (activeTrackDeleted) emptyList() else it.currentQueueTracks,
                    currentAudiobook = if (activeBookDeleted) null else it.currentAudiobook,
                    positionMs = 0L,
                    durationMs = 0L
                )
            }
        } else if (snap.activeSource == PlaybackSource.OFFLINE && deletedTrackUris.isNotEmpty() && queue.currentOfflineQueue.isNotEmpty()) {
            // Remove deleted items from in-memory queue metadata
            val remaining = queue.currentOfflineQueue.filter { it.uriString !in deletedTrackUris }
            if (remaining.size != queue.currentOfflineQueue.size) {
                queue.currentOfflineQueue = remaining
                PlaybackEngineBridge.updateSnapshot { it.copy(currentQueueTracks = remaining) }
            }
        }
    }
}
