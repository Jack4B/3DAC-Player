package pl.radiodrive.app.audio

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.PI
import kotlin.math.sin

class AcousticAdClassifierTest {

    @Test
    fun detectsCommercialSpotCutsAndRecoversOnSustainedMusic() {
        val classifier = AcousticAdClassifier()
        var triggeredAdStart = false

        // Simulate 3 heavily compressed voiceover spots separated by 300ms micro-silences
        for (spot in 0 until 4) {
            // 300ms micro-silence gap between spots
            repeat(3) {
                classifier.onWindowMetrics(100L, rmsDb = -52.0, peakDb = -46.0, zeroCrossingRate = 0.01)
            }
            // 4s loud brickwalled ad voiceover (high RMS, low crest factor, speech ZCR)
            repeat(40) {
                val sig = classifier.onWindowMetrics(100L, rmsDb = -10.5, peakDb = -2.5, zeroCrossingRate = 0.14)
                if (sig == AdSignal.AD_START) triggeredAdStart = true
            }
        }
        assertTrue("Expected acoustic classifier to trigger AD_START on compressed spot sequence", triggeredAdStart)

        // Now simulate 40s of uninterrupted music (no micro-silence spot cuts)
        var triggeredAdEnd = false
        repeat(400) {
            val sig = classifier.onWindowMetrics(100L, rmsDb = -15.0, peakDb = -1.5, zeroCrossingRate = 0.06)
            if (sig == AdSignal.AD_END) triggeredAdEnd = true
        }
        assertTrue("Expected acoustic classifier to recover with AD_END on sustained music", triggeredAdEnd)
    }

    @Test
    fun doesNotFalseTriggerOnContinuousDynamicMusic() {
        val classifier = AcousticAdClassifier()
        repeat(500) {
            val sig = classifier.onWindowMetrics(100L, rmsDb = -16.0, peakDb = -1.0, zeroCrossingRate = 0.05)
            assertEquals(AdSignal.NEUTRAL, sig)
        }
    }

    @Test
    fun computesAccuratePcm16RmsAndPeakMetrics() {
        val samples = ShortArray(4410) { i ->
            (sin(2.0 * PI * 440.0 * i / 44100.0) * 16384.0).toInt().toShort()
        }
        val (rmsDb, peakDb, zcr) = AcousticAdClassifier.computePcm16Metrics(samples, samples.size, 1)
        // Half-scale sine wave: peak ~ -6 dBFS, RMS ~ -9 dBFS
        assertTrue(peakDb in -6.5..-5.5)
        assertTrue(rmsDb in -9.5..-8.5)
        assertTrue(zcr > 0.01)
    }
}
