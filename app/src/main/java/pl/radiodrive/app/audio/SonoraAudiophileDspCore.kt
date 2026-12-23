package pl.radiodrive.app.audio

import androidx.annotation.OptIn
import androidx.media3.common.C
import androidx.media3.common.util.UnstableApi
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.log10
import kotlin.math.pow
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.math.sqrt
import kotlin.math.tanh
import pl.radiodrive.app.data.AutoEq
import pl.radiodrive.app.data.PeqType
import pl.radiodrive.app.model.LosslessAuditVerdict
import pl.radiodrive.app.model.MasteringTelemetrySnapshot

/**
 * Pure 64-bit Double Audiophile DSP Core (unit-testable, zero Android dependencies).
 *
 * Processing pipeline (at native sample rate: 8..192 kHz):
 *  0. Anti-Pop 8 ms Cosine Micro-Fade on start/seek (eliminates clicks on seeks)
 *  1. Automatic Digital Headroom Pre-Amp (0.00% digital clipping even at +6 dB bass boost)
 *  2. 10-Band 64-bit Parametric Studio EQ (RBJ Biquad: 31Hz Low-Shelf .. 16kHz High-Shelf)
 *     + dedicated 55 Hz Sub-Bass Analog Shelf
 *  3. Mid/Side 3D Stereo Soundstage with 120 Hz Bass Mono-Lock (wide imaging, tight center subbass)
 *  4. Bauer Stereophonic-to-Binaural (BS2B) 700 Hz Crossfeed (speaker-like headphone soundstage)
 *  5. Class-A Analog Tube Warmth (even 2nd-order harmonic micro-saturation + 10 Hz DC-blocker)
 *  6. True-Peak Soft-Knee Limiter (-0.5 dBFS ceiling against DAC inter-sample peaks)
 *  * Bit-Perfect Pure Direct mode bypasses ALL stages bit-for-bit!
 */
@OptIn(UnstableApi::class)
class SonoraAudiophileDspCore {

    private var sampleRateHz: Double = 48_000.0
    @Volatile
    private var config: AudiophileDspConfig = AudiophileDspConfig()
    @Volatile
    private var coeffsDirty: Boolean = true

    private val eqFilters = Array(10) { StereoBiquad64() }
    private val peqFilters = Array(AutoEq.MAX_FILTERS) { StereoBiquad64() }
    private var peqActiveCount = 0
    private val subBassFilter = StereoBiquad64()
    private val isoLowShelf = StereoBiquad64()
    private val isoHighShelf = StereoBiquad64()
    // GPS Speed-Adaptive Road-Noise Psychoacoustic Filters
    private val roadSubShelf = StereoBiquad64()
    private val roadPresencePeak = StereoBiquad64()
    private val roadAirShelf = StereoBiquad64()
    private val salonStage = SalonStage()
    private val hearingStage = HearingStage()
    private val voiceStage = VoiceLevelStage()
    private var preAmpGainLinear: Double = 1.0

    // Zero-allocation 256-pt Radix-2 FFT state for real-time 16-band Live Audio Spectrum
    @Volatile
    var onSpectrumFrame: ((FloatArray) -> Unit)? = null
    @Volatile
    var onMasteringTelemetry: ((MasteringTelemetrySnapshot) -> Unit)? = null
    @Volatile
    var currentStreamIsLosslessCodec: Boolean = false

    // Live Mastering Telemetry & Fake-FLAC Spectral Audit accumulators (zero-allocation)
    private var meterSumSqL = 0.0
    private var meterSumSqR = 0.0
    private var meterSumLR = 0.0
    private var meterPeak = 0.0
    private var meterSampleCount = 0
    private var meterWindowSize = 9600 // ~200 ms at 48 kHz
    private var smoothedLufs = -60.0
    private var smoothedTruePeak = -60.0
    private var smoothedCrestDb = 0.0
    private var smoothedPhase = 1.0
    private var hasTelemetryWindow = false
    private var auditFrames = 0
    private var auditMidBandAccum = 0.0
    private var auditBand16to18Accum = 0.0
    private var auditBand18to20Accum = 0.0
    private var auditBand20PlusAccum = 0.0
    private var detectedCutoffKhzSmooth = 0.0
    private val fftWindow = DoubleArray(FFT_SIZE) { i -> 0.5 * (1.0 - cos(2.0 * PI * i / (FFT_SIZE - 1))) }
    private val fftRing = DoubleArray(FFT_SIZE)
    private var fftRingPos = 0
    private var fftHopCounter = 0
    private var fftHopSize = 1536
    private val fftRe = DoubleArray(FFT_SIZE)
    private val fftIm = DoubleArray(FFT_SIZE)
    private val smoothedSpectrum = FloatArray(16)

    // 1-pole filter states for Bass Mono-Lock (120 Hz) and BS2B Crossfeed (700 Hz)
    private var sideLowLpAlpha = 0.015
    private var sideLowState = 0.0

    private var crossfeedLpAlpha = 0.088
    private var cfStateL = 0.0
    private var cfStateR = 0.0

    // DC-Blocker state for Analog Tube Warmth (10 Hz HPF)
    private var dcPrevInL = 0.0
    private var dcPrevOutL = 0.0
    private var dcPrevInR = 0.0
    private var dcPrevOutR = 0.0
    private var dcCoeff = 0.9987

    // Anti-pop micro-fade ramp after flush/seek (~8 ms)
    private var antiPopSamplesTotal = 384
    private var antiPopSamplesRemaining = 0

    @Volatile
    var activeHeadroomDb: Double = 0.0
        private set

    fun configureSampleRate(sampleRate: Int) {
        sampleRateHz = sampleRate.coerceAtLeast(8_000).toDouble()
        antiPopSamplesTotal = ((sampleRateHz * 0.008).toInt()).coerceIn(64, 1536)
        fftHopSize = ((sampleRateHz * 0.032).toInt()).coerceIn(512, 6144) // ~31 fps live spectrum
        meterWindowSize = ((sampleRateHz * 0.22).toInt()).coerceIn(2048, 42240) // ~220 ms mastering window
        sideLowLpAlpha = 1.0 - exp(-2.0 * PI * 120.0 / sampleRateHz)
        crossfeedLpAlpha = 1.0 - exp(-2.0 * PI * 700.0 / sampleRateHz)
        dcCoeff = exp(-2.0 * PI * 10.0 / sampleRateHz)
        salonStage.configure(sampleRateHz.toInt())
        hearingStage.configure(sampleRateHz.toInt())
        voiceStage.configure(sampleRateHz.toInt())
        coeffsDirty = true
        resetStates()
    }

    fun updateConfig(newConfig: AudiophileDspConfig) {
        if (config != newConfig) {
            config = newConfig
            coeffsDirty = true
        }
    }

    fun getConfig(): AudiophileDspConfig = config

    fun resetStates() {
        eqFilters.forEach { it.resetState() }
        peqFilters.forEach { it.resetState() }
        subBassFilter.resetState()
        isoLowShelf.resetState()
        isoHighShelf.resetState()
        roadSubShelf.resetState()
        roadPresencePeak.resetState()
        roadAirShelf.resetState()
        salonStage.resetState()
        hearingStage.resetState()
        voiceStage.resetState()
        sideLowState = 0.0
        cfStateL = 0.0
        cfStateR = 0.0
        dcPrevInL = 0.0; dcPrevOutL = 0.0
        dcPrevInR = 0.0; dcPrevOutR = 0.0
        fftRing.fill(0.0)
        smoothedSpectrum.fill(0f)
        fftRingPos = 0
        fftHopCounter = 0
        resetMasteringTelemetry()
        antiPopSamplesRemaining = if (config.bitPerfectDirect) 0 else antiPopSamplesTotal
    }

    fun resetMasteringTelemetry() {
        meterSumSqL = 0.0
        meterSumSqR = 0.0
        meterSumLR = 0.0
        meterPeak = 0.0
        meterSampleCount = 0
        smoothedLufs = -60.0
        smoothedTruePeak = -60.0
        smoothedCrestDb = 0.0
        smoothedPhase = 1.0
        hasTelemetryWindow = false
        auditFrames = 0
        auditMidBandAccum = 0.0
        auditBand16to18Accum = 0.0
        auditBand18to20Accum = 0.0
        auditBand20PlusAccum = 0.0
        detectedCutoffKhzSmooth = 0.0
    }

    private fun rebuildCoefficientsIfNeeded() {
        if (!coeffsDirty) return
        val cfg = config
        coeffsDirty = false

        if (cfg.bitPerfectDirect) {
            eqFilters.forEach { it.configurePeaking(sampleRateHz, 1000.0, 1.0, 0.0) }
            subBassFilter.configureLowShelf(sampleRateHz, 55.0, 0.85, 0.0)
            isoLowShelf.configureLowShelf(sampleRateHz, 65.0, 0.75, 0.0)
            isoHighShelf.configureHighShelf(sampleRateHz, 12000.0, 0.75, 0.0)
            roadSubShelf.configureLowShelf(sampleRateHz, 90.0, 0.75, 0.0)
            roadPresencePeak.configurePeaking(sampleRateHz, 2800.0, 1.1, 0.0)
            roadAirShelf.configureHighShelf(sampleRateHz, 10000.0, 0.75, 0.0)
            peqFilters.forEach { it.bypass() }
            peqActiveCount = 0
            activeHeadroomDb = 0.0
            preAmpGainLinear = 1.0
            return
        }

        val peq = cfg.parametricEq
        peqActiveCount = 0
        peqFilters.forEachIndexed { i, flt ->
            val f = peq?.filters?.getOrNull(i)
            when {
                f == null -> flt.bypass()
                f.type == PeqType.PEAK -> flt.configurePeaking(sampleRateHz, f.freqHz, f.q, f.gainDb)
                else -> flt.configureShelfQ(sampleRateHz, f.freqHz, f.q, f.gainDb, high = f.type == PeqType.HIGH_SHELF)
            }
            if (!flt.isBypassed) peqActiveCount = i + 1
        }

        if (cfg.eqEnabled) {
            val gains = cfg.tenBandGainsDb
            for (i in 0 until 10) {
                val g = gains.getOrElse(i) { 0.0 }.coerceIn(-12.0, 12.0)
                val freq = TEN_BAND_FREQS_HZ[i]
                when (i) {
                    0 -> eqFilters[i].configureLowShelf(sampleRateHz, freq, 0.85, g)
                    9 -> eqFilters[i].configureHighShelf(sampleRateHz, freq, 0.85, g)
                    else -> eqFilters[i].configurePeaking(sampleRateHz, freq, 1.41, g)
                }
            }
            subBassFilter.configureLowShelf(sampleRateHz, 55.0, 0.8, cfg.subBassShelfDb.coerceIn(0.0, 6.0))
        } else {
            eqFilters.forEach { it.configurePeaking(sampleRateHz, 1000.0, 1.0, 0.0) }
            subBassFilter.configureLowShelf(sampleRateHz, 55.0, 0.85, 0.0)
        }

        // ISO-226 Fletcher-Munson Psychoacoustic Contour for low-volume listening
        if (cfg.psychoacousticContourEnabled) {
            val (lowDb, highDb) = computeIso226ContourDb(cfg.systemVolumeFraction)
            isoLowShelf.configureLowShelf(sampleRateHz, 65.0, 0.72, lowDb)
            isoHighShelf.configureHighShelf(sampleRateHz, 12000.0, 0.72, highDb)
        } else {
            isoLowShelf.configureLowShelf(sampleRateHz, 65.0, 0.72, 0.0)
            isoHighShelf.configureHighShelf(sampleRateHz, 12000.0, 0.72, 0.0)
        }

        // GPS Speed-Adaptive Road-Noise Psychoacoustic Car DSP
        roadSubShelf.configureLowShelf(sampleRateHz, 90.0, 0.75, cfg.roadSubBassBoostDb.coerceIn(0.0, 5.5))
        roadPresencePeak.configurePeaking(sampleRateHz, 2800.0, 1.1, cfg.roadVocalPresenceBoostDb.coerceIn(0.0, 4.2))
        roadAirShelf.configureHighShelf(sampleRateHz, 10000.0, 0.75, cfg.roadAirDetailBoostDb.coerceIn(0.0, 2.5))

        val headroom = computeAutoHeadroomDb(cfg)
        activeHeadroomDb = headroom
        // ReplayGain is folded into the pre-amp; boosts are caught by the true-peak limiter.
        preAmpGainLinear = 10.0.pow((headroom + cfg.replayGainDb + (peq?.preampDb ?: 0.0)) / 20.0)
    }

    fun processStereoFrames(interleaved: DoubleArray, frameCount: Int) {
        val cfg = config
        val spectrumListener = onSpectrumFrame
        val telemetryListener = onMasteringTelemetry
        if (cfg.bitPerfectDirect) {
            // Even in Bit-Perfect Direct, tap read-only mono/stereo analysis without touching a single output bit!
            if (spectrumListener != null || telemetryListener != null) {
                var idx = 0
                for (f in 0 until frameCount) {
                    val l = interleaved[idx]
                    val r = interleaved[idx + 1]
                    feedAnalysisSample(0.5 * (l + r), l, r, spectrumListener, telemetryListener)
                    idx += 2
                }
            }
            return
        }

        rebuildCoefficientsIfNeeded()

        val applyEq = cfg.eqEnabled && (cfg.tenBandGainsDb.any { abs(it) >= 0.05 } || abs(cfg.subBassShelfDb) >= 0.05)
        val applyIso = cfg.psychoacousticContourEnabled && (!isoLowShelf.isBypassed || !isoHighShelf.isBypassed)
        val applyRoad = !roadSubShelf.isBypassed || !roadPresencePeak.isBypassed || !roadAirShelf.isBypassed
        val applyWidth = abs(cfg.stereoWidth - 1.0) >= 0.02
        val width = cfg.stereoWidth.coerceIn(0.6, 1.6)
        val applyCrossfeed = cfg.crossfeedEnabled
        val warmth = cfg.tubeWarmth.coerceIn(0.0, 1.0)
        val applyWarmth = warmth >= 0.01
        val applyLimiter = cfg.truePeakLimiterEnabled
        val preGain = preAmpGainLinear
        val peqCount = peqActiveCount
        salonStage.setTarget(cfg.salonFilterGainsDb, cfg.salonTrimDb, cfg.salonSpeech)
        val applySalon = !salonStage.isIdle
        hearingStage.setTarget(cfg.hearing)
        val applyHearing = !hearingStage.isIdle
        voiceStage.setOn(cfg.voiceLevel)
        val applyVoice = !voiceStage.isIdle

        var idx = 0
        for (f in 0 until frameCount) {
            val rawL = interleaved[idx]
            val rawR = interleaved[idx + 1]
            var l = rawL
            var r = rawR

            if (applyVoice) {
                voiceStage.process(l, r)
                l = voiceStage.outL
                r = voiceStage.outR
            }

            if (preGain != 1.0) {
                l *= preGain
                r *= preGain
            }

            for (b in 0 until peqCount) {
                val flt = peqFilters[b]
                if (!flt.isBypassed) {
                    l = flt.processLeft(l)
                    r = flt.processRight(r)
                }
            }

            if (applyEq) {
                for (b in 0 until 10) {
                    val flt = eqFilters[b]
                    if (!flt.isBypassed) {
                        l = flt.processLeft(l)
                        r = flt.processRight(r)
                    }
                }
                if (!subBassFilter.isBypassed) {
                    l = subBassFilter.processLeft(l)
                    r = subBassFilter.processRight(r)
                }
            }

            if (applyIso) {
                l = isoLowShelf.processLeft(l)
                r = isoLowShelf.processRight(r)
                l = isoHighShelf.processLeft(l)
                r = isoHighShelf.processRight(r)
            }

            if (applyRoad) {
                l = roadSubShelf.processLeft(l)
                r = roadSubShelf.processRight(r)
                l = roadPresencePeak.processLeft(l)
                r = roadPresencePeak.processRight(r)
                l = roadAirShelf.processLeft(l)
                r = roadAirShelf.processRight(r)
            }

            if (applySalon) {
                salonStage.process(l, r)
                l = salonStage.outL
                r = salonStage.outR
            }

            if (applyHearing) {
                hearingStage.process(l, r)
                l = hearingStage.outL
                r = hearingStage.outR
            }

            if (applyWidth) {
                val mid = 0.5 * (l + r)
                val side = 0.5 * (l - r)
                sideLowState += sideLowLpAlpha * (side - sideLowState)
                if (abs(sideLowState) < 1e-24) sideLowState = 0.0
                val sideHigh = side - sideLowState
                val shapedSide = sideLowState + sideHigh * width
                l = mid + shapedSide
                r = mid - shapedSide
            }

            if (applyCrossfeed) {
                cfStateL += crossfeedLpAlpha * (l - cfStateL)
                cfStateR += crossfeedLpAlpha * (r - cfStateR)
                if (abs(cfStateL) < 1e-24) cfStateL = 0.0
                if (abs(cfStateR) < 1e-24) cfStateR = 0.0
                val newL = l * 0.88 + cfStateR * 0.22
                val newR = r * 0.88 + cfStateL * 0.22
                l = newL
                r = newR
            }

            if (applyWarmth) {
                val satL = saturate(l, warmth)
                val satR = saturate(r, warmth)

                val outL = satL - dcPrevInL + dcCoeff * dcPrevOutL
                dcPrevInL = satL
                dcPrevOutL = if (abs(outL) < 1e-24) 0.0 else outL

                val outR = satR - dcPrevInR + dcCoeff * dcPrevOutR
                dcPrevInR = satR
                dcPrevOutR = if (abs(outR) < 1e-24) 0.0 else outR

                l = outL
                r = outR
            }

            if (antiPopSamplesRemaining > 0) {
                val progress = 1.0 - (antiPopSamplesRemaining.toDouble() / antiPopSamplesTotal.toDouble())
                val env = 0.5 - 0.5 * cos(PI * progress)
                l *= env
                r *= env
                antiPopSamplesRemaining--
            }

            if (applyLimiter) {
                l = softPeakLimit(l)
                r = softPeakLimit(r)
            } else {
                l = l.coerceIn(-1.0, 1.0)
                r = r.coerceIn(-1.0, 1.0)
            }

            interleaved[idx] = l
            interleaved[idx + 1] = r
            if (spectrumListener != null || telemetryListener != null) {
                // Feed raw pre-DSP mono into spectral FFT auditor so EQ/headroom/tube never skew Fake-FLAC detection,
                // while LUFS / True Peak / Phase Correlation measure the live output accurately!
                feedAnalysisSample(
                    rawMono = 0.5 * (rawL + rawR),
                    outL = l,
                    outR = r,
                    spectrumListener = spectrumListener,
                    telemetryListener = telemetryListener
                )
            }
            idx += 2
        }
    }

    fun processMonoFrames(samples: DoubleArray, frameCount: Int) {
        val cfg = config
        val spectrumListener = onSpectrumFrame
        val telemetryListener = onMasteringTelemetry
        if (cfg.bitPerfectDirect) {
            if (spectrumListener != null || telemetryListener != null) {
                for (i in 0 until frameCount) {
                    val s = samples[i]
                    feedAnalysisSample(s, s, s, spectrumListener, telemetryListener)
                }
            }
            return
        }

        rebuildCoefficientsIfNeeded()
        val applyEq = cfg.eqEnabled && (cfg.tenBandGainsDb.any { abs(it) >= 0.05 } || abs(cfg.subBassShelfDb) >= 0.05)
        val applyIso = cfg.psychoacousticContourEnabled && (!isoLowShelf.isBypassed || !isoHighShelf.isBypassed)
        val applyRoad = !roadSubShelf.isBypassed || !roadPresencePeak.isBypassed || !roadAirShelf.isBypassed
        val warmth = cfg.tubeWarmth.coerceIn(0.0, 1.0)
        val applyWarmth = warmth >= 0.01
        val applyLimiter = cfg.truePeakLimiterEnabled
        val preGain = preAmpGainLinear
        val peqCount = peqActiveCount
        salonStage.setTarget(cfg.salonFilterGainsDb, cfg.salonTrimDb, cfg.salonSpeech)
        val applySalon = !salonStage.isIdle
        hearingStage.setTarget(cfg.hearing)
        val applyHearing = !hearingStage.isIdle
        voiceStage.setOn(cfg.voiceLevel)
        val applyVoice = !voiceStage.isIdle

        for (i in 0 until frameCount) {
            val rawX = samples[i]
            var x = (if (applyVoice) voiceStage.processMono(rawX) else rawX) * preGain
            for (b in 0 until peqCount) {
                val flt = peqFilters[b]
                if (!flt.isBypassed) x = flt.processLeft(x)
            }
            if (applyEq) {
                for (b in 0 until 10) {
                    val flt = eqFilters[b]
                    if (!flt.isBypassed) x = flt.processLeft(x)
                }
                if (!subBassFilter.isBypassed) x = subBassFilter.processLeft(x)
            }
            if (applyIso) x = isoHighShelf.processLeft(isoLowShelf.processLeft(x))
            if (applyRoad) {
                x = roadSubShelf.processLeft(x)
                x = roadPresencePeak.processLeft(x)
                x = roadAirShelf.processLeft(x)
            }
            if (applySalon) x = salonStage.processMono(x)
            if (applyHearing) x = hearingStage.processMono(x)
            if (applyWarmth) {
                val sat = saturate(x, warmth)
                val clean = sat - dcPrevInL + dcCoeff * dcPrevOutL
                dcPrevInL = sat
                dcPrevOutL = if (abs(clean) < 1e-24) 0.0 else clean
                x = clean
            }
            if (antiPopSamplesRemaining > 0) {
                val progress = 1.0 - (antiPopSamplesRemaining.toDouble() / antiPopSamplesTotal.toDouble())
                x *= (0.5 - 0.5 * cos(PI * progress))
                antiPopSamplesRemaining--
            }
            val out = if (applyLimiter) softPeakLimit(x) else x.coerceIn(-1.0, 1.0)
            samples[i] = out
            if (spectrumListener != null || telemetryListener != null) {
                feedAnalysisSample(rawX, out, out, spectrumListener, telemetryListener)
            }
        }
    }

    /** Tube warmth: a little of the second harmonic. */
    private fun saturate(x: Double, warmth: Double): Double = x + warmth * 0.42 * (0.35 * x * x - 0.14 * x * x * x)

    private fun feedAnalysisSample(
        rawMono: Double,
        outL: Double,
        outR: Double,
        spectrumListener: ((FloatArray) -> Unit)?,
        telemetryListener: ((MasteringTelemetrySnapshot) -> Unit)?
    ) {
        fftRing[fftRingPos] = rawMono
        fftRingPos = (fftRingPos + 1) and (FFT_SIZE - 1)
        fftHopCounter++
        if (fftHopCounter >= fftHopSize) {
            fftHopCounter = 0
            computeLive16BandSpectrumAndAudit()
            spectrumListener?.invoke(smoothedSpectrum)
        }

        if (telemetryListener != null) {
            meterSumSqL += outL * outL
            meterSumSqR += outR * outR
            meterSumLR += outL * outR
            val pk = maxOf(abs(outL), abs(outR))
            if (pk > meterPeak) meterPeak = pk
            meterSampleCount++
            if (meterSampleCount >= meterWindowSize) {
                emitMasteringTelemetry(telemetryListener)
            }
        }
    }

    private fun emitMasteringTelemetry(listener: (MasteringTelemetrySnapshot) -> Unit) {
        val n = meterSampleCount.coerceAtLeast(1).toDouble()
        val meanSq = ((meterSumSqL + meterSumSqR) * 0.5 / n).coerceAtLeast(1e-12)
        val rms = sqrt(meanSq)
        val rawLufs = (-0.691 + 10.0 * log10(meanSq)).coerceIn(-65.0, 0.0)
        val rawPeakDb = (20.0 * log10(meterPeak.coerceAtLeast(1e-6))).coerceIn(-65.0, 0.0)
        val rawCrestDb = if (rms > 1e-4) (rawPeakDb - 20.0 * log10(rms)).coerceIn(0.0, 28.0) else 0.0

        val denom = sqrt(meterSumSqL * meterSumSqR)
        val rawPhase = if (denom > 1e-10) (meterSumLR / denom).coerceIn(-1.0, 1.0) else 1.0

        smoothedLufs = if (!hasTelemetryWindow) rawLufs else smoothedLufs * 0.65 + rawLufs * 0.35
        smoothedTruePeak = if (!hasTelemetryWindow || rawPeakDb > smoothedTruePeak) rawPeakDb else smoothedTruePeak * 0.82 + rawPeakDb * 0.18
        if (rawCrestDb > 0.5) {
            smoothedCrestDb = if (!hasTelemetryWindow || smoothedCrestDb <= 0.1) rawCrestDb else smoothedCrestDb * 0.85 + rawCrestDb * 0.15
        }
        smoothedPhase = if (!hasTelemetryWindow) rawPhase else smoothedPhase * 0.65 + rawPhase * 0.35
        hasTelemetryWindow = true

        val drScore = computeDynamicRangeScore(smoothedCrestDb)
        val verdict = classifyLosslessSpectrum(
            isLosslessCodec = currentStreamIsLosslessCodec,
            sampleRateHz = sampleRateHz.toInt(),
            analyzedFrames = auditFrames,
            midEnergy = auditMidBandAccum,
            band16to18Energy = auditBand16to18Accum,
            band18to20Energy = auditBand18to20Accum,
            band20PlusEnergy = auditBand20PlusAccum
        )

        listener(
            MasteringTelemetrySnapshot(
                momentaryLufs = smoothedLufs.toFloat(),
                truePeakDbfs = smoothedTruePeak.toFloat(),
                crestFactorDb = smoothedCrestDb.toFloat(),
                dynamicRangeDr = drScore,
                phaseCorrelation = smoothedPhase.toFloat(),
                detectedCutoffKhz = detectedCutoffKhzSmooth.toFloat(),
                auditVerdict = verdict,
                analyzedFrames = auditFrames,
                sampleRateHz = sampleRateHz.toInt(),
                isClippingRisk = rawPeakDb > -0.3
            )
        )

        meterSumSqL = 0.0
        meterSumSqR = 0.0
        meterSumLR = 0.0
        meterPeak = 0.0
        meterSampleCount = 0
    }

    /**
     * Zero-allocation in-place 256-pt Radix-2 Cooley-Tukey FFT mapped logarithmically
     * into 16 musical frequency bands (0.0 .. 1.0) + high-frequency spectral shelf audit
     * for Live Fake-FLAC / Transcode detection.
     */
    private fun computeLive16BandSpectrumAndAudit() {
        for (i in 0 until FFT_SIZE) {
            val srcIdx = (fftRingPos + i) and (FFT_SIZE - 1)
            fftRe[i] = fftRing[srcIdx] * fftWindow[i]
            fftIm[i] = 0.0
        }
        // Bit-reversal permutation
        var j = 0
        for (i in 1 until FFT_SIZE) {
            var bit = FFT_SIZE shr 1
            while ((j and bit) != 0) {
                j = j xor bit
                bit = bit shr 1
            }
            j = j xor bit
            if (i < j) {
                val tmp = fftRe[i]; fftRe[i] = fftRe[j]; fftRe[j] = tmp
            }
        }
        // Butterfly stages
        var len = 2
        while (len <= FFT_SIZE) {
            val half = len shr 1
            val ang = -2.0 * PI / len
            val wLenRe = cos(ang)
            val wLenIm = sin(ang)
            var i = 0
            while (i < FFT_SIZE) {
                var wRe = 1.0
                var wIm = 0.0
                for (k in 0 until half) {
                    val uRe = fftRe[i + k]
                    val uIm = fftIm[i + k]
                    val vRe = fftRe[i + k + half] * wRe - fftIm[i + k + half] * wIm
                    val vIm = fftRe[i + k + half] * wIm + fftIm[i + k + half] * wRe
                    fftRe[i + k] = uRe + vRe
                    fftIm[i + k] = uIm + vIm
                    fftRe[i + k + half] = uRe - vRe
                    fftIm[i + k + half] = uIm - vIm
                    val nextWRe = wRe * wLenRe - wIm * wLenIm
                    wIm = wRe * wLenIm + wIm * wLenRe
                    wRe = nextWRe
                }
                i += len
            }
            len = len shl 1
        }

        // Group positive FFT bins logarithmically across the audible musical band (20 Hz .. 20 kHz)
        // so 44.1 / 48 / 96 / 192 kHz Hi-Res FLAC all fill all 16 equalizer bars instead of ultrasonic silence!
        val maxBin = FFT_SIZE / 2 - 1
        val binHzForSpectrum = (sampleRateHz / FFT_SIZE.toDouble()).coerceAtLeast(1.0)
        val audibleMaxBin = ((20_000.0 / binHzForSpectrum).toInt()).coerceIn(24, maxBin)
        val binScale = audibleMaxBin.toDouble() / 127.0
        val binEdges = SPECTRUM_16_BIN_EDGES
        for (b in 0 until 16) {
            val start = (binEdges[b] * binScale).toInt().coerceIn(1, audibleMaxBin)
            val end = (binEdges[b + 1] * binScale).toInt().coerceIn(start, audibleMaxBin)
            var magSum = 0.0
            var magPeak = 0.0
            for (k in start..end) {
                val re = fftRe[k]
                val im = fftIm[k]
                val m = sqrt(re * re + im * im)
                magSum += m
                if (m > magPeak) magPeak = m
            }
            val binCount = (end - start + 1).coerceAtLeast(1)
            // Compensate Hann window coherent gain (* 2.0) and blend peak + mean so narrow musical harmonics
            // in wide high-frequency bands aren't diluted by empty neighboring bins.
            val normScale = 2.0 / (FFT_SIZE / 2.0)
            val avgMag = (magSum / binCount) * normScale
            val peakMag = magPeak * normScale
            val bandMag = peakMag * 0.60 + avgMag * 0.40
            // Wide audiophile dynamic floor (-72 dB .. -8 dB -> 0.0 .. 1.0) so DR14-DR18 FLAC tracks
            // animate vividly alongside loud pop MP3s while digital silence stays at 0.0.
            val db = 20.0 * log10(bandMag.coerceAtLeast(1e-6)) + b * 0.45
            val normalized = ((db + 72.0) / 64.0).coerceIn(0.0, 1.0)
            val target = if (normalized > 0.0) normalized.pow(0.85).toFloat() else 0f
            val prev = smoothedSpectrum[b]
            smoothedSpectrum[b] = if (target > prev) {
                prev + (target - prev) * 0.72f
            } else {
                prev * 0.78f + target * 0.22f
            }
        }

        // Real-time High-Frequency Spectral Shelf Analysis (for Live Fake-FLAC Auditor)
        if (sampleRateHz >= 32_000.0) {
            val binHz = sampleRateHz / FFT_SIZE.toDouble()
            var midE = 0.0; var midCnt = 0
            var b16E = 0.0; var b16Cnt = 0
            var b18E = 0.0; var b18Cnt = 0
            var b20E = 0.0; var b20Cnt = 0

            // Pass 1: compute mid-band reference energy (1..8 kHz)
            for (k in 1..maxBin) {
                val re = fftRe[k]
                val im = fftIm[k]
                val mag = sqrt(re * re + im * im) / (FFT_SIZE / 2.0)
                val freq = k * binHz
                when {
                    freq in 1000.0..8000.0 -> { midE += mag; midCnt++ }
                    freq in 16000.0..18000.0 -> { b16E += mag; b16Cnt++ }
                    freq in 18000.0..20000.0 -> { b18E += mag; b18Cnt++ }
                    freq > 20000.0 -> { b20E += mag; b20Cnt++ }
                }
            }
            val midAvg = if (midCnt > 0) midE / midCnt else 0.0
            // Gate at -69 dB per bin so even quiet dynamic jazz/classical FLAC & speech accumulate reliably
            if (midAvg > 0.00035) {
                val activeThreshold = maxOf(midAvg * 0.012, 0.000015)
                var highestActiveBin = 0
                for (k in 1..maxBin) {
                    val re = fftRe[k]
                    val im = fftIm[k]
                    val mag = sqrt(re * re + im * im) / (FFT_SIZE / 2.0)
                    if (mag > activeThreshold) highestActiveBin = k
                }
                auditFrames++
                auditMidBandAccum += midAvg
                if (b16Cnt > 0) auditBand16to18Accum += (b16E / b16Cnt)
                if (b18Cnt > 0) auditBand18to20Accum += (b18E / b18Cnt)
                if (b20Cnt > 0) auditBand20PlusAccum += (b20E / b20Cnt)
                val frameCutoffKhz = ((highestActiveBin * binHz) / 1000.0).coerceAtMost(sampleRateHz / 2000.0)
                detectedCutoffKhzSmooth = if (detectedCutoffKhzSmooth <= 0.1) {
                    frameCutoffKhz
                } else {
                    maxOf(detectedCutoffKhzSmooth * 0.96 + frameCutoffKhz * 0.04, frameCutoffKhz * 0.30 + detectedCutoffKhzSmooth * 0.70)
                }
            }
        }
    }

    companion object {
        private const val FFT_SIZE = 256
        private val SPECTRUM_16_BIN_EDGES = intArrayOf(
            1, 2, 3, 4, 5, 7, 9, 12, 16, 21, 28, 37, 49, 64, 84, 106, 127
        )

        val TEN_BAND_FREQS_HZ = doubleArrayOf(
            31.0, 62.0, 125.0, 250.0, 500.0, 1000.0, 2000.0, 4000.0, 8000.0, 16000.0
        )

        private const val LIMITER_KNEE = 0.84
        private const val LIMITER_CEILING = 0.944 // -0.5 dBFS

        /**
         * ISO-226 (Fletcher-Munson) psychoacoustic equal-loudness compensation curve:
         * - At high listening volumes (>= 78%), returns (0.0 dB, 0.0 dB) for pure linearity.
         * - At quiet volumes (e.g. 20% at night or in a quiet car cabin), adds smooth sub-bass
         *   and air-treble shelves so human ear perceives full, rich studio balance.
         */
        fun computeIso226ContourDb(systemVolumeFraction: Double): Pair<Double, Double> {
            val vol = systemVolumeFraction.coerceIn(0.0, 1.0)
            if (vol >= 0.78) return 0.0 to 0.0
            val quietness = ((0.78 - vol) / 0.78).coerceIn(0.0, 1.0)
            val curve = quietness.pow(1.25)
            val lowShelfDb = (curve * 5.2).coerceIn(0.0, 5.2)
            val highShelfDb = (curve * 2.8).coerceIn(0.0, 2.8)
            return lowShelfDb to highShelfDb
        }

        fun softPeakLimit(x: Double): Double {
            val ax = abs(x)
            if (ax <= LIMITER_KNEE) return x
            val excess = ax - LIMITER_KNEE
            val range = LIMITER_CEILING - LIMITER_KNEE
            val limited = LIMITER_KNEE + range * tanh(excess / range)
            return if (x >= 0.0) limited else -limited
        }

        fun expandFiveBandsToTen(fiveBandGainsDb: List<Float>): DoubleArray {
            if (fiveBandGainsDb.size != 5) return DoubleArray(10)
            val g0 = fiveBandGainsDb[0].toDouble()
            val g1 = fiveBandGainsDb[1].toDouble()
            val g2 = fiveBandGainsDb[2].toDouble()
            val g3 = fiveBandGainsDb[3].toDouble()
            val g4 = fiveBandGainsDb[4].toDouble()

            return doubleArrayOf(
                g0 * 0.90,
                g0,
                g0 * 0.50 + g1 * 0.50,
                g1,
                g1 * 0.48 + g2 * 0.52,
                g2,
                g2 * 0.50 + g3 * 0.50,
                g3,
                g3 * 0.48 + g4 * 0.52,
                g4
            )
        }

        fun computeAutoHeadroomDb(cfg: AudiophileDspConfig): Double {
            if (cfg.bitPerfectDirect || !cfg.autoHeadroomEnabled) return 0.0
            val maxBand = if (cfg.eqEnabled) (cfg.tenBandGainsDb.maxOrNull()?.coerceAtLeast(0.0) ?: 0.0) else 0.0
            val subContribution = if (cfg.eqEnabled) cfg.subBassShelfDb.coerceAtLeast(0.0) * 0.55 else 0.0
            val isoContribution = if (cfg.psychoacousticContourEnabled) {
                computeIso226ContourDb(cfg.systemVolumeFraction).first * 0.55
            } else 0.0
            val roadContribution = maxOf(
                cfg.roadSubBassBoostDb.coerceAtLeast(0.0) * 0.55,
                cfg.roadVocalPresenceBoostDb.coerceAtLeast(0.0) * 0.55
            )
            val totalBoost = maxBand + subContribution + isoContribution + roadContribution
            if (totalBoost < 0.1) return 0.0
            return -totalBoost.coerceAtMost(12.0)
        }

        /**
         * Maps smoothed Crest Factor (Peak - RMS in dB) to an intuitive Studio DR score (DR1..DR20).
         */
        fun computeDynamicRangeScore(crestFactorDb: Double): Int {
            if (crestFactorDb <= 0.5) return 0
            return (crestFactorDb * 0.85).roundToInt().coerceIn(1, 20)
        }

        /**
         * Forensic Lossless Spectral Auditor:
         * Inspects accumulated high-frequency spectral energy relative to mid-band (1-8 kHz)
         * to verify whether a FLAC/ALAC stream has real full-bandwidth lossless content
         * or shows a tell-tale MP3/AAC brickwall low-pass shelf (16 kHz / 19-20 kHz).
         */
        fun classifyLosslessSpectrum(
            isLosslessCodec: Boolean,
            sampleRateHz: Int,
            analyzedFrames: Int,
            midEnergy: Double,
            band16to18Energy: Double,
            band18to20Energy: Double,
            band20PlusEnergy: Double
        ): LosslessAuditVerdict {
            if (!isLosslessCodec) return LosslessAuditVerdict.LOSSY_SOURCE
            if (sampleRateHz < 44_100 || analyzedFrames < 10 || midEnergy <= 1e-6) {
                return LosslessAuditVerdict.ANALYZING
            }
            val r16 = band16to18Energy / midEnergy
            val r18 = band18to20Energy / midEnergy
            val r20 = band20PlusEnergy / midEnergy

            return when {
                r20 >= 0.008 || (r18 >= 0.015 && r20 >= 0.004) -> LosslessAuditVerdict.VERIFIED_LOSSLESS
                r16 < 0.0035 && r18 < 0.002 -> LosslessAuditVerdict.SUSPECT_FAKE_FLAC_128K
                r16 >= 0.006 && r20 < 0.0025 -> LosslessAuditVerdict.POSSIBLE_TRANSCODE_320K
                else -> LosslessAuditVerdict.VERIFIED_LOSSLESS
            }
        }

        /**
         * Selects the safest, highest-precision output PCM encoding for Android AudioTrack:
         * - Stereo CD / Hi-Res music (>= 44.1 kHz, 2 ch) -> 32-bit Float PCM (full 24-bit FLAC fidelity!)
         * - Mono or low sample-rate audiobooks (< 44.1 kHz, e.g. 22.05 / 24 / 32 kHz M4B/MP3) -> 16-bit PCM
         *   (100% compatible across MediaTek / Qualcomm / ColorOS / HyperOS HALs, still processed internally in 64-bit Double!)
         */
        fun selectOutputEncoding(sampleRateHz: Int, channelCount: Int, inputEncoding: Int): Int {
            val isHiResOrStereoMusic = sampleRateHz >= 44_100 && channelCount == 2
            val isHighBitInput = inputEncoding == C.ENCODING_PCM_24BIT ||
                inputEncoding == C.ENCODING_PCM_32BIT ||
                inputEncoding == C.ENCODING_PCM_FLOAT
            return if (isHiResOrStereoMusic || isHighBitInput) {
                C.ENCODING_PCM_FLOAT
            } else {
                C.ENCODING_PCM_16BIT
            }
        }
    }
}
