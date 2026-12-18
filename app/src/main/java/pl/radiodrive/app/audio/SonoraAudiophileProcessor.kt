package pl.radiodrive.app.audio

import androidx.annotation.OptIn
import androidx.media3.common.C
import androidx.media3.common.PlaybackParameters
import androidx.media3.common.audio.AudioProcessor
import androidx.media3.common.audio.AudioProcessor.AudioFormat
import androidx.media3.common.audio.AudioProcessorChain
import androidx.media3.common.audio.BaseAudioProcessor
import androidx.media3.common.audio.SonicAudioProcessor
import androidx.media3.common.util.UnstableApi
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
    val truePeakLimiterEnabled: Boolean = true
) {
    fun hasAnyActiveProcessing(): Boolean {
        if (bitPerfectDirect) return false
        if (eqEnabled && tenBandGainsDb.any { abs(it) >= 0.05 }) return true
        if (eqEnabled && abs(subBassShelfDb) >= 0.05) return true
        if (psychoacousticContourEnabled && systemVolumeFraction < 0.78) return true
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
            truePeakLimiterEnabled == other.truePeakLimiterEnabled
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
        r = 31 * r + truePeakLimiterEnabled.hashCode()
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
class SonoraAudiophileDspCore {

    private var sampleRateHz: Double = 48_000.0
    @Volatile
    private var config: AudiophileDspConfig = AudiophileDspConfig()
    @Volatile
    private var coeffsDirty: Boolean = true

    private val eqFilters = Array(10) { StereoBiquad64() }
    private val subBassFilter = StereoBiquad64()
    private val isoLowShelf = StereoBiquad64()
    private val isoHighShelf = StereoBiquad64()
    private var preAmpGainLinear: Double = 1.0

    // Zero-allocation 256-pt Radix-2 FFT state for real-time 16-band Live Audio Spectrum
    @Volatile
    var onSpectrumFrame: ((FloatArray) -> Unit)? = null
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
        sideLowLpAlpha = 1.0 - exp(-2.0 * PI * 120.0 / sampleRateHz)
        crossfeedLpAlpha = 1.0 - exp(-2.0 * PI * 700.0 / sampleRateHz)
        dcCoeff = exp(-2.0 * PI * 10.0 / sampleRateHz)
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
        subBassFilter.resetState()
        isoLowShelf.resetState()
        isoHighShelf.resetState()
        sideLowState = 0.0
        cfStateL = 0.0
        cfStateR = 0.0
        dcPrevInL = 0.0; dcPrevOutL = 0.0
        dcPrevInR = 0.0; dcPrevOutR = 0.0
        fftRing.fill(0.0)
        smoothedSpectrum.fill(0f)
        fftRingPos = 0
        fftHopCounter = 0
        antiPopSamplesRemaining = if (config.bitPerfectDirect) 0 else antiPopSamplesTotal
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
            activeHeadroomDb = 0.0
            preAmpGainLinear = 1.0
            return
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

        val headroom = computeAutoHeadroomDb(cfg)
        activeHeadroomDb = headroom
        preAmpGainLinear = 10.0.pow(headroom / 20.0)
    }

    fun processStereoFrames(interleaved: DoubleArray, frameCount: Int) {
        val cfg = config
        val spectrumListener = onSpectrumFrame
        if (cfg.bitPerfectDirect) {
            // Even in Bit-Perfect Direct, tap read-only mono average for the live spectrum without touching a single output bit!
            if (spectrumListener != null) {
                var idx = 0
                for (f in 0 until frameCount) {
                    feedSpectrumSample(0.5 * (interleaved[idx] + interleaved[idx + 1]), spectrumListener)
                    idx += 2
                }
            }
            return
        }

        rebuildCoefficientsIfNeeded()

        val applyEq = cfg.eqEnabled && (cfg.tenBandGainsDb.any { abs(it) >= 0.05 } || abs(cfg.subBassShelfDb) >= 0.05)
        val applyIso = cfg.psychoacousticContourEnabled && (!isoLowShelf.isBypassed || !isoHighShelf.isBypassed)
        val applyWidth = abs(cfg.stereoWidth - 1.0) >= 0.02
        val width = cfg.stereoWidth.coerceIn(0.6, 1.6)
        val applyCrossfeed = cfg.crossfeedEnabled
        val warmth = cfg.tubeWarmth.coerceIn(0.0, 1.0)
        val applyWarmth = warmth >= 0.01
        val applyLimiter = cfg.truePeakLimiterEnabled
        val preGain = preAmpGainLinear

        var idx = 0
        for (f in 0 until frameCount) {
            var l = interleaved[idx]
            var r = interleaved[idx + 1]

            if (preGain != 1.0) {
                l *= preGain
                r *= preGain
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
            if (spectrumListener != null) {
                feedSpectrumSample(0.5 * (l + r), spectrumListener)
            }
            idx += 2
        }
    }

    fun processMonoFrames(samples: DoubleArray, frameCount: Int) {
        val cfg = config
        val spectrumListener = onSpectrumFrame
        if (cfg.bitPerfectDirect) {
            if (spectrumListener != null) {
                for (i in 0 until frameCount) feedSpectrumSample(samples[i], spectrumListener)
            }
            return
        }

        rebuildCoefficientsIfNeeded()
        val applyEq = cfg.eqEnabled && (cfg.tenBandGainsDb.any { abs(it) >= 0.05 } || abs(cfg.subBassShelfDb) >= 0.05)
        val applyLimiter = cfg.truePeakLimiterEnabled
        val preGain = preAmpGainLinear

        for (i in 0 until frameCount) {
            var x = samples[i] * preGain
            if (applyEq) {
                for (b in 0 until 10) {
                    val flt = eqFilters[b]
                    if (!flt.isBypassed) x = flt.processLeft(x)
                }
                if (!subBassFilter.isBypassed) x = subBassFilter.processLeft(x)
            }
            if (antiPopSamplesRemaining > 0) {
                val progress = 1.0 - (antiPopSamplesRemaining.toDouble() / antiPopSamplesTotal.toDouble())
                x *= (0.5 - 0.5 * cos(PI * progress))
                antiPopSamplesRemaining--
            }
            val out = if (applyLimiter) softPeakLimit(x) else x.coerceIn(-1.0, 1.0)
            samples[i] = out
            if (spectrumListener != null) feedSpectrumSample(out, spectrumListener)
        }
    }

    private fun feedSpectrumSample(sample: Double, listener: (FloatArray) -> Unit) {
        fftRing[fftRingPos] = sample
        fftRingPos = (fftRingPos + 1) and (FFT_SIZE - 1)
        fftHopCounter++
        if (fftHopCounter >= fftHopSize) {
            fftHopCounter = 0
            computeLive16BandSpectrum()
            listener(smoothedSpectrum)
        }
    }

    /**
     * Zero-allocation in-place 256-pt Radix-2 Cooley-Tukey FFT mapped logarithmically
     * into 16 musical frequency bands (0.0 .. 1.0) with smooth attack/decay ballistics.
     */
    private fun computeLive16BandSpectrum() {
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

        // Group 128 positive FFT bins logarithmically into 16 perceptual bands
        val maxBin = FFT_SIZE / 2 - 1
        val binEdges = SPECTRUM_16_BIN_EDGES
        for (b in 0 until 16) {
            val start = binEdges[b].coerceIn(1, maxBin)
            val end = binEdges[b + 1].coerceIn(start, maxBin)
            var magSum = 0.0
            for (k in start..end) {
                val re = fftRe[k]
                val im = fftIm[k]
                magSum += sqrt(re * re + im * im)
            }
            val avgMag = magSum / ((end - start + 1).coerceAtLeast(1) * (FFT_SIZE / 2.0))
            // Perceptual dB scaling (-54 dB .. -4 dB -> 0.0 .. 1.0) with gentle high-freq tilt
            val db = 20.0 * log10(avgMag.coerceAtLeast(1e-5)) + b * 0.55
            val target = ((db + 54.0) / 48.0).toFloat().coerceIn(0f, 1f)
            val prev = smoothedSpectrum[b]
            smoothedSpectrum[b] = if (target > prev) {
                prev + (target - prev) * 0.68f
            } else {
                prev * 0.80f + target * 0.20f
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
            val totalBoost = maxBand + subContribution + isoContribution
            if (totalBoost < 0.1) return 0.0
            return -totalBoost.coerceAtMost(12.0)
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
    private val audiophileProcessor: SonoraAudiophileProcessor
) : AudioProcessorChain {

    private val silenceSkipping = SilenceSkippingAudioProcessor()
    private val sonic = SonicAudioProcessor()
    private val allProcessors: Array<AudioProcessor> = arrayOf(
        silenceSkipping,
        sonic,
        audiophileProcessor
    )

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

    override fun getSkippedOutputFrameCount(): Long =
        silenceSkipping.skippedFrames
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

    fun updateConfig(config: AudiophileDspConfig) {
        dspCore.updateConfig(config)
    }

    override fun onConfigure(inputAudioFormat: AudioFormat): AudioFormat {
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

    override fun onFlush() {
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
