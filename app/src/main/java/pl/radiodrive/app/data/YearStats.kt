package pl.radiodrive.app.data

import org.json.JSONObject

/**
 * What was listened to in each year, for "Podsumowanie roku":
 * {"2026":{"a":{artist:plays},"t":{title␁artist:plays},"s":{station:sec},"b":{book␁author:sec},"p":{podcast:sec}}}.
 * Kept apart from [ListeningStats], whose counts are for all time.
 */
object YearStats {
    enum class Kind(val key: String) { ARTIST("a"), TRACK("t"), STATION("s"), BOOK("b"), PODCAST("p") }

    /** [amount] is the number of plays (artists, tracks) or ms of listening (the others). */
    data class Entry(val title: String, val subtitle: String, val amount: Long)

    data class Summary(
        val year: Int,
        val months: List<ListeningStats.MonthStat> = emptyList(),
        val artists: List<Entry> = emptyList(),
        val tracks: List<Entry> = emptyList(),
        val stations: List<Entry> = emptyList(),
        val books: List<Entry> = emptyList(),
        val podcasts: List<Entry> = emptyList()
    ) {
        val radioMs: Long get() = months.sumOf { it.radioMs }
        val musicMs: Long get() = months.sumOf { it.musicMs }
        val booksMs: Long get() = months.sumOf { it.booksMs }
        val podcastsMs: Long get() = months.sumOf { it.podcastsMs }
        val totalMs: Long get() = months.sumOf { it.totalMs }
        val bestMonth: ListeningStats.MonthStat? get() = months.filter { it.totalMs > 0 }.maxByOrNull { it.totalMs }
    }

    /** The cards of the summary; one without anything to show is left out. */
    enum class Card { OVERVIEW, ARTISTS, TRACKS, STATIONS, BOOKS, PODCASTS, POSTER }

    /** The year in which counting began: stations and books only from the version that added this. */
    const val FIRST_YEAR = 2026

    private const val KEEP_YEARS = 5
    private const val MAX_ENTRIES = 200
    private const val SEP = '\u0001'

    /** Shorter listening was only a try. */
    private const val MIN_SHOWN_MS = 60_000L

    fun recordPlay(json: String, year: Int, artist: String, title: String): String = edit(json, year) { y ->
        add(y, Kind.ARTIST, artist.trim(), 1L)
        if (title.isNotBlank()) add(y, Kind.TRACK, "${title.trim()}$SEP${artist.trim()}", 1L)
    }

    /** Adds ms of listening to a station, a book ([subtitle] = author) or a podcast. */
    fun recordTime(json: String, year: Int, kind: Kind, title: String, subtitle: String, ms: Long): String {
        if (title.isBlank() || ms < 1_000L) return json
        return edit(json, year) { y ->
            add(y, kind, if (subtitle.isBlank()) title.trim() else "${title.trim()}$SEP${subtitle.trim()}", ms / 1000)
        }
    }

    /**
     * The years started to be counted apart in 3.8.9. When everything heard before fell in one year,
     * the counts for all time are that year's, so its summary does not start from nothing.
     */
    fun startFrom(json: String, statsJson: String, topsJson: String): String {
        if (json.isNotBlank()) return json
        val year = ListeningStats.years(statsJson).singleOrNull() ?: return json
        val tops = runCatching { JSONObject(topsJson) }.getOrNull() ?: return json
        return edit("", year) { y ->
            ListeningStats.top(topsJson, "a", MAX_ENTRIES).forEach { add(y, Kind.ARTIST, it.title, it.plays.toLong()) }
            tops.optJSONObject("t")?.let { t -> t.keys().forEach { add(y, Kind.TRACK, it, t.optLong(it)) } }
            ListeningStats.podcastTimes(topsJson).forEach { add(y, Kind.PODCAST, it.title, it.ms / 1000) }
        }
    }

    fun top(json: String, year: Int, kind: Kind, limit: Int = 5): List<Entry> {
        val map = runCatching { JSONObject(json).optJSONObject(year.toString())?.optJSONObject(kind.key) }.getOrNull() ?: return emptyList()
        val counted = kind == Kind.ARTIST || kind == Kind.TRACK
        return map.keys().asSequence()
            .map { Entry(it.substringBefore(SEP), it.substringAfter(SEP, ""), map.optLong(it) * if (counted) 1L else 1000L) }
            .filter { counted || it.amount >= MIN_SHOWN_MS }
            .sortedWith(compareByDescending<Entry> { it.amount }.thenBy { it.title.lowercase() })
            .take(limit).toList()
    }

    /** Years with anything to show, the latest first. */
    fun years(json: String, statsJson: String): List<Int> {
        val own = runCatching { JSONObject(json).keys().asSequence().mapNotNull { it.toIntOrNull() }.toList() }.getOrDefault(emptyList())
        return (own + ListeningStats.years(statsJson)).distinct().sortedDescending()
            .filter { cards(summary(json, statsJson, it)).isNotEmpty() }
    }

    fun summary(json: String, statsJson: String, year: Int) = Summary(
        year = year,
        months = ListeningStats.monthlySeries(statsJson, year),
        artists = top(json, year, Kind.ARTIST),
        tracks = top(json, year, Kind.TRACK),
        stations = top(json, year, Kind.STATION),
        books = top(json, year, Kind.BOOK),
        podcasts = top(json, year, Kind.PODCAST)
    )

    fun cards(s: Summary): List<Card> {
        val lists = listOf(Card.ARTISTS to s.artists, Card.TRACKS to s.tracks, Card.STATIONS to s.stations, Card.BOOKS to s.books, Card.PODCASTS to s.podcasts)
            .filter { it.second.isNotEmpty() }.map { it.first }
        val overview = if (s.totalMs >= MIN_SHOWN_MS) listOf(Card.OVERVIEW) else emptyList()
        // everything on one card, when there is more than one thing to put on it
        val poster = if (lists.size >= 2 && overview.isNotEmpty()) listOf(Card.POSTER) else emptyList()
        return overview + lists + poster
    }

    private fun edit(json: String, year: Int, change: (JSONObject) -> Unit): String {
        val root = runCatching { JSONObject(json) }.getOrElse { JSONObject() }
        val y = root.optJSONObject(year.toString()) ?: JSONObject().also { root.put(year.toString(), it) }
        change(y)
        root.keys().asSequence().toList().sortedByDescending { it.toIntOrNull() ?: 0 }.drop(KEEP_YEARS).forEach { root.remove(it) }
        return root.toString()
    }

    private fun add(year: JSONObject, kind: Kind, key: String, amount: Long) {
        if (key.isBlank() || amount <= 0L) return
        val map = year.optJSONObject(kind.key) ?: JSONObject().also { year.put(kind.key, it) }
        map.put(key, map.optLong(key) + amount)
        if (map.length() > MAX_ENTRIES) {
            // the least listened to go, but never the one just added
            map.keys().asSequence().filter { it != key }.sortedBy { map.optLong(it) }.take(MAX_ENTRIES / 4).toList().forEach { map.remove(it) }
        }
    }
}
