package pl.radiodrive.app.work

import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import androidx.core.net.toUri
import androidx.documentfile.provider.DocumentFile
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import java.time.LocalDate
import java.time.LocalDateTime
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.flow.first
import pl.radiodrive.app.LaunchActions
import pl.radiodrive.app.R
import pl.radiodrive.app.RadioDriveApp
import pl.radiodrive.app.data.BackupManager
import pl.radiodrive.app.data.ListeningStats
import pl.radiodrive.app.util.quietly

/**
 * Runs a few times a day (WorkManager, survives reboots): weekly automatic backup into the folder
 * the user picked, the Sunday listening summary notification and new versions of the app.
 */
class MaintenanceWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {

    override suspend fun doWork(): Result {
        val app = applicationContext as RadioDriveApp
        quietly { autoBackup(app) }
        quietly { weeklySummary(app) }
        // last: a new version closes the app
        quietly { app.updates.runInBackground() }
        return Result.success()
    }

    private suspend fun autoBackup(app: RadioDriveApp) {
        val prefs = app.preferencesRepository
        val extras = prefs.extrasFlow.first()
        if (!extras.autoBackupEnabled || extras.autoBackupTreeUri.isBlank()) return
        val now = System.currentTimeMillis()
        if (!MaintenanceSchedule.backupDue(extras.lastAutoBackupMs, now)) return
        val result = runCatching { writeBackup(app, extras.autoBackupTreeUri) }
        prefs.updateExtras {
            it.copy(
                lastAutoBackupMs = if (result.isSuccess) now else it.lastAutoBackupMs,
                lastAutoBackupResult = result.fold(
                    onSuccess = { name -> "OK: $name" },
                    onFailure = { e -> "Błąd: ${e.localizedMessage ?: "brak dostępu do folderu"}" }
                )
            )
        }
    }

    private suspend fun weeklySummary(app: RadioDriveApp) {
        val prefs = app.preferencesRepository
        val extras = prefs.extrasFlow.first()
        if (!extras.weeklySummary) return
        val now = LocalDateTime.now()
        val key = MaintenanceSchedule.weeklySummaryKey(now, extras.lastWeeklySummaryKey) ?: return
        val text = ListeningStats.weeklySummaryPl(
            prefs.listeningStatsFlow.first(),
            prefs.listeningTopsFlow.first(),
            MaintenanceSchedule.summaryEndDate(now),
            extras.dailyGoalMin
        )
        prefs.updateExtras { it.copy(lastWeeklySummaryKey = key) }
        if (text.isBlank()) return
        notify(app, SUMMARY_NOTIFICATION_ID, "Twój tydzień w 3DAC Player", text, open = LaunchActions.openStats(app))
    }

    companion object {
        /** Writes the same JSON as the manual export into the tree; returns the file name. */
        suspend fun writeBackup(app: RadioDriveApp, treeUri: String): String {
            val tree = DocumentFile.fromTreeUri(app, treeUri.toUri())
                ?: error("Folder kopii jest niedostępny")
            if (!tree.canWrite()) error("Brak zapisu do folderu kopii — wskaż go ponownie")
            val name = MaintenanceSchedule.backupFileName(LocalDate.now())
            tree.findFile(name)?.delete()
            val file = tree.createFile("application/json", name.removeSuffix(".json"))
                ?: error("Nie można utworzyć pliku")
            val roots = app.preferencesRepository.audiobookFolderUrisFlow.first()
            BackupManager(app, app.preferencesRepository, app.libraryDatabase).exportTo(file.uri, roots)
            val existing = tree.listFiles().mapNotNull { it.name }
            MaintenanceSchedule.backupsToDelete(existing).forEach { old -> tree.findFile(old)?.delete() }
            return file.name ?: name
        }

        private const val WORK_NAME = "maintenance"
        const val SUMMARY_CHANNEL_ID = "summaries"
        private const val SUMMARY_NOTIFICATION_ID = 5301

        fun schedule(context: Context) {
            val request = PeriodicWorkRequestBuilder<MaintenanceWorker>(6, TimeUnit.HOURS).build()
            WorkManager.getInstance(context)
                .enqueueUniquePeriodicWork(WORK_NAME, ExistingPeriodicWorkPolicy.KEEP, request)
        }

        /**
         * Posts an informational notification (no-op without the notification permission).
         * [open]: where a tap leads; [play]: what its "Odtwórz" button starts.
         */
        fun notify(
            context: Context,
            id: Int,
            title: String,
            text: String,
            open: Intent,
            channelId: String = SUMMARY_CHANNEL_ID,
            channelName: String = "Podsumowania",
            play: Intent? = null
        ) {
            val nm = NotificationManagerCompat.from(context)
            if (!nm.areNotificationsEnabled()) return
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
                ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) !=
                PackageManager.PERMISSION_GRANTED
            ) return
            context.getSystemService(NotificationManager::class.java)?.createNotificationChannel(
                NotificationChannel(channelId, channelName, NotificationManager.IMPORTANCE_DEFAULT)
            )
            fun pending(intent: Intent) =
                PendingIntent.getActivity(context, id, intent, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
            val n = NotificationCompat.Builder(context, channelId)
                .setSmallIcon(R.drawable.ic_widget_play)
                .setContentTitle(title)
                .setContentText(text)
                .setStyle(NotificationCompat.BigTextStyle().bigText(text))
                .setContentIntent(pending(open))
                .setAutoCancel(true)
                .apply { if (play != null) addAction(R.drawable.ic_widget_play, "Odtwórz", pending(play)) }
                .build()
            try {
                nm.notify(id, n)
            } catch (_: SecurityException) {
            }
        }
    }
}
