package pl.radiodrive.app.ui.screens

import androidx.compose.ui.semantics.Role
import androidx.compose.foundation.selection.toggleable
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.CompositionLocalProvider
import pl.radiodrive.app.util.plural
import androidx.compose.material3.TextButton
import pl.radiodrive.app.ui.components.backPreview
import pl.radiodrive.app.ui.components.rememberBackPreview
import pl.radiodrive.app.ui.components.toggled
import androidx.compose.ui.platform.LocalHapticFeedback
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
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Podcasts
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.OpenInNew
import androidx.compose.material.icons.rounded.Air
import androidx.compose.material.icons.rounded.Hearing
import androidx.compose.material.icons.rounded.ArrowDownward
import androidx.compose.material.icons.rounded.ArrowUpward
import androidx.compose.material.icons.rounded.BatteryChargingFull
import androidx.compose.material.icons.rounded.BluetoothAudio
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material.icons.rounded.CleaningServices
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.DirectionsCar
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.Upload
import androidx.compose.material.icons.rounded.Equalizer
import androidx.compose.material.icons.rounded.Folder
import androidx.compose.material.icons.rounded.LibraryMusic
import androidx.compose.material.icons.rounded.Palette
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Radio
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Shield
import androidx.compose.material.icons.rounded.SystemUpdate
import androidx.compose.material.icons.rounded.Terminal
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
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
import pl.radiodrive.app.BuildConfig
import pl.radiodrive.app.model.AdSkipAction
import pl.radiodrive.app.model.AppColorPalette
import pl.radiodrive.app.model.AppThemeMode
import pl.radiodrive.app.model.GlassEffects
import pl.radiodrive.app.model.AudiobookFilter
import pl.radiodrive.app.model.CarCabinProfile
import pl.radiodrive.app.model.EqPreset
import pl.radiodrive.app.model.MainTab
import pl.radiodrive.app.model.OfflineCategory
import pl.radiodrive.app.model.PlayerUiState
import pl.radiodrive.app.model.StartupTabChoice
import pl.radiodrive.app.system.AppUpdateUiState
import pl.radiodrive.app.system.BatteryGuardHelper
import pl.radiodrive.app.system.GitHubReleaseInfo
import pl.radiodrive.app.system.ShizukuConnectionState
import pl.radiodrive.app.system.ShizukuStatusSnapshot
import pl.radiodrive.app.util.TimeFormatters
import java.io.File
import java.util.Locale
import androidx.compose.foundation.text.input.rememberTextFieldState
import androidx.compose.foundation.text.input.InputTransformation
import androidx.compose.foundation.text.input.maxLengthTrim
import androidx.compose.material3.OutlinedSecureTextField
import pl.radiodrive.app.ui.theme.AppShapes
import pl.radiodrive.app.ui.theme.StatusColors

enum class SettingsSection(val titlePl: String) {
    APPEARANCE("Wygląd i interfejs"),
    AUDIO("Dźwięk i korektor"),
    RADIO("Radio i blokada reklam"),
    SALON("Tryb Salon (praca przy suszarce)"),
    HEARING("Test słuchu i korekcja"),
    PODCASTS("Podcasty i YouTube"),
    LIBRARY("Biblioteka i kopie zapasowe"),
    CAR_BATTERY("Samochód i praca w tle"),
    UPDATES("Aktualizacje i pomoc")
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
    hiddenLibraryCount: Int = 0,
    shizukuStatus: ShizukuStatusSnapshot = ShizukuStatusSnapshot(),
    appUpdateState: AppUpdateUiState = AppUpdateUiState.Idle,
    onClose: () -> Unit,
    onOpenEqualizer: () -> Unit,
    onShowStartupIntroChange: (Boolean) -> Unit = {},
    onReplayIntroNow: () -> Unit = {},
    onRoadNoiseDspChange: (Boolean) -> Unit = {},
    onCarCabinProfileChange: (CarCabinProfile) -> Unit = {},
    onCheckForUpdates: () -> Unit = {},
    onDownloadUpdate: (GitHubReleaseInfo) -> Unit = {},
    onInstallUpdate: (File) -> Unit = {},
    onOpenGitHubReleases: () -> Unit = {},
    onAutoSourceEqChange: (Boolean) -> Unit,
    onBitPerfectDirectChange: (Boolean) -> Unit = {},
    onPsychoacousticContourChange: (Boolean) -> Unit = {},
    onPerDeviceAudioProfilesChange: (Boolean) -> Unit = {},
    onResumeLastSessionChange: (Boolean) -> Unit = {},
    onAutoPlayOnStartupChange: (Boolean) -> Unit = {},
    onCarCompressorChange: (Boolean) -> Unit = {},
    onLimiterChange: (Boolean) -> Unit = {},
    onAutoParkingBookmarkChange: (Boolean) -> Unit = {},
    onSleepShakeExtendChange: (Boolean) -> Unit = {},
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
    onRestoreHiddenLibraryItems: () -> Unit = {},
    onResetMusicCoversAndRescan: () -> Unit = {},
    onClearMetadataCache: () -> Unit,
    onExportBackup: () -> Unit = {},
    onImportBackup: () -> Unit = {},
    extras: pl.radiodrive.app.data.ExtrasSettings = pl.radiodrive.app.data.ExtrasSettings(),
    onPickAutoBackupFolder: () -> Unit = {},
    onAutoBackupEnabledChange: (Boolean) -> Unit = {},
    onAutoBackupNow: () -> Unit = {},
    syncActions: ProgressSyncActions = ProgressSyncActions(),
    onTrueCrossfadeChange: (Boolean) -> Unit = {},
    onRadioTimeshiftChange: (Boolean) -> Unit = {},
    listeningStatsLabel: String = "",
    alarmLabel: String = "",
    listenBrainz: pl.radiodrive.app.data.ListenBrainzState = pl.radiodrive.app.data.ListenBrainzState(),
    onConnectListenBrainz: (String) -> Unit = {},
    onDisconnectListenBrainz: () -> Unit = {},
    onListenBrainzEnabledChange: (Boolean) -> Unit = {},
    onFlushListenBrainz: () -> Unit = {},
    onOpenAlarm: () -> Unit = {},
    onOpenRecordings: () -> Unit = {},
    onOpenLibraryAudit: () -> Unit = {},
    onOpenListeningStats: () -> Unit = {},
    onRefreshBatteryStatus: () -> Unit,
    onRefreshShizuku: () -> Unit = {},
    onRequestShizukuPermission: () -> Unit = {},
    onApplyShizukuOemGuard: () -> Unit = {},
    onInspectShizukuAudio: () -> Unit = {},
    salonActions: SalonActions? = null,
    hearingActions: HearingActions? = null,
    podcastActions: PodcastActions? = null,
    onGlassEffectsChange: (GlassEffects) -> Unit = {},
    onHapticsChange: (Boolean) -> Unit = {},
    onMusicBackgroundChange: (Boolean) -> Unit = {},
    onDeskOnChargerChange: (Boolean) -> Unit = {},
    onOpenDesk: () -> Unit = {},
    onOpenYearSummary: (() -> Unit)? = null,
    initialSection: SettingsSection? = null
) {
    val context = LocalContext.current
    val brand = remember { BatteryGuardHelper.detectBrand() }
    var activeSection by remember(initialSection) { mutableStateOf(initialSection) }
    var query by rememberSaveable { mutableStateOf("") }
    /** The title of the option opened from the search, to scroll to and mark. */
    var target by remember { mutableStateOf<String?>(null) }
    val hiddenSections = remember(salonActions, hearingActions, podcastActions) {
        setOfNotNull(
            SettingsSection.SALON.takeIf { salonActions == null },
            SettingsSection.HEARING.takeIf { hearingActions == null },
            SettingsSection.PODCASTS.takeIf { podcastActions == null }
        )
    }
    fun back() {
        target = null
        if (activeSection != null) activeSection = null else if (query.isNotBlank()) query = "" else onClose()
    }

    val backGesture = rememberBackPreview(enabled = true) { back() }
    // inside a section only its page moves; the list of sections closes the whole screen
    val closes = activeSection == null && query.isBlank()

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
        modifier = if (closes) Modifier.fillMaxSize().backPreview(backGesture) else Modifier.fillMaxSize()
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
                IconButton(onClick = ::back) {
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
                contentAlignment = Alignment.TopCenter,
                modifier = if (closes) Modifier.weight(1f) else Modifier.weight(1f).backPreview(backGesture)
            ) { section ->
                Column(
                    modifier = Modifier
                        .fillMaxHeight()
                        .widthIn(max = 760.dp) // readable line length on tablets
                        .fillMaxWidth()
                        .verticalScroll(rememberScrollState())
                        .padding(horizontal = 16.dp, vertical = 14.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    CompositionLocalProvider(LocalSettingsTarget provides target) {
                    when (section) {
                        null -> {
                            SonoraPillSearchBar(query = query, onQueryChange = { query = it }, placeholder = "Szukaj w ustawieniach")
                            if (query.isNotBlank()) {
                                SettingsSearchResults(SettingsSearch.find(query, hiddenSections)) {
                                    target = it.title
                                    activeSection = it.section
                                }
                            } else {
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
                                    "Korektor wyłączony"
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

                            if (salonActions != null) {
                                SettingsHubCategoryCard(
                                    icon = Icons.Rounded.Air,
                                    title = "Tryb Salon",
                                    subtitle = salonHubSubtitle(state, extras.salon),
                                    accentColor = Color(0xFF14B8A6),
                                    onClick = { activeSection = SettingsSection.SALON }
                                )
                            }

                            if (hearingActions != null) {
                                SettingsHubCategoryCard(
                                    icon = Icons.Rounded.Hearing,
                                    title = "Test słuchu i korekcja",
                                    subtitle = hearingHubSubtitle(state, extras.hearing),
                                    accentColor = Color(0xFFEC4899),
                                    onClick = { activeSection = SettingsSection.HEARING }
                                )
                            }

                            if (podcastActions != null) {
                                SettingsHubCategoryCard(
                                    icon = Icons.Rounded.Podcasts,
                                    title = SettingsSection.PODCASTS.titlePl,
                                    subtitle = podcastHubSubtitle(extras),
                                    accentColor = Color(0xFFF97316),
                                    onClick = { activeSection = SettingsSection.PODCASTS }
                                )
                            }

                            SettingsHubCategoryCard(
                                icon = Icons.Rounded.LibraryMusic,
                                title = SettingsSection.LIBRARY.titlePl,
                                subtitle = "${plural(totalTracks, "utwór", "utwory", "utworów")} · ${plural(state.audiobooks.size, "książka", "książki", "książek")} · Pamięć podręczna $cacheLabel",
                                accentColor = Color(0xFF8B5CF6),
                                onClick = { activeSection = SettingsSection.LIBRARY }
                            )

                            SettingsHubCategoryCard(
                                icon = Icons.Rounded.DirectionsCar,
                                title = SettingsSection.CAR_BATTERY.titlePl,
                                subtitle = "${brand.displayName} · " + if (state.isBatteryUnrestricted) {
                                    "Ochrona w tle OK"
                                } else "Wymaga wyłączenia ubijania baterii",
                                accentColor = if (state.isBatteryUnrestricted) StatusColors.good else StatusColors.warning,
                                alertBadge = !state.isBatteryUnrestricted,
                                onClick = { activeSection = SettingsSection.CAR_BATTERY }
                            )

                            val hasNewUpdate = appUpdateState is AppUpdateUiState.UpdateAvailable ||
                                appUpdateState is AppUpdateUiState.ReadyToInstall
                            SettingsHubCategoryCard(
                                icon = Icons.Rounded.SystemUpdate,
                                title = SettingsSection.UPDATES.titlePl,
                                subtitle = when (appUpdateState) {
                                    is AppUpdateUiState.UpdateAvailable -> "Dostępna nowa wersja ${appUpdateState.release.tagName}!"
                                    is AppUpdateUiState.ReadyToInstall -> "Pobrano ${appUpdateState.release.tagName} · Gotowe do instalacji"
                                    is AppUpdateUiState.Downloading -> "Pobieranie aktualizacji (${(appUpdateState.progress * 100).toInt()}%)..."
                                    is AppUpdateUiState.UpToDate -> "Aktualna wersja v${BuildConfig.VERSION_NAME} (GitHub OK)"
                                    is AppUpdateUiState.Checking -> "Sprawdzanie wydań na GitHub..."
                                    else -> "Zainstalowana wersja v${BuildConfig.VERSION_NAME} · Sprawdź wydania GitHub"
                                },
                                accentColor = if (hasNewUpdate) StatusColors.info else Color(0xFF06B6D4),
                                alertBadge = hasNewUpdate,
                                onClick = { activeSection = SettingsSection.UPDATES }
                            )
                            }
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

                        // ==================== 3. RADIO & AD-GUARD ====================
                        SettingsSection.RADIO -> {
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

                        // ==================== 4. LIBRARY, COVERS & CACHE ====================
                        SettingsSection.LIBRARY -> {
                            SettingsGroupCard("Audyt biblioteki") {
                                Text(
                                    "Znajdzie duplikaty, albumy bez okładek, braki w tagach, uszkodzone pliki i nagrania w niskiej jakości. " +
                                        "Tagi poprawisz od razu w pliku (także z menu ⋮ przy każdym utworze).",
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                                FilledTonalButton(onClick = onOpenLibraryAudit, shape = AppShapes.medium) { Text("Sprawdź bibliotekę") }
                            }

                            SettingsGroupCard("Zawartość biblioteki") {
                                Text(
                                    text = "Muzyka: ${plural(totalTracks, "utwór", "utwory", "utworów")} w ${plural(state.offlineFolders.size, "folderze", "folderach", "folderach")}" +
                                        if (totalMusicMs > 0L) " (${TimeFormatters.formatCompactRemaining(totalMusicMs)})" else "",
                                    style = MaterialTheme.typography.bodyLarge
                                )
                                Text(
                                    text = "Audiobooki: ${plural(state.audiobooks.size, "książka", "książki", "książek")} w ${plural(state.audiobookFolderUris.size, "folderze", "folderach", "folderach")}" +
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
                                        shape = AppShapes.medium,
                                        modifier = Modifier.weight(1f)
                                    ) {
                                        Icon(Icons.Rounded.Folder, contentDescription = null, modifier = Modifier.size(16.dp))
                                        Spacer(modifier = Modifier.width(5.dp))
                                        Text("+ Muzyka", maxLines = 1)
                                    }
                                    FilledTonalButton(
                                        onClick = onAddAudiobookFolder,
                                        shape = AppShapes.medium,
                                        modifier = Modifier.weight(1f)
                                    ) {
                                        Icon(Icons.Rounded.Folder, contentDescription = null, modifier = Modifier.size(16.dp))
                                        Spacer(modifier = Modifier.width(5.dp))
                                        Text("+ Książki", maxLines = 1)
                                    }
                                }

                                Button(
                                    onClick = onRefreshAllLibraries,
                                    shape = AppShapes.medium,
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
                                                    Text(plural(folder.trackCount, "plik", "pliki", "plików"), style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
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
                                                    Text(plural(count, "książka", "książki", "książek"), style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                                }
                                                IconButton(onClick = { onRemoveAudiobookFolder(uri) }) {
                                                    Icon(Icons.Rounded.DeleteOutline, contentDescription = "Odepnij folder książek")
                                                }
                                            }
                                        }
                                    }
                                }
                            }

                            SettingsGroupCard("Okładki, audiobooki i pamięć podręczna") {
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
                                    onClick = onResetMusicCoversAndRescan,
                                    shape = AppShapes.medium,
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    Icon(Icons.Rounded.Refresh, contentDescription = null, modifier = Modifier.size(18.dp))
                                    Spacer(modifier = Modifier.width(6.dp))
                                    Text("Wyczyść błędne okładki płyt i przeskanuj")
                                }

                                OutlinedButton(
                                    onClick = onClearMetadataCache,
                                    shape = AppShapes.medium,
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    Icon(Icons.Rounded.CleaningServices, contentDescription = null, modifier = Modifier.size(18.dp))
                                    Spacer(modifier = Modifier.width(6.dp))
                                    Text("Wyczyść cache tekstów i opisów płyt")
                                }

                                if (hiddenLibraryCount > 0) {
                                    FilledTonalButton(
                                        onClick = onRestoreHiddenLibraryItems,
                                        shape = AppShapes.medium,
                                        modifier = Modifier.fillMaxWidth()
                                    ) {
                                        Icon(Icons.Rounded.Refresh, contentDescription = null, modifier = Modifier.size(18.dp))
                                        Spacer(modifier = Modifier.width(6.dp))
                                        Text("Przywróć ukryte pozycje biblioteki ($hiddenLibraryCount)")
                                    }
                                }
                            }

                            SettingsGroupCard("Kopia zapasowa (plik JSON)") {
                                Text(
                                    "Ustawienia, stacje, ulubione, Radar oraz postęp i zakładki audiobooków. " +
                                        "Foldery z muzyką trzeba po przywróceniu wskazać ponownie (Android nie przenosi uprawnień).",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                                    FilledTonalButton(
                                        onClick = onExportBackup,
                                        shape = AppShapes.medium,
                                        modifier = Modifier.weight(1f)
                                    ) {
                                        Icon(Icons.Rounded.Upload, contentDescription = null, modifier = Modifier.size(18.dp))
                                        Spacer(modifier = Modifier.width(6.dp))
                                        Text("Eksportuj")
                                    }
                                    OutlinedButton(
                                        onClick = onImportBackup,
                                        shape = AppShapes.medium,
                                        modifier = Modifier.weight(1f)
                                    ) {
                                        Icon(Icons.Rounded.Download, contentDescription = null, modifier = Modifier.size(18.dp))
                                        Spacer(modifier = Modifier.width(6.dp))
                                        Text("Importuj")
                                    }
                                }
                                AutoBackupSettings(
                                    extras = extras,
                                    onPickFolder = onPickAutoBackupFolder,
                                    onEnabledChange = onAutoBackupEnabledChange,
                                    onBackupNow = onAutoBackupNow
                                )
                            }

                            SettingsGroupCard("Synchronizacja postępów") {
                                ProgressSyncSettings(extras, syncActions)
                            }

                            SettingsGroupCard("ListenBrainz (scrobbling)") {
                                ListenBrainzSettings(
                                    state = listenBrainz,
                                    onConnect = onConnectListenBrainz,
                                    onDisconnect = onDisconnectListenBrainz,
                                    onEnabledChange = onListenBrainzEnabledChange,
                                    onFlush = onFlushListenBrainz
                                )
                            }

                            if (listeningStatsLabel.isNotBlank()) {
                                SettingsGroupCard("Statystyki słuchania") {
                                    Text(listeningStatsLabel, style = MaterialTheme.typography.bodyMedium)
                                    TextButton(onClick = onOpenListeningStats) { Text("Wykres, seria i najczęściej słuchane") }
                                    if (onOpenYearSummary != null) TextButton(onClick = onOpenYearSummary) { Text("Podsumowanie roku") }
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
                                SettingsSwitchRow(
                                    title = "Potrząśnij, aby przedłużyć minutnik snu",
                                    subtitle = "W ostatniej minucie minutnika potrząśnij telefonem – odliczanie wydłuży się o 10 minut, a głośność wróci do normy.",
                                    checked = state.settings.sleepShakeExtend,
                                    onCheckedChange = onSleepShakeExtendChange
                                )
                                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f))
                                SettingsSwitchRow(
                                    title = "Dopasowanie do szumu jazdy",
                                    subtitle = "Akustyka Jazdy GPS: powyżej 35 km/h podbija to, co zagłuszają opony i wiatr. Twój korektor się nie zmienia.",
                                    checked = state.settings.roadNoiseDspEnabled,
                                    onCheckedChange = onRoadNoiseDspChange
                                )
                                if (state.settings.roadNoiseDspEnabled) {
                                    Text("Profil akustyczny kabiny auta", style = MaterialTheme.typography.labelLarge)
                                    FlowRow(
                                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                                        verticalArrangement = Arrangement.spacedBy(6.dp)
                                    ) {
                                        CarCabinProfile.entries.forEach { profile ->
                                            FilterChip(
                                                selected = state.settings.carCabinProfile == profile,
                                                onClick = { onCarCabinProfileChange(profile) },
                                                label = { Text(profile.labelPl, maxLines = 1, softWrap = false) }
                                            )
                                        }
                                    }
                                    Text(
                                        text = String.format(
                                            Locale.US,
                                            "Aktywne: %d km/h · Bas %+.1f dB · Wokal %+.1f dB (symulator w Studio DSP)",
                                            state.activeVehicleSpeedKmh.toInt(),
                                            state.roadSubBassBoostDb,
                                            state.roadVocalBoostDb
                                        ),
                                        style = MaterialTheme.typography.labelMedium,
                                        color = MaterialTheme.colorScheme.primary
                                    )
                                }
                            }

                            SettingsGroupCard("Shizuku (dla zaawansowanych)") {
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
                                            tint = if (isReady) StatusColors.good else MaterialTheme.colorScheme.primary
                                        )
                                        Column {
                                            Text(
                                                text = shizukuStatus.state.labelPl,
                                                style = MaterialTheme.typography.titleMedium,
                                                fontWeight = FontWeight.SemiBold,
                                                color = if (isReady) StatusColors.good else MaterialTheme.colorScheme.onSurface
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
                                    shape = AppShapes.medium,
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
                                        color = StatusColors.good
                                    )
                                }

                                when (shizukuStatus.state) {
                                    ShizukuConnectionState.READY -> {
                                        Button(
                                            onClick = onApplyShizukuOemGuard,
                                            shape = AppShapes.medium,
                                            modifier = Modifier.fillMaxWidth()
                                        ) {
                                            Icon(Icons.Rounded.Shield, contentDescription = null)
                                            Spacer(modifier = Modifier.width(6.dp))
                                            Text("1-Klik: Ochrona OEM w tle (Shizuku)")
                                        }
                                        FilledTonalButton(
                                            onClick = onInspectShizukuAudio,
                                            shape = AppShapes.medium,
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
                                            shape = AppShapes.medium,
                                            modifier = Modifier.fillMaxWidth()
                                        ) {
                                            Text("Przyznaj dostęp Shizuku dla 3DAC Player")
                                        }
                                    }
                                    else -> {
                                        OutlinedButton(
                                            onClick = onInspectShizukuAudio,
                                            shape = AppShapes.medium,
                                            modifier = Modifier.fillMaxWidth()
                                        ) {
                                            Text("Sprawdź aktywne wyjście audio (natywnie)")
                                        }
                                    }
                                }
                            }

                            SettingsGroupCard("Praca w tle", "Telefon ${brand.displayName} może sam zamykać aplikacje, które grają w tle.") {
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
                                    shape = AppShapes.medium,
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    Icon(Icons.Rounded.BatteryChargingFull, contentDescription = null)
                                    Spacer(modifier = Modifier.width(6.dp))
                                    Text(if (state.isBatteryUnrestricted) "1. Optymalizacja baterii (OK)" else "1. Wyłącz optymalizację baterii")
                                }

                                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    FilledTonalButton(
                                        onClick = { BatteryGuardHelper.openOemAutostartSettings(context) },
                                        shape = AppShapes.medium,
                                        modifier = Modifier.weight(1f)
                                    ) { Text("2. Autostart OEM", maxLines = 1) }

                                    OutlinedButton(
                                        onClick = { BatteryGuardHelper.openOemBatterySettings(context) },
                                        shape = AppShapes.medium,
                                        modifier = Modifier.weight(1f)
                                    ) { Text("3. Bateria OEM", maxLines = 1) }
                                }
                            }
                        }

                        // ==================== 6. IN-APP GITHUB RELEASES UPDATER ====================
                        SettingsSection.SALON -> {
                            if (salonActions != null) SalonSettingsSection(state, extras.salon, salonActions)
                        }

                        SettingsSection.HEARING -> {
                            if (hearingActions != null) HearingSettingsSection(state, extras.hearing, hearingActions)
                        }

                        SettingsSection.PODCASTS -> {
                            if (podcastActions != null) PodcastSettingsSection(extras, podcastActions)
                        }

                        SettingsSection.UPDATES -> {
                            SettingsGroupCard("Aktualizacje") {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            text = "3DAC Player v${BuildConfig.VERSION_NAME}",
                                            style = MaterialTheme.typography.titleMedium,
                                            fontWeight = FontWeight.Bold
                                        )
                                        Text(
                                            text = "Kanał: github.com/Jack4B/3DAC-Player",
                                            style = MaterialTheme.typography.labelMedium,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    }
                                    Surface(
                                        shape = AppShapes.pill,
                                        color = MaterialTheme.colorScheme.primaryContainer
                                    ) {
                                        Text(
                                            text = "build ${BuildConfig.VERSION_CODE}",
                                            style = MaterialTheme.typography.labelMedium,
                                            fontWeight = FontWeight.SemiBold,
                                            color = MaterialTheme.colorScheme.onPrimaryContainer,
                                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                                        )
                                    }
                                }

                                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f))

                                when (val upd = appUpdateState) {
                                    is AppUpdateUiState.Idle -> {
                                        Text(
                                            text = "Sprawdź, czy na GitHub Releases pojawiła się nowsza wersja aplikacji i zainstaluj ją bezpośrednio stąd.",
                                            style = MaterialTheme.typography.bodyMedium,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                        Button(
                                            onClick = onCheckForUpdates,
                                            shape = AppShapes.medium,
                                            modifier = Modifier.fillMaxWidth().height(48.dp)
                                        ) {
                                            Icon(Icons.Rounded.Refresh, contentDescription = null)
                                            Spacer(modifier = Modifier.width(8.dp))
                                            Text("Sprawdź aktualizacje teraz")
                                        }
                                    }
                                    is AppUpdateUiState.Checking -> {
                                        Row(
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(12.dp)
                                        ) {
                                            CircularProgressIndicator(modifier = Modifier.size(22.dp), strokeWidth = 2.5.dp)
                                            Text("Łączenie z GitHub Releases...", style = MaterialTheme.typography.bodyMedium)
                                        }
                                    }
                                    is AppUpdateUiState.UpToDate -> {
                                        Row(
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                                        ) {
                                            Icon(Icons.Rounded.CheckCircle, contentDescription = null, tint = StatusColors.good)
                                            Text(
                                                text = "Aplikacja jest aktualna (najnowsze wydanie: ${upd.latestTag}).",
                                                style = MaterialTheme.typography.bodyMedium,
                                                color = StatusColors.good,
                                                fontWeight = FontWeight.SemiBold
                                            )
                                        }
                                        FilledTonalButton(
                                            onClick = onCheckForUpdates,
                                            shape = AppShapes.medium,
                                            modifier = Modifier.fillMaxWidth()
                                        ) {
                                            Icon(Icons.Rounded.Refresh, contentDescription = null)
                                            Spacer(modifier = Modifier.width(6.dp))
                                            Text("Sprawdź ponownie")
                                        }
                                    }
                                    is AppUpdateUiState.UpdateAvailable -> {
                                        val rel = upd.release
                                        Text(
                                            text = "Nowa wersja dostępna: ${rel.releaseTitle} (${rel.tagName})",
                                            style = MaterialTheme.typography.titleMedium,
                                            fontWeight = FontWeight.Bold,
                                            color = StatusColors.info
                                        )
                                        if (rel.apkSizeBytes > 0L) {
                                            Text(
                                                text = "Plik: ${rel.apkName} · ${formatCacheSize(rel.apkSizeBytes)}",
                                                style = MaterialTheme.typography.labelMedium,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant
                                            )
                                        }
                                        if (rel.changelog.isNotBlank()) {
                                            Surface(
                                                shape = AppShapes.medium,
                                                color = MaterialTheme.colorScheme.surfaceContainerHigh,
                                                modifier = Modifier.fillMaxWidth()
                                            ) {
                                                Text(
                                                    text = rel.changelog.take(650),
                                                    style = MaterialTheme.typography.bodyMedium,
                                                    color = MaterialTheme.colorScheme.onSurface,
                                                    modifier = Modifier.padding(12.dp)
                                                )
                                            }
                                        }
                                        Button(
                                            onClick = { onDownloadUpdate(rel) },
                                            shape = AppShapes.medium,
                                            modifier = Modifier.fillMaxWidth().height(48.dp)
                                        ) {
                                            Icon(Icons.Rounded.Download, contentDescription = null)
                                            Spacer(modifier = Modifier.width(8.dp))
                                            Text("Pobierz i zainstaluj ${rel.tagName}")
                                        }
                                    }
                                    is AppUpdateUiState.Downloading -> {
                                        Text(
                                            text = "Pobieranie ${upd.release.tagName} (${(upd.progress * 100).toInt()}%)...",
                                            style = MaterialTheme.typography.titleMedium,
                                            fontWeight = FontWeight.SemiBold,
                                            color = MaterialTheme.colorScheme.primary
                                        )
                                        LinearProgressIndicator(
                                            progress = { upd.progress.coerceIn(0f, 1f) },
                                            modifier = Modifier.fillMaxWidth().height(8.dp).clip(AppShapes.pill)
                                        )
                                        Text(
                                            text = "${formatCacheSize(upd.downloadedBytes)} / ${formatCacheSize(upd.totalBytes)}",
                                            style = MaterialTheme.typography.labelMedium,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    }
                                    is AppUpdateUiState.ReadyToInstall -> {
                                        Row(
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                                        ) {
                                            Icon(Icons.Rounded.CheckCircle, contentDescription = null, tint = StatusColors.good)
                                            Text(
                                                text = "Pobrano ${upd.release.tagName} (${formatCacheSize(upd.apkFile.length())}) — gotowe do instalacji!",
                                                style = MaterialTheme.typography.bodyMedium,
                                                color = StatusColors.good,
                                                fontWeight = FontWeight.SemiBold
                                            )
                                        }
                                        Button(
                                            onClick = { onInstallUpdate(upd.apkFile) },
                                            shape = AppShapes.medium,
                                            modifier = Modifier.fillMaxWidth().height(48.dp)
                                        ) {
                                            Icon(Icons.Rounded.SystemUpdate, contentDescription = null)
                                            Spacer(modifier = Modifier.width(8.dp))
                                            Text("Zainstaluj aktualizację teraz")
                                        }
                                    }
                                    is AppUpdateUiState.Error -> {
                                        Text(
                                            text = upd.message,
                                            style = MaterialTheme.typography.bodyMedium,
                                            color = MaterialTheme.colorScheme.error
                                        )
                                        FilledTonalButton(
                                            onClick = onCheckForUpdates,
                                            shape = AppShapes.medium,
                                            modifier = Modifier.fillMaxWidth()
                                        ) {
                                            Icon(Icons.Rounded.Refresh, contentDescription = null)
                                            Spacer(modifier = Modifier.width(6.dp))
                                            Text("Spróbuj ponownie")
                                        }
                                    }
                                }

                                OutlinedButton(
                                    onClick = onOpenGitHubReleases,
                                    shape = AppShapes.medium,
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    Icon(Icons.AutoMirrored.Rounded.OpenInNew, contentDescription = null, modifier = Modifier.size(18.dp))
                                    Spacer(modifier = Modifier.width(6.dp))
                                    Text("Otwórz wydania na GitHub w przeglądarce")
                                }
                            }
                            DiagnosticsCard()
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
internal fun SettingsHubCategoryCard(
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
        shape = AppShapes.large,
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
                    .clip(AppShapes.medium)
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
internal fun SettingsGroupCard(
    title: String,
    note: String? = null,
    content: @Composable () -> Unit
) {
    val isDark = MaterialTheme.colorScheme.background.luminance() < 0.5f
    Surface(
        shape = AppShapes.large,
        color = MaterialTheme.colorScheme.surfaceContainer,
        border = BorderStroke(
            1.dp,
            if (isDark) Color.White.copy(alpha = 0.1f) else MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f)
        ),
        modifier = Modifier.fillMaxWidth().settingsTarget(title)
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
            if (note != null) Text(note, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            content()
        }
    }
}

@Composable
internal fun SettingsSwitchRow(
    title: String,
    subtitle: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit
) {
    val haptics = LocalHapticFeedback.current
    // the whole row switches, not only the small switch at its end
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .settingsTarget(title)
            .toggleable(value = checked, role = Role.Switch) { haptics.toggled(it); onCheckedChange(it) },
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(modifier = Modifier.weight(1f).padding(end = 10.dp)) {
            Text(title, style = MaterialTheme.typography.bodyLarge)
            Text(subtitle, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Switch(checked = checked, onCheckedChange = null)
    }
}

internal fun formatCacheSize(bytes: Long): String {
    if (bytes <= 0L) return "0 KB"
    val kb = bytes / 1024.0
    if (kb < 1024.0) return String.format(Locale.US, "%.0f KB", kb)
    val mb = kb / 1024.0
    return String.format(Locale.US, "%.1f MB", mb)
}

@Composable
private fun ListenBrainzSettings(
    state: pl.radiodrive.app.data.ListenBrainzState,
    onConnect: (String) -> Unit,
    onDisconnect: () -> Unit,
    onEnabledChange: (Boolean) -> Unit,
    onFlush: () -> Unit
) {
    if (state.token.isBlank()) {
        val tokenState = rememberTextFieldState()
        val token = tokenState.text.toString().trim().take(64)
        Text(
            "Wysyłaj odsłuchane utwory z biblioteki do swojego profilu ListenBrainz (otwarta alternatywa Last.fm). " +
                "Token znajdziesz na listenbrainz.org w ustawieniach konta. Token nie trafia do kopii zapasowej.",
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        OutlinedSecureTextField(
            state = tokenState,
            label = { Text("Token użytkownika") },
            inputTransformation = InputTransformation.maxLengthTrim(80),
            modifier = Modifier.fillMaxWidth()
        )
        Button(onClick = { onConnect(token) }, enabled = token.length >= 8) { Text("Połącz") }
    } else {
        SettingsSwitchRow(
            title = "Wysyłaj odsłuchy jako ${state.userName.ifBlank { "?" }}",
            subtitle = "Utwór liczy się po połowie długości lub 4 minutach. Bez sieci odsłuchy czekają w kolejce.",
            checked = state.enabled,
            onCheckedChange = onEnabledChange
        )
        if (state.queued > 0 || state.lastError.isNotBlank()) {
            Text(
                buildString {
                    if (state.queued > 0) append("W kolejce: ${state.queued}. ")
                    append(state.lastError)
                },
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            if (state.queued > 0) OutlinedButton(onClick = onFlush) { Text("Wyślij teraz") }
            TextButton(onClick = onDisconnect) { Text("Rozłącz") }
        }
    }
}

class ProgressSyncActions(
    val createFile: () -> Unit = {},
    val pickFile: () -> Unit = {},
    val syncNow: () -> Unit = {},
    val setAuto: (Boolean) -> Unit = {},
    val disconnect: () -> Unit = {}
)

@Composable
private fun ProgressSyncSettings(extras: pl.radiodrive.app.data.ExtrasSettings, actions: ProgressSyncActions) {
    val connected = extras.syncUri.isNotBlank()
    Text(
        if (!connected) {
            "Jeden plik w Dysku Google (lub folderze synchronizowanym z innym telefonem) trzyma miejsca w audiobookach, " +
                "postęp odcinków, ulubione stacje i subskrypcje podcastów. Na pierwszym urządzeniu utwórz plik, " +
                "na kolejnych wskaż ten sam."
        } else {
            val last = if (extras.lastSyncMs > 0) {
                java.text.SimpleDateFormat("d.MM.yyyy HH:mm", java.util.Locale.forLanguageTag("pl")).format(java.util.Date(extras.lastSyncMs))
            } else "jeszcze nie było"
            "Ostatnia synchronizacja: $last" + (if (extras.lastSyncResult.isNotBlank()) "\n${extras.lastSyncResult}" else "")
        },
        style = MaterialTheme.typography.bodySmall,
        color = if (extras.lastSyncResult.startsWith("Błąd")) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant
    )
    if (connected) {
        SettingsSwitchRow(
            title = "Synchronizuj automatycznie",
            subtitle = "Przy otwarciu aplikacji i po wyjściu z niej.",
            checked = extras.syncAuto,
            onCheckedChange = actions.setAuto
        )
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
            FilledTonalButton(onClick = actions.syncNow, shape = AppShapes.medium, modifier = Modifier.weight(1f)) { Text("Synchronizuj teraz") }
            TextButton(onClick = actions.disconnect) { Text("Odłącz") }
        }
    } else {
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
            OutlinedButton(onClick = actions.createFile, shape = AppShapes.medium, modifier = Modifier.weight(1f)) { Text("Utwórz plik") }
            OutlinedButton(onClick = actions.pickFile, shape = AppShapes.medium, modifier = Modifier.weight(1f)) { Text("Wskaż istniejący") }
        }
    }
}

@Composable
private fun AutoBackupSettings(
    extras: pl.radiodrive.app.data.ExtrasSettings,
    onPickFolder: () -> Unit,
    onEnabledChange: (Boolean) -> Unit,
    onBackupNow: () -> Unit
) {
    val hasFolder = extras.autoBackupTreeUri.isNotBlank()
    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
        Column(Modifier.weight(1f)) {
            Text("Automatyczna kopia co tydzień", style = MaterialTheme.typography.bodyLarge)
            Text(
                text = when {
                    !hasFolder -> "Wskaż folder (np. na karcie SD lub w Dysku Google). Trzymane jest 5 ostatnich kopii."
                    else -> {
                        val folder = runCatching {
                            java.net.URLDecoder.decode(extras.autoBackupTreeUri.substringAfterLast('/'), "UTF-8").substringAfter(':')
                        }.getOrDefault("").ifBlank { "wybrany folder" }
                        val last = if (extras.lastAutoBackupMs > 0) {
                            java.text.SimpleDateFormat("d.MM.yyyy HH:mm", java.util.Locale.forLanguageTag("pl")).format(java.util.Date(extras.lastAutoBackupMs))
                        } else "jeszcze nie było"
                        "Folder: $folder · ostatnia: $last" +
                            (if (extras.lastAutoBackupResult.startsWith("Błąd")) "\n${extras.lastAutoBackupResult}" else "")
                    }
                },
                style = MaterialTheme.typography.bodySmall,
                color = if (extras.lastAutoBackupResult.startsWith("Błąd")) MaterialTheme.colorScheme.error
                else MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        Switch(
            checked = extras.autoBackupEnabled && hasFolder,
            onCheckedChange = { on -> if (on && !hasFolder) onPickFolder() else onEnabledChange(on) }
        )
    }
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
        OutlinedButton(onClick = onPickFolder, shape = AppShapes.medium, modifier = Modifier.weight(1f)) {
            Text(if (hasFolder) "Zmień folder" else "Wybierz folder")
        }
        if (hasFolder) {
            OutlinedButton(onClick = onBackupNow, shape = AppShapes.medium, modifier = Modifier.weight(1f)) {
                Text("Kopia teraz")
            }
        }
    }
}

/** "Zgłoś problem": the diagnostic log (device, versions, last crash, recent events) to copy or share. */
@Composable
private fun DiagnosticsCard() {
    val context = androidx.compose.ui.platform.LocalContext.current
    var preview by remember { mutableStateOf<String?>(null) }
    SettingsGroupCard("Zgłoś problem") {
        Text(
            "Gdy coś nie działa (YouTube, odświeżanie podcastów, radio), skopiuj dziennik i wklej go w zgłoszeniu. " +
                "Zawiera model telefonu, wersje i ostatnie zdarzenia aplikacji, w tym tytuły tego, co grało. Nic nie jest wysyłane samo.",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
            OutlinedButton(onClick = {
                val text = pl.radiodrive.app.util.AppLog.report(context, BuildConfig.VERSION_NAME)
                context.getSystemService(android.content.ClipboardManager::class.java)
                    ?.setPrimaryClip(android.content.ClipData.newPlainText("3DAC – diagnostyka", text))
                preview = text
            }, modifier = Modifier.weight(1f)) { Text("Kopiuj dziennik") }
            OutlinedButton(onClick = {
                val text = pl.radiodrive.app.util.AppLog.report(context, BuildConfig.VERSION_NAME)
                val send = android.content.Intent(android.content.Intent.ACTION_SEND)
                    .setType("text/plain")
                    .putExtra(android.content.Intent.EXTRA_SUBJECT, "3DAC Player – zgłoszenie problemu")
                    .putExtra(android.content.Intent.EXTRA_TEXT, text)
                pl.radiodrive.app.util.quietly { context.startActivity(android.content.Intent.createChooser(send, "Udostępnij dziennik")) }
            }, modifier = Modifier.weight(1f)) { Text("Udostępnij") }
        }
        preview?.let { text ->
            Text("Skopiowano. Ostatnie wpisy:", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.primary)
            Text(
                text.lines().takeLast(12).joinToString("\n"),
                style = MaterialTheme.typography.bodySmall.copy(fontFamily = androidx.compose.ui.text.font.FontFamily.Monospace),
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            TextButton(onClick = { pl.radiodrive.app.util.AppLog.clear(); preview = null }) { Text("Wyczyść dziennik") }
        }
    }
}
