package pl.radiodrive.app.ui.host

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.Composable
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import pl.radiodrive.app.data.ExtrasSettings
import pl.radiodrive.app.data.LibraryDeleteTarget
import pl.radiodrive.app.data.OfflineLibraryOrganizer
import pl.radiodrive.app.model.OfflineGroup
import pl.radiodrive.app.model.OfflineSortOrder
import pl.radiodrive.app.model.PlayerUiState
import pl.radiodrive.app.ui.RadioDriveViewModel
import pl.radiodrive.app.ui.components.LibraryDeleteConfirmDialog
import pl.radiodrive.app.ui.screens.AlbumOptionsSheet
import pl.radiodrive.app.ui.screens.AudiobookOptionsSheet
import pl.radiodrive.app.ui.screens.CoverSearchAndCropDialog
import pl.radiodrive.app.ui.screens.LibraryAuditSheet
import pl.radiodrive.app.ui.screens.TagEditorSheet

/** The windows about one book, album or song: options, cover, deleting. */
@Stable
internal class LibraryWindowsState(bookOptions: MutableState<String?>, bookCover: MutableState<String?>) {
    /** Id of the audiobook whose options are open. */
    var bookOptions by bookOptions
    var bookCover by bookCover
    var albumOptions by mutableStateOf<OfflineGroup?>(null)
    var albumCover by mutableStateOf<OfflineGroup?>(null)
    var delete by mutableStateOf<LibraryDeleteTarget?>(null)
}

@Composable
internal fun rememberLibraryWindows(): LibraryWindowsState {
    val options = rememberSaveable { mutableStateOf<String?>(null) }
    val cover = rememberSaveable { mutableStateOf<String?>(null) }
    return remember(options, cover) { LibraryWindowsState(options, cover) }
}

/** [onDeleted]: the page of what is being deleted has to close. */
@Composable
internal fun LibraryWindows(viewModel: RadioDriveViewModel, windows: LibraryWindowsState, state: PlayerUiState, extras: ExtrasSettings, onDeleted: (LibraryDeleteTarget) -> Unit) {
    val coverSearch by viewModel.covers.coverSearch.collectAsStateWithLifecycle()
    val galleryCoverPicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.GetContent()
    ) { uri ->
        if (uri != null) {
            viewModel.covers.loadGalleryCoverForCrop(uri)
        }
    }
    val optionsAudiobook = windows.bookOptions?.let { id -> state.audiobooks.firstOrNull { it.id == id } }
    val coverEditAudiobook = windows.bookCover?.let { id -> state.audiobooks.firstOrNull { it.id == id } }
    optionsAudiobook?.let { book ->
        AudiobookOptionsSheet(
            book = book,
            onDismiss = { windows.bookOptions = null },
            onSearchCoverOnline = {
                viewModel.covers.resetCoverSearchState()
                windows.bookCover = book.id
            },
            onPickCoverGallery = {
                viewModel.covers.resetCoverSearchState()
                windows.bookCover = book.id
                galleryCoverPicker.launch("image/*")
            },
            onToggleCompleted = { viewModel.setAudiobookCompleted(book.id, !book.isCompleted) },
            onRenameBook = { t, a -> viewModel.renameAudiobook(book.id, t, a) },
            onResetProgress = { viewModel.resetAudiobookProgress(book.id) },
            onClearCover = { viewModel.covers.clearAudiobookCover(book.id) },
            onDeleteBook = { windows.delete = LibraryDeleteTarget.AudiobookItem(book) },
            seriesChoice = extras.bookSeries[book.id],
            onSetSeries = { viewModel.settings.setBookSeries(book.id, it) },
            onSplitBySilence = { viewModel.bookSplitter.split(book) },
            onJoinParts = { viewModel.bookSplitter.join(book) }
        )
    }

    windows.delete?.let { target ->
        LibraryDeleteConfirmDialog(
            target = target,
            onConfirm = { scope ->
                viewModel.deleteLibraryTarget(target, scope)
                onDeleted(target)
                windows.delete = null
            },
            onDismiss = { windows.delete = null }
        )
    }

    coverEditAudiobook?.let { book ->
        CoverSearchAndCropDialog(
            book = book,
            searchState = coverSearch,
            pendingCropBitmap = coverSearch.pendingCropBitmap,
            isLoadingBitmap = coverSearch.isLoadingBitmap,
            onSearch = viewModel.covers::searchBookCovers,
            onPickGallery = { galleryCoverPicker.launch("image/*") },
            onSelectCandidate = viewModel.covers::downloadCoverForCrop,
            onSelectRawImageUrl = viewModel.covers::downloadRawImageUrlForCrop,
            onBackToSearch = viewModel.covers::clearPendingCropBitmap,
            onSaveCropped = { bmp, l, t, w, h ->
                viewModel.covers.saveCroppedBookCover(book.id, bmp, l, t, w, h)
                windows.bookCover = null
            },
            onDismiss = {
                viewModel.covers.resetCoverSearchState()
                windows.bookCover = null
            }
        )
    }

    windows.albumOptions?.let { group ->
        AlbumOptionsSheet(
            group = group,
            onDismiss = { windows.albumOptions = null },
            onSearchCoverOnline = {
                viewModel.covers.resetCoverSearchState()
                windows.bookCover = null
                windows.albumCover = group
            },
            onPickCoverGallery = {
                viewModel.covers.resetCoverSearchState()
                windows.bookCover = null
                windows.albumCover = group
                galleryCoverPicker.launch("image/*")
            },
            onClearCover = { viewModel.covers.clearAlbumCover(group) },
            onDeleteGroup = { windows.delete = LibraryDeleteTarget.AlbumOrGroup(group) },
            onPlayNext = { viewModel.playTracksNext(group.tracks) },
            onAddToQueue = { viewModel.addTracksToQueue(group.tracks) }
        )
    }

    windows.albumCover?.let { group ->
        val albumInitialQuery = remember(group.id) {
            val distinctArtists = group.tracks
                .map { it.artist.trim() }
                .filter { it.isNotBlank() && !it.equals("Nieznany wykonawca", ignoreCase = true) }
                .distinctBy { it.lowercase() }
            val singleArtist = if (distinctArtists.size in 1..2) distinctArtists.first() else ""
            listOf(singleArtist, group.title)
                .filter { it.isNotBlank() }
                .joinToString(" ")
        }
        CoverSearchAndCropDialog(
            targetKey = "album:${group.id}",
            initialQuery = albumInitialQuery,
            searchPlaceholder = "Nazwa płyty / wykonawca...",
            searchState = coverSearch,
            pendingCropBitmap = coverSearch.pendingCropBitmap,
            isLoadingBitmap = coverSearch.isLoadingBitmap,
            onSearch = viewModel.covers::searchAlbumCovers,
            onPickGallery = { galleryCoverPicker.launch("image/*") },
            onSelectCandidate = viewModel.covers::downloadCoverForCrop,
            onSelectRawImageUrl = viewModel.covers::downloadRawImageUrlForCrop,
            onBackToSearch = viewModel.covers::clearPendingCropBitmap,
            onSaveCropped = { bmp, l, t, w, h ->
                viewModel.covers.saveCroppedAlbumCover(group, bmp, l, t, w, h)
                windows.albumCover = null
            },
            onDismiss = {
                viewModel.covers.resetCoverSearchState()
                windows.albumCover = null
            }
        )
    }
    val tagEdit by viewModel.tagEdit.collectAsStateWithLifecycle()
    tagEdit?.let { st ->
        TagEditorSheet(
            track = st.track,
            tags = st.tags,
            busy = st.busy,
            error = st.error,
            onSave = viewModel::saveTags,
            onDismiss = viewModel::closeTagEditor
        )
    }
    val auditReport by viewModel.libraryAudit.collectAsStateWithLifecycle()
    val auditOpen by viewModel.libraryAuditOpen.collectAsStateWithLifecycle()
    if (auditOpen) {
        LibraryAuditSheet(
            report = auditReport,
            onEditTags = viewModel::openTagEditor,
            onDeleteTrack = { windows.delete = LibraryDeleteTarget.SingleTrack(it) },
            onFixArtwork = { album ->
                val all = OfflineLibraryOrganizer.allTracks(state.offlineFolders)
                val first = album.tracks.first().uriString
                val group = OfflineLibraryOrganizer.groupByAlbums(all, OfflineSortOrder.NAME_ASC)
                    .flatMap { g -> listOf(g) + g.subGroups }
                    .firstOrNull { g -> g.tracks.any { it.uriString == first } }
                if (group != null) windows.albumOptions = group
                else viewModel.showFeedback("Ten album nie ma tagu albumu: najpierw uzupełnij tagi.")
            },
            onDismiss = viewModel::closeLibraryAudit
        )
    }
}
