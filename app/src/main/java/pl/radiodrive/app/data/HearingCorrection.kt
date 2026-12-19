package pl.radiodrive.app.data

import org.json.JSONArray
import org.json.JSONObject

/**
 * One hearing test made with one pair of headphones, in a quiet place: the quietest tone level
 * (dBFS) heard in each band, separately for the left and the right ear.
 */
data class HearingProfile(
    val leftDbfs: List<Double>,
    val rightDbfs: List<Double>,
    val testedAtMs: Long = 0L
) {
    val isValid: Boolean get() = leftDbfs.size == SalonMode.BAND_COUNT && rightDbfs.size == SalonMode.BAND_COUNT
}

/** Settings of the "Korekcja słuchu" module. */
data class HearingSettings(
    val enabled: Boolean = false,
    val strengthPercent: Int = 100,
    val profiles: Map<String, HearingProfile> = emptyMap()
) {
    fun profileFor(deviceKey: String): HearingProfile? = profiles[deviceKey]?.takeIf { it.isValid }

    fun encode(): JSONObject = JSONObject()
        .put("on", enabled)
        .put("str", strengthPercent)
        .put("prof", JSONObject().apply {
            profiles.forEach { (key, p) ->
                put(key, JSONObject().put("l", JSONArray(p.leftDbfs)).put("r", JSONArray(p.rightDbfs)).put("at", p.testedAtMs))
            }
        })

    companion object {
        fun decode(o: JSONObject?): HearingSettings {
            if (o == null) return HearingSettings()
            val prof = o.optJSONObject("prof")
            fun list(a: JSONArray?): List<Double>? {
                if (a == null) return null
                val l = (0 until a.length()).map { a.optDouble(it, Double.NaN) }
                return l.takeIf { it.size == SalonMode.BAND_COUNT && it.none { v -> v.isNaN() } }
            }
            return HearingSettings(
                enabled = o.optBoolean("on"),
                strengthPercent = o.optInt("str", 100).coerceIn(HearingCorrection.MIN_STRENGTH, HearingCorrection.MAX_STRENGTH),
                profiles = prof?.keys()?.asSequence()?.mapNotNull { key ->
                    val p = prof.optJSONObject(key) ?: return@mapNotNull null
                    val l = list(p.optJSONArray("l")) ?: return@mapNotNull null
                    val r = list(p.optJSONArray("r")) ?: return@mapNotNull null
                    key to HearingProfile(l, r, p.optLong("at"))
                }?.toMap().orEmpty()
            )
        }
    }
}

/** Per-ear peaking filter gains and one shared level trim (so the balance between ears stays). */
data class HearingDspTarget(val leftGainsDb: DoubleArray, val rightGainsDb: DoubleArray, val trimDb: Double) {
    override fun equals(other: Any?): Boolean = other is HearingDspTarget &&
        leftGainsDb.contentEquals(other.leftGainsDb) && rightGainsDb.contentEquals(other.rightGainsDb) && trimDb == other.trimDb

    override fun hashCode(): Int = (31 * leftGainsDb.contentHashCode() + rightGainsDb.contentHashCode()) * 31 + trimDb.hashCode()
}

/**
 * Personal correction from a quiet hearing test.
 *
 * Each threshold minus the normal hearing curve (ISO 226) gives how much less sensitive a band is,
 * relative to the most sensitive band of either ear. Raising a band by about half of that (the
 * "half-gain rule" used for hearing aids) evens out loudness without exaggerating it, and because
 * both ears share one reference, a weaker ear is also brought level with the stronger one.
 * Boosts are capped and the whole signal is trimmed by the peak boost, so nothing clips.
 *
 * Not a medical test: the phone and headphones are not calibrated, so only the differences between
 * bands and ears matter, not absolute values.
 */
object HearingCorrection {
    const val MAX_BOOST_DB = 10.0
    const val COMPENSATION = 0.5
    const val MIN_STRENGTH = 25
    const val MAX_STRENGTH = 150
    /** Differences below this are measurement noise of a 3 dB staircase. */
    const val DEAD_ZONE_DB = 4.0

    /** Test tone levels (dBFS): a quiet room needs much quieter tones than the salon. */
    const val TONE_START_DB = -40.0
    const val TONE_MIN_DB = -96.0
    const val TONE_MAX_DB = -10.0

    /** Less sensitive than the best band (dB), per band, for both ears against one reference. */
    fun relativeLossDb(profile: HearingProfile): Pair<DoubleArray, DoubleArray> {
        val iso = SalonMode.isoThresholdDb
        val l = DoubleArray(SalonMode.BAND_COUNT) { profile.leftDbfs[it] - iso[it] }
        val r = DoubleArray(SalonMode.BAND_COUNT) { profile.rightDbfs[it] - iso[it] }
        val floor = minOf(l.min(), r.min())
        return DoubleArray(l.size) { (l[it] - floor).coerceAtLeast(0.0) } to DoubleArray(r.size) { (r[it] - floor).coerceAtLeast(0.0) }
    }

    fun targetBoostsDb(lossDb: DoubleArray, strengthPercent: Int): DoubleArray {
        val strength = strengthPercent.coerceIn(MIN_STRENGTH, MAX_STRENGTH) / 100.0
        return DoubleArray(lossDb.size) { i ->
            val loss = (lossDb[i] - DEAD_ZONE_DB).coerceAtLeast(0.0)
            (loss * COMPENSATION * strength).coerceIn(0.0, MAX_BOOST_DB)
        }
    }

    fun dspTarget(profile: HearingProfile, strengthPercent: Int): HearingDspTarget? {
        if (!profile.isValid) return null
        val (lossL, lossR) = relativeLossDb(profile)
        val tL = targetBoostsDb(lossL, strengthPercent)
        val tR = targetBoostsDb(lossR, strengthPercent)
        if (tL.all { it < 0.05 } && tR.all { it < 0.05 }) return null
        val gL = SalonMode.solveFilterGains(tL)
        val gR = SalonMode.solveFilterGains(tR)
        val peak = maxOf(SalonMode.peakResponseDb(gL), SalonMode.peakResponseDb(gR)).coerceAtLeast(0.0)
        return HearingDspTarget(gL, gR, -peak)
    }

    /** Difference between the ears averaged over the bands (dB, positive = left hears worse). */
    fun earImbalanceDb(profile: HearingProfile): Double =
        (0 until SalonMode.BAND_COUNT).sumOf { profile.leftDbfs[it] - profile.rightDbfs[it] } / SalonMode.BAND_COUNT

    /** Short plain-language result for the summary screen. */
    fun summary(profile: HearingProfile): String {
        val (lossL, lossR) = relativeLossDb(profile)
        val worst = (0 until SalonMode.BAND_COUNT).maxByOrNull { maxOf(lossL[it], lossR[it]) } ?: 0
        val worstLoss = maxOf(lossL[worst], lossR[worst])
        val imbalance = earImbalanceDb(profile)
        val parts = mutableListOf<String>()
        parts += if (worstLoss < DEAD_ZONE_DB + 4.0) "Słuch wyrównany we wszystkich pasmach — korekcja będzie delikatna."
        else "Najsłabiej słyszysz okolice ${SalonMode.bandLabel(worst)} — te pasma zostaną podbite."
        when {
            imbalance >= 5.0 -> parts += "Lewe ucho słyszy ciszej (średnio o ${imbalance.toInt()} dB) — korekcja wyrówna balans."
            imbalance <= -5.0 -> parts += "Prawe ucho słyszy ciszej (średnio o ${(-imbalance).toInt()} dB) — korekcja wyrówna balans."
        }
        return parts.joinToString(" ")
    }
}
