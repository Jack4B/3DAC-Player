package pl.radiodrive.app.ui.screens

import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import pl.radiodrive.app.model.PlayerUiState
import pl.radiodrive.app.ui.theme.AppShapes

/** "Budzik i minutnik snu". */
@Composable
internal fun AlarmSettings(
    state: PlayerUiState,
    alarmLabel: String,
    onOpenAlarm: () -> Unit,
    onSleepShakeExtendChange: (Boolean) -> Unit,
    askAfterSleep: Boolean,
    onAskAfterSleepChange: (Boolean) -> Unit
) {
    SettingsGroupCard("Budzik") {
        Text(alarmLabel.ifBlank { "Wyłączony" }, style = MaterialTheme.typography.bodyLarge)
        Button(onClick = onOpenAlarm, shape = AppShapes.medium, modifier = Modifier.fillMaxWidth()) {
            Text("Ustaw budzik z radiem lub playlistą")
        }
    }
    SettingsGroupCard("Minutnik snu", "Włączasz go w odtwarzaczu, ikoną stopera u góry.") {
        SettingsSwitchRow(
            title = "Potrząśnij, aby przedłużyć minutnik snu",
            subtitle = "W ostatniej minucie minutnika potrząśnij telefonem – odliczanie wydłuży się o 10 minut, a głośność wróci do normy.",
            checked = state.settings.sleepShakeExtend,
            onCheckedChange = onSleepShakeExtendChange
        )
        SettingsSwitchRow(
            title = "Rano zapytaj o miejsce sprzed snu",
            subtitle = "Gdy audiobook lub podcast gra w nocy, a nikt nie dotyka telefonu, aplikacja zapamiętuje ostatnie słuchane miejsce i rano proponuje powrót.",
            checked = askAfterSleep,
            onCheckedChange = onAskAfterSleepChange
        )
    }
}
