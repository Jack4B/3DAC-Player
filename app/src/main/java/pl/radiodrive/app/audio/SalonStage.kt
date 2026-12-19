package pl.radiodrive.app.audio

import pl.radiodrive.app.data.SalonMode
import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.ln
import kotlin.math.max

/**
 * Salon mode inside the 64-bit DSP core: band boosts against dryer noise plus an optional speech
 * compressor for audiobooks and podcasts.
 *
 * - Idle (nothing requested and fully faded out): not called at all, so output is bit-identical.
 * - Switching on/off fades over [RAMP_SECONDS]: filter gains and the level trim move in small steps
 *   every [SUB_BLOCK] frames, so there are no clicks or zipper noise.
 * - A changed target (other strength, other headphones) fades out, swaps, then fades in.
 *
 * Real-time thread only; [setTarget] is called once per processing block with the current config.
 */
internal class SalonStage {
    private val filters = Array(SalonMode.BAND_COUNT) { StereoBiquad64() }
    private var sampleRate = 48_000.0

    private var gains = DoubleArray(SalonMode.BAND_COUNT)
    private var trimDb = 0.0
    private var pendingGains: DoubleArray? = null
    private var pendingTrimDb = 0.0
    private var mix = 0.0
    private var targetMix = 0.0
    private var appliedMix = -1.0
    private var trimLinear = 1.0

    private var speechMix = 0.0
    private var speechTarget = 0.0
    private var envelope = 0.0
    private var attackCoef = 0.0
    private var releaseCoef = 0.0

    private var counter = 0
    private var rampStep = 0.0

    var outL = 0.0
        private set
    var outR = 0.0
        private set

    val isIdle: Boolean
        get() = mix == 0.0 && targetMix == 0.0 && pendingGains == null && speechMix == 0.0 && speechTarget == 0.0

    init {
        configure(48_000)
    }

    fun configure(sampleRateHz: Int) {
        sampleRate = sampleRateHz.coerceAtLeast(8_000).toDouble()
        rampStep = SUB_BLOCK / (sampleRate * RAMP_SECONDS)
        attackCoef = exp(-1.0 / (sampleRate * ATTACK_SECONDS))
        releaseCoef = exp(-1.0 / (sampleRate * RELEASE_SECONDS))
        appliedMix = -1.0 // recompute coefficients for the new rate
        counter = 0
    }

    /** Clears filter memory after a seek/flush; the on/off state and fade position stay. */
    fun resetState() {
        filters.forEach { it.resetState() }
        envelope = 0.0
    }

    fun setTarget(filterGainsDb: DoubleArray?, targetTrimDb: Double, speech: Boolean) {
        speechTarget = if (speech) 1.0 else 0.0
        val wanted = filterGainsDb?.takeIf { g -> g.size == SalonMode.BAND_COUNT && g.any { abs(it) >= 0.05 } }
        if (wanted == null) {
            targetMix = 0.0
            pendingGains = null
            return
        }
        val pending = pendingGains
        when {
            pending != null && pending.contentEquals(wanted) && pendingTrimDb == targetTrimDb -> Unit
            gains.contentEquals(wanted) && trimDb == targetTrimDb -> {
                pendingGains = null
                targetMix = 1.0
            }
            mix == 0.0 -> {
                filters.forEach { it.resetState() }
                gains = wanted.copyOf()
                trimDb = targetTrimDb
                pendingGains = null
                appliedMix = -1.0
                targetMix = 1.0
            }
            else -> {
                // Fade the old correction out first, then swap in the new one.
                pendingGains = wanted.copyOf()
                pendingTrimDb = targetTrimDb
                targetMix = 0.0
            }
        }
    }

    private fun advanceRamp() {
        if (mix < targetMix) mix = minOf(targetMix, mix + rampStep)
        else if (mix > targetMix) mix = maxOf(targetMix, mix - rampStep)
        val pending = pendingGains
        if (mix == 0.0 && pending != null) {
            gains = pending
            trimDb = pendingTrimDb
            pendingGains = null
            targetMix = 1.0
            appliedMix = -1.0
        }
        if (mix != appliedMix) {
            for (i in filters.indices) {
                filters[i].configurePeaking(sampleRate, SalonMode.BANDS_HZ[i], SalonMode.BAND_Q[i], gains[i] * mix)
            }
            trimLinear = dbToLinear(trimDb * mix)
            appliedMix = mix
        }
        if (speechMix < speechTarget) speechMix = minOf(speechTarget, speechMix + rampStep)
        else if (speechMix > speechTarget) speechMix = maxOf(speechTarget, speechMix - rampStep)
    }

    fun process(l: Double, r: Double) {
        if (counter == 0) {
            advanceRamp()
            counter = SUB_BLOCK
        }
        counter--
        var x = l
        var y = r
        if (mix > 0.0) {
            for (f in filters) {
                if (!f.isBypassed) {
                    x = f.processLeft(x)
                    y = f.processRight(y)
                }
            }
            x *= trimLinear
            y *= trimLinear
        }
        if (speechMix > 0.0) {
            val g = speechGain(max(abs(x), abs(y)))
            x *= g
            y *= g
        }
        outL = x
        outR = y
    }

    fun processMono(s: Double): Double {
        process(s, s)
        return outL
    }

    /** Feed-forward compressor: quiet speech up, loud passages down; true-peak limiter follows. */
    private fun speechGain(peak: Double): Double {
        envelope = if (peak > envelope) attackCoef * envelope + (1.0 - attackCoef) * peak
        else releaseCoef * envelope + (1.0 - releaseCoef) * peak
        if (envelope < 1e-12) envelope = 0.0
        val levelDb = if (envelope > 1e-9) 20.0 * ln(envelope) / LN10 else -180.0
        val reductionDb = if (levelDb > COMP_THRESHOLD_DB) (levelDb - COMP_THRESHOLD_DB) * (1.0 / COMP_RATIO - 1.0) else 0.0
        return dbToLinear(speechMix * (reductionDb + COMP_MAKEUP_DB))
    }

    private fun dbToLinear(db: Double): Double = exp(db * LN10 / 20.0)

    companion object {
        const val RAMP_SECONDS = 1.0
        const val SUB_BLOCK = 64
        const val ATTACK_SECONDS = 0.010
        const val RELEASE_SECONDS = 0.250
        const val COMP_THRESHOLD_DB = -24.0
        const val COMP_RATIO = 3.0
        const val COMP_MAKEUP_DB = 6.0
        private val LN10 = ln(10.0)
    }
}
