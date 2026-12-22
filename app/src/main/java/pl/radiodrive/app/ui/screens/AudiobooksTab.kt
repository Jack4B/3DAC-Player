package pl.radiodrive.app.ui.screens

import pl.radiodrive.app.ui.components.LocalPlaybackPositionMs
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.MenuBook
import androidx.compose.material.icons.automirrored.rounded.VolumeUp
import androidx.compose.material.icons.rounded.BookmarkAdd
import androidx.compose.material.icons.rounded.BookmarkBorder
import androidx.compose.material.icons.rounded.CheckCircleOutline
import androidx.compose.material.icons.rounded.ContentCut
import androidx.compose.material.icons.rounded.DeleteForever
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.Forward30
import androidx.compose.material.icons.rounded.ImageSearch
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PhotoLibrary
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Replay
import androidx.compose.material.icons.rounded.Replay10
import androidx.compose.material.icons.rounded.Timer
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import pl.radiodrive.app.model.Audiobook
import pl.radiodrive.app.model.PlaybackSource
import pl.radiodrive.app.model.PlayerUiState
import pl.radiodrive.app.ui.components.CoverArtworkBox
import java.util.Locale
import pl.radiodrive.app.ui.components.rememberExpandedSheetState

private val SpeedOptions = listOf(0.8f, 1.0f, 1.15f, 1.25f, 1.5f, 1.75f, 2.0f, 2.5f)
private val SleepOptions = listOf(0 to "Wył", 15 to "15m", 30 to "30m", 45 to "45m", 60 to "60m")
private val GainOptions = listOf(0 to "0 dB", 3 to "+3 dB", 6 to "+6 dB", 9 to "+9 dB")

/**
 * Voice-inspired long-press context menu for any Audiobook tile.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AudiobookOptionsSheet(
    book: Audiobook,
    onDismiss: () -> Unit,
    onSearchCoverOnline: () -> Unit,
    onPickCoverGallery: () -> Unit,
    onToggleCompleted: () -> Unit,
    onRenameBook: (title: String, author: String) -> Unit,
    onResetProgress: () -> Unit,
    onClearCover: () -> Unit,
    onDeleteBook: () -> Unit = {},
    seriesChoice: pl.radiodrive.app.data.SeriesChoice? = null,
    onSetSeries: (pl.radiodrive.app.data.SeriesChoice?) -> Unit = {},
    onSplitBySilence: () -> Unit = {},
    onJoinParts: () -> Unit = {}
) {
    val sheetState = rememberExpandedSheetState()
    var showRenameDialog by remember { mutableStateOf(false) }
    var showSeriesDialog by remember { mutableStateOf(false) }
    val foundPlace = remember(book.id, book.title, book.author) { pl.radiodrive.app.data.AudiobookSeries.placeOf(book) }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = MaterialTheme.colorScheme.surface
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .padding(horizontal = 18.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Row(
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.padding(bottom = 6.dp)
            ) {
                CoverArtworkBox(
                    artworkPathOrUrl = book.artworkPath,
                    fallbackLabel = book.title,
                    fallbackIcon = Icons.AutoMirrored.Rounded.MenuBook,
                    cornerRadius = 14.dp,
                    modifier = Modifier.size(56.dp)
                )
                Column(modifier = Modifier.weight(1f)) {
                    Text(book.title, style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text(book.author, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1)
                }
            }

            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)

            BookMenuActionRow(
                icon = Icons.Rounded.ImageSearch,
                title = "Pobierz okładkę z sieci (wyszukaj i przytnij)",
                subtitle = "Google Books, iTunes, OpenLibrary + kadrowanie jak w Voice",
                onClick = {
                    onDismiss()
                    onSearchCoverOnline()
                }
            )
            BookMenuActionRow(
                icon = Icons.Rounded.PhotoLibrary,
                title = "Wybierz okładkę z galerii telefonu",
                subtitle = "Przytnij własny obraz do kwadratu",
                onClick = {
                    onDismiss()
                    onPickCoverGallery()
                }
            )
            BookMenuActionRow(
                icon = Icons.Rounded.CheckCircleOutline,
                title = if (book.isCompleted) "Oznacz jako nieprzeczytaną" else "Oznacz jako przeczytaną",
                subtitle = if (book.isCompleted) "Przywraca książkę na listę do odsłuchu" else "Ustawia postęp na 100% i przenosi do Przeczytanych",
                onClick = {
                    onToggleCompleted()
                    onDismiss()
                }
            )
            BookMenuActionRow(
                icon = Icons.Rounded.Edit,
                title = "Zmień tytuł i autora",
                subtitle = "Edycja nazwy w bibliotece bez modyfikacji plików audio",
                onClick = { showRenameDialog = true }
            )
            val seriesName = if (seriesChoice != null) seriesChoice.series else foundPlace?.series.orEmpty()
            val volume = if (seriesChoice != null) seriesChoice.number else foundPlace?.number
            BookMenuActionRow(
                icon = Icons.AutoMirrored.Rounded.MenuBook,
                title = "Cykl i numer tomu",
                subtitle = if (seriesName.isBlank()) "Nie należy do żadnego cyklu"
                else seriesName + volume?.let { ", tom ${pl.radiodrive.app.data.SeriesVolume.numberText(it)}" }.orEmpty() + if (seriesChoice == null) " (wykryte)" else "",
                onClick = { showSeriesDialog = true }
            )
            if (pl.radiodrive.app.data.SilenceChapters.canSplit(book)) {
                BookMenuActionRow(
                    icon = Icons.Rounded.ContentCut,
                    title = "Podziel na części",
                    subtitle = "Znajdzie dłuższe przerwy lektora. Plik zostaje bez zmian, miejsce i zakładki też",
                    onClick = {
                        onSplitBySilence()
                        onDismiss()
                    }
                )
            } else if (pl.radiodrive.app.data.SilenceChapters.isSplit(book)) {
                BookMenuActionRow(
                    icon = Icons.Rounded.ContentCut,
                    title = "Połącz części z powrotem",
                    subtitle = "Cofa podział według przerw; miejsce i zakładki zostają",
                    onClick = {
                        onJoinParts()
                        onDismiss()
                    }
                )
            }
            BookMenuActionRow(
                icon = Icons.Rounded.Replay,
                title = "Wyzeruj postęp (zacznij od początku)",
                subtitle = "Wraca do rozdziału 1 (0:00), zachowuje znaczniki czasu",
                onClick = {
                    onResetProgress()
                    onDismiss()
                }
            )
            if (book.artworkPath.isNotBlank()) {
                BookMenuActionRow(
                    icon = Icons.Rounded.DeleteOutline,
                    title = "Usuń przypisaną okładkę",
                    subtitle = "Przywraca domyślny kafelek tytułowy",
                    onClick = {
                        onClearCover()
                        onDismiss()
                    }
                )
            }
            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))
            BookMenuActionRow(
                icon = Icons.Rounded.DeleteForever,
                title = "Usuń audiobooka (z biblioteki lub z telefonu)",
                subtitle = "Pozwala usunąć tylko wpis w aplikacji albo trwale skasować pliki źródłowe (${book.chapters.size} rozdz.)",
                isDestructive = true,
                onClick = {
                    onDismiss()
                    onDeleteBook()
                }
            )
            Spacer(modifier = Modifier.height(10.dp))
        }
    }

    if (showSeriesDialog) {
        BookSeriesDialog(
            found = foundPlace,
            choice = seriesChoice,
            onSave = {
                onSetSeries(it)
                showSeriesDialog = false
                onDismiss()
            },
            onDismiss = { showSeriesDialog = false }
        )
    }

    if (showRenameDialog) {
        var titleDraft by remember(book.id) { mutableStateOf(book.title) }
        var authorDraft by remember(book.id) { mutableStateOf(book.author) }
        AlertDialog(
            onDismissRequest = { showRenameDialog = false },
            title = { Text("Edytuj dane książki") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    OutlinedTextField(
                        value = titleDraft,
                        onValueChange = { titleDraft = it },
                        label = { Text("Tytuł książki") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    OutlinedTextField(
                        value = authorDraft,
                        onValueChange = { authorDraft = it },
                        label = { Text("Autor") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        onRenameBook(titleDraft, authorDraft)
                        showRenameDialog = false
                        onDismiss()
                    },
                    enabled = titleDraft.isNotBlank()
                ) { Text("Zapisz") }
            },
            dismissButton = {
                OutlinedButton(onClick = { showRenameDialog = false }) { Text("Anuluj") }
            }
        )
    }
}

@Composable
private fun BookMenuActionRow(
    icon: ImageVector,
    title: String,
    subtitle: String,
    isDestructive: Boolean = false,
    onClick: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .clickable(onClick = onClick)
            .padding(horizontal = 10.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        Icon(
            icon,
            contentDescription = null,
            tint = if (isDestructive) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.primary
        )
        Column(modifier = Modifier.weight(1f)) {
            Text(
                title,
                style = MaterialTheme.typography.titleMedium,
                color = if (isDestructive) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurface
            )
            Text(subtitle, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

/**
 * Voice-inspired Audiobook detail & chapter/bookmark/audio-FX player bottom sheet.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AudiobookDetailSheet(
    book: Audiobook,
    state: PlayerUiState,
    onDismiss: () -> Unit,
    onOpenBookOptions: () -> Unit,
    onPlayBook: (chapterIndex: Int, positionMs: Long, autoRewind: Boolean) -> Unit,
    onTogglePlayPause: () -> Unit,
    onSeekDelta: (Long) -> Unit,
    onSpeedChange: (Float) -> Unit,
    onAudioFxChange: (skipSilence: Boolean, gainDb: Int) -> Unit,
    onSleepTimerMinutes: (Int) -> Unit,
    onAddBookmark: (note: String) -> Unit,
    onDeleteBookmark: (Long) -> Unit
) {
    val livePositionMs = LocalPlaybackPositionMs.current.value
    val sheetState = rememberExpandedSheetState()
    val isThisBookPlaying = state.activeSource == PlaybackSource.AUDIOBOOK &&
        state.currentAudiobook?.id == book.id

    var detailTab by remember { mutableIntStateOf(0) } // 0 = Rozdziały, 1 = Znaczniki, 2 = Dźwięk (Voice FX)
    var bookmarkNote by remember { mutableStateOf("") }

    val activeChapterIdx = if (isThisBookPlaying) state.currentChapterIndex else book.currentChapterIndex
    val activeSpeed = if (isThisBookPlaying) state.playbackSpeed else book.playbackSpeed
    val activeSkipSilence = if (isThisBookPlaying) state.skipSilence else book.skipSilence
    val activeGainDb = if (isThisBookPlaying) state.loudnessGainDb else book.loudnessGainDb

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = MaterialTheme.colorScheme.surface
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .padding(horizontal = 18.dp, vertical = 6.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Row(
                horizontalArrangement = Arrangement.spacedBy(14.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                CoverArtworkBox(
                    artworkPathOrUrl = book.artworkPath,
                    fallbackLabel = book.title,
                    fallbackIcon = Icons.AutoMirrored.Rounded.MenuBook,
                    cornerRadius = 18.dp,
                    modifier = Modifier
                        .size(86.dp)
                        .clickable(onClick = onOpenBookOptions)
                )
                Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(
                        text = book.title,
                        style = MaterialTheme.typography.titleLarge,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = book.author,
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    val pct = (book.progressFraction * 100).toInt()
                    Text(
                        text = if (book.isCompleted) "Przeczytana · 100%"
                        else "$pct% · pozostało ${formatHoursMin(book.remainingMs)} · ${book.chapters.size} rozdz.",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.primary
                    )
                    LinearProgressIndicator(
                        progress = { book.progressFraction },
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(5.dp)
                            .clip(RoundedCornerShape(4.dp))
                    )
                }
                IconButton(onClick = onOpenBookOptions) {
                    Icon(Icons.Rounded.ImageSearch, contentDescription = "Okładka i opcje książki")
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                FilledTonalButton(
                    onClick = {
                        if (isThisBookPlaying) onSeekDelta(-15_000L)
                        else onPlayBook(book.currentChapterIndex, (book.currentPositionMs - 15_000L).coerceAtLeast(0L), false)
                    },
                    shape = RoundedCornerShape(16.dp),
                    modifier = Modifier.weight(1f).height(50.dp)
                ) {
                    Icon(Icons.Rounded.Replay10, contentDescription = null)
                    Spacer(modifier = Modifier.width(4.dp))
                    Text("-15s")
                }

                Button(
                    onClick = {
                        if (isThisBookPlaying) onTogglePlayPause()
                        else onPlayBook(book.currentChapterIndex, book.currentPositionMs, true)
                    },
                    shape = RoundedCornerShape(18.dp),
                    modifier = Modifier.weight(1.5f).height(50.dp)
                ) {
                    Icon(
                        imageVector = if (isThisBookPlaying && state.isPlaying) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                        contentDescription = null
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(
                        if (isThisBookPlaying && state.isPlaying) "Pauza"
                        else if (book.currentPositionMs > 0L || book.currentChapterIndex > 0) "Wznów"
                        else "Słuchaj"
                    )
                }

                FilledTonalButton(
                    onClick = {
                        if (isThisBookPlaying) onSeekDelta(30_000L)
                        else onPlayBook(book.currentChapterIndex, book.currentPositionMs + 30_000L, false)
                    },
                    shape = RoundedCornerShape(16.dp),
                    modifier = Modifier.weight(1f).height(50.dp)
                ) {
                    Text("+30s")
                    Spacer(modifier = Modifier.width(4.dp))
                    Icon(Icons.Rounded.Forward30, contentDescription = null)
                }
            }

            // 3 sub-tabs: Rozdziały | Znaczniki | Dźwięk (Prędkość, Cisza, Głośność, Timer)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                FilterChip(
                    selected = detailTab == 0,
                    onClick = { detailTab = 0 },
                    label = { Text("Rozdziały (${book.chapters.size})") }
                )
                FilterChip(
                    selected = detailTab == 1,
                    onClick = { detailTab = 1 },
                    label = { Text("Znaczniki (${book.bookmarks.size})") }
                )
                FilterChip(
                    selected = detailTab == 2,
                    onClick = { detailTab = 2 },
                    label = { Text("Dźwięk i Timer") }
                )
            }

            when (detailTab) {
                0 -> {
                    LazyColumn(
                        modifier = Modifier.fillMaxWidth().height(270.dp),
                        contentPadding = PaddingValues(bottom = 14.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        items(book.chapters, key = { it.uriString }) { ch ->
                            val isCurrent = ch.chapterIndex == activeChapterIdx
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(14.dp))
                                    .background(
                                        if (isCurrent) MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.6f)
                                        else MaterialTheme.colorScheme.surfaceContainerLow
                                    )
                                    .clickable { onPlayBook(ch.chapterIndex, 0L, false) }
                                    .padding(horizontal = 14.dp, vertical = 11.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = ch.title,
                                        style = MaterialTheme.typography.bodyLarge,
                                        fontWeight = if (isCurrent) FontWeight.Bold else FontWeight.Normal,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    if (isCurrent) {
                                        Text(
                                            text = "Aktualny rozdział · ${formatMs(if (isThisBookPlaying) livePositionMs else book.currentPositionMs)}",
                                            style = MaterialTheme.typography.labelMedium,
                                            color = MaterialTheme.colorScheme.primary
                                        )
                                    }
                                }
                                if (ch.durationMs > 0L) {
                                    Text(
                                        text = formatMs(ch.durationMs),
                                        style = MaterialTheme.typography.labelMedium,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                            }
                        }
                    }
                }

                1 -> {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        OutlinedTextField(
                            value = bookmarkNote,
                            onValueChange = { bookmarkNote = it },
                            placeholder = { Text("Notatka do znacznika (opcjonalnie)...") },
                            singleLine = true,
                            shape = RoundedCornerShape(14.dp),
                            modifier = Modifier.weight(1f)
                        )
                        Button(
                            onClick = {
                                if (!isThisBookPlaying) {
                                    onPlayBook(book.currentChapterIndex, book.currentPositionMs, false)
                                }
                                onAddBookmark(bookmarkNote)
                                bookmarkNote = ""
                            },
                            shape = RoundedCornerShape(14.dp),
                            modifier = Modifier.height(54.dp)
                        ) {
                            Icon(Icons.Rounded.BookmarkAdd, contentDescription = "Dodaj znacznik")
                        }
                    }

                    if (book.bookmarks.isEmpty()) {
                        Box(
                            modifier = Modifier.fillMaxWidth().height(170.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                Icon(Icons.Rounded.BookmarkBorder, contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
                                Spacer(modifier = Modifier.height(6.dp))
                                Text(
                                    "Brak znaczników czasu. Kliknij ikonę zakładki podczas słuchania.",
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                    } else {
                        LazyColumn(
                            modifier = Modifier.fillMaxWidth().height(210.dp),
                            contentPadding = PaddingValues(bottom = 14.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            items(book.bookmarks, key = { it.id }) { bm ->
                                Surface(
                                    onClick = { onPlayBook(bm.chapterIndex, bm.positionMs, false) },
                                    shape = RoundedCornerShape(14.dp),
                                    color = MaterialTheme.colorScheme.surfaceContainerLow,
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    Row(
                                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.SpaceBetween
                                    ) {
                                        Column(modifier = Modifier.weight(1f)) {
                                            Text(
                                                text = "${bm.chapterTitle} · ${formatMs(bm.positionMs)}",
                                                style = MaterialTheme.typography.labelLarge,
                                                color = MaterialTheme.colorScheme.primary,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                            if (bm.note.isNotBlank()) {
                                                Text(bm.note, style = MaterialTheme.typography.bodyMedium, maxLines = 2)
                                            }
                                        }
                                        IconButton(onClick = { onDeleteBookmark(bm.id) }) {
                                            Icon(Icons.Rounded.DeleteOutline, contentDescription = "Usuń znacznik")
                                        }
                                    }
                                }
                            }
                        }
                    }
                }

                2 -> {
                    Column(
                        modifier = Modifier.fillMaxWidth().padding(bottom = 14.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            Text("Prędkość odtwarzania", style = MaterialTheme.typography.labelLarge)
                            LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                items(SpeedOptions) { spd ->
                                    FilterChip(
                                        selected = kotlin.math.abs(activeSpeed - spd) < 0.03f,
                                        onClick = { onSpeedChange(spd) },
                                        label = { Text(String.format(Locale.US, "%.2gx", spd)) }
                                    )
                                }
                            }
                        }

                        // Voice feature: Skip Silence
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text("Pomiń ciszę (Skip Silence)", style = MaterialTheme.typography.bodyLarge)
                                Text(
                                    "Skraca długie pauzy lektora jak w Voice.",
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            Switch(
                                checked = activeSkipSilence,
                                onCheckedChange = { onAudioFxChange(it, activeGainDb) }
                            )
                        }

                        // Voice feature: Volume Boost / Loudness Enhancer for noisy cars
                        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                Icon(Icons.AutoMirrored.Rounded.VolumeUp, contentDescription = null, modifier = Modifier.size(16.dp))
                                Text("Wzmocnienie głosu lektora (w aucie)", style = MaterialTheme.typography.labelLarge)
                            }
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                GainOptions.forEach { (db, label) ->
                                    FilterChip(
                                        selected = activeGainDb == db,
                                        onClick = { onAudioFxChange(activeSkipSilence, db) },
                                        label = { Text(label) }
                                    )
                                }
                            }
                        }

                        // Sleep Timer
                        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                Icon(Icons.Rounded.Timer, contentDescription = null, modifier = Modifier.size(16.dp))
                                Text(
                                    text = if (state.sleepTimerRemainingSec > 0) {
                                        "Wyłącznik czasowy (${formatSeconds(state.sleepTimerRemainingSec)})"
                                    } else "Wyłącznik czasowy",
                                    style = MaterialTheme.typography.labelLarge
                                )
                            }
                            LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                items(SleepOptions) { (mins, label) ->
                                    FilterChip(
                                        selected = (mins == 0 && state.sleepTimerRemainingSec == 0),
                                        onClick = { onSleepTimerMinutes(mins) },
                                        label = { Text(label) }
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

internal fun formatHoursMin(ms: Long): String {
    val totalMin = (ms / 60_000L).coerceAtLeast(0L)
    val h = totalMin / 60
    val m = totalMin % 60
    return if (h > 0) "${h}h ${m}m" else "${m}m"
}
