package pl.radiodrive.app.ui.host

import android.content.Context
import android.content.Intent
import android.media.AudioManager
import android.os.Build
import android.provider.Settings
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.core.net.toUri
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import pl.radiodrive.app.alarm.AlarmScheduler
import pl.radiodrive.app.data.ExtrasSettings
import pl.radiodrive.app.data.UserPlaylist
import pl.radiodrive.app.model.PlayerUiState
import pl.radiodrive.app.ui.RadioDriveViewModel
import pl.radiodrive.app.ui.screens.AlarmSheet
import pl.radiodrive.app.ui.screens.RecordingScheduleSheet
import pl.radiodrive.app.util.quietly

@Composable
internal fun AlarmWindow(viewModel: RadioDriveViewModel, state: PlayerUiState, playlists: List<UserPlaylist>, onDismiss: () -> Unit) {
    val context = LocalContext.current
    val config by viewModel.schedule.alarm.collectAsStateWithLifecycle()
    AlarmSheet(
        config = config,
        stations = state.stations,
        playlists = playlists,
        exactAlarmsAllowed = AlarmScheduler.canScheduleExact(context),
        onSave = viewModel.schedule::saveAlarm,
        onTestNow = viewModel.schedule::testAlarm,
        mediaMuted = remember {
            context.getSystemService(AudioManager::class.java)
                ?.getStreamVolume(AudioManager.STREAM_MUSIC) == 0
        },
        onOpenExactAlarmSettings = { openExactAlarmSettings(context) },
        onDismiss = onDismiss
    )
}

@Composable
internal fun RecordingsWindow(viewModel: RadioDriveViewModel, state: PlayerUiState, extras: ExtrasSettings, onDismiss: () -> Unit) {
    val context = LocalContext.current
    RecordingScheduleSheet(
        schedules = extras.recordings,
        stations = state.stations,
        initialStationId = state.currentStation?.id,
        exactAlarmsAllowed = AlarmScheduler.canScheduleExact(context),
        onSave = viewModel.schedule::saveRecording,
        onDelete = viewModel.schedule::deleteRecording,
        onOpenExactAlarmSettings = { openExactAlarmSettings(context) },
        onDismiss = onDismiss
    )
}

private fun openExactAlarmSettings(context: Context) {
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
        quietly { context.startActivity(Intent(Settings.ACTION_REQUEST_SCHEDULE_EXACT_ALARM).setData("package:${context.packageName}".toUri())) }
    }
}
