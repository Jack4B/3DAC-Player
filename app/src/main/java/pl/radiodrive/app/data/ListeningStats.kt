package pl.radiodrive.app.data

import org.json.JSONObject
import pl.radiodrive.app.model.PlaybackSource
import java.time.LocalDate

/**
 * Daily listening time per source, persisted as compact JSON:
 * {"2026-12-18":{"r":123000,"m":456000,"b":789000,"p":60000}, ...} (last [KEEP_DAYS] days).
 */
object ListeningStats {
    const val KEEP_DAYS = 60L

    /** Podcasts have their own key since 3.8.1; before, their time was counted as music. */
    fun sourceKey(source: PlaybackSource, podcast: Boolean = false): String = when (source) {
        PlaybackSource.RADIO -> "r"
        PlaybackSource.OFFLINE -> if (podcast) "p" else "m"
        PlaybackSource.AUDIOBOOK -> "b"
    }

    fun merge(json: String, day: LocalDate, deltasMs: Map<String, Long>): String {
        val root = runCatching { JSONObject(json) }.getOrElse { JSONObject() }
        val dayKey = day.toString()
        val entry = root.optJSONObject(dayKey) ?: JSONObject()
        deltasMs.forEach { (k, v) -> if (v > 0) entry.put(k, entry.optLong(k) + v) }
        root.put(dayKey, entry)
        // Monthly aggregates are kept for good (12 small entries a year) for the yearly summary.
        val months = root.optJSONObject(MONTHS_KEY) ?: JSONObject()
        val monthKey = dayKey.take(7)
        val month = months.optJSONObject(monthKey) ?: JSONObject()
        deltasMs.forEach { (k, v) -> if (v > 0) month.put(k, month.optLong(k) + v) }
        months.put(monthKey, month)
        root.put(MONTHS_KEY, months)
        val oldest = day.minusDays(KEEP_DAYS)
        root.keys().asSequence().toList().forEach { key ->
            if (key == MONTHS_KEY) return@forEach
            val d = runCatching { LocalDate.parse(key) }.getOrNull()
            if (d == null || d.isBefore(oldest)) root.remove(key)
        }
        return root.toString()
    }

    private const val MONTHS_KEY = "months"

    data class MonthStat(val month: Int, val radioMs: Long, val musicMs: Long, val booksMs: Long, val podcastsMs: Long = 0L) {
        val totalMs: Long get() = radioMs + musicMs + booksMs + podcastsMs
    }

    /** Twelve months of [year] (January first); months before tracking started are zero. */
    fun monthlySeries(json: String, year: Int): List<MonthStat> {
        val months = runCatching { JSONObject(json).optJSONObject(MONTHS_KEY) }.getOrNull()
        return (1..12).map { m ->
            val e = months?.optJSONObject("%04d-%02d".format(year, m))
            MonthStat(m, e?.optLong("r") ?: 0L, e?.optLong("m") ?: 0L, e?.optLong("b") ?: 0L, e?.optLong("p") ?: 0L)
        }
    }

    /** Fraction (0..1+) of today's listening against a daily goal in minutes; null when no goal. */
    fun goalProgress(json: String, today: LocalDate, goalMin: Int): Float? {
        if (goalMin <= 0) return null
        return totals(json, today, 1).values.sum() / (goalMin * 60_000f)
    }

    /** Days in the last 7 (including today) that met the goal. */
    fun goalDaysThisWeek(json: String, today: LocalDate, goalMin: Int): Int {
        if (goalMin <= 0) return 0
        return dailySeries(json, today, 7).count { it.totalMs >= goalMin * 60_000L }
    }

    /** Text for the weekly summary notification; empty when nothing was played. */
    fun weeklySummaryPl(json: String, topsJson: String, today: LocalDate, goalMin: Int): String {
        val week = totals(json, today, 7)
        val total = week.values.sum()
        if (total < 60_000L) return ""
        return buildString {
            append("${fmt(total)} w 7 dni: radio ${fmt(week.getValue("r"))}, muzyka ${fmt(week.getValue("m"))}, podcasty ${fmt(week.getValue("p"))}, książki ${fmt(week.getValue("b"))}.")
            val streak = streakDays(json, today)
            if (streak >= 2) append(" Seria: $streak dni z rzędu.")
            if (goalMin > 0) append(" Cel dzienny osiągnięty ${goalDaysThisWeek(json, today, goalMin)}/7 dni.")
            top(topsJson, "a", 1).firstOrNull()?.let { append(" Najczęściej: ${it.title}.") }
        }
    }

    /** Total ms per source key over the last [days] days including [today]. */
    fun totals(json: String, today: LocalDate, days: Long): Map<String, Long> {
        val root = runCatching { JSONObject(json) }.getOrElse { return emptyMap() }
        val result = mutableMapOf("r" to 0L, "m" to 0L, "b" to 0L, "p" to 0L)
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
            append("30 dni: radio ${fmt(month.getValue("r"))}, muzyka ${fmt(month.getValue("m"))}, podcasty ${fmt(month.getValue("p"))}, audiobooki ${fmt(month.getValue("b"))}")
        }
    }

    // ------------------------------------------------------------ details for the stats screen

    data class DayStat(val date: LocalDate, val radioMs: Long, val musicMs: Long, val booksMs: Long, val podcastsMs: Long = 0L) {
        val totalMs: Long get() = radioMs + musicMs + booksMs + podcastsMs
    }

    fun dailySeries(json: String, today: LocalDate, days: Int): List<DayStat> {
        val root = runCatching { JSONObject(json) }.getOrElse { JSONObject() }
        return (days - 1 downTo 0).map { back ->
            val d = today.minusDays(back.toLong())
            val e = root.optJSONObject(d.toString())
            DayStat(d, e?.optLong("r") ?: 0L, e?.optLong("m") ?: 0L, e?.optLong("b") ?: 0L, e?.optLong("p") ?: 0L)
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

    private const val PODCASTS_KEY = "pod"

    /** Adds listening time per podcast ("pod": feed url -> title and seconds). */
    fun recordPodcastTime(json: String, feedUrl: String, title: String, ms: Long): String {
        if (feedUrl.isBlank() || ms < 1_000L) return json
        val root = runCatching { JSONObject(json) }.getOrElse { JSONObject() }
        val map = root.optJSONObject(PODCASTS_KEY) ?: JSONObject().also { root.put(PODCASTS_KEY, it) }
        val entry = map.optJSONObject(feedUrl) ?: JSONObject()
        entry.put("s", entry.optLong("s") + ms / 1000)
        if (title.isNotBlank()) entry.put("t", title.trim())
        map.put(feedUrl, entry)
        if (map.length() > MAX_TOP_ENTRIES) {
            map.keys().asSequence().toList().minByOrNull { map.optJSONObject(it)?.optLong("s") ?: 0L }?.let { map.remove(it) }
        }
        return root.toString()
    }

    /** Adds time saved by skipping silence in a podcast ("q", in ms, next to its listening time). */
    fun recordSilenceSaved(json: String, feedUrl: String, ms: Long): String {
        if (feedUrl.isBlank() || ms <= 0L) return json
        val root = runCatching { JSONObject(json) }.getOrElse { JSONObject() }
        val map = root.optJSONObject(PODCASTS_KEY) ?: JSONObject().also { root.put(PODCASTS_KEY, it) }
        val entry = map.optJSONObject(feedUrl) ?: JSONObject().also { map.put(feedUrl, it) }
        entry.put("q", entry.optLong("q") + ms)
        return root.toString()
    }

    data class PodcastTime(val feedUrl: String, val title: String, val ms: Long, val silenceSavedMs: Long = 0L)

    /** Podcasts by listening time, the most first. */
    fun podcastTimes(json: String): List<PodcastTime> {
        val map = runCatching { JSONObject(json).optJSONObject(PODCASTS_KEY) }.getOrNull() ?: return emptyList()
        return map.keys().asSequence().mapNotNull { k ->
            map.optJSONObject(k)?.let { PodcastTime(k, it.optString("t").ifBlank { k }, it.optLong("s") * 1000, it.optLong("q")) }
        }.sortedByDescending { it.ms }.toList()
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
