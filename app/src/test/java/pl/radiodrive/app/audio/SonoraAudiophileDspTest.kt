package pl.radiodrive.app.audio

import androidx.media3.common.C
import androidx.media3.common.PlaybackParameters
import androidx.media3.common.audio.AudioProcessor.AudioFormat
import androidx.media3.common.audio.SonicAudioProcessor
import androidx.media3.exoplayer.audio.SilenceSkippingAudioProcessor
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import pl.radiodrive.app.data.AppPreferencesRepository
import pl.radiodrive.app.model.AudioFormatBadge
import pl.radiodrive.app.model.DeviceAudioProfile
import pl.radiodrive.app.model.EqPreset
import pl.radiodrive.app.model.LastSessionState
import pl.radiodrive.app.model.PlaybackSource
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.sin
import kotlin.math.sqrt
import androidx.media3.common.audio.AudioProcessor

class SonoraAudiophileDspTest {

    @Test
    fun monoSoundsLikeTheSameInBothChannels() {
        val config = AudiophileDspConfig(
            tubeWarmth = 0.8,
            psychoacousticContourEnabled = true,
            systemVolumeFraction = 0.2,
            autoHeadroomEnabled = false,
            truePeakLimiterEnabled = false
        )
        val sound = DoubleArray(4_800) { 0.3 * sin(2.0 * PI * 60.0 * it / 48_000) + 0.1 * sin(2.0 * PI * 9_000.0 * it / 48_000) }
        val mono = sound.copyOf()
        val stereo = DoubleArray(sound.size * 2) { sound[it / 2] }
        for ((buffer, channels) in listOf(mono to 1, stereo to 2)) {
            val core = SonoraAudiophileDspCore()
            core.configureSampleRate(48_000)
            core.updateConfig(config)
            if (channels == 1) core.processMonoFrames(buffer, sound.size) else core.processStereoFrames(buffer, sound.size)
        }
        for (i in sound.indices) assertEquals(stereo[i * 2], mono[i], 1e-9)
        assertTrue("nothing was changed", sound.indices.any { abs(mono[it] - sound[it]) > 0.02 })
    }

    @Test
    fun bitPerfectDirectLeavesSamplesBitForBitIdentical() {
        val core = SonoraAudiophileDspCore()
        core.configureSampleRate(96_000)
        core.updateConfig(
            AudiophileDspConfig(
                bitPerfectDirect = true,
                eqEnabled = true,
                tenBandGainsDb = DoubleArray(10) { 6.0 },
                stereoWidth = 1.5,
                crossfeedEnabled = true,
                tubeWarmth = 0.8,
                truePeakLimiterEnabled = true
            )
        )
        val input = doubleArrayOf(0.123456789, -0.87654321, 0.9999, -0.9999, 0.0, 0.5)
        val copy = input.copyOf()
        core.processStereoFrames(copy, frameCount = 3)
        for (i in input.indices) {
            assertEquals(input[i], copy[i], 0.0)
        }
    }

    @Test
    fun tenBandBiquadBoostsLowFrequencySineAndAutoHeadroomPreventsClipping() {
        val sampleRate = 48_000
        val core = SonoraAudiophileDspCore()
        core.configureSampleRate(sampleRate)
        val gains = SonoraAudiophileDspCore.expandFiveBandsToTen(listOf(6f, 0f, 0f, 0f, 0f))
        core.updateConfig(
            AudiophileDspConfig(
                bitPerfectDirect = false,
                eqEnabled = true,
                tenBandGainsDb = gains,
                subBassShelfDb = 3.0,
                autoHeadroomEnabled = true,
                truePeakLimiterEnabled = true
            )
        )

        // Generate 0.1s of 62 Hz stereo sine at -1 dBFS (0.89 amplitude)
        val frames = 4800
        val buf = DoubleArray(frames * 2)
        for (f in 0 until frames) {
            val s = 0.89 * sin(2.0 * PI * 62.0 * f / sampleRate)
            buf[f * 2] = s
            buf[f * 2 + 1] = s
        }
        core.processStereoFrames(buf, frames)

        // Auto headroom should be negative to prevent clipping
        assertTrue(core.activeHeadroomDb <= -6.0)
        // Output peak must NEVER exceed true-peak limiter ceiling (~0.945)
        val maxPeak = buf.maxOf { abs(it) }
        assertTrue("Peak $maxPeak exceeded ceiling", maxPeak <= 0.945)
        // Signal must still have healthy audible RMS energy
        val rms = sqrt(buf.map { it * it }.average())
        assertTrue("RMS too low: $rms", rms > 0.25)
    }

    @Test
    fun stereoWidthWithBassMonoLockWidensHighsWithoutWideningSubBass() {
        val sampleRate = 48_000
        val frames = 4800

        // 1) High-frequency (3 kHz) hard-panned stereo signal -> side energy should increase at 150% width
        val coreHigh = SonoraAudiophileDspCore()
        coreHigh.configureSampleRate(sampleRate)
        coreHigh.updateConfig(AudiophileDspConfig(stereoWidth = 1.5, truePeakLimiterEnabled = false))
        val highBuf = DoubleArray(frames * 2)
        for (f in 0 until frames) {
            val s = 0.3 * sin(2.0 * PI * 3000.0 * f / sampleRate)
            highBuf[f * 2] = s
            highBuf[f * 2 + 1] = -s // pure side signal
        }
        coreHigh.processStereoFrames(highBuf, frames)
        // Measure steady-state tail (after 8 ms anti-pop ramp)
        val tailStart = 1000 * 2
        val highRmsOut = sqrt((tailStart until highBuf.size).map { highBuf[it] * highBuf[it] }.average())
        val highRmsIn = 0.3 / sqrt(2.0)
        assertTrue("Expected 3kHz side boost (~1.5x), got ${highRmsOut / highRmsIn}", highRmsOut > highRmsIn * 1.35)

        // 2) Sub-bass (40 Hz) pure side signal -> stays anchored near 1.0x thanks to 120 Hz Bass Mono-Lock!
        val coreSub = SonoraAudiophileDspCore()
        coreSub.configureSampleRate(sampleRate)
        coreSub.updateConfig(AudiophileDspConfig(stereoWidth = 1.5, truePeakLimiterEnabled = false))
        val subBuf = DoubleArray(frames * 2)
        for (f in 0 until frames) {
            val s = 0.3 * sin(2.0 * PI * 40.0 * f / sampleRate)
            subBuf[f * 2] = s
            subBuf[f * 2 + 1] = -s
        }
        coreSub.processStereoFrames(subBuf, frames)
        val subRmsOut = sqrt((tailStart until subBuf.size).map { subBuf[it] * subBuf[it] }.average())
        assertTrue("Expected 40Hz sub-bass to resist widening, got ${subRmsOut / highRmsIn}", subRmsOut < highRmsIn * 1.15)
    }

    @Test
    fun tubeWarmthWithDcBlockerKeepsZeroMeanAndSoftLimiterCapsTransients() {
        val sampleRate = 48_000
        val core = SonoraAudiophileDspCore()
        core.configureSampleRate(sampleRate)
        core.updateConfig(AudiophileDspConfig(tubeWarmth = 0.8, truePeakLimiterEnabled = true))

        val frames = 9600
        val buf = DoubleArray(frames * 2)
        for (f in 0 until frames) {
            val s = 0.5 * sin(2.0 * PI * 440.0 * f / sampleRate)
            buf[f * 2] = s
            buf[f * 2 + 1] = s
        }
        core.processStereoFrames(buf, frames)

        // DC blocker must keep average offset close to 0 even with x^2 even harmonic
        val meanL = (4000 until frames).map { buf[it * 2] }.average()
        assertTrue("DC offset too large: $meanL", abs(meanL) < 0.01)

        // True-peak soft limiter stays linear below knee and caps hot transients at -0.5 dBFS
        assertEquals(0.5, SonoraAudiophileDspCore.softPeakLimit(0.5), 1e-9)
        assertTrue(SonoraAudiophileDspCore.softPeakLimit(2.5) <= 0.9441)
        assertTrue(SonoraAudiophileDspCore.softPeakLimit(-2.5) >= -0.9441)
    }

    @Test
    fun audioFormatBadgeIdentifiesHiResLossless24BitFlac() {
        val hiRes = AudioFormatBadge(codec = "FLAC", sampleRateHz = 96_000, bitrateKbps = 2840, channelCount = 2, bitDepth = 24)
        assertTrue(hiRes.isLossless)
        assertTrue(hiRes.isHiRes)
        assertEquals("FLAC · 24-bit / 96 kHz · 2840 kbps · HI-RES", hiRes.toDisplayString())
        assertEquals("FLAC · 24/96 · HI-RES", hiRes.toCompactBadgeString())

        val cdFlac = AudioFormatBadge(codec = "FLAC", sampleRateHz = 44_100, bitrateKbps = 920, channelCount = 2, bitDepth = 16)
        assertTrue(cdFlac.isLossless)
        assertFalse(cdFlac.isHiRes)
        assertEquals("FLAC · 16-bit / 44.1 kHz · 920 kbps", cdFlac.toDisplayString())
        assertEquals("FLAC · 16/44.1", cdFlac.toCompactBadgeString())

        val radioAac = AudioFormatBadge(codec = "AAC", sampleRateHz = 48_000, bitrateKbps = 128, channelCount = 2)
        assertFalse(radioAac.isLossless)
        assertFalse(radioAac.isHiRes)
        assertEquals("AAC · 48 kHz · 128 kbps", radioAac.toDisplayString())
        assertEquals("AAC · 128k", radioAac.toCompactBadgeString())
    }

    @Test
    fun processorChainPlacesSilenceAndSonicBeforeAudiophileSoAudiobooksNeverFail() {
        val processor = SonoraAudiophileProcessor()
        val chain = AudiophileAudioProcessorChain(processor)
        val list = chain.audioProcessors

        assertEquals(3, list.size)
        assertTrue(list[0] is SilenceSkippingAudioProcessor)
        assertTrue(list[1] is SonicAudioProcessor)
        assertTrue(list[2] is SonoraAudiophileProcessor)

        // Simulate a 22.05 kHz mono MP3/M4B audiobook with Skip Silence ON and 1.5x speed!
        chain.applySkipSilenceEnabled(true)
        chain.applyPlaybackParameters(PlaybackParameters(1.5f))

        var format = AudioFormat(22_050, 1, C.ENCODING_PCM_16BIT)
        for (p in list) {
            val out = p.configure(format)
            if (out != AudioFormat.NOT_SET) format = out
        }
        // Final output for low-rate mono audiobook must be universally compatible PCM_16BIT
        assertEquals(C.ENCODING_PCM_16BIT, format.encoding)
        assertEquals(22_050, format.sampleRate)
        assertEquals(1, format.channelCount)
    }

    @Test
    fun selectOutputEncodingPreservesFloatForHiResFlacAndPcm16ForMonoAudiobooks() {
        // 24-bit 96 kHz stereo FLAC -> 32-bit Float PCM
        assertEquals(
            C.ENCODING_PCM_FLOAT,
            SonoraAudiophileDspCore.selectOutputEncoding(96_000, 2, C.ENCODING_PCM_24BIT)
        )
        // 16-bit 44.1 kHz stereo CD FLAC -> 32-bit Float PCM
        assertEquals(
            C.ENCODING_PCM_FLOAT,
            SonoraAudiophileDspCore.selectOutputEncoding(44_100, 2, C.ENCODING_PCM_16BIT)
        )
        // 16-bit 22.05 kHz mono Audiobook -> 16-bit PCM (universal OEM AudioTrack safety)
        assertEquals(
            C.ENCODING_PCM_16BIT,
            SonoraAudiophileDspCore.selectOutputEncoding(22_050, 1, C.ENCODING_PCM_16BIT)
        )
        // 16-bit 44.1 kHz mono Audiobook -> 16-bit PCM
        assertEquals(
            C.ENCODING_PCM_16BIT,
            SonoraAudiophileDspCore.selectOutputEncoding(44_100, 1, C.ENCODING_PCM_16BIT)
        )
    }

    @Test
    fun audiophileProcessorStreamsBothMonoAudiobookPcm16AndStereoHiResPcm24() {
        val processor = SonoraAudiophileProcessor()

        // 1. Mono 22.05 kHz audiobook buffer
        val bookOutFmt = processor.configure(AudioFormat(22_050, 1, C.ENCODING_PCM_16BIT))
        assertEquals(C.ENCODING_PCM_16BIT, bookOutFmt.encoding)
        processor.flush(AudioProcessor.StreamMetadata.DEFAULT)

        val monoIn = ByteBuffer.allocateDirect(64 * 2).order(ByteOrder.nativeOrder())
        for (i in 0 until 64) monoIn.putShort(((i * 100) % 16000).toShort())
        monoIn.flip()
        processor.queueInput(monoIn)
        val monoOut = processor.output
        assertEquals(64 * 2, monoOut.remaining())

        // 2. Seamless transition to 24-bit 96 kHz stereo FLAC buffer
        val flacOutFmt = processor.configure(AudioFormat(96_000, 2, C.ENCODING_PCM_24BIT))
        assertEquals(C.ENCODING_PCM_FLOAT, flacOutFmt.encoding)
        processor.flush(AudioProcessor.StreamMetadata.DEFAULT)

        val flacIn = ByteBuffer.allocateDirect(32 * 2 * 3).order(ByteOrder.nativeOrder())
        repeat(32 * 2) {
            flacIn.put(0x00)
            flacIn.put(0x10)
            flacIn.put(0x20)
        }
        flacIn.flip()
        processor.queueInput(flacIn)
        val flacOut = processor.output
        assertEquals(32 * 2 * 4, flacOut.remaining())
    }

    @Test
    fun iso226PsychoacousticContourCompensatesQuietListeningAndDisappearsLoud() {
        val (lowLoud, highLoud) = SonoraAudiophileDspCore.computeIso226ContourDb(0.90)
        assertEquals(0.0, lowLoud, 1e-6)
        assertEquals(0.0, highLoud, 1e-6)

        val (lowMid, highMid) = SonoraAudiophileDspCore.computeIso226ContourDb(0.45)
        val (lowQuiet, highQuiet) = SonoraAudiophileDspCore.computeIso226ContourDb(0.15)
        assertTrue(lowQuiet > lowMid && lowMid > 0.5)
        assertTrue(highQuiet > highMid && highMid > 0.2)
        assertTrue(lowQuiet <= 5.2 && highQuiet <= 2.8)
    }

    @Test
    fun realTime16BandFftSpectrumDetectsDistinctBassVsTrebleTones() {
        val sr = 48_000
        val frames = 4096

        fun captureSpectrum(freqHz: Double): FloatArray {
            val core = SonoraAudiophileDspCore()
            core.configureSampleRate(sr)
            var latest = FloatArray(16)
            core.onSpectrumFrame = { latest = it.copyOf() }
            val buf = DoubleArray(frames * 2)
            for (f in 0 until frames) {
                val s = 0.6 * sin(2.0 * PI * freqHz * f / sr)
                buf[f * 2] = s
                buf[f * 2 + 1] = s
            }
            core.processStereoFrames(buf, frames)
            return latest
        }

        val bassSpec = captureSpectrum(375.0)
        val highSpec = captureSpectrum(6000.0)

        val bassPeakIdx = bassSpec.indices.maxByOrNull { bassSpec[it] } ?: -1
        val highPeakIdx = highSpec.indices.maxByOrNull { highSpec[it] } ?: -1
        assertTrue("Bass peak idx=$bassPeakIdx should be in low bands", bassPeakIdx in 0..4)
        assertTrue("High peak idx=$highPeakIdx should be in upper bands", highPeakIdx >= 9)
        assertTrue(bassSpec[bassPeakIdx] > 0.35f)
        assertTrue(highSpec[highPeakIdx] > 0.35f)
    }

    @Test
    fun lastSessionAndPerDeviceProfilesSerializeRoundTripCleanly() {
        val session = LastSessionState(
            source = PlaybackSource.OFFLINE,
            queueTitle = "Discovery",
            trackUri = "content://doc/track_03.flac",
            positionMs = 142_500L
        )
        val sessionJson = AppPreferencesRepository.serializeLastSessionJson(session)
        assertEquals(session, AppPreferencesRepository.parseLastSessionJson(sessionJson))

        val profiles = mapOf(
            "BT:Sony WH-1000XM5" to DeviceAudioProfile(
                deviceKey = "BT:Sony WH-1000XM5",
                deviceLabel = "Sony WH-1000XM5",
                bitPerfectDirect = false,
                eqEnabled = true,
                eqPreset = EqPreset.HIFI_FLAC,
                eqBandGainsDb = listOf(2f, 0.5f, 0f, 1.5f, 3f),
                bassBoostStrength = 200,
                stereoWidthPercent = 120,
                crossfeedEnabled = true,
                tubeWarmthPercent = 30,
                carCompressorEnabled = false,
                limiterEnabled = true,
                psychoacousticContourEnabled = true
            )
        )
        val profJson = AppPreferencesRepository.serializeDeviceProfilesJson(profiles)
        val parsed = AppPreferencesRepository.parseDeviceProfilesJson(profJson)
        assertNotNull(parsed["BT:Sony WH-1000XM5"])
        assertEquals(profiles["BT:Sony WH-1000XM5"], parsed["BT:Sony WH-1000XM5"])
    }
}
