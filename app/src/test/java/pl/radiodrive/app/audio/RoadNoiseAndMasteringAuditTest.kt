package pl.radiodrive.app.audio

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import pl.radiodrive.app.model.CarCabinProfile
import pl.radiodrive.app.model.LosslessAuditVerdict
import pl.radiodrive.app.model.MasteringTelemetrySnapshot
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.sin
import kotlin.math.sqrt

class RoadNoiseAndMasteringAuditTest {

    @Test
    fun roadNoiseCompensationIsPureZeroBelowCityThresholdAndRisesSmoothly() {
        val idle = RoadNoiseAcousticEngine.computeCompensation(0.0, CarCabinProfile.STANDARD_SEDAN, isSpeechSource = false)
        val city = RoadNoiseAcousticEngine.computeCompensation(30.0, CarCabinProfile.STANDARD_SEDAN, isSpeechSource = false)
        assertFalse(idle.isActive)
        assertFalse(city.isActive)
        assertEquals(0.0, city.subBassBoostDb, 1e-6)

        val suburban = RoadNoiseAcousticEngine.computeCompensation(80.0, CarCabinProfile.STANDARD_SEDAN, isSpeechSource = false)
        val highway = RoadNoiseAcousticEngine.computeCompensation(130.0, CarCabinProfile.STANDARD_SEDAN, isSpeechSource = false)
        assertTrue(suburban.isActive)
        assertTrue(highway.subBassBoostDb > suburban.subBassBoostDb)
        assertTrue(highway.vocalPresenceBoostDb > suburban.vocalPresenceBoostDb)
        assertTrue(highway.airDetailBoostDb > suburban.airDetailBoostDb)
    }

    @Test
    fun roadNoiseProfilesScaleAndPrioritizeSpeechClarityForAudiobooks() {
        val ev = RoadNoiseAcousticEngine.computeCompensation(120.0, CarCabinProfile.QUIET_EV, isSpeechSource = false)
        val sedan = RoadNoiseAcousticEngine.computeCompensation(120.0, CarCabinProfile.STANDARD_SEDAN, isSpeechSource = false)
        val suv = RoadNoiseAcousticEngine.computeCompensation(120.0, CarCabinProfile.HIGHWAY_LOUD, isSpeechSource = false)

        assertTrue(ev.subBassBoostDb < sedan.subBassBoostDb)
        assertTrue(sedan.subBassBoostDb < suv.subBassBoostDb)

        val audiobookHighway = RoadNoiseAcousticEngine.computeCompensation(120.0, CarCabinProfile.STANDARD_SEDAN, isSpeechSource = true)
        assertTrue("Audiobooks should emphasize vocal presence over sub-bass boom",
            audiobookHighway.vocalPresenceBoostDb > audiobookHighway.subBassBoostDb)
        assertTrue("Audiobooks should get stronger vocal clarity than music at same speed",
            audiobookHighway.vocalPresenceBoostDb > sedan.vocalPresenceBoostDb)
    }

    @Test
    fun gpsSpeedSmootherFiltersJitterAndSnapsCleanlyToZeroAtStop() {
        val smoothed = RoadNoiseAcousticEngine.smoothSpeedKmh(previousKmh = 90.0, rawSpeedKmh = 130.0)
        assertTrue(smoothed in 95.0..115.0)

        val stopped = RoadNoiseAcousticEngine.smoothSpeedKmh(previousKmh = 4.0, rawSpeedKmh = 1.2)
        assertEquals(0.0, stopped, 1e-6)
    }

    @Test
    fun roadNoiseDspBoosts62HzSubBassIn64BitCore() {
        val sampleRate = 48_000
        val frames = 12_000
        fun make62HzSine(): DoubleArray {
            val out = DoubleArray(frames * 2)
            for (i in 0 until frames) {
                val s = 0.20 * sin(2.0 * PI * 62.0 * i / sampleRate)
                out[i * 2] = s
                out[i * 2 + 1] = s
            }
            return out
        }

        val neutralCore = SonoraAudiophileDspCore().apply {
            configureSampleRate(sampleRate)
            updateConfig(AudiophileDspConfig(autoHeadroomEnabled = false))
        }
        val neutralBuf = make62HzSine()
        neutralCore.processStereoFrames(neutralBuf, frames)

        val roadCore = SonoraAudiophileDspCore().apply {
            configureSampleRate(sampleRate)
            updateConfig(
                AudiophileDspConfig(
                    autoHeadroomEnabled = false,
                    roadSubBassBoostDb = 4.2,
                    roadVocalPresenceBoostDb = 2.4,
                    roadAirDetailBoostDb = 1.5
                )
            )
        }
        val roadBuf = make62HzSine()
        roadCore.processStereoFrames(roadBuf, frames)

        fun rmsTail(buf: DoubleArray): Double {
            var sum = 0.0
            val start = (frames / 2) * 2
            val count = buf.size - start
            for (i in start until buf.size) sum += buf[i] * buf[i]
            return sqrt(sum / count)
        }

        assertTrue("Road-noise 62 Hz shelf should measurably lift sub-bass energy",
            rmsTail(roadBuf) > rmsTail(neutralBuf) * 1.35)
    }

    @Test
    fun losslessSpectralAuditorDistinguishesTrueFlacFromFakeTranscodes() {
        assertEquals(
            LosslessAuditVerdict.LOSSY_SOURCE,
            SonoraAudiophileDspCore.classifyLosslessSpectrum(
                isLosslessCodec = false, sampleRateHz = 44100, analyzedFrames = 60,
                midEnergy = 10.0, band16to18Energy = 0.5, band18to20Energy = 0.3, band20PlusEnergy = 0.2
            )
        )
        assertEquals(
            LosslessAuditVerdict.ANALYZING,
            SonoraAudiophileDspCore.classifyLosslessSpectrum(
                isLosslessCodec = true, sampleRateHz = 44100, analyzedFrames = 5,
                midEnergy = 10.0, band16to18Energy = 0.0, band18to20Energy = 0.0, band20PlusEnergy = 0.0
            )
        )
        assertEquals(
            LosslessAuditVerdict.VERIFIED_LOSSLESS,
            SonoraAudiophileDspCore.classifyLosslessSpectrum(
                isLosslessCodec = true, sampleRateHz = 48000, analyzedFrames = 80,
                midEnergy = 10.0, band16to18Energy = 0.6, band18to20Energy = 0.35, band20PlusEnergy = 0.18
            )
        )
        assertEquals(
            LosslessAuditVerdict.SUSPECT_FAKE_FLAC_128K,
            SonoraAudiophileDspCore.classifyLosslessSpectrum(
                isLosslessCodec = true, sampleRateHz = 44100, analyzedFrames = 80,
                midEnergy = 10.0, band16to18Energy = 0.01, band18to20Energy = 0.005, band20PlusEnergy = 0.001
            )
        )
        assertEquals(
            LosslessAuditVerdict.POSSIBLE_TRANSCODE_320K,
            SonoraAudiophileDspCore.classifyLosslessSpectrum(
                isLosslessCodec = true, sampleRateHz = 44100, analyzedFrames = 80,
                midEnergy = 10.0, band16to18Energy = 0.20, band18to20Energy = 0.05, band20PlusEnergy = 0.005
            )
        )
    }

    @Test
    fun masteringTelemetryMeasuresPhaseCorrelationAndPreservesBitPerfectSamples() {
        val sampleRate = 48_000
        val frames = 24_000
        var latestInPhase: MasteringTelemetrySnapshot? = null

        val core = SonoraAudiophileDspCore().apply {
            configureSampleRate(sampleRate)
            currentStreamIsLosslessCodec = true
            updateConfig(AudiophileDspConfig(bitPerfectDirect = true))
            onMasteringTelemetry = { latestInPhase = it }
        }

        // In-phase stereo sine (L == R) in Bit-Perfect mode
        val original = DoubleArray(frames * 2) { idx ->
            val f = idx / 2
            0.5 * sin(2.0 * PI * 1000.0 * f / sampleRate)
        }
        val copy = original.copyOf()
        core.processStereoFrames(copy, frames)

        // Output MUST remain bit-for-bit identical in Bit-Perfect Direct
        for (i in original.indices) {
            assertEquals(original[i], copy[i], 0.0)
        }
        assertNotNull(latestInPhase)
        assertTrue("In-phase stereo should have correlation near +1.0", latestInPhase!!.phaseCorrelation > 0.95f)
        assertTrue("True peak should be around -6 dBFS", abs(latestInPhase!!.truePeakDbfs - (-6.0f)) < 1.0f)

        // Out-of-phase stereo (L == -R) should drop phase correlation near -1.0
        var latestOutPhase: MasteringTelemetrySnapshot? = null
        core.resetStates()
        core.onMasteringTelemetry = { latestOutPhase = it }
        val inverted = DoubleArray(frames * 2)
        for (f in 0 until frames) {
            val s = 0.5 * sin(2.0 * PI * 1000.0 * f / sampleRate)
            inverted[f * 2] = s
            inverted[f * 2 + 1] = -s
        }
        core.processStereoFrames(inverted, frames)
        assertNotNull(latestOutPhase)
        assertTrue("Out-of-phase stereo should have correlation < -0.8", latestOutPhase!!.phaseCorrelation < -0.8f)
    }

    @Test
    fun endToEnd64BitFftAuditorDetectsQuietTrueFlacFakeFlacAndLossyRadio() {
        val sampleRate = 48_000
        val frames = 36_000 // 0.75s of audio (~23 FFT hops -> plenty to lock in!)

        // 1. Quiet dynamic True-FLAC (-20 dBFS, harmonics up to 21 kHz) WITH heavy EQ + Auto-Headroom ON
        var trueFlacSnap: MasteringTelemetrySnapshot? = null
        val core = SonoraAudiophileDspCore().apply {
            configureSampleRate(sampleRate)
            currentStreamIsLosslessCodec = true
            updateConfig(
                AudiophileDspConfig(
                    eqEnabled = true,
                    tenBandGainsDb = doubleArrayOf(5.0, 4.0, 2.0, 0.0, 0.0, 0.0, 0.0, 0.0, -4.0, -6.0),
                    autoHeadroomEnabled = true
                )
            )
            onMasteringTelemetry = { trueFlacSnap = it }
        }
        val trueFlacBuf = DoubleArray(frames * 2)
        for (f in 0 until frames) {
            val t = f.toDouble() / sampleRate
            val s = 0.06 * sin(2.0 * PI * 1500.0 * t) +
                0.04 * sin(2.0 * PI * 4200.0 * t) +
                0.015 * sin(2.0 * PI * 17200.0 * t) +
                0.012 * sin(2.0 * PI * 21200.0 * t)
            trueFlacBuf[f * 2] = s
            trueFlacBuf[f * 2 + 1] = s
        }
        core.processStereoFrames(trueFlacBuf, frames)
        assertNotNull(trueFlacSnap)
        assertTrue("Quiet true FLAC should accumulate >= 10 frames (got ${trueFlacSnap!!.analyzedFrames})",
            trueFlacSnap!!.analyzedFrames >= 10)
        assertTrue("True FLAC cutoff should exceed 19.5 kHz (got ${trueFlacSnap!!.detectedCutoffKhz})",
            trueFlacSnap!!.detectedCutoffKhz > 19.5f)
        assertEquals(LosslessAuditVerdict.VERIFIED_LOSSLESS, trueFlacSnap!!.auditVerdict)

        // 2. Fake-FLAC 128k transcode (FLAC container, brickwalled below 15.5 kHz)
        var fakeFlacSnap: MasteringTelemetrySnapshot? = null
        core.resetStates()
        core.currentStreamIsLosslessCodec = true
        core.onMasteringTelemetry = { fakeFlacSnap = it }
        val fakeFlacBuf = DoubleArray(frames * 2)
        for (f in 0 until frames) {
            val t = f.toDouble() / sampleRate
            val s = 0.08 * sin(2.0 * PI * 1800.0 * t) +
                0.05 * sin(2.0 * PI * 5000.0 * t) +
                0.02 * sin(2.0 * PI * 12500.0 * t)
            fakeFlacBuf[f * 2] = s
            fakeFlacBuf[f * 2 + 1] = s
        }
        core.processStereoFrames(fakeFlacBuf, frames)
        assertNotNull(fakeFlacSnap)
        assertTrue("Fake FLAC should accumulate >= 10 frames", fakeFlacSnap!!.analyzedFrames >= 10)
        assertTrue("Fake FLAC cutoff should be < 16 kHz (got ${fakeFlacSnap!!.detectedCutoffKhz})",
            fakeFlacSnap!!.detectedCutoffKhz < 16.0f)
        assertEquals(LosslessAuditVerdict.SUSPECT_FAKE_FLAC_128K, fakeFlacSnap!!.auditVerdict)

        // 3. Live Radio / MP3 lossy stream (16 kHz cutoff)
        var radioSnap: MasteringTelemetrySnapshot? = null
        core.resetStates()
        core.currentStreamIsLosslessCodec = false
        core.onMasteringTelemetry = { radioSnap = it }
        val radioBuf = DoubleArray(frames * 2)
        for (f in 0 until frames) {
            val t = f.toDouble() / sampleRate
            val s = 0.12 * sin(2.0 * PI * 1200.0 * t) +
                0.07 * sin(2.0 * PI * 4500.0 * t) +
                0.025 * sin(2.0 * PI * 15200.0 * t)
            radioBuf[f * 2] = s
            radioBuf[f * 2 + 1] = s
        }
        core.processStereoFrames(radioBuf, frames)
        assertNotNull(radioSnap)
        assertTrue("Radio stream should show live cutoff ~15 kHz (got ${radioSnap!!.detectedCutoffKhz})",
            radioSnap!!.detectedCutoffKhz in 13.5f..16.5f)
        assertEquals(LosslessAuditVerdict.LOSSY_SOURCE, radioSnap!!.auditVerdict)
    }
}
