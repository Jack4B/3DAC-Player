package pl.radiodrive.app.ui.host

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import pl.radiodrive.app.data.AudiobookSeries
import pl.radiodrive.app.data.EpisodeBookmarks
import pl.radiodrive.app.data.ExtrasSettings
import pl.radiodrive.app.data.OfflineLibraryOrganizer
import pl.radiodrive.app.data.PlaceHistory
import pl.radiodrive.app.data.PodcastCodec
import pl.radiodrive.app.data.SmartLibraryEngine
import pl.radiodrive.app.data.YouTubeChannels
import pl.radiodrive.app.model.Audiobook
import pl.radiodrive.app.model.PlaybackSource
import pl.radiodrive.app.model.PlayerUiState
import pl.radiodrive.app.ui.RadioDriveViewModel
import pl.radiodrive.app.ui.components.CoverTheme
import pl.radiodrive.app.ui.components.step
import pl.radiodrive.app.ui.screens.PlayerPodcastInfo
import pl.radiodrive.app.ui.screens.QueueActions
import pl.radiodrive.app.ui.screens.UnifiedPlayerScreen

/** What the start, the player, the desk and Car Mode all do, with the same touch everywhere. */
internal class PlayerTouch(
    val togglePlayPause: () -> Unit,
    val skipNext: () -> Unit,
    val skipPrevious: () -> Unit,
    val seekByDelta: (Long) -> Unit,
    val toggleFavourite: (() -> Unit)?
)

/** Pages the player leads to; null: there is none for what is playing. */
internal class PlayerLinks(
    val podcast: (() -> Unit)?,
    val album: (() -> Unit)?,
    val book: (() -> Unit)?,
    val equalizer: () -> Unit,
    val fullLyrics: () -> Unit,
    val bookOptions: (Audiobook) -> Unit,
    val settings: () -> Unit
)

@Composable
internal fun PlayerPage(
    viewModel: RadioDriveViewModel,
    state: PlayerUiState,
    extras: ExtrasSettings,
    touch: PlayerTouch,
    links: PlayerLinks,
    liveSpectrum: () -> FloatArray,
    onCollapse: () -> Unit
) {
    val haptics = LocalHapticFeedback.current
    val inlineSyncedLyrics by viewModel.lyrics.inlineSyncedLyrics.collectAsStateWithLifecycle()
    val bookSeries by viewModel.bookSeries.collectAsStateWithLifecycle()
    val podcastLibrary by viewModel.podcastCenter.podcastLibrary.collectAsStateWithLifecycle()
    val episodeBookmarks by viewModel.podcastCenter.episodeBookmarks.collectAsStateWithLifecycle()
    val activeRadioLibraryMatch = remember(state.activeSource, state.liveSubtitle, state.offlineFolders) {
        if (state.activeSource == PlaybackSource.RADIO && state.liveSubtitle.isNotBlank()) {
            SmartLibraryEngine.findOfflineMatchForRadioTrack(
                state.liveSubtitle,
                OfflineLibraryOrganizer.allTracks(state.offlineFolders)
            )
        } else null
    }
    // A podcast episode gets "Opis" and "Podcast" instead of album, lyrics and shuffle.
    val playingTrack = state.currentTrack.takeIf { state.activeSource == PlaybackSource.OFFLINE }
    val playingEpisode = remember(playingTrack?.uriString, podcastLibrary.feeds) {
        viewModel.podcastCenter.podcastEpisodeFor(playingTrack)
    }
    val episodeDetails by viewModel.podcastCenter.details.episodeDetails.collectAsStateWithLifecycle()
    val episodeTranscript by viewModel.podcastCenter.details.transcript.collectAsStateWithLifecycle()
    val playingDetails = playingTrack?.let { episodeDetails[it.uriString] }
    LaunchedEffect(playingTrack?.uriString, playingEpisode != null) {
        if (playingTrack != null && playingEpisode != null) {
            viewModel.podcastCenter.details.loadEpisodeDetails(playingTrack.uriString, playingEpisode.second, playingTrack.durationMs)
        }
    }
    CoverTheme(state) {
        UnifiedPlayerScreen(
            state = state,
            podcastInfo = playingEpisode?.let { (sub, ep) ->
                PlayerPodcastInfo(
                    podcastTitle = sub.title,
                    description = playingDetails?.description?.takeIf { it.isNotBlank() } ?: ep?.description.orEmpty(),
                    pubDateMs = ep?.pubDateMs ?: playingTrack?.lastModified ?: 0L,
                    isSingleVideo = PodcastCodec.isSingleYouTubeVideo(playingTrack),
                    isYouTube = playingTrack != null && YouTubeChannels.isYouTubeAudio(playingTrack.uriString),
                    speed = extras.prefsFor(sub.feedUrl).speed,
                    skipSilence = extras.prefsFor(sub.feedUrl).skipSilence,
                    chapters = ep?.chapters?.takeIf { it.isNotEmpty() } ?: playingDetails?.chapters.orEmpty(),
                    hasTranscript = !ep?.transcriptUrl.isNullOrBlank()
                )
            },
            nextVolume = remember(state.currentAudiobook, bookSeries) {
                state.currentAudiobook?.takeIf { it.isCompleted }?.let { AudiobookSeries.next(it.id, bookSeries) }
            },
            transcript = episodeTranscript?.takeIf { it.audioUrl == playingTrack?.uriString && !it.loading }?.lines,
            onReadDescription = { playingTrack?.let { viewModel.podcastCenter.details.loadWholeDescription(it.uriString) } },
            onLoadTranscript = {
                val url = playingEpisode?.second?.transcriptUrl.orEmpty()
                if (playingTrack != null && url.isNotBlank()) viewModel.podcastCenter.details.loadTranscript(playingTrack.uriString, url)
            },
            episodeBookmarks = playingTrack?.let { EpisodeBookmarks.ofEpisode(episodeBookmarks, it.uriString) }.orEmpty(),
            onAddEpisodeBookmark = viewModel.podcastCenter::addEpisodeBookmark,
            onDeleteEpisodeBookmark = viewModel.podcastCenter::deleteEpisodeBookmark,
            places = remember(extras.places, state.activeSource, playingTrack?.uriString, state.currentAudiobook?.id) {
                PlaceHistory.of(extras.places, playingTrack?.uriString ?: state.currentAudiobook?.id.takeIf { state.activeSource == PlaybackSource.AUDIOBOOK })
            },
            onGoToPlace = { haptics.step(); viewModel.goToPlace(it) },
            voiceLeveling = extras.podcastLeveling,
            onSetVoiceLeveling = viewModel.podcastCenter.settings::setPodcastLeveling,
            onSetPodcastSpeed = { sp ->
                playingEpisode?.first?.feedUrl?.let { url -> viewModel.podcastCenter.setPodcastPrefs(url, extras.prefsFor(url).copy(speed = sp)) }
            },
            onSetPodcastSkipSilence = { on ->
                playingEpisode?.first?.feedUrl?.let { url -> viewModel.podcastCenter.setPodcastPrefs(url, extras.prefsFor(url).copy(skipSilence = on)) }
            },
            // a single shared video has no podcast page to open
            onOpenPodcast = links.podcast.takeIf { playingEpisode != null },
            inlineSyncedLyrics = inlineSyncedLyrics,
            liveSpectrum = liveSpectrum,
            onOpenFullLyrics = links.fullLyrics,
            radioLibraryMatch = activeRadioLibraryMatch,
            onPlayRadioLibraryMatch = viewModel::playOfflineTrackFromRadioMatch,
            onCycleAbLoop = viewModel::cycleAbLoop,
            onCollapse = onCollapse,
            onEnterCarMode = { viewModel.setCarMode(true) },
            onTogglePlayPause = touch.togglePlayPause,
            onSkipNext = touch.skipNext,
            onSkipPrevious = touch.skipPrevious,
            onSeekTo = viewModel::seekTo,
            onSeekDelta = touch.seekByDelta,
            onToggleShuffle = { viewModel.setShuffleOffline(!state.settings.shuffleOffline) },
            onCycleRepeatMode = viewModel::cycleRepeatMode,
            onJumpToQueueIndex = { index, play -> haptics.step(); viewModel.jumpToQueueIndex(index, play) },
            queueActions = QueueActions(
                play = { haptics.step(); viewModel.jumpToQueueIndex(it) },
                remove = viewModel::removeFromQueue,
                move = viewModel::moveInQueue,
                putBack = viewModel::putBackInQueue
            ),
            onOpenEqualizer = links.equalizer,
            onOpenLyrics = viewModel.lyrics::openLyricsForCurrent,
            onOpenCurrentAlbum = links.album,
            onOpenCurrentBookDetail = links.book,
            onToggleCurrentFavorite = touch.toggleFavourite,
            onTriggerManualAdSkip = viewModel::triggerManualAdSkip,
            onCancelAdSkip = viewModel::cancelAdSkipAndReturn,
            onPlayAudiobookChapter = { book, chIdx, posMs ->
                viewModel.playAudiobook(book, chIdx, posMs, applyAutoRewind = false)
            },
            onSetAudiobookSpeed = viewModel::setAudiobookPlaybackSpeed,
            onSetAudiobookAudioFx = viewModel::setAudiobookAudioFx,
            onSetSleepTimerMinutes = viewModel::setSleepTimerMinutes,
            onSleepAtEpisodeChapterEnd = { starts -> playingTrack?.let { viewModel.setSleepAtEpisodeChapterEnd(it.uriString, starts) } },
            onAddBookmark = viewModel::addBookmarkAtCurrentPosition,
            onDeleteBookmark = viewModel::deleteAudiobookBookmark,
            onOpenBookOptions = links.bookOptions,
            onOpenSettings = links.settings,
            onRadioGoLive = viewModel::radioGoLive,
            onRadioSaveSong = viewModel::radioSaveSong,
            onClearRadioHistory = viewModel::clearRadioHistory,
            onSaveHistoryEntryToRadar = viewModel::saveRadioHistoryEntryToRadar,
            onRemoveSavedRadioTrack = viewModel::removeSavedRadioTrack,
            onOpenLyricsForRawTitle = viewModel.lyrics::openLyricsForRawTitle
        )
    }
}
