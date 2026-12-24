package pl.radiodrive.app.data

import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

/** The new episodes day by day: each day shows a few, all of them wait on its own page. */
object InboxDays {
    /** On the list, before "Pokaż wszystkie z tego dnia". */
    const val SHOWN_PER_DAY = 15
    /** Days older than this are only named on the list; one tap opens them. */
    private const val OPEN_DAYS = 7L

    /** [day]: days since 1970, in the phone's time zone. */
    class Day(val day: Long, val title: String, val isOld: Boolean, val episodes: List<FeedEpisode>)

    /** The podcasts of some episodes, the most episodes first. */
    class Source(val subscription: PodcastSubscription, val count: Int)

    fun of(episodes: List<FeedEpisode>, nowMs: Long, zone: ZoneId = ZoneId.systemDefault()): List<Day> {
        val today = dayOf(nowMs, zone)
        // a date slightly ahead (a wrong clock at the publisher) is today
        return episodes.groupBy { dayOf(it.episode.pubDateMs, zone).coerceAtMost(today) }
            .toSortedMap(reverseOrder())
            .map { (day, eps) -> Day(day, title(day, today), today - day >= OPEN_DAYS, eps) }
    }

    fun title(day: Long, nowMs: Long, zone: ZoneId): String = title(day, dayOf(nowMs, zone))

    /** "Dzisiaj, 24 grudnia", "Wtorek, 22 grudnia". */
    private fun title(day: Long, today: Long): String {
        val date = LocalDate.ofEpochDay(day)
        val sameYear = date.year == LocalDate.ofEpochDay(today).year
        val named = date.format(DateTimeFormatter.ofPattern(if (sameYear) "d MMMM" else "d MMMM yyyy", POLISH))
        val name = when (today - day) {
            0L -> "Dzisiaj"
            1L -> "Wczoraj"
            else -> date.format(DateTimeFormatter.ofPattern("EEEE", POLISH)).replaceFirstChar { it.titlecase(POLISH) }
        }
        return "$name, $named"
    }

    fun sources(episodes: List<FeedEpisode>): List<Source> = episodes.groupBy { it.subscription.feedUrl }.values
        .map { Source(it.first().subscription, it.size) }
        .sortedWith(compareByDescending<Source> { it.count }.thenBy { it.subscription.title.lowercase(POLISH) })

    /** Of the [picked] podcasts only; all of them while none is picked, or none of those has anything left. */
    fun fromPicked(episodes: List<FeedEpisode>, picked: Set<String>): List<FeedEpisode> =
        episodes.filter { it.subscription.feedUrl in picked }.ifEmpty { episodes }

    private fun dayOf(ms: Long, zone: ZoneId): Long = Instant.ofEpochMilli(ms).atZone(zone).toLocalDate().toEpochDay()

    private val POLISH: Locale = Locale.forLanguageTag("pl-PL")
}
