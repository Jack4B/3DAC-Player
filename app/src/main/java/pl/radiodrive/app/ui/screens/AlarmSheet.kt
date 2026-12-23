package pl.radiodrive.app.ui.screens

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TimeInput
import androidx.compose.material3.rememberTimePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import pl.radiodrive.app.alarm.AlarmConfig
import pl.radiodrive.app.alarm.AlarmSource
import pl.radiodrive.app.data.UserPlaylist
import pl.radiodrive.app.model.RadioStation
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import pl.radiodrive.app.ui.components.rememberExpandedSheetState
import pl.radiodrive.app.ui.components.ValueSlider

/** "7:00" when the alarm rings within a day, else null. */
fun nextAlarmTime(config: AlarmConfig, nowMs: Long = System.currentTimeMillis()): String? =
    AlarmConfig.nextTriggerMs(config, nowMs)?.takeIf { it - nowMs <= 24 * 3_600_000L }?.let { "%d:%02d".format(config.hour, config.minute) }

/** One-line description of the alarm for the settings card. */
fun alarmSummary(config: AlarmConfig, nowMs: Long = System.currentTimeMillis()): String {
    val next = AlarmConfig.nextTriggerMs(config, nowMs) ?: return "Wyłączony"
    val fmt = SimpleDateFormat("EEE d.MM, HH:mm", Locale.forLanguageTag("pl-PL"))
    val mins = (next - nowMs) / 60_000L
    val inText = if (mins >= 60) "za ${mins / 60} h ${mins % 60} min" else "za $mins min"
    return "${AlarmConfig.daysLabel(config.days)} · najbliższy: ${fmt.format(Date(next))} ($inText)"
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun AlarmSheet(
    config: AlarmConfig,
    stations: List<RadioStation>,
    playlists: List<UserPlaylist>,
    exactAlarmsAllowed: Boolean,
    onSave: (AlarmConfig) -> Unit,
    /** Plays the alarm as it is set on the screen, also when not saved yet. */
    onTestNow: (AlarmConfig) -> Unit,
    /** The phone's media volume is at zero now. */
    mediaMuted: Boolean = false,
    onOpenExactAlarmSettings: () -> Unit,
    onDismiss: () -> Unit
) {
    val sheetState = rememberExpandedSheetState()
    var draft by remember(config) { mutableStateOf(config.copy(enabled = true)) }
    val time = rememberTimePickerState(initialHour = config.hour, initialMinute = config.minute, is24Hour = true)
    val current = draft.copy(hour = time.hour, minute = time.minute)

    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = sheetState) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .navigationBarsPadding()
                .padding(horizontal = 20.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(modifier = Modifier.weight(1f)) {
                    Text("Budzik", style = MaterialTheme.typography.titleLarge)
                    Text(
                        if (config.enabled) alarmSummary(config) else "Obudź się z radiem lub playlistą.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                Switch(checked = draft.enabled, onCheckedChange = { draft = draft.copy(enabled = it) })
            }

            TimeInput(state = time)

            Text("Dni", style = MaterialTheme.typography.labelLarge)
            FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                AlarmConfig.DAY_ORDER.forEachIndexed { idx, day ->
                    FilterChip(
                        selected = day in draft.days,
                        onClick = { draft = draft.copy(days = if (day in draft.days) draft.days - day else draft.days + day) },
                        label = { Text(AlarmConfig.DAY_SHORT[idx]) }
                    )
                }
            }
            Text(
                if (draft.days.isEmpty()) "Bez zaznaczonych dni budzik zadzwoni raz." else AlarmConfig.daysLabel(draft.days),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )

            Text("Co ma grać", style = MaterialTheme.typography.labelLarge)
            FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                AlarmSource.entries.forEach { src ->
                    FilterChip(selected = draft.source == src, onClick = { draft = draft.copy(source = src) }, label = { Text(src.label) })
                }
            }
            when (draft.source) {
                AlarmSource.STATION -> Row(
                    modifier = Modifier.horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    stations.forEach { st ->
                        FilterChip(
                            selected = draft.stationId == st.id,
                            onClick = { draft = draft.copy(stationId = st.id) },
                            label = { Text(st.name, maxLines = 1) }
                        )
                    }
                }
                AlarmSource.PLAYLIST -> if (playlists.isEmpty()) {
                    Text("Nie masz jeszcze playlist.", style = MaterialTheme.typography.bodyMedium)
                } else {
                    Row(
                        modifier = Modifier.horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        playlists.forEach { p ->
                            FilterChip(
                                selected = draft.playlistId == p.id,
                                onClick = { draft = draft.copy(playlistId = p.id) },
                                label = { Text(p.name, maxLines = 1) }
                            )
                        }
                    }
                }
                else -> Unit
            }
            Text(
                "Gdy radio nie ruszy w 25 s (brak sieci), zagra losowa muzyka z telefonu, a bez niej dzwonek systemowy.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )

            Text(
                if (draft.fadeInSec == 0) "Narastanie głośności: wyłączone" else "Narastanie głośności: ${draft.fadeInSec} s",
                style = MaterialTheme.typography.labelLarge
            )
            ValueSlider(
                value = draft.fadeInSec.toFloat(),
                onValueChange = { draft = draft.copy(fadeInSec = (it / 15f).toInt() * 15) },
                valueRange = 0f..180f,
                steps = 11
            )

            Text(
                if (draft.volumePercent == 0) "Głośność: taka jak w telefonie" else "Głośność: ${draft.volumePercent}%",
                style = MaterialTheme.typography.labelLarge
            )
            ValueSlider(
                value = draft.volumePercent.toFloat(),
                onValueChange = { draft = draft.copy(volumePercent = Math.round(it / 5f) * 5) },
                valueRange = 0f..100f,
                steps = 19
            )
            if (draft.volumePercent == 0 && mediaMuted) {
                Text(
                    "Multimedia są teraz wyciszone. Jeśli tak zostanie, budzik sam ustawi ${AlarmConfig.MUTED_VOLUME_PERCENT}%.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.error
                )
            }
            Text(
                "Po „Zatrzymaj” albo „Drzemka” wraca poprzednia głośność.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )

            Text("Drzemka", style = MaterialTheme.typography.labelLarge)
            FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                AlarmConfig.SNOOZE_CHOICES.forEach { minutes ->
                    FilterChip(
                        selected = draft.snoozeMin == minutes,
                        onClick = { draft = draft.copy(snoozeMin = minutes) },
                        label = { Text("$minutes min") }
                    )
                }
            }

            if (!exactAlarmsAllowed) {
                Text(
                    "Android nie zezwala aplikacji na dokładne alarmy – budzik może się spóźnić.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.error
                )
                TextButton(onClick = onOpenExactAlarmSettings) { Text("Zezwól na alarmy i przypomnienia") }
            }

            FlowRow(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.fillMaxWidth()) {
                OutlinedButton(onClick = { onTestNow(current) }, modifier = Modifier.weight(1f)) { Text("Wypróbuj teraz") }
                Spacer(Modifier.width(2.dp))
                Button(onClick = { onSave(current); onDismiss() }, modifier = Modifier.weight(1f)) { Text("Zapisz") }
            }
        }
    }
}
