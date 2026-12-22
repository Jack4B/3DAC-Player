package pl.radiodrive.app.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Equalizer
import androidx.compose.material3.Button
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import pl.radiodrive.app.data.ExtrasSettings
import pl.radiodrive.app.model.EqPreset
import pl.radiodrive.app.model.PlayerUiState
import pl.radiodrive.app.ui.theme.AppShapes

/** "Dźwięk i korektor". */
@Composable
internal fun AudioSettings(
    state: PlayerUiState,
    onOpenEqualizer: () -> Unit,
    onAutoSourceEqChange: (Boolean) -> Unit,
    onBitPerfectDirectChange: (Boolean) -> Unit,
    onPsychoacousticContourChange: (Boolean) -> Unit,
    onPerDeviceAudioProfilesChange: (Boolean) -> Unit,
    onResumeLastSessionChange: (Boolean) -> Unit,
    onAutoPlayOnStartupChange: (Boolean) -> Unit,
    onCarCompressorChange: (Boolean) -> Unit,
    onLimiterChange: (Boolean) -> Unit,
    onCrossfadeSecondsChange: (Int) -> Unit,
    onSelectEqPreset: (EqPreset) -> Unit,
    onCycleRepeatMode: () -> Unit,
    onToggleShuffle: () -> Unit,
    extras: ExtrasSettings,
    onTrueCrossfadeChange: (Boolean) -> Unit
) {
    SettingsGroupCard("Korektor i brzmienie") {
        Button(
            onClick = onOpenEqualizer,
            shape = AppShapes.medium,
            modifier = Modifier.fillMaxWidth().height(50.dp)
        ) {
            Icon(Icons.Rounded.Equalizer, contentDescription = null)
            Spacer(modifier = Modifier.width(8.dp))
            Text("Otwórz korektor", maxLines = 1, overflow = TextOverflow.Ellipsis)
        }

        Text("Gotowe brzmienia", style = MaterialTheme.typography.labelLarge)
        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            EqPreset.entries.filter { it != EqPreset.CUSTOM }.forEach { preset ->
                FilterChip(
                    selected = state.settings.eqEnabled && state.settings.eqPreset == preset,
                    onClick = { onSelectEqPreset(preset) },
                    label = { Text(preset.labelPl) }
                )
            }
        }

        SettingsSwitchRow(
            title = "Pełny dźwięk przy cichym słuchaniu",
            subtitle = "Gdy grasz cicho, ucho gorzej słyszy bas i górę, więc są lekko podbijane.",
            checked = state.settings.psychoacousticContourEnabled,
            onCheckedChange = onPsychoacousticContourChange
        )
        SettingsSwitchRow(
            title = "Wyrównanie głośności w aucie",
            subtitle = "Podgłaśnia ciche dialogi i wokal, żeby było je słychać mimo szumu opon i silnika.",
            checked = state.settings.carCompressorEnabled,
            onCheckedChange = onCarCompressorChange
        )
    }

    SettingsGroupCard("Odtwarzanie i pamięć sesji") {
        SettingsSwitchRow(
            title = "Pamiętaj, co grało ostatnio",
            subtitle = "Po otwarciu aplikacji czeka ostatnia stacja, utwór albo rozdział, dokładnie w tym samym miejscu.",
            checked = state.settings.resumeLastSessionOnStart,
            onCheckedChange = onResumeLastSessionChange
        )
        SettingsSwitchRow(
            title = "Graj od razu po uruchomieniu",
            subtitle = "Od razu wznawia dźwięk z przywróconej sesji po otwarciu aplikacji.",
            checked = state.settings.autoPlayOnStartup,
            onCheckedChange = onAutoPlayOnStartupChange
        )
        SettingsSwitchRow(
            title = "Odtwarzanie losowe",
            subtitle = "Miesza kolejność utworów z telefonu.",
            checked = state.settings.shuffleOffline,
            onCheckedChange = { onToggleShuffle() }
        )
        FilledTonalButton(
            onClick = onCycleRepeatMode,
            shape = AppShapes.medium,
            modifier = Modifier.fillMaxWidth()
        ) {
            Text("Tryb powtarzania: ${state.settings.repeatMode.labelPl}")
        }

        Text("Płynne przejścia między utworami", style = MaterialTheme.typography.labelLarge)
        Text(
            "Końcówka utworu łagodnie cichnie, a następny wchodzi płynnie. Kolejne utwory tej samej płyty grają bez przerw i bez wyciszeń. Nie działa przy „Dźwięk bez żadnych zmian”.",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            listOf(0 to "Wył.", 2 to "2 s", 4 to "4 s", 6 to "6 s", 8 to "8 s").forEach { (sec, label) ->
                FilterChip(
                    selected = state.settings.crossfadeSeconds == sec,
                    onClick = { onCrossfadeSecondsChange(sec) },
                    label = { Text(label) }
                )
            }
        }
        SettingsSwitchRow(
            title = "Prawdziwe przenikanie",
            subtitle = "Następny utwór startuje, zanim poprzedni się skończy — oba grają naraz przez wybrany czas (jak w radiu). " +
                "Bez przenikania zostają: kolejne utwory z płyty, podcasty i powtarzanie jednego utworu.",
            checked = extras.trueCrossfade,
            onCheckedChange = onTrueCrossfadeChange
        )
    }

    SettingsAdvanced("Dźwięk bez zmian, osobne ustawienia dla urządzeń, ochrona przed przesterem") {
        SettingsGroupCard("Obróbka dźwięku") {
            val fmt = state.audioFormat.toDisplayString()
            if (fmt.isNotBlank()) {
                Text(
                    text = "Teraz gra: $fmt",
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.primary
                )
            }
            SettingsSwitchRow(
                title = "Dźwięk bez żadnych zmian",
                subtitle = "Plik trafia prosto do przetwornika (bit-perfect), z pominięciem korektora i efektów.",
                checked = state.settings.bitPerfectDirect,
                onCheckedChange = onBitPerfectDirectChange
            )
            SettingsSwitchRow(
                title = "Osobne ustawienia dla każdego urządzenia",
                subtitle = "Korektor i efekty zapamiętane oddzielnie dla auta, słuchawek, przetwornika USB i głośnika.",
                checked = state.settings.perDeviceAudioProfilesEnabled,
                onCheckedChange = onPerDeviceAudioProfilesChange
            )
            SettingsSwitchRow(
                title = "Korektor dobierany do źródła",
                subtitle = "Sam wybiera brzmienie: wyraźny głos przy książkach, łagodniejsze przy Radiu 357, pełny bas przy muzyce.",
                checked = state.settings.autoSourceEqEnabled,
                onCheckedChange = onAutoSourceEqChange
            )
            SettingsSwitchRow(
                title = "Ochrona przed przesterem",
                subtitle = "Łagodnie ogranicza szczyty (limiter), gdy podbijesz bas.",
                checked = state.settings.limiterEnabled,
                onCheckedChange = onLimiterChange
            )
        }
    }
}
