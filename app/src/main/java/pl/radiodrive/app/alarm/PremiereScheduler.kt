package pl.radiodrive.app.alarm

import android.app.AlarmManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import pl.radiodrive.app.LaunchActions
import pl.radiodrive.app.RadioDriveApp
import pl.radiodrive.app.data.PodcastFeed
import pl.radiodrive.app.data.PremiereReminder
import pl.radiodrive.app.data.Premieres
import pl.radiodrive.app.work.MaintenanceWorker

/** Tells about the premieres and live streams with a reminder when they start. */
object PremiereScheduler {
    const val ACTION_STARTS = "pl.radiodrive.app.premiere.STARTS"
    private const val CHANNEL_ID = "premieres"
    private const val NOTIFICATION_BASE = 7_000_000

    /** Wakes the phone for the earliest one (one alarm at a time); one missed meanwhile comes at once. */
    fun apply(context: Context, reminders: List<PremiereReminder>) {
        val am = context.getSystemService(AlarmManager::class.java) ?: return
        val op = PendingIntent.getBroadcast(
            context, 54, Intent(context, PremiereReceiver::class.java).setAction(ACTION_STARTS),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        am.cancel(op)
        val at = Premieres.nextStartMs(reminders) ?: return
        if (AlarmScheduler.canScheduleExact(context)) am.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at, op)
        else am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at, op)
    }

    suspend fun reschedule(context: Context) {
        val app = context.applicationContext as RadioDriveApp
        apply(context, app.preferencesRepository.extrasFlow.first().premieres)
    }

    /** Fresh episode lists: a start moved by the channel moves its reminder. */
    suspend fun follow(app: RadioDriveApp, feeds: List<PodcastFeed>) {
        val before = app.preferencesRepository.extrasFlow.first().premieres
        if (before.isEmpty() || feeds.fold(before, Premieres::follow) == before) return
        app.preferencesRepository.updateExtras { ex -> ex.copy(premieres = feeds.fold(ex.premieres, Premieres::follow)) }
        reschedule(app)
    }

    /** Announces what has started, puts it on "Do posłuchania" when asked to, and waits for the next one. */
    suspend fun onTime(app: RadioDriveApp, nowMs: Long = System.currentTimeMillis()) {
        val due = Premieres.due(app.preferencesRepository.extrasFlow.first().premieres, nowMs)
        app.preferencesRepository.updateExtras { ex ->
            val queue = if (ex.premiereToQueue) due.fold(ex.podcastQueue, Premieres::toFront) else ex.podcastQueue
            ex.copy(premieres = ex.premieres - due.toSet(), podcastQueue = queue)
        }
        due.filterNot { Premieres.isTooLate(it, nowMs) }.forEach { r ->
            val id = NOTIFICATION_BASE + (r.audioUrl.hashCode() and 0xFFFFF)
            val item = r.toQueued()
            val play = LaunchActions.playEpisode(app, item.subscription, item.episode, id)
            MaintenanceWorker.notify(app, id, "Zaczyna się: ${r.title}", r.podcast, open = play, channelId = CHANNEL_ID, channelName = "Premiery i transmisje")
        }
        reschedule(app)
    }
}

class PremiereReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action != PremiereScheduler.ACTION_STARTS) return
        val app = context.applicationContext as RadioDriveApp
        val pending = goAsync()
        app.applicationScope.launch {
            try {
                PremiereScheduler.onTime(app)
            } finally {
                pending.finish()
            }
        }
    }
}
