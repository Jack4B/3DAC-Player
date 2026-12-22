package pl.radiodrive.app.ui

import android.content.Context
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import pl.radiodrive.app.audio.PlaybackEngineBridge
import pl.radiodrive.app.data.LrcParser
import pl.radiodrive.app.data.LyricLine
import pl.radiodrive.app.data.LyricsRepository
import pl.radiodrive.app.data.PodcastCodec
import pl.radiodrive.app.data.YouTubeTrackImport
import pl.radiodrive.app.model.OfflineTrack
import pl.radiodrive.app.model.PlaybackSource
import pl.radiodrive.app.model.PlayerUiState
import pl.radiodrive.app.ui.screens.LyricsUiState

/** Words of songs: the sheet with them, and those that follow the song in the player. */
class LyricsController(
    context: Context,
    private val scope: CoroutineScope,
    private val feedback: MutableStateFlow<String?>,
    private val playerState: () -> PlayerUiState
) {
    private val lyricsRepository = LyricsRepository(context)

    private val _lyricsState = MutableStateFlow(LyricsUiState())
    val lyricsState: StateFlow<LyricsUiState> = _lyricsState.asStateFlow()

    private val _inlineSyncedLyrics = MutableStateFlow<List<LyricLine>>(emptyList())
    val inlineSyncedLyrics: StateFlow<List<LyricLine>> = _inlineSyncedLyrics.asStateFlow()

    private var lastAutoLyricsTrackUri: String? = null

    // Only the latest request may publish its result: a slow response for a previously opened
    // song/album/book must never overwrite the one the user is looking at now.
    private var lyricsJob: Job? = null

    fun openLyricsForCurrent() {
        val st = playerState()
        when (st.activeSource) {
            PlaybackSource.OFFLINE -> {
                val track = st.currentTrack
                if (track != null) {
                    openLyricsForTrack(track, canSeek = true)
                } else {
                    feedback.value = "Najpierw włącz utwór, aby pobrać jego tekst."
                }
            }
            PlaybackSource.RADIO -> {
                val rawTitle = st.liveTitle.trim()
                val stationName = st.currentStation?.name.orEmpty()
                if (rawTitle.isBlank() || rawTitle.equals(stationName, ignoreCase = true)) {
                    _lyricsState.value = LyricsUiState(
                        isOpen = true,
                        isLoading = false,
                        queryTitle = "",
                        queryArtist = "",
                        canSeekToLine = false,
                        error = "Stacja nie przesłała jeszcze tytułu granego utworu (ICY). Możesz wpisać go ręcznie poniżej."
                    )
                } else {
                    val (artist, title) = LrcParser.parseArtistAndTitle(rawTitle)
                    launchLyricsFetch(artist = artist, title = title, album = "", durationMs = 0L, canSeek = false)
                }
            }
            PlaybackSource.AUDIOBOOK -> {
                feedback.value = "Teksty piosenek są dostępne dla radia i muzyki."
            }
        }
    }

    fun openLyricsForTrack(track: OfflineTrack, canSeek: Boolean = false) {
        val isCurrentlyPlayingTrack = playerState().activeSource == PlaybackSource.OFFLINE &&
            playerState().currentTrack?.uriString == track.uriString
        val video = if (PodcastCodec.isSingleYouTubeVideo(track)) {
            YouTubeTrackImport.fromVideo(track.title, track.artist)
        } else null
        val (artist, title) = if (video != null) video.artist to video.title else LrcParser.parseArtistAndTitle(track.title, track.artist)
        launchLyricsFetch(
            artist = artist,
            title = title,
            album = if (video != null) "" else track.album,
            durationMs = track.durationMs,
            canSeek = canSeek || isCurrentlyPlayingTrack,
            localTrackUri = track.uriString
        )
    }

    fun retryLyricsSearch(artist: String, title: String) {
        val canSeek = _lyricsState.value.canSeekToLine
        launchLyricsFetch(artist = artist, title = title, album = "", durationMs = 0L, canSeek = canSeek)
    }

    fun openLyricsForRawTitle(rawTitle: String) {
        val (artist, title) = LrcParser.parseArtistAndTitle(rawTitle)
        launchLyricsFetch(artist = artist, title = title, album = "", durationMs = 0L, canSeek = false)
    }

    fun closeLyrics() {
        _lyricsState.value = _lyricsState.value.copy(isOpen = false)
    }

    private fun launchLyricsFetch(
        artist: String,
        title: String,
        album: String,
        durationMs: Long,
        canSeek: Boolean,
        localTrackUri: String? = null
    ) {
        _lyricsState.value = LyricsUiState(
            isOpen = true,
            isLoading = true,
            queryTitle = title,
            queryArtist = artist,
            canSeekToLine = canSeek,
            result = null,
            error = null
        )
        val playing = playerState().currentTrack?.uriString?.takeIf { canSeek && playerState().activeSource == PlaybackSource.OFFLINE }
        lyricsJob?.cancel()
        lyricsJob = scope.launch {
            val res = lyricsRepository.fetchLyrics(
                rawTitle = title,
                rawArtist = artist,
                albumName = album,
                durationMs = durationMs,
                localTrackUri = localTrackUri
            )
            // found by hand for the song playing now: the player and the full screen use it too
            if (playing != null && playing == lastAutoLyricsTrackUri && !res?.syncedLines.isNullOrEmpty()) {
                _inlineSyncedLyrics.value = res.syncedLines
            }
            _lyricsState.value = _lyricsState.value.copy(
                isLoading = false,
                result = res,
                error = if (res == null) "Nie znaleziono tekstu dla „$title”. Spróbuj poprawić tytuł lub artystę." else null
            )
        }
    }

    fun observeAutoInlineLyrics() {
        var inlineFetchJob: Job? = null
        scope.launch {
            PlaybackEngineBridge.snapshot.collect { snap ->
                // Podcast episodes have no song lyrics; a single YouTube video (music video) may.
                val wantsLyrics = snap.currentTrack != null &&
                    (!PodcastCodec.isPodcastTrack(snap.currentTrack) ||
                        PodcastCodec.isSingleYouTubeVideo(snap.currentTrack))
                if (snap.activeSource == PlaybackSource.OFFLINE && snap.currentTrack != null && wantsLyrics) {
                    val track = snap.currentTrack
                    if (track.uriString != lastAutoLyricsTrackUri) {
                        lastAutoLyricsTrackUri = track.uriString
                        _inlineSyncedLyrics.value = emptyList()
                        inlineFetchJob?.cancel()
                        // "Artist - Song (Official Video)" -> artist and song, as LRCLIB knows them
                        val song = if (PodcastCodec.isSingleYouTubeVideo(track)) {
                            YouTubeTrackImport.fromVideo(track.title, track.artist)
                        } else null
                        inlineFetchJob = launch {
                            val res = lyricsRepository.fetchLyrics(
                                rawTitle = song?.title ?: track.title,
                                rawArtist = song?.artist ?: track.artist,
                                albumName = if (song != null) "" else track.album,
                                durationMs = track.durationMs,
                                localTrackUri = track.uriString
                            )
                            if (lastAutoLyricsTrackUri == track.uriString) {
                                _inlineSyncedLyrics.value = res?.syncedLines.orEmpty()
                            }
                        }
                    }
                } else if (lastAutoLyricsTrackUri != null || _inlineSyncedLyrics.value.isNotEmpty()) {
                    inlineFetchJob?.cancel()
                    lastAutoLyricsTrackUri = null
                    _inlineSyncedLyrics.value = emptyList()
                }
            }
        }
    }
}
