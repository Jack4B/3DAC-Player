package pl.radiodrive.app.ui.screens

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TimeInput
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.material3.rememberTimePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import pl.radiodrive.app.alarm.AlarmConfig
import pl.radiodrive.app.alarm.RecordingSchedule
import pl.radiodrive.app.model.RadioStation
import java.util.UUID

/** Scheduled radio recordings: the list (on/off, delete) and a form to add one. */
@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun RecordingScheduleSheet(
    schedules: List<RecordingSchedule>,
    stations: List<RadioStation>,
    initialStationId: String?,
    exactAlarmsAllowed: Boolean,
    onSave: (RecordingSchedule) -> Unit,
    onDelete: (String) -> Unit,
    onOpenExactAlarmSettings: () -> Unit,
    onDismiss: () -> Unit
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    var stationId by remember { mutableStateOf(initialStationId?.takeIf { id -> stations.any { it.id == id } } ?: stations.firstOrNull()?.id) }
    var days by remember { mutableStateOf(emptySet<Int>()) }
    var duration by remember { mutableIntStateOf(60) }
    val time = rememberTimePickerState(initialHour = 10, initialMinute = 0, is24Hour = true)

    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = sheetState) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .navigationBarsPadding()
                .padding(horizontal = 20.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Text("Nagrywanie według harmonogramu", style = MaterialTheme.typography.titleLarge)
            Text(
                "Telefon sam nagra audycję do folderu Muzyka/3DAC Player, także gdy aplikacja jest zamknięta, a ekran wygaszony. " +
                    "Potrzebny jest internet w trakcie nagrania.",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            schedules.forEach { s ->
                Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
                    Column(Modifier.weight(1f)) {
                        Text(s.stationName, style = MaterialTheme.typography.bodyLarge)
                        Text(
                            s.label() + if (!s.enabled && !s.isRepeating) " · wykonane" else "",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    Switch(checked = s.enabled, onCheckedChange = { onSave(s.copy(enabled = it)) })
                    IconButton(onClick = { onDelete(s.id) }) {
                        Icon(Icons.Rounded.DeleteOutline, contentDescription = "Usuń nagranie ${s.stationName} ${s.label()}")
                    }
                }
            }
            if (schedules.isNotEmpty()) HorizontalDivider()

            Text("Nowe nagranie", style = MaterialTheme.typography.titleMedium)
            if (stations.isEmpty()) {
                Text("Najpierw dodaj stację radiową.", style = MaterialTheme.typography.bodyMedium)
            } else {
                Row(modifier = Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    stations.forEach { st ->
                        FilterChip(selected = stationId == st.id, onClick = { stationId = st.id }, label = { Text(st.name, maxLines = 1) })
                    }
                }
            }
            Text("Start", style = MaterialTheme.typography.labelLarge)
            TimeInput(state = time)
            Text("Długość", style = MaterialTheme.typography.labelLarge)
            FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                listOf(30, 60, 90, 120, 180).forEach { min ->
                    FilterChip(selected = duration == min, onClick = { duration = min }, label = { Text(if (min < 60) "$min min" else "${min / 60} h" + if (min % 60 != 0) " 30" else "") })
                }
            }
            Text("Dni", style = MaterialTheme.typography.labelLarge)
            FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                AlarmConfig.DAY_ORDER.forEachIndexed { idx, day ->
                    FilterChip(
                        selected = day in days,
                        onClick = { days = if (day in days) days - day else days + day },
                        label = { Text(AlarmConfig.DAY_SHORT[idx]) }
                    )
                }
            }
            Text(
                if (days.isEmpty()) "Bez zaznaczonych dni nagra raz, najbliższym razem." else AlarmConfig.daysLabel(days),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            if (!exactAlarmsAllowed) {
                Text(
                    "Android nie zezwala na dokładne alarmy – nagranie może zacząć się z opóźnieniem.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.error
                )
                TextButton(onClick = onOpenExactAlarmSettings) { Text("Zezwól na alarmy i przypomnienia") }
            }
            val station = stations.firstOrNull { it.id == stationId }
            Button(
                onClick = {
                    if (station != null) {
                        onSave(
                            RecordingSchedule(
                                id = UUID.randomUUID().toString(),
                                stationId = station.id,
                                stationName = station.name,
                                streamUrl = station.streamUrl,
                                hour = time.hour,
                                minute = time.minute,
                                durationMin = duration,
                                days = days
                            )
                        )
                        days = emptySet()
                    }
                },
                enabled = station != null,
                modifier = Modifier.fillMaxWidth()
            ) { Text("Dodaj nagranie") }
        }
    }
}
