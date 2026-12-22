package pl.radiodrive.app.ui

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import pl.radiodrive.app.ui.components.PulseMath

class MusicPulseTest {
    private val frame = 1000f / 60f
    private fun bands(low: Float, rest: Float = 0.2f) = FloatArray(16) { if (it < 4) low else rest }

    /** [seconds] of a kick drum twice a second; the bass after every frame. */
    private fun drum(m: PulseMath, seconds: Int, level: Float = 0.9f): List<Float> = (0 until seconds * 60).map { i ->
        m.step(bands(if (i % 30 < 5) level else 0.15f), frame)
        m.bass
    }

    @Test
    fun aBeatRisesAndFalls() {
        val last = drum(PulseMath(), 6).takeLast(60)
        assertTrue("${last.max()}", last.max() > 0.35f)
        assertTrue("${last.min()}", last.min() < last.max() * 0.6f)
    }

    @Test
    fun neverFlashes() {
        // no frame changes by more than a fifth, and no jump within 50 ms by more than a half
        val all = drum(PulseMath(), 6, 1f)
        all.zipWithNext().forEach { (a, b) -> assertTrue("$a -> $b", kotlin.math.abs(a - b) < 0.2f) }
        all.windowed(4).forEach { w -> assertTrue("$w", w.max() - w.min() < 0.5f) }
    }

    @Test
    fun steadyLoudMusicDoesNotGlowAllTheTime() {
        val m = PulseMath()
        repeat(60 * 12) { m.step(bands(0.8f, 0.8f), frame) }
        assertTrue("${m.bass}", m.bass < 0.35f)
    }

    @Test
    fun staysInRangeAndCalmsDown() {
        val m = PulseMath()
        repeat(200) { m.step(FloatArray(16) { 1f }, 500f); assertTrue(m.bass in 0f..1f && m.treble in 0f..1f) }
        repeat(60 * 5) { m.step(FloatArray(16), frame) }
        assertTrue(m.isStill)
        m.step(FloatArray(0), frame)
        assertEquals(0f, m.bass, 0.004f)
    }
}
