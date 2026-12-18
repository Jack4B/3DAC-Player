package pl.radiodrive.app.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.ArrowDownward
import androidx.compose.material.icons.rounded.ArrowUpward
import androidx.compose.material.icons.rounded.BatteryChargingFull
import androidx.compose.material.icons.rounded.BluetoothAudio
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material.icons.rounded.CleaningServices
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.DirectionsCar
import androidx.compose.material.icons.rounded.Equalizer
import androidx.compose.material.icons.rounded.Folder
import androidx.compose.material.icons.rounded.LibraryMusic
import androidx.compose.material.icons.rounded.Palette
import androidx.compose.material.icons.rounded.Radio
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Shield
import androidx.compose.material.icons.rounded.Terminal
import androidx.compose.material3.Button
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import pl.radiodrive.app.model.AdSkipAction
import pl.radiodrive.app.model.AppColorPalette
import pl.radiodrive.app.model.AppThemeMode
import pl.radiodrive.app.model.AudiobookFilter
import pl.radiodrive.app.model.EqPreset
import pl.radiodrive.app.model.MainTab
import pl.radiodrive.app.model.OfflineCategory
import pl.radiodrive.app.model.PlayerUiState
import pl.radiodrive.app.model.StartupTabChoice
import pl.radiodrive.app.system.BatteryGuardHelper
import pl.radiodrive.app.system.ShizukuConnectionState
import pl.radiodrive.app.system.ShizukuStatusSnapshot
import pl.radiodrive.app.util.TimeFormatters
import java.util.Locale

enum class SettingsSection(val titlePl: String) {
    APPEARANCE("Wygląd i interfejs"),
    AUDIO("Dźwięk i Studio DSP"),
    RADIO("Radio i blokada reklam"),
    LIBRARY("Biblioteka, okładki i pamięć"),
    CAR_BATTERY("Samochód, OEM i Shizuku")
}

/**
 * Full-screen Spotify / Poweramp / Audioteka-inspired Settings Hub organized into
 * 5 logical, uncluttered sections with smooth horizontal drill-down transitions.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun SettingsScreen(
    state: PlayerUiState,
    cacheSizeBytes: Long,
    shizukuStatus: ShizukuStatusSnapshot = ShizukuStatusSnapshot(),
    onClose: () -> Unit,
    onOpenEqualizer: () -> Unit,
    onAutoSourceEqChange: (Boolean) -> Unit,
    onBitPerfectDirectChange: (Boolean) -> Unit = {},
    onPsychoacousticContourChange: (Boolean) -> Unit = {},
    onPerDeviceAudioProfilesChange: (Boolean) -> Unit = {},
    onResumeLastSessionChange: (Boolean) -> Unit = {},
    onAutoPlayOnStartupChange: (Boolean) -> Unit = {},
    onCarCompressorChange: (Boolean) -> Unit = {},
    onLimiterChange: (Boolean) -> Unit = {},
    onAutoParkingBookmarkChange: (Boolean) -> Unit = {},
    onCrossfadeSecondsChange: (Int) -> Unit,
    onSelectEqPreset: (EqPreset) -> Unit,
    onCycleRepeatMode: () -> Unit,
    onToggleShuffle: () -> Unit,
    onThemeModeChange: (AppThemeMode) -> Unit,
    onColorPaletteChange: (AppColorPalette) -> Unit,
    onAmoledPureBlackChange: (Boolean) -> Unit,
    onTabOrderChange: (List<MainTab>) -> Unit,
    onStartupTabChange: (StartupTabChoice) -> Unit,
    onDefaultMusicCategoryChange: (OfflineCategory) -> Unit,
    onDefaultAudiobookFilterChange: (AudiobookFilter) -> Unit,
    onGridColumnsChange: (Int) -> Unit,
    onAdSkipEnabledChange: (Boolean) -> Unit,
    onAcousticAdDetectionChange: (Boolean) -> Unit,
    onAdSkipActionChange: (AdSkipAction) -> Unit,
    onAdSkipSecondsChange: (Int) -> Unit,
    onAdKeywordsChange: (String) -> Unit,
    onPatronUrlChange: (String) -> Unit,
    onFallbackFolderChange: (String) -> Unit,
    onCarKeepScreenOnChange: (Boolean) -> Unit,
    onBluetoothAutoPlayChange: (Boolean) -> Unit,
    onFetchCoversOnlineChange: (Boolean) -> Unit,
    onAudiobookAutoRewindChange: (Int) -> Unit,
    onAddMusicFolder: () -> Unit,
    onRemoveMusicFolder: (String) -> Unit,
    onAddAudiobookFolder: () -> Unit,
    onRemoveAudiobookFolder: (String) -> Unit,
    onRestoreDefaultStations: () -> Unit,
    onRefreshAllLibraries: () -> Unit,
    onClearMetadataCache: () -> Unit,
    onRefreshBatteryStatus: () -> Unit,
    onRefreshShizuku: () -> Unit = {},
    onRequestShizukuPermission: () -> Unit = {},
    onApplyShizukuOemGuard: () -> Unit = {},
    onInspectShizukuAudio: () -> Unit = {}
) {
    val context = LocalContext.current
    val brand = remember { BatteryGuardHelper.detectBrand() }
    var activeSection by remember { mutableStateOf<SettingsSection?>(null) }

    BackHandler {
        if (activeSection != null) activeSection = null else onClose()
    }

    val totalTracks = remember(state.offlineFolders) { state.offlineFolders.sumOf { it.trackCount } }
    val totalMusicMs = remember(state.offlineFolders) {
        state.offlineFolders.sumOf { f -> f.tracks.sumOf { it.durationMs.coerceAtLeast(0L) } }
    }
    val totalBooksMs = remember(state.audiobooks) {
        state.audiobooks.sumOf { it.totalDurationMs.coerceAtLeast(0L) }
    }
    val cacheLabel = remember(cacheSizeBytes) { formatCacheSize(cacheSizeBytes) }

    Surface(
        color = MaterialTheme.colorScheme.background,
        modifier = Modifier.fillMaxSize()
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .statusBarsPadding()
                .navigationBarsPadding()
        ) {
            // Top bar
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 12.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                IconButton(onClick = { if (activeSection != null) activeSection = null else onClose() }) {
                    Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "Wstecz")
                }
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = if (activeSection == null) "3DAC Player · 3-w-1" else "Ustawienia",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.primary
                    )
                    Text(
                        text = activeSection?.titlePl ?: "Ustawienia",
                        style = MaterialTheme.typography.headlineMedium,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }

            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))

            AnimatedContent(
                targetState = activeSection,
                transitionSpec = {
                    if (targetState != null) {
                        (slideInHorizontally(tween(220)) { it / 4 } + fadeIn(tween(220))) togetherWith
                            (slideOutHorizontally(tween(180)) { -it / 6 } + fadeOut(tween(180)))
                    } else {
                        (slideInHorizontally(tween(220)) { -it / 4 } + fadeIn(tween(220))) togetherWith
                            (slideOutHorizontally(tween(180)) { it / 6 } + fadeOut(tween(180)))
                    }
                },
                label = "settings_nav",
                modifier = Modifier.weight(1f)
            ) { section ->
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .verticalScroll(rememberScrollState())
                        .padding(horizontal = 16.dp, vertical = 14.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    when (section) {
                        null -> {
                            // ==================== SETTINGS MAIN HUB (5 LOGICAL SECTIONS) ====================
                            SettingsHubCategoryCard(
                                icon = Icons.Rounded.Palette,
                                title = SettingsSection.APPEARANCE.titlePl,
                                subtitle = buildString {
                                    append(state.settings.themeMode.labelPl)
                                    if (state.settings.amoledPureBlack) append(" · AMOLED")
                                    append(" · ${state.settings.colorPalette.labelPl}")
                                    append(" · ${state.settings.gridColumns} kol.")
                                },
                                accentColor = MaterialTheme.colorScheme.primary,
                                onClick = { activeSection = SettingsSection.APPEARANCE }
                            )

                            SettingsHubCategoryCard(
                                icon = Icons.Rounded.Equalizer,
                                title = SettingsSection.AUDIO.titlePl,
                                subtitle = if (state.settings.eqEnabled) {
                                    "EQ: ${state.settings.eqPreset.labelPl} · Bass ${state.settings.bassBoostStrength / 10}%"
                                } else {
                                    "Korektor wyłączony (Flat) · ${state.settings.repeatMode.labelPl}"
                                },
                                accentColor = Color(0xFF0EA5E9),
                                onClick = { activeSection = SettingsSection.AUDIO }
                            )

                            SettingsHubCategoryCard(
                                icon = Icons.Rounded.Radio,
                                title = SettingsSection.RADIO.titlePl,
                                subtitle = if (state.settings.adSkipEnabled) {
                                    "Ad-Guard aktywny · ${state.settings.adSkipAction.shortPl} · ${state.settings.adManualSkipSeconds / 60} min"
                                } else "Wycinanie reklam wyłączone",
                                accentColor = Color(0xFFEA580C),
                                onClick = { activeSection = SettingsSection.RADIO }
                            )

                            SettingsHubCategoryCard(
                                icon = Icons.Rounded.LibraryMusic,
                                title = SettingsSection.LIBRARY.titlePl,
                                subtitle = "$totalTracks utworów · ${state.audiobooks.size} książek · Cache $cacheLabel",
                                accentColor = Color(0xFF8B5CF6),
                                onClick = { activeSection = SettingsSection.LIBRARY }
                            )

                            SettingsHubCategoryCard(
                                icon = Icons.Rounded.DirectionsCar,
                                title = SettingsSection.CAR_BATTERY.titlePl,
                                subtitle = "${brand.displayName} · " + if (state.isBatteryUnrestricted) {
                                    "Ochrona w tle OK"
                                } else "Wymaga wyłączenia ubijania baterii",
                                accentColor = if (state.isBatteryUnrestricted) Color(0xFF10B981) else Color(0xFFF59E0B),
                                alertBadge = !state.isBatteryUnrestricted,
                                onClick = { activeSection = SettingsSection.CAR_BATTERY }
                            )
                        }

                        // ==================== 1. APPEARANCE & INTERFACE ====================
                        SettingsSection.APPEARANCE -> {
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
                                    title = "AMOLED Czysta Czerń (#000000)",
                                    subtitle = "Idealna w nocy w aucie — zero szarej poświaty na ekranach OLED.",
                                    checked = state.settings.amoledPureBlack,
                                    onCheckedChange = onAmoledPureBlackChange
                                )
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

                        // ==================== 2. AUDIO & EQUALIZER (DSP) ====================
                        SettingsSection.AUDIO -> {
                            SettingsGroupCard("Silnik Audio 64-bit DSP & Korektor EQ") {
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
                                    shape = RoundedCornerShape(16.dp),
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
                                    title = "Bit-Perfect Pure Direct (Hi-Res FLAC)",
                                    subtitle = "100% obejście DSP i korekcji — czysty 32-bit Float / 24-bit PCM prosto na przetwornik DAC.",
                                    checked = state.settings.bitPerfectDirect,
                                    onCheckedChange = onBitPerfectDirectChange
                                )
                                SettingsSwitchRow(
                                    title = "Auto-Profile DSP per urządzenie (BT / DAC / Głośnik)",
                                    subtitle = "Zapamiętuje osobne ustawienia EQ, Lampy i Sceny 3D osobno dla auta, słuchawek, USB DAC i głośnika.",
                                    checked = state.settings.perDeviceAudioProfilesEnabled,
                                    onCheckedChange = onPerDeviceAudioProfilesChange
                                )
                                SettingsSwitchRow(
                                    title = "Kontur ISO-226 (Fletcher-Munson)",
                                    subtitle = "Przy cichym słuchaniu automatycznie kompensuje utratę basu i góry ludzkiego ucha.",
                                    checked = state.settings.psychoacousticContourEnabled,
                                    onCheckedChange = onPsychoacousticContourChange
                                )
                                SettingsSwitchRow(
                                    title = "Inteligentny Auto-EQ per źródło (3-w-1)",
                                    subtitle = "Automatycznie przełącza profil na Wokal przy audiobookach, wyważa Radio 357 i zachowuje pełny bas dla muzyki FLAC/MP3.",
                                    checked = state.settings.autoSourceEqEnabled,
                                    onCheckedChange = onAutoSourceEqChange
                                )
                                SettingsSwitchRow(
                                    title = "Wyrównanie głośności w aucie (Kompresor DSP 2.0)",
                                    subtitle = "3-pasmowy DynamicsProcessing wydobywa ciche dialogi i wokal ponad szum opon i silnika.",
                                    checked = state.settings.carCompressorEnabled,
                                    onCheckedChange = onCarCompressorChange
                                )
                                SettingsSwitchRow(
                                    title = "True-Peak Soft Limiter (-0.5 dBFS)",
                                    subtitle = "Miękka krzywa tanh chroni DAC i głośniki przed przesterem przy wysokim basie.",
                                    checked = state.settings.limiterEnabled,
                                    onCheckedChange = onLimiterChange
                                )
                            }

                            SettingsGroupCard("Odtwarzanie i pamięć sesji") {
                                SettingsSwitchRow(
                                    title = "Pamiętaj ostatnią sesję przy starcie",
                                    subtitle = "Przywraca ostatnią stację radiową, dokładny utwór i sekundę FLAC lub rozdział audiobooka po ponownym otwarciu.",
                                    checked = state.settings.resumeLastSessionOnStart,
                                    onCheckedChange = onResumeLastSessionChange
                                )
                                SettingsSwitchRow(
                                    title = "Auto-odtwarzanie przy uruchomieniu",
                                    subtitle = "Od razu wznawia dźwięk z przywróconej sesji po otwarciu aplikacji.",
                                    checked = state.settings.autoPlayOnStartup,
                                    onCheckedChange = onAutoPlayOnStartupChange
                                )
                                SettingsSwitchRow(
                                    title = "Odtwarzanie losowe (Shuffle)",
                                    subtitle = "Miesza kolejność utworów w kolejkach offline.",
                                    checked = state.settings.shuffleOffline,
                                    onCheckedChange = { onToggleShuffle() }
                                )
                                FilledTonalButton(
                                    onClick = onCycleRepeatMode,
                                    shape = RoundedCornerShape(14.dp),
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    Text("Tryb powtarzania: ${state.settings.repeatMode.labelPl}")
                                }

                                Text("Płynne przenikanie utworów (Crossfade)", style = MaterialTheme.typography.labelLarge)
                                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                    listOf(0 to "Wył.", 2 to "2 s", 4 to "4 s", 6 to "6 s", 8 to "8 s").forEach { (sec, label) ->
                                        FilterChip(
                                            selected = state.settings.crossfadeSeconds == sec,
                                            onClick = { onCrossfadeSecondsChange(sec) },
                                            label = { Text(label) }
                                        )
                                    }
                                }
                            }
                        }

                        // ==================== 3. RADIO & AD-GUARD ====================
                        SettingsSection.RADIO -> {
                            var keywordsDraft by remember(state.settings.adKeywords) { mutableStateOf(state.settings.adKeywords) }
                            var patronUrlDraft by remember(state.settings.patron357Url) { mutableStateOf(state.settings.patron357Url) }

                            SettingsGroupCard("Silnik wycinania reklam (3 warstwy)") {
                                SettingsSwitchRow(
                                    title = "Blokada pre-roll i metadanych ICY",
                                    subtitle = "Odrzuca reklamy startowe (Revma) i rozpoznaje bloki reklamowe (START_AD_BREAK).",
                                    checked = state.settings.adSkipEnabled,
                                    onCheckedChange = onAdSkipEnabledChange
                                )
                                SettingsSwitchRow(
                                    title = "Analiza akustyczna PCM na żywo",
                                    subtitle = "Wykrywa gęste bloki reklamowe oddzielone mikro-ciszą na stacjach komercyjnych.",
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
                                        shape = RoundedCornerShape(14.dp),
                                        modifier = Modifier.fillMaxWidth()
                                    ) {
                                        Icon(Icons.Rounded.Refresh, contentDescription = null, modifier = Modifier.size(18.dp))
                                        Spacer(modifier = Modifier.width(6.dp))
                                        Text("Przywróć usunięte domyślne stacje (${state.settings.hiddenDefaultStationIds.size})")
                                    }
                                }
                            }
                        }

                        // ==================== 4. LIBRARY, COVERS & CACHE ====================
                        SettingsSection.LIBRARY -> {
                            SettingsGroupCard("Statystyki biblioteki (SQLite Cache)") {
                                Text(
                                    text = "Muzyka: $totalTracks utworów w ${state.offlineFolders.size} katalogach" +
                                        if (totalMusicMs > 0L) " (${TimeFormatters.formatCompactRemaining(totalMusicMs)})" else "",
                                    style = MaterialTheme.typography.bodyLarge
                                )
                                Text(
                                    text = "Audiobooki: ${state.audiobooks.size} książek w ${state.audiobookFolderUris.size} katalogach" +
                                        if (totalBooksMs > 0L) " (${TimeFormatters.formatCompactRemaining(totalBooksMs)})" else "",
                                    style = MaterialTheme.typography.bodyLarge
                                )
                                Text(
                                    text = "Zajętość pamięci podręcznej (okładki, teksty, opisy): $cacheLabel",
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )

                                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    FilledTonalButton(
                                        onClick = onAddMusicFolder,
                                        shape = RoundedCornerShape(14.dp),
                                        modifier = Modifier.weight(1f)
                                    ) {
                                        Icon(Icons.Rounded.Folder, contentDescription = null, modifier = Modifier.size(16.dp))
                                        Spacer(modifier = Modifier.width(5.dp))
                                        Text("+ Muzyka", maxLines = 1)
                                    }
                                    FilledTonalButton(
                                        onClick = onAddAudiobookFolder,
                                        shape = RoundedCornerShape(14.dp),
                                        modifier = Modifier.weight(1f)
                                    ) {
                                        Icon(Icons.Rounded.Folder, contentDescription = null, modifier = Modifier.size(16.dp))
                                        Spacer(modifier = Modifier.width(5.dp))
                                        Text("+ Książki", maxLines = 1)
                                    }
                                }

                                Button(
                                    onClick = onRefreshAllLibraries,
                                    shape = RoundedCornerShape(14.dp),
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    Icon(Icons.Rounded.Refresh, contentDescription = null, modifier = Modifier.size(18.dp))
                                    Spacer(modifier = Modifier.width(6.dp))
                                    Text("Przeskanuj przyrostowo muzykę i książki")
                                }
                            }

                            if (state.offlineFolders.isNotEmpty() || state.audiobookFolderUris.isNotEmpty()) {
                                SettingsGroupCard("Podpięte foldery biblioteki") {
                                    if (state.offlineFolders.isNotEmpty()) {
                                        Text("Foldery z muzyką", style = MaterialTheme.typography.labelLarge)
                                        state.offlineFolders.forEach { folder ->
                                            Row(
                                                modifier = Modifier.fillMaxWidth(),
                                                horizontalArrangement = Arrangement.SpaceBetween,
                                                verticalAlignment = Alignment.CenterVertically
                                            ) {
                                                Column(modifier = Modifier.weight(1f)) {
                                                    Text(folder.displayName, style = MaterialTheme.typography.bodyLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                                    Text("${folder.trackCount} plików", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                                }
                                                IconButton(onClick = { onRemoveMusicFolder(folder.uriString) }) {
                                                    Icon(Icons.Rounded.DeleteOutline, contentDescription = "Odepnij folder muzyki")
                                                }
                                            }
                                        }
                                    }

                                    if (state.audiobookFolderUris.isNotEmpty()) {
                                        if (state.offlineFolders.isNotEmpty()) {
                                            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))
                                        }
                                        Text("Foldery z audiobookami", style = MaterialTheme.typography.labelLarge)
                                        state.audiobookFolderUris.forEach { uri ->
                                            val label = state.audiobooks.firstOrNull { it.rootFolderUri == uri }?.rootFolderName
                                                ?: "Katalog książek"
                                            val count = state.audiobooks.count { it.rootFolderUri == uri }
                                            Row(
                                                modifier = Modifier.fillMaxWidth(),
                                                horizontalArrangement = Arrangement.SpaceBetween,
                                                verticalAlignment = Alignment.CenterVertically
                                            ) {
                                                Column(modifier = Modifier.weight(1f)) {
                                                    Text(label, style = MaterialTheme.typography.bodyLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                                    Text("$count książek", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                                }
                                                IconButton(onClick = { onRemoveAudiobookFolder(uri) }) {
                                                    Icon(Icons.Rounded.DeleteOutline, contentDescription = "Odepnij folder książek")
                                                }
                                            }
                                        }
                                    }
                                }
                            }

                            SettingsGroupCard("Okładki, audiobooki i czyszczenie cache") {
                                SettingsSwitchRow(
                                    title = "Pobieraj brakujące okładki z internetu",
                                    subtitle = "Automatycznie uzupełnia okładki płyt i książek w pamięci offline.",
                                    checked = state.settings.fetchCoversOnline,
                                    onCheckedChange = onFetchCoversOnlineChange
                                )

                                Text("Auto-cofnięcie przy wznowieniu audiobooka", style = MaterialTheme.typography.labelLarge)
                                FlowRow(
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                    verticalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    listOf(0 to "Brak", 3 to "3 s", 5 to "5 s", 10 to "10 s").forEach { (sec, label) ->
                                        FilterChip(
                                            selected = state.settings.audiobookAutoRewindSec == sec,
                                            onClick = { onAudiobookAutoRewindChange(sec) },
                                            label = { Text(label, maxLines = 1, softWrap = false) }
                                        )
                                    }
                                }

                                OutlinedButton(
                                    onClick = onClearMetadataCache,
                                    shape = RoundedCornerShape(14.dp),
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    Icon(Icons.Rounded.CleaningServices, contentDescription = null, modifier = Modifier.size(18.dp))
                                    Spacer(modifier = Modifier.width(6.dp))
                                    Text("Wyczyść cache tekstów i opisów płyt")
                                }
                            }
                        }

                        // ==================== 5. CAR & OEM BATTERY GUARD ====================
                        SettingsSection.CAR_BATTERY -> {
                            SettingsGroupCard("Samochód i Bluetooth") {
                                SettingsSwitchRow(
                                    title = "Auto-start po połączeniu Bluetooth",
                                    subtitle = "Automatycznie wznawia ostatnie źródło po połączeniu z audio samochodu.",
                                    checked = state.settings.bluetoothAutoPlay,
                                    onCheckedChange = onBluetoothAutoPlayChange
                                )
                                SettingsSwitchRow(
                                    title = "Nie wygaszaj ekranu w Trybie Auta",
                                    subtitle = "Utrzymuje podświetlenie ekranu podczas jazdy w Trybie Auta.",
                                    checked = state.settings.carModeKeepScreenOn,
                                    onCheckedChange = onCarKeepScreenOnChange
                                )
                                SettingsSwitchRow(
                                    title = "Auto-Postój: zakładka przy rozłączeniu Bluetooth",
                                    subtitle = "Gdy wyłączysz silnik i rozłączy się Bluetooth, 3DAC Player automatycznie zapisze zakładkę „Postój (Bluetooth)” w audiobooku.",
                                    checked = state.settings.autoParkingBookmarkEnabled,
                                    onCheckedChange = onAutoParkingBookmarkChange
                                )
                            }

                            SettingsGroupCard("Shizuku Pro Bridge (Opcjonalny tryb ekspercki)") {
                                val isReady = shizukuStatus.state == ShizukuConnectionState.READY
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                                        modifier = Modifier.weight(1f)
                                    ) {
                                        Icon(
                                            imageVector = Icons.Rounded.Terminal,
                                            contentDescription = null,
                                            tint = if (isReady) Color(0xFF10B981) else MaterialTheme.colorScheme.primary
                                        )
                                        Column {
                                            Text(
                                                text = shizukuStatus.state.labelPl,
                                                style = MaterialTheme.typography.titleMedium,
                                                fontWeight = FontWeight.SemiBold,
                                                color = if (isReady) Color(0xFF10B981) else MaterialTheme.colorScheme.onSurface
                                            )
                                            if (shizukuStatus.shizukuVersion.isNotBlank()) {
                                                Text(
                                                    text = "Shizuku ${shizukuStatus.shizukuVersion}",
                                                    style = MaterialTheme.typography.labelMedium,
                                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                                )
                                            }
                                        }
                                    }
                                    IconButton(onClick = onRefreshShizuku) {
                                        Icon(Icons.Rounded.Refresh, contentDescription = "Sprawdź status Shizuku")
                                    }
                                }

                                Text(
                                    text = "Z Shizuku (bez roota) 3DAC Player odblokowuje 1-klikową ochronę przed ubijaniem OEM (Realme / Xiaomi / OPPO) oraz podgląd aktywnego kodeka Bluetooth (LDAC / aptX / AAC) i AudioFlingera.",
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )

                                Surface(
                                    shape = RoundedCornerShape(14.dp),
                                    color = MaterialTheme.colorScheme.surfaceContainerHigh,
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    Row(
                                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                                    ) {
                                        Icon(
                                            Icons.Rounded.BluetoothAudio,
                                            contentDescription = null,
                                            tint = MaterialTheme.colorScheme.primary,
                                            modifier = Modifier.size(20.dp)
                                        )
                                        Column(modifier = Modifier.weight(1f)) {
                                            Text(
                                                text = "${shizukuStatus.outputRoute.routeName} · ${shizukuStatus.outputRoute.toCompactBadge()}",
                                                style = MaterialTheme.typography.labelLarge,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                            Text(
                                                text = "Źródło odczytu: ${shizukuStatus.outputRoute.sourceLabel}",
                                                style = MaterialTheme.typography.labelMedium,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant
                                            )
                                        }
                                    }
                                }

                                if (shizukuStatus.lastGuardSummary.isNotBlank()) {
                                    Text(
                                        text = shizukuStatus.lastGuardSummary,
                                        style = MaterialTheme.typography.labelLarge,
                                        color = Color(0xFF10B981)
                                    )
                                }

                                when (shizukuStatus.state) {
                                    ShizukuConnectionState.READY -> {
                                        Button(
                                            onClick = onApplyShizukuOemGuard,
                                            shape = RoundedCornerShape(14.dp),
                                            modifier = Modifier.fillMaxWidth()
                                        ) {
                                            Icon(Icons.Rounded.Shield, contentDescription = null)
                                            Spacer(modifier = Modifier.width(6.dp))
                                            Text("1-Klik: Ochrona OEM w tle (Shizuku)")
                                        }
                                        FilledTonalButton(
                                            onClick = onInspectShizukuAudio,
                                            shape = RoundedCornerShape(14.dp),
                                            modifier = Modifier.fillMaxWidth()
                                        ) {
                                            Icon(Icons.Rounded.BluetoothAudio, contentDescription = null)
                                            Spacer(modifier = Modifier.width(6.dp))
                                            Text("Skanuj kodek Bluetooth i tor AudioFlinger")
                                        }
                                    }
                                    ShizukuConnectionState.PERMISSION_REQUIRED -> {
                                        Button(
                                            onClick = onRequestShizukuPermission,
                                            shape = RoundedCornerShape(14.dp),
                                            modifier = Modifier.fillMaxWidth()
                                        ) {
                                            Text("Przyznaj dostęp Shizuku dla 3DAC Player")
                                        }
                                    }
                                    else -> {
                                        OutlinedButton(
                                            onClick = onInspectShizukuAudio,
                                            shape = RoundedCornerShape(14.dp),
                                            modifier = Modifier.fillMaxWidth()
                                        ) {
                                            Text("Sprawdź aktywne wyjście audio (natywnie)")
                                        }
                                    }
                                }
                            }

                            SettingsGroupCard("Ochrona przed ubijaniem w tle (${brand.displayName})") {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                                ) {
                                    Icon(
                                        imageVector = if (state.isBatteryUnrestricted) Icons.Rounded.CheckCircle else Icons.Rounded.Shield,
                                        contentDescription = null,
                                        tint = if (state.isBatteryUnrestricted) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.tertiary
                                    )
                                    Text(
                                        text = if (state.isBatteryUnrestricted) "Bateria: Bez ograniczeń (aktywna ochrona)"
                                        else "Zalecane wyłączenie optymalizacji baterii dla płynnego grania w tle",
                                        style = MaterialTheme.typography.titleMedium
                                    )
                                }

                                brand.tipsPl.forEachIndexed { idx, tip ->
                                    Text(text = "${idx + 1}. $tip", style = MaterialTheme.typography.bodyMedium)
                                }

                                Button(
                                    onClick = {
                                        BatteryGuardHelper.openIgnoreBatteryOptimizationDialog(context)
                                        onRefreshBatteryStatus()
                                    },
                                    shape = RoundedCornerShape(14.dp),
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    Icon(Icons.Rounded.BatteryChargingFull, contentDescription = null)
                                    Spacer(modifier = Modifier.width(6.dp))
                                    Text(if (state.isBatteryUnrestricted) "1. Optymalizacja baterii (OK)" else "1. Wyłącz optymalizację baterii")
                                }

                                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    FilledTonalButton(
                                        onClick = { BatteryGuardHelper.openOemAutostartSettings(context) },
                                        shape = RoundedCornerShape(14.dp),
                                        modifier = Modifier.weight(1f)
                                    ) { Text("2. Autostart OEM", maxLines = 1) }

                                    OutlinedButton(
                                        onClick = { BatteryGuardHelper.openOemBatterySettings(context) },
                                        shape = RoundedCornerShape(14.dp),
                                        modifier = Modifier.weight(1f)
                                    ) { Text("3. Bateria OEM", maxLines = 1) }
                                }
                            }
                        }
                    }

                    Spacer(modifier = Modifier.height(16.dp))
                }
            }
        }
    }
}

@Composable
private fun SettingsHubCategoryCard(
    icon: ImageVector,
    title: String,
    subtitle: String,
    accentColor: Color,
    alertBadge: Boolean = false,
    onClick: () -> Unit
) {
    val isDark = MaterialTheme.colorScheme.background.luminance() < 0.5f
    Surface(
        onClick = onClick,
        shape = RoundedCornerShape(22.dp),
        color = MaterialTheme.colorScheme.surfaceContainer,
        border = BorderStroke(
            1.dp,
            if (alertBadge) MaterialTheme.colorScheme.tertiary.copy(alpha = 0.6f)
            else if (isDark) Color.White.copy(alpha = 0.1f)
            else MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f)
        ),
        modifier = Modifier.fillMaxWidth()
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 15.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(46.dp)
                    .clip(RoundedCornerShape(15.dp))
                    .background(accentColor.copy(alpha = if (isDark) 0.22f else 0.14f)),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = icon,
                    contentDescription = null,
                    tint = accentColor,
                    modifier = Modifier.size(24.dp)
                )
            }

            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(text = title, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.bodyMedium,
                    color = if (alertBadge) MaterialTheme.colorScheme.tertiary else MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
            }

            Icon(
                imageVector = Icons.Rounded.ChevronRight,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}

@Composable
private fun SettingsGroupCard(
    title: String,
    content: @Composable () -> Unit
) {
    val isDark = MaterialTheme.colorScheme.background.luminance() < 0.5f
    Surface(
        shape = RoundedCornerShape(22.dp),
        color = MaterialTheme.colorScheme.surfaceContainer,
        border = BorderStroke(
            1.dp,
            if (isDark) Color.White.copy(alpha = 0.1f) else MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f)
        ),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Text(
                text = title,
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.primary
            )
            content()
        }
    }
}

@Composable
private fun SettingsSwitchRow(
    title: String,
    subtitle: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(modifier = Modifier.weight(1f).padding(end = 10.dp)) {
            Text(title, style = MaterialTheme.typography.bodyLarge)
            Text(subtitle, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Switch(checked = checked, onCheckedChange = onCheckedChange)
    }
}

internal fun formatCacheSize(bytes: Long): String {
    if (bytes <= 0L) return "0 KB"
    val kb = bytes / 1024.0
    if (kb < 1024.0) return String.format(Locale.US, "%.0f KB", kb)
    val mb = kb / 1024.0
    return String.format(Locale.US, "%.1f MB", mb)
}
