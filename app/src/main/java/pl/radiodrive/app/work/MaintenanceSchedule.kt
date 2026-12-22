package pl.radiodrive.app.work

import java.time.DayOfWeek
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.temporal.IsoFields
import java.time.temporal.TemporalAdjusters

/** Pure scheduling rules of [MaintenanceWorker] (kept apart for unit tests). */
object MaintenanceSchedule {
    const val BACKUP_INTERVAL_MS = 7L * 24 * 3600 * 1000
    const val BACKUP_PREFIX = "3DAC-kopia-"
    const val BACKUPS_TO_KEEP = 5

    fun backupDue(lastBackupMs: Long, nowMs: Long): Boolean =
        lastBackupMs <= 0L || nowMs - lastBackupMs >= BACKUP_INTERVAL_MS || lastBackupMs > nowMs

    fun backupFileName(date: LocalDate): String = "$BACKUP_PREFIX$date.json"

    /** Older automatic backups to delete so only the newest [keep] remain (other files are left alone). */
    fun backupsToDelete(fileNames: List<String>, keep: Int = BACKUPS_TO_KEEP): List<String> =
        fileNames.filter { it.startsWith(BACKUP_PREFIX) && it.endsWith(".json") }
            .sortedDescending()
            .drop(keep)

    fun weekKey(date: LocalDate): String =
        "%d-W%02d".format(date.get(IsoFields.WEEK_BASED_YEAR), date.get(IsoFields.WEEK_OF_WEEK_BASED_YEAR))

    /**
     * The week whose summary should be shown now, or null: Sunday from 18:00 shows the current
     * week; Monday and Tuesday catch up on a missed Sunday. Never the same week twice.
     */
    fun weeklySummaryKey(now: LocalDateTime, lastShownKey: String): String? {
        val key = when (now.dayOfWeek) {
            DayOfWeek.SUNDAY -> if (now.hour >= 18) weekKey(now.toLocalDate()) else null
            DayOfWeek.MONDAY, DayOfWeek.TUESDAY -> weekKey(now.toLocalDate().minusWeeks(1))
            else -> null
        } ?: return null
        return key.takeIf { it != lastShownKey }
    }

    /** The day the summary covers: the Sunday of that week (7 days ending there). */
    fun summaryEndDate(now: LocalDateTime): LocalDate {
        val d = now.toLocalDate()
        return if (d.dayOfWeek == DayOfWeek.SUNDAY) d else d.with(TemporalAdjusters.previous(DayOfWeek.SUNDAY))
    }
}
