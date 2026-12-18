package pl.radiodrive.app.ui.components

import org.junit.Assert.assertEquals
import org.junit.Test

class SeekBarMathTest {

    @Test
    fun clampsSeekPositionsCleanlyWithinBounds() {
        val dur = 51_000_000L // 14h 10m
        assertEquals(0L, SeekBarMath.clampTarget(-5_000L, dur))
        assertEquals(dur, SeekBarMath.clampTarget(dur + 10_000L, dur))
        assertEquals(123_456L, SeekBarMath.clampTarget(123_456L, dur))
    }

    @Test
    fun appliesFinePrecisionNudgesWithoutUnderflowOrOverflow() {
        val dur = 3_600_000L // 1h
        assertEquals(50_000L, SeekBarMath.applyNudge(60_000L, -10_000L, dur))
        assertEquals(0L, SeekBarMath.applyNudge(5_000L, -60_000L, dur))
        assertEquals(dur, SeekBarMath.applyNudge(dur - 5_000L, 60_000L, dur))
    }
}
