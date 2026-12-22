package pl.radiodrive.app.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Folder
import androidx.compose.material.icons.rounded.Radio
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import pl.radiodrive.app.data.ExtrasSettings
import pl.radiodrive.app.model.AdSkipAction
import pl.radiodrive.app.model.PlayerUiState
import pl.radiodrive.app.ui.theme.AppShapes

/** "Radio i blokada reklam". */
@Composable
internal fun RadioSettings(
    state: PlayerUiState,
    onAdSkipEnabledChange: (Boolean) -> Unit,
    onAcousticAdDetectionChange: (Boolean) -> Unit,
    onAdSkipActionChange: (AdSkipAction) -> Unit,
    onAdSkipSecondsChange: (Int) -> Unit,
    onAdKeywordsChange: (String) -> Unit,
    onPatronUrlChange: (String) -> Unit,
    onFallbackFolderChange: (String) -> Unit,
    onRestoreDefaultStations: () -> Unit,
    extras: ExtrasSettings,
    onRadioTimeshiftChange: (Boolean) -> Unit,
    alarmLabel: String,
    onOpenAlarm: () -> Unit,
    onOpenRecordings: () -> Unit
) {
    var keywordsDraft by remember(state.settings.adKeywords) { mutableStateOf(state.settings.adKeywords) }
    var patronUrlDraft by remember(state.settings.patron357Url) { mutableStateOf(state.settings.patron357Url) }

    SettingsGroupCard("Budzik") {
        Text(alarmLabel.ifBlank { "Wyłączony" }, style = MaterialTheme.typography.bodyMedium)
        TextButton(onClick = onOpenAlarm) { Text("Ustaw budzik z radiem lub playlistą") }
    }

    SettingsGroupCard("Nagrywanie według harmonogramu") {
        val recs = extras.recordings.filter { it.enabled }
        Text(
            if (recs.isEmpty()) "Nagraj audycję o stałej porze, np. w każdą sobotę o 10:00, nawet przy zamkniętej aplikacji."
            else recs.joinToString("\n") { "${it.stationName}: ${it.label()}" },
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        TextButton(onClick = onOpenRecordings) { Text("Zaplanuj nagrania") }
    }

    SettingsGroupCard("Cofanie radia") {
        SettingsSwitchRow(
            title = "Cofanie radia (timeshift)",
            subtitle = "Ostatnie kilkadziesiąt minut stacji zapisuje się w pamięci telefonu. Możesz cofnąć o 30 s, " +
                "wstrzymać i wrócić bez straty, a potem przejść „Na żywo”. Nie działa dla strumieni HLS.",
            checked = extras.radioTimeshift,
            onCheckedChange = onRadioTimeshiftChange
        )
    }

    SettingsGroupCard("Pomijanie reklam") {
        SettingsSwitchRow(
            title = "Wycinaj reklamy startowe i bloki reklam",
            subtitle = "Rozpoznaje je po znacznikach, które stacja wysyła razem z dźwiękiem (pre-roll i metadane ICY).",
            checked = state.settings.adSkipEnabled,
            onCheckedChange = onAdSkipEnabledChange
        )
        SettingsSwitchRow(
            title = "Rozpoznawaj reklamy po dźwięku",
            subtitle = "Analiza na żywo wykrywa gęste bloki reklamowe oddzielone mikro-ciszą na stacjach komercyjnych.",
            checked = state.settings.acousticAdDetectionEnabled,
            onCheckedChange = onAcousticAdDetectionChange
        )

        Text("Akcja po wykryciu reklamy", style = MaterialTheme.typography.labelLarge)
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            AdSkipAction.entries.forEach { action ->
                FilterChip(
                    selected = state.settings.adSkipAction == action,
                    onClick = { onAdSkipActionChange(action) },
                    label = { Text(action.labelPl) }
                )
            }
        }

        if (state.settings.adSkipAction == AdSkipAction.SWITCH_TO_OFFLINE && state.offlineFolders.isNotEmpty()) {
            Text("Folder muzyki zastępczej na czas reklam", style = MaterialTheme.typography.labelLarge)
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                state.offlineFolders.forEach { folder ->
                    FilterChip(
                        selected = state.settings.fallbackFolderUri == folder.uriString,
                        onClick = { onFallbackFolderChange(folder.uriString) },
                        label = { Text(folder.displayName) }
                    )
                }
            }
        }

        Text("Maksymalny czas powrotu do stacji", style = MaterialTheme.typography.labelLarge)
        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            listOf(60 to "1 min", 120 to "2 min", 180 to "3 min", 240 to "4 min").forEach { (sec, label) ->
                FilterChip(
                    selected = state.settings.adManualSkipSeconds == sec,
                    onClick = { onAdSkipSecondsChange(sec) },
                    label = { Text(label, maxLines = 1, softWrap = false) }
                )
            }
        }
    }

    SettingsGroupCard("Zaawansowane filtry i Radio 357") {
        OutlinedTextField(
            value = keywordsDraft,
            onValueChange = { keywordsDraft = it },
            label = { Text("Słowa kluczowe reklam (po przecinku)") },
            modifier = Modifier.fillMaxWidth(),
            trailingIcon = {
                if (keywordsDraft != state.settings.adKeywords) {
                    OutlinedButton(onClick = { onAdKeywordsChange(keywordsDraft) }, modifier = Modifier.padding(end = 6.dp)) {
                        Text("Zapisz")
                    }
                }
            }
        )

        OutlinedTextField(
            value = patronUrlDraft,
            onValueChange = { patronUrlDraft = it },
            label = { Text("Opcjonalny link strumienia Patrona 357") },
            placeholder = { Text("Zostaw puste dla domyślnego 357 bez pre-roll") },
            singleLine = true,
            modifier = Modifier.fillMaxWidth(),
            trailingIcon = {
                if (patronUrlDraft != state.settings.patron357Url) {
                    OutlinedButton(onClick = { onPatronUrlChange(patronUrlDraft) }, modifier = Modifier.padding(end = 6.dp)) {
                        Text("Zapisz")
                    }
                }
            }
        )
        Text(
            text = "Jak zdobyć link Patrona? Napisz na helpdesk@radio357.pl (z e-maila konta Patrona) z prośbą o Osobisty Adres Streamingu. Bez wpisania linku 3DAC Player i tak gra domyślny strumień 357 bez reklam startowych.",
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )

        if (state.settings.hiddenDefaultStationIds.isNotEmpty()) {
            FilledTonalButton(
                onClick = onRestoreDefaultStations,
                shape = AppShapes.medium,
                modifier = Modifier.fillMaxWidth()
            ) {
                Icon(Icons.Rounded.Refresh, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(modifier = Modifier.width(6.dp))
                Text("Przywróć usunięte domyślne stacje (${state.settings.hiddenDefaultStationIds.size})")
            }
        }
    }
}
