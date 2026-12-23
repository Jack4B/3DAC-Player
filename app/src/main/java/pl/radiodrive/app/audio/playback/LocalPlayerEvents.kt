package pl.radiodrive.app.audio.playback

import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import androidx.annotation.OptIn
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.PlaybackException
import androidx.media3.common.PlaybackParameters
import androidx.media3.common.Player
import androidx.media3.common.Tracks
import androidx.media3.common.util.UnstableApi
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import pl.radiodrive.app.audio.LibraryMediaItems
import pl.radiodrive.app.audio.PlaybackEngineBridge
import pl.radiodrive.app.audio.ReplayGainInfo
import pl.radiodrive.app.audio.SleepTimer
import pl.radiodrive.app.audio.TrackInspection
import pl.radiodrive.app.audio.youtube.YouTubeAudioEngine
import pl.radiodrive.app.data.EpisodeTrouble
import pl.radiodrive.app.data.PodcastCodec
import pl.radiodrive.app.model.OfflineTrack
import pl.radiodrive.app.model.PlaybackSource
import pl.radiodrive.app.util.AppLog

/** What happens in the local player (music, episodes, audiobooks) and what follows from it. */
@OptIn(UnstableApi::class)
internal class LocalPlayerEvents(parts: PlaybackParts) : PlaybackPart(parts), Player.Listener {
    /** Songs in a row that would not play. */
    private var brokenInARow = 0

    override fun onEvents(player: Player, events: Player.Events) {
        if (!events.containsAny(
                Player.EVENT_TIMELINE_CHANGED, Player.EVENT_MEDIA_ITEM_TRANSITION,
                Player.EVENT_SHUFFLE_MODE_ENABLED_CHANGED, Player.EVENT_REPEAT_MODE_CHANGED
            )
        ) return
        // the same places [skipNext] and [skipPrevious] go to, round the ends of the queue too
        val count = player.mediaItemCount
        val next = player.nextMediaItemIndex.takeIf { it != C.INDEX_UNSET } ?: transport.firstInOrder()
        val previous = player.previousMediaItemIndex.takeIf { it != C.INDEX_UNSET } ?: transport.lastInOrder()
        val order = queue.playOrder()
        PlaybackEngineBridge.updateSnapshot {
            it.copy(nextQueueIndex = if (count > 1) next else -1, previousQueueIndex = if (count > 1) previous else -1, queuePlayOrder = order)
        }
    }

    override fun onPlayWhenReadyChanged(playWhenReady: Boolean, reason: Int) {
        if (reason == Player.PLAY_WHEN_READY_CHANGE_REASON_USER_REQUEST) places.playPressed()
        if (PlaybackEngineBridge.snapshot.value.activeSource != PlaybackSource.RADIO) {
            PlaybackEngineBridge.updateSnapshot { it.copy(isBuffering = transport.isLocalStarting()) }
        }
        // A page that plays the sound itself follows the user's play/pause, not buffering:
        // pausing it while ExoPlayer waits for data would leave both waiting for good.
        if (PlaybackEngineBridge.snapshot.value.activeSource != PlaybackSource.OFFLINE) return
        if (episodes.isYouTubeTrack(queue.currentOfflineQueue.getOrNull(localPlayer.currentMediaItemIndex))) {
            YouTubeAudioEngine.setPlayerPlaying(playWhenReady)
        }
        episodes.onPlayWhenReadyChanged(playWhenReady)
    }

    override fun onPositionDiscontinuity(oldPosition: Player.PositionInfo, newPosition: Player.PositionInfo, reason: Int) {
        ticker.wake()
        // moved by hand while paused: play from exactly there
        if (reason == Player.DISCONTINUITY_REASON_SEEK && !localPlayer.playWhenReady) episodes.forgetPause()
    }

    override fun onIsPlayingChanged(isPlaying: Boolean) {
        val src = PlaybackEngineBridge.snapshot.value.activeSource
        if (src != PlaybackSource.OFFLINE && src != PlaybackSource.AUDIOBOOK) return
        val activeTrack = queue.currentOfflineQueue.getOrNull(localPlayer.currentMediaItemIndex)
        val isNetworkLocal = src == PlaybackSource.OFFLINE && activeTrack != null &&
            (episodes.isYouTubeTrack(activeTrack) || activeTrack.uriString.startsWith("http://") || activeTrack.uriString.startsWith("https://"))
        parts.wifi.hold(isPlaying && isNetworkLocal)
        if (isPlaying) {
            brokenInARow = 0
            if (src == PlaybackSource.OFFLINE) episodes.onPlaying()
            lastSession.restoredEpisodeWaits = false
            ticker.wake()
            // Played again (also from the notification or a headset): no longer a finished book.
            val again = books.currentAudiobook?.takeIf { src == PlaybackSource.AUDIOBOOK && it.isCompleted }
            if (again != null) {
                books.currentAudiobook = again.copy(isCompleted = false)
                books.persistCurrentAudiobookProgress(force = true)
                app.applicationScope.launch { app.libraryDatabase.updateAudiobookCompletedFlag(again.id, false) }
            }
        }
        if (!isPlaying) {
            if (src == PlaybackSource.OFFLINE) episodes.savePodcastProgressIfDue(force = true)
            sound.clearSpectrum()
            if (src == PlaybackSource.AUDIOBOOK) books.persistCurrentAudiobookProgress(force = true)
            lastSession.persistLastSessionSnapshot(force = true)
        }
        PlaybackEngineBridge.updateSnapshot {
            it.copy(isPlaying = isPlaying, errorMessage = if (isPlaying) null else it.errorMessage)
        }
    }

    override fun onPlaybackStateChanged(playbackState: Int) {
        val src = PlaybackEngineBridge.snapshot.value.activeSource
        if (src != PlaybackSource.OFFLINE && src != PlaybackSource.AUDIOBOOK) return
        PlaybackEngineBridge.updateSnapshot { it.copy(isBuffering = playbackState == Player.STATE_BUFFERING && localPlayer.playWhenReady) }
        episodes.noteYouTubeStall(playbackState)
        if (playbackState == Player.STATE_READY) {
            sound.localDsp.attachToSession(localPlayer.audioSessionId)
            if (src == PlaybackSource.AUDIOBOOK) {
                books.applyLoudnessGain(books.currentLoudnessGainDb)
            }
        }
        if (playbackState == Player.STATE_ENDED && PlaybackEngineBridge.snapshot.value.sleepTimerRemainingSec < 0) {
            // The end the sleep timer waited for: it must not stop whatever is played next.
            sleepTimer.set(0)
        }
        if (src == PlaybackSource.AUDIOBOOK && playbackState == Player.STATE_ENDED) {
            val book = books.currentAudiobook ?: return
            books.persistCurrentAudiobookProgress(force = true)
            // Reflect completion in UI caches immediately (previously only SQLite was updated,
            // so the book kept showing as "in progress" until the next full library reload).
            val completed = (books.currentAudiobook ?: book).copy(isCompleted = true)
            books.currentAudiobook = completed
            PlaybackEngineBridge.updateCachedAudiobooks(
                PlaybackEngineBridge.cachedAudiobooks.value.map { if (it.id == completed.id) completed else it }
            )
            PlaybackEngineBridge.updateSnapshot { it.copy(currentAudiobook = completed) }
            app.applicationScope.launch {
                app.libraryDatabase.setAudiobookCompleted(book.id, true)
            }
        }
    }

    override fun onTracksChanged(tracks: Tracks) {
        val src = PlaybackEngineBridge.snapshot.value.activeSource
        if (src != PlaybackSource.OFFLINE && src != PlaybackSource.AUDIOBOOK) return
        val rg = if (src == PlaybackSource.OFFLINE) TrackInspection.replayGain(tracks) else ReplayGainInfo()
        if (rg != sound.currentReplayGainInfo) {
            sound.currentReplayGainInfo = rg
            sound.applyEffectiveDspForActiveSource()
        }
        val badge = TrackInspection.formatBadge(tracks)
        val currentTrack = queue.currentOfflineQueue.getOrNull(localPlayer.currentMediaItemIndex)
        sound.audiophileProcessor.dspCore.currentStreamIsLosslessCodec =
            badge.isLossless || (src == PlaybackSource.OFFLINE && TrackInspection.isLosslessTrackFilename(currentTrack))
        if (badge.codec.isNotBlank()) {
            PlaybackEngineBridge.updateSnapshot { it.copy(audioFormat = badge) }
        }
    }

    override fun onMediaItemTransition(mediaItem: MediaItem?, reason: Int) {
        // on to the next chapter, whose place is only as good as the lengths written in the file
        if (reason == Player.MEDIA_ITEM_TRANSITION_REASON_AUTO) places.movedByApp()
        abLoop.clearAbLoop()
        listening.itemChanged()
        sound.audiophileProcessor.dspCore.resetMasteringTelemetry()
        PlaybackEngineBridge.clearMasteringTelemetry()
        val src = PlaybackEngineBridge.snapshot.value.activeSource
        // a chapter also ends with its episode
        val sleepNow = sleepTimer.atEndOfItem || PlaybackEngineBridge.snapshot.value.sleepTimerRemainingSec == SleepTimer.END_OF_EPISODE_CHAPTER
        if (src == PlaybackSource.OFFLINE && sleepNow &&
            (reason == Player.MEDIA_ITEM_TRANSITION_REASON_AUTO || reason == Player.MEDIA_ITEM_TRANSITION_REASON_REPEAT)
        ) {
            // "End of track" sleep timer for music: stop as soon as the current track finishes.
            sleepTimer.atEndOfItem = false
            episodes.cancelSleepAtChapterEnd()
            places.stoppedByApp()
            localPlayer.pause()
            PlaybackEngineBridge.updateSnapshot { it.copy(sleepTimerRemainingSec = 0) }
        }
        if (src == PlaybackSource.OFFLINE) {
            val idx = localPlayer.currentMediaItemIndex
            val track = queue.currentOfflineQueue.getOrNull(idx)
            episodes.applyPodcastSpeedIfNeeded()
            // also after "next": an episode left in the middle goes on from there
            if (reason == Player.MEDIA_ITEM_TRANSITION_REASON_AUTO || reason == Player.MEDIA_ITEM_TRANSITION_REASON_SEEK) episodes.skipPodcastIntroIfNeeded()
            episodes.deleteFinishedPodcastDownloads()
            // Salon speech clarity follows the item: podcasts on, music off.
            if ((sound.salonWatch.active && saved.currentExtras.salon.speechClarity) || saved.currentExtras.podcastLeveling) sound.applyEffectiveDspForActiveSource()
            sound.audiophileProcessor.dspCore.currentStreamIsLosslessCodec = TrackInspection.isLosslessTrackFilename(track)
            PlaybackEngineBridge.updateSnapshot {
                it.copy(
                    currentTrack = track,
                    currentQueueIndex = idx.coerceAtLeast(0),
                    liveTitle = track?.title ?: queue.currentQueueTitle,
                    liveSubtitle = LibraryMediaItems.trackSubtitle(track, queue.currentQueueTitle),
                    liveArtworkPath = track?.artworkPath ?: "",
                    positionMs = 0L,
                    durationMs = localPlayer.duration.takeIf { d -> d > 0L } ?: (track?.durationMs ?: 0L)
                )
            }
        } else if (src == PlaybackSource.AUDIOBOOK) {
            val book = books.currentAudiobook ?: return
            val idx = localPlayer.currentMediaItemIndex.coerceIn(0, book.chapters.lastIndex.coerceAtLeast(0))
            val ch = book.chapters.getOrNull(idx)
            if (sleepTimer.atEndOfItem && reason == Player.MEDIA_ITEM_TRANSITION_REASON_AUTO) {
                sleepTimer.atEndOfItem = false
                localPlayer.pause()
                PlaybackEngineBridge.updateSnapshot { it.copy(sleepTimerRemainingSec = 0) }
            }
            books.persistCurrentAudiobookProgress(force = true)
            PlaybackEngineBridge.updateSnapshot {
                it.copy(
                    currentChapterIndex = idx,
                    liveTitle = book.title,
                    liveSubtitle = ch?.title ?: "Rozdział ${idx + 1}",
                    liveArtworkPath = book.artworkPath,
                    positionMs = localPlayer.currentPosition.coerceAtLeast(0L),
                    durationMs = localPlayer.duration.takeIf { d -> d > 0L } ?: (ch?.durationMs ?: 0L)
                )
            }
        }
    }

    override fun onPlayerError(error: PlaybackException) {
        val src = PlaybackEngineBridge.snapshot.value.activeSource
        if (src != PlaybackSource.OFFLINE && src != PlaybackSource.AUDIOBOOK) return
        val failing = queue.currentOfflineQueue.getOrNull(localPlayer.currentMediaItemIndex)
        AppLog.e(
            "Player",
            "$src „${failing?.title.orEmpty()}” (${failing?.uriString?.substringBefore('?')?.take(120).orEmpty()}): ${error.errorCodeName}",
            error.cause ?: error
        )

        // Safe 1-shot recovery for audiobook AudioTrack/FX issues (e.g. skipSilence or unusual speed)
        val isAudioSinkError = error.errorCode == PlaybackException.ERROR_CODE_AUDIO_TRACK_INIT_FAILED ||
            error.errorCode == PlaybackException.ERROR_CODE_AUDIO_TRACK_WRITE_FAILED
        if (src == PlaybackSource.AUDIOBOOK && isAudioSinkError && (books.currentSkipSilence || books.currentAudiobookSpeed != 1.0f)) {
            books.currentSkipSilence = false
            books.currentAudiobookSpeed = 1.0f
            localPlayer.skipSilenceEnabled = false
            localPlayer.playbackParameters = PlaybackParameters(1.0f)
            PlaybackEngineBridge.updateSnapshot {
                it.copy(skipSilence = false, playbackSpeed = 1.0f, errorMessage = null)
            }
            localPlayer.prepare()
            localPlayer.play()
            return
        }

        val online = isOnline()
        if (src == PlaybackSource.OFFLINE && episodes.onEpisodeError(error.errorCode, online)) return
        if (src == PlaybackSource.OFFLINE && !PodcastCodec.isPodcastTrack(failing) && skipBroken(failing)) return
        PlaybackEngineBridge.updateSnapshot {
            it.copy(
                isBuffering = false,
                errorMessage = if (PodcastCodec.isPodcastTrack(failing)) EpisodeTrouble.message(failing?.title.orEmpty(), online)
                else "Nie udało się odtworzyć pliku audio (${error.errorCodeName})."
            )
        }
    }

    /** One damaged or missing file must not end the music; a whole run of them (a card taken out) does. */
    private fun skipBroken(track: OfflineTrack?): Boolean {
        if (!localPlayer.playWhenReady || localPlayer.repeatMode == Player.REPEAT_MODE_ONE) return false
        if (!localPlayer.hasNextMediaItem()) return false
        if (++brokenInARow > MAX_BROKEN_IN_A_ROW) {
            // the next queue starts with all its tries
            brokenInARow = 0
            return false
        }
        PlaybackEngineBridge.postUserMessage("Nie da się odtworzyć „${track?.title.orEmpty()}”, gram dalej.")
        localPlayer.seekToNextMediaItem()
        localPlayer.prepare()
        return true
    }

    private fun isOnline(): Boolean = runCatching {
        val cm = service.getSystemService(ConnectivityManager::class.java)
        cm.getNetworkCapabilities(cm.activeNetwork)?.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED) == true
    }.getOrDefault(true)

    private companion object {
        const val MAX_BROKEN_IN_A_ROW = 5
    }
}
