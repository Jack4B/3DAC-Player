package pl.radiodrive.app.audio

import androidx.media3.common.C
import androidx.media3.common.Format
import androidx.media3.common.MimeTypes
import androidx.media3.exoplayer.audio.AudioSink
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import pl.radiodrive.app.model.CarCabinProfile
import pl.radiodrive.app.model.LosslessAuditVerdict
import pl.radiodrive.app.model.MasteringTelemetrySnapshot
import java.lang.reflect.Proxy
import java.nio.ByteBuffer
import java.nio.ByteOrder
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
        assertTrue("True peak should be around -6 dBFS", abs(latestInPhase.truePeakDbfs - (-6.0f)) < 1.0f)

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
            trueFlacSnap.analyzedFrames >= 10)
        assertTrue("True FLAC cutoff should exceed 19.5 kHz (got ${trueFlacSnap.detectedCutoffKhz})",
            trueFlacSnap.detectedCutoffKhz > 19.5f)
        assertEquals(LosslessAuditVerdict.VERIFIED_LOSSLESS, trueFlacSnap.auditVerdict)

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
        assertTrue("Fake FLAC cutoff should be < 16 kHz (got ${fakeFlacSnap.detectedCutoffKhz})",
            fakeFlacSnap.detectedCutoffKhz < 16.0f)
        assertEquals(LosslessAuditVerdict.SUSPECT_FAKE_FLAC_128K, fakeFlacSnap.auditVerdict)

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
            radioSnap.detectedCutoffKhz in 13.5f..16.5f)
        assertEquals(LosslessAuditVerdict.LOSSY_SOURCE, radioSnap.auditVerdict)
    }

    @Test
    fun hiResPcmDecoderHandles24BitAndFloatFlacAccurately() {
        // 24-bit little-endian: +0.5 (0x400000) and -0.5 (0xC00000)
        val buf24 = ByteBuffer.allocate(6).order(ByteOrder.nativeOrder()).apply {
            put(0x00.toByte()); put(0x00.toByte()); put(0x40.toByte())
            put(0x00.toByte()); put(0x00.toByte()); put(0xC0.toByte())
            flip()
        }
        val out24 = DoubleArray(2)
        HiResPcmDecoder.decodeToDouble(buf24, C.ENCODING_PCM_24BIT, 2, out24)
        assertEquals(0.5, out24[0], 1e-5)
        assertEquals(-0.5, out24[1], 1e-5)

        // 32-bit float
        val bufFloat = ByteBuffer.allocate(8).order(ByteOrder.nativeOrder()).apply {
            putFloat(0.25f)
            putFloat(-0.75f)
            flip()
        }
        val outFloat = DoubleArray(2)
        HiResPcmDecoder.decodeToDouble(bufFloat, C.ENCODING_PCM_FLOAT, 2, outFloat)
        assertEquals(0.25, outFloat[0], 1e-6)
        assertEquals(-0.75, outFloat[1], 1e-6)
    }

    @Test
    fun hiResAudioSinkIntercepts24BitFlacRunsAuditorAndHandlesBackpressure() {
        var configuredEncoding = C.ENCODING_INVALID
        var delegateCalls = 0
        val receivedBytes = mutableListOf<Int>()

        val fakeDelegate = Proxy.newProxyInstance(
            AudioSink::class.java.classLoader,
            arrayOf(AudioSink::class.java)
        ) { _, method, args ->
            when (method.name) {
                "configure" -> {
                    val fmt = when (val arg = args!![0]) {
                        is AudioSink.AudioSinkConfig -> arg.format
                        else -> arg as Format
                    }
                    configuredEncoding = fmt.pcmEncoding
                    null
                }
                "handleBuffer" -> {
                    delegateCalls++
                    val buf = args!![0] as ByteBuffer
                    // Simulate AudioTrack full on first call, then accept on retry
                    if (delegateCalls == 1) {
                        false
                    } else {
                        receivedBytes.add(buf.remaining())
                        buf.position(buf.limit())
                        true
                    }
                }
                else -> when (method.returnType) {
                    Boolean::class.javaPrimitiveType -> false
                    Int::class.javaPrimitiveType -> 0
                    Long::class.javaPrimitiveType -> 0L
                    else -> null
                }
            }
        } as AudioSink

        val processor = SonoraAudiophileProcessor()
        var lastTelemetry: MasteringTelemetrySnapshot? = null
        processor.dspCore.currentStreamIsLosslessCodec = true
        processor.dspCore.onMasteringTelemetry = { lastTelemetry = it }

        val hiResSink = AudiophileHiResAudioSink(fakeDelegate, processor)
        val flac24Format = Format.Builder()
            .setSampleMimeType(MimeTypes.AUDIO_RAW)
            .setPcmEncoding(C.ENCODING_PCM_24BIT)
            .setChannelCount(2)
            .setSampleRate(48_000)
            .build()
        hiResSink.configure(flac24Format, 0, null)

        // Downstream DefaultAudioSink must receive PCM_FLOAT (zero 16-bit downsampling!)
        assertEquals(C.ENCODING_PCM_FLOAT, configuredEncoding)

        // Feed 0.75s of 24-bit stereo broadband FLAC (including 21 kHz energy)
        val frames = 36_000
        val flac24Buf = ByteBuffer.allocate(frames * 2 * 3).order(ByteOrder.nativeOrder())
        for (f in 0 until frames) {
            val t = f.toDouble() / 48_000.0
            val s = 0.08 * sin(2.0 * PI * 1800.0 * t) +
                0.05 * sin(2.0 * PI * 5200.0 * t) +
                0.02 * sin(2.0 * PI * 17500.0 * t) +
                0.018 * sin(2.0 * PI * 21200.0 * t)
            val sample24 = (s * 8388607.0).toInt().coerceIn(-8388608, 8388607)
            repeat(2) {
                flac24Buf.put((sample24 and 0xFF).toByte())
                flac24Buf.put(((sample24 shr 8) and 0xFF).toByte())
                flac24Buf.put(((sample24 shr 16) and 0xFF).toByte())
            }
        }
        flac24Buf.flip()

        // First call: AudioTrack backpressure returns false -> source buffer position MUST remain 0
        assertFalse(hiResSink.handleBuffer(flac24Buf, 0L, 1))
        assertEquals(0, flac24Buf.position())
        val framesAfterFirstCall = lastTelemetry?.analyzedFrames ?: 0

        // Retry call: succeeds without re-running DSP a second time!
        assertTrue(hiResSink.handleBuffer(flac24Buf, 0L, 1))
        assertEquals(flac24Buf.limit(), flac24Buf.position())
        assertEquals(frames * 2 * 4, receivedBytes.single())
        assertEquals(framesAfterFirstCall, lastTelemetry?.analyzedFrames ?: -1)

        assertNotNull(lastTelemetry)
        assertEquals(LosslessAuditVerdict.VERIFIED_LOSSLESS, lastTelemetry!!.auditVerdict)
        assertTrue("24-bit FLAC cutoff should exceed 19.5 kHz", lastTelemetry.detectedCutoffKhz > 19.5f)
    }

    @Test
    fun quietDynamicHiRes96kHzFlacAnimatesLive16BandSpectrumAndSilenceStaysZero() {
        var latestSpectrum: FloatArray? = null
        val core = SonoraAudiophileDspCore().apply {
            configureSampleRate(96_000)
            currentStreamIsLosslessCodec = true
            onSpectrumFrame = { bands -> latestSpectrum = bands.copyOf() }
        }

        // Quiet audiophile -24 dBFS 96 kHz Hi-Res FLAC (bass + vocals + crisp 12 kHz cymbal)
        val frames = 16_000
        val buf = DoubleArray(frames * 2)
        for (f in 0 until frames) {
            val t = f.toDouble() / 96_000.0
            val s = 0.025 * sin(2.0 * PI * 180.0 * t) +
                0.020 * sin(2.0 * PI * 1800.0 * t) +
                0.012 * sin(2.0 * PI * 12_000.0 * t)
            buf[f * 2] = s
            buf[f * 2 + 1] = s
        }
        core.processStereoFrames(buf, frames)

        val spec = latestSpectrum
        assertNotNull("96 kHz FLAC must emit live 16-band spectrum frames", spec)
        assertTrue(
            "Quiet dynamic Hi-Res FLAC must strongly animate equalizer bars (max=${spec!!.maxOrNull()})",
            spec.any { it > 0.15f }
        )
        assertTrue(
            "Upper audible bands (12 kHz) must also animate on 96 kHz FLAC instead of sitting in ultrasonic silence",
            spec.slice(10..15).any { it > 0.10f }
        )

        // Digital silence must cleanly fall back to 0.0
        core.resetStates()
        latestSpectrum = null
        val silence = DoubleArray(frames * 2)
        core.processStereoFrames(silence, frames)
        assertNotNull(latestSpectrum)
        assertTrue("Digital silence must stay flat at 0.0", latestSpectrum!!.all { it < 0.005f })
    }
}
