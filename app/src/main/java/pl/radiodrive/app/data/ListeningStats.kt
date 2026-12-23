package pl.radiodrive.app.data

import java.time.LocalDate
import java.util.Locale
import kotlin.math.abs
import org.json.JSONArray
import org.json.JSONObject
import pl.radiodrive.app.model.PlaybackSource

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

    /** [hoursMs]: the same time by hour of the day (since 3.8.14). */
    fun merge(json: String, day: LocalDate, deltasMs: Map<String, Long>, hoursMs: Map<Int, Long> = emptyMap()): String {
        val root = runCatching { JSONObject(json) }.getOrElse { JSONObject() }
        val dayKey = day.toString()
        val entry = root.optJSONObject(dayKey) ?: JSONObject()
        deltasMs.forEach { (k, v) -> if (v > 0) entry.put(k, entry.optLong(k) + v) }
        hoursMs.forEach { (h, v) -> if (v > 0) entry.put(hourKey(h), entry.optLong(hourKey(h)) + v) }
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

    private fun hourKey(hour: Int) = "h%02d".format(Locale.ROOT, hour)

    /** Listening in each of the 24 hours of the day over the last [days] days. */
    fun hours(json: String, today: LocalDate, days: Int): List<Long> {
        val root = runCatching { JSONObject(json) }.getOrElse { JSONObject() }
        val entries = (0 until days).mapNotNull { root.optJSONObject(today.minusDays(it.toLong()).toString()) }
        return (0..23).map { h -> entries.sumOf { it.optLong(hourKey(h)) } }
    }

    /** The three hours in a row, round midnight too, with the most listening: the first of them; null without any. */
    fun favouriteHour(hours: List<Long>): Int? =
        if (hours.size != 24 || hours.sum() < 60_000L) null else (0..23).maxByOrNull { h -> (0..2).sumOf { hours[(h + it) % 24] } }

    /** The last [days] days against the same number of days before them; null when there was nothing to compare with. */
    fun comparisonPl(json: String, today: LocalDate, days: Int): String? {
        val now = totals(json, today, days.toLong()).values.sum()
        val before = totals(json, today.minusDays(days.toLong()), days.toLong()).values.sum()
        if (before < 60_000L) return null
        val difference = now - before
        val than = "niż w poprzednie $days dni"
        return when {
            abs(difference) < maxOf(60_000L, before / 50) -> "Tyle samo, co w poprzednie $days dni"
            difference > 0 -> "O ${fmt(difference)} więcej $than"
            else -> "O ${fmt(-difference)} mniej $than"
        }
    }

    data class MonthStat(val month: Int, val radioMs: Long, val musicMs: Long, val booksMs: Long, val podcastsMs: Long = 0L) {
        val totalMs: Long get() = radioMs + musicMs + booksMs + podcastsMs
    }

    /** Years with any listening. */
    fun years(json: String): List<Int> {
        val months = runCatching { JSONObject(json).optJSONObject(MONTHS_KEY) }.getOrNull() ?: return emptyList()
        return months.keys().asSequence().mapNotNull { it.take(4).toIntOrNull() }.distinct().sorted().toList()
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

    /** One line for the settings; empty when nothing has been played for a month. */
    fun summaryPl(json: String, today: LocalDate): String {
        if (totals(json, today, 30).values.sum() <= 0L) return ""
        return "7 dni: ${fmt(totals(json, today, 7).values.sum())} · dziś: ${fmt(totals(json, today, 1).values.sum())}"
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
        if (title.isNotBlank()) {
            val key = "${title.trim()}\u0001${artist.trim()}"
            val before = root.optJSONArray(RECENT_KEY)
            val recent = listOf(key) + (0 until (before?.length() ?: 0)).mapNotNull { before?.optString(it) }.filter { it != key }
            root.put(RECENT_KEY, JSONArray(recent.take(MAX_RECENT)))
        }
        return root.toString()
    }

    private const val RECENT_KEY = "rec"
    private const val MAX_RECENT = 80

    /** The songs played last, the latest first (so that a mix does not repeat them). */
    fun recentTracks(json: String): List<TopEntry> {
        val arr = runCatching { JSONObject(json).optJSONArray(RECENT_KEY) }.getOrNull() ?: return emptyList()
        return (0 until arr.length()).map { arr.optString(it) }
            .map { TopEntry(it.substringBefore('\u0001'), it.substringAfter('\u0001', ""), 1) }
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

    private const val EPISODES_KEY = "eps"
    private const val EPISODES_SINCE_KEY = "epsSince"
    private const val MAX_EPISODES = 300
    /** An episode heard for less was only tried. */
    private const val HEARD_MIN_SEC = 60L
    /** Not touched for this long: given up. */
    const val ABANDONED_DAYS = 14L

    /** Notes that an episode is being listened to, until it is finished or given up. */
    fun recordEpisodeTime(json: String, audioUrl: String, feedUrl: String, ms: Long, day: LocalDate): String {
        if (audioUrl.isBlank() || feedUrl.isBlank() || ms < 1_000L) return json
        val root = runCatching { JSONObject(json) }.getOrElse { JSONObject() }
        if (!root.has(EPISODES_SINCE_KEY)) root.put(EPISODES_SINCE_KEY, day.toEpochDay())
        root.optJSONObject(PODCASTS_KEY)?.optJSONObject(feedUrl)?.put("d", day.toEpochDay())
        val eps = root.optJSONObject(EPISODES_KEY) ?: JSONObject().also { root.put(EPISODES_KEY, it) }
        val e = eps.optJSONObject(audioUrl) ?: JSONObject().also { eps.put(audioUrl, it) }
        e.put("p", feedUrl).put("s", e.optLong("s") + ms / 1000).put("d", day.toEpochDay())
        if (eps.length() > MAX_EPISODES) {
            eps.keys().asSequence().toList().minByOrNull { eps.optJSONObject(it)?.optLong("d") ?: 0L }?.let { eps.remove(it) }
        }
        return root.toString()
    }

    /** Counts an episode as heard to the end; one only marked as played does not count. */
    fun recordEpisodeFinished(json: String, audioUrl: String): String {
        val root = runCatching { JSONObject(json) }.getOrNull() ?: return json
        val e = root.optJSONObject(EPISODES_KEY)?.remove(audioUrl) as? JSONObject ?: return json
        if (e.optLong("s") >= HEARD_MIN_SEC) bumpPodcast(root, e.optString("p"), "f")
        return root.toString()
    }

    /** Episodes left for [ABANDONED_DAYS] become "given up" ([isFinished]: finished in another way). */
    fun settleEpisodes(json: String, today: LocalDate, isFinished: (String) -> Boolean): String {
        val root = runCatching { JSONObject(json) }.getOrNull() ?: return json
        val eps = root.optJSONObject(EPISODES_KEY) ?: return json
        val old = eps.keys().asSequence().toList().filter { (eps.optJSONObject(it)?.optLong("d") ?: 0L) < today.toEpochDay() - ABANDONED_DAYS }
        if (old.isEmpty()) return json
        old.forEach { url ->
            val e = eps.remove(url) as? JSONObject ?: return@forEach
            if (e.optLong("s") >= HEARD_MIN_SEC && !isFinished(url)) bumpPodcast(root, e.optString("p"), "x")
        }
        return root.toString()
    }

    private fun bumpPodcast(root: JSONObject, feedUrl: String, key: String) {
        val entry = root.optJSONObject(PODCASTS_KEY)?.optJSONObject(feedUrl) ?: return
        entry.put(key, entry.optInt(key) + 1)
    }

    /** The day finished and given up episodes started to be counted. */
    fun episodesSince(json: String): LocalDate? =
        runCatching { JSONObject(json).optLong(EPISODES_SINCE_KEY).takeIf { it > 0L }?.let(LocalDate::ofEpochDay) }.getOrNull()

    data class WeekStat(val monday: LocalDate, val podcastsMs: Long)

    /** Podcasts per week (Monday to Sunday), the current one last. */
    fun podcastWeeks(json: String, today: LocalDate, weeks: Int = 8): List<WeekStat> {
        val thisMonday = today.minusDays((today.dayOfWeek.value - 1).toLong())
        val days = dailySeries(json, today, weeks * 7).groupBy { it.date.minusDays((it.date.dayOfWeek.value - 1).toLong()) }
        return (weeks - 1 downTo 0).map { back ->
            val monday = thisMonday.minusWeeks(back.toLong())
            WeekStat(monday, days[monday].orEmpty().sumOf { it.podcastsMs })
        }
    }

    data class PodcastTime(
        val feedUrl: String,
        val title: String,
        val ms: Long,
        val silenceSavedMs: Long = 0L,
        /** Episodes heard to the end, and left in the middle for good. */
        val finished: Int = 0,
        val abandoned: Int = 0,
        /** Day (since 1970) it was listened to last; 0 = not known. */
        val lastDay: Long = 0L
    )

    /** Podcasts by listening time, the most first. */
    fun podcastTimes(json: String): List<PodcastTime> {
        val map = runCatching { JSONObject(json).optJSONObject(PODCASTS_KEY) }.getOrNull() ?: return emptyList()
        return map.keys().asSequence().mapNotNull { k ->
            map.optJSONObject(k)?.let { PodcastTime(k, it.optString("t").ifBlank { k }, it.optLong("s") * 1000, it.optLong("q"), it.optInt("f"), it.optInt("x"), it.optLong("d")) }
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
