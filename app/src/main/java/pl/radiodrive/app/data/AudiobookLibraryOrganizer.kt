package pl.radiodrive.app.data

import pl.radiodrive.app.model.Audiobook
import pl.radiodrive.app.model.AudiobookFilter
import pl.radiodrive.app.model.AudiobookSortOrder

data class AuthorBookSection(
    val author: String,
    val books: List<Audiobook>
)

/**
 * Pure Kotlin organizer for Audiobooks: search, status filtering, sorting
 * (including by Author, Recent, Title, Duration, Progress), and Author section grouping.
 */
object AudiobookLibraryOrganizer {

    private const val UNKNOWN_AUTHOR = "Nieznany autor"

    fun filterAndSort(
        books: List<Audiobook>,
        query: String,
        filter: AudiobookFilter,
        sortOrder: AudiobookSortOrder
    ): List<Audiobook> {
        val q = query.trim().lowercase()
        val filtered = books.filter { book ->
            val matchesQuery = q.isEmpty() ||
                book.title.lowercase().contains(q) ||
                book.author.lowercase().contains(q)
            val matchesFilter = when (filter) {
                AudiobookFilter.ALL -> true
                AudiobookFilter.CURRENT -> book.isStarted
                AudiobookFilter.NOT_STARTED -> !book.isStarted && !book.isCompleted
                AudiobookFilter.COMPLETED -> book.isCompleted
            }
            matchesQuery && matchesFilter
        }

        return when (sortOrder) {
            AudiobookSortOrder.RECENT -> filtered.sortedWith(
                compareByDescending<Audiobook> { it.lastPlayedAtMs }
                    .thenByDescending { it.isStarted }
                    .thenBy { it.title.lowercase() }
            )
            AudiobookSortOrder.AUTHOR_ASC -> filtered.sortedWith(
                compareBy<Audiobook>({ normalizeAuthor(it.author).lowercase() }, { it.title.lowercase() })
            )
            AudiobookSortOrder.TITLE_ASC -> filtered.sortedBy { it.title.lowercase() }
            AudiobookSortOrder.TITLE_DESC -> filtered.sortedByDescending { it.title.lowercase() }
            AudiobookSortOrder.DURATION_DESC -> filtered.sortedByDescending { it.totalDurationMs }
            AudiobookSortOrder.PROGRESS_DESC -> filtered.sortedWith(
                compareByDescending<Audiobook> { it.progressFraction }
                    .thenBy { it.title.lowercase() }
            )
        }
    }

    /**
     * Groups audiobooks into alphabetical author sections (Audioteka / Voice style).
     */
    fun groupByAuthor(books: List<Audiobook>): List<AuthorBookSection> {
        return books
            .groupBy { normalizeAuthor(it.author) }
            .entries
            .sortedBy { it.key.lowercase() }
            .map { (author, list) ->
                AuthorBookSection(
                    author = author,
                    books = list.sortedBy { it.title.lowercase() }
                )
            }
    }

    fun normalizeAuthor(raw: String): String =
        raw.trim().ifBlank { UNKNOWN_AUTHOR }
}
