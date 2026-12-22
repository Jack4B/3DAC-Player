package pl.radiodrive.app.alarm

import android.app.AlarmManager
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import androidx.core.app.NotificationCompat
import androidx.core.app.ServiceCompat
import androidx.core.content.ContextCompat
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import pl.radiodrive.app.MainActivity
import pl.radiodrive.app.R
import pl.radiodrive.app.RadioDriveApp
import pl.radiodrive.app.util.quietly

/** Wakes the phone for the next scheduled radio recording. */
object RecordingScheduler {
    const val ACTION_START = "pl.radiodrive.app.rec.START"
    const val ACTION_STOP = "pl.radiodrive.app.rec.STOP"
    const val EXTRA_ID = "id"

    private fun startIntent(context: Context, id: String?): PendingIntent = PendingIntent.getBroadcast(
        context, 51,
        Intent(context, RecordingAlarmReceiver::class.java).setAction(ACTION_START).apply { if (id != null) putExtra(EXTRA_ID, id) },
        PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
    )

    /** Schedules the earliest upcoming recording (one alarm at a time); returns its start time. */
    fun apply(context: Context, schedules: List<RecordingSchedule>, nowMs: Long = System.currentTimeMillis()): Long? {
        val am = context.getSystemService(AlarmManager::class.java) ?: return null
        am.cancel(startIntent(context, null))
        val (next, at) = RecordingSchedule.nextOf(schedules, nowMs) ?: return null
        val op = startIntent(context, next.id)
        if (AlarmScheduler.canScheduleExact(context)) am.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at, op)
        else am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at, op)
        return at
    }

    suspend fun reschedule(context: Context) {
        val app = context.applicationContext as RadioDriveApp
        apply(context, app.preferencesRepository.extrasFlow.first().recordings)
    }
}

/** Starts the recording service at the scheduled time and arms the next schedule. */
class RecordingAlarmReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action != RecordingScheduler.ACTION_START) return
        val id = intent.getStringExtra(RecordingScheduler.EXTRA_ID) ?: return
        quietly {
            ContextCompat.startForegroundService(
                context,
                Intent(context, RecordingService::class.java).setAction(RecordingScheduler.ACTION_START).putExtra(RecordingScheduler.EXTRA_ID, id)
            )
        }
        val app = context.applicationContext as RadioDriveApp
        val pending = goAsync()
        app.applicationScope.launch {
            try {
                // A one-off schedule is used up; switch it off so it does not fire again next week.
                app.preferencesRepository.updateExtras { ex ->
                    ex.copy(recordings = ex.recordings.map { if (it.id == id && !it.isRepeating) it.copy(enabled = false) else it })
                }
                // Arm the next one, a minute ahead so this one is not picked again.
                RecordingScheduler.apply(context, app.preferencesRepository.extrasFlow.first().recordings, System.currentTimeMillis() + 60_000L)
            } finally {
                pending.finish()
            }
        }
    }
}

/**
 * Runs one scheduled recording in the foreground (the phone may be locked and the app closed),
 * using the app's radio recorder, and stops after the planned duration.
 */
class RecordingService : Service() {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private var job: Job? = null

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val app = application as RadioDriveApp
        if (intent?.action == RecordingScheduler.ACTION_STOP) {
            app.radioRecorder.stop()
            stopSelf()
            return START_NOT_STICKY
        }
        if (!startInForeground(getString(R.string.rec_starting))) {
            stopSelf()
            return START_NOT_STICKY
        }
        val id = intent?.getStringExtra(RecordingScheduler.EXTRA_ID)
        if (job?.isActive == true || id == null) return START_NOT_STICKY
        job = scope.launch {
            val schedule = app.preferencesRepository.extrasFlow.first().recordings.firstOrNull { it.id == id }
            if (schedule == null) {
                stopSelf()
                return@launch
            }
            val durationMs = schedule.durationMin * 60_000L
            if (!app.radioRecorder.start(schedule.stationName, schedule.streamUrl, durationMs)) {
                notifyResult(getString(R.string.rec_busy, schedule.stationName))
                stopSelf()
                return@launch
            }
            updateNotification(getString(R.string.rec_running, schedule.stationName, schedule.durationMin))
            val started = System.currentTimeMillis()
            while (app.radioRecorder.state.value.active && System.currentTimeMillis() - started < durationMs + 30_000L) delay(1_000L)
            app.radioRecorder.stop()
            delay(500L)
            app.radioRecorder.state.value.message?.let { notifyResult(it) }
            stopSelf()
        }
        return START_NOT_STICKY
    }

    private fun startInForeground(text: String): Boolean = try {
        val type = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC else 0
        ServiceCompat.startForeground(this, NOTIFICATION_ID, notification(text, ongoing = true), type)
        true
    } catch (_: Exception) {
        false
    }

    private fun updateNotification(text: String) {
        quietly { getSystemService(NotificationManager::class.java)?.notify(NOTIFICATION_ID, notification(text, ongoing = true)) }
    }

    private fun notifyResult(text: String) {
        quietly { getSystemService(NotificationManager::class.java)?.notify(RESULT_ID, notification(text, ongoing = false)) }
    }

    private fun notification(text: String, ongoing: Boolean): Notification {
        getSystemService(NotificationManager::class.java)?.createNotificationChannel(
            NotificationChannel(CHANNEL_ID, getString(R.string.rec_channel), NotificationManager.IMPORTANCE_LOW)
        )
        val open = PendingIntent.getActivity(
            this, 52, Intent(this, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val b = NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_widget_play)
            .setContentTitle(getString(R.string.rec_title))
            .setContentText(text)
            .setStyle(NotificationCompat.BigTextStyle().bigText(text))
            .setContentIntent(open)
            .setOngoing(ongoing)
            .setAutoCancel(!ongoing)
            .setOnlyAlertOnce(true)
        if (ongoing) {
            val stop = PendingIntent.getService(
                this, 53, Intent(this, RecordingService::class.java).setAction(RecordingScheduler.ACTION_STOP),
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )
            b.addAction(0, getString(R.string.rec_stop), stop)
        }
        return b.build()
    }

    /** Android 15+: a data-sync service has a daily time limit; end cleanly if it is reached. */
    override fun onTimeout(startId: Int, fgsType: Int) {
        (application as RadioDriveApp).radioRecorder.stop()
        stopSelf()
    }

    override fun onDestroy() {
        scope.cancel()
        super.onDestroy()
    }

    private companion object {
        const val CHANNEL_ID = "radio_recordings"
        const val NOTIFICATION_ID = 5101
        const val RESULT_ID = 5102
    }
}
