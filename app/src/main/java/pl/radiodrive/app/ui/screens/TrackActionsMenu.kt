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
    val single = tracksForPlaylist.singleOrNull()
    DropdownMenu(expanded = expanded, onDismissRequest = onDismiss) {
        if (onPlayNext != null) MenuLine("Zagraj następne", Icons.AutoMirrored.Rounded.PlaylistPlay) { onDismiss(); onPlayNext() }
        if (onAddToQueue != null) MenuLine("Dodaj do kolejki", Icons.AutoMirrored.Rounded.PlaylistAdd) { onDismiss(); onAddToQueue() }
        if (playlistPicker != null && tracksForPlaylist.isNotEmpty()) {
            MenuLine("Dodaj do playlisty…", Icons.AutoMirrored.Rounded.QueueMusic) { onDismiss(); playlistPicker(tracksForPlaylist) }
        }
        if (mixFromTrack != null && single != null) MenuLine("Miks z tego utworu", Icons.Rounded.AutoAwesome) { onDismiss(); mixFromTrack(single) }
        if (tagEditor != null && single != null && TagEditor.isSupported(single.fileName)) {
            MenuLine("Edytuj tagi…", Icons.Rounded.Edit) { onDismiss(); tagEditor(single) }
        }
        if (onDelete != null) MenuLine("Usuń…", Icons.Rounded.DeleteOutline, removes = true) { onDismiss(); onDelete() }
    }
}
