package pl.radiodrive.app.ui.host

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import pl.radiodrive.app.data.AudiobookSeries
import pl.radiodrive.app.data.LibraryDeleteTarget
import pl.radiodrive.app.data.OfflineLibraryOrganizer
import pl.radiodrive.app.model.Audiobook
import pl.radiodrive.app.model.OfflineGroup
import pl.radiodrive.app.model.PlaybackSource
import pl.radiodrive.app.model.PlayerUiState
import pl.radiodrive.app.ui.RadioDriveViewModel
import pl.radiodrive.app.ui.components.step
import pl.radiodrive.app.ui.screens.AlbumDetailScreen
import pl.radiodrive.app.ui.screens.AudiobookDetailScreen

/** An album, artist or folder; [opened] is kept fresh with the library as it is now. */
@Composable
internal fun AlbumPage(
    viewModel: RadioDriveViewModel,
    state: PlayerUiState,
    opened: OfflineGroup,
    windows: LibraryWindowsState,
    onOpenSubGroup: (OfflineGroup) -> Unit,
    onExpandPlayer: () -> Unit,
    onBack: () -> Unit
) {
    val haptics = LocalHapticFeedback.current
    val info by viewModel.albumDetailInfo.collectAsStateWithLifecycle()
    val allLiveTracksByUri = remember(state.offlineFolders) {
        OfflineLibraryOrganizer.allTracks(state.offlineFolders).associateBy { it.uriString }
    }
    val liveTracks = remember(opened.tracks, allLiveTracksByUri) {
        opened.tracks.mapNotNull { allLiveTracksByUri[it.uriString] }
    }
    val liveSubGroups = remember(opened.subGroups, allLiveTracksByUri) {
        opened.subGroups.mapNotNull { sub ->
            val subLiveTracks = sub.tracks.mapNotNull { allLiveTracksByUri[it.uriString] }
            if (subLiveTracks.isEmpty()) null
            else sub.copy(
                tracks = subLiveTracks,
                artworkPath = subLiveTracks.firstOrNull { it.artworkPath.isNotBlank() }?.artworkPath ?: ""
            )
        }
    }
    val liveArtwork = remember(liveTracks, liveSubGroups) {
        liveTracks.firstOrNull { it.artworkPath.isNotBlank() }?.artworkPath
            ?: liveSubGroups.firstOrNull { it.artworkPath.isNotBlank() }?.artworkPath
            ?: ""
    }
    val liveGroup = remember(opened, liveTracks, liveSubGroups, liveArtwork) {
        opened.copy(
            tracks = liveTracks,
            artworkPath = liveArtwork,
            subGroups = liveSubGroups
        )
    }
    AlbumDetailScreen(
        group = liveGroup,
        albumInfo = info.second,
        isLoadingInfo = info.first,
        state = state,
        onBack = onBack,
        onPlayTrack = { idx ->
            if (liveGroup.tracks.isNotEmpty()) {
                viewModel.playOfflineQueue(liveGroup.title, liveGroup.tracks, idx.coerceIn(0, liveGroup.tracks.lastIndex))
            }
        },
        onShufflePlay = {
            if (liveGroup.tracks.isNotEmpty()) {
                viewModel.setShuffleOffline(true)
                viewModel.playOfflineQueue(liveGroup.title, liveGroup.tracks.shuffled(), 0)
            }
        },
        onToggleFavoriteTrack = { haptics.step(); viewModel.toggleFavoriteTrack(it) },
        onOpenTrackLyrics = { track -> viewModel.lyrics.openLyricsForTrack(track) },
        onOpenSubGroup = onOpenSubGroup,
        onPlaySubGroup = { sub ->
            if (sub.tracks.isNotEmpty()) {
                viewModel.playOfflineQueue("${liveGroup.title} · ${sub.title}", sub.tracks, 0)
            }
        },
        onOpenAlbumOptions = { grp -> windows.albumOptions = grp },
        onDeleteTrack = { track -> windows.delete = LibraryDeleteTarget.SingleTrack(track) },
        onPlayTracksNext = viewModel::playTracksNext,
        onAddTracksToQueue = viewModel::addTracksToQueue,
        onDeleteGroup = { grp -> windows.delete = LibraryDeleteTarget.AlbumOrGroup(grp) },
        onExpandPlayer = onExpandPlayer
    )
}

@Composable
internal fun BookPage(
    viewModel: RadioDriveViewModel,
    state: PlayerUiState,
    book: Audiobook,
    windows: LibraryWindowsState,
    onOpenBook: (Audiobook) -> Unit,
    onExpandPlayer: () -> Unit,
    onBack: () -> Unit
) {
    val info by viewModel.bookDetailInfo.collectAsStateWithLifecycle()
    val bookSeries by viewModel.bookSeries.collectAsStateWithLifecycle()
    AudiobookDetailScreen(
        book = book,
        bookInfo = info.second,
        isLoadingInfo = info.first,
        state = state,
        onBack = onBack,
        onPlayOrResume = {
            val isCurrent = state.activeSource == PlaybackSource.AUDIOBOOK &&
                state.currentAudiobook?.id == book.id
            if (isCurrent) {
                viewModel.togglePlayPause()
            } else if (book.isCompleted) {
                viewModel.playAudiobook(book, 0, 0L, applyAutoRewind = false)
            } else {
                viewModel.playAudiobook(book, book.currentChapterIndex, book.currentPositionMs, true)
            }
        },
        onPlayChapter = { chIdx, posMs ->
            viewModel.playAudiobook(book, chIdx, posMs, applyAutoRewind = false)
        },
        onSaveBookmarkNote = viewModel::updateBookmarkNote,
        onDeleteBookmark = viewModel::deleteAudiobookBookmark,
        onOpenFullPlayer = {
            if (state.activeSource != PlaybackSource.AUDIOBOOK || state.currentAudiobook?.id != book.id) {
                viewModel.playAudiobook(book, book.currentChapterIndex, book.currentPositionMs, true)
            }
            onExpandPlayer()
        },
        onOpenBookOptions = { windows.bookOptions = book.id },
        series = AudiobookSeries.seriesOf(book.id, bookSeries),
        onOpenBook = onOpenBook
    )
}
