package pl.radiodrive.app.ui.screens

import androidx.compose.foundation.horizontalScroll
import androidx.compose.material3.OutlinedTextField
import android.content.ClipData
import android.content.ClipboardManager
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.BookmarkAdd
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Lyrics
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import pl.radiodrive.app.data.SmartLibraryEngine
import pl.radiodrive.app.model.RadioHistoryEntry
import pl.radiodrive.app.model.SavedRadioTrack
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

// ==================== RADIO HISTORY SHEET ====================

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun RadioHistorySheet(
    entries: List<RadioHistoryEntry>,
    savedTracks: List<SavedRadioTrack>,
    onDismiss: () -> Unit,
    onClearHistory: () -> Unit,
    onSaveEntryToRadar: (RadioHistoryEntry) -> Unit,
    onRemoveSavedTrack: (String) -> Unit,
    onOpenLyrics: (String) -> Unit,
    onCopied: (String) -> Unit
) {
    val context = LocalContext.current
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val timeFormatter = remember { SimpleDateFormat("HH:mm", Locale.getDefault()) }
    var selectedTab by remember { mutableIntStateOf(0) } // 0 = Historia, 1 = Radar (Zapisane)
    var historyQuery by remember { mutableStateOf("") }
    var historyStation by remember { mutableStateOf<String?>(null) }
    val historyStations = remember(entries) { entries.map { it.stationName }.filter { it.isNotBlank() }.distinct() }
    val filteredHistory = remember(entries, historyQuery, historyStation) {
        pl.radiodrive.app.data.RadioHistoryStore.filter(entries, historyQuery, historyStation)
    }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        modifier = Modifier.statusBarsPadding(),
        containerColor = MaterialTheme.colorScheme.surface
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .padding(horizontal = 18.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text("Historia i Radar z radia", style = MaterialTheme.typography.titleLarge)
                    Text(
                        text = "Zapamiętuj utwory z trasy, sprawdzaj teksty i kopiuj tytuły.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                if (selectedTab == 0 && entries.isNotEmpty()) {
                    OutlinedButton(onClick = onClearHistory, shape = RoundedCornerShape(12.dp)) {
                        Text("Wyczyść")
                    }
                } else if (selectedTab == 1 && savedTracks.isNotEmpty()) {
                    FilledTonalButton(
                        onClick = {
                            val exported = SmartLibraryEngine.formatRadarPlaylistText(savedTracks)
                            val clipboard = context.getSystemService(ClipboardManager::class.java)
                            clipboard?.setPrimaryClip(ClipData.newPlainText("3DAC Player Radar", exported))
                            onCopied("Lista Radar (${savedTracks.size} utworów)")
                        },
                        shape = RoundedCornerShape(12.dp),
                        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp)
                    ) {
                        Icon(Icons.Rounded.ContentCopy, contentDescription = null, modifier = Modifier.size(15.dp))
                        Spacer(modifier = Modifier.width(4.dp))
                        Text("Eksportuj", style = MaterialTheme.typography.labelMedium)
                    }
                }
            }

            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                FilterChip(
                    selected = selectedTab == 0,
                    onClick = { selectedTab = 0 },
                    label = { Text("Ostatnio (${entries.size})") }
                )
                FilterChip(
                    selected = selectedTab == 1,
                    onClick = { selectedTab = 1 },
                    label = { Text("Radar · Zapisane (${savedTracks.size})") }
                )
            }

            if (selectedTab == 0) {
                if (entries.isEmpty()) {
                    Surface(
                        shape = RoundedCornerShape(18.dp),
                        color = MaterialTheme.colorScheme.surfaceContainer,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(
                            text = "Historia jest pusta. Gdy stacja prześle tytuł utworu (ICY), pojawi się tutaj automatycznie.",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(18.dp)
                        )
                    }
                    Spacer(modifier = Modifier.height(12.dp))
                } else {
                    OutlinedTextField(
                        value = historyQuery,
                        onValueChange = { historyQuery = it.take(80) },
                        placeholder = { Text("Szukaj utworu lub stacji") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    if (historyStations.size > 1) {
                        Row(
                            modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            FilterChip(selected = historyStation == null, onClick = { historyStation = null }, label = { Text("Wszystkie") })
                            historyStations.forEach { st ->
                                FilterChip(
                                    selected = historyStation == st,
                                    onClick = { historyStation = if (historyStation == st) null else st },
                                    label = { Text(st, maxLines = 1) }
                                )
                            }
                        }
                    }
                    LazyColumn(
                        modifier = Modifier.fillMaxWidth().height(420.dp),
                        contentPadding = PaddingValues(bottom = 16.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        if (filteredHistory.isEmpty()) {
                            item(key = "history_no_match") {
                                Text(
                                    "Brak wyników.",
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.padding(8.dp)
                                )
                            }
                        }
                        val nowMs = System.currentTimeMillis()
                        filteredHistory.groupBy { pl.radiodrive.app.data.RadioHistoryStore.dayLabel(it.timestampMs, nowMs) }
                            .forEach { (day, dayEntries) ->
                                item(key = "history_day_$day") {
                                    Text(
                                        "$day · ${dayEntries.size}",
                                        style = MaterialTheme.typography.labelLarge,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        modifier = Modifier.padding(start = 4.dp, top = 4.dp)
                                    )
                                }
                                itemsIndexed(dayEntries, key = { idx, item -> "${day}_${item.timestampMs}_$idx" }) { _, entry ->
                                    Surface(
                                        onClick = {
                                            val clipboard = context.getSystemService(ClipboardManager::class.java)
                                            clipboard?.setPrimaryClip(ClipData.newPlainText("3DAC Player", entry.trackTitle))
                                            onCopied(entry.trackTitle)
                                        },
                                        shape = RoundedCornerShape(16.dp),
                                        color = MaterialTheme.colorScheme.surfaceContainer,
                                        modifier = Modifier.fillMaxWidth()
                                    ) {
                                        Row(
                                            modifier = Modifier.padding(start = 12.dp, end = 4.dp, top = 10.dp, bottom = 10.dp),
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                                        ) {
                                            Text(
                                                text = timeFormatter.format(Date(entry.timestampMs)),
                                                style = MaterialTheme.typography.labelLarge,
                                                color = MaterialTheme.colorScheme.primary
                                            )
                                            Column(modifier = Modifier.weight(1f)) {
                                                Text(entry.trackTitle, style = MaterialTheme.typography.titleMedium, maxLines = 2, overflow = TextOverflow.Ellipsis)
                                                Text(entry.stationName, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1)
                                            }
                                            IconButton(onClick = { onSaveEntryToRadar(entry) }, modifier = Modifier.size(34.dp)) {
                                                Icon(Icons.Rounded.BookmarkAdd, contentDescription = "Zapisz do Radaru", tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(18.dp))
                                            }
                                            IconButton(onClick = { onOpenLyrics(entry.trackTitle) }, modifier = Modifier.size(34.dp)) {
                                                Icon(Icons.Rounded.Lyrics, contentDescription = "Tekst", tint = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.size(18.dp))
                                            }
                                            IconButton(onClick = {
                                                val search = android.content.Intent(android.content.Intent.ACTION_WEB_SEARCH)
                                                    .putExtra(android.app.SearchManager.QUERY, entry.trackTitle)
                                                runCatching { context.startActivity(search) }
                                            }, modifier = Modifier.size(34.dp)) {
                                                Icon(Icons.Rounded.Search, contentDescription = "Szukaj w sieci", tint = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.size(18.dp))
                                            }
                                        }
                                    }
                                }
                            }
                    }
                }
            } else {
                if (savedTracks.isEmpty()) {
                    Surface(
                        shape = RoundedCornerShape(18.dp),
                        color = MaterialTheme.colorScheme.surfaceContainer,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(
                            text = "Radar jest pusty. W Trybie Auta kliknij „ZAPISZ” lub kliknij ikonę zakładki w Historii, aby zapamiętać utwór z radia na stałe.",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(18.dp)
                        )
                    }
                    Spacer(modifier = Modifier.height(12.dp))
                } else {
                    LazyColumn(
                        modifier = Modifier.fillMaxWidth().height(340.dp),
                        contentPadding = PaddingValues(bottom = 16.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        items(savedTracks, key = { it.id }) { saved ->
                            Surface(
                                onClick = {
                                    val clipboard = context.getSystemService(ClipboardManager::class.java)
                                    clipboard?.setPrimaryClip(ClipData.newPlainText("3DAC Player", saved.trackTitle))
                                    onCopied(saved.trackTitle)
                                },
                                shape = RoundedCornerShape(16.dp),
                                color = MaterialTheme.colorScheme.surfaceContainer,
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Row(
                                    modifier = Modifier.padding(start = 12.dp, end = 4.dp, top = 10.dp, bottom = 10.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(saved.trackTitle, style = MaterialTheme.typography.titleMedium, maxLines = 2, overflow = TextOverflow.Ellipsis)
                                        Text(saved.stationName, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.primary, maxLines = 1)
                                    }
                                    IconButton(onClick = { onOpenLyrics(saved.trackTitle) }, modifier = Modifier.size(34.dp)) {
                                        Icon(Icons.Rounded.Lyrics, contentDescription = "Tekst", tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(18.dp))
                                    }
                                    IconButton(onClick = {
                                        val clipboard = context.getSystemService(ClipboardManager::class.java)
                                        clipboard?.setPrimaryClip(ClipData.newPlainText("3DAC Player", saved.trackTitle))
                                        onCopied(saved.trackTitle)
                                    }, modifier = Modifier.size(34.dp)) {
                                        Icon(Icons.Rounded.ContentCopy, contentDescription = "Kopiuj", tint = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.size(18.dp))
                                    }
                                    IconButton(onClick = { onRemoveSavedTrack(saved.id) }, modifier = Modifier.size(34.dp)) {
                                        Icon(Icons.Rounded.DeleteOutline, contentDescription = "Usuń", tint = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.size(18.dp))
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}
