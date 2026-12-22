package pl.radiodrive.app.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.Radio
import androidx.compose.material3.Button
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import pl.radiodrive.app.model.PlaybackSource
import pl.radiodrive.app.model.PlayerUiState
import pl.radiodrive.app.model.RadioStation
import pl.radiodrive.app.ui.theme.AppShapes

/** The "Radio" tab. */
internal fun LazyListScope.radioTabItems(
    state: PlayerUiState,
    onToggleFavoriteStation: (String) -> Unit,
    onPlayStation: (RadioStation) -> Unit,
    orderedStations: List<RadioStation>,
    displayedStations: List<RadioStation>,
    isLandscape: Boolean,
    radioFilterModeState: MutableState<Int>,
    showAddStationSheetState: MutableState<Boolean>,
    showRadioHistorySheetState: MutableState<Boolean>,
    pendingRemoveStationState: MutableState<RadioStation?>
) {
    var radioFilterMode by radioFilterModeState
    var showAddStationSheet by showAddStationSheetState
    var showRadioHistorySheet by showRadioHistorySheetState
    var pendingRemoveStation by pendingRemoveStationState
    item(key = "radio_toolbar") {
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                FilledTonalButton(
                    onClick = { showRadioHistorySheet = true },
                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp),
                    shape = AppShapes.medium,
                    modifier = Modifier.weight(1f)
                ) {
                    Icon(Icons.Rounded.History, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(
                        text = if (state.savedRadioTracks.isEmpty()) "Historia & Radar"
                        else "Radar (${state.savedRadioTracks.size})",
                        style = MaterialTheme.typography.labelLarge,
                        maxLines = 1
                    )
                }
                Button(
                    onClick = { showAddStationSheet = true },
                    contentPadding = PaddingValues(horizontal = 14.dp, vertical = 8.dp),
                    shape = AppShapes.medium,
                    modifier = Modifier.weight(1f)
                ) {
                    Icon(Icons.Rounded.Add, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(modifier = Modifier.width(6.dp))
                    Text("Dodaj stację", style = MaterialTheme.typography.labelLarge, maxLines = 1)
                }
            }

            LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                item {
                    FilterChip(
                        selected = radioFilterMode == 0,
                        onClick = { radioFilterMode = 0 },
                        label = { Text("Wszystkie (${orderedStations.size})") }
                    )
                }
                item {
                    val favCount = orderedStations.count { it.id in state.settings.favoriteStationIds }
                    FilterChip(
                        selected = radioFilterMode == 1,
                        onClick = { radioFilterMode = 1 },
                        label = { Text("Ulubione ($favCount)") }
                    )
                }
                item {
                    val adFreeCount = orderedStations.count { it.isAdFree }
                    FilterChip(
                        selected = radioFilterMode == 2,
                        onClick = { radioFilterMode = 2 },
                        label = { Text("Bez reklam ($adFreeCount)") }
                    )
                }
            }
        }
    }

    if (displayedStations.isEmpty()) {
        item(key = "empty_radio_filter") {
            EmptyFilterNotice("Brak stacji spełniających ten filtr. Kliknij serce przy ulubionych stacjach lub zmień filtr.")
        }
    } else if (isLandscape) {
        val stationRows = displayedStations.chunked(2)
        itemsIndexed(stationRows, key = { idx, _ -> "radio_ls_row_$idx" }) { _, rowStations ->
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                for (station in rowStations) {
                    val isSelected = state.activeSource == PlaybackSource.RADIO &&
                        state.currentStation?.id == station.id
                    StationRowCard(
                        station = station,
                        isSelected = isSelected,
                        isPlaying = isSelected && state.isPlaying,
                        isFavorite = station.id in state.settings.favoriteStationIds,
                        onClick = { onPlayStation(station) },
                        onToggleFavorite = { onToggleFavoriteStation(station.id) },
                        onDelete = { pendingRemoveStation = station },
                        modifier = Modifier.weight(1f)
                    )
                }
                if (rowStations.size == 1) Spacer(modifier = Modifier.weight(1f))
            }
        }
    } else {
        items(displayedStations, key = { it.id }) { station ->
            val isSelected = state.activeSource == PlaybackSource.RADIO &&
                state.currentStation?.id == station.id
            StationRowCard(
                station = station,
                isSelected = isSelected,
                isPlaying = isSelected && state.isPlaying,
                isFavorite = station.id in state.settings.favoriteStationIds,
                onClick = { onPlayStation(station) },
                onToggleFavorite = { onToggleFavoriteStation(station.id) },
                onDelete = { pendingRemoveStation = station },
                modifier = Modifier.animateItem()
            )
        }
    }
}
