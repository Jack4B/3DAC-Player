package pl.radiodrive.app.data

import org.json.JSONArray
import org.json.JSONObject
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.log10
import kotlin.math.pow
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * Salon mode calibration for one pair of headphones: the quietest tone level (dBFS) heard in each
 * band while the dryer runs, measured through those headphones with their ANC on, plus the dryer
 * level the phone's microphone heard (for automatic detection).
 */
data class SalonProfile(
    val thresholdsDbfs: List<Double>,
    val micDryerDb: Double? = null,
    val micQuietDb: Double? = null,
    val calibratedAtMs: Long = 0L
) {
    val isValid: Boolean get() = thresholdsDbfs.size == SalonMode.BAND_COUNT
}

/** Settings of the Salon mode module ("Tryb Salon (praca przy suszarce)"). */
data class SalonSettings(
    val enabled: Boolean = false,
    /** Turn the correction on when the phone's microphone hears the dryer. */
    val autoDetect: Boolean = false,
    /** Correction forced on (settings switch, quick tile, widget), in both modes. */
    val manualActive: Boolean = false,
    val strengthPercent: Int = 100,
    val speechClarity: Boolean = true,
    /** Highest media volume while the correction is on, in % of the maximum (0 = no limit). */
    val volumeCapPercent: Int = 0,
    /** Reminder after this many minutes of listening with the correction on (0 = off). */
    val breakReminderMin: Int = 0,
    val profiles: Map<String, SalonProfile> = emptyMap()
) {
    fun profileFor(deviceKey: String): SalonProfile? = profiles[deviceKey]?.takeIf { it.isValid }

    fun encode(): JSONObject = JSONObject()
        .put("on", enabled)
        .put("auto", autoDetect)
        .put("manual", manualActive)
        .put("str", strengthPercent)
        .put("speech", speechClarity)
        .put("cap", volumeCapPercent)
        .put("brk", breakReminderMin)
        .put("prof", JSONObject().apply {
            profiles.forEach { (key, p) ->
                put(key, JSONObject()
                    .put("t", JSONArray(p.thresholdsDbfs))
                    .apply { p.micDryerDb?.let { put("md", it) } }
                    .apply { p.micQuietDb?.let { put("mq", it) } }
                    .put("at", p.calibratedAtMs))
            }
        })

    companion object {
        fun decode(o: JSONObject?): SalonSettings {
            if (o == null) return SalonSettings()
            val prof = o.optJSONObject("prof")
            return SalonSettings(
                enabled = o.optBoolean("on"),
                autoDetect = o.optBoolean("auto"),
                manualActive = o.optBoolean("manual"),
                strengthPercent = o.optInt("str", 100).coerceIn(SalonMode.MIN_STRENGTH, SalonMode.MAX_STRENGTH),
                speechClarity = o.optBoolean("speech", true),
                volumeCapPercent = o.optInt("cap").coerceIn(0, 100),
                breakReminderMin = o.optInt("brk").coerceIn(0, 600),
                profiles = prof?.keys()?.asSequence()?.mapNotNull { key ->
                    val p = prof.optJSONObject(key) ?: return@mapNotNull null
                    val t = p.optJSONArray("t") ?: return@mapNotNull null
                    val list = (0 until t.length()).map { t.optDouble(it, Double.NaN) }
                    if (list.size != SalonMode.BAND_COUNT || list.any { it.isNaN() }) return@mapNotNull null
                    key to SalonProfile(
                        thresholdsDbfs = list,
                        micDryerDb = if (p.has("md")) p.optDouble("md") else null,
                        micQuietDb = if (p.has("mq")) p.optDouble("mq") else null,
                        calibratedAtMs = p.optLong("at")
                    )
                }?.toMap().orEmpty()
            )
        }
    }
}

/** What the DSP applies: peaking filter gains per band and a level trim that keeps peaks below 0 dBFS. */
data class SalonDspTarget(val filterGainsDb: DoubleArray, val trimDb: Double) {
    override fun equals(other: Any?): Boolean =
        other is SalonDspTarget && filterGainsDb.contentEquals(other.filterGainsDb) && trimDb == other.trimDb

    override fun hashCode(): Int = 31 * filterGainsDb.contentHashCode() + trimDb.hashCode()
}

/**
 * Noise-masking compensation for listening next to a pet dryer (blaster).
 *
 * The calibration gives, per band, the quietest audible tone with the dryer running. Subtracting
 * the normal hearing threshold (ISO 226) shows how much each band is masked relative to the least
 * masked one. Raising a masked band by about half of its masking restores its audibility above
 * the noise (loudness grows faster than normal just above a masked threshold), without simply
 * turning everything up. Boosts are capped and the level is trimmed by the peak boost, so no
 * extra clipping is introduced.
 */
object SalonMode {
    val BANDS_HZ = doubleArrayOf(250.0, 500.0, 1000.0, 2000.0, 3000.0, 4000.0, 6000.0, 8000.0)
    val BAND_Q = doubleArrayOf(1.0, 1.0, 1.0, 1.4, 2.0, 2.0, 1.6, 1.4)
    val BAND_COUNT = BANDS_HZ.size

    /** ISO 226:2003 hearing threshold (dB SPL) at the band centres. */
    private val ISO_THRESHOLD_DB = doubleArrayOf(11.4, 4.4, 2.4, -1.3, -5.8, -5.4, 4.5, 12.6)
    val isoThresholdDb: DoubleArray get() = ISO_THRESHOLD_DB.copyOf()

    const val MAX_BOOST_DB = 8.0
    const val COMPENSATION = 0.5
    const val SPEECH_BOOST_DB = 2.0
    const val MIN_STRENGTH = 50
    const val MAX_STRENGTH = 150

    /** Calibration tone levels (dBFS). */
    const val TONE_START_DB = -36.0
    const val TONE_MIN_DB = -84.0
    const val TONE_MAX_DB = -6.0

    /** Masking per band (dB) relative to the least masked band. */
    fun maskingDb(thresholdsDbfs: List<Double>): DoubleArray {
        require(thresholdsDbfs.size == BAND_COUNT)
        val rel = DoubleArray(BAND_COUNT) { thresholdsDbfs[it] - ISO_THRESHOLD_DB[it] }
        val floor = rel.minOrNull() ?: 0.0
        return DoubleArray(BAND_COUNT) { (rel[it] - floor).coerceAtLeast(0.0) }
    }

    /** Wanted boost per band (dB) at the band centres. */
    fun targetBoostsDb(profile: SalonProfile, strengthPercent: Int, speech: Boolean): DoubleArray {
        val masking = maskingDb(profile.thresholdsDbfs)
        val strength = strengthPercent.coerceIn(MIN_STRENGTH, MAX_STRENGTH) / 100.0
        return DoubleArray(BAND_COUNT) { i ->
            var g = masking[i] * COMPENSATION * strength
            if (speech && (BANDS_HZ[i] == 2000.0 || BANDS_HZ[i] == 3000.0)) g += SPEECH_BOOST_DB
            g.coerceIn(0.0, MAX_BOOST_DB)
        }
    }

    /** True when the dryer masks more than the capped correction can make up for. */
    fun exceedsCorrection(profile: SalonProfile): Boolean =
        maskingDb(profile.thresholdsDbfs).maxOrNull()?.let { it * COMPENSATION > MAX_BOOST_DB + 2.0 } ?: false

    fun dspTarget(profile: SalonProfile, strengthPercent: Int, speech: Boolean): SalonDspTarget? {
        val target = targetBoostsDb(profile, strengthPercent, speech)
        if (target.all { it < 0.05 }) return null
        val gains = solveFilterGains(target)
        return SalonDspTarget(gains, -peakResponseDb(gains).coerceAtLeast(0.0))
    }

    /**
     * Peaking filter gains whose combined response hits [targetDb] at the band centres (the bells
     * overlap, so plain gains would overshoot). A few fixed-point iterations are enough.
     */
    fun solveFilterGains(targetDb: DoubleArray, sampleRate: Double = 48_000.0): DoubleArray {
        val gains = targetDb.copyOf()
        repeat(12) {
            for (i in 0 until BAND_COUNT) {
                val err = targetDb[i] - responseDb(BANDS_HZ[i], gains, sampleRate)
                gains[i] = (gains[i] + 0.8 * err).coerceIn(-MAX_BOOST_DB, MAX_BOOST_DB + 4.0)
            }
        }
        // Tiny gains are bypassed in the DSP; drop them here so response and DSP agree.
        for (i in gains.indices) if (abs(gains[i]) < 0.05) gains[i] = 0.0
        return gains
    }

    /** Combined response (dB) of the band filters at [freqHz]. */
    fun responseDb(freqHz: Double, filterGainsDb: DoubleArray, sampleRate: Double = 48_000.0): Double {
        var sum = 0.0
        for (i in 0 until BAND_COUNT) {
            val g = filterGainsDb[i]
            if (abs(g) >= 0.05) sum += peakingResponseDb(freqHz, BANDS_HZ[i], BAND_Q[i], g, sampleRate)
        }
        return sum
    }

    /** Highest boost of the combined response between 100 Hz and 16 kHz. */
    fun peakResponseDb(filterGainsDb: DoubleArray, sampleRate: Double = 48_000.0): Double {
        var peak = 0.0
        var f = 100.0
        while (f <= 16_000.0) {
            peak = maxOf(peak, responseDb(f, filterGainsDb, sampleRate))
            f *= 1.02
        }
        return peak
    }

    /** RBJ peaking EQ magnitude, the same formula the DSP uses. */
    fun peakingResponseDb(freqHz: Double, f0: Double, q: Double, gainDb: Double, sampleRate: Double): Double {
        val a = 10.0.pow(gainDb / 40.0)
        val w0 = 2.0 * PI * f0 / sampleRate
        val alpha = sin(w0) / (2.0 * q)
        val b0 = 1.0 + alpha * a
        val b1 = -2.0 * cos(w0)
        val b2 = 1.0 - alpha * a
        val a0 = 1.0 + alpha / a
        val a1 = -2.0 * cos(w0)
        val a2 = 1.0 - alpha / a
        val w = 2.0 * PI * freqHz / sampleRate
        val c1 = cos(w); val s1 = sin(w)
        val c2 = cos(2 * w); val s2 = sin(2 * w)
        val numRe = b0 + b1 * c1 + b2 * c2
        val numIm = -(b1 * s1 + b2 * s2)
        val denRe = a0 + a1 * c1 + a2 * c2
        val denIm = -(a1 * s1 + a2 * s2)
        val mag = sqrt(numRe * numRe + numIm * numIm) / sqrt(denRe * denRe + denIm * denIm)
        return 20.0 * log10(mag)
    }

    /** Media volume index allowed by [capPercent] (0 = no limit → max). */
    fun volumeCapIndex(capPercent: Int, maxIndex: Int): Int =
        if (capPercent <= 0) maxIndex else (maxIndex * capPercent / 100.0).roundToInt().coerceIn(1, maxIndex)

    /** Microphone detection thresholds (dBFS) from the calibration, or defaults. */
    fun detectionThresholds(profile: SalonProfile?): Pair<Double, Double> {
        val dryer = profile?.micDryerDb
        val quiet = profile?.micQuietDb
        val on = when {
            dryer != null && quiet != null && dryer - quiet >= 8.0 -> maxOf((dryer + quiet) / 2.0, dryer - 12.0)
            dryer != null -> dryer - 8.0
            else -> DEFAULT_ON_DB
        }
        return on to on - 6.0
    }

    const val DEFAULT_ON_DB = -32.0

    fun bandLabel(i: Int): String {
        val f = BANDS_HZ[i]
        return if (f >= 1000.0) "${(f / 1000).let { if (it % 1.0 == 0.0) it.toInt().toString() else it.toString() }} kHz" else "${f.toInt()} Hz"
    }
}

/**
 * Finds the quietest audible level for one calibration band: 6 dB steps until the answer flips,
 * then one 3 dB check between the last heard and the first unheard level.
 */
class ThresholdStaircase(
    private val start: Double = SalonMode.TONE_START_DB,
    private val minDb: Double = SalonMode.TONE_MIN_DB,
    private val maxDb: Double = SalonMode.TONE_MAX_DB
) {
    var level: Double = start
        private set
    var threshold: Double? = null
        private set
    val isDone: Boolean get() = threshold != null
    var answers = 0
        private set

    private var lastHeard: Double? = null
    private var lastMissed: Double? = null
    private var refining = false

    fun answer(heard: Boolean) {
        if (isDone) return
        answers++
        if (refining) {
            threshold = if (heard) level else lastHeard
            return
        }
        if (heard) lastHeard = level else lastMissed = level
        val h = lastHeard
        val m = lastMissed
        when {
            h != null && m != null -> {
                // Answer flipped: one finer check 3 dB below the last heard level.
                refining = true
                level = h - 3.0
            }
            heard && level - 6.0 < minDb -> threshold = level
            heard -> level -= 6.0
            level + 6.0 > maxDb -> threshold = maxDb
            else -> level += 6.0
        }
    }
}

/** Dryer on/off from microphone levels, with hysteresis so short pauses do not flip it. */
class DryerDetector(
    private val onDb: Double,
    private val offDb: Double,
    private val onHoldMs: Long = 1_500L,
    private val offHoldMs: Long = 4_000L
) {
    var active = false
        private set
    private var aboveSince = -1L
    private var belowSince = -1L

    /** Feeds one level reading; returns the (possibly changed) state. */
    fun update(levelDb: Double, nowMs: Long): Boolean {
        if (!active) {
            if (levelDb >= onDb) {
                if (aboveSince < 0) aboveSince = nowMs
                if (nowMs - aboveSince >= onHoldMs) {
                    active = true
                    belowSince = -1L
                }
            } else aboveSince = -1L
        } else {
            if (levelDb < offDb) {
                if (belowSince < 0) belowSince = nowMs
                if (nowMs - belowSince >= offHoldMs) {
                    active = false
                    aboveSince = -1L
                }
            } else belowSince = -1L
        }
        return active
    }
}

/** Counts listening time with the correction on and says when a break reminder is due. */
class BreakTracker(private val limitMin: Int, private val resetAfterMs: Long = 10 * 60_000L) {
    private var listenedMs = 0L
    private var pausedMs = 0L
    private var reminded = false

    /** Returns true once, when [limitMin] of listening is reached. */
    fun tick(dtMs: Long, listening: Boolean): Boolean {
        if (limitMin <= 0) return false
        if (listening) {
            pausedMs = 0L
            listenedMs += dtMs
            if (!reminded && listenedMs >= limitMin * 60_000L) {
                reminded = true
                return true
            }
        } else {
            pausedMs += dtMs
            if (pausedMs >= resetAfterMs) {
                listenedMs = 0L
                reminded = false
            }
        }
        return false
    }
}
