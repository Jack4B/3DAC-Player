package pl.radiodrive.app.ui.host

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import pl.radiodrive.app.data.PodcastSubscription
import pl.radiodrive.app.model.Audiobook
import pl.radiodrive.app.model.MainTab
import pl.radiodrive.app.model.OfflineGroup
import pl.radiodrive.app.model.PlayerUiState
import pl.radiodrive.app.ui.RadioDriveViewModel
import pl.radiodrive.app.ui.screens.GlobalSearchActions
import pl.radiodrive.app.ui.screens.GlobalSearchSheet
import pl.radiodrive.app.ui.screens.LibraryFilter

/** The search over everything; it closes itself when a podcast is opened. */
@Composable
internal fun SearchWindow(
    viewModel: RadioDriveViewModel,
    state: PlayerUiState,
    openedFrom: MainTab,
    onOpenGroup: (OfflineGroup) -> Unit,
    onOpenAudiobook: (Audiobook) -> Unit,
    onOpenPodcast: (PodcastSubscription) -> Unit,
    onShowInTab: (LibraryFilter) -> Unit,
    onDismiss: () -> Unit
) {
    val globalQuery by viewModel.search.query.collectAsStateWithLifecycle()
    val globalResults by viewModel.search.results.collectAsStateWithLifecycle()
    val searchActions = GlobalSearchActions(
        playStation = viewModel::playStation,
        openGroup = onOpenGroup,
        playTrack = { track ->
            val folderTracks = state.offlineFolders.firstOrNull { it.uriString == track.folderUriString }?.tracks.orEmpty()
            val queue = folderTracks.ifEmpty { listOf(track) }
            val idx = queue.indexOfFirst { it.uriString == track.uriString }.coerceAtLeast(0)
            viewModel.playOfflineQueue(track.album.ifBlank { track.folderName }, queue, idx)
        },
        openAudiobook = onOpenAudiobook,
        playBookmark = viewModel::playBookmark,
        playPlaylist = { viewModel.playlists.playPlaylist(it) },
        openPodcast = onOpenPodcast,
        playEpisode = viewModel.podcastCenter.play::playPodcastEpisode,
        showInTab = onShowInTab
    )
    GlobalSearchSheet(
        query = globalQuery,
        results = globalResults,
        onQueryChange = viewModel.search::search,
        actions = searchActions,
        onDismiss = onDismiss,
        openedFrom = openedFrom
    )
}
