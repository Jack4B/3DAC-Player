package pl.radiodrive.app.data

import java.util.Locale
import kotlin.math.abs
import org.json.JSONArray
import org.json.JSONObject

enum class PeqType { PEAK, LOW_SHELF, HIGH_SHELF }

data class PeqFilter(val type: PeqType, val freqHz: Double, val gainDb: Double, val q: Double)

/** A parametric correction (AutoEQ "ParametricEQ.txt"): preamp plus up to [AutoEq.MAX_FILTERS] biquads. */
data class ParametricEq(val name: String, val preampDb: Double, val filters: List<PeqFilter>) {
    val isEffective: Boolean get() = filters.isNotEmpty() || abs(preampDb) >= 0.05
}

/**
 * AutoEQ parser and storage.
 *
 * Format (one of AutoEQ's exports, also used by Equalizer APO / Wavelet):
 * ```
 * Preamp: -6.2 dB
 * Filter 1: ON LSC Fc 105 Hz Gain 5.5 dB Q 0.70
 * Filter 2: ON PK Fc 2180 Hz Gain -3.1 dB Q 1.41
 * ```
 */
object AutoEq {
    const val MAX_FILTERS = 20

    private val preampRegex = Regex("""^\s*preamp\s*:\s*([-+]?\d+(?:[.,]\d+)?)\s*db""", RegexOption.IGNORE_CASE)
    private val filterRegex = Regex(
        """^\s*filter\s*\d*\s*:\s*(on|off)\s+([a-z]+)\s+fc\s+([\d.,]+)\s*hz(?:\s+gain\s+([-+]?[\d.,]+)\s*db)?(?:\s+q\s+([\d.,]+))?""",
        RegexOption.IGNORE_CASE
    )

    sealed class ParseResult {
        data class Ok(val eq: ParametricEq, val skipped: Int) : ParseResult()
        data class Error(val message: String) : ParseResult()
    }

    fun parse(text: String, name: String): ParseResult {
        if (text.length > 64_000) return ParseResult.Error("Plik jest za duży jak na ParametricEQ.txt.")
        var preamp = 0.0
        var sawPreamp = false
        val filters = mutableListOf<PeqFilter>()
        var skipped = 0
        text.lineSequence().forEach { line ->
            preampRegex.find(line)?.let {
                preamp = num(it.groupValues[1]) ?: 0.0
                sawPreamp = true
                return@forEach
            }
            val m = filterRegex.find(line) ?: return@forEach
            if (m.groupValues[1].equals("off", true)) return@forEach
            val type = when (m.groupValues[2].uppercase(Locale.ROOT)) {
                "PK", "PEQ", "PEAK" -> PeqType.PEAK
                "LSC", "LS", "LSQ" -> PeqType.LOW_SHELF
                "HSC", "HS", "HSQ" -> PeqType.HIGH_SHELF
                else -> null
            }
            val fc = num(m.groupValues[3])
            val gain = num(m.groupValues[4]) ?: 0.0
            val q = num(m.groupValues[5]) ?: if (type == PeqType.PEAK) 1.41 else 0.71
            if (type == null || fc == null || fc < 10.0 || fc > 24_000.0 || q <= 0.0) {
                skipped++
                return@forEach
            }
            if (filters.size >= MAX_FILTERS) { skipped++; return@forEach }
            filters += PeqFilter(type, fc, gain.coerceIn(-24.0, 24.0), q.coerceIn(0.1, 20.0))
        }
        if (filters.isEmpty() && !sawPreamp) {
            return ParseResult.Error("To nie wygląda na plik ParametricEQ z AutoEQ (brak linii „Filter …”).")
        }
        return ParseResult.Ok(ParametricEq(name.ifBlank { "AutoEQ" }, preamp.coerceIn(-30.0, 6.0), filters), skipped)
    }

    /** Display name from a file name such as "Sony WH-1000XM4 ParametricEQ.txt". */
    fun nameFromFile(fileName: String?): String =
        fileName.orEmpty().substringBeforeLast('.').replace(Regex("""\s*parametric\s*eq\s*$""", RegexOption.IGNORE_CASE), "").trim()

    fun encode(eq: ParametricEq): String = JSONObject()
        .put("n", eq.name)
        .put("p", eq.preampDb)
        .put("f", JSONArray().apply {
            eq.filters.forEach { put(JSONArray().put(it.type.ordinal).put(it.freqHz).put(it.gainDb).put(it.q)) }
        })
        .toString()

    fun decode(raw: String?): ParametricEq? = runCatching {
        if (raw.isNullOrBlank()) return null
        val o = JSONObject(raw)
        val arr = o.optJSONArray("f") ?: JSONArray()
        val filters = (0 until arr.length()).mapNotNull { i ->
            val f = arr.optJSONArray(i) ?: return@mapNotNull null
            val type = PeqType.entries.getOrNull(f.optInt(0, -1)) ?: return@mapNotNull null
            PeqFilter(type, f.optDouble(1), f.optDouble(2), f.optDouble(3)).takeIf { it.freqHz > 0 && it.q > 0 }
        }.take(MAX_FILTERS)
        ParametricEq(o.optString("n", "AutoEQ"), o.optDouble("p", 0.0), filters)
    }.getOrNull()

    /** Human label for an output device key ("BT:WH-1000XM4" -> "WH-1000XM4"). */
    fun deviceLabel(key: String): String = when {
        key.startsWith("BT:") -> key.removePrefix("BT:")
        key.startsWith("USB:") -> key.removePrefix("USB:") + " (USB)"
        key == "WIRED" -> "Słuchawki przewodowe"
        key == "SPEAKER" -> "Głośnik telefonu"
        else -> key
    }

    private fun num(s: String?): Double? = s?.takeIf { it.isNotBlank() }?.replace(',', '.')?.toDoubleOrNull()
}
