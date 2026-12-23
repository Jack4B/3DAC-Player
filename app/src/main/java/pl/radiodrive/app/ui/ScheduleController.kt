package pl.radiodrive.app.ui

import android.content.Intent
import androidx.core.content.ContextCompat
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import pl.radiodrive.app.RadioDriveApp
import pl.radiodrive.app.alarm.AlarmConfig
import pl.radiodrive.app.alarm.AlarmScheduler
import pl.radiodrive.app.alarm.RecordingSchedule
import pl.radiodrive.app.alarm.RecordingScheduler
import pl.radiodrive.app.audio.PlaybackEngineBridge
import pl.radiodrive.app.audio.RadioMediaService
import pl.radiodrive.app.audio.RadioRecordingState
import pl.radiodrive.app.data.AppPreferencesRepository
import pl.radiodrive.app.model.RadioStation
import pl.radiodrive.app.ui.screens.alarmSummary
import pl.radiodrive.app.util.quietly

/** The alarm clock and recording the radio, now or at a set time. */
class ScheduleController(
    private val app: RadioDriveApp,
    private val prefs: AppPreferencesRepository,
    private val scope: CoroutineScope,
    private val feedback: MutableStateFlow<String?>,
    private val station: () -> RadioStation?
) {
    val alarm: StateFlow<AlarmConfig> = prefs.alarmFlow
        .stateIn(scope, SharingStarted.WhileSubscribed(5_000), AlarmConfig())

    fun saveRecording(schedule: RecordingSchedule) {
        scope.launch {
            prefs.updateExtras { ex ->
                val exists = ex.recordings.any { it.id == schedule.id }
                ex.copy(recordings = if (exists) ex.recordings.map { if (it.id == schedule.id) schedule else it } else ex.recordings + schedule)
            }
            val next = RecordingScheduler.apply(app, prefs.extrasFlow.first().recordings)
            if (next != null && schedule.enabled) {
                val label = SimpleDateFormat("EEEE d MMM, HH:mm", Locale.forLanguageTag("pl-PL")).format(Date(next))
                feedback.value = "Najbliższe nagranie: $label"
            }
        }
    }

    fun deleteRecording(id: String) {
        scope.launch {
            prefs.updateExtras { ex -> ex.copy(recordings = ex.recordings.filterNot { it.id == id }) }
            RecordingScheduler.apply(app, prefs.extrasFlow.first().recordings)
        }
    }

    fun saveAlarm(config: AlarmConfig) {
        scope.launch {
            prefs.setAlarm(config)
            AlarmScheduler.apply(app, config)
            feedback.value = if (config.enabled) {
                "Budzik: " + alarmSummary(config)
            } else {
                "Budzik wyłączony."
            }
        }
    }

    val alarmRinging: StateFlow<Boolean> = PlaybackEngineBridge.snapshot.map { it.alarmRinging }
        .stateIn(scope, SharingStarted.WhileSubscribed(5_000), false)

    // Only while it plays, so the service is there.
    fun snoozeAlarm() { PlaybackEngineBridge.commandReceiver?.snoozeAlarm() }

    fun stopAlarm() { PlaybackEngineBridge.commandReceiver?.stopAlarm() }

    /** Plays the alarm source right away (with fade-in) so the user can check volume and station. */
    fun testAlarm(config: AlarmConfig) {
        quietly {
            ContextCompat.startForegroundService(
                app,
                Intent(app, RadioMediaService::class.java)
                    .setAction(AlarmScheduler.ACTION_ALARM_PLAY)
                    .putExtra(AlarmScheduler.EXTRA_CONFIG, config.encode())
            )
        }
    }

    val recording: StateFlow<RadioRecordingState> = app.radioRecorder.state

    fun toggleRecording() {
        val station = station()
        if (station == null && !recording.value.active) {
            feedback.value = "Najpierw włącz stację radiową."
            return
        }
        app.radioRecorder.toggle(station)
        if (recording.value.active) feedback.value = "Nagrywam ${station?.name.orEmpty()} do folderu Muzyka/3DAC Player."
    }

    init {
        scope.launch {
            app.radioRecorder.state.collect { st ->
                st.message?.let {
                    feedback.value = it
                    app.radioRecorder.clearMessage()
                }
            }
        }
    }
}
