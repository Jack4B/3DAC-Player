package pl.radiodrive.app.ui.screens

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.ExpandLess
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material.icons.rounded.Image
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import pl.radiodrive.app.data.AuditAlbum
import pl.radiodrive.app.data.LibraryAudit
import pl.radiodrive.app.data.LibraryAuditReport
import pl.radiodrive.app.data.TrackTags
import pl.radiodrive.app.model.OfflineTrack

/** Opens the tag editor for a track (provided by MainActivity). */
val LocalTagEditor = staticCompositionLocalOf<((OfflineTrack) -> Unit)?> { null }

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun TagEditorSheet(
    track: OfflineTrack,
    tags: TrackTags?,
    busy: Boolean,
    error: String?,
    onSave: (TrackTags) -> Unit,
    onDismiss: () -> Unit
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = sheetState) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .navigationBarsPadding()
                .padding(horizontal = 20.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Text("Edytuj tagi", style = MaterialTheme.typography.titleLarge)
            Text(track.fileName, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            if (tags == null) {
                LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
            } else {
                var title by rememberSaveable(track.uriString) { mutableStateOf(tags.title) }
                var artist by rememberSaveable(track.uriString) { mutableStateOf(tags.artist) }
                var album by rememberSaveable(track.uriString) { mutableStateOf(tags.album) }
                var albumArtist by rememberSaveable(track.uriString) { mutableStateOf(tags.albumArtist) }
                var number by rememberSaveable(track.uriString) { mutableStateOf(tags.trackNumber) }
                var year by rememberSaveable(track.uriString) { mutableStateOf(tags.year) }
                var genre by rememberSaveable(track.uriString) { mutableStateOf(tags.genre) }
                OutlinedTextField(title, { title = it }, label = { Text("Tytuł") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                OutlinedTextField(artist, { artist = it }, label = { Text("Wykonawca") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                OutlinedTextField(album, { album = it }, label = { Text("Album") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                OutlinedTextField(albumArtist, { albumArtist = it }, label = { Text("Wykonawca albumu") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        number, { number = it.filter(Char::isDigit).take(3) }, label = { Text("Nr") }, singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number), modifier = Modifier.weight(1f)
                    )
                    OutlinedTextField(year, { year = it.take(10) }, label = { Text("Rok") }, singleLine = true, modifier = Modifier.weight(1f))
                }
                OutlinedTextField(genre, { genre = it }, label = { Text("Gatunek") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                if (error != null) Text(error, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodyMedium)
                Text(
                    "Zmiany trafiają do pliku, więc zobaczą je też inne odtwarzacze. Okładki ustawisz w opcjach albumu.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                if (busy) LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
                Button(
                    onClick = { onSave(TrackTags(title, artist, album, albumArtist, number, year, genre)) },
                    enabled = !busy && title.isNotBlank(),
                    modifier = Modifier.fillMaxWidth()
                ) { Text("Zapisz w pliku") }
                TextButton(onClick = onDismiss) { Text("Anuluj") }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun LibraryAuditSheet(
    report: LibraryAuditReport?,
    onEditTags: (OfflineTrack) -> Unit,
    onDeleteTrack: (OfflineTrack) -> Unit,
    onFixArtwork: (AuditAlbum) -> Unit,
    onDismiss: () -> Unit
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = sheetState) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .navigationBarsPadding()
                .padding(horizontal = 20.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Text("Audyt biblioteki", style = MaterialTheme.typography.titleLarge)
            if (report == null) {
                LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
                return@Column
            }
            Text(
                if (report.issueCount == 0) "Wszystko w porządku: brak duplikatów, braków w tagach i okładkach."
                else "Do poprawy: ${report.issueCount}. Dotknij grupy, żeby zobaczyć pliki.",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            AuditGroup("Duplikaty", report.duplicates.size, "Ten sam utwór kilka razy. Zostaw najlepszy plik, resztę usuń.") {
                report.duplicates.forEach { group ->
                    Text(
                        "${group.first().artist} – ${group.first().title}",
                        style = MaterialTheme.typography.labelLarge,
                        modifier = Modifier.padding(top = 6.dp)
                    )
                    group.forEach { t ->
                        AuditTrackRow(t, details = trackDetails(t), onEdit = null, onDelete = { onDeleteTrack(t) })
                    }
                }
            }
            AuditGroup("Brak okładki", report.missingArtwork.size, "Albumy bez okładki w pliku ani w folderze.") {
                report.missingArtwork.forEach { a ->
                    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
                        Column(Modifier.weight(1f)) {
                            Text(a.title, style = MaterialTheme.typography.bodyMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            Text("${a.artist} · ${a.tracks.size} utw.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        IconButton(onClick = { onFixArtwork(a) }) { Icon(Icons.Rounded.Image, contentDescription = "Dodaj okładkę: ${a.title}") }
                    }
                }
            }
            AuditGroup("Braki w tagach", report.missingTags.size, "Bez wykonawcy, albumu albo z tytułem typu „Track 01”.") {
                report.missingTags.forEach { t -> AuditTrackRow(t, details = t.fileName, onEdit = { onEditTags(t) }, onDelete = null) }
            }
            AuditGroup("Nieczytelne pliki", report.unreadable.size, "Nie da się odczytać długości: plik może być uszkodzony.") {
                report.unreadable.forEach { t -> AuditTrackRow(t, details = t.fileName, onEdit = null, onDelete = { onDeleteTrack(t) }) }
            }
            AuditGroup("Niska jakość", report.lowQuality.size, "Pliki stratne poniżej 128 kbps: słychać to na dobrych słuchawkach.") {
                report.lowQuality.forEach { t -> AuditTrackRow(t, details = trackDetails(t), onEdit = null, onDelete = { onDeleteTrack(t) }) }
            }
        }
    }
}

private fun trackDetails(t: OfflineTrack): String {
    val ext = t.fileName.substringAfterLast('.', "").uppercase()
    val kbps = LibraryAudit.kbps(t)
    return listOfNotNull(ext.ifBlank { null }, if (kbps > 0) "$kbps kbps" else null, formatMs(t.durationMs), t.folderName.ifBlank { null })
        .joinToString(" · ")
}

@Composable
private fun AuditGroup(title: String, count: Int, hint: String, content: @Composable () -> Unit) {
    var open by remember { mutableStateOf(false) }
    HorizontalDivider()
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier.fillMaxWidth().clickable(enabled = count > 0) { open = !open }.padding(vertical = 6.dp)
    ) {
        Column(Modifier.weight(1f)) {
            Text("$title: $count", style = MaterialTheme.typography.titleMedium)
            Text(hint, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        if (count > 0) Icon(if (open) Icons.Rounded.ExpandLess else Icons.Rounded.ExpandMore, contentDescription = if (open) "Zwiń" else "Rozwiń")
    }
    if (open) Column(verticalArrangement = Arrangement.spacedBy(2.dp)) { content() }
}

@Composable
private fun AuditTrackRow(track: OfflineTrack, details: String, onEdit: (() -> Unit)?, onDelete: (() -> Unit)?) {
    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
        Column(Modifier.weight(1f)) {
            Text(track.title.ifBlank { track.fileName }, style = MaterialTheme.typography.bodyMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(details, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        if (onEdit != null) IconButton(onClick = onEdit) { Icon(Icons.Rounded.Edit, contentDescription = "Edytuj tagi: ${track.title}") }
        if (onDelete != null) IconButton(onClick = onDelete) { Icon(Icons.Rounded.DeleteOutline, contentDescription = "Usuń: ${track.title}") }
    }
}
