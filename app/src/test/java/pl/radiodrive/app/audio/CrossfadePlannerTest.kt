package pl.radiodrive.app.audio

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import pl.radiodrive.app.audio.CrossfadePlanner.Step
import kotlin.math.abs

class CrossfadePlannerTest {
    private val dur = 240_000L
    private val fade = 6_000L

    @Test
    fun preparesAheadThenStartsJustBeforeTheOverlap() {
        assertEquals(Step.IDLE, CrossfadePlanner.step(200_000L, dur, fade, true))
        assertEquals(Step.PREPARE, CrossfadePlanner.step(dur - fade - 5_000L, dur, fade, true))
        assertEquals(Step.START, CrossfadePlanner.step(dur - fade - 300L, dur, fade, true))
        assertEquals(Step.START, CrossfadePlanner.step(dur - 1_000L, dur, fade, true))
        assertEquals(Step.IDLE, CrossfadePlanner.step(dur, dur, fade, true))
    }

    @Test
    fun staysIdleWhenNotEligibleOrTrackTooShort() {
        assertEquals(Step.IDLE, CrossfadePlanner.step(dur - 1_000L, dur, fade, false))
        assertEquals(Step.IDLE, CrossfadePlanner.step(20_000L, 22_000L, fade, true))
        assertEquals(Step.IDLE, CrossfadePlanner.step(1_000L, 0L, fade, true))
        assertEquals(Step.IDLE, CrossfadePlanner.step(dur - 1_000L, dur, 0L, true))
    }

    @Test
    fun equalPowerCurvesKeepLoudnessConstant() {
        assertEquals(1f to 0f, CrossfadePlanner.gains(0f))
        val (o, i) = CrossfadePlanner.gains(1f)
        assertTrue(abs(o) < 1e-6f && abs(i - 1f) < 1e-6f)
        for (t in listOf(0.1f, 0.25f, 0.5f, 0.8f)) {
            val (out, inc) = CrossfadePlanner.gains(t)
            assertEquals(1f, out * out + inc * inc, 1e-5f)
        }
        assertEquals(CrossfadePlanner.gains(1f), CrossfadePlanner.gains(3f))
    }
}
