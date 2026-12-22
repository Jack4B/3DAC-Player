package pl.radiodrive.app.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.MenuBook
import androidx.compose.material.icons.rounded.CreateNewFolder
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import pl.radiodrive.app.data.AuthorBookSection
import pl.radiodrive.app.model.Audiobook
import pl.radiodrive.app.model.AudiobookFilter
import pl.radiodrive.app.model.AudiobookSortOrder
import pl.radiodrive.app.model.PlaybackSource
import pl.radiodrive.app.model.PlayerUiState
import pl.radiodrive.app.ui.BookSplitState
import pl.radiodrive.app.ui.components.MediaCoverTileCard
import pl.radiodrive.app.util.TimeFormatters

/** The "Książki" tab. */
internal fun LazyListScope.audiobooksTabItems(
    state: PlayerUiState,
    onOpenAudiobookDetail: (Audiobook) -> Unit,
    onPlayAudiobookQuick: (Audiobook) -> Unit,
    onOpenAudiobookOptions: (Audiobook) -> Unit,
    onAddAudiobookFolderClick: () -> Unit,
    onRefreshAudiobooksLibrary: () -> Unit,
    bookSortOrder: AudiobookSortOrder,
    onBookSortOrderChange: (AudiobookSortOrder) -> Unit,
    bookSplit: BookSplitState?,
    onCancelBookSplit: () -> Unit,
    featuredAudiobook: Audiobook?,
    featuredBookNote: String,
    volumeLabels: Map<String, String>,
    filteredAudiobooks: List<Audiobook>,
    bookSections: List<AuthorBookSection>,
    gridCols: Int,
    compactTiles: Boolean,
    bookSearchQueryState: MutableState<String>,
    bookFilterState: MutableState<AudiobookFilter>
) {
    var bookSearchQuery by bookSearchQueryState
    var bookFilter by bookFilterState
    if (bookSplit != null) {
        item(key = "book_split") { BookSplitCard(bookSplit, onCancelBookSplit) }
    }
    // the book in the player is right below, in the mini player
    val featuredPlays = state.activeSource == PlaybackSource.AUDIOBOOK && state.currentAudiobook?.id == featuredAudiobook?.id
    if (featuredAudiobook != null && !featuredPlays && bookSearchQuery.isBlank() && bookFilter == AudiobookFilter.ALL) {
        item(key = "book_featured_resume") {
            FeaturedAudiobookResumeCard(
                book = featuredAudiobook,
                isCurrentlyPlaying = false,
                onCardClick = { onOpenAudiobookDetail(featuredAudiobook) },
                onPlayClick = { onPlayAudiobookQuick(featuredAudiobook) },
                note = featuredBookNote
            )
        }
    }

    if (state.audiobooks.isNotEmpty() || state.audiobookFolderUris.isNotEmpty() || state.audiobookSync.isSyncing) item(key = "audiobooks_toolbar") {
        LibraryToolbar(
            sortOptions = AudiobookSortOrder.entries,
            sortOrder = bookSortOrder,
            sortLabel = { it.labelPl },
            onSort = onBookSortOrderChange,
            query = bookSearchQuery,
            onClearQuery = { bookSearchQuery = "" },
            syncing = if (state.audiobookSync.isSyncing) state.audiobookSync.lastMessage.ifBlank { "Szukam nowych książek…" } else null,
            menu = { close ->
                LibraryMenuNote(state.audiobookSync.lastMessage)
                DropdownMenuItem(
                    text = { Text("Dodaj folder z książkami") },
                    leadingIcon = { Icon(Icons.Rounded.CreateNewFolder, contentDescription = null) },
                    onClick = { close(); onAddAudiobookFolderClick() }
                )
                DropdownMenuItem(
                    text = { Text("Szukaj nowych plików") },
                    leadingIcon = { Icon(Icons.Rounded.Refresh, contentDescription = null) },
                    onClick = { close(); onRefreshAudiobooksLibrary() }
                )
            }
        ) {
            items(AudiobookFilter.entries, key = { it.name }) { f ->
                val cnt = when (f) {
                    AudiobookFilter.ALL -> state.audiobooks.size
                    AudiobookFilter.CURRENT -> state.audiobooks.count { it.isStarted }
                    AudiobookFilter.NOT_STARTED -> state.audiobooks.count { !it.isStarted && !it.isCompleted }
                    AudiobookFilter.COMPLETED -> state.audiobooks.count { it.isCompleted }
                }
                FilterChip(selected = bookFilter == f, onClick = { bookFilter = f }, label = { Text("${f.labelPl} ($cnt)") })
            }
        }
    }

    if (state.audiobooks.isEmpty() && !state.audiobookSync.isSyncing) {
        item(key = "empty_audiobooks") {
            EmptyLibraryCard(
                icon = Icons.AutoMirrored.Rounded.MenuBook,
                title = "Dodaj katalog z audiobookami",
                description = "Każdy podfolder lub plik .m4b stanie się książką z okładką, opisem, zapamiętywaniem pozycji, rozdziałami i znacznikami czasu.",
                buttonLabel = "Wybierz folder z audiobookami",
                onClick = onAddAudiobookFolderClick
            )
        }
    } else if (bookSections.isNotEmpty()) {
        bookSections.forEachIndexed { sectionIdx, section ->
            item(key = "author_hdr_${sectionIdx}_${section.author}") {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 6.dp, start = 4.dp, end = 4.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = section.author,
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.primary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f)
                    )
                    Text(
                        text = "${section.books.size} poz.",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
            val sectionRows = section.books.chunked(gridCols)
            itemsIndexed(sectionRows, key = { idx, _ -> "auth_${sectionIdx}_${section.author}_${gridCols}_$idx" }) { _, rowItems ->
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(if (compactTiles) 8.dp else 12.dp)
                ) {
                    for (book in rowItems) {
                        val pct = (book.progressFraction * 100).toInt()
                        val isCurrent = state.activeSource == PlaybackSource.AUDIOBOOK &&
                            state.currentAudiobook?.id == book.id
                        MediaCoverTileCard(
                            title = book.title,
                            subtitle = listOfNotNull(
                                volumeLabels[book.id],
                                if (book.isCompleted) "Przeczytana"
                                else "-${TimeFormatters.formatCompactRemaining(book.remainingMs, book.playbackSpeed)}"
                            ).joinToString(" · "),
                            artworkPath = book.artworkPath,
                            isActive = isCurrent,
                            isPlaying = state.isPlaying,
                            isBook = true,
                            compact = compactTiles,
                            progressFraction = book.progressFraction,
                            badgeText = when {
                                book.isCompleted -> "✓ 100%"
                                pct > 0 -> "$pct%"
                                else -> "${book.chapters.size} rozdz."
                            },
                            onCardClick = { onOpenAudiobookDetail(book) },
                            heroKey = "book:${book.id}",
                            onLongClick = { onOpenAudiobookOptions(book) },
                            onPlayClick = { onPlayAudiobookQuick(book) },
                            modifier = Modifier.weight(1f)
                        )
                    }
                    repeat(gridCols - rowItems.size) { Spacer(modifier = Modifier.weight(1f)) }
                }
            }
        }
    } else {
        if (bookSortOrder == AudiobookSortOrder.SERIES && filteredAudiobooks.isNotEmpty()) {
            item(key = "no_series_hint") {
                Text(
                    "Nie ma tu cykli. Aplikacja szuka ich w tytułach i nazwach folderów (np. „Wiedźmin, tom 3”). Możesz też przytrzymać książkę i wybrać „Cykl i numer tomu”.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(horizontal = 4.dp)
                )
            }
        }
        val bookRows = filteredAudiobooks.chunked(gridCols)
        itemsIndexed(bookRows, key = { idx, _ -> "book_row_${gridCols}_$idx" }) { _, rowItems ->
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(if (compactTiles) 8.dp else 12.dp)
            ) {
                for (book in rowItems) {
                    val pct = (book.progressFraction * 100).toInt()
                    val isCurrent = state.activeSource == PlaybackSource.AUDIOBOOK &&
                        state.currentAudiobook?.id == book.id
                    MediaCoverTileCard(
                        title = book.title,
                        subtitle = if (book.isCompleted) "${book.author} · Przeczytana"
                        else "${book.author} · -${TimeFormatters.formatCompactRemaining(book.remainingMs, book.playbackSpeed)}",
                        artworkPath = book.artworkPath,
                        isActive = isCurrent,
                        isPlaying = state.isPlaying,
                        isBook = true,
                        compact = compactTiles,
                        progressFraction = book.progressFraction,
                        badgeText = when {
                            book.isCompleted -> "✓ 100%"
                            pct > 0 -> "$pct%"
                            else -> "${book.chapters.size} rozdz."
                        },
                        onCardClick = { onOpenAudiobookDetail(book) },
                        heroKey = "book:${book.id}",
                        onLongClick = { onOpenAudiobookOptions(book) },
                        onPlayClick = { onPlayAudiobookQuick(book) },
                        modifier = Modifier.weight(1f)
                    )
                }
                repeat(gridCols - rowItems.size) { Spacer(modifier = Modifier.weight(1f)) }
            }
        }
    }
}
