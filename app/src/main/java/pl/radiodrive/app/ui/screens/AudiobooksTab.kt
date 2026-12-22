package pl.radiodrive.app.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.MenuBook
import androidx.compose.material.icons.automirrored.rounded.Sort
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Folder
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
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
import pl.radiodrive.app.ui.theme.AppShapes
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
    bookFilterState: MutableState<AudiobookFilter>,
    showBookSortMenuState: MutableState<Boolean>
) {
    var bookSearchQuery by bookSearchQueryState
    var bookFilter by bookFilterState
    var showBookSortMenu by showBookSortMenuState
    if (bookSplit != null) {
        item(key = "book_split") { BookSplitCard(bookSplit, onCancelBookSplit) }
    }
    if (featuredAudiobook != null && bookSearchQuery.isBlank() && bookFilter == AudiobookFilter.ALL) {
        item(key = "book_featured_resume") {
            FeaturedAudiobookResumeCard(
                book = featuredAudiobook,
                isCurrentlyPlaying = state.activeSource == PlaybackSource.AUDIOBOOK &&
                    state.currentAudiobook?.id == featuredAudiobook.id && state.isPlaying,
                onCardClick = { onOpenAudiobookDetail(featuredAudiobook) },
                onPlayClick = { onPlayAudiobookQuick(featuredAudiobook) },
                note = featuredBookNote
            )
        }
    }

    item(key = "audiobooks_toolbar") {
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            text = if (state.audiobookSync.isSyncing) "Skanuję książki..." else "Twoja półka (${state.audiobooks.size})",
                            style = MaterialTheme.typography.labelLarge,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        if (state.audiobookSync.isSyncing) {
                            Spacer(modifier = Modifier.width(8.dp))
                            CircularProgressIndicator(modifier = Modifier.size(14.dp), strokeWidth = 2.dp)
                        }
                    }
                    Text(
                        text = if (state.audiobookSync.lastMessage.isNotBlank()) state.audiobookSync.lastMessage
                        else "Sortowanie: ${bookSortOrder.labelPl}",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.8f),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    IconButton(onClick = onRefreshAudiobooksLibrary) {
                        Icon(Icons.Rounded.Refresh, contentDescription = "Odśwież przyrostowo")
                    }
                    Box {
                        IconButton(onClick = { showBookSortMenu = true }) {
                            Icon(
                                Icons.AutoMirrored.Rounded.Sort,
                                contentDescription = "Sortuj książki",
                                tint = MaterialTheme.colorScheme.primary
                            )
                        }
                        DropdownMenu(
                            expanded = showBookSortMenu,
                            onDismissRequest = { showBookSortMenu = false }
                        ) {
                            AudiobookSortOrder.entries.forEach { option ->
                                DropdownMenuItem(
                                    text = {
                                        Text(
                                            text = if (option == bookSortOrder) "✓ ${option.labelPl}" else option.labelPl,
                                            fontWeight = if (option == bookSortOrder) FontWeight.Bold else FontWeight.Normal
                                        )
                                    },
                                    onClick = {
                                        onBookSortOrderChange(option)
                                        showBookSortMenu = false
                                    }
                                )
                            }
                        }
                    }
                    FilledTonalButton(
                        onClick = onAddAudiobookFolderClick,
                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                        shape = AppShapes.medium
                    ) {
                        Icon(Icons.Rounded.Add, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(modifier = Modifier.width(4.dp))
                        Text("Folder", style = MaterialTheme.typography.labelMedium)
                    }
                }
            }

            if (state.audiobooks.isNotEmpty()) {
                SonoraPillSearchBar(
                    query = bookSearchQuery,
                    onQueryChange = { bookSearchQuery = it },
                    placeholder = "Szukaj tytułu lub autora..."
                )

                LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    items(AudiobookFilter.entries) { f ->
                        val cnt = when (f) {
                            AudiobookFilter.ALL -> state.audiobooks.size
                            AudiobookFilter.CURRENT -> state.audiobooks.count { it.isStarted }
                            AudiobookFilter.NOT_STARTED -> state.audiobooks.count { !it.isStarted && !it.isCompleted }
                            AudiobookFilter.COMPLETED -> state.audiobooks.count { it.isCompleted }
                        }
                        FilterChip(
                            selected = bookFilter == f,
                            onClick = { bookFilter = f },
                            label = { Text("${f.labelPl} ($cnt)") }
                        )
                    }
                }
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
