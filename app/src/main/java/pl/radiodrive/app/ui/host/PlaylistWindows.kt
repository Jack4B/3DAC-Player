package pl.radiodrive.app.ui.host

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import kotlinx.coroutines.launch
import pl.radiodrive.app.data.PlaylistCodec
import pl.radiodrive.app.ui.RadioDriveViewModel
import pl.radiodrive.app.ui.screens.PlaylistActions
import pl.radiodrive.app.ui.screens.YouTubeImportSheet

/** What playlists can do, with the file pickers for M3U. */
@Composable
internal fun rememberPlaylistActions(viewModel: RadioDriveViewModel, onImportYouTube: () -> Unit): PlaylistActions {
    val context = LocalContext.current
    var pendingPlaylistExportId by rememberSaveable { mutableStateOf<String?>(null) }
    val playlistExportLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("audio/x-mpegurl")
    ) { uri ->
        val id = pendingPlaylistExportId
        pendingPlaylistExportId = null
        if (uri != null && id != null) viewModel.playlists.exportPlaylistM3u(id, uri)
    }
    val playlistImportLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) {
            viewModel.playlists.importPlaylistM3u(uri, context.displayName(uri))
        }
    }
    return remember {
        PlaylistActions(
            create = viewModel.playlists::createPlaylist,
            addTracks = viewModel.playlists::addTracksToPlaylist,
            play = viewModel.playlists::playPlaylist,
            removeEntry = viewModel.playlists::removePlaylistEntry,
            moveEntry = viewModel.playlists::movePlaylistEntry,
            rename = viewModel.playlists::renamePlaylist,
            delete = viewModel.playlists::deletePlaylist,
            exportM3u = { id ->
                val name = (viewModel.playlists.playlists.value + viewModel.playlists.smartPlaylists.value).firstOrNull { it.id == id }?.name ?: "playlista"
                pendingPlaylistExportId = id
                playlistExportLauncher.launch("${name.replace(Regex("[\\\\/:*?\"<>|]"), "_")}.m3u8")
            },
            importM3u = {
                playlistImportLauncher.launch(arrayOf("audio/x-mpegurl", "audio/mpegurl", "application/vnd.apple.mpegurl", "text/plain", "application/octet-stream"))
            },
            resolveEach = { p -> PlaylistCodec.resolveEach(p.entries, viewModel.libraryTracksSnapshot()) },
            importYouTube = onImportYouTube
        )
    }
}

/** "Import z YouTube": the songs of a playlist matched to the library. */
@Composable
internal fun YouTubeImportWindow(viewModel: RadioDriveViewModel, text: String, onTextChange: (String) -> Unit, onDismiss: () -> Unit) {
    val context = LocalContext.current
    val youTubeImportState by viewModel.youTubeImport.youTubeImport.collectAsStateWithLifecycle()
    val youTubeCsvLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) {
            viewModel.youTubeImport.importYouTubeCsv(uri, context.displayName(uri))
        }
    }
    YouTubeImportSheet(
        state = youTubeImportState,
        initialText = text,
        onMatchText = { typed ->
            onTextChange(typed)
            viewModel.youTubeImport.importYouTubeText(typed)
        },
        onPickCsv = {
            youTubeCsvLauncher.launch(arrayOf("text/csv", "text/comma-separated-values", "text/plain", "application/vnd.ms-excel", "application/octet-stream"))
        },
        onSave = { name, skipped ->
            viewModel.youTubeImport.saveYouTubeImport(name, skipped)
            onTextChange("")
            onDismiss()
        },
        onReset = viewModel.youTubeImport::clearYouTubeImport,
        onDismiss = onDismiss
    )
}
