package pl.radiodrive.app.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import pl.radiodrive.app.data.BookSeries
import pl.radiodrive.app.data.SeriesChoice
import pl.radiodrive.app.data.SeriesPlace
import pl.radiodrive.app.data.SeriesVolume
import pl.radiodrive.app.model.Audiobook

/** All volumes of the series on a book's page; the shown one is marked. */
@Composable
internal fun BookSeriesCard(series: BookSeries, bookId: String, onOpenBook: (Audiobook) -> Unit) {
    Surface(shape = RoundedCornerShape(20.dp), color = MaterialTheme.colorScheme.surfaceContainer, modifier = Modifier.fillMaxWidth()) {
        Column(modifier = Modifier.padding(10.dp)) {
            Text(
                "Cykl „${series.title}” · przeczytane ${series.volumes.count { it.book.isCompleted }} z ${series.volumes.size}",
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.Bold,
                modifier = Modifier.padding(horizontal = 6.dp, vertical = 4.dp)
            )
            series.volumes.forEach { v ->
                val shown = v.book.id == bookId
                val pct = (v.book.progressFraction * 100).toInt()
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(12.dp))
                        .background(if (shown) MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.6f) else Color.Transparent)
                        .clickable(enabled = !shown) { onOpenBook(v.book) }
                        .padding(horizontal = 8.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Text(
                        v.number?.let(SeriesVolume::numberText) ?: "–",
                        style = MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.widthIn(min = 22.dp)
                    )
                    Text(v.book.title, style = MaterialTheme.typography.bodyLarge, maxLines = 2, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
                    if (v.book.isCompleted) {
                        Icon(Icons.Rounded.CheckCircle, contentDescription = "Przeczytana", tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(18.dp))
                    } else if (pct > 0) {
                        Text("$pct%", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
            }
        }
    }
}

/** In the player, after the end of a book. */
@Composable
internal fun NextVolumeButton(next: SeriesVolume, onClick: () -> Unit) {
    FilledTonalButton(onClick = onClick, modifier = Modifier.fillMaxWidth()) {
        Icon(Icons.Rounded.PlayArrow, contentDescription = null, modifier = Modifier.size(20.dp))
        Text(
            listOf("Następny", next.label).filter { it.isNotBlank() }.joinToString(" ") + ": ${next.book.title}",
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.padding(start = 6.dp)
        )
    }
}

/** Series and volume set by hand. [found]: what the title and folder say; [choice]: what was set before. */
@Composable
internal fun BookSeriesDialog(
    found: SeriesPlace?,
    choice: SeriesChoice?,
    onSave: (SeriesChoice?) -> Unit,
    onDismiss: () -> Unit
) {
    var series by remember { mutableStateOf(choice?.series ?: found?.series.orEmpty()) }
    var number by remember { mutableStateOf((if (choice != null) choice.number else found?.number)?.let(SeriesVolume::numberText).orEmpty()) }
    val parsed = number.trim().replace(',', '.').toFloatOrNull()?.takeIf { it in 0f..999f }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Cykl i numer tomu") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                OutlinedTextField(series, { series = it.take(100) }, label = { Text("Nazwa cyklu") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                OutlinedTextField(
                    number, { number = it.take(5) },
                    label = { Text("Numer tomu") },
                    singleLine = true,
                    isError = number.isNotBlank() && parsed == null,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                    modifier = Modifier.fillMaxWidth()
                )
                Text(
                    "Tomy o tej samej nazwie cyklu trafiają razem. Cykl pokazuje się od dwóch książek.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                if (choice != null) TextButton(onClick = { onSave(null) }) { Text("Wykryj automatycznie") }
                if (choice?.series?.isBlank() != true) TextButton(onClick = { onSave(SeriesChoice("")) }) { Text("Ta książka nie jest z cyklu") }
            }
        },
        confirmButton = {
            Button(onClick = { onSave(SeriesChoice(series.trim(), parsed)) }, enabled = series.isNotBlank() && (number.isBlank() || parsed != null)) { Text("Zapisz") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Anuluj") } }
    )
}
