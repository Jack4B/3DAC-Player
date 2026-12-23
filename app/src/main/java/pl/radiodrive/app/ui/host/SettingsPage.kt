package pl.radiodrive.app.ui.host

import android.Manifest
import android.content.pm.PackageManager
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlinx.coroutines.launch
import pl.radiodrive.app.audio.SalonListenerService
import pl.radiodrive.app.data.ExtrasSettings
import pl.radiodrive.app.data.ProgressSync
import pl.radiodrive.app.model.PlayerUiState
import pl.radiodrive.app.ui.RadioDriveViewModel
import pl.radiodrive.app.ui.screens.HearingActions
import pl.radiodrive.app.ui.screens.ProgressSyncActions
import pl.radiodrive.app.ui.screens.SalonActions
import pl.radiodrive.app.ui.screens.SettingsScreen
import pl.radiodrive.app.ui.screens.SettingsSection
import pl.radiodrive.app.ui.screens.alarmSummary

@Composable
internal fun SettingsPage(
    viewModel: RadioDriveViewModel,
    state: PlayerUiState,
    extras: ExtrasSettings,
    section: SettingsSection?,
    onAddMusicFolder: () -> Unit,
    onAddAudiobookFolder: () -> Unit,
    onOpenEqualizer: () -> Unit,
    onReplayIntro: () -> Unit,
    onOpenDesk: () -> Unit,
    onOpenStats: () -> Unit,
    onOpenAlarm: () -> Unit,
    onOpenRecordings: () -> Unit,
    onClose: () -> Unit
) {
    val context = LocalContext.current
    val cacheSizeBytes by viewModel.cacheSizeBytes.collectAsStateWithLifecycle()
    val hiddenLibraryCount by viewModel.hiddenLibraryCount.collectAsStateWithLifecycle()
    val listeningStatsLabel by viewModel.listeningStatsLabel.collectAsStateWithLifecycle()
    val shizukuStatus by viewModel.shizukuStatus.collectAsStateWithLifecycle()
    val appUpdateState by viewModel.appUpdateState.collectAsStateWithLifecycle()
    val alarmConfig by viewModel.alarm.collectAsStateWithLifecycle()
    val listenBrainzState by viewModel.listenBrainz.collectAsStateWithLifecycle()
    val setRoadNoise = rememberRoadNoiseSwitch(viewModel)
    val salonActions = remember {
        SalonActions(
            update = viewModel::updateSalon,
            openCalibration = viewModel::openSalonCalibration,
            calibration = viewModel.salonCalibration,
            saveCalibration = viewModel::saveSalonCalibration,
            deleteProfile = viewModel::deleteSalonProfile,
            startListening = { SalonListenerService.start(context) }
        )
    }
    val hearingActions = remember {
        HearingActions(
            update = viewModel::updateHearing,
            openTest = viewModel::openHearingTest,
            test = viewModel.hearingTest,
            saveTest = viewModel::saveHearingTest,
            deleteProfile = viewModel::deleteHearingProfile
        )
    }
    val podcastActions = remember(viewModel) { podcastSettingsActions(viewModel.podcastCenter) }
    val backupExportLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("application/json")
    ) { uri -> if (uri != null) viewModel.backup.exportBackup(uri) }
    val backupImportLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri -> if (uri != null) viewModel.backup.importBackup(uri) }
    val autoBackupFolderLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocumentTree()
    ) { uri -> if (uri != null) viewModel.backup.setAutoBackupFolder(uri) }
    val syncCreateLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("application/json")
    ) { uri -> if (uri != null) viewModel.backup.setSyncFile(uri) }
    val syncPickLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri -> if (uri != null) viewModel.backup.setSyncFile(uri) }
    val syncActions = remember(viewModel) {
        ProgressSyncActions(
            createFile = { syncCreateLauncher.launch(ProgressSync.FILE_NAME) },
            pickFile = { syncPickLauncher.launch(arrayOf("application/json", "text/plain", "application/octet-stream")) },
            syncNow = { viewModel.backup.syncProgressNow() },
            setAuto = viewModel.backup::setSyncAuto,
            disconnect = viewModel.backup::disconnectSync
        )
    }
    val bluetoothPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { }
    SettingsScreen(
        state = state,
        cacheSizeBytes = cacheSizeBytes,
        hiddenLibraryCount = hiddenLibraryCount,
        shizukuStatus = shizukuStatus,
        appUpdateState = appUpdateState,
        onClose = onClose,
        onOpenEqualizer = onOpenEqualizer,
        onShowStartupIntroChange = viewModel.settings::setShowStartupIntro,
        onReplayIntroNow = onReplayIntro,
        onRoadNoiseDspChange = setRoadNoise,
        onCarCabinProfileChange = viewModel.settings::setCarCabinProfile,
        onCheckForUpdates = viewModel::checkForAppUpdates,
        onDownloadUpdate = viewModel::downloadAppUpdate,
        onInstallUpdate = viewModel::installDownloadedUpdate,
        onOpenGitHubReleases = viewModel::openGitHubReleasesPage,
        onAutoSourceEqChange = viewModel.settings::setAutoSourceEqEnabled,
        onBitPerfectDirectChange = viewModel.settings::setBitPerfectDirect,
        onPsychoacousticContourChange = viewModel.settings::setPsychoacousticContourEnabled,
        onPerDeviceAudioProfilesChange = viewModel.settings::setPerDeviceAudioProfilesEnabled,
        onResumeLastSessionChange = viewModel.settings::setResumeLastSessionOnStart,
        onAutoPlayOnStartupChange = viewModel.settings::setAutoPlayOnStartup,
        onCarCompressorChange = viewModel.settings::setCarCompressorEnabled,
        onLimiterChange = viewModel.settings::setLimiterEnabled,
        onAutoParkingBookmarkChange = viewModel.settings::setAutoParkingBookmarkEnabled,
        onSleepShakeExtendChange = viewModel.settings::setSleepShakeExtend,
        onAskAfterSleepChange = viewModel.settings::setAskAfterSleep,
        onCrossfadeSecondsChange = viewModel.settings::setCrossfadeSeconds,
        onTrueCrossfadeChange = viewModel.settings::setTrueCrossfade,
        onRadioTimeshiftChange = viewModel.settings::setRadioTimeshift,
        onSelectEqPreset = viewModel.settings::applyEqPreset,
        onCycleRepeatMode = viewModel::cycleRepeatMode,
        onToggleShuffle = { viewModel.setShuffleOffline(!state.settings.shuffleOffline) },
        onThemeModeChange = viewModel.settings::setThemeMode,
        onColorPaletteChange = viewModel.settings::setColorPalette,
        onAmoledPureBlackChange = viewModel.settings::setAmoledPureBlack,
        onGlassEffectsChange = viewModel.settings::setGlassEffects,
        onHapticsChange = viewModel.settings::setHaptics,
        onMusicBackgroundChange = viewModel.settings::setMusicBackground,
        onDeskOnChargerChange = viewModel.settings::setDeskOnCharger,
        onHomeLayoutChange = viewModel.settings::setHomeLayout,
        onOpenDesk = onOpenDesk,
        onTabOrderChange = viewModel.settings::setTabOrder,
        onStartupTabChange = viewModel.settings::setStartupTab,
        onDefaultMusicCategoryChange = viewModel.settings::setDefaultMusicCategory,
        onDefaultAudiobookFilterChange = viewModel.settings::setDefaultAudiobookFilter,
        onGridColumnsChange = viewModel.settings::setGridColumns,
        onAdSkipEnabledChange = viewModel.settings::setAdSkipEnabled,
        onAcousticAdDetectionChange = viewModel.settings::setAcousticAdDetectionEnabled,
        onAdSkipActionChange = viewModel.settings::setAdSkipAction,
        onAdSkipSecondsChange = viewModel.settings::setAdManualSkipSeconds,
        onAdKeywordsChange = viewModel.settings::setAdKeywords,
        onPatronUrlChange = viewModel.settings::setPatron357Url,
        onFallbackFolderChange = viewModel.settings::setFallbackFolderUri,
        onCarKeepScreenOnChange = viewModel.settings::setCarModeKeepScreenOn,
        onBluetoothAutoPlayChange = { enabled ->
            if (enabled && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                val granted = ContextCompat.checkSelfPermission(
                    context,
                    Manifest.permission.BLUETOOTH_CONNECT
                ) == PackageManager.PERMISSION_GRANTED
                if (!granted) {
                    bluetoothPermissionLauncher.launch(Manifest.permission.BLUETOOTH_CONNECT)
                }
            }
            viewModel.settings.setBluetoothAutoPlay(enabled)
        },
        onFetchCoversOnlineChange = viewModel.settings::setFetchCoversOnline,
        onAudiobookAutoRewindChange = viewModel.settings::setAudiobookAutoRewindSec,
        onAddMusicFolder = onAddMusicFolder,
        onRemoveMusicFolder = viewModel::removeFolderUri,
        onAddAudiobookFolder = onAddAudiobookFolder,
        onRemoveAudiobookFolder = viewModel::removeAudiobookFolderUri,
        onRestoreDefaultStations = viewModel::restoreDefaultStations,
        onRefreshAllLibraries = {
            viewModel.refreshMusicLibrary()
            viewModel.refreshAudiobooksLibrary()
        },
        onRestoreHiddenLibraryItems = viewModel::restoreHiddenLibraryItems,
        onResetMusicCoversAndRescan = viewModel.covers::resetAllMusicCoversAndRescan,
        onClearMetadataCache = viewModel::clearOnlineMetadataCaches,
        onExportBackup = {
            val stamp = SimpleDateFormat("yyyy-MM-dd", Locale.US).format(Date())
            backupExportLauncher.launch("3DAC-Player-kopia-$stamp.json")
        },
        listeningStatsLabel = listeningStatsLabel,
        onOpenListeningStats = onOpenStats,
        alarmLabel = alarmSummary(alarmConfig),
        onOpenAlarm = onOpenAlarm,
        onOpenRecordings = onOpenRecordings,
        onOpenLibraryAudit = viewModel::runLibraryAudit,
        listenBrainz = listenBrainzState,
        onConnectListenBrainz = viewModel::connectListenBrainz,
        onDisconnectListenBrainz = viewModel::disconnectListenBrainz,
        onListenBrainzEnabledChange = viewModel::setListenBrainzEnabled,
        onFlushListenBrainz = viewModel::flushListenBrainz,
        onImportBackup = { backupImportLauncher.launch(arrayOf("application/json", "text/plain", "application/octet-stream")) },
        extras = extras,
        onPickAutoBackupFolder = { autoBackupFolderLauncher.launch(null) },
        onAutoBackupEnabledChange = viewModel.settings::setAutoBackupEnabled,
        onAutoBackupNow = viewModel.backup::runAutoBackupNow,
        syncActions = syncActions,
        onRefreshBatteryStatus = viewModel::refreshBatteryStatus,
        onRefreshShizuku = viewModel::refreshShizukuStatus,
        onRequestShizukuPermission = viewModel::requestShizukuPermission,
        onApplyShizukuOemGuard = viewModel::applyOemGuardWithShizuku,
        onInspectShizukuAudio = viewModel::inspectAudioOutputWithShizuku,
        salonActions = salonActions,
        hearingActions = hearingActions,
        podcastActions = podcastActions,
        initialSection = section
    )
}
