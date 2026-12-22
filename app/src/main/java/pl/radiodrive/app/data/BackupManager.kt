package pl.radiodrive.app.data

import android.content.Context
import android.net.Uri
import kotlin.math.abs
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import pl.radiodrive.app.BuildConfig

data class BackupImportSummary(val settingsCount: Int, val restoredBooks: Int, val addedBookmarks: Int)

/** Exports / imports the user backup JSON through SAF documents chosen by the user. */
class BackupManager(
    private val context: Context,
    private val prefs: AppPreferencesRepository,
    private val db: LibraryDatabase
) {

    suspend fun exportTo(uri: Uri, audiobookRootUris: Set<String>): Int = withContext(Dispatchers.IO) {
        val books = db.loadAudiobooks(audiobookRootUris)
            .filter { it.isStarted || it.isCompleted || it.bookmarks.isNotEmpty() }
            .map { b ->
                AudiobookProgressBackup(
                    id = b.id,
                    title = b.title,
                    author = b.author,
                    chapterIndex = b.currentChapterIndex,
                    positionMs = b.currentPositionMs,
                    playbackSpeed = b.playbackSpeed,
                    isCompleted = b.isCompleted,
                    lastPlayedAtMs = b.lastPlayedAtMs,
                    bookmarks = b.bookmarks.map {
                        BookmarkBackup(it.chapterIndex, it.chapterTitle, it.positionMs, it.note, BookPosition.whole(b.chapters, it.chapterIndex, it.positionMs))
                    },
                    chapterCount = b.chapters.size,
                    wholeMs = BookPosition.whole(b.chapters, b.currentChapterIndex, b.currentPositionMs)
                )
            }
        val json = BackupCodec.encode(
            AppBackup(
                appVersion = BuildConfig.VERSION_NAME,
                createdAtMs = System.currentTimeMillis(),
                preferences = prefs.exportRawPreferences(),
                audiobooks = books
            )
        )
        val out = context.contentResolver.openOutputStream(uri, "wt")
            ?: throw IllegalStateException("Nie można zapisać pliku.")
        out.use { it.write(json.toByteArray(Charsets.UTF_8)) }
        books.size
    }

    suspend fun importFrom(uri: Uri, audiobookRootUris: Set<String>): BackupImportSummary = withContext(Dispatchers.IO) {
        val raw = context.contentResolver.openInputStream(uri)?.use { it.readBytes() }
            ?: throw IllegalStateException("Nie można odczytać pliku.")
        require(raw.size < 8 * 1024 * 1024) { "Plik jest za duży jak na kopię ustawień." }
        val backup = BackupCodec.decode(String(raw, Charsets.UTF_8))

        prefs.importRawPreferences(backup.preferences)

        val library = db.loadAudiobooks(audiobookRootUris)
        val ids = library.map { it.id }
        val titlesAuthors = library.map { it.title to it.author }
        var restored = 0
        var addedBookmarks = 0
        backup.audiobooks.forEach { entry ->
            val idx = BackupCodec.findMatchingBookIndex(entry, ids, titlesAuthors)
            if (idx < 0) return@forEach
            val book = library[idx]
            val (chapter, position) = BookPosition.fromElsewhere(book.chapters, entry.chapterIndex, entry.positionMs, entry.chapterCount, entry.wholeMs)
            db.updateAudiobookProgress(book.id, chapter, position, entry.playbackSpeed, entry.lastPlayedAtMs)
            if (entry.isCompleted) db.setAudiobookCompleted(book.id, true)
            entry.bookmarks.forEach { bm ->
                val (idx, at) = BookPosition.fromElsewhere(book.chapters, bm.chapterIndex, bm.positionMs, entry.chapterCount, bm.wholeMs)
                val exists = book.bookmarks.any { it.chapterIndex == idx && abs(it.positionMs - at) < 1_000L }
                if (!exists) {
                    val title = if (idx == bm.chapterIndex) bm.chapterTitle else book.chapters.getOrNull(idx)?.title ?: bm.chapterTitle
                    db.addAudiobookBookmark(book.id, idx, title, at, bm.note)
                    addedBookmarks++
                }
            }
            restored++
        }
        BackupImportSummary(backup.preferences.size, restored, addedBookmarks)
    }
}
