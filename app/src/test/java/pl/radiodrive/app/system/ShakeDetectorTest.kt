package pl.radiodrive.app.system

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ShakeDetectorTest {
    private val strong = 30f

    @Test
    fun twoPeaksInWindowIsShake() {
        val d = ShakeDetector()
        assertFalse(d.onSample(strong, 0f, 0f, 1_000))
        assertTrue(d.onSample(-strong, 0f, 0f, 1_300))
    }

    @Test
    fun singlePeakOrSlowPeaksIgnored() {
        val d = ShakeDetector()
        assertFalse(d.onSample(9.8f, 0f, 0f, 0))
        assertFalse(d.onSample(strong, 0f, 0f, 1_000))
        assertFalse(d.onSample(strong, 0f, 0f, 3_000))
    }

    @Test
    fun cooldownAfterShake() {
        val d = ShakeDetector()
        d.onSample(strong, 0f, 0f, 1_000)
        assertTrue(d.onSample(strong, 0f, 0f, 1_300))
        assertFalse(d.onSample(strong, 0f, 0f, 1_600))
        assertFalse(d.onSample(strong, 0f, 0f, 1_900))
    }
}
