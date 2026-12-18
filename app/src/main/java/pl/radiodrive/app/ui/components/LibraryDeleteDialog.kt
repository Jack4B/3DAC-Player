package pl.radiodrive.app.ui.components

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.DeleteForever
import androidx.compose.material.icons.rounded.VisibilityOff
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import pl.radiodrive.app.data.LibraryDeleteScope
import pl.radiodrive.app.data.LibraryDeleteTarget

/**
 * Unified, safe 2-choice deletion confirmation dialog for Music Tracks, Albums/Groups, and Audiobooks:
 *  1) Safe removal from app library only (hides from index; source files stay untouched on phone).
 *  2) Permanent removal from BOTH library AND phone storage (deletes SAF source audio file(s)).
 */
@Composable
fun LibraryDeleteConfirmDialog(
    target: LibraryDeleteTarget,
    onConfirm: (LibraryDeleteScope) -> Unit,
    onDismiss: () -> Unit
) {
    val filesWord = when {
        target.fileCount == 1 -> "1 plik audio"
        target.fileCount in 2..4 -> "${target.fileCount} pliki audio"
        else -> "${target.fileCount} plików audio"
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Text(
                text = "Usuń ${target.kindLabelPl}",
                fontWeight = FontWeight.Bold
            )
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(
                    text = "„${target.displayTitle}” ($filesWord)",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = "Wybierz, czy chcesz usunąć pozycję tylko z biblioteki 3DAC Player, czy trwale skasować pliki źródłowe z pamięci telefonu.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Spacer(modifier = Modifier.height(2.dp))

                FilledTonalButton(
                    onClick = { onConfirm(LibraryDeleteScope.LIBRARY_ONLY) },
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Icon(Icons.Rounded.VisibilityOff, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(modifier = Modifier.width(8.dp))
                    Text("Usuń tylko z biblioteki aplikacji", maxLines = 1, overflow = TextOverflow.Ellipsis)
                }

                Button(
                    onClick = { onConfirm(LibraryDeleteScope.LIBRARY_AND_SOURCE_FILES) },
                    shape = RoundedCornerShape(14.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = MaterialTheme.colorScheme.error,
                        contentColor = MaterialTheme.colorScheme.onError
                    ),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Icon(Icons.Rounded.DeleteForever, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(modifier = Modifier.width(8.dp))
                    Text("Usuń z biblioteki i pliki z telefonu", maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
            }
        },
        confirmButton = {},
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("Anuluj")
            }
        }
    )
}
