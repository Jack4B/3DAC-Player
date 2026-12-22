package pl.radiodrive.app.data

import java.text.Normalizer
import java.util.Calendar
import org.json.JSONArray
import org.json.JSONObject
import pl.radiodrive.app.model.RadioHistoryEntry

/** Persistent radio "what was playing" history: JSON codec, search/filter and day grouping. */
object RadioHistoryStore {
    const val MAX_ENTRIES = 500
    const val MAX_AGE_MS = 60L * 24 * 60 * 60 * 1000 // 60 days

    fun encode(entries: List<RadioHistoryEntry>): String {
        val arr = JSONArray()
        entries.take(MAX_ENTRIES).forEach { e ->
            arr.put(JSONObject().put("s", e.stationName).put("t", e.trackTitle).put("at", e.timestampMs))
        }
        return arr.toString()
    }

    fun decode(raw: String, nowMs: Long = System.currentTimeMillis()): List<RadioHistoryEntry> {
        if (raw.isBlank()) return emptyList()
        return runCatching {
            val arr = JSONArray(raw)
            (0 until arr.length()).mapNotNull { i ->
                val o = arr.optJSONObject(i) ?: return@mapNotNull null
                val title = o.optString("t").trim()
                val at = o.optLong("at")
                if (title.isEmpty() || at <= 0L || nowMs - at > MAX_AGE_MS) null
                else RadioHistoryEntry(o.optString("s"), title, at)
            }.sortedByDescending { it.timestampMs }.take(MAX_ENTRIES)
        }.getOrDefault(emptyList())
    }

    /** Case/diacritics-insensitive search in title and station, optionally limited to one station. */
    fun filter(entries: List<RadioHistoryEntry>, query: String, station: String?): List<RadioHistoryEntry> {
        val q = fold(query.trim())
        return entries.filter { e ->
            (station == null || e.stationName == station) &&
                (q.isEmpty() || fold(e.trackTitle).contains(q) || fold(e.stationName).contains(q))
        }
    }

    /** "Dziś", "Wczoraj" or dd.MM.yyyy for the entry's local day. */
    fun dayLabel(timestampMs: Long, nowMs: Long = System.currentTimeMillis()): String {
        val day = dayIndex(timestampMs)
        val today = dayIndex(nowMs)
        return when (today - day) {
            0L -> "Dziś"
            1L -> "Wczoraj"
            else -> Calendar.getInstance().run {
                timeInMillis = timestampMs
                "%02d.%02d.%04d".format(get(Calendar.DAY_OF_MONTH), get(Calendar.MONTH) + 1, get(Calendar.YEAR))
            }
        }
    }

    private fun dayIndex(ms: Long): Long {
        val c = Calendar.getInstance().apply { timeInMillis = ms }
        return c.get(Calendar.YEAR) * 400L + c.get(Calendar.DAY_OF_YEAR)
    }

    private fun fold(s: String): String =
        Normalizer.normalize(s.lowercase(), Normalizer.Form.NFD)
            .replace(Regex("\\p{Mn}+"), "")
            .replace('ł', 'l')
}
