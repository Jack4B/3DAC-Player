package pl.radiodrive.app.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ArrowDownward
import androidx.compose.material.icons.rounded.ArrowUpward
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import pl.radiodrive.app.data.ExtrasSettings
import pl.radiodrive.app.data.HomeLayout
import pl.radiodrive.app.model.AppColorPalette
import pl.radiodrive.app.model.AppThemeMode
import pl.radiodrive.app.model.AudiobookFilter
import pl.radiodrive.app.model.GlassEffects
import pl.radiodrive.app.model.MainTab
import pl.radiodrive.app.model.OfflineCategory
import pl.radiodrive.app.model.PlayerUiState
import pl.radiodrive.app.model.StartupTabChoice
import pl.radiodrive.app.ui.theme.AppShapes

/** "Wygląd i interfejs". */
@Composable
internal fun AppearanceSettings(
    state: PlayerUiState,
    onShowStartupIntroChange: (Boolean) -> Unit,
    onReplayIntroNow: () -> Unit,
    onThemeModeChange: (AppThemeMode) -> Unit,
    onColorPaletteChange: (AppColorPalette) -> Unit,
    onAmoledPureBlackChange: (Boolean) -> Unit,
    onTabOrderChange: (List<MainTab>) -> Unit,
    onStartupTabChange: (StartupTabChoice) -> Unit,
    onDefaultMusicCategoryChange: (OfflineCategory) -> Unit,
    onDefaultAudiobookFilterChange: (AudiobookFilter) -> Unit,
    onGridColumnsChange: (Int) -> Unit,
    extras: ExtrasSettings,
    onGlassEffectsChange: (GlassEffects) -> Unit,
    onHapticsChange: (Boolean) -> Unit,
    onMusicBackgroundChange: (Boolean) -> Unit,
    onDeskOnChargerChange: (Boolean) -> Unit,
    onOpenDesk: () -> Unit,
    onHomeLayoutChange: (HomeLayout) -> Unit
) {
    SettingsGroupCard("Motyw i paleta barw") {
        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            AppThemeMode.entries.forEach { mode ->
                FilterChip(
                    selected = state.settings.themeMode == mode,
                    onClick = { onThemeModeChange(mode) },
                    label = { Text(mode.labelPl, maxLines = 1, softWrap = false) }
                )
            }
        }

        Text("Kolor akcentu", style = MaterialTheme.typography.labelLarge)
        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            AppColorPalette.entries.forEach { pal ->
                FilterChip(
                    selected = state.settings.colorPalette == pal,
                    onClick = { onColorPaletteChange(pal) },
                    leadingIcon = {
                        Box(
                            modifier = Modifier
                                .size(12.dp)
                                .clip(CircleShape)
                                .background(Color(pal.previewHex))
                        )
                    },
                    label = { Text(pal.labelPl) }
                )
            }
        }

        SettingsSwitchRow(
            title = "Czarne tło",
            subtitle = "Czysta czerń (AMOLED) zamiast ciemnoszarej: bez poświaty w nocy i mniej prądu na ekranach OLED.",
            checked = state.settings.amoledPureBlack,
            onCheckedChange = onAmoledPureBlackChange
        )

        GlassEffectsRow(onGlassEffectsChange)

        SettingsSwitchRow(
            title = "Wibracje przy dotyku",
            subtitle = "Krótka wibracja przycisków i gestów: odtwarzanie, następny utwór, karty, przewijanie.",
            checked = extras.haptics,
            onCheckedChange = onHapticsChange
        )

        SettingsSwitchRow(
            title = "Tło w rytm muzyki",
            subtitle = "Kolory okładki w odtwarzaczu poruszają się razem z dźwiękiem. Zużywa trochę więcej baterii przy włączonym ekranie.",
            checked = extras.musicBackground,
            onCheckedChange = onMusicBackgroundChange
        )

        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f))

        SettingsSwitchRow(
            title = "„Na biurko” na ładowarce",
            subtitle = "Gdy telefon się ładuje i coś gra, po 20 s bez dotyku pokaże się zegar, okładka i duże przyciski. Ekran nie gaśnie.",
            checked = extras.deskOnCharger,
            onCheckedChange = onDeskOnChargerChange
        )
        TextButton(onClick = onOpenDesk) { Text("Otwórz „Na biurko” teraz") }

        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f))

        SettingsSwitchRow(
            title = "Neonowe intro przy uruchomieniu",
            subtitle = "Animacja 3-segmentowego znaku Play przy starcie aplikacji (dotknięcie natychmiast pomija).",
            checked = state.settings.showStartupIntro,
            onCheckedChange = onShowStartupIntroChange
        )

        OutlinedButton(
            onClick = onReplayIntroNow,
            shape = AppShapes.medium,
            modifier = Modifier.fillMaxWidth()
        ) {
            Icon(Icons.Rounded.PlayArrow, contentDescription = null, modifier = Modifier.size(18.dp))
            Spacer(modifier = Modifier.width(6.dp))
            Text("Odtwórz animowane intro teraz")
        }
    }

    SettingsGroupCard("Dolny pasek nawigacji (kolejność)") {
        val order = state.settings.tabOrder
        order.forEachIndexed { idx, tab ->
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text("${idx + 1}. ${tab.labelPl}", style = MaterialTheme.typography.titleMedium)
                Row {
                    IconButton(
                        onClick = {
                            if (idx > 0) {
                                val swapped = order.toMutableList().apply {
                                    val tmp = this[idx - 1]
                                    this[idx - 1] = this[idx]
                                    this[idx] = tmp
                                }
                                onTabOrderChange(swapped)
                            }
                        },
                        enabled = idx > 0
                    ) { Icon(Icons.Rounded.ArrowUpward, contentDescription = "W górę") }

                    IconButton(
                        onClick = {
                            if (idx < order.lastIndex) {
                                val swapped = order.toMutableList().apply {
                                    val tmp = this[idx + 1]
                                    this[idx + 1] = this[idx]
                                    this[idx] = tmp
                                }
                                onTabOrderChange(swapped)
                            }
                        },
                        enabled = idx < order.lastIndex
                    ) { Icon(Icons.Rounded.ArrowDownward, contentDescription = "W dół") }
                }
            }
        }
    }

    SettingsGroupCard("Zawartość ekranu Start") {
        HomeSectionsEditor(extras.home, onHomeLayoutChange)
    }

    SettingsGroupCard("Domyślne ekrany i siatka") {
        Text("Zakładka po uruchomieniu", style = MaterialTheme.typography.labelLarge)
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            StartupTabChoice.entries.forEach { choice ->
                FilterChip(
                    selected = state.settings.startupTab == choice,
                    onClick = { onStartupTabChange(choice) },
                    label = { Text(choice.labelPl) }
                )
            }
        }

        Text("Domyślny widok Muzyki", style = MaterialTheme.typography.labelLarge)
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            OfflineCategory.entries.forEach { cat ->
                FilterChip(
                    selected = state.settings.defaultMusicCategory == cat,
                    onClick = { onDefaultMusicCategoryChange(cat) },
                    label = { Text(cat.labelPl) }
                )
            }
        }

        Text("Domyślny filtr Książek", style = MaterialTheme.typography.labelLarge)
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            AudiobookFilter.entries.forEach { f ->
                FilterChip(
                    selected = state.settings.defaultAudiobookFilter == f,
                    onClick = { onDefaultAudiobookFilterChange(f) },
                    label = { Text(f.labelPl) }
                )
            }
        }

        Text("Układ okładek w siatce", style = MaterialTheme.typography.labelLarge)
        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            listOf(2 to "2 kolumny (Duże)", 3 to "3 kolumny (Gęste)").forEach { (cols, label) ->
                FilterChip(
                    selected = state.settings.gridColumns == cols,
                    onClick = { onGridColumnsChange(cols) },
                    label = { Text(label, maxLines = 1, softWrap = false) }
                )
            }
        }
    }
}
