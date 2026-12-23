package pl.radiodrive.app.audio.playback

import androidx.annotation.OptIn
import androidx.media3.common.C
import androidx.media3.common.PlaybackParameters
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.source.ShuffleOrder.DefaultShuffleOrder
import kotlin.random.Random
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import pl.radiodrive.app.audio.LibraryMediaItems
import pl.radiodrive.app.audio.PlaybackEngineBridge
import pl.radiodrive.app.audio.TrackInspection
import pl.radiodrive.app.audio.youtube.YouTubeAudioEngine
import pl.radiodrive.app.data.EpisodeList
import pl.radiodrive.app.data.EpisodeOrder
import pl.radiodrive.app.data.PlayOrder
import pl.radiodrive.app.data.PodcastCodec
import pl.radiodrive.app.data.QueuedEpisode
import pl.radiodrive.app.model.AppSettings
import pl.radiodrive.app.model.OfflineFolder
import pl.radiodrive.app.model.OfflineTrack
import pl.radiodrive.app.model.PlaybackSource
import pl.radiodrive.app.model.RepeatModeOption

/** Music and podcast episodes: the queue in the local player, its order and what is added to it. */
@OptIn(UnstableApi::class)
internal class QueuePlayback(parts: PlaybackParts) : PlaybackPart(parts) {
    var currentFolder: OfflineFolder? = null
    var currentOfflineQueue: List<OfflineTrack> = emptyList()
    var currentQueueTitle: String = ""

    fun playOfflineFolder(folder: OfflineFolder, startTrackIndex: Int) {
        currentFolder = folder
        playOfflineQueue(folder.displayName, folder.tracks, startTrackIndex)
    }

    fun playOfflineQueue(queueTitle: String, tracks: List<OfflineTrack>, startTrackIndex: Int = 0, startPositionMs: Long = 0L) {
        // an episode with nothing after it (from the history, a bookmark, a shared link) goes on to "Do posłuchania"
        if (saved.currentExtras.podcastContinueQueue && startTrackIndex >= tracks.lastIndex && PodcastCodec.isEpisode(tracks.lastOrNull())) {
            val rest = EpisodeOrder.upcoming(tracks, emptyList(), listenQueueTracks(), emptySet())
            if (rest.isNotEmpty()) return startOfflineQueue(queueTitle, tracks + rest, startTrackIndex, startPositionMs)
        }
        startOfflineQueue(queueTitle, tracks, startTrackIndex, startPositionMs)
    }

    private fun startOfflineQueue(queueTitle: String, tracks: List<OfflineTrack>, startTrackIndex: Int, startPositionMs: Long) {
        lastSession.hasUserInitiatedPlayback = true
        lastSession.restoredEpisodeWaits = false
        trueCrossfade.cancel()
        abLoop.clearAbLoop()
        if (tracks.isEmpty()) {
            PlaybackEngineBridge.updateSnapshot {
                it.copy(errorMessage = "Lista „$queueTitle” nie zawiera plików audio.")
            }
            return
        }
        if (PlaybackEngineBridge.snapshot.value.activeSource == PlaybackSource.AUDIOBOOK) {
            books.persistCurrentAudiobookProgress(force = true)
        }

        radio.stop()
        mediaLibrarySession?.player = sessionLocalPlayer

        currentQueueTitle = queueTitle
        currentOfflineQueue = tracks
        localPlayer.volume = transport.startVolume
        localPlayer.skipSilenceEnabled = false
        books.applyLoudnessGain(0)
        localPlayer.playbackParameters = PlaybackParameters(1.0f)
        applyPlayOrder(currentSettings)

        val safeIndex = startTrackIndex.coerceIn(0, tracks.lastIndex)
        val selected = tracks[safeIndex]
        sound.audiophileProcessor.dspCore.resetMasteringTelemetry()
        sound.audiophileProcessor.dspCore.currentStreamIsLosslessCodec = TrackInspection.isLosslessTrackFilename(selected)
        PlaybackEngineBridge.clearMasteringTelemetry()
        PlaybackEngineBridge.updateSnapshot { snap ->
            snap.copy(
                activeSource = PlaybackSource.OFFLINE,
                queuePlayOrder = emptyList(),
                currentQueueTitle = queueTitle,
                currentQueueTracks = tracks,
                currentQueueIndex = safeIndex,
                currentFolder = PlaybackEngineBridge.cachedFolders.value
                    .firstOrNull { it.uriString == selected.folderUriString } ?: currentFolder,
                currentTrack = selected,
                liveTitle = selected.title,
                liveSubtitle = LibraryMediaItems.trackSubtitle(selected, queueTitle),
                liveArtworkPath = selected.artworkPath,
                playbackSpeed = 1.0f,
                skipSilence = false,
                loudnessGainDb = 0,
                positionMs = 0L,
                durationMs = selected.durationMs,
                errorMessage = null,
                adGuard = snap.adGuard.copy(
                    isStrippingPreRoll = false,
                    isSkippingAd = false,
                    reason = null,
                    secondsRemaining = 0,
                    returnStationName = null
                )
            )
        }
        sound.applyEffectiveDspForActiveSource()

        val items = tracks.map { track -> mediaItems.track(track) }

        // A YouTube episode's speed is set before its stream opens; start positions are in the video's time.
        var startMs = startPositionMs.coerceAtLeast(0L)
        if (episodes.isYouTubeTrack(selected)) {
            val speed = saved.currentExtras.prefsFor(selected.folderUriString.removePrefix(PodcastCodec.FOLDER_PREFIX)).speed
            YouTubeAudioEngine.setSpeed(speed)
            startMs = (startMs / speed).toLong()
        }
        episodes.forgetPause()
        episodes.onEpisodeChosen(selected.uriString)
        localPlayer.setMediaItems(items, safeIndex, startMs)
        shuffleFromCurrent()
        episodes.applyPodcastSpeedIfNeeded()
        localPlayer.prepare()
        localPlayer.play()
        lastSession.persistLastSessionSnapshot(force = true)
    }

    fun jumpToQueueIndex(index: Int, play: Boolean) {
        if (PlaybackEngineBridge.snapshot.value.activeSource == PlaybackSource.OFFLINE &&
            index in currentOfflineQueue.indices
        ) {
            episodes.onEpisodeChosen(currentOfflineQueue[index].uriString)
            localPlayer.seekTo(index, 0L)
            if (play) localPlayer.play()
        }
    }

    fun enqueueTracks(tracks: List<OfflineTrack>, playNext: Boolean) {
        if (tracks.isEmpty()) return
        val src = PlaybackEngineBridge.snapshot.value.activeSource
        if (src != PlaybackSource.OFFLINE || localPlayer.mediaItemCount == 0 || currentOfflineQueue.isEmpty()) {
            // Nothing playing from the library yet: start a fresh queue with these tracks
            playOfflineQueue(if (tracks.size == 1) tracks.first().title else "Kolejka", tracks, 0)
            return
        }
        val insertAt = if (playNext) {
            (localPlayer.currentMediaItemIndex + 1).coerceIn(0, localPlayer.mediaItemCount)
        } else {
            localPlayer.mediaItemCount
        }
        val order = playOrder()
        val nowAt = order.indexOf(localPlayer.currentMediaItemIndex)
        localPlayer.addMediaItems(insertAt, tracks.map { mediaItems.track(it) })
        // shuffled, the player would put them anywhere, also among those already played
        if (order.isNotEmpty()) setPlayOrder(PlayOrder.withNew(order, insertAt, tracks.size, if (playNext) nowAt + 1 else order.size))
        // currentOfflineQueue mirrors the player's playlist indices (also with shuffle on)
        currentOfflineQueue = currentOfflineQueue.toMutableList().apply {
            addAll(insertAt.coerceAtMost(size), tracks)
        }
        publishQueue()
        lastSession.persistLastSessionSnapshot(force = true)
    }

    /** The order the queue plays in while it is shuffled, otherwise empty. */
    fun playOrder(): List<Int> {
        if (!localPlayer.shuffleModeEnabled) return emptyList()
        val order = localPlayer.shuffleOrder
        return generateSequence(order.firstIndex.takeIf { it != C.INDEX_UNSET }) { i -> order.getNextIndex(i).takeIf { it != C.INDEX_UNSET } }.toList()
    }

    private fun setPlayOrder(order: List<Int>) {
        if (order.size == localPlayer.mediaItemCount) localPlayer.setShuffleOrder(DefaultShuffleOrder(order.toIntArray(), Random.nextLong()))
    }

    /** The track that plays starts the shuffled order: left in the middle of it, the ones before it would never play. */
    fun shuffleFromCurrent() {
        if (localPlayer.shuffleModeEnabled && localPlayer.mediaItemCount > 0) {
            setPlayOrder(PlayOrder.shuffled(localPlayer.mediaItemCount, localPlayer.currentMediaItemIndex))
        }
    }

    private fun publishQueue() {
        val index = localPlayer.currentMediaItemIndex.coerceAtLeast(0)
        val order = playOrder()
        PlaybackEngineBridge.updateSnapshot { it.copy(currentQueueTracks = currentOfflineQueue, currentQueueIndex = index, queuePlayOrder = order) }
    }

    /** The list on the screen and the player's own one say the same. */
    private fun canChangeQueue() = PlaybackEngineBridge.snapshot.value.activeSource == PlaybackSource.OFFLINE &&
        currentOfflineQueue.isNotEmpty() && localPlayer.mediaItemCount == currentOfflineQueue.size

    /** Takes [uri] at [index] out of the queue, unless it plays. */
    fun removeFromQueue(index: Int, uri: String) {
        if (!canChangeQueue() || index == localPlayer.currentMediaItemIndex || currentOfflineQueue.getOrNull(index)?.uriString != uri) return
        currentOfflineQueue = currentOfflineQueue.filterIndexed { i, _ -> i != index }
        localPlayer.removeMediaItem(index)
        publishQueue()
    }

    /** Moves [uri] within the order the queue plays in. */
    fun moveInQueue(from: Int, to: Int, uri: String) {
        if (!canChangeQueue() || to !in currentOfflineQueue.indices) return
        val order = playOrder()
        if (currentOfflineQueue.getOrNull(if (order.isEmpty()) from else order.getOrElse(from) { -1 })?.uriString != uri) return
        if (order.isEmpty()) {
            currentOfflineQueue = PlayOrder.moved(currentOfflineQueue, from, to)
            localPlayer.moveMediaItem(from, to)
        } else {
            setPlayOrder(PlayOrder.moved(order, from, to))
        }
        publishQueue()
    }

    /** "Cofnij": [track] back at [index] of the queue, playing as the [position]th. */
    fun putBackInQueue(track: OfflineTrack, index: Int, position: Int) {
        if (!canChangeQueue()) return
        val at = index.coerceIn(0, currentOfflineQueue.size)
        val order = playOrder()
        currentOfflineQueue = currentOfflineQueue.toMutableList().apply { add(at, track) }
        localPlayer.addMediaItem(at, mediaItems.track(track))
        if (order.isNotEmpty()) setPlayOrder(PlayOrder.withNew(order, at, 1, position))
        publishQueue()
    }

    /** Files deleted from the phone, other than the one that plays. */
    fun dropDeleted(uris: Set<String>) {
        val gone = currentOfflineQueue.indices.filter { currentOfflineQueue[it].uriString in uris }
        if (gone.isEmpty()) return
        val inPlayer = localPlayer.mediaItemCount == currentOfflineQueue.size
        currentOfflineQueue = currentOfflineQueue.filterNot { it.uriString in uris }
        if (inPlayer) gone.asReversed().forEach { localPlayer.removeMediaItem(it) }
        publishQueue()
    }

    /** "Losowo" and "Powtarzanie" are for music: with an episode their buttons are not even shown. */
    fun applyPlayOrder(settings: AppSettings) {
        val episode = currentOfflineQueue.isNotEmpty() && currentOfflineQueue.all { PodcastCodec.isPodcastTrack(it) }
        val shuffle = settings.shuffleOffline && !episode
        val turnedOn = shuffle && !localPlayer.shuffleModeEnabled
        localPlayer.shuffleModeEnabled = shuffle
        if (turnedOn) shuffleFromCurrent()
        localPlayer.repeatMode = if (episode) Player.REPEAT_MODE_OFF else mapRepeatMode(settings.repeatMode)
    }

    fun listenQueueTracks(): List<OfflineTrack> =
        library.listenQueue().map { PodcastCodec.toTrack(it.subscription, it.episode) }

    /** "Do posłuchania" changed while an episode plays: what follows it changes too. */
    fun followListenQueue(before: List<QueuedEpisode>) {
        if (!saved.currentExtras.podcastContinueQueue || PlaybackEngineBridge.snapshot.value.activeSource != PlaybackSource.OFFLINE) return
        if (EpisodeList.isQueueTitle(currentQueueTitle)) return
        val index = localPlayer.currentMediaItemIndex
        val played = currentOfflineQueue.take(index + 1)
        if (!PodcastCodec.isPodcastTrack(played.lastOrNull()) || localPlayer.mediaItemCount != currentOfflineQueue.size) return
        val now = currentOfflineQueue.drop(index + 1)
        val next = EpisodeOrder.upcoming(played, now, listenQueueTracks(), before.map { it.audioUrl }.toSet())
        // the next one may be loading already: what stays in place is not touched
        val same = now.zip(next).takeWhile { (a, b) -> a.uriString == b.uriString }.size
        if (same == now.size && same == next.size) return
        val from = index + 1 + same
        localPlayer.replaceMediaItems(from, localPlayer.mediaItemCount, next.drop(same).map { mediaItems.track(it) })
        currentOfflineQueue = played + next
        PlaybackEngineBridge.updateSnapshot { it.copy(currentQueueTracks = currentOfflineQueue, currentQueueIndex = index) }
    }

    fun setRepeatMode(mode: RepeatModeOption) {
        if (PlaybackEngineBridge.snapshot.value.activeSource == PlaybackSource.OFFLINE) {
            applyPlayOrder(currentSettings.copy(repeatMode = mode))
        }
    }

    private fun mapRepeatMode(mode: RepeatModeOption): Int = when (mode) {
        RepeatModeOption.OFF -> Player.REPEAT_MODE_OFF
        RepeatModeOption.ALL -> Player.REPEAT_MODE_ALL
        RepeatModeOption.ONE -> Player.REPEAT_MODE_ONE
    }

    fun setShuffle(enabled: Boolean) {
        if (PlaybackEngineBridge.snapshot.value.activeSource == PlaybackSource.OFFLINE) {
            applyPlayOrder(currentSettings.copy(shuffleOffline = enabled))
        }
    }
}
