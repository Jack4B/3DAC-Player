package pl.radiodrive.app.ui.screens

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
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Radio
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import java.util.Locale
import pl.radiodrive.app.data.ExtrasSettings
import pl.radiodrive.app.data.HomeLayout
import pl.radiodrive.app.data.ListenBrainzState
import pl.radiodrive.app.model.AdSkipAction
import pl.radiodrive.app.model.AppColorPalette
import pl.radiodrive.app.model.AppThemeMode
import pl.radiodrive.app.model.AudiobookFilter
import pl.radiodrive.app.model.CarCabinProfile
import pl.radiodrive.app.model.EqPreset
import pl.radiodrive.app.model.GlassEffects
import pl.radiodrive.app.model.MainTab
import pl.radiodrive.app.model.OfflineCategory
import pl.radiodrive.app.model.PlayerUiState
import pl.radiodrive.app.model.StartupTabChoice
import pl.radiodrive.app.system.AppUpdateUiState
import pl.radiodrive.app.system.BatteryGuardHelper
import pl.radiodrive.app.system.GitHubReleaseInfo
import pl.radiodrive.app.system.ShizukuStatusSnapshot
import pl.radiodrive.app.ui.components.backPreview
import pl.radiodrive.app.ui.components.rememberBackPreview
import pl.radiodrive.app.ui.components.toggled
import pl.radiodrive.app.ui.theme.AppShapes

enum class SettingsSection(val titlePl: String) {
    APPEARANCE("Wygląd i interfejs"),
    AUDIO("Dźwięk i korektor"),
    RADIO("Radio i pomijanie reklam"),
    PODCASTS("Podcasty i YouTube"),
    SPONSORBLOCK("SponsorBlock w YouTube"),
    LIBRARY("Biblioteka i kopie zapasowe"),
    ALARM("Budzik i minutnik snu"),
    CAR_BATTERY("Samochód i praca w tle"),
    SALON("Tryb Salon (praca przy suszarce)"),
    HEARING("Test słuchu i korekcja"),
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
    updateOptions: UpdateOptions = UpdateOptions(),
    onCheckForUpdates: () -> Unit = {},
    onDownloadUpdate: (GitHubReleaseInfo) -> Unit = {},
    onInstallUpdate: () -> Unit = {},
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
    onAskAfterSleepChange: (Boolean) -> Unit = {},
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
    extras: ExtrasSettings = ExtrasSettings(),
    onPickAutoBackupFolder: () -> Unit = {},
    onAutoBackupEnabledChange: (Boolean) -> Unit = {},
    onAutoBackupNow: () -> Unit = {},
    syncActions: ProgressSyncActions = ProgressSyncActions(),
    onTrueCrossfadeChange: (Boolean) -> Unit = {},
    onRadioTimeshiftChange: (Boolean) -> Unit = {},
    listeningStatsLabel: String = "",
    alarmLabel: String = "",
    listenBrainz: ListenBrainzState = ListenBrainzState(),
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
    onHomeLayoutChange: (HomeLayout) -> Unit = {},
    onOpenDesk: () -> Unit = {},
    initialSection: SettingsSection? = null,
    /** The title of an option there to scroll to and mark. */
    initialTarget: String? = null
) {
    val context = LocalContext.current
    val brand = remember { BatteryGuardHelper.detectBrand() }
    var activeSection by remember(initialSection) { mutableStateOf(initialSection) }
    var query by rememberSaveable { mutableStateOf("") }
    /** The title of the option opened from the search, to scroll to and mark. */
    var target by remember(initialSection, initialTarget) { mutableStateOf(initialTarget) }
    val hiddenSections = remember(salonActions, hearingActions, podcastActions) {
        setOfNotNull(
            SettingsSection.SALON.takeIf { salonActions == null },
            SettingsSection.HEARING.takeIf { hearingActions == null },
            SettingsSection.PODCASTS.takeIf { podcastActions == null },
            SettingsSection.SPONSORBLOCK.takeIf { podcastActions == null }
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
                            SettingsHub(
                                state = state,
                                alarmLabel = alarmLabel,
                                appUpdateState = appUpdateState,
                                extras = extras,
                                salonActions = salonActions,
                                hearingActions = hearingActions,
                                podcastActions = podcastActions,
                                brand = brand,
                                totalTracks = totalTracks,
                                cacheLabel = cacheLabel,
                                listeningStatsLabel = listeningStatsLabel,
                                onOpenListeningStats = onOpenListeningStats,
                                query = query,
                                onQueryChange = { query = it },
                                hiddenSections = hiddenSections,
                                onOpenSection = { activeSection = it },
                                onOpenOption = {
                                    if (it.section == null) onOpenListeningStats() else {
                                        target = it.title
                                        activeSection = it.section
                                    }
                                }
                            )
                        }
                        SettingsSection.APPEARANCE -> {
                            AppearanceSettings(
                                state = state,
                                onShowStartupIntroChange = onShowStartupIntroChange,
                                onReplayIntroNow = onReplayIntroNow,
                                onThemeModeChange = onThemeModeChange,
                                onColorPaletteChange = onColorPaletteChange,
                                onAmoledPureBlackChange = onAmoledPureBlackChange,
                                onTabOrderChange = onTabOrderChange,
                                onStartupTabChange = onStartupTabChange,
                                onDefaultMusicCategoryChange = onDefaultMusicCategoryChange,
                                onDefaultAudiobookFilterChange = onDefaultAudiobookFilterChange,
                                onGridColumnsChange = onGridColumnsChange,
                                extras = extras,
                                onGlassEffectsChange = onGlassEffectsChange,
                                onHapticsChange = onHapticsChange,
                                onMusicBackgroundChange = onMusicBackgroundChange,
                                onDeskOnChargerChange = onDeskOnChargerChange,
                                onOpenDesk = onOpenDesk,
                                onHomeLayoutChange = onHomeLayoutChange
                            )
                        }
                        SettingsSection.AUDIO -> {
                            AudioSettings(
                                state = state,
                                onOpenEqualizer = onOpenEqualizer,
                                onAutoSourceEqChange = onAutoSourceEqChange,
                                onBitPerfectDirectChange = onBitPerfectDirectChange,
                                onPsychoacousticContourChange = onPsychoacousticContourChange,
                                onPerDeviceAudioProfilesChange = onPerDeviceAudioProfilesChange,
                                onResumeLastSessionChange = onResumeLastSessionChange,
                                onAutoPlayOnStartupChange = onAutoPlayOnStartupChange,
                                onCarCompressorChange = onCarCompressorChange,
                                onLimiterChange = onLimiterChange,
                                onCrossfadeSecondsChange = onCrossfadeSecondsChange,
                                onSelectEqPreset = onSelectEqPreset,
                                onCycleRepeatMode = onCycleRepeatMode,
                                onToggleShuffle = onToggleShuffle,
                                extras = extras,
                                onTrueCrossfadeChange = onTrueCrossfadeChange
                            )
                        }
                        SettingsSection.RADIO -> {
                            RadioSettings(
                                state = state,
                                onAdSkipEnabledChange = onAdSkipEnabledChange,
                                onAcousticAdDetectionChange = onAcousticAdDetectionChange,
                                onAdSkipActionChange = onAdSkipActionChange,
                                onAdSkipSecondsChange = onAdSkipSecondsChange,
                                onAdKeywordsChange = onAdKeywordsChange,
                                onPatronUrlChange = onPatronUrlChange,
                                onFallbackFolderChange = onFallbackFolderChange,
                                onRestoreDefaultStations = onRestoreDefaultStations,
                                extras = extras,
                                onRadioTimeshiftChange = onRadioTimeshiftChange,
                                onOpenRecordings = onOpenRecordings
                            )
                        }
                        SettingsSection.LIBRARY -> {
                            LibrarySettings(
                                state = state,
                                hiddenLibraryCount = hiddenLibraryCount,
                                onFetchCoversOnlineChange = onFetchCoversOnlineChange,
                                onAudiobookAutoRewindChange = onAudiobookAutoRewindChange,
                                onAddMusicFolder = onAddMusicFolder,
                                onRemoveMusicFolder = onRemoveMusicFolder,
                                onAddAudiobookFolder = onAddAudiobookFolder,
                                onRemoveAudiobookFolder = onRemoveAudiobookFolder,
                                onRefreshAllLibraries = onRefreshAllLibraries,
                                onRestoreHiddenLibraryItems = onRestoreHiddenLibraryItems,
                                onResetMusicCoversAndRescan = onResetMusicCoversAndRescan,
                                onClearMetadataCache = onClearMetadataCache,
                                onExportBackup = onExportBackup,
                                onImportBackup = onImportBackup,
                                extras = extras,
                                onPickAutoBackupFolder = onPickAutoBackupFolder,
                                onAutoBackupEnabledChange = onAutoBackupEnabledChange,
                                onAutoBackupNow = onAutoBackupNow,
                                syncActions = syncActions,
                                listenBrainz = listenBrainz,
                                onConnectListenBrainz = onConnectListenBrainz,
                                onDisconnectListenBrainz = onDisconnectListenBrainz,
                                onListenBrainzEnabledChange = onListenBrainzEnabledChange,
                                onFlushListenBrainz = onFlushListenBrainz,
                                onOpenLibraryAudit = onOpenLibraryAudit,
                                totalTracks = totalTracks,
                                totalMusicMs = totalMusicMs,
                                totalBooksMs = totalBooksMs,
                                cacheLabel = cacheLabel
                            )
                        }
                        SettingsSection.CAR_BATTERY -> {
                            CarAndBatterySettings(
                                state = state,
                                shizukuStatus = shizukuStatus,
                                onRoadNoiseDspChange = onRoadNoiseDspChange,
                                onCarCabinProfileChange = onCarCabinProfileChange,
                                onAutoParkingBookmarkChange = onAutoParkingBookmarkChange,
                                onCarKeepScreenOnChange = onCarKeepScreenOnChange,
                                onBluetoothAutoPlayChange = onBluetoothAutoPlayChange,
                                onRefreshBatteryStatus = onRefreshBatteryStatus,
                                onRefreshShizuku = onRefreshShizuku,
                                onRequestShizukuPermission = onRequestShizukuPermission,
                                onApplyShizukuOemGuard = onApplyShizukuOemGuard,
                                onInspectShizukuAudio = onInspectShizukuAudio,
                                context = context,
                                brand = brand
                            )
                        }
                        SettingsSection.ALARM -> AlarmSettings(state, alarmLabel, onOpenAlarm, onSleepShakeExtendChange, extras.askAfterSleep, onAskAfterSleepChange)
                        SettingsSection.SALON -> {
                            if (salonActions != null) SalonSettingsSection(state, extras.salon, salonActions)
                        }
                        SettingsSection.HEARING -> {
                            if (hearingActions != null) HearingSettingsSection(state, extras.hearing, hearingActions)
                        }
                        SettingsSection.PODCASTS -> {
                            if (podcastActions != null) PodcastSettingsSection(extras, podcastActions)
                        }
                        SettingsSection.SPONSORBLOCK -> {
                            if (podcastActions != null) SponsorBlockSettingsSection(extras, podcastActions)
                        }
                        SettingsSection.UPDATES -> {
                            UpdatesSettings(
                                appUpdateState = appUpdateState,
                                settings = extras.updates,
                                options = updateOptions,
                                onCheckForUpdates = onCheckForUpdates,
                                onDownloadUpdate = onDownloadUpdate,
                                onInstallUpdate = onInstallUpdate,
                                onOpenGitHubReleases = onOpenGitHubReleases
                            )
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

class ProgressSyncActions(
    val createFile: () -> Unit = {},
    val pickFile: () -> Unit = {},
    val syncNow: () -> Unit = {},
    val setAuto: (Boolean) -> Unit = {},
    val disconnect: () -> Unit = {}
)

