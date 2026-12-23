package pl.radiodrive.app.audio.playback

import androidx.annotation.OptIn
import androidx.media3.common.PlaybackParameters
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import kotlin.math.abs
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.takeWhile
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import pl.radiodrive.app.audio.LibraryMediaItems
import pl.radiodrive.app.audio.PlaybackEngineBridge
import pl.radiodrive.app.audio.youtube.YouTubeAudioEngine
import pl.radiodrive.app.data.ListenNext
import pl.radiodrive.app.data.OfflineLibraryOrganizer
import pl.radiodrive.app.data.PodcastCodec
import pl.radiodrive.app.data.QueuedEpisode
import pl.radiodrive.app.data.RecentKind
import pl.radiodrive.app.data.RecentPlay
import pl.radiodrive.app.model.AppSettings
import pl.radiodrive.app.model.LastSessionState
import pl.radiodrive.app.model.PlaybackSource
import pl.radiodrive.app.model.RadioStation

/**
 * Where listening was left: saved as it goes on, put back after the app is opened, and gone on with
 * when only "play" is pressed (car, headset, tile).
 */
@OptIn(UnstableApi::class)
internal class LastSession(parts: PlaybackParts) : PlaybackPart(parts) {
    var hasUserInitiatedPlayback = false
    var hasRestoredLastSession = false

    /** The restored episode has not played yet: closing the app must not count as listening to it. */
    var restoredEpisodeWaits = false

    private var lastPersistedSessionKey: String = ""
    private var lastRecentId = ""
    private var lastRecentPositionMs = -1L

    /**
     * Restores the exact last listening state (Radio station, Offline FLAC/MP3 track + position,
     * or Audiobook chapter + position) on cold app launch so the user picks up right where they left off.
     */
    fun observeAndRestoreLastSession() {
        serviceScope.launch {
            combine(
                app.preferencesRepository.lastSessionFlow,
                PlaybackEngineBridge.cachedFolders,
                PlaybackEngineBridge.cachedAudiobooks
            ) { session, folders, allBooks ->
                Triple(session, folders, allBooks)
            }.takeWhile { !hasRestoredLastSession && !hasUserInitiatedPlayback }.collect { (session, folders, allBooks) ->
                if (session == null) return@collect
                val settings = app.preferencesRepository.settingsFlow.first()
                if (!settings.resumeLastSessionOnStart) {
                    hasRestoredLastSession = true
                    return@collect
                }

                when (session.source) {
                    PlaybackSource.RADIO -> {
                        val st = radio.stations.firstOrNull { it.id == session.stationId }
                            ?: radio.stations.firstOrNull() ?: return@collect
                        hasRestoredLastSession = true
                        radio.current = st
                        PlaybackEngineBridge.updateSnapshot { snap ->
                            snap.copy(
                                activeSource = PlaybackSource.RADIO,
                                currentStation = st,
                                liveTitle = st.name,
                                liveSubtitle = st.subtitle,
                                liveArtworkPath = st.faviconUrl
                            )
                        }
                        if (settings.autoPlayOnStartup) {
                            transport.playStation(st)
                        }
                    }
                    PlaybackSource.OFFLINE -> {
                        if (PodcastCodec.isEpisodeUrl(session.trackUri)) {
                            restoreEpisode(session, settings)
                            return@collect
                        }
                        if (folders.isEmpty()) return@collect // Wait for SQLite cache load (<15ms)
                        val allTracks = OfflineLibraryOrganizer.allTracks(folders)
                        val targetTrack = allTracks.firstOrNull { it.uriString == session.trackUri }
                            ?: return@collect
                        hasRestoredLastSession = true

                        val sameAlbum = if (targetTrack.album.isNotBlank()) {
                            allTracks.filter { it.album.equals(targetTrack.album, ignoreCase = true) }
                        } else emptyList()
                        val folderTracks = folders.firstOrNull { it.uriString == targetTrack.folderUriString }?.tracks.orEmpty()
                        val tracks = when {
                            sameAlbum.size >= 2 && (session.queueTitle.isBlank() || session.queueTitle.equals(targetTrack.album, ignoreCase = true)) -> sameAlbum
                            folderTracks.isNotEmpty() -> folderTracks
                            else -> listOf(targetTrack)
                        }
                        val safeIdx = tracks.indexOfFirst { it.uriString == targetTrack.uriString }.coerceAtLeast(0)
                        val safePos = session.positionMs.coerceIn(0L, targetTrack.durationMs.takeIf { it > 0L } ?: Long.MAX_VALUE)
                        val queueTitle = session.queueTitle.ifBlank { targetTrack.album.ifBlank { targetTrack.folderName } }

                        queue.currentQueueTitle = queueTitle
                        queue.currentOfflineQueue = tracks
                        mediaLibrarySession?.player = sessionLocalPlayer
                        PlaybackEngineBridge.updateSnapshot { snap ->
                            snap.copy(
                                activeSource = PlaybackSource.OFFLINE,
                                currentQueueTitle = queueTitle,
                                currentQueueTracks = tracks,
                                currentQueueIndex = safeIdx,
                                currentFolder = folders.firstOrNull { it.uriString == targetTrack.folderUriString },
                                currentTrack = targetTrack,
                                liveTitle = targetTrack.title,
                                liveSubtitle = LibraryMediaItems.trackSubtitle(targetTrack, queueTitle),
                                liveArtworkPath = targetTrack.artworkPath,
                                positionMs = safePos,
                                durationMs = targetTrack.durationMs
                            )
                        }
                        sound.applyEffectiveDspForActiveSource()
                        sound.updateGpsRoadNoiseTracker()
                        queue.applyPlayOrder(settings)
                        localPlayer.setMediaItems(tracks.map { mediaItems.track(it) }, safeIdx, safePos)
                        queue.shuffleFromCurrent()
                        localPlayer.prepare()
                        if (settings.autoPlayOnStartup) {
                            localPlayer.play()
                        }
                    }
                    PlaybackSource.AUDIOBOOK -> {
                        if (allBooks.isEmpty()) return@collect // Wait for SQLite cache load (<15ms)
                        val book = allBooks.firstOrNull { it.id == session.audiobookId }
                            ?: allBooks.firstOrNull { it.isStarted }
                            ?: return@collect
                        if (book.chapters.isEmpty()) return@collect
                        hasRestoredLastSession = true

                        val safeIdx = session.chapterIndex.coerceIn(0, book.chapters.lastIndex)
                        val activeChapter = book.chapters[safeIdx]
                        val safePos = session.positionMs.coerceIn(0L, activeChapter.durationMs.takeIf { it > 0L } ?: Long.MAX_VALUE)

                        books.currentAudiobook = book
                        books.currentAudiobookSpeed = book.playbackSpeed.coerceIn(0.6f, 2.5f)
                        books.currentSkipSilence = book.skipSilence
                        books.currentLoudnessGainDb = book.loudnessGainDb
                        mediaLibrarySession?.player = sessionLocalPlayer
                        PlaybackEngineBridge.updateSnapshot { snap ->
                            snap.copy(
                                activeSource = PlaybackSource.AUDIOBOOK,
                                currentAudiobook = book,
                                currentChapterIndex = safeIdx,
                                playbackSpeed = books.currentAudiobookSpeed,
                                skipSilence = books.currentSkipSilence,
                                loudnessGainDb = books.currentLoudnessGainDb,
                                liveTitle = book.title,
                                liveSubtitle = "${book.author} · ${activeChapter.title}",
                                liveArtworkPath = book.artworkPath,
                                positionMs = safePos,
                                durationMs = activeChapter.durationMs
                            )
                        }
                        sound.applyEffectiveDspForActiveSource()
                        sound.updateGpsRoadNoiseTracker()
                        localPlayer.shuffleModeEnabled = false
                        localPlayer.repeatMode = Player.REPEAT_MODE_OFF
                        localPlayer.skipSilenceEnabled = books.currentSkipSilence
                        localPlayer.playbackParameters = PlaybackParameters(books.currentAudiobookSpeed)
                        val items = book.chapters.map { ch -> mediaItems.chapter(book, ch) }
                        localPlayer.setMediaItems(items, safeIdx, safePos)
                        localPlayer.prepare()
                        books.applyLoudnessGain(books.currentLoudnessGainDb)
                        if (settings.autoPlayOnStartup) {
                            localPlayer.play()
                        }
                    }
                }
            }
        }
    }

    /** The queue "Słuchaj dalej" goes on with after the app was closed, the last episode first. */
    suspend fun episodesAfterRestart(session: LastSessionState): List<QueuedEpisode> {
        saved.loadPodcastState()
        // reads the saved feeds
        val next = withContext(Dispatchers.IO) { library.listenNext() }
        return ListenNext.afterRestart(session.trackUri, next, saved.cachedRecentPlays, saved.cachedPodcastProgress)
    }

    /**
     * The last episode waits in the player where it was left, with what follows it. Nothing is
     * loaded until play is pressed, so opening the app uses no data and starts no YouTube page.
     */
    private suspend fun restoreEpisode(session: LastSessionState, settings: AppSettings) {
        val eps = episodesAfterRestart(session)
        if (hasRestoredLastSession || hasUserInitiatedPlayback) return
        val first = eps.firstOrNull() ?: return
        hasRestoredLastSession = true
        val tracks = eps.map { PodcastCodec.toTrack(it.subscription, it.episode) }
        val startMs = saved.episodeStartMs(first.subscription.feedUrl, first.episode)
        val title = ListenNext.TITLE
        if (settings.autoPlayOnStartup) {
            queue.playOfflineQueue(title, tracks, 0, startMs)
            return
        }
        val track = tracks.first()
        val speed = saved.currentExtras.prefsFor(first.subscription.feedUrl).speed
        val youTube = episodes.isYouTubeTrack(track)
        if (youTube) YouTubeAudioEngine.setSpeed(speed)
        val playerMs = if (youTube) (startMs / speed).toLong() else startMs
        restoredEpisodeWaits = true
        queue.currentQueueTitle = title
        queue.currentOfflineQueue = tracks
        mediaLibrarySession?.player = sessionLocalPlayer
        PlaybackEngineBridge.updateSnapshot { snap ->
            snap.copy(
                activeSource = PlaybackSource.OFFLINE,
                currentQueueTitle = title,
                currentQueueTracks = tracks,
                currentQueueIndex = 0,
                currentTrack = track,
                liveTitle = track.title,
                liveSubtitle = LibraryMediaItems.trackSubtitle(track, title),
                liveArtworkPath = track.artworkPath,
                positionMs = playerMs,
                durationMs = if (youTube) (track.durationMs / speed).toLong() else track.durationMs
            )
        }
        sound.applyEffectiveDspForActiveSource()
        sound.updateGpsRoadNoiseTracker()
        queue.applyPlayOrder(settings)
        localPlayer.setMediaItems(tracks.map { mediaItems.track(it) }, 0, playerMs)
        episodes.applyPodcastSpeedIfNeeded()
    }

    fun persistLastSessionSnapshot(force: Boolean = false) {
        val snap = PlaybackEngineBridge.snapshot.value
        if (restoredEpisodeWaits && snap.activeSource == PlaybackSource.OFFLINE) return
        val state = when (snap.activeSource) {
            PlaybackSource.RADIO -> {
                val stId = radio.current?.id ?: snap.currentStation?.id ?: return
                LastSessionState(source = PlaybackSource.RADIO, stationId = stId)
            }
            PlaybackSource.OFFLINE -> {
                val track = queue.currentOfflineQueue.getOrNull(localPlayer.currentMediaItemIndex) ?: snap.currentTrack ?: return
                // the episode's own time (unaffected by YouTube ads and scaled speed)
                val pos = episodes.currentMediaPositionMs(track)
                LastSessionState(
                    source = PlaybackSource.OFFLINE,
                    queueTitle = queue.currentQueueTitle.ifBlank { snap.currentQueueTitle },
                    trackUri = track.uriString,
                    positionMs = pos
                )
            }
            PlaybackSource.AUDIOBOOK -> {
                val book = books.currentAudiobook ?: snap.currentAudiobook ?: return
                val chIdx = localPlayer.currentMediaItemIndex.coerceIn(0, book.chapters.lastIndex.coerceAtLeast(0))
                val pos = localPlayer.currentPosition.coerceAtLeast(0L)
                LastSessionState(
                    source = PlaybackSource.AUDIOBOOK,
                    audiobookId = book.id,
                    chapterIndex = chIdx,
                    positionMs = pos
                )
            }
        }
        val key = "${state.source}:${state.stationId}:${state.trackUri}:${state.audiobookId}:${state.chapterIndex}:${state.positionMs / 2000L}"
        if (!force && key == lastPersistedSessionKey) return
        lastPersistedSessionKey = key
        recordRecentPlay(state, force)
        // App-wide scope: onDestroy() cancels serviceScope right after the final save.
        app.applicationScope.launch {
            app.preferencesRepository.saveLastSession(state)
        }
    }

    /**
     * "Ostatnio odtwarzane": the same moments as the last session, as a list across sources.
     * Written when the item changes, on pause/stop, and otherwise every ~15 s of playback.
     */
    private fun recordRecentPlay(state: LastSessionState, force: Boolean) {
        val snap = PlaybackEngineBridge.snapshot.value
        val now = System.currentTimeMillis()
        val entry = when (state.source) {
            PlaybackSource.RADIO -> {
                val st = radio.current ?: snap.currentStation ?: return
                RecentPlay(
                    kind = RecentKind.RADIO,
                    title = st.name,
                    subtitle = "Radio",
                    artwork = st.faviconUrl,
                    playedAtMs = now,
                    stationId = st.id
                )
            }
            PlaybackSource.OFFLINE -> {
                val track = queue.currentOfflineQueue.getOrNull(localPlayer.currentMediaItemIndex) ?: snap.currentTrack ?: return
                val duration = episodes.currentMediaDurationMs(track)
                if (PodcastCodec.isPodcastTrack(track)) {
                    RecentPlay(
                        kind = RecentKind.PODCAST,
                        title = track.title,
                        subtitle = track.artist,
                        artwork = track.artworkPath,
                        positionMs = state.positionMs,
                        durationMs = duration,
                        playedAtMs = now,
                        trackUri = track.uriString,
                        feedUrl = PodcastCodec.feedUrlOf(track).orEmpty()
                    )
                } else {
                    RecentPlay(
                        kind = RecentKind.MUSIC,
                        title = state.queueTitle.ifBlank { track.album.ifBlank { track.title } },
                        subtitle = listOf(track.title, track.artist).filter { it.isNotBlank() }.joinToString(" · "),
                        artwork = track.artworkPath,
                        positionMs = state.positionMs,
                        durationMs = duration,
                        playedAtMs = now,
                        trackUri = track.uriString,
                        queueTitle = state.queueTitle
                    )
                }
            }
            PlaybackSource.AUDIOBOOK -> {
                val book = books.currentAudiobook ?: snap.currentAudiobook ?: return
                val chapter = book.chapters.getOrNull(state.chapterIndex)
                RecentPlay(
                    kind = RecentKind.AUDIOBOOK,
                    title = book.title,
                    subtitle = listOfNotNull(book.author.takeIf { it.isNotBlank() }, chapter?.title).joinToString(" · "),
                    artwork = book.artworkPath,
                    positionMs = state.positionMs,
                    durationMs = localPlayer.duration.takeIf { it > 0L } ?: 0L,
                    playedAtMs = now,
                    audiobookId = book.id,
                    chapterIndex = state.chapterIndex
                )
            }
        }
        val moved = abs(entry.positionMs - lastRecentPositionMs) >= 15_000L
        if (!force && entry.id == lastRecentId && !moved) return
        lastRecentId = entry.id
        lastRecentPositionMs = entry.positionMs
        app.applicationScope.launch { app.preferencesRepository.upsertRecentPlay(entry) }
    }

    fun resumePlayback() {
        serviceScope.launch { resumeLastSession() }
    }

    suspend fun resumeLastSession() {
        if (transport.isAnythingPlaying() || transport.isAnythingStarting()) return
        val snap = PlaybackEngineBridge.snapshot.value
        val hasLoadedState = when (snap.activeSource) {
            PlaybackSource.RADIO -> radioPlayer.mediaItemCount > 0 || radio.current != null
            else -> localPlayer.mediaItemCount > 0
        }
        if (hasRestoredLastSession || hasLoadedState) {
            transport.togglePlayPause()
            return
        }
        val session = app.preferencesRepository.lastSessionFlow.first()
        when (session?.source) {
            PlaybackSource.OFFLINE -> {
                if (PodcastCodec.isEpisodeUrl(session.trackUri)) {
                    // a podcast is not in the music library: go on with it and with what follows it
                    if (starter.playEpisodes(episodesAfterRestart(session))) return
                }
                val folders = withTimeoutOrNull(5_000L) {
                    PlaybackEngineBridge.cachedFolders.first { it.isNotEmpty() }
                }.orEmpty()
                val allTracks = OfflineLibraryOrganizer.allTracks(folders)
                val target = allTracks.firstOrNull { it.uriString == session.trackUri }
                if (target == null) {
                    playLastStation()
                    return
                }
                val folderTracks = folders.firstOrNull { it.uriString == target.folderUriString }?.tracks.orEmpty()
                val tracks = folderTracks.ifEmpty { listOf(target) }
                val idx = tracks.indexOfFirst { it.uriString == target.uriString }.coerceAtLeast(0)
                val title = session.queueTitle.ifBlank { target.album.ifBlank { target.folderName } }
                queue.playOfflineQueue(title, tracks, idx)
                if (session.positionMs > 0L) localPlayer.seekTo(idx, session.positionMs)
            }
            PlaybackSource.AUDIOBOOK -> {
                val allBooks = withTimeoutOrNull(5_000L) {
                    PlaybackEngineBridge.cachedAudiobooks.first { it.isNotEmpty() }
                }.orEmpty()
                val book = allBooks.firstOrNull { it.id == session.audiobookId && it.chapters.isNotEmpty() }
                if (book != null) books.playAudiobook(book) else books.resumeLatestAudiobook()
            }
            else -> playLastStation()
        }
    }

    fun playLastStation() {
        serviceScope.launch { lastStation()?.let(transport::playStation) }
    }

    suspend fun lastStation(): RadioStation? {
        val lastId = app.preferencesRepository.lastSessionFlow.first()?.stationId.orEmpty()
        return radio.current
            ?: radio.stations.firstOrNull { it.id == lastId }
            ?: radio.stations.firstOrNull { it.id == currentSettings.defaultStationId }
            ?: radio.stations.firstOrNull()
    }
}
