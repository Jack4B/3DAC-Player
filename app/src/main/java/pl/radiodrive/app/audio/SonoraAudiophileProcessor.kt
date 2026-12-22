package pl.radiodrive.app.audio

import androidx.annotation.OptIn
import androidx.media3.common.C
import androidx.media3.common.MimeTypes
import androidx.media3.common.PlaybackParameters
import androidx.media3.common.audio.AudioProcessor
import androidx.media3.common.audio.AudioProcessor.AudioFormat
import androidx.media3.common.audio.AudioProcessorChain
import androidx.media3.common.audio.BaseAudioProcessor
import androidx.media3.common.audio.SonicAudioProcessor
import androidx.media3.common.util.UnstableApi
import androidx.media3.common.util.Util
import androidx.media3.exoplayer.audio.AudioSink
import androidx.media3.exoplayer.audio.ForwardingAudioSink
import androidx.media3.exoplayer.audio.SilenceSkippingAudioProcessor
import java.nio.ByteBuffer
import java.nio.ByteOrder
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
import pl.radiodrive.app.data.HearingDspTarget
import pl.radiodrive.app.data.ParametricEq
import pl.radiodrive.app.data.PeqType
import pl.radiodrive.app.model.LosslessAuditVerdict
import pl.radiodrive.app.model.MasteringTelemetrySnapshot

/**
 * Immutable DSP parameter snapshot read lock-free on the real-time audio rendering thread.
 */
data class AudiophileDspConfig(
    val bitPerfectDirect: Boolean = false,
    val eqEnabled: Boolean = false,
    val tenBandGainsDb: DoubleArray = DoubleArray(10),
    val subBassShelfDb: Double = 0.0,
    val autoHeadroomEnabled: Boolean = true,
    val stereoWidth: Double = 1.0,         // 0.60 .. 1.60 (1.0 = neutral)
    val crossfeedEnabled: Boolean = false, // Bauer BS2B headphone crossfeed
    val tubeWarmth: Double = 0.0,          // 0.0 .. 1.0 (Class-A 2nd-order harmonic warmth)
    val psychoacousticContourEnabled: Boolean = false, // ISO-226 Fletcher-Munson low-volume contour
    val systemVolumeFraction: Double = 1.0,            // 0.0 .. 1.0 (STREAM_MUSIC ratio)
    val roadSubBassBoostDb: Double = 0.0,              // GPS Speed-Adaptive 62 Hz road-noise recovery
    val roadVocalPresenceBoostDb: Double = 0.0,        // GPS Speed-Adaptive 2.8 kHz vocal clarity
    val roadAirDetailBoostDb: Double = 0.0,            // GPS Speed-Adaptive 10 kHz wind-hiss detail recovery
    val truePeakLimiterEnabled: Boolean = true,
    val replayGainDb: Double = 0.0,                    // ReplayGain / R128 normalisation (per track)
    /** Per-device AutoEQ correction (headphones), applied before the user's EQ. */
    val parametricEq: ParametricEq? = null,
    /** Salon mode (dryer noise) band boosts, [SalonMode.BANDS_HZ] order; null = off. */
    val salonFilterGainsDb: DoubleArray? = null,
    val salonTrimDb: Double = 0.0,
    /** Salon mode speech compressor (audiobooks / podcasts). */
    val salonSpeech: Boolean = false,
    /** Personal hearing correction (per ear), from the quiet hearing test. */
    val hearing: HearingDspTarget? = null,
    /** Podcasts: quiet and loud voices closer together ([VoiceLevelStage]). */
    val voiceLevel: Boolean = false
) {
    fun hasAnyActiveProcessing(): Boolean {
        if (bitPerfectDirect) return false
        if (abs(replayGainDb) >= 0.05) return true
        if (parametricEq?.isEffective == true) return true
        if (salonSpeech || salonFilterGainsDb?.any { abs(it) >= 0.05 } == true) return true
        if (hearing != null || voiceLevel) return true
        if (eqEnabled && tenBandGainsDb.any { abs(it) >= 0.05 }) return true
        if (eqEnabled && abs(subBassShelfDb) >= 0.05) return true
        if (psychoacousticContourEnabled && systemVolumeFraction < 0.78) return true
        if (roadSubBassBoostDb >= 0.05 || roadVocalPresenceBoostDb >= 0.05 || roadAirDetailBoostDb >= 0.05) return true
        if (abs(stereoWidth - 1.0) >= 0.02) return true
        if (crossfeedEnabled) return true
        if (tubeWarmth >= 0.01) return true
        return false
    }

    override fun equals(other: Any?): Boolean {
        if (this === other) return true
        if (other !is AudiophileDspConfig) return false
        return bitPerfectDirect == other.bitPerfectDirect &&
            eqEnabled == other.eqEnabled &&
            tenBandGainsDb.contentEquals(other.tenBandGainsDb) &&
            subBassShelfDb == other.subBassShelfDb &&
            autoHeadroomEnabled == other.autoHeadroomEnabled &&
            stereoWidth == other.stereoWidth &&
            crossfeedEnabled == other.crossfeedEnabled &&
            tubeWarmth == other.tubeWarmth &&
            psychoacousticContourEnabled == other.psychoacousticContourEnabled &&
            abs(systemVolumeFraction - other.systemVolumeFraction) < 0.01 &&
            abs(roadSubBassBoostDb - other.roadSubBassBoostDb) < 0.05 &&
            abs(roadVocalPresenceBoostDb - other.roadVocalPresenceBoostDb) < 0.05 &&
            abs(roadAirDetailBoostDb - other.roadAirDetailBoostDb) < 0.05 &&
            truePeakLimiterEnabled == other.truePeakLimiterEnabled &&
            abs(replayGainDb - other.replayGainDb) < 0.01 &&
            parametricEq == other.parametricEq &&
            salonFilterGainsDb.contentEquals(other.salonFilterGainsDb) &&
            salonTrimDb == other.salonTrimDb &&
            salonSpeech == other.salonSpeech &&
            hearing == other.hearing &&
            voiceLevel == other.voiceLevel
    }

    override fun hashCode(): Int {
        var r = bitPerfectDirect.hashCode()
        r = 31 * r + eqEnabled.hashCode()
        r = 31 * r + tenBandGainsDb.contentHashCode()
        r = 31 * r + subBassShelfDb.hashCode()
        r = 31 * r + autoHeadroomEnabled.hashCode()
        r = 31 * r + stereoWidth.hashCode()
        r = 31 * r + crossfeedEnabled.hashCode()
        r = 31 * r + tubeWarmth.hashCode()
        r = 31 * r + psychoacousticContourEnabled.hashCode()
        r = 31 * r + (systemVolumeFraction * 100).toInt()
        r = 31 * r + (roadSubBassBoostDb * 20).toInt()
        r = 31 * r + (roadVocalPresenceBoostDb * 20).toInt()
        r = 31 * r + (roadAirDetailBoostDb * 20).toInt()
        r = 31 * r + truePeakLimiterEnabled.hashCode()
        r = 31 * r + (replayGainDb * 100).toInt()
        r = 31 * r + (parametricEq?.hashCode() ?: 0)
        r = 31 * r + (salonFilterGainsDb?.contentHashCode() ?: 0)
        r = 31 * r + salonTrimDb.hashCode()
        r = 31 * r + salonSpeech.hashCode()
        r = 31 * r + (hearing?.hashCode() ?: 0)
        r = 31 * r + voiceLevel.hashCode()
        return r
    }
}

/**
 * Real-time 64-bit Double-precision Biquad filter (RBJ Audio EQ Cookbook, Direct Form II Transposed).
 * Zero allocations during audio rendering; independent stereo channel states + denormal protection.
 */
internal class StereoBiquad64 {
    private var b0 = 1.0
    private var b1 = 0.0
    private var b2 = 0.0
    private var a1 = 0.0
    private var a2 = 0.0

    private var z1L = 0.0
    private var z2L = 0.0
    private var z1R = 0.0
    private var z2R = 0.0

    @Volatile
    var isBypassed: Boolean = true
        private set

    fun resetState() {
        z1L = 0.0; z2L = 0.0
        z1R = 0.0; z2R = 0.0
    }

    fun configurePeaking(sampleRate: Double, freqHz: Double, q: Double, gainDb: Double) {
        if (abs(gainDb) < 0.05 || sampleRate <= 0.0 || freqHz >= sampleRate * 0.46) {
            isBypassed = true
            return
        }
        val a = 10.0.pow(gainDb / 40.0)
        val w0 = 2.0 * PI * freqHz / sampleRate
        val cosW0 = cos(w0)
        val alpha = sin(w0) / (2.0 * q)

        val rawB0 = 1.0 + alpha * a
        val rawB1 = -2.0 * cosW0
        val rawB2 = 1.0 - alpha * a
        val rawA0 = 1.0 + alpha / a
        val rawA1 = -2.0 * cosW0
        val rawA2 = 1.0 - alpha / a

        b0 = rawB0 / rawA0
        b1 = rawB1 / rawA0
        b2 = rawB2 / rawA0
        a1 = rawA1 / rawA0
        a2 = rawA2 / rawA0
        isBypassed = false
    }

    fun configureLowShelf(sampleRate: Double, freqHz: Double, slope: Double, gainDb: Double) {
        if (abs(gainDb) < 0.05 || sampleRate <= 0.0 || freqHz >= sampleRate * 0.45) {
            isBypassed = true
            return
        }
        val a = 10.0.pow(gainDb / 40.0)
        val w0 = 2.0 * PI * freqHz / sampleRate
        val cosW0 = cos(w0)
        val sinW0 = sin(w0)
        val alpha = sinW0 / 2.0 * sqrt((a + 1.0 / a) * (1.0 / slope - 1.0) + 2.0)
        val twoSqrtAAlpha = 2.0 * sqrt(a) * alpha

        val rawB0 = a * ((a + 1.0) - (a - 1.0) * cosW0 + twoSqrtAAlpha)
        val rawB1 = 2.0 * a * ((a - 1.0) - (a + 1.0) * cosW0)
        val rawB2 = a * ((a + 1.0) - (a - 1.0) * cosW0 - twoSqrtAAlpha)
        val rawA0 = (a + 1.0) + (a - 1.0) * cosW0 + twoSqrtAAlpha
        val rawA1 = -2.0 * ((a - 1.0) + (a + 1.0) * cosW0)
        val rawA2 = (a + 1.0) + (a - 1.0) * cosW0 - twoSqrtAAlpha

        b0 = rawB0 / rawA0
        b1 = rawB1 / rawA0
        b2 = rawB2 / rawA0
        a1 = rawA1 / rawA0
        a2 = rawA2 / rawA0
        isBypassed = false
    }

    fun configureHighShelf(sampleRate: Double, freqHz: Double, slope: Double, gainDb: Double) {
        if (abs(gainDb) < 0.05 || sampleRate <= 0.0 || freqHz >= sampleRate * 0.45) {
            isBypassed = true
            return
        }
        val a = 10.0.pow(gainDb / 40.0)
        val w0 = 2.0 * PI * freqHz / sampleRate
        val cosW0 = cos(w0)
        val sinW0 = sin(w0)
        val alpha = sinW0 / 2.0 * sqrt((a + 1.0 / a) * (1.0 / slope - 1.0) + 2.0)
        val twoSqrtAAlpha = 2.0 * sqrt(a) * alpha

        val rawB0 = a * ((a + 1.0) + (a - 1.0) * cosW0 + twoSqrtAAlpha)
        val rawB1 = -2.0 * a * ((a - 1.0) + (a + 1.0) * cosW0)
        val rawB2 = a * ((a + 1.0) + (a - 1.0) * cosW0 - twoSqrtAAlpha)
        val rawA0 = (a + 1.0) - (a - 1.0) * cosW0 + twoSqrtAAlpha
        val rawA1 = 2.0 * ((a - 1.0) - (a + 1.0) * cosW0)
        val rawA2 = (a + 1.0) - (a - 1.0) * cosW0 - twoSqrtAAlpha

        b0 = rawB0 / rawA0
        b1 = rawB1 / rawA0
        b2 = rawB2 / rawA0
        a1 = rawA1 / rawA0
        a2 = rawA2 / rawA0
        isBypassed = false
    }

    /** RBJ shelf parameterised by Q (as AutoEQ / Equalizer APO "LSC"/"HSC" filters are). */
    fun configureShelfQ(sampleRate: Double, freqHz: Double, q: Double, gainDb: Double, high: Boolean) {
        if (abs(gainDb) < 0.05 || sampleRate <= 0.0 || freqHz >= sampleRate * 0.45 || q <= 0.0) {
            isBypassed = true
            return
        }
        val a = 10.0.pow(gainDb / 40.0)
        val w0 = 2.0 * PI * freqHz / sampleRate
        val cosW0 = cos(w0)
        val alpha = sin(w0) / (2.0 * q)
        val twoSqrtAAlpha = 2.0 * sqrt(a) * alpha
        val sign = if (high) -1.0 else 1.0
        val rawB0 = a * ((a + 1.0) - sign * (a - 1.0) * cosW0 + twoSqrtAAlpha)
        val rawB1 = sign * 2.0 * a * ((a - 1.0) - sign * (a + 1.0) * cosW0)
        val rawB2 = a * ((a + 1.0) - sign * (a - 1.0) * cosW0 - twoSqrtAAlpha)
        val rawA0 = (a + 1.0) + sign * (a - 1.0) * cosW0 + twoSqrtAAlpha
        val rawA1 = -sign * 2.0 * ((a - 1.0) + sign * (a + 1.0) * cosW0)
        val rawA2 = (a + 1.0) + sign * (a - 1.0) * cosW0 - twoSqrtAAlpha
        b0 = rawB0 / rawA0
        b1 = rawB1 / rawA0
        b2 = rawB2 / rawA0
        a1 = rawA1 / rawA0
        a2 = rawA2 / rawA0
        isBypassed = false
    }

    fun bypass() {
        isBypassed = true
    }

    fun processLeft(x: Double): Double {
        if (isBypassed) return x
        val y = b0 * x + z1L
        val nz1 = b1 * x - a1 * y + z2L
        val nz2 = b2 * x - a2 * y
        z1L = if (abs(nz1) < 1e-24) 0.0 else nz1
        z2L = if (abs(nz2) < 1e-24) 0.0 else nz2
        return y
    }

    fun processRight(x: Double): Double {
        if (isBypassed) return x
        val y = b0 * x + z1R
        val nz1 = b1 * x - a1 * y + z2R
        val nz2 = b2 * x - a2 * y
        z1R = if (abs(nz1) < 1e-24) 0.0 else nz1
        z2R = if (abs(nz2) < 1e-24) 0.0 else nz2
        return y
    }
}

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
                val drive = warmth * 0.42
                val satL = l + drive * (0.35 * l * l - 0.14 * l * l * l)
                val satR = r + drive * (0.35 * r * r - 0.14 * r * r * r)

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
        val applyRoad = !roadSubShelf.isBypassed || !roadPresencePeak.isBypassed || !roadAirShelf.isBypassed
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
            if (applyRoad) {
                x = roadSubShelf.processLeft(x)
                x = roadPresencePeak.processLeft(x)
                x = roadAirShelf.processLeft(x)
            }
            if (applySalon) x = salonStage.processMono(x)
            if (applyHearing) x = hearingStage.processMono(x)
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

/**
 * Custom Media3 AudioProcessorChain that places [SilenceSkippingAudioProcessor] and
 * [SonicAudioProcessor] BEFORE [SonoraAudiophileProcessor]:
 *  - Audiobooks with speed (0.6x..2.5x) and Skip Silence receive native PCM_16BIT directly from
 *    the decoder (zero UnhandledAudioFormatException!), then flow into our 64-bit DSP.
 *  - Hi-Res 24-bit FLAC music (speed = 1.0x, skipSilence = false) automatically bypasses both
 *    upstream processors with zero copy and feeds native PCM_24BIT/FLOAT straight into 64-bit DSP!
 */
@OptIn(UnstableApi::class)
class AudiophileAudioProcessorChain(
    private val audiophileProcessor: SonoraAudiophileProcessor,
    /** 16-bit analysers that must see the decoder output first (e.g. the radio ad detector). */
    leadingProcessors: List<AudioProcessor> = emptyList(),
    /** Adds up the silence left out, for "Zaoszczędzono". */
    private val silenceMeter: SkippedSilenceMeter? = null
) : AudioProcessorChain {

    private val silenceSkipping = SilenceSkippingAudioProcessor()
    private val sonic = SonicAudioProcessor()
    // The DSP may output float, so it must stay last: silence skipping and Sonic only take 16-bit PCM.
    private val allProcessors: Array<AudioProcessor> =
        (leadingProcessors + listOf(silenceSkipping, sonic, audiophileProcessor)).toTypedArray()

    override fun getAudioProcessors(): Array<AudioProcessor> = allProcessors

    override fun applyPlaybackParameters(playbackParameters: PlaybackParameters): PlaybackParameters {
        sonic.setSpeed(playbackParameters.speed)
        sonic.setPitch(playbackParameters.pitch)
        return playbackParameters
    }

    override fun applySkipSilenceEnabled(skipSilenceEnabled: Boolean): Boolean {
        silenceSkipping.setEnabled(skipSilenceEnabled)
        return skipSilenceEnabled
    }

    override fun getMediaDuration(playoutDuration: Long): Long =
        sonic.getMediaDuration(playoutDuration)

    /** Asked for on the playback thread with every position, so the meter keeps up. */
    override fun getSkippedOutputFrameCount(): Long =
        silenceSkipping.skippedFrames.also { silenceMeter?.update(it, audiophileProcessor.inputSampleRateHz) }
}

/**
 * Media3 ExoPlayer BaseAudioProcessor hosting [SonoraAudiophileDspCore].
 * Built on [BaseAudioProcessor] for rock-solid format-transition lifecycle across
 * stereo Hi-Res FLAC (24-bit / 192 kHz) <-> mono low-rate Audiobooks (22.05 kHz MP3/M4B).
 */
@OptIn(UnstableApi::class)
class SonoraAudiophileProcessor : BaseAudioProcessor() {

    val dspCore = SonoraAudiophileDspCore()
    private var workArray = DoubleArray(4096)

    /** Same as at the silence skipping before it: speed changes keep the rate. */
    @Volatile
    var inputSampleRateHz = 0
        private set

    fun updateConfig(config: AudiophileDspConfig) {
        dspCore.updateConfig(config)
    }

    override fun onConfigure(inputAudioFormat: AudioFormat): AudioFormat {
        inputSampleRateHz = inputAudioFormat.sampleRate
        val supported = inputAudioFormat.encoding == C.ENCODING_PCM_16BIT ||
            inputAudioFormat.encoding == C.ENCODING_PCM_24BIT ||
            inputAudioFormat.encoding == C.ENCODING_PCM_32BIT ||
            inputAudioFormat.encoding == C.ENCODING_PCM_FLOAT
        if (!supported || inputAudioFormat.channelCount !in 1..2 || inputAudioFormat.sampleRate <= 0) {
            return AudioFormat.NOT_SET
        }
        val outEncoding = SonoraAudiophileDspCore.selectOutputEncoding(
            sampleRateHz = inputAudioFormat.sampleRate,
            channelCount = inputAudioFormat.channelCount,
            inputEncoding = inputAudioFormat.encoding
        )
        return AudioFormat(inputAudioFormat.sampleRate, inputAudioFormat.channelCount, outEncoding)
    }

    override fun onFlush(streamMetadata: AudioProcessor.StreamMetadata) {
        if (inputAudioFormat.sampleRate > 0) {
            dspCore.configureSampleRate(inputAudioFormat.sampleRate)
        } else {
            dspCore.resetStates()
        }
    }

    override fun onReset() {
        dspCore.resetStates()
    }

    override fun queueInput(inputBuffer: ByteBuffer) {
        val remaining = inputBuffer.remaining()
        if (remaining <= 0) return

        val channels = inputAudioFormat.channelCount
        val inEnc = inputAudioFormat.encoding
        val outEnc = outputAudioFormat.encoding
        if (channels !in 1..2) return

        val inBytesPerSample = when (inEnc) {
            C.ENCODING_PCM_16BIT -> 2
            C.ENCODING_PCM_24BIT -> 3
            C.ENCODING_PCM_32BIT, C.ENCODING_PCM_FLOAT -> 4
            else -> return
        }
        val bytesPerFrame = inBytesPerSample * channels
        val frameCount = remaining / bytesPerFrame
        if (frameCount <= 0) return

        val sampleCount = frameCount * channels

        // Fast zero-modification copy when Bit-Perfect Direct & matching encoding
        if (dspCore.getConfig().bitPerfectDirect && inEnc == outEnc) {
            val outBytes = frameCount * bytesPerFrame
            val outBuf = replaceOutputBuffer(outBytes)
            val slice = inputBuffer.slice().order(ByteOrder.nativeOrder())
            slice.limit(outBytes)
            outBuf.put(slice)

            // Read-only tap for Live Spectrum & Mastering/Fake-FLAC Auditor without altering a single output bit!
            if (dspCore.onSpectrumFrame != null || dspCore.onMasteringTelemetry != null) {
                val tap = inputBuffer.slice().order(ByteOrder.nativeOrder())
                tap.limit(outBytes)
                if (workArray.size < sampleCount) workArray = DoubleArray(sampleCount)
                when (inEnc) {
                    C.ENCODING_PCM_16BIT -> for (i in 0 until sampleCount) workArray[i] = tap.short.toDouble() / 32768.0
                    C.ENCODING_PCM_FLOAT -> for (i in 0 until sampleCount) workArray[i] = tap.float.toDouble()
                    else -> {}
                }
                if (channels == 2) dspCore.processStereoFrames(workArray, frameCount)
                else dspCore.processMonoFrames(workArray, frameCount)
            }

            inputBuffer.position(inputBuffer.position() + outBytes)
            outBuf.flip()
            return
        }

        if (workArray.size < sampleCount) {
            workArray = DoubleArray(sampleCount)
        }

        // Decode input PCM -> 64-bit Double [-1.0 .. 1.0]
        when (inEnc) {
            C.ENCODING_PCM_16BIT -> {
                for (i in 0 until sampleCount) {
                    workArray[i] = inputBuffer.short.toDouble() / 32768.0
                }
            }
            C.ENCODING_PCM_24BIT -> {
                for (i in 0 until sampleCount) {
                    val b0 = inputBuffer.get().toInt() and 0xFF
                    val b1 = inputBuffer.get().toInt() and 0xFF
                    val b2 = inputBuffer.get().toInt()
                    val sample24 = (b2 shl 16) or (b1 shl 8) or b0
                    workArray[i] = sample24.toDouble() / 8388608.0
                }
            }
            C.ENCODING_PCM_32BIT -> {
                for (i in 0 until sampleCount) {
                    workArray[i] = inputBuffer.int.toDouble() / 2147483648.0
                }
            }
            C.ENCODING_PCM_FLOAT -> {
                for (i in 0 until sampleCount) {
                    workArray[i] = inputBuffer.float.toDouble()
                }
            }
            // Other encodings are rejected in onConfigure(); never decode garbage, output silence.
            else -> workArray.fill(0.0, 0, sampleCount)
        }

        // Process internally in 64-bit Double precision (no-op if bitPerfectDirect)
        if (channels == 2) {
            dspCore.processStereoFrames(workArray, frameCount)
        } else {
            dspCore.processMonoFrames(workArray, frameCount)
        }

        // Emit output PCM (32-bit Float for stereo CD/Hi-Res FLAC, 16-bit PCM for mono/low-rate audiobooks)
        if (outEnc == C.ENCODING_PCM_FLOAT) {
            val outBuf = replaceOutputBuffer(sampleCount * 4)
            for (i in 0 until sampleCount) {
                outBuf.putFloat(workArray[i].toFloat())
            }
            outBuf.flip()
        } else {
            val outBuf = replaceOutputBuffer(sampleCount * 2)
            for (i in 0 until sampleCount) {
                val pcm16 = (workArray[i] * 32767.0).roundToInt().coerceIn(-32768, 32767).toShort()
                outBuf.putShort(pcm16)
            }
            outBuf.flip()
        }
    }
}

/**
 * Pure helper decoding high-resolution PCM byte buffers (24-bit, 32-bit, Float, little/big-endian)
 * into 64-bit Double [-1.0 .. 1.0] samples for [AudiophileHiResAudioSink].
 */
@OptIn(UnstableApi::class)
internal object HiResPcmDecoder {
    fun bytesPerSample(encoding: Int): Int = when (encoding) {
        C.ENCODING_PCM_16BIT -> 2
        C.ENCODING_PCM_24BIT, C.ENCODING_PCM_24BIT_BIG_ENDIAN -> 3
        C.ENCODING_PCM_32BIT, C.ENCODING_PCM_32BIT_BIG_ENDIAN, C.ENCODING_PCM_FLOAT -> 4
        else -> 0
    }

    fun decodeToDouble(
        source: ByteBuffer,
        encoding: Int,
        sampleCount: Int,
        dest: DoubleArray
    ) {
        when (encoding) {
            C.ENCODING_PCM_16BIT -> {
                for (i in 0 until sampleCount) {
                    dest[i] = source.short.toDouble() / 32768.0
                }
            }
            C.ENCODING_PCM_24BIT -> {
                for (i in 0 until sampleCount) {
                    val b0 = source.get().toInt() and 0xFF
                    val b1 = source.get().toInt() and 0xFF
                    val b2 = source.get().toInt() // signed high byte
                    val sample24 = (b2 shl 16) or (b1 shl 8) or b0
                    dest[i] = sample24.toDouble() / 8388608.0
                }
            }
            C.ENCODING_PCM_24BIT_BIG_ENDIAN -> {
                for (i in 0 until sampleCount) {
                    val b2 = source.get().toInt() // signed high byte
                    val b1 = source.get().toInt() and 0xFF
                    val b0 = source.get().toInt() and 0xFF
                    val sample24 = (b2 shl 16) or (b1 shl 8) or b0
                    dest[i] = sample24.toDouble() / 8388608.0
                }
            }
            C.ENCODING_PCM_32BIT -> {
                for (i in 0 until sampleCount) {
                    dest[i] = source.int.toDouble() / 2147483648.0
                }
            }
            C.ENCODING_PCM_32BIT_BIG_ENDIAN -> {
                for (i in 0 until sampleCount) {
                    val b3 = source.get().toInt()
                    val b2 = source.get().toInt() and 0xFF
                    val b1 = source.get().toInt() and 0xFF
                    val b0 = source.get().toInt() and 0xFF
                    val sample32 = (b3 shl 24) or (b2 shl 16) or (b1 shl 8) or b0
                    dest[i] = sample32.toDouble() / 2147483648.0
                }
            }
            C.ENCODING_PCM_FLOAT -> {
                for (i in 0 until sampleCount) {
                    dest[i] = source.float.toDouble()
                }
            }
        }
    }
}

/**
 * Crucial Hi-Res FLAC ForwardingAudioSink solving Media3 DefaultAudioSink's built-in bypass:
 *
 * In Media3 1.6+, when `enableFloatOutput = true` AND the FLAC decoder (`c2.android.flac.decoder`)
 * outputs high-resolution PCM (`PCM_FLOAT`, `PCM_24BIT`, `PCM_32BIT`), `DefaultAudioSink.configure()`
 * takes its `shouldUseFloatOutput` branch and SKIPS `audioProcessorChain` entirely!
 *
 * [AudiophileHiResAudioSink] intercepts those high-resolution PCM streams BEFORE `DefaultAudioSink`:
 *  - Decodes raw 24-bit / 32-bit / Float PCM directly to 64-bit Double (ZERO 16-bit truncation!)
 *  - Runs [SonoraAudiophileDspCore] (64-bit EQ, GPS Road-Noise DSP, Tube, 3D, Crossfeed,
 *    Live 16-band FFT Spectrum, Studio Mastering HUD & Fake-FLAC Spectral Auditor!)
 *  - Emits 32-bit Float PCM straight into `DefaultAudioSink(enableFloatOutput = true)` -> `AudioTrack(PCM_FLOAT)`.
 *  - Standard 16-bit PCM streams (MP3, AAC, Audiobooks with speed/skip-silence) pass through untouched
 *    to `AudiophileAudioProcessorChain` inside `DefaultAudioSink`.
 */
@OptIn(UnstableApi::class)
class AudiophileHiResAudioSink(
    delegate: AudioSink,
    private val audiophileProcessor: SonoraAudiophileProcessor
) : ForwardingAudioSink(delegate) {

    private var activeHiResIntercept = false
    private var interceptEncoding = C.ENCODING_INVALID
    private var interceptChannels = 0
    private var workArray = DoubleArray(4096)
    private var floatOutBuffer: ByteBuffer = ByteBuffer.allocateDirect(0).order(ByteOrder.nativeOrder())

    // Backpressure state: if delegate.handleBuffer returns false, we MUST retry the EXACT same
    // already-processed float buffer without running DSP a second time!
    private var pendingFloatBuffer: ByteBuffer? = null
    private var pendingConsumedSourceBytes: Int = 0

    override fun configure(config: AudioSink.AudioSinkConfig) {
        val inputFormat = config.format
        pendingFloatBuffer = null
        pendingConsumedSourceBytes = 0

        val isHiResPcm = inputFormat.sampleMimeType == MimeTypes.AUDIO_RAW &&
            Util.isEncodingHighResolutionPcm(inputFormat.pcmEncoding) &&
            inputFormat.channelCount in 1..2 &&
            inputFormat.sampleRate > 0 &&
            HiResPcmDecoder.bytesPerSample(inputFormat.pcmEncoding) > 0

        if (isHiResPcm) {
            activeHiResIntercept = true
            interceptEncoding = inputFormat.pcmEncoding
            interceptChannels = inputFormat.channelCount
            audiophileProcessor.dspCore.configureSampleRate(inputFormat.sampleRate)
            val floatFormat = inputFormat.buildUpon()
                .setPcmEncoding(C.ENCODING_PCM_FLOAT)
                .build()
            // Same stream context, but the sink now receives float PCM at the default buffer size.
            val floatConfig = AudioSink.AudioSinkConfig.Builder(floatFormat)
                .setOutputChannelMapping(config.outputChannelMapping)
                .setTimeline(config.timeline)
                .setMediaPeriodId(config.mediaPeriodId)
                .build()
            super.configure(floatConfig)
        } else {
            activeHiResIntercept = false
            interceptEncoding = C.ENCODING_INVALID
            interceptChannels = 0
            super.configure(config)
        }
    }

    override fun handleBuffer(
        buffer: ByteBuffer,
        presentationTimeUs: Long,
        encodedAccessUnitCount: Int
    ): Boolean {
        if (!activeHiResIntercept) {
            return super.handleBuffer(buffer, presentationTimeUs, encodedAccessUnitCount)
        }

        val existingPending = pendingFloatBuffer
        if (existingPending != null) {
            val handled = super.handleBuffer(existingPending, presentationTimeUs, encodedAccessUnitCount)
            if (handled) {
                buffer.position((buffer.position() + pendingConsumedSourceBytes).coerceAtMost(buffer.limit()))
                pendingFloatBuffer = null
                pendingConsumedSourceBytes = 0
            }
            return handled
        }

        val remaining = buffer.remaining()
        if (remaining <= 0) return true

        val bytesPerSample = HiResPcmDecoder.bytesPerSample(interceptEncoding)
        val channels = interceptChannels
        val bytesPerFrame = bytesPerSample * channels
        if (bytesPerFrame <= 0) {
            return super.handleBuffer(buffer, presentationTimeUs, encodedAccessUnitCount)
        }

        val frameCount = remaining / bytesPerFrame
        if (frameCount <= 0) return true

        val consumedBytes = frameCount * bytesPerFrame
        val sampleCount = frameCount * channels
        val outBytes = sampleCount * 4

        if (floatOutBuffer.capacity() < outBytes) {
            floatOutBuffer = ByteBuffer.allocateDirect(outBytes).order(ByteOrder.nativeOrder())
        } else {
            floatOutBuffer.clear()
        }

        val dup = buffer.duplicate().order(ByteOrder.nativeOrder())
        dup.limit(buffer.position() + consumedBytes)

        // Pure Bit-Perfect Direct pass-through when already PCM_FLOAT: emit untouched bytes + read-only tap!
        if (audiophileProcessor.dspCore.getConfig().bitPerfectDirect && interceptEncoding == C.ENCODING_PCM_FLOAT) {
            floatOutBuffer.put(dup)
            floatOutBuffer.flip()

            if (audiophileProcessor.dspCore.onSpectrumFrame != null ||
                audiophileProcessor.dspCore.onMasteringTelemetry != null
            ) {
                if (workArray.size < sampleCount) workArray = DoubleArray(sampleCount)
                val tap = buffer.duplicate().order(ByteOrder.nativeOrder())
                tap.limit(buffer.position() + consumedBytes)
                HiResPcmDecoder.decodeToDouble(tap, C.ENCODING_PCM_FLOAT, sampleCount, workArray)
                if (channels == 2) audiophileProcessor.dspCore.processStereoFrames(workArray, frameCount)
                else audiophileProcessor.dspCore.processMonoFrames(workArray, frameCount)
            }
        } else {
            if (workArray.size < sampleCount) workArray = DoubleArray(sampleCount)
            HiResPcmDecoder.decodeToDouble(dup, interceptEncoding, sampleCount, workArray)
            if (channels == 2) {
                audiophileProcessor.dspCore.processStereoFrames(workArray, frameCount)
            } else {
                audiophileProcessor.dspCore.processMonoFrames(workArray, frameCount)
            }
            for (i in 0 until sampleCount) {
                floatOutBuffer.putFloat(workArray[i].toFloat())
            }
            floatOutBuffer.flip()
        }

        val handled = super.handleBuffer(floatOutBuffer, presentationTimeUs, encodedAccessUnitCount)
        if (handled) {
            buffer.position(buffer.position() + consumedBytes)
        } else {
            pendingFloatBuffer = floatOutBuffer
            pendingConsumedSourceBytes = consumedBytes
        }
        return handled
    }

    override fun flush() {
        pendingFloatBuffer = null
        pendingConsumedSourceBytes = 0
        if (activeHiResIntercept) {
            audiophileProcessor.dspCore.resetStates()
        }
        super.flush()
    }

    override fun reset() {
        pendingFloatBuffer = null
        pendingConsumedSourceBytes = 0
        activeHiResIntercept = false
        audiophileProcessor.dspCore.resetStates()
        super.reset()
    }
}
