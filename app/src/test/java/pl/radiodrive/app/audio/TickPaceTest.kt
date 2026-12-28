package pl.radiodrive.app.audio

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import pl.radiodrive.app.audio.playback.TickPace
import pl.radiodrive.app.data.SponsorBlock

class TickPaceTest {
    @Test
    fun relaxesOnlyWithTheScreenOffAndNothingDue() {
        assertEquals(1_000L, TickPace.delayMs(screenOn = false, exactMomentNear = false))
        assertEquals(250L, TickPace.delayMs(screenOn = false, exactMomentNear = true))
        assertEquals(250L, TickPace.delayMs(screenOn = true, exactMomentNear = false))
    }

    @Test
    fun everyNthTickKeepsItsPace() {
        // saving every 20 ticks (5 s) must not be stepped over, whatever tick the screen went off at
        for (start in 0..7) {
            var tick = start
            val seen = mutableListOf<Int>()
            repeat(130) {
                tick = TickPace.next(tick, TickPace.RELAXED_MS)
                seen += tick
            }
            assertTrue(seen.all { it % 4 == 0 })
            assertTrue(20 in seen && 40 in seen && 120 in seen && 240 in seen)
        }
        assertEquals(6, TickPace.next(5, TickPace.CLOSE_MS))
    }

    @Test
    fun listeningTimeIsWhatPassed() {
        assertEquals(1_003L, TickPace.heardMs(1_003L, heardThen = true))
        // the first look after a pause does not count the pause
        assertEquals(250L, TickPace.heardMs(3_600_000L, heardThen = false))
        assertEquals(2_000L, TickPace.heardMs(60_000L, heardThen = true))
    }

    @Test
    fun aMarkedPartAheadIsNoticed() {
        val parts = listOf(SponsorBlock.Segment(60_000L, 90_000L, "sponsor"))
        assertFalse(SponsorBlock.startsWithin(parts, 50_000L, 3_000L))
        assertTrue(SponsorBlock.startsWithin(parts, 57_000L, 3_000L))
        assertTrue(SponsorBlock.startsWithin(parts, 60_000L, 3_000L))
        assertFalse(SponsorBlock.startsWithin(parts, 95_000L, 3_000L))
        assertFalse(SponsorBlock.startsWithin(emptyList(), 0L, 3_000L))
    }
}
