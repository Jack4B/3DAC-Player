package pl.radiodrive.app.audio

import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.pow
import kotlin.math.sin
import kotlin.math.sqrt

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
