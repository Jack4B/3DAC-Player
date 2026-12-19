package pl.radiodrive.app.alarm

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.util.Calendar
import java.util.TimeZone

class AlarmConfigTest {
    private val tz = TimeZone.getTimeZone("Europe/Warsaw")

    private fun at(y: Int, m: Int, d: Int, h: Int, min: Int): Long = Calendar.getInstance(tz).apply {
        clear(); set(y, m - 1, d, h, min, 0)
    }.timeInMillis

    @Test
    fun weekdayAlarmSkipsWeekend() {
        // Friday 2026-12-18 08:00 -> next weekday 07:00 is Monday 2026-12-21
        val cfg = AlarmConfig(enabled = true, hour = 7, minute = 0)
        assertEquals(at(2026, 12, 21, 7, 0), AlarmConfig.nextTriggerMs(cfg, at(2026, 12, 18, 8, 0), tz))
        // Friday 06:00 -> same day
        assertEquals(at(2026, 12, 18, 7, 0), AlarmConfig.nextTriggerMs(cfg, at(2026, 12, 18, 6, 0), tz))
    }

    @Test
    fun oneOffAndDisabled() {
        val once = AlarmConfig(enabled = true, hour = 6, minute = 30, days = emptySet())
        assertEquals(at(2026, 12, 20, 6, 30), AlarmConfig.nextTriggerMs(once, at(2026, 12, 19, 23, 0), tz))
        assertNull(AlarmConfig.nextTriggerMs(once.copy(enabled = false), 0L, tz))
    }

    @Test
    fun dstChangeKeepsWallClock() {
        // Night of 2027-03-28 (DST starts in Poland): alarm stays at 07:00 local time
        val cfg = AlarmConfig(enabled = true, hour = 7, minute = 0, days = AlarmConfig.DAY_ORDER.toSet())
        assertEquals(at(2027, 3, 28, 7, 0), AlarmConfig.nextTriggerMs(cfg, at(2027, 3, 27, 22, 0), tz))
    }

    @Test
    fun codecRoundTrip() {
        val cfg = AlarmConfig(true, 5, 45, setOf(Calendar.SATURDAY), AlarmSource.PLAYLIST, "s", "p1", 90)
        assertEquals(cfg, AlarmConfig.decode(cfg.encode()))
        assertEquals(AlarmConfig(), AlarmConfig.decode("{bad"))
        assertEquals("Weekend", AlarmConfig.daysLabel(setOf(Calendar.SATURDAY, Calendar.SUNDAY)))
    }
}
