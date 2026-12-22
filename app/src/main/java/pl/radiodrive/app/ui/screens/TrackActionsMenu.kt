package pl.radiodrive.app.ui.screens

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.PlaylistAdd
import androidx.compose.material.icons.automirrored.rounded.PlaylistPlay
import androidx.compose.material.icons.automirrored.rounded.QueueMusic
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import pl.radiodrive.app.data.TagEditor
import pl.radiodrive.app.model.OfflineTrack

/** Shared per-track overflow menu: play next / add to queue / delete. */
@Composable
internal fun TrackActionsMenu(
    expanded: Boolean,
    onDismiss: () -> Unit,
    onPlayNext: (() -> Unit)?,
    onAddToQueue: (() -> Unit)?,
    onDelete: (() -> Unit)?,
    tracksForPlaylist: List<OfflineTrack> = emptyList()
) {
    val playlistPicker = LocalPlaylistPicker.current
    val tagEditor = LocalTagEditor.current
    val mixFromTrack = LocalMixFromTrack.current
    DropdownMenu(expanded = expanded, onDismissRequest = onDismiss) {
        if (playlistPicker != null && tracksForPlaylist.isNotEmpty()) {
            DropdownMenuItem(
                text = { Text("Dodaj do playlisty…") },
                leadingIcon = { Icon(Icons.AutoMirrored.Rounded.PlaylistAdd, contentDescription = null) },
                onClick = { onDismiss(); playlistPicker(tracksForPlaylist) }
            )
        }
        if (onPlayNext != null) {
            DropdownMenuItem(
                text = { Text("Zagraj następne") },
                leadingIcon = { Icon(Icons.AutoMirrored.Rounded.PlaylistPlay, contentDescription = null) },
                onClick = { onDismiss(); onPlayNext() }
            )
        }
        if (onAddToQueue != null) {
            DropdownMenuItem(
                text = { Text("Dodaj do kolejki") },
                leadingIcon = { Icon(Icons.AutoMirrored.Rounded.QueueMusic, contentDescription = null) },
                onClick = { onDismiss(); onAddToQueue() }
            )
        }
        val single = tracksForPlaylist.singleOrNull()
        if (mixFromTrack != null && single != null) {
            DropdownMenuItem(
                text = { Text("Miks z tego utworu") },
                leadingIcon = { Icon(Icons.Rounded.AutoAwesome, contentDescription = null) },
                onClick = { onDismiss(); mixFromTrack(single) }
            )
        }
        if (tagEditor != null && single != null && TagEditor.isSupported(single.fileName)) {
            DropdownMenuItem(
                text = { Text("Edytuj tagi…") },
                leadingIcon = { Icon(Icons.Rounded.Edit, contentDescription = null) },
                onClick = { onDismiss(); tagEditor(single) }
            )
        }
        if (onDelete != null) {
            DropdownMenuItem(
                text = { Text("Usuń…") },
                leadingIcon = { Icon(Icons.Rounded.DeleteOutline, contentDescription = null) },
                onClick = { onDismiss(); onDelete() }
            )
        }
    }
}
