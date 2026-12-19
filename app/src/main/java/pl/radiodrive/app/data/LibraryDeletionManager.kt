package pl.radiodrive.app.data

import androidx.core.net.toUri
import android.content.Context
import android.net.Uri
import android.provider.DocumentsContract
import androidx.documentfile.provider.DocumentFile
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import pl.radiodrive.app.model.Audiobook
import pl.radiodrive.app.model.OfflineGroup
import pl.radiodrive.app.model.OfflineTrack
import pl.radiodrive.app.util.quietly

enum class LibraryDeleteScope {
    LIBRARY_ONLY,
    LIBRARY_AND_SOURCE_FILES
}

sealed interface LibraryDeleteTarget {
    val displayTitle: String
    val fileCount: Int
    val kindLabelPl: String

    data class SingleTrack(val track: OfflineTrack) : LibraryDeleteTarget {
        override val displayTitle: String get() = track.title
        override val fileCount: Int get() = 1
        override val kindLabelPl: String get() = "utwór"
    }

    data class AlbumOrGroup(val group: OfflineGroup) : LibraryDeleteTarget {
        override val displayTitle: String get() = group.title
        override val fileCount: Int get() = group.tracks.size
        override val kindLabelPl: String get() = "album / grupę"
    }

    data class AudiobookItem(val book: Audiobook) : LibraryDeleteTarget {
        override val displayTitle: String get() = book.title
        override val fileCount: Int get() = book.chapters.size
        override val kindLabelPl: String get() = "audiobooka"
    }
}

data class LibraryDeleteResult(
    val scope: LibraryDeleteScope,
    val removedFromLibraryCount: Int,
    val deletedSourceFilesCount: Int,
    val failedSourceFilesCount: Int,
    val permissionDenied: Boolean,
    val removedTrackUris: Set<String> = emptySet(),
    val removedAudiobookId: String? = null
) {
    fun toUserFeedbackPl(): String = when (scope) {
        LibraryDeleteScope.LIBRARY_ONLY -> {
            if (removedAudiobookId != null) {
                "Usunięto książkę z biblioteki (pliki na telefonie pozostały nietknięte)."
            } else {
                "Usunięto z biblioteki: $removedFromLibraryCount poz. (pliki na telefonie nietknięte)."
            }
        }
        LibraryDeleteScope.LIBRARY_AND_SOURCE_FILES -> when {
            permissionDenied && deletedSourceFilesCount == 0 ->
                "Brak uprawnień zapisu dla tego folderu — usuń folder z listy i dodaj go ponownie, aby nadać prawo kasowania plików."
            failedSourceFilesCount > 0 && deletedSourceFilesCount > 0 ->
                "Usunięto z telefonu $deletedSourceFilesCount plików ($failedSourceFilesCount nie udało się skasować)."
            failedSourceFilesCount > 0 ->
                "Nie udało się usunąć plików źródłowych z pamięci telefonu."
            removedAudiobookId != null ->
                "Usunięto audiobooka z biblioteki i z telefonu ($deletedSourceFilesCount plików)."
            else ->
                "Usunięto z biblioteki i z telefonu ($deletedSourceFilesCount plików)."
        }
    }
}

/**
 * Pure helper computing exact URIs & optional dedicated subfolder URI to remove for any [LibraryDeleteTarget].
 * 100% unit-testable with zero Android runtime dependencies.
 */
object LibraryDeletePlanner {
    data class Plan(
        val fileUris: List<String>,
        val dedicatedBookFolderUri: String? = null,
        val audiobookId: String? = null
    )

    fun buildPlan(target: LibraryDeleteTarget): Plan = when (target) {
        is LibraryDeleteTarget.SingleTrack -> Plan(
            fileUris = listOf(target.track.uriString)
        )
        is LibraryDeleteTarget.AlbumOrGroup -> Plan(
            fileUris = target.group.tracks.map { it.uriString }.distinct()
        )
        is LibraryDeleteTarget.AudiobookItem -> {
            val book = target.book
            // Only treat as a dedicated deletable book subfolder if its ID is "book:<content://...>"
            // (never delete the user's root audiobooks directory "book_root:..."!).
            val subFolderUri = if (book.id.startsWith("book:content://")) {
                book.id.removePrefix("book:").takeIf { it != book.rootFolderUri }
            } else null
            Plan(
                fileUris = book.chapters.map { it.fileUri }.distinct(),
                dedicatedBookFolderUri = subFolderUri,
                audiobookId = book.id
            )
        }
    }
}

/**
 * Executes safe Library-Only hiding OR permanent Android SAF source-file deletion
 * (`DocumentsContract.deleteDocument` + `DocumentFile` fallback) and keeps SQLite + ArtworkCache synchronized.
 */
class LibraryDeletionManager(
    private val context: Context,
    private val database: LibraryDatabase,
    private val artworkCache: ArtworkCacheManager
) {
    suspend fun deleteTarget(
        target: LibraryDeleteTarget,
        scope: LibraryDeleteScope
    ): LibraryDeleteResult = withContext(Dispatchers.IO) {
        val plan = LibraryDeletePlanner.buildPlan(target)

        if (scope == LibraryDeleteScope.LIBRARY_ONLY) {
            when (target) {
                is LibraryDeleteTarget.SingleTrack, is LibraryDeleteTarget.AlbumOrGroup -> {
                    database.deleteMusicTracksByUris(plan.fileUris)
                    database.addHiddenItems(plan.fileUris, LibraryDatabase.HIDDEN_TYPE_TRACK)
                    artworkCache.pruneOrphanArtwork(database.getAllReferencedArtworkPaths())
                    return@withContext LibraryDeleteResult(
                        scope = scope,
                        removedFromLibraryCount = plan.fileUris.size,
                        deletedSourceFilesCount = 0,
                        failedSourceFilesCount = 0,
                        permissionDenied = false,
                        removedTrackUris = plan.fileUris.toSet()
                    )
                }
                is LibraryDeleteTarget.AudiobookItem -> {
                    val bookId = plan.audiobookId!!
                    database.deleteAudiobookById(bookId)
                    database.addHiddenItems(listOf(bookId), LibraryDatabase.HIDDEN_TYPE_BOOK)
                    artworkCache.pruneOrphanArtwork(database.getAllReferencedArtworkPaths())
                    return@withContext LibraryDeleteResult(
                        scope = scope,
                        removedFromLibraryCount = 1,
                        deletedSourceFilesCount = 0,
                        failedSourceFilesCount = 0,
                        permissionDenied = false,
                        removedAudiobookId = bookId
                    )
                }
            }
        }

        // Permanent deletion: delete source audio file(s) from device storage via SAF
        var deletedFiles = 0
        var failedFiles = 0
        var permissionDenied = false
        val deletedTrackUris = mutableSetOf<String>()

        for (uriStr in plan.fileUris) {
            when (deleteSingleSafDocument(uriStr)) {
                SafDeleteOutcome.DELETED -> {
                    deletedFiles++
                    deletedTrackUris.add(uriStr)
                }
                SafDeleteOutcome.PERMISSION_DENIED -> {
                    failedFiles++
                    permissionDenied = true
                }
                SafDeleteOutcome.FAILED -> {
                    failedFiles++
                }
            }
        }

        // If every chapter of a dedicated audiobook subfolder was deleted, also remove its now-obsolete subfolder
        if (plan.dedicatedBookFolderUri != null && failedFiles == 0 && deletedFiles > 0) {
            quietly { deleteSingleSafDocument(plan.dedicatedBookFolderUri) }
        }

        when (target) {
            is LibraryDeleteTarget.SingleTrack, is LibraryDeleteTarget.AlbumOrGroup -> {
                if (deletedTrackUris.isNotEmpty()) {
                    database.deleteMusicTracksByUris(deletedTrackUris)
                    artworkCache.pruneOrphanArtwork(database.getAllReferencedArtworkPaths())
                }
                LibraryDeleteResult(
                    scope = scope,
                    removedFromLibraryCount = deletedTrackUris.size,
                    deletedSourceFilesCount = deletedFiles,
                    failedSourceFilesCount = failedFiles,
                    permissionDenied = permissionDenied,
                    removedTrackUris = deletedTrackUris
                )
            }
            is LibraryDeleteTarget.AudiobookItem -> {
                val bookId = plan.audiobookId!!
                val removedBook = if (deletedFiles > 0 && failedFiles == 0) {
                    database.deleteAudiobookById(bookId)
                    artworkCache.pruneOrphanArtwork(database.getAllReferencedArtworkPaths())
                    bookId
                } else null
                LibraryDeleteResult(
                    scope = scope,
                    removedFromLibraryCount = if (removedBook != null) 1 else 0,
                    deletedSourceFilesCount = deletedFiles,
                    failedSourceFilesCount = failedFiles,
                    permissionDenied = permissionDenied,
                    removedAudiobookId = removedBook
                )
            }
        }
    }

    private enum class SafDeleteOutcome { DELETED, PERMISSION_DENIED, FAILED }

    private fun deleteSingleSafDocument(uriString: String): SafDeleteOutcome {
        val uri = runCatching { uriString.toUri() }.getOrNull() ?: return SafDeleteOutcome.FAILED
        return try {
            val deleted = DocumentsContract.deleteDocument(context.contentResolver, uri)
            if (deleted) {
                SafDeleteOutcome.DELETED
            } else {
                val doc = DocumentFile.fromSingleUri(context, uri)
                if (doc != null && doc.delete()) SafDeleteOutcome.DELETED
                else if (doc != null && !doc.exists()) SafDeleteOutcome.DELETED
                else SafDeleteOutcome.FAILED
            }
        } catch (_: SecurityException) {
            SafDeleteOutcome.PERMISSION_DENIED
        } catch (_: IllegalArgumentException) {
            // Document already gone
            val doc = runCatching { DocumentFile.fromSingleUri(context, uri) }.getOrNull()
            if (doc == null || !doc.exists()) SafDeleteOutcome.DELETED else SafDeleteOutcome.FAILED
        } catch (_: Throwable) {
            SafDeleteOutcome.FAILED
        }
    }
}
