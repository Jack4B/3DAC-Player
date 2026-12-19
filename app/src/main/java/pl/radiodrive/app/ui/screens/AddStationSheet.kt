package pl.radiodrive.app.ui.screens

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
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
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Radio
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import pl.radiodrive.app.model.RadioStation
import pl.radiodrive.app.model.RemoteStationResult
import pl.radiodrive.app.ui.RemoteSearchUiState
import pl.radiodrive.app.ui.components.CoverArtworkBox

private data class QuickDirectoryFilter(
    val label: String,
    val country: String?,
    val tag: String?
)

private val DirectoryFilters = listOf(
    QuickDirectoryFilter("Polska (Top)", "PL", null),
    QuickDirectoryFilter("Rock PL", "PL", "rock"),
    QuickDirectoryFilter("Jazz PL", "PL", "jazz"),
    QuickDirectoryFilter("Klasyczna", "PL", "classical"),
    QuickDirectoryFilter("Informacje", "PL", "news"),
    QuickDirectoryFilter("Chill / Ambient", "ALL", "ambient"),
    QuickDirectoryFilter("Świat (Top)", "ALL", null)
)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AddStationSheet(
    existingStations: List<RadioStation>,
    remoteSearch: RemoteSearchUiState,
    onDismiss: () -> Unit,
    onSearchRemote: (query: String, countryCode: String?, tag: String?) -> Unit,
    onAddRemoteStation: (RemoteStationResult) -> Unit,
    onAddManualStation: (name: String, code: String, url: String, isAdFree: Boolean) -> Unit
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    var modeTab by remember { mutableIntStateOf(0) } // 0 = Radio Browser API, 1 = Manual URL

    var query by remember { mutableStateOf("") }
    var selectedFilter by remember { mutableStateOf(DirectoryFilters.first()) }

    // Manual form fields
    var manualName by remember { mutableStateOf("") }
    var manualCode by remember { mutableStateOf("") }
    var manualUrl by remember { mutableStateOf("https://") }
    var manualAdFree by remember { mutableStateOf(false) }

    val existingUrls = remember(existingStations) {
        existingStations.map { it.streamUrl.trim().lowercase() }.toSet()
    }

    LaunchedEffect(Unit) {
        if (remoteSearch.results.isEmpty() && !remoteSearch.isLoading) {
            onSearchRemote("", selectedFilter.country, selectedFilter.tag)
        }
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
                .padding(horizontal = 18.dp, vertical = 6.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Text("Dodaj stację radiową", style = MaterialTheme.typography.headlineMedium)

            // Mode switcher: Open Directory API vs Manual URL
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                FilterChip(
                    selected = modeTab == 0,
                    onClick = { modeTab = 0 },
                    label = { Text("Katalog online (Radio Browser)") }
                )
                FilterChip(
                    selected = modeTab == 1,
                    onClick = { modeTab = 1 },
                    label = { Text("Własny link URL") }
                )
            }

            if (modeTab == 0) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    OutlinedTextField(
                        value = query,
                        onValueChange = { query = it },
                        placeholder = { Text("Nazwa stacji (np. Chillizet, Eska, BBC)...") },
                        leadingIcon = { Icon(Icons.Rounded.Search, contentDescription = null) },
                        singleLine = true,
                        shape = RoundedCornerShape(16.dp),
                        modifier = Modifier.weight(1f)
                    )
                    Button(
                        onClick = {
                            onSearchRemote(query, selectedFilter.country, selectedFilter.tag)
                        },
                        shape = RoundedCornerShape(16.dp),
                        modifier = Modifier.height(54.dp)
                    ) {
                        Text("Szukaj")
                    }
                }

                LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    items(DirectoryFilters) { filter ->
                        FilterChip(
                            selected = selectedFilter == filter,
                            onClick = {
                                selectedFilter = filter
                                onSearchRemote(query, filter.country, filter.tag)
                            },
                            label = { Text(filter.label) }
                        )
                    }
                }

                when {
                    remoteSearch.isLoading -> {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(220.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                CircularProgressIndicator()
                                Spacer(modifier = Modifier.height(10.dp))
                                Text(
                                    "Łączę z otwartym katalogiem Radio Browser...",
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                    }

                    !remoteSearch.error.isNullOrBlank() -> {
                        Surface(
                            shape = RoundedCornerShape(16.dp),
                            color = MaterialTheme.colorScheme.error.copy(alpha = 0.12f),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text(
                                text = remoteSearch.error,
                                color = MaterialTheme.colorScheme.error,
                                style = MaterialTheme.typography.bodyMedium,
                                modifier = Modifier.padding(14.dp)
                            )
                        }
                    }

                    remoteSearch.results.isEmpty() -> {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(160.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                "Brak stacji dla podanego zapytania. Spróbuj innej nazwy lub filtra „Świat”.",
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }

                    else -> {
                        LazyColumn(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(360.dp),
                            contentPadding = PaddingValues(bottom = 16.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            items(remoteSearch.results, key = { it.stationUuid }) { remote ->
                                val alreadyAdded = remote.streamUrl.trim().lowercase() in existingUrls
                                Surface(
                                    shape = RoundedCornerShape(18.dp),
                                    color = MaterialTheme.colorScheme.surfaceContainer,
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    Row(
                                        modifier = Modifier.padding(12.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                                    ) {
                                        CoverArtworkBox(
                                            artworkPathOrUrl = remote.faviconUrl,
                                            fallbackLabel = remote.name,
                                            fallbackIcon = Icons.Rounded.Radio,
                                            cornerRadius = 12.dp,
                                            modifier = Modifier.size(46.dp)
                                        )
                                        Column(modifier = Modifier.weight(1f)) {
                                            Text(
                                                text = remote.name,
                                                style = MaterialTheme.typography.titleMedium,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                            val meta = buildString {
                                                append(remote.codec)
                                                if (remote.bitrate > 0) append(" ${remote.bitrate}k")
                                                if (remote.tags.isNotBlank()) append(" · ${remote.tags}")
                                            }
                                            Text(
                                                text = meta,
                                                style = MaterialTheme.typography.bodyMedium,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                        }
                                        if (alreadyAdded) {
                                            FilledTonalButton(
                                                onClick = {},
                                                enabled = false,
                                                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                                                shape = RoundedCornerShape(12.dp)
                                            ) {
                                                Icon(Icons.Rounded.Check, contentDescription = null, modifier = Modifier.size(16.dp))
                                                Spacer(modifier = Modifier.width(4.dp))
                                                Text("Dodano")
                                            }
                                        } else {
                                            Button(
                                                onClick = { onAddRemoteStation(remote) },
                                                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                                                shape = RoundedCornerShape(12.dp)
                                            ) {
                                                Icon(Icons.Rounded.Add, contentDescription = null, modifier = Modifier.size(16.dp))
                                                Spacer(modifier = Modifier.width(4.dp))
                                                Text("Dodaj")
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            } else {
                // Manual URL entry
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    OutlinedTextField(
                        value = manualName,
                        onValueChange = { manualName = it },
                        label = { Text("Nazwa stacji") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    OutlinedTextField(
                        value = manualCode,
                        onValueChange = { manualCode = it.take(5) },
                        label = { Text("Skrót (np. 357, JAZZ)") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    OutlinedTextField(
                        value = manualUrl,
                        onValueChange = { manualUrl = it },
                        label = { Text("Adres strumienia (MP3 / AAC / HLS)") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { manualAdFree = !manualAdFree }
                    ) {
                        Checkbox(checked = manualAdFree, onCheckedChange = { manualAdFree = it })
                        Text("Stacja bez reklam (wyłącz heurystykę ciszy)")
                    }
                    Button(
                        onClick = {
                            onAddManualStation(manualName, manualCode, manualUrl, manualAdFree)
                            onDismiss()
                        },
                        enabled = manualName.isNotBlank() && manualUrl.startsWith("http"),
                        shape = RoundedCornerShape(16.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text("Zapisz własną stację")
                    }
                    Spacer(modifier = Modifier.height(12.dp))
                }
            }
        }
    }
}
