package pl.radiodrive.app.ui

import android.graphics.Bitmap
import android.net.Uri
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import pl.radiodrive.app.RadioDriveApp
import pl.radiodrive.app.audio.PlaybackEngineBridge
import pl.radiodrive.app.model.CoverImageCandidate
import pl.radiodrive.app.model.OfflineGroup

/** Choosing, cutting and removing covers of books and albums. */
class CoverController(
    private val app: RadioDriveApp,
    private val scope: CoroutineScope,
    private val feedback: MutableStateFlow<String?>,
    private val reloadAudiobooksFromDb: () -> Unit,
    private val reloadMusicFoldersFromDb: suspend () -> Unit,
    private val refreshMusicLibrary: () -> Unit
) {
    private val db = app.libraryDatabase
    private val artworkCache = app.artworkCache

    private val _coverSearch = MutableStateFlow(CoverSearchUiState())
    val coverSearch: StateFlow<CoverSearchUiState> = _coverSearch.asStateFlow()

    fun searchBookCovers(query: String) {
        scope.launch {
            _coverSearch.value = _coverSearch.value.copy(isLoading = true, pendingCropBitmap = null)
            val list = artworkCache.searchWebCoverImages(query)
            _coverSearch.value = _coverSearch.value.copy(isLoading = false, candidates = list)
        }
    }

    fun downloadCoverForCrop(candidate: CoverImageCandidate) {
        scope.launch {
            _coverSearch.value = _coverSearch.value.copy(isLoadingBitmap = true, errorMessage = null)
            val bmp = artworkCache.downloadBitmapForCrop(candidate.url)
                ?: artworkCache.downloadBitmapForCrop(candidate.thumbnailUrl)
            _coverSearch.value = _coverSearch.value.copy(
                isLoadingBitmap = false,
                pendingCropBitmap = bmp,
                errorMessage = if (bmp == null) "Nie udało się pobrać tego obrazu. Wybierz inny." else null
            )
        }
    }

    fun downloadRawImageUrlForCrop(urlOrDataUri: String) {
        scope.launch {
            _coverSearch.value = _coverSearch.value.copy(isLoadingBitmap = true, errorMessage = null)
            val bmp = artworkCache.downloadBitmapForCrop(urlOrDataUri)
            _coverSearch.value = _coverSearch.value.copy(
                isLoadingBitmap = false,
                pendingCropBitmap = bmp,
                errorMessage = if (bmp == null) "Nie udało się wczytać obrazu z Google Grafika. Spróbuj kliknąć inny." else null
            )
        }
    }

    fun loadGalleryCoverForCrop(uri: Uri) {
        scope.launch {
            _coverSearch.value = _coverSearch.value.copy(isLoadingBitmap = true, errorMessage = null)
            val bmp = artworkCache.decodeUriBitmapForCrop(uri)
            _coverSearch.value = _coverSearch.value.copy(
                isLoadingBitmap = false,
                pendingCropBitmap = bmp,
                errorMessage = if (bmp == null) "Nie udało się odczytać wybranego pliku obrazu." else null
            )
        }
    }

    fun clearPendingCropBitmap() {
        _coverSearch.value = _coverSearch.value.copy(pendingCropBitmap = null, isLoadingBitmap = false)
    }

    fun resetCoverSearchState() {
        _coverSearch.value = CoverSearchUiState()
    }

    fun saveCroppedBookCover(
        bookId: String,
        bitmap: Bitmap,
        leftNorm: Float,
        topNorm: Float,
        widthNorm: Float,
        heightNorm: Float
    ) {
        scope.launch(Dispatchers.IO) {
            val savedPath = artworkCache.saveCroppedCover(
                cacheKey = "custom_book_$bookId",
                source = bitmap,
                leftNorm = leftNorm,
                topNorm = topNorm,
                widthNorm = widthNorm,
                heightNorm = heightNorm
            )
            if (savedPath.isNotBlank()) {
                db.updateAudiobookArtwork(bookId, savedPath)
                reloadAudiobooksFromDb()
                if (PlaybackEngineBridge.snapshot.value.currentAudiobook?.id == bookId) {
                    PlaybackEngineBridge.updateSnapshot { it.copy(liveArtworkPath = savedPath) }
                }
                feedback.value = "Zapisano nową okładkę książki."
            }
            _coverSearch.value = CoverSearchUiState()
        }
    }

    fun clearAudiobookCover(bookId: String) {
        scope.launch(Dispatchers.IO) {
            db.updateAudiobookArtwork(bookId, "")
            reloadAudiobooksFromDb()
            feedback.value = "Usunięto przypisaną okładkę."
        }
    }

    fun searchAlbumCovers(query: String) {
        val clean = query.trim()
        if (clean.isBlank()) return
        scope.launch {
            _coverSearch.value = _coverSearch.value.copy(isLoading = true, errorMessage = null)
            val candidates = artworkCache.searchWebAlbumCoverImages(clean)
            _coverSearch.value = _coverSearch.value.copy(
                isLoading = false,
                candidates = candidates,
                errorMessage = if (candidates.isEmpty()) "Brak bezpośrednich wyników — sprawdź zakładkę „Google Grafika”." else null
            )
        }
    }

    fun saveCroppedAlbumCover(
        group: OfflineGroup,
        bitmap: Bitmap,
        leftNorm: Float,
        topNorm: Float,
        widthNorm: Float,
        heightNorm: Float
    ) {
        scope.launch(Dispatchers.IO) {
            val savedPath = artworkCache.saveCroppedCover(
                cacheKey = "custom_album_${group.id}",
                source = bitmap,
                leftNorm = leftNorm,
                topNorm = topNorm,
                widthNorm = widthNorm,
                heightNorm = heightNorm
            )
            if (savedPath.isNotBlank()) {
                val trackUris = group.tracks.map { it.uriString }
                db.updateTracksArtworkByUris(trackUris, savedPath)
                reloadMusicFoldersFromDb()
                val curUri = PlaybackEngineBridge.snapshot.value.currentTrack?.uriString
                if (curUri != null && curUri in trackUris) {
                    PlaybackEngineBridge.updateSnapshot { it.copy(liveArtworkPath = savedPath) }
                }
                feedback.value = "Zapisano nową okładkę płyty (${trackUris.size} utw.)."
            }
            _coverSearch.value = CoverSearchUiState()
        }
    }

    fun clearAlbumCover(group: OfflineGroup) {
        scope.launch(Dispatchers.IO) {
            val trackUris = group.tracks.map { it.uriString }
            db.updateTracksArtworkByUris(trackUris, "")
            artworkCache.pruneOrphanArtwork(db.getAllReferencedArtworkPaths())
            reloadMusicFoldersFromDb()
            val curUri = PlaybackEngineBridge.snapshot.value.currentTrack?.uriString
            if (curUri != null && curUri in trackUris) {
                PlaybackEngineBridge.updateSnapshot { it.copy(liveArtworkPath = "") }
            }
            feedback.value = "Wyczyszczono okładkę dla „${group.title}”."
        }
    }

    fun resetAllMusicCoversAndRescan() {
        scope.launch(Dispatchers.IO) {
            db.clearAllMusicArtwork()
            artworkCache.clearNegativeLookupCache()
            artworkCache.pruneOrphanArtwork(db.getAllReferencedArtworkPaths())
            reloadMusicFoldersFromDb()
            feedback.value = "Wyczyszczono stare okładki muzyki — skanuję ponownie..."
            launch { refreshMusicLibrary() }
        }
    }
}
