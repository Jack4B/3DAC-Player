package pl.radiodrive.app.ui.host

import android.Manifest
import android.content.pm.PackageManager
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import kotlinx.coroutines.launch
import pl.radiodrive.app.data.ExtrasSettings
import pl.radiodrive.app.model.PlayerUiState
import pl.radiodrive.app.ui.RadioDriveViewModel
import pl.radiodrive.app.ui.screens.EqualizerSheet
import pl.radiodrive.app.util.quietly

@Composable
internal fun EqualizerWindow(viewModel: RadioDriveViewModel, state: PlayerUiState, extras: ExtrasSettings, onDismiss: () -> Unit) {
    val masteringTelemetry by viewModel.masteringTelemetry.collectAsStateWithLifecycle()
    val shizukuStatus by viewModel.system.shizukuStatus.collectAsStateWithLifecycle()
    val setRoadNoise = rememberRoadNoiseSwitch(viewModel)
    // The device is captured when the picker opens, so switching headphones meanwhile changes nothing.
    var pendingAutoEqDevice by rememberSaveable { mutableStateOf("") }
    val autoEqLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri -> if (uri != null && pendingAutoEqDevice.isNotBlank()) viewModel.settings.importAutoEq(uri, pendingAutoEqDevice) }
    EqualizerSheet(
        settings = state.settings,
        audioFormat = state.audioFormat,
        masteringTelemetry = masteringTelemetry,
        activeVehicleSpeedKmh = state.activeVehicleSpeedKmh,
        roadSubBassBoostDb = state.roadSubBassBoostDb,
        roadVocalBoostDb = state.roadVocalBoostDb,
        outputRoute = shizukuStatus.outputRoute,
        activeDeviceProfileLabel = state.activeDeviceProfileLabel,
        activeDeviceKey = state.activeDeviceKey,
        autoEqProfiles = extras.autoEqByDevice,
        onImportAutoEq = {
            pendingAutoEqDevice = state.activeDeviceKey
            quietly { autoEqLauncher.launch(arrayOf("text/plain", "text/*", "application/octet-stream")) }
        },
        onRemoveAutoEq = viewModel.settings::removeAutoEq,
        onDismiss = onDismiss,
        onToggleBitPerfect = viewModel.settings::setBitPerfectDirect,
        onToggleEq = viewModel.settings::setEqEnabled,
        onSelectPreset = viewModel.settings::applyEqPreset,
        onChangeBands = viewModel.settings::setEqCustomBands,
        onChangeBassBoost = viewModel.settings::setBassBoostStrength,
        onToggleAutoHeadroom = viewModel.settings::setAutoHeadroomEnabled,
        onTogglePsychoacousticContour = viewModel.settings::setPsychoacousticContourEnabled,
        onToggleRoadNoiseDsp = setRoadNoise,
        onSelectCarCabinProfile = viewModel.settings::setCarCabinProfile,
        onChangeSimulatedSpeedKmh = viewModel.settings::setSimulatedSpeedKmh,
        onChangeStereoWidth = viewModel.settings::setStereoWidthPercent,
        onToggleCrossfeed = viewModel.settings::setCrossfeedEnabled,
        onSelectReplayGainMode = viewModel.settings::setReplayGainMode,
        onChangeReplayGainPreamp = viewModel.settings::setReplayGainPreampDb,
        onChangeTubeWarmth = viewModel.settings::setTubeWarmthPercent,
        onToggleCarCompressor = viewModel.settings::setCarCompressorEnabled,
        onToggleLimiter = viewModel.settings::setLimiterEnabled,
        onRefreshOutputRoute = viewModel.system::inspectAudioOutput
    )
}

/** Switches "Dopasowanie do szumu jazdy", asking for the location it needs. */
@Composable
internal fun rememberRoadNoiseSwitch(viewModel: RadioDriveViewModel): (Boolean) -> Unit {
    val context = LocalContext.current
    val locationPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { granted ->
        if (granted) {
            viewModel.refreshGpsRoadNoiseTracker()
            viewModel.showFeedback("Dopasowanie do szumu jazdy włączone.")
        } else {
            viewModel.showFeedback("Brak uprawnień GPS — dopasowanie do szumu jazdy wypróbujesz suwakiem prędkości w Korektorze.")
        }
    }
    return { enabled ->
        if (enabled) {
            val hasFine = ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.ACCESS_FINE_LOCATION
            ) == PackageManager.PERMISSION_GRANTED
            val hasCoarse = ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.ACCESS_COARSE_LOCATION
            ) == PackageManager.PERMISSION_GRANTED
            if (!hasFine && !hasCoarse) {
                locationPermissionLauncher.launch(Manifest.permission.ACCESS_FINE_LOCATION)
            }
        }
        viewModel.setRoadNoiseDspEnabled(enabled)
    }
}
