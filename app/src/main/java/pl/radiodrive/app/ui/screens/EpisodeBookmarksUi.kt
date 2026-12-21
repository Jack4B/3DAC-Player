package pl.radiodrive.app.ui.screens

import android.content.Context
import android.content.Intent
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.BookmarkAdd
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import pl.radiodrive.app.data.EpisodeBookmark
import pl.radiodrive.app.data.EpisodeBookmarks
import pl.radiodrive.app.ui.components.rememberExpandedSheetState
import pl.radiodrive.app.util.TimeFormatters
import pl.radiodrive.app.util.quietly

/**
 * Saved moments: of the episode in the player (with [onAdd]) or of all episodes, newest first.
 * Tap plays from there; a YouTube moment is shared as a link that opens at that second.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun EpisodeBookmarksSheet(
    bookmarks: List<EpisodeBookmark>,
    onPlay: (EpisodeBookmark) -> Unit,
    onDelete: (Long) -> Unit,
    onDismiss: () -> Unit,
    /** Saves the current moment with a note; null outside the player. */
    onAdd: ((String) -> Unit)? = null
) {
    val context = LocalContext.current
    var note by rememberSaveable { mutableStateOf("") }
    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = rememberExpandedSheetState()) {
        Column(
            modifier = Modifier.fillMaxWidth().navigationBarsPadding().padding(horizontal = 18.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Text(if (onAdd != null) "Zakładki odcinka" else "Zakładki w odcinkach", style = MaterialTheme.typography.titleLarge)
            if (onAdd != null) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        value = note,
                        onValueChange = { note = it.take(200) },
                        label = { Text("Notatka (opcjonalnie)") },
                        singleLine = true,
                        modifier = Modifier.weight(1f)
                    )
                    Button(onClick = { onAdd(note); note = "" }) {
                        Icon(Icons.Rounded.BookmarkAdd, contentDescription = null)
                        Text("Zapisz", modifier = Modifier.padding(start = 6.dp))
                    }
                }
            }
            if (bookmarks.isEmpty()) {
                Text(
                    "Brak zakładek. Zapisz moment, do którego chcesz wrócić albo który chcesz komuś wysłać.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(bottom = 16.dp)
                )
            }
            LazyColumn(verticalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.fillMaxWidth().heightIn(max = 440.dp)) {
                items(bookmarks, key = { it.createdAtMs }) { b ->
                    BookmarkRow(b, showEpisode = onAdd == null, onPlay = { onPlay(b) }, onShare = { share(context, b) }, onDelete = { onDelete(b.createdAtMs) })
                }
            }
        }
    }
}

@Composable
private fun BookmarkRow(b: EpisodeBookmark, showEpisode: Boolean, onPlay: () -> Unit, onShare: () -> Unit, onDelete: () -> Unit) {
    val time = TimeFormatters.formatTimestamp(b.positionMs)
    Surface(onClick = onPlay, shape = RoundedCornerShape(14.dp), color = MaterialTheme.colorScheme.surfaceContainerLow, modifier = Modifier.fillMaxWidth()) {
        Row(Modifier.padding(start = 14.dp, end = 4.dp, top = 6.dp, bottom = 6.dp), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(
                    if (b.note.isBlank()) time else "$time · ${b.note}",
                    style = MaterialTheme.typography.bodyLarge,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
                if (showEpisode) {
                    Text(
                        "${b.title} · ${b.podcast}",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
            IconButton(onClick = onShare) { Icon(Icons.Rounded.Share, contentDescription = "Udostępnij od $time") }
            IconButton(onClick = onDelete) { Icon(Icons.Rounded.Delete, contentDescription = "Usuń zakładkę $time") }
        }
    }
}

private fun share(context: Context, b: EpisodeBookmark) = quietly {
    val send = Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, EpisodeBookmarks.shareText(b))
    context.startActivity(Intent.createChooser(send, "Udostępnij moment odcinka").addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
}
