package pl.radiodrive.app.ui.screens

import android.content.ClipData
import android.content.ClipboardManager
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.FileUpload
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.RemoveCircleOutline
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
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
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import pl.radiodrive.app.data.TrackMatch
import pl.radiodrive.app.data.YouTubeImportState
import pl.radiodrive.app.ui.components.rememberExpandedSheetState
import pl.radiodrive.app.ui.theme.AppShapes
import pl.radiodrive.app.util.plural

/**
 * "Import z YouTube": turns a YouTube / YouTube Music playlist into a playlist of the user's own
 * music files. Only song names travel; the sheet says so up front.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun YouTubeImportSheet(
    state: YouTubeImportState,
    initialText: String,
    onMatchText: (String) -> Unit,
    onPickCsv: () -> Unit,
    onSave: (name: String, skipped: Set<Int>) -> Unit,
    onReset: () -> Unit,
    onDismiss: () -> Unit
) {
    val sheetState = rememberExpandedSheetState()
    var text by rememberSaveable(initialText) { mutableStateOf(initialText) }
    // Keyed on the result so a new import starts with its own name and every found song ticked.
    var name by rememberSaveable(state.name, state.matches.size) { mutableStateOf(state.name) }
    var skipped by remember(state.matches) { mutableStateOf(emptySet<Int>()) }
    val context = LocalContext.current

    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = sheetState) {
        LazyColumn(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .padding(horizontal = 20.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            item(key = "title") {
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text("Import z YouTube", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
                    Text(
                        "Przenosi listę utworów z YouTube lub YouTube Music i dopasowuje ją do Twoich plików. " +
                            "Dźwięk nie jest pobierany z YouTube – grają Twoje pliki FLAC/MP3.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }

            when {
                state.working -> item(key = "working") {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.padding(vertical = 12.dp)) {
                        Text(state.stage, style = MaterialTheme.typography.bodyMedium)
                        if (state.total > 0) {
                            LinearProgressIndicator(
                                progress = { state.progress.toFloat() / state.total },
                                modifier = Modifier.fillMaxWidth()
                            )
                            Text(
                                "${state.progress} / ${state.total}",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        } else {
                            LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
                        }
                        TextButton(onClick = onReset) { Text("Przerwij") }
                    }
                }

                state.hasResult -> {
                    item(key = "summary") {
                        ResultSummary(state, name, onNameChange = { name = it })
                    }
                    item(key = "actions") {
                        val toSave = state.matches.indices.count { state.matches[it].found && it !in skipped }
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), itemVerticalAlignment = Alignment.CenterVertically) {
                            Button(onClick = { onSave(name, skipped) }, enabled = toSave > 0) {
                                Text("Utwórz playlistę ($toSave)")
                            }
                            TextButton(onClick = onReset) { Text("Od nowa") }
                        }
                    }
                    val found = state.matches.withIndex().filter { it.value.found }
                    if (found.isNotEmpty()) {
                        item(key = "found_header") { PlaylistSectionHeader("W bibliotece (${found.size})") }
                        itemsIndexed(found, key = { _, iv -> "f${iv.index}" }) { _, iv ->
                            FoundRow(
                                match = iv.value,
                                checked = iv.index !in skipped,
                                onToggle = { skipped = if (iv.index in skipped) skipped - iv.index else skipped + iv.index }
                            )
                        }
                    }
                    val missing = state.missing
                    if (missing.isNotEmpty()) {
                        item(key = "missing_header") {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Column(Modifier.weight(1f)) { PlaylistSectionHeader("Brakuje w bibliotece (${missing.size})") }
                                TextButton(onClick = {
                                    val list = missing.joinToString("\n") { it.wanted.label }
                                    context.getSystemService(ClipboardManager::class.java)
                                        ?.setPrimaryClip(ClipData.newPlainText("Brakujące utwory", list))
                                }) {
                                    Icon(Icons.Rounded.ContentCopy, contentDescription = null, modifier = Modifier.size(16.dp))
                                    Spacer(Modifier.width(6.dp))
                                    Text("Kopiuj listę")
                                }
                            }
                        }
                        itemsIndexed(missing, key = { i, _ -> "m$i" }) { _, m -> MissingRow(m) }
                    }
                }

                else -> item(key = "input") {
                    InputForm(
                        text = text,
                        onTextChange = { text = it },
                        error = state.error,
                        onMatch = { onMatchText(text) },
                        onPickCsv = onPickCsv
                    )
                }
            }
            item(key = "bottom") { Spacer(Modifier.size(16.dp)) }
        }
    }
}

@Composable
private fun InputForm(
    text: String,
    onTextChange: (String) -> Unit,
    error: String,
    onMatch: () -> Unit,
    onPickCsv: () -> Unit
) {
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        OutlinedTextField(
            value = text,
            onValueChange = onTextChange,
            label = { Text("Link do playlisty lub lista utworów") },
            placeholder = { Text("https://music.youtube.com/playlist?list=…\nlub: Wykonawca – Tytuł (po jednym w wierszu)") },
            minLines = 4,
            maxLines = 10,
            modifier = Modifier.fillMaxWidth()
        )
        if (error.isNotBlank()) {
            Text(error, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error)
        }
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Button(onClick = onMatch, enabled = text.isNotBlank()) {
                Icon(Icons.Rounded.Search, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(6.dp))
                Text("Dopasuj")
            }
            OutlinedButton(onClick = onPickCsv) {
                Icon(Icons.Rounded.FileUpload, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(6.dp))
                Text("Plik CSV")
            }
        }
        Surface(
            shape = AppShapes.medium,
            color = MaterialTheme.colorScheme.surfaceContainerHigh,
            modifier = Modifier.fillMaxWidth()
        ) {
            Row(Modifier.padding(12.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Icon(Icons.Rounded.Info, contentDescription = null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(20.dp))
                Text(
                    "Cała playlista lub polubione: takeout.google.com → zaznacz „YouTube i YouTube Music” → " +
                        "„playlisty” lub „muzyka (biblioteka)”. Rozpakuj archiwum i wybierz tu plik .csv.\n" +
                        "Link do playlisty działa dla list publicznych i niepublicznych, ale YouTube podaje z niego tylko ok. 15 pierwszych pozycji.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
    }
}

@Composable
private fun ResultSummary(state: YouTubeImportState, name: String, onNameChange: (String) -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(
            "Znaleziono ${state.foundCount} z ${plural(state.matches.size, "utworu", "utworów", "utworów")}",
            style = MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.SemiBold
        )
        if (state.unnamed > 0) {
            Text(
                "${state.unnamed} filmów pominięto – YouTube nie podał ich tytułów (prywatne lub usunięte).",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        if (state.note.isNotBlank()) {
            Text(state.note, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.tertiary)
        }
        OutlinedTextField(
            value = name,
            onValueChange = { onNameChange(it.take(80)) },
            label = { Text("Nazwa playlisty") },
            singleLine = true,
            modifier = Modifier.fillMaxWidth()
        )
    }
}

@Composable
private fun FoundRow(match: TrackMatch, checked: Boolean, onToggle: () -> Unit) {
    val track = match.track ?: return
    Surface(
        onClick = onToggle,
        shape = AppShapes.medium,
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        modifier = Modifier.fillMaxWidth()
    ) {
        Row(Modifier.padding(horizontal = 8.dp, vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
            Checkbox(checked = checked, onCheckedChange = { onToggle() })
            Column(Modifier.weight(1f)) {
                Text(
                    listOf(track.artist, track.title).filter { it.isNotBlank() }.joinToString(" – "),
                    style = MaterialTheme.typography.bodyMedium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    "YouTube: ${match.wanted.label}",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            if (match.confidence >= 90) {
                Icon(
                    Icons.Rounded.CheckCircle,
                    contentDescription = "Pewne dopasowanie",
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(18.dp)
                )
            }
        }
    }
}

@Composable
private fun MissingRow(match: TrackMatch) {
    Row(Modifier.padding(horizontal = 8.dp, vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
        Icon(
            Icons.Rounded.RemoveCircleOutline,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.size(18.dp)
        )
        Spacer(Modifier.width(10.dp))
        Text(
            match.wanted.label,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis
        )
    }
}
