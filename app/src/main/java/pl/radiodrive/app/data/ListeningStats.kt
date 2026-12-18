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

    // ------------------------------------------------------------ details for the stats screen

    data class DayStat(val date: LocalDate, val radioMs: Long, val musicMs: Long, val booksMs: Long) {
        val totalMs: Long get() = radioMs + musicMs + booksMs
    }

    fun dailySeries(json: String, today: LocalDate, days: Int): List<DayStat> {
        val root = runCatching { JSONObject(json) }.getOrElse { JSONObject() }
        return (days - 1 downTo 0).map { back ->
            val d = today.minusDays(back.toLong())
            val e = root.optJSONObject(d.toString())
            DayStat(d, e?.optLong("r") ?: 0L, e?.optLong("m") ?: 0L, e?.optLong("b") ?: 0L)
        }
    }

    /** Consecutive days (ending today, or yesterday if nothing yet today) with at least [minMs] listening. */
    fun streakDays(json: String, today: LocalDate, minMs: Long = 60_000L): Int {
        val series = dailySeries(json, today, KEEP_DAYS.toInt())
        var i = series.lastIndex
        if (i >= 0 && series[i].totalMs < minMs) i-- // today not started yet: keep yesterday's streak
        var streak = 0
        while (i >= 0 && series[i].totalMs >= minMs) { streak++; i-- }
        return streak
    }

    // ------------------------------------------------------------ play counts (top artists / albums / tracks)

    private const val MAX_TOP_ENTRIES = 400

    /** Adds one play to the "a" (artist), "l" (album) and "t" (track) count maps. */
    fun recordPlay(json: String, artist: String, album: String, title: String): String {
        val root = runCatching { JSONObject(json) }.getOrElse { JSONObject() }
        fun bump(kind: String, key: String) {
            if (key.isBlank()) return
            val map = root.optJSONObject(kind) ?: JSONObject().also { root.put(kind, it) }
            map.put(key, map.optInt(key) + 1)
            if (map.length() > MAX_TOP_ENTRIES) {
                // drop the least played entries so the stored JSON stays small
                val keep = map.keys().asSequence().toList().sortedByDescending { map.optInt(it) }.take(MAX_TOP_ENTRIES * 3 / 4).toSet()
                map.keys().asSequence().toList().filter { it !in keep }.forEach { map.remove(it) }
            }
        }
        bump("a", artist.trim())
        bump("l", if (album.isBlank()) "" else "${album.trim()}\u0001${artist.trim()}")
        bump("t", if (title.isBlank()) "" else "${title.trim()}\u0001${artist.trim()}")
        return root.toString()
    }

    data class TopEntry(val title: String, val subtitle: String, val plays: Int)

    fun top(json: String, kind: String, limit: Int = 5): List<TopEntry> {
        val map = runCatching { JSONObject(json).optJSONObject(kind) }.getOrNull() ?: return emptyList()
        return map.keys().asSequence()
            .map { key -> TopEntry(key.substringBefore('\u0001'), key.substringAfter('\u0001', ""), map.optInt(key)) }
            .sortedWith(compareByDescending<TopEntry> { it.plays }.thenBy { it.title.lowercase() })
            .take(limit)
            .toList()
    }

    fun fmt(ms: Long): String {
        val totalMin = ms / 60_000L
        val h = totalMin / 60
        val m = totalMin % 60
        return if (h > 0) "${h} h ${m} min" else "${m} min"
    }
}
