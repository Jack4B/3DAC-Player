package pl.radiodrive.app.util

import org.junit.Assert.assertEquals
import org.junit.Test

class TimeFormattersTest {

    @Test
    fun formats850MinutesAsHoursMinutesSecondsNever850Min() {
        val ms850Min = 850L * 60_000L
        assertEquals("14:10:00", TimeFormatters.formatTimestamp(ms850Min))
        assertEquals("14h 10m", TimeFormatters.formatRemainingHms(ms850Min, playbackSpeed = 1.0f))
        assertEquals("14h 10m", TimeFormatters.formatCompactRemaining(ms850Min, playbackSpeed = 1.0f))
    }

    @Test
    fun adjustsRemainingDurationByPlaybackSpeed() {
        val tenHoursMs = 10L * 3_600_000L
        // At 1.25x speed, 10h takes exactly 8h 00m 00s
        assertEquals("8h 00m", TimeFormatters.formatRemainingHms(tenHoursMs, playbackSpeed = 1.25f))
    }

    @Test
    fun formatsUnderOneHourCleanly() {
        assertEquals("4:05", TimeFormatters.formatTimestamp((4 * 60 + 5) * 1000L))
        assertEquals("42m", TimeFormatters.formatRemainingHms((42 * 60 + 18) * 1000L))
        assertEquals("7m 18s", TimeFormatters.formatRemainingHms((7 * 60 + 18) * 1000L))
        assertEquals("35s", TimeFormatters.formatRemainingHms(35_000L))
    }
}
