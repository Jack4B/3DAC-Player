package pl.radiodrive.app.alarm

import android.app.AlarmManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.os.Build
import androidx.core.content.ContextCompat
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import pl.radiodrive.app.MainActivity
import pl.radiodrive.app.RadioDriveApp
import pl.radiodrive.app.audio.RadioMediaService
import pl.radiodrive.app.util.quietly

object AlarmScheduler {
    const val ACTION_FIRE = "pl.radiodrive.app.alarm.FIRE"
    const val ACTION_ALARM_PLAY = "pl.radiodrive.app.alarm.PLAY"
    const val ACTION_ALARM_STOP = "pl.radiodrive.app.alarm.STOP"
    const val ACTION_ALARM_SNOOZE = "pl.radiodrive.app.alarm.SNOOZE"
    const val ACTION_FIRE_SNOOZED = "pl.radiodrive.app.alarm.FIRE_SNOOZED"
    /** [AlarmConfig.encode] to play instead of the saved one ("Wypróbuj teraz"). */
    const val EXTRA_CONFIG = "config"

    private fun fireIntent(context: Context): PendingIntent = PendingIntent.getBroadcast(
        context,
        41,
        Intent(context, AlarmReceiver::class.java).setAction(ACTION_FIRE),
        PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
    )

    private fun snoozeIntent(context: Context): PendingIntent = PendingIntent.getBroadcast(
        context,
        45,
        Intent(context, AlarmReceiver::class.java).setAction(ACTION_FIRE_SNOOZED),
        PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
    )

    /** Plays once more at [atMs]; the usual alarm stays as it is. */
    fun snooze(context: Context, atMs: Long) {
        context.getSystemService(AlarmManager::class.java)?.let { setAlarm(context, it, atMs, snoozeIntent(context)) }
    }

    fun cancelSnooze(context: Context) {
        context.getSystemService(AlarmManager::class.java)?.cancel(snoozeIntent(context))
    }

    private fun setAlarm(context: Context, am: AlarmManager, at: Long, operation: PendingIntent) {
        if (canScheduleExact(context)) {
            val show = PendingIntent.getActivity(
                context,
                42,
                Intent(context, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )
            am.setAlarmClock(AlarmManager.AlarmClockInfo(at, show), operation)
        } else {
            am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at, operation)
        }
    }

    fun canScheduleExact(context: Context): Boolean {
        val am = context.getSystemService(AlarmManager::class.java) ?: return false
        return Build.VERSION.SDK_INT < Build.VERSION_CODES.S || am.canScheduleExactAlarms()
    }

    /** (Re)schedules the alarm for its next occurrence, or cancels it. Returns the trigger time. */
    fun apply(context: Context, config: AlarmConfig, nowMs: Long = System.currentTimeMillis()): Long? {
        val am = context.getSystemService(AlarmManager::class.java) ?: return null
        val operation = fireIntent(context)
        am.cancel(operation)
        val at = AlarmConfig.nextTriggerMs(config, nowMs) ?: return null
        setAlarm(context, am, at, operation)
        return at
    }

    suspend fun reschedule(context: Context) {
        val app = context.applicationContext as RadioDriveApp
        apply(context, app.preferencesRepository.alarmFlow.first())
    }
}

/** Fires the wake-up alarm: starts playback in the media service, then schedules the next occurrence. */
class AlarmReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action != AlarmScheduler.ACTION_FIRE && intent.action != AlarmScheduler.ACTION_FIRE_SNOOZED) return
        val app = context.applicationContext as RadioDriveApp
        val pending = goAsync()
        quietly {
            ContextCompat.startForegroundService(
                context,
                Intent(context, RadioMediaService::class.java).setAction(AlarmScheduler.ACTION_ALARM_PLAY)
            )
        }
        if (intent.action == AlarmScheduler.ACTION_FIRE_SNOOZED) {
            pending.finish()
            return
        }
        app.applicationScope.launch {
            try {
                val config = app.preferencesRepository.alarmFlow.first()
                if (!config.isRepeating) app.preferencesRepository.setAlarm(config.copy(enabled = false))
                AlarmScheduler.apply(context, if (config.isRepeating) config else config.copy(enabled = false))
            } finally {
                pending.finish()
            }
        }
    }
}

/** Restores the alarm after a reboot, app update or time zone change. */
class AlarmBootReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        when (intent.action) {
            Intent.ACTION_BOOT_COMPLETED, Intent.ACTION_MY_PACKAGE_REPLACED,
            Intent.ACTION_TIMEZONE_CHANGED, Intent.ACTION_TIME_CHANGED,
            AlarmManager.ACTION_SCHEDULE_EXACT_ALARM_PERMISSION_STATE_CHANGED -> Unit
            else -> return
        }
        val app = context.applicationContext as RadioDriveApp
        val pending = goAsync()
        app.applicationScope.launch {
            try {
                AlarmScheduler.reschedule(context)
                RecordingScheduler.reschedule(context)
                PremiereScheduler.reschedule(context)
                if (intent.action == Intent.ACTION_MY_PACKAGE_REPLACED) quietly { app.updates.onReplaced() }
            } finally {
                pending.finish()
            }
        }
    }
}
