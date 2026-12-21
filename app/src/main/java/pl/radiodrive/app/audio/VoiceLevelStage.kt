package pl.radiodrive.app.audio

import kotlin.math.PI
import kotlin.math.exp
import kotlin.math.ln

/**
 * "Wyrównaj głośność głosów": brings a quiet guest and a loud host (and quiet and loud channels)
 * closer together, by slowly moving the gain towards a common speech level.
 *
 * It rides the level like a hand on a fader rather than squashing every syllable: the gain falls
 * fast enough for a sudden loud voice, rises slowly, and holds during pauses, so the background
 * noise between sentences is not pulled up. The core's true-peak limiter comes after it.
 *
 * Off and faded out it is not called at all. Real-time thread only.
 */
internal class VoiceLevelStage {
    private var hpCoef = 0.0
    private var attack = 0.0
    private var release = 0.0
    private var downStep = 0.0
    private var upStep = 0.0
    private var fadeStep = 0.0

    private var low = 0.0
    private var power = 0.0
    /** Quick level: tells a pause at once, while [power] still remembers the sentence. */
    private var quick = 0.0
    private var quickCoef = 0.0
    private var gainDb = 0.0
    private var mix = 0.0
    private var target = 0.0
    private var linear = 1.0
    private var linearStep = 0.0
    private var counter = 0

    var outL = 0.0
        private set
    var outR = 0.0
        private set

    val isIdle: Boolean get() = target == 0.0 && mix == 0.0

    init { configure(48_000) }

    fun configure(sampleRateHz: Int) {
        val sr = sampleRateHz.coerceAtLeast(8_000).toDouble()
        hpCoef = 1.0 - exp(-2.0 * PI * 120.0 / sr) // rumble and music bass do not count as voice
        attack = 1.0 - exp(-1.0 / (sr * 0.05))
        release = 1.0 - exp(-1.0 / (sr * 0.40))
        quickCoef = 1.0 - exp(-1.0 / (sr * 0.03))
        val blockSec = SUB_BLOCK / sr
        downStep = 40.0 * blockSec
        upStep = 10.0 * blockSec
        fadeStep = blockSec / 0.5
        counter = 0
    }

    /** After a seek: forget the sound, keep the gain (it is most likely the same voices). */
    fun resetState() {
        low = 0.0
        power = 0.0
        quick = 0.0
        counter = 0
    }

    fun setOn(on: Boolean) {
        target = if (on) 1.0 else 0.0
        if (!on && mix == 0.0) gainDb = 0.0
    }

    fun process(l: Double, r: Double) {
        val mono = 0.5 * (l + r)
        low += hpCoef * (mono - low)
        val v = mono - low
        val p = v * v
        quick += quickCoef * (p - quick)
        power += (if (p > power) attack else release) * (p - power)
        if (counter == 0) {
            updateGain()
            counter = SUB_BLOCK
        }
        counter--
        linear += linearStep
        outL = l * linear
        outR = r * linear
    }

    fun processMono(s: Double): Double {
        process(s, s)
        return outL
    }

    private fun updateGain() {
        val levelDb = db(power)
        val quickDb = db(quick)
        // Up only while someone speaks: not in a pause, nor in the tail of the last word.
        val speaking = quickDb > GATE_DB && quickDb > levelDb - TAIL_DB
        val wanted = ((TARGET_DB - levelDb) * STRENGTH).coerceIn(-MAX_CUT_DB, MAX_BOOST_DB)
        if (wanted < gainDb) gainDb = maxOf(wanted, gainDb - downStep)
        else if (speaking) gainDb = minOf(wanted, gainDb + upStep)
        mix = if (mix < target) minOf(target, mix + fadeStep) else maxOf(target, mix - fadeStep)
        val next = exp(gainDb * mix * LN10 / 20.0)
        linearStep = (next - linear) / SUB_BLOCK
    }

    private fun db(power: Double): Double = if (power > 1e-12) 10.0 * ln(power) / LN10 else -120.0

    companion object {
        /** This far below the sentence's level it has ended. */
        private const val TAIL_DB = 10.0
        private const val SUB_BLOCK = 64
        /** The detector's level of ordinary, well recorded speech. */
        const val TARGET_DB = -18.0
        /** Quieter than this is a pause: the gain holds. */
        const val GATE_DB = -48.0
        /** Some of the difference stays, so a whisper is still a whisper. */
        const val STRENGTH = 0.75
        const val MAX_BOOST_DB = 12.0
        const val MAX_CUT_DB = 9.0
        private val LN10 = ln(10.0)
    }
}
