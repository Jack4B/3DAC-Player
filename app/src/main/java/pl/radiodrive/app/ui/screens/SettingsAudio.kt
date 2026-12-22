package pl.radiodrive.app.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Equalizer
import androidx.compose.material.icons.rounded.Radio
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
        val fmt = state.audioFormat.toDisplayString()
        if (fmt.isNotBlank()) {
            Text(
                text = "Aktywny strumień: $fmt",
                style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.primary
            )
        }
        Button(
            onClick = onOpenEqualizer,
            shape = AppShapes.medium,
            modifier = Modifier.fillMaxWidth().height(50.dp)
        ) {
            Icon(Icons.Rounded.Equalizer, contentDescription = null)
            Spacer(modifier = Modifier.width(8.dp))
            Text("Otwórz Studio 64-bit DSP & EQ", maxLines = 1, overflow = TextOverflow.Ellipsis)
        }

        Text("Szybki wybór presetu", style = MaterialTheme.typography.labelLarge)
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
            title = "Dźwięk bez żadnych zmian",
            subtitle = "Bit-Perfect Pure Direct: plik trafia prosto do przetwornika (DAC), z pominięciem korektora i efektów.",
            checked = state.settings.bitPerfectDirect,
            onCheckedChange = onBitPerfectDirectChange
        )
        SettingsSwitchRow(
            title = "Osobne ustawienia dla każdego urządzenia",
            subtitle = "Auto-Profile DSP: korektor, lampa i scena 3D zapamiętane oddzielnie dla auta, słuchawek, USB DAC i głośnika.",
            checked = state.settings.perDeviceAudioProfilesEnabled,
            onCheckedChange = onPerDeviceAudioProfilesChange
        )
        SettingsSwitchRow(
            title = "Pełny dźwięk przy cichym słuchaniu",
            subtitle = "Kontur ISO-226: gdy grasz cicho, ucho gorzej słyszy bas i górę, więc są lekko podbijane.",
            checked = state.settings.psychoacousticContourEnabled,
            onCheckedChange = onPsychoacousticContourChange
        )
        SettingsSwitchRow(
            title = "Korektor dobierany do źródła",
            subtitle = "Auto-EQ: automatycznie przełącza profil na Wokal przy audiobookach, wyważa Radio 357 i zachowuje pełny bas dla muzyki FLAC/MP3.",
            checked = state.settings.autoSourceEqEnabled,
            onCheckedChange = onAutoSourceEqChange
        )
        SettingsSwitchRow(
            title = "Wyrównanie głośności w aucie",
            subtitle = "3-pasmowy kompresor wydobywa ciche dialogi i wokal ponad szum opon i silnika.",
            checked = state.settings.carCompressorEnabled,
            onCheckedChange = onCarCompressorChange
        )
        SettingsSwitchRow(
            title = "Ochrona przed przesterem",
            subtitle = "True-Peak Soft Limiter (-0.5 dBFS): łagodnie ogranicza szczyty, gdy podbijesz bas.",
            checked = state.settings.limiterEnabled,
            onCheckedChange = onLimiterChange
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
            subtitle = "Miesza kolejność utworów w kolejkach offline.",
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

        Text("Płynne wyciszanie między utworami (fade)", style = MaterialTheme.typography.labelLarge)
        Text(
            "Końcówka utworu łagodnie cichnie, a następny wchodzi płynnie. Kolejne utwory tej samej płyty grają bez przerw i bez wyciszeń (gapless). Wyłączone w trybie Bit-Perfect.",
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
                "Bez przenikania zostają: płyty grane gapless, podcasty i powtarzanie jednego utworu.",
            checked = extras.trueCrossfade,
            onCheckedChange = onTrueCrossfadeChange
        )
    }
}
