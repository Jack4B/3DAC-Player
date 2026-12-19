package pl.radiodrive.app.work

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate
import java.time.LocalDateTime

class MaintenanceScheduleTest {
    private val day = 24L * 3600 * 1000

    @Test
    fun backupIsWeekly() {
        val now = 100 * day
        assertTrue(MaintenanceSchedule.backupDue(0L, now))
        assertFalse(MaintenanceSchedule.backupDue(now - 6 * day, now))
        assertTrue(MaintenanceSchedule.backupDue(now - 7 * day, now))
        assertTrue("clock moved back", MaintenanceSchedule.backupDue(now + day, now))
    }

    @Test
    fun keepsFiveNewestAutomaticBackupsOnly() {
        val names = (1..8).map { MaintenanceSchedule.backupFileName(LocalDate.of(2026, 1, it)) } + "moja-kopia.json"
        val delete = MaintenanceSchedule.backupsToDelete(names)
        assertEquals((1..3).map { MaintenanceSchedule.backupFileName(LocalDate.of(2026, 1, it)) }.sortedDescending(), delete)
    }

    @Test
    fun weeklySummaryOnSundayEveningAndCatchUpOnMonday() {
        val sunday = LocalDateTime.of(2026, 12, 20, 19, 0) // Sunday
        val key = MaintenanceSchedule.weekKey(sunday.toLocalDate())
        assertNull(MaintenanceSchedule.weeklySummaryKey(sunday.withHour(10), ""))
        assertEquals(key, MaintenanceSchedule.weeklySummaryKey(sunday, ""))
        assertNull("never twice", MaintenanceSchedule.weeklySummaryKey(sunday.withHour(22), key))
        val monday = sunday.plusDays(1)
        assertEquals("missed Sunday is caught up", key, MaintenanceSchedule.weeklySummaryKey(monday, ""))
        assertNull(MaintenanceSchedule.weeklySummaryKey(monday, key))
        assertNull(MaintenanceSchedule.weeklySummaryKey(sunday.plusDays(3), ""))
        assertEquals(sunday.toLocalDate(), MaintenanceSchedule.summaryEndDate(monday))
    }
}
