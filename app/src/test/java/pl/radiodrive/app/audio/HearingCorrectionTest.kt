package pl.radiodrive.app.audio

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import pl.radiodrive.app.data.ExtrasSettings
import pl.radiodrive.app.data.HearingCorrection
import pl.radiodrive.app.data.HearingProfile
import pl.radiodrive.app.data.HearingSettings
import pl.radiodrive.app.data.SalonMode
import pl.radiodrive.app.ui.HearingTestController
import pl.radiodrive.app.ui.HearingTestState
import pl.radiodrive.app.ui.HearingTestStep
import kotlin.math.PI
import kotlin.math.log10
import kotlin.math.sin
import kotlin.math.sqrt

class HearingCorrectionTest {
    private val iso = SalonMode.isoThresholdDb

    /** Thresholds that follow the normal curve exactly, shifted by [offset] and [extra] dB per band. */
    private fun ear(offset: Double, extra: Map<Int, Double> = emptyMap()) =
        List(SalonMode.BAND_COUNT) { iso[it] - 80.0 + offset + (extra[it] ?: 0.0) }

    @Test
    fun evenHearingNeedsNoCorrection() {
        val p = HearingProfile(ear(0.0), ear(2.0)) // 2 dB is inside the dead zone
        assertNull(HearingCorrection.dspTarget(p, 100))
        assertTrue(HearingCorrection.summary(p).contains("wyrównany"))
    }

    @Test
    fun highFrequencyLossAndWeakerEarAreLifted() {
        // Left ear: 20 dB worse at 4 and 6 kHz. Right ear: 10 dB worse everywhere.
        val p = HearingProfile(ear(0.0, mapOf(5 to 20.0, 6 to 20.0)), ear(10.0))
        val (lossL, lossR) = HearingCorrection.relativeLossDb(p)
        assertEquals(20.0, lossL[5], 1e-9)
        assertEquals(0.0, lossL[0], 1e-9)
        assertEquals(10.0, lossR[0], 1e-9)
        val bL = HearingCorrection.targetBoostsDb(lossL, 100)
        val bR = HearingCorrection.targetBoostsDb(lossR, 100)
        assertEquals((20.0 - HearingCorrection.DEAD_ZONE_DB) * 0.5, bL[5], 1e-9)
        assertEquals(0.0, bL[0], 1e-9)
        assertEquals((10.0 - HearingCorrection.DEAD_ZONE_DB) * 0.5, bR[2], 1e-9)
        // Capped.
        assertEquals(HearingCorrection.MAX_BOOST_DB, HearingCorrection.targetBoostsDb(doubleArrayOf(80.0), 150)[0], 1e-9)

        val t = HearingCorrection.dspTarget(p, 100)!!
        assertTrue(t.trimDb < 0.0)
        assertEquals(-5.0, HearingCorrection.earImbalanceDb(p), 1e-9)
        assertTrue(HearingCorrection.summary(p).contains("Prawe ucho"))
    }

    @Test
    fun settingsRoundTrip() {
        val p = HearingProfile(ear(0.0), ear(5.0), 42L)
        val s = HearingSettings(enabled = true, strengthPercent = 75, profiles = mapOf("BT:Soundcore" to p, "bad" to HearingProfile(listOf(1.0), listOf(2.0))))
        val back = ExtrasSettings.decode(ExtrasSettings(hearing = s).encode()).hearing
        assertEquals(true, back.enabled)
        assertEquals(75, back.strengthPercent)
        assertEquals(p, back.profileFor("BT:Soundcore"))
        assertNull(back.profileFor("bad"))
    }

    @Test
    fun testWalksLeftThenRightEar() {
        var s = HearingTestState(step = HearingTestStep.TONES)
        repeat(SalonMode.BAND_COUNT) { s = HearingTestController.advance(s, -60.0 - it) }
        assertTrue(s.rightEar)
        assertEquals(0, s.band)
        assertEquals(0.5f, s.progress)
        repeat(SalonMode.BAND_COUNT) { s = HearingTestController.advance(s, -50.0) }
        assertEquals(HearingTestStep.RESULT, s.step)
        assertEquals(-67.0, s.profile(1L)!!.leftDbfs.last(), 1e-9)
    }

    @Test
    fun tonesGoToOneEarOnly() {
        val left = SalonTonePlayer.buildPulses(1000.0, -40.0, channel = SalonTonePlayer.LEFT)
        val right = SalonTonePlayer.buildPulses(1000.0, -40.0, channel = SalonTonePlayer.RIGHT)
        assertTrue(left.indices.filter { it % 2 == 1 }.all { left[it] == 0f })
        assertTrue(left.indices.filter { it % 2 == 0 }.any { left[it] != 0f })
        assertTrue(right.indices.filter { it % 2 == 0 }.all { right[it] == 0f })
        // Very quiet levels are not clamped up any more (quiet-room test).
        val quiet = SalonTonePlayer.buildPulses(1000.0, -90.0)
        assertTrue(quiet.maxOf { it } < 4e-5f)
    }

    // ---------- DSP ----------

    private fun tone(freq: Double, amplitude: Double, frames: Int) = DoubleArray(frames * 2).also { buf ->
        for (f in 0 until frames) {
            val s = amplitude * sin(2.0 * PI * freq * f / 48_000)
            buf[f * 2] = s
            buf[f * 2 + 1] = s
        }
    }

    private fun rmsDb(buf: DoubleArray, channel: Int, fromFrame: Int, toFrame: Int): Double {
        var sum = 0.0
        for (f in fromFrame until toFrame) sum += buf[f * 2 + channel] * buf[f * 2 + channel]
        return 20 * log10(sqrt(sum / (toFrame - fromFrame)))
    }

    private val base = AudiophileDspConfig(autoHeadroomEnabled = false, truePeakLimiterEnabled = false)

    private fun core(cfg: AudiophileDspConfig) = SonoraAudiophileDspCore().apply {
        configureSampleRate(48_000)
        updateConfig(cfg)
    }

    @Test
    fun eachEarGetsItsOwnCorrection() {
        val p = HearingProfile(ear(0.0, mapOf(5 to 24.0)), ear(0.0, mapOf(2 to 16.0)))
        val t = HearingCorrection.dspTarget(p, 100)!!
        val frames = 48_000 * 2
        val cfg = base.copy(hearing = t)
        for (band in listOf(2, 5)) {
            val dry = tone(SalonMode.BANDS_HZ[band], 0.1, frames)
            val wet = dry.copyOf().also { core(cfg).processStereoFrames(it, frames) }
            val gL = rmsDb(wet, 0, frames - 24_000, frames) - rmsDb(dry, 0, frames - 24_000, frames)
            val gR = rmsDb(wet, 1, frames - 24_000, frames) - rmsDb(dry, 1, frames - 24_000, frames)
            // The weaker ear in this band ends up louder than the other one.
            if (band == 5) assertTrue(gL > gR + 3.0) else assertTrue(gR > gL + 3.0)
            val f = SalonMode.BANDS_HZ[band]
            assertEquals("left $band", SalonMode.responseDb(f, t.leftGainsDb) + t.trimDb, gL, 0.3)
            assertEquals("right $band", SalonMode.responseDb(f, t.rightGainsDb) + t.trimDb, gR, 0.3)
        }
    }

    @Test
    fun noCorrectionIsBitIdenticalAndBitPerfectIgnoresIt() {
        val input = tone(1000.0, 0.3, 24_000)
        val a = input.copyOf().also { core(base).processStereoFrames(it, 24_000) }
        val b = input.copyOf().also { core(base.copy(hearing = null)).processStereoFrames(it, 24_000) }
        assertArrayEquals(a, b, 0.0)
        val t = HearingCorrection.dspTarget(HearingProfile(ear(0.0, mapOf(5 to 24.0)), ear(10.0)), 100)!!
        val out = input.copyOf().also { core(base.copy(bitPerfectDirect = true, hearing = t)).processStereoFrames(it, 24_000) }
        assertArrayEquals(input, out, 0.0)
    }
}
