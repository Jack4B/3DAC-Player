package pl.radiodrive.app.ui

import androidx.core.net.toUri
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import pl.radiodrive.app.RadioDriveApp
import pl.radiodrive.app.data.LibraryAudit
import pl.radiodrive.app.data.LibraryAuditReport
import pl.radiodrive.app.data.OfflineLibraryOrganizer
import pl.radiodrive.app.data.TagEditor
import pl.radiodrive.app.data.TrackTags
import pl.radiodrive.app.model.OfflineFolder
import pl.radiodrive.app.model.OfflineTrack

/** Song tags: the editor, and the audit of what the library lacks. */
class TagController(
    private val app: RadioDriveApp,
    private val scope: CoroutineScope,
    private val feedback: MutableStateFlow<String?>,
    folders: Flow<List<OfflineFolder>>,
    private val refreshMusicLibrary: () -> Unit
) {
    data class EditState(
        val track: OfflineTrack,
        val tags: TrackTags? = null,
        val busy: Boolean = true,
        val error: String? = null
    )

    private val _edited = MutableStateFlow<EditState?>(null)
    val edited: StateFlow<EditState?> = _edited.asStateFlow()

    fun edit(track: OfflineTrack) {
        if (!TagEditor.isSupported(track.fileName)) {
            feedback.value = "Tego formatu nie da się edytować."
            return
        }
        _edited.value = EditState(track)
        scope.launch(Dispatchers.IO) {
            val result = runCatching { TagEditor.read(app, track.uriString.toUri(), track.fileName) }
            _edited.update { st ->
                if (st?.track != track) st
                else result.fold(
                    { st.copy(tags = it, busy = false) },
                    { st.copy(tags = TrackTags(track.title, track.artist, track.album), busy = false, error = "Nie udało się odczytać tagów: ${it.message}") }
                )
            }
        }
    }

    fun save(tags: TrackTags) {
        val st = _edited.value ?: return
        _edited.value = st.copy(busy = true, error = null)
        scope.launch(Dispatchers.IO) {
            val result = runCatching { TagEditor.write(app, st.track.uriString.toUri(), st.track.fileName, tags) }
            result.fold(
                {
                    _edited.value = null
                    feedback.value = "Zapisano tagi: ${tags.title.ifBlank { st.track.fileName }}"
                    refreshMusicLibrary()
                },
                { e -> _edited.update { it?.copy(busy = false, error = "Nie udało się zapisać: ${e.message}") } }
            )
        }
    }

    fun closeEditor() {
        _edited.value = null
    }

    private val _auditOpen = MutableStateFlow(false)
    val auditOpen: StateFlow<Boolean> = _auditOpen.asStateFlow()

    /** The audit while its sheet is open; recomputed when the library changes (e.g. after a tag edit). */
    val audit: StateFlow<LibraryAuditReport?> = combine(_auditOpen, folders) { open, folders ->
        if (open) LibraryAudit.run(OfflineLibraryOrganizer.allTracks(folders)) else null
    }.flowOn(Dispatchers.Default).stateIn(scope, SharingStarted.WhileSubscribed(5_000), null)

    fun openAudit() {
        _auditOpen.value = true
    }

    fun closeAudit() {
        _auditOpen.value = false
    }
}
