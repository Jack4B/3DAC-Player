package pl.radiodrive.app.ui.screens

import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.PlaylistAdd
import androidx.compose.material.icons.automirrored.rounded.QueueMusic
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.FileDownload
import androidx.compose.material.icons.rounded.FileUpload
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.KeyboardArrowUp
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Shuffle
import androidx.compose.material.icons.rounded.SmartDisplay
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import pl.radiodrive.app.data.SmartPlaylists
import pl.radiodrive.app.data.UserPlaylist
import pl.radiodrive.app.model.OfflineTrack
import pl.radiodrive.app.ui.components.rememberExpandedSheetState
import pl.radiodrive.app.ui.theme.AppShapes
import pl.radiodrive.app.util.TimeFormatters
import pl.radiodrive.app.util.plural
import pl.radiodrive.app.util.stableKeys

/** Everything the playlist UI can do; built once in MainActivity and provided via [LocalPlaylistActions]. */
class PlaylistActions(
    val create: (name: String, tracks: List<OfflineTrack>) -> Unit,
    val addTracks: (playlistId: String, tracks: List<OfflineTrack>) -> Unit,
    val play: (playlist: UserPlaylist, shuffle: Boolean, startIndex: Int) -> Unit,
    val removeEntry: (playlistId: String, index: Int) -> Unit,
    val moveEntry: (playlistId: String, from: Int, to: Int) -> Unit,
    val rename: (playlistId: String, name: String) -> Unit,
    val delete: (playlistId: String) -> Unit,
    val exportM3u: (playlistId: String) -> Unit,
    val importM3u: () -> Unit,
    val resolveEach: (UserPlaylist) -> List<OfflineTrack?>,
    val importYouTube: () -> Unit = {}
)

val LocalPlaylists = staticCompositionLocalOf<List<UserPlaylist>> { emptyList() }
/** Read-only playlists built from the library (ids start with [pl.radiodrive.app.data.SmartPlaylists.PREFIX]). */
val LocalSmartPlaylists = staticCompositionLocalOf<List<UserPlaylist>> { emptyList() }
val LocalPlaylistActions = staticCompositionLocalOf<PlaylistActions?> { null }

/** Opens the "add to playlist" picker for the given tracks (null when playlists are unavailable). */
val LocalPlaylistPicker = staticCompositionLocalOf<((List<OfflineTrack>) -> Unit)?> { null }

@Composable
fun PlaylistNameDialog(
    title: String,
    initial: String,
    confirmLabel: String,
    onConfirm: (String) -> Unit,
    onDismiss: () -> Unit,
    label: String = "Nazwa playlisty"
) {
    var name by rememberSaveable { mutableStateOf(initial) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = {
            OutlinedTextField(
                value = name,
                onValueChange = { name = it.take(80) },
                singleLine = true,
                label = { Text(label) }
            )
        },
        confirmButton = {
            Button(onClick = { onConfirm(name) }, enabled = name.isNotBlank()) { Text(confirmLabel) }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Anuluj") } }
    )
}

@Composable
fun AddToPlaylistDialog(
    tracks: List<OfflineTrack>,
    playlists: List<UserPlaylist>,
    onPick: (UserPlaylist) -> Unit,
    onCreate: (String) -> Unit,
    onDismiss: () -> Unit
) {
    var creating by remember { mutableStateOf(playlists.isEmpty()) }
    if (creating) {
        PlaylistNameDialog(
            title = "Nowa playlista",
            initial = if (tracks.size > 1) tracks.first().album.ifBlank { "" } else "",
            confirmLabel = "Utwórz i dodaj",
            onConfirm = onCreate,
            onDismiss = { if (playlists.isEmpty()) onDismiss() else creating = false }
        )
        return
    }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(if (tracks.size == 1) "Dodaj „${tracks.first().title}” do…" else "Dodaj ${tracks.size} utw. do…") },
        text = {
            LazyColumn(modifier = Modifier.heightIn(max = 360.dp)) {
                item {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { creating = true }
                            .padding(vertical = 12.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(Icons.Rounded.Add, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                        Spacer(Modifier.width(12.dp))
                        Text("Nowa playlista…", color = MaterialTheme.colorScheme.primary, fontWeight = FontWeight.Medium)
                    }
                    HorizontalDivider()
                }
                itemsIndexed(playlists, key = { _, p -> p.id }) { _, p ->
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { onPick(p) }
                            .padding(vertical = 12.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(Icons.AutoMirrored.Rounded.QueueMusic, contentDescription = null)
                        Spacer(Modifier.width(12.dp))
                        Column(Modifier.weight(1f)) {
                            Text(p.name, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            Text(
                                "${p.entries.size} utw.",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text("Zamknij") } }
    )
}

@Composable
fun PlaylistsToolbar(onCreate: () -> Unit, onImport: () -> Unit, onImportYouTube: () -> Unit = {}) {
    Row(
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        modifier = Modifier.horizontalScroll(rememberScrollState())
    ) {
        FilledTonalButton(onClick = onCreate, shape = AppShapes.medium) {
            Icon(Icons.AutoMirrored.Rounded.PlaylistAdd, contentDescription = null, modifier = Modifier.size(18.dp))
            Spacer(Modifier.width(6.dp))
            Text("Nowa playlista")
        }
        FilledTonalButton(onClick = onImport, shape = AppShapes.medium) {
            Icon(Icons.Rounded.FileUpload, contentDescription = null, modifier = Modifier.size(18.dp))
            Spacer(Modifier.width(6.dp))
            Text("Import M3U")
        }
        FilledTonalButton(onClick = onImportYouTube, shape = AppShapes.medium) {
            Icon(Icons.Rounded.SmartDisplay, contentDescription = null, modifier = Modifier.size(18.dp))
            Spacer(Modifier.width(6.dp))
            Text("Z YouTube")
        }
    }
}

@Composable
fun PlaylistSectionHeader(text: String) {
    Text(
        text,
        style = MaterialTheme.typography.labelLarge,
        color = MaterialTheme.colorScheme.primary,
        modifier = Modifier.padding(start = 4.dp, top = 6.dp, bottom = 2.dp)
    )
}

@Composable
fun PlaylistRowCard(
    playlist: UserPlaylist,
    isActive: Boolean,
    onOpen: () -> Unit,
    onPlay: () -> Unit,
    smart: Boolean = false
) {
    Surface(
        onClick = onOpen,
        shape = AppShapes.medium,
        color = if (isActive) MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.55f)
        else MaterialTheme.colorScheme.surfaceContainerLow,
        modifier = Modifier.fillMaxWidth()
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(
                if (smart) Icons.Rounded.AutoAwesome else Icons.AutoMirrored.Rounded.QueueMusic,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(28.dp)
            )
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Text(playlist.name, style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                val total = playlist.entries.sumOf { it.durationMs.coerceAtLeast(0L) }
                Text(
                    text = buildString {
                        append(plural(playlist.entries.size, "utwór", "utwory", "utworów"))
                        if (total > 0) append(" · ").append(TimeFormatters.formatCompactRemaining(total))
                    },
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            IconButton(onClick = onPlay) {
                Icon(Icons.Rounded.PlayArrow, contentDescription = "Odtwórz playlistę ${playlist.name}")
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PlaylistDetailSheet(
    playlist: UserPlaylist,
    actions: PlaylistActions,
    currentTrackUri: String?,
    onDismiss: () -> Unit
) {
    val sheetState = rememberExpandedSheetState()
    val resolved = remember(playlist) { actions.resolveEach(playlist) }
    var showMenu by remember { mutableStateOf(false) }
    var renaming by remember { mutableStateOf(false) }
    var confirmDelete by remember { mutableStateOf(false) }
    val readOnly = SmartPlaylists.isSmart(playlist.id)

    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = sheetState) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .padding(horizontal = 20.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text(playlist.name, style = MaterialTheme.typography.titleLarge, maxLines = 2, overflow = TextOverflow.Ellipsis)
                    val missing = resolved.count { it == null }
                    Text(
                        text = buildString {
                            append(plural(playlist.entries.size, "utwór", "utwory", "utworów"))
                            if (readOnly) append(" · tworzona automatycznie")
                            if (missing > 0) append(" · brak $missing w bibliotece")
                        },
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                Box {
                    IconButton(onClick = { showMenu = true }) {
                        Icon(Icons.Rounded.MoreVert, contentDescription = "Opcje playlisty")
                    }
                    DropdownMenu(expanded = showMenu, onDismissRequest = { showMenu = false }) {
                        if (readOnly) {
                            DropdownMenuItem(
                                text = { Text("Zapisz jako zwykłą playlistę") },
                                leadingIcon = { Icon(Icons.Rounded.Edit, contentDescription = null) },
                                onClick = {
                                    showMenu = false
                                    actions.create(playlist.name, resolved.filterNotNull())
                                }
                            )
                        } else {
                            DropdownMenuItem(
                                text = { Text("Zmień nazwę") },
                                leadingIcon = { Icon(Icons.Rounded.Edit, contentDescription = null) },
                                onClick = { showMenu = false; renaming = true }
                            )
                        }
                        DropdownMenuItem(
                            text = { Text("Eksportuj do M3U") },
                            leadingIcon = { Icon(Icons.Rounded.FileDownload, contentDescription = null) },
                            onClick = { showMenu = false; actions.exportM3u(playlist.id) }
                        )
                        if (!readOnly) {
                            DropdownMenuItem(
                                text = { Text("Usuń playlistę") },
                                leadingIcon = { Icon(Icons.Rounded.DeleteOutline, contentDescription = null) },
                                onClick = { showMenu = false; confirmDelete = true }
                            )
                        }
                    }
                }
            }
            FlowRow(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Button(
                    onClick = { actions.play(playlist, false, 0); onDismiss() },
                    enabled = resolved.any { it != null }
                ) {
                    Icon(Icons.Rounded.PlayArrow, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("Odtwórz")
                }
                FilledTonalButton(
                    onClick = { actions.play(playlist, true, 0); onDismiss() },
                    enabled = resolved.any { it != null }
                ) {
                    Icon(Icons.Rounded.Shuffle, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("Losowo")
                }
            }
            if (playlist.entries.isEmpty()) {
                Text(
                    "Playlista jest pusta. Dodawaj utwory z menu ⋮ przy utworze lub w opcjach płyty.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(vertical = 24.dp)
                )
            }
            val entryKeys = remember(playlist.entries) { playlist.entries.stableKeys { it.uri } }
            LazyColumn(modifier = Modifier.heightIn(max = 520.dp)) {
                itemsIndexed(playlist.entries, key = { idx, _ -> entryKeys[idx] }) { idx, entry ->
                    val track = resolved.getOrNull(idx)
                    val playableIndex = resolved.take(idx).count { it != null }
                    val isCurrent = track != null && track.uriString == currentTrackUri
                    Row(
                        modifier = Modifier
                            .animateItem()
                            .fillMaxWidth()
                            .clickable(enabled = track != null) { actions.play(playlist, false, playableIndex); onDismiss() }
                            .padding(vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(Modifier.weight(1f)) {
                            Text(
                                text = track?.title ?: entry.title.ifBlank { "Nieznany utwór" },
                                style = MaterialTheme.typography.bodyLarge,
                                fontWeight = if (isCurrent) FontWeight.Bold else FontWeight.Normal,
                                color = when {
                                    track == null -> MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.6f)
                                    isCurrent -> MaterialTheme.colorScheme.primary
                                    else -> MaterialTheme.colorScheme.onSurface
                                },
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Text(
                                text = if (track == null) "Brak pliku w bibliotece" else listOf(track.artist, track.album).filter { it.isNotBlank() }.joinToString(" · "),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                        if (!readOnly) {
                        IconButton(onClick = { actions.moveEntry(playlist.id, idx, idx - 1) }, enabled = idx > 0, modifier = Modifier.size(48.dp)) {
                            Icon(Icons.Rounded.KeyboardArrowUp, contentDescription = "Przesuń wyżej")
                        }
                        IconButton(
                            onClick = { actions.moveEntry(playlist.id, idx, idx + 1) },
                            enabled = idx < playlist.entries.lastIndex,
                            modifier = Modifier.size(48.dp)
                        ) {
                            Icon(Icons.Rounded.KeyboardArrowDown, contentDescription = "Przesuń niżej")
                        }
                        IconButton(onClick = { actions.removeEntry(playlist.id, idx) }, modifier = Modifier.size(48.dp)) {
                            Icon(Icons.Rounded.Close, contentDescription = "Usuń z playlisty")
                        }
                        }
                    }
                }
            }
            Spacer(Modifier.size(8.dp))
        }
    }

    if (renaming) {
        PlaylistNameDialog(
            title = "Zmień nazwę",
            initial = playlist.name,
            confirmLabel = "Zapisz",
            onConfirm = { actions.rename(playlist.id, it); renaming = false },
            onDismiss = { renaming = false }
        )
    }
    if (confirmDelete) {
        AlertDialog(
            onDismissRequest = { confirmDelete = false },
            title = { Text("Usunąć playlistę?") },
            text = { Text("„${playlist.name}” zostanie usunięta. Pliki muzyczne pozostaną bez zmian.") },
            confirmButton = {
                TextButton(onClick = { confirmDelete = false; actions.delete(playlist.id); onDismiss() }) { Text("Usuń") }
            },
            dismissButton = { TextButton(onClick = { confirmDelete = false }) { Text("Anuluj") } }
        )
    }
}
