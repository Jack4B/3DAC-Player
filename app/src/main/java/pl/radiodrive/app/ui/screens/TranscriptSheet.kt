package pl.radiodrive.app.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.collectIsDraggedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import pl.radiodrive.app.data.TranscriptLine
import pl.radiodrive.app.data.Transcripts
import pl.radiodrive.app.ui.components.rememberExpandedSheetState
import pl.radiodrive.app.ui.theme.AppShapes
import pl.radiodrive.app.util.TimeFormatters

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun TranscriptSheet(lines: List<TranscriptLine>?, positionMs: Long, onSeek: (Long) -> Unit, onRetry: () -> Unit, onDismiss: () -> Unit) {
    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = rememberExpandedSheetState()) {
        TranscriptContent(lines, positionMs, onSeek, onRetry)
    }
}

/** What is being said, highlighted and followed; a tapped sentence is played. [positionMs] is in the episode's time. */
@Composable
internal fun TranscriptContent(lines: List<TranscriptLine>?, positionMs: Long, onSeek: (Long) -> Unit, onRetry: () -> Unit) {
    Column(
        modifier = Modifier.fillMaxWidth().navigationBarsPadding().padding(horizontal = 18.dp, vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Text("Transkrypcja", style = MaterialTheme.typography.titleLarge)
        if (lines == null) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp), modifier = Modifier.padding(vertical = 24.dp)) {
                CircularProgressIndicator(modifier = Modifier.size(22.dp))
                Text("Pobieram tekst odcinka…")
            }
            return@Column
        }
        if (lines.isEmpty()) {
            Text("Nie udało się pobrać transkrypcji tego odcinka.", style = MaterialTheme.typography.bodyMedium)
            TextButton(onClick = onRetry) { Text("Spróbuj ponownie") }
            return@Column
        }
        val timed = remember(lines) { Transcripts.hasTimes(lines) }
        var query by remember { mutableStateOf("") }
        val shown = remember(lines, query) { if (query.isBlank()) lines.indices.toList() else Transcripts.find(lines, query) }
        val current = Transcripts.lineAt(lines, positionMs)
        val listState = rememberLazyListState((current - 2).coerceAtLeast(0))
        // follows the speech until the list is moved by hand
        var follow by remember { mutableStateOf(true) }
        val dragged by listState.interactionSource.collectIsDraggedAsState()
        LaunchedEffect(dragged) { if (dragged) follow = false }
        val searching by rememberUpdatedState(query.isNotBlank())
        LaunchedEffect(current, follow, query.isBlank()) {
            if (follow && !searching && current >= 0) listState.animateScrollToItem((current - 2).coerceAtLeast(0))
        }
        OutlinedTextField(
            value = query,
            onValueChange = { query = it },
            label = { Text("Szukaj w tekście") },
            singleLine = true,
            trailingIcon = if (query.isEmpty()) null else ({ IconButton(onClick = { query = "" }) { Icon(Icons.Rounded.Close, contentDescription = "Wyczyść") } }),
            modifier = Modifier.fillMaxWidth()
        )
        when {
            shown.isEmpty() -> Text("Nie ma takich słów w tym odcinku.", style = MaterialTheme.typography.bodyMedium)
            !timed -> Text(
                "Ta transkrypcja nie ma czasów, więc nie da się przejść do zdania.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            !follow && query.isBlank() -> TextButton(onClick = { follow = true }) { Text("Wróć do miejsca odtwarzania") }
        }
        val height = with(LocalDensity.current) { LocalWindowInfo.current.containerSize.height.toDp() }
        LazyColumn(
            state = listState,
            modifier = Modifier.fillMaxWidth().height((height * 0.6f).coerceAtLeast(160.dp)),
            contentPadding = PaddingValues(bottom = 16.dp)
        ) {
            items(shown.size, key = { shown[it] }) { n ->
                val i = shown[n]
                val line = lines[i]
                val newSpeaker = line.speaker.isNotBlank() && (query.isNotBlank() || line.speaker != lines.getOrNull(i - 1)?.speaker)
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(AppShapes.small)
                        .background(if (i == current) MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.65f) else Color.Transparent)
                        .clickable(enabled = line.startMs >= 0L, onClickLabel = "Graj od tego zdania") {
                            onSeek(line.startMs)
                            follow = true
                        }
                        .padding(horizontal = 10.dp, vertical = 8.dp),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    if (line.startMs >= 0L) {
                        Text(TimeFormatters.formatTimestamp(line.startMs), style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.primary)
                    }
                    Column {
                        if (newSpeaker) Text(line.speaker, style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.Bold)
                        Text(line.text, style = MaterialTheme.typography.bodyLarge, fontWeight = if (i == current) FontWeight.Medium else FontWeight.Normal)
                    }
                }
            }
        }
    }
}
