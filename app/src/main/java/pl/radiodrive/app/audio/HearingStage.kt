package pl.radiodrive.app.audio

import pl.radiodrive.app.data.HearingDspTarget
import pl.radiodrive.app.data.SalonMode

/**
 * Personal hearing correction inside the 64-bit DSP core: different band gains for the left and
 * the right channel. Same rules as [SalonStage]: idle means not called at all (bit-identical), and
 * every change fades out, swaps and fades in over [RAMP_SECONDS] without clicks.
 *
 * Real-time thread only; [setTarget] is called once per processing block.
 */
internal class HearingStage {
    private val left = Array(SalonMode.BAND_COUNT) { StereoBiquad64() }
    private val right = Array(SalonMode.BAND_COUNT) { StereoBiquad64() }
    private val mono = Array(SalonMode.BAND_COUNT) { StereoBiquad64() }
    private var sampleRate = 48_000.0

    private var current: HearingDspTarget? = null
    private var pending: HearingDspTarget? = null
    private var mix = 0.0
    private var targetMix = 0.0
    private var appliedMix = -1.0
    private var trimLinear = 1.0
    private var counter = 0
    private var rampStep = 0.0

    var outL = 0.0
        private set
    var outR = 0.0
        private set

    val isIdle: Boolean get() = mix == 0.0 && targetMix == 0.0 && pending == null

    init {
        configure(48_000)
    }

    fun configure(sampleRateHz: Int) {
        sampleRate = sampleRateHz.coerceAtLeast(8_000).toDouble()
        rampStep = SUB_BLOCK / (sampleRate * RAMP_SECONDS)
        appliedMix = -1.0
        counter = 0
    }

    fun resetState() {
        left.forEach { it.resetState() }
        right.forEach { it.resetState() }
        mono.forEach { it.resetState() }
    }

    fun setTarget(target: HearingDspTarget?) {
        if (target == null) {
            targetMix = 0.0
            pending = null
            return
        }
        when {
            target == pending -> Unit
            target == current -> {
                pending = null
                targetMix = 1.0
            }
            mix == 0.0 -> {
                resetState()
                current = target
                pending = null
                appliedMix = -1.0
                targetMix = 1.0
            }
            else -> {
                pending = target
                targetMix = 0.0
            }
        }
    }

    private fun advanceRamp() {
        if (mix < targetMix) mix = minOf(targetMix, mix + rampStep)
        else if (mix > targetMix) mix = maxOf(targetMix, mix - rampStep)
        val next = pending
        if (mix == 0.0 && next != null) {
            current = next
            pending = null
            targetMix = 1.0
            appliedMix = -1.0
        }
        val cur = current ?: return
        if (mix != appliedMix) {
            for (i in 0 until SalonMode.BAND_COUNT) {
                val f = SalonMode.BANDS_HZ[i]
                val q = SalonMode.BAND_Q[i]
                left[i].configurePeaking(sampleRate, f, q, cur.leftGainsDb[i] * mix)
                right[i].configurePeaking(sampleRate, f, q, cur.rightGainsDb[i] * mix)
                mono[i].configurePeaking(sampleRate, f, q, 0.5 * (cur.leftGainsDb[i] + cur.rightGainsDb[i]) * mix)
            }
            trimLinear = Math.pow(10.0, cur.trimDb * mix / 20.0)
            appliedMix = mix
        }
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
            for (f in left) if (!f.isBypassed) x = f.processLeft(x)
            for (f in right) if (!f.isBypassed) y = f.processRight(y)
            x *= trimLinear
            y *= trimLinear
        }
        outL = x
        outR = y
    }

    /** Mono streams get the average of both ears. */
    fun processMono(s: Double): Double {
        if (counter == 0) {
            advanceRamp()
            counter = SUB_BLOCK
        }
        counter--
        if (mix == 0.0) return s
        var x = s
        for (f in mono) if (!f.isBypassed) x = f.processLeft(x)
        return x * trimLinear
    }

    companion object {
        const val SUB_BLOCK = 64
        const val RAMP_SECONDS = 0.6
    }
}
