package pl.radiodrive.app.ui

import androidx.core.net.toUri
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import pl.radiodrive.app.RadioDriveApp
import pl.radiodrive.app.audio.LoudnessScan
import pl.radiodrive.app.audio.PlaybackEngineBridge
import pl.radiodrive.app.data.SilenceChapters
import pl.radiodrive.app.model.Audiobook
import pl.radiodrive.app.model.AudiobookChapter
import pl.radiodrive.app.util.AppLog
import pl.radiodrive.app.util.plural

/** A book being listened through for pauses; [progress] is 0..1. */
data class BookSplitState(val bookId: String, val title: String, val progress: Float)

/** Divides a one-file audiobook into parts at its long pauses, and puts it back together. */
class BookSplitter(
    private val app: RadioDriveApp,
    private val rootUris: () -> Set<String>,
    private val onLibraryChanged: () -> Unit,
    private val showFeedback: (String) -> Unit
) {
    private val _state = MutableStateFlow<BookSplitState?>(null)
    val state: StateFlow<BookSplitState?> = _state.asStateFlow()
    private var job: Job? = null

    fun split(book: Audiobook) {
        if (_state.value != null) {
            showFeedback("Najpierw skończę dzielić „${_state.value?.title}”.")
            return
        }
        if (!SilenceChapters.canSplit(book)) return
        val chapter = book.chapters[0]
        _state.value = BookSplitState(book.id, book.title, 0f)
        // Outlives the screen: a long book takes a few minutes.
        job = app.applicationScope.launch(Dispatchers.Default) {
            try {
                val levels = LoudnessScan.levels(app, chapter.fileUri.toUri(), chapter.durationMs) { done ->
                    _state.value = _state.value?.copy(progress = done)
                    isActive
                } ?: return@launch
                val parts = SilenceChapters.split(chapter, levels)
                if (parts.isEmpty()) {
                    showFeedback("Nie znalazłem w „${book.title}” wyraźnych przerw. Książka zostaje w całości.")
                } else if (replace(book.id, book.chapters, parts)) {
                    showFeedback("Podzielono „${book.title}” na ${plural(parts.size, "część", "części", "części")}.")
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                AppLog.w("Audiobooki", "dzielenie na części", e)
                showFeedback("Nie udało się odczytać pliku książki.")
            } finally {
                _state.value = null
            }
        }
    }

    fun cancel() {
        job?.cancel()
    }

    fun join(book: Audiobook) {
        if (!SilenceChapters.isSplit(book)) return
        app.applicationScope.launch(Dispatchers.IO) {
            if (replace(book.id, book.chapters, SilenceChapters.join(book))) showFeedback("Książka znów jest w całości.")
        }
    }

    /** False when the book changed or disappeared in the meantime. */
    private suspend fun replace(bookId: String, expected: List<AudiobookChapter>, chapters: List<AudiobookChapter>): Boolean {
        val db = app.libraryDatabase
        val updated = withContext(Dispatchers.IO) {
            fun load() = db.loadAudiobooks(rootUris()).firstOrNull { it.id == bookId }
            val now = load()?.takeIf { b -> b.chapters.map { it.uriString } == expected.map { it.uriString } }
            if (now == null) null else {
                db.replaceAudiobookChapters(now, chapters)
                load()
            }
        } ?: return false
        withContext(Dispatchers.Main) { PlaybackEngineBridge.commandReceiver?.reloadAudiobookChapters(updated) }
        withContext(Dispatchers.IO) { onLibraryChanged() }
        return true
    }
}
