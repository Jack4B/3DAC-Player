package pl.radiodrive.app.data

import org.json.JSONObject
import pl.radiodrive.app.model.PlaybackSource
import java.time.LocalDate

/**
 * Daily listening time per source, persisted as compact JSON:
 * {"2026-12-18":{"r":123000,"m":456000,"b":789000}, ...} (last [KEEP_DAYS] days).
 */
object ListeningStats {
    const val KEEP_DAYS = 60L

    fun sourceKey(source: PlaybackSource): String = when (source) {
        PlaybackSource.RADIO -> "r"
        PlaybackSource.OFFLINE -> "m"
        PlaybackSource.AUDIOBOOK -> "b"
    }

    fun merge(json: String, day: LocalDate, deltasMs: Map<String, Long>): String {
        val root = runCatching { JSONObject(json) }.getOrElse { JSONObject() }
        val dayKey = day.toString()
        val entry = root.optJSONObject(dayKey) ?: JSONObject()
        deltasMs.forEach { (k, v) -> if (v > 0) entry.put(k, entry.optLong(k) + v) }
        root.put(dayKey, entry)
        val oldest = day.minusDays(KEEP_DAYS)
        root.keys().asSequence().toList().forEach { key ->
            val d = runCatching { LocalDate.parse(key) }.getOrNull()
            if (d == null || d.isBefore(oldest)) root.remove(key)
        }
        return root.toString()
    }

    /** Total ms per source key over the last [days] days including [today]. */
    fun totals(json: String, today: LocalDate, days: Long): Map<String, Long> {
        val root = runCatching { JSONObject(json) }.getOrElse { return emptyMap() }
        val result = mutableMapOf("r" to 0L, "m" to 0L, "b" to 0L)
        for (i in 0 until days) {
            val entry = root.optJSONObject(today.minusDays(i).toString()) ?: continue
            result.keys.toList().forEach { k -> result[k] = result.getValue(k) + entry.optLong(k) }
        }
        return result
    }

    fun summaryPl(json: String, today: LocalDate): String {
        if (json.isBlank()) return ""
        val day = totals(json, today, 1).values.sum()
        val week = totals(json, today, 7)
        val month = totals(json, today, 30)
        if (month.values.sum() <= 0L) return ""
        return buildString {
            append("Dziś: ${fmt(day)} · 7 dni: ${fmt(week.values.sum())} · 30 dni: ${fmt(month.values.sum())}\n")
            append("30 dni: radio ${fmt(month.getValue("r"))}, muzyka ${fmt(month.getValue("m"))}, audiobooki ${fmt(month.getValue("b"))}")
        }
    }

    fun fmt(ms: Long): String {
        val totalMin = ms / 60_000L
        val h = totalMin / 60
        val m = totalMin % 60
        return if (h > 0) "${h} h ${m} min" else "${m} min"
    }
}
