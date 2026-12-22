package pl.radiodrive.app.ui.screens

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.MenuBook
import androidx.compose.material.icons.rounded.CheckCircleOutline
import androidx.compose.material.icons.rounded.ContentCut
import androidx.compose.material.icons.rounded.DeleteForever
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.ImageSearch
import androidx.compose.material.icons.rounded.PhotoLibrary
import androidx.compose.material.icons.rounded.Replay
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import pl.radiodrive.app.data.AudiobookSeries
import pl.radiodrive.app.data.SeriesChoice
import pl.radiodrive.app.data.SeriesVolume
import pl.radiodrive.app.data.SilenceChapters
import pl.radiodrive.app.model.Audiobook
import pl.radiodrive.app.ui.components.CoverArtworkBox
import pl.radiodrive.app.ui.components.rememberExpandedSheetState
import pl.radiodrive.app.ui.theme.AppShapes
import pl.radiodrive.app.ui.theme.Corners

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
    seriesChoice: SeriesChoice? = null,
    onSetSeries: (SeriesChoice?) -> Unit = {},
    onSplitBySilence: () -> Unit = {},
    onJoinParts: () -> Unit = {}
) {
    val sheetState = rememberExpandedSheetState()
    var showRenameDialog by remember { mutableStateOf(false) }
    var showSeriesDialog by remember { mutableStateOf(false) }
    val foundPlace = remember(book.id, book.title, book.author) { AudiobookSeries.placeOf(book) }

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
                    cornerRadius = Corners.medium,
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
                else seriesName + volume?.let { ", tom ${SeriesVolume.numberText(it)}" }.orEmpty() + if (seriesChoice == null) " (wykryte)" else "",
                onClick = { showSeriesDialog = true }
            )
            if (SilenceChapters.canSplit(book)) {
                BookMenuActionRow(
                    icon = Icons.Rounded.ContentCut,
                    title = "Podziel na części",
                    subtitle = "Znajdzie dłuższe przerwy lektora. Plik zostaje bez zmian, miejsce i zakładki też",
                    onClick = {
                        onSplitBySilence()
                        onDismiss()
                    }
                )
            } else if (SilenceChapters.isSplit(book)) {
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
            .clip(AppShapes.medium)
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
