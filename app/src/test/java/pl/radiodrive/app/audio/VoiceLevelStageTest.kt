package pl.radiodrive.app.audio

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.log10
import kotlin.math.pow
import kotlin.math.sin
import kotlin.math.sqrt

class VoiceLevelStageTest {
    private val rate = 48_000

    /** A 300 Hz "voice" at [db] RMS for [sec]; returns the output's RMS (dB) over the last second and its largest step. */
    private fun VoiceLevelStage.say(db: Double, sec: Double): Pair<Double, Double> {
        val amp = 10.0.pow(db / 20) * sqrt(2.0)
        val n = (sec * rate).toInt()
        var sum = 0.0; var step = 0.0; var last = Double.NaN
        for (i in 0 until n) {
            val y = processMono(amp * sin(2 * PI * 300 * i / rate))
            if (i >= n - rate) sum += y * y
            if (!last.isNaN()) step = maxOf(step, abs(y - last))
            last = y
        }
        return 10 * log10(sum / rate) to step
    }

    @Test
    fun quietAndLoudVoicesComeCloser() {
        val s = VoiceLevelStage().apply { configure(rate); setOn(true) }
        val quiet = s.say(-34.0, 5.0).first
        val loud = s.say(-14.0, 5.0).first
        assertTrue("quiet $quiet", quiet in -25.0..-20.0)
        assertTrue("loud $loud", loud in -20.0..-16.0)
        assertTrue("20 dB apart before, ${loud - quiet} after", loud - quiet < 7.0)
    }

    @Test
    fun pausesAreNotPulledUp() {
        val s = VoiceLevelStage().apply { configure(rate); setOn(true) }
        s.say(-18.0, 4.0) // an ordinary voice: hardly any gain
        val hiss = s.say(-60.0, 4.0).first
        assertEquals(-60.0, hiss, 1.5)
    }

    @Test
    fun noClicksAndNothingWhenOff() {
        val s = VoiceLevelStage().apply { configure(rate) }
        assertTrue(s.isIdle)
        s.setOn(true)
        // the largest step of a 300 Hz sine at that level is about amp * 2πf/rate; a click would stand out
        val (_, step) = s.say(-20.0, 3.0)
        assertTrue("step $step", step < 10.0.pow(-20.0 / 20) * sqrt(2.0) * 1.5 * 2 * PI * 300 / rate)
        s.setOn(false)
        s.say(-20.0, 1.0)
        assertTrue(s.isIdle)
    }

    @Test
    fun theCoreAppliesItToPodcastsOnly() {
        fun out(on: Boolean): Double {
            val core = SonoraAudiophileDspCore().apply { configureSampleRate(rate); updateConfig(AudiophileDspConfig(voiceLevel = on)) }
            val buf = DoubleArray(rate * 2 * 4) { i -> 10.0.pow(-34.0 / 20) * sqrt(2.0) * sin(2 * PI * 300 * (i / 2) / rate) }
            core.processStereoFrames(buf, buf.size / 2)
            return 10 * log10(buf.takeLast(rate).sumOf { it * it } / rate)
        }
        assertEquals(-34.0, out(false), 0.2)
        assertTrue(out(true) > -26.0)
    }
}
