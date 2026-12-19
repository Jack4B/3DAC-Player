package pl.radiodrive.app.audio

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import pl.radiodrive.app.data.BreakTracker
import pl.radiodrive.app.data.DryerDetector
import pl.radiodrive.app.data.ExtrasSettings
import pl.radiodrive.app.data.SalonMode
import pl.radiodrive.app.data.SalonProfile
import pl.radiodrive.app.data.SalonSettings
import pl.radiodrive.app.data.ThresholdStaircase
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.log10
import kotlin.math.sin
import kotlin.math.sqrt

class SalonModeTest {

    // A blaster masks the mids/highs far more than the lows (thresholds in dBFS, dryer on, ANC on).
    private val blaster = SalonProfile(listOf(-60.0, -60.0, -56.0, -56.0, -58.0, -58.0, -50.0, -44.0))

    @Test
    fun maskingIsRelativeToTheLeastMaskedBand() {
        val m = SalonMode.maskingDb(blaster.thresholdsDbfs)
        assertEquals(0.0, m.minOrNull()!!, 1e-9)
        assertTrue(m.all { it >= 0.0 })
        // 250 Hz: -60 - 11.4 = -71.4 is the floor
        assertEquals(0.0, m[0], 1e-9)
        assertEquals(-56.0 + 1.3 + 71.4, m[3], 1e-9)
    }

    @Test
    fun boostsAreCappedScaledAndSpeechAddsPresence() {
        val plain = SalonMode.targetBoostsDb(blaster, 100, speech = false)
        assertTrue(plain.all { it in 0.0..SalonMode.MAX_BOOST_DB })
        assertEquals(0.0, plain[0], 1e-9)
        val weak = SalonMode.targetBoostsDb(blaster, 50, speech = false)
        for (i in plain.indices) assertTrue(weak[i] <= plain[i] + 1e-9)
        val flat = SalonProfile(List(8) { i -> listOf(11.4, 4.4, 2.4, -1.3, -5.8, -5.4, 4.5, 12.6)[i] - 70.0 })
        val speech = SalonMode.targetBoostsDb(flat, 100, speech = true)
        assertEquals(SalonMode.SPEECH_BOOST_DB, speech[3], 1e-9)
        assertEquals(SalonMode.SPEECH_BOOST_DB, speech[4], 1e-9)
        assertEquals(0.0, speech[0], 1e-9)
        assertNull(SalonMode.dspTarget(flat, 100, speech = false))
        assertNotNull(SalonMode.dspTarget(flat, 100, speech = true))
    }

    @Test
    fun solvedFiltersHitTheTargetsAndTrimCoversThePeak() {
        val target = SalonMode.targetBoostsDb(blaster, 100, speech = true)
        val dsp = SalonMode.dspTarget(blaster, 100, speech = true)!!
        for (i in 0 until SalonMode.BAND_COUNT) {
            assertEquals("band $i", target[i], SalonMode.responseDb(SalonMode.BANDS_HZ[i], dsp.filterGainsDb), 0.5)
        }
        val peak = SalonMode.peakResponseDb(dsp.filterGainsDb)
        assertTrue(peak <= SalonMode.MAX_BOOST_DB + 1.0)
        assertEquals(-peak, dsp.trimDb, 1e-9)
    }

    @Test
    fun exceedsCorrectionFlagsExtremeMasking() {
        assertFalse(SalonMode.exceedsCorrection(blaster))
        val extreme = SalonProfile(listOf(-80.0, -70.0, -40.0, -20.0, -20.0, -20.0, -20.0, -20.0))
        assertTrue(SalonMode.exceedsCorrection(extreme))
    }

    @Test
    fun settingsRoundTripInsideExtras() {
        val s = SalonSettings(
            enabled = true, autoDetect = true, manualActive = false, strengthPercent = 120,
            speechClarity = false, volumeCapPercent = 70, breakReminderMin = 90,
            profiles = mapOf("BT:Space One Pro" to blaster.copy(micDryerDb = -22.5, micQuietDb = -48.0, calibratedAtMs = 123L))
        )
        assertEquals(s, SalonSettings.decode(s.encode()))
        val extras = ExtrasSettings(salon = s)
        assertEquals(s, ExtrasSettings.decode(extras.encode()).salon)
        assertEquals(SalonSettings(), SalonSettings.decode(null))
        assertEquals(blaster, s.copy(profiles = mapOf("x" to blaster)).profileFor("x"))
        assertNull(s.profileFor("unknown"))
        // Broken profiles are dropped, strength is clamped.
        val broken = s.encode().put("str", 999)
        broken.getJSONObject("prof").getJSONObject("BT:Space One Pro").put("t", org.json.JSONArray(listOf(1.0, 2.0)))
        val decoded = SalonSettings.decode(broken)
        assertEquals(SalonMode.MAX_STRENGTH, decoded.strengthPercent)
        assertTrue(decoded.profiles.isEmpty())
    }

    @Test
    fun staircaseFindsTheThreshold() {
        // Listener hears everything at or above -51 dBFS.
        val sc = ThresholdStaircase()
        var guard = 0
        while (!sc.isDone && guard++ < 50) sc.answer(sc.level >= -51.0)
        assertEquals(-51.0, sc.threshold!!, 1e-9)
        assertTrue(sc.answers <= 6)

        // Not heard even at the top: threshold is the maximum level.
        val deaf = ThresholdStaircase()
        guard = 0
        while (!deaf.isDone && guard++ < 50) deaf.answer(false)
        assertEquals(SalonMode.TONE_MAX_DB, deaf.threshold!!, 1e-9)

        // Heard down to the bottom.
        val keen = ThresholdStaircase()
        guard = 0
        while (!keen.isDone && guard++ < 50) keen.answer(true)
        assertTrue(keen.threshold!! >= SalonMode.TONE_MIN_DB)
    }

    @Test
    fun detectorUsesHysteresisAndHoldTimes() {
        val d = DryerDetector(onDb = -30.0, offDb = -36.0)
        assertFalse(d.update(-20.0, 0))
        assertFalse(d.update(-20.0, 1_000))
        assertFalse(d.update(-40.0, 1_200)) // a dip restarts the on-hold
        assertFalse(d.update(-20.0, 1_400))
        assertTrue(d.update(-20.0, 2_900))
        assertTrue(d.update(-33.0, 3_500)) // between thresholds: stays on
        assertTrue(d.update(-40.0, 4_000))
        assertTrue(d.update(-40.0, 7_000))
        assertFalse(d.update(-40.0, 8_000))

        val (on, off) = SalonMode.detectionThresholds(SalonProfile(blaster.thresholdsDbfs, micDryerDb = -20.0, micQuietDb = -50.0))
        assertEquals(-32.0, on, 1e-9)
        assertEquals(on - 6.0, off, 1e-9)
        assertEquals(SalonMode.DEFAULT_ON_DB, SalonMode.detectionThresholds(null).first, 1e-9)
        assertEquals(-28.0, SalonMode.detectionThresholds(SalonProfile(blaster.thresholdsDbfs, micDryerDb = -20.0)).first, 1e-9)
    }

    @Test
    fun breakTrackerRemindsOnceAndResetsAfterAPause() {
        val t = BreakTracker(limitMin = 1)
        assertFalse(t.tick(30_000, true))
        assertTrue(t.tick(30_000, true))
        assertFalse(t.tick(30_000, true))
        assertFalse(t.tick(10 * 60_000L, false))
        assertFalse(t.tick(30_000, true))
        assertTrue(t.tick(30_000, true))
        assertFalse(BreakTracker(0).tick(10_000_000, true))
    }

    @Test
    fun volumeCapIndex() {
        assertEquals(15, SalonMode.volumeCapIndex(0, 15))
        assertEquals(11, SalonMode.volumeCapIndex(70, 15))
        assertEquals(1, SalonMode.volumeCapIndex(1, 15))
        assertEquals("250 Hz", SalonMode.bandLabel(0))
        assertEquals("1 kHz", SalonMode.bandLabel(2))
    }

    // --- DSP ---

    private fun tone(freq: Double, amplitude: Double, frames: Int, sr: Int = 48_000) = DoubleArray(frames * 2).also { buf ->
        for (f in 0 until frames) {
            val s = amplitude * sin(2.0 * PI * freq * f / sr)
            buf[f * 2] = s
            buf[f * 2 + 1] = s
        }
    }

    private fun rmsDb(buf: DoubleArray, fromFrame: Int, toFrame: Int): Double {
        var sum = 0.0
        for (f in fromFrame until toFrame) sum += buf[f * 2] * buf[f * 2]
        return 20 * log10(sqrt(sum / (toFrame - fromFrame)))
    }

    private fun core(cfg: AudiophileDspConfig) = SonoraAudiophileDspCore().apply {
        configureSampleRate(48_000)
        updateConfig(cfg)
    }

    private val base = AudiophileDspConfig(autoHeadroomEnabled = false, truePeakLimiterEnabled = false)

    @Test
    fun idleSalonIsBitIdentical() {
        val input = tone(1000.0, 0.3, 24_000)
        val a = input.copyOf().also { core(base).processStereoFrames(it, 24_000) }
        val withSalonOff = base.copy(salonFilterGainsDb = DoubleArray(8), salonTrimDb = 0.0, salonSpeech = false)
        val b = input.copyOf().also { core(withSalonOff).processStereoFrames(it, 24_000) }
        assertArrayEquals(a, b, 0.0)
        val mono = DoubleArray(24_000) { input[it * 2] }
        val m1 = mono.copyOf().also { core(base).processMonoFrames(it, 24_000) }
        val m2 = mono.copyOf().also { core(withSalonOff).processMonoFrames(it, 24_000) }
        assertArrayEquals(m1, m2, 0.0)
    }

    @Test
    fun fullCorrectionMatchesTheTargetPerBand() {
        val dsp = SalonMode.dspTarget(blaster, 100, speech = false)!!
        val target = SalonMode.targetBoostsDb(blaster, 100, speech = false)
        val cfg = base.copy(salonFilterGainsDb = dsp.filterGainsDb, salonTrimDb = dsp.trimDb)
        val frames = 48_000 * 2
        for (i in listOf(0, 3, 7)) {
            val freq = SalonMode.BANDS_HZ[i]
            val dry = tone(freq, 0.1, frames)
            val wet = dry.copyOf().also { core(cfg).processStereoFrames(it, frames) }
            val gain = rmsDb(wet, frames - 24_000, frames) - rmsDb(dry, frames - 24_000, frames)
            assertEquals("band $i", target[i] + dsp.trimDb, gain, 0.3)
        }
    }

    @Test
    fun switchingOnRampsWithoutJumps() {
        val dsp = SalonMode.dspTarget(blaster, 150, speech = false)!!
        val frames = 48_000 * 2
        val c = core(base)
        val buf = tone(250.0, 0.2, frames)
        // First half off, then on.
        c.processStereoFrames(buf, frames / 2)
        c.updateConfig(base.copy(salonFilterGainsDb = dsp.filterGainsDb, salonTrimDb = dsp.trimDb))
        val second = buf.copyOfRange(frames, frames * 2)
        c.processStereoFrames(second, frames / 2)
        // Level settles over ~1 s: the first 100 ms changes very little.
        val start = rmsDb(second, 0, 4_800)
        val end = rmsDb(second, 24_000, 48_000)
        val before = rmsDb(buf, 0, 24_000)
        assertTrue("start $start before $before", abs(start - before) < 1.5)
        assertTrue("end $end before $before", abs(end - before) > 2.0)
        // 250 Hz gets no boost, only the trim: the level falls smoothly, never steps above the dry slope.
        var maxStep = 0.0
        for (f in 1 until frames / 2) maxStep = maxOf(maxStep, abs(second[f * 2] - second[(f - 1) * 2]))
        assertTrue("step $maxStep", maxStep < 0.2 * 2 * PI * 250 / 48_000 * 1.05)
    }

    @Test
    fun speechCompressorLiftsQuietAndTamesLoud() {
        val cfg = base.copy(salonSpeech = true)
        val frames = 48_000 * 2
        val quiet = tone(1000.0, 0.01, frames)
        val quietOut = quiet.copyOf().also { core(cfg).processStereoFrames(it, frames) }
        val loud = tone(1000.0, 0.7, frames)
        val loudOut = loud.copyOf().also { core(cfg).processStereoFrames(it, frames) }
        val qGain = rmsDb(quietOut, frames - 24_000, frames) - rmsDb(quiet, frames - 24_000, frames)
        val lGain = rmsDb(loudOut, frames - 24_000, frames) - rmsDb(loud, frames - 24_000, frames)
        assertEquals(SalonStage.COMP_MAKEUP_DB, qGain, 0.3)
        assertTrue("loud $lGain", lGain < 0.0)
        // Mono path behaves the same.
        val mono = DoubleArray(frames) { quiet[it * 2] }
        val monoOut = mono.copyOf().also { core(cfg).processMonoFrames(it, frames) }
        var a = 0.0; var b = 0.0
        for (i in frames - 24_000 until frames) { a += mono[i] * mono[i]; b += monoOut[i] * monoOut[i] }
        assertEquals(SalonStage.COMP_MAKEUP_DB, 10 * log10(b / a), 0.3)
    }

    @Test
    fun bitPerfectIgnoresSalon() {
        val input = tone(1000.0, 0.3, 4_800)
        val dsp = SalonMode.dspTarget(blaster, 100, speech = true)!!
        val out = input.copyOf().also {
            core(base.copy(bitPerfectDirect = true, salonFilterGainsDb = dsp.filterGainsDb, salonTrimDb = dsp.trimDb, salonSpeech = true))
                .processStereoFrames(it, 4_800)
        }
        assertArrayEquals(input, out, 0.0)
    }
}

class SalonToneAndMicTest {
    @Test
    fun calibrationPulsesHaveTheExactLevelAndSoftEdges() {
        val buf = SalonTonePlayer.buildPulses(1000.0, -40.0)
        val peak = buf.maxOf { abs(it.toDouble()) }
        assertEquals(-40.0, 20 * log10(peak), 0.1)
        // Lead-in silence for Bluetooth wake-up, and no hard onset.
        assertEquals(0f, buf[0], 0f)
        val firstNonZero = buf.indexOfFirst { it != 0f } / 2
        val onset = abs(buf[firstNonZero * 2].toDouble())
        assertTrue(onset < peak * 0.05)
        // Never louder than the -6 dBFS ceiling.
        val loud = SalonTonePlayer.buildPulses(1000.0, 0.0)
        assertEquals(-6.0, 20 * log10(loud.maxOf { abs(it.toDouble()) }), 0.1)
    }

    @Test
    fun micRmsInDbfs() {
        val full = ShortArray(1600) { if (it % 2 == 0) Short.MAX_VALUE else Short.MIN_VALUE }
        assertEquals(0.0, MicLevelMeter.rmsDbfs(full, full.size), 0.01)
        val quiet = ShortArray(1600) { (3277 * sin(2 * PI * it / 16.0)).toInt().toShort() }
        assertEquals(-23.0, MicLevelMeter.rmsDbfs(quiet, quiet.size), 0.2)
        assertEquals(-120.0, MicLevelMeter.rmsDbfs(ShortArray(10), 10), 0.0)
    }
}
