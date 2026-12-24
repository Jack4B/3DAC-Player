package pl.radiodrive.app.data

import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale
import org.json.JSONObject

/** What the "Nowe" list looks like, set in Settings → Podcasty i YouTube. */
data class InboxLayout(
    /** Episodes shown of a day or a podcast before "Pokaż wszystkie"; 0 = only its name. */
    val perSection: Int = 5,
    /** Days with episodes on the list; the older ones are only named, one tap opens them. */
    val openDays: Int = 7,
    /** Sections of podcasts instead of days. */
    val byPodcast: Boolean = false,
    /** The row of podcast covers on top, to see only one of them. */
    val covers: Boolean = true
) {
    fun encode(): JSONObject = JSONObject().put("n", perSection).put("days", openDays).put("pod", byPodcast).put("cov", covers)

    companion object {
        val PER_SECTION = listOf(0, 3, 5, 10)
        val OPEN_DAYS = listOf(1, 3, 7)

        fun decode(o: JSONObject?): InboxLayout {
            val usual = InboxLayout()
            if (o == null) return usual
            return InboxLayout(
                perSection = o.optInt("n", usual.perSection).takeIf { it in PER_SECTION } ?: usual.perSection,
                openDays = o.optInt("days", usual.openDays).takeIf { it in OPEN_DAYS } ?: usual.openDays,
                byPodcast = o.optBoolean("pod", usual.byPodcast),
                covers = o.optBoolean("cov", usual.covers)
            )
        }
    }
}

/** The new episodes day by day: each day shows a few, all of them wait on its own page. */
object InboxDays {

    /** [day]: days since 1970, in the phone's time zone. */
    class Day(val day: Long, val title: String, val isOld: Boolean, val episodes: List<FeedEpisode>)

    /** The podcasts of some episodes, the most episodes first. */
    class Source(val subscription: PodcastSubscription, val count: Int)

    /** [openDays]: see [InboxLayout.openDays]. */
    fun of(episodes: List<FeedEpisode>, nowMs: Long, openDays: Int = InboxLayout().openDays, zone: ZoneId = ZoneId.systemDefault()): List<Day> {
        val today = dayOf(nowMs, zone)
        // a date slightly ahead (a wrong clock at the publisher) is today
        return episodes.groupBy { dayOf(it.episode.pubDateMs, zone).coerceAtMost(today) }
            .toSortedMap(reverseOrder())
            .map { (day, eps) -> Day(day, title(day, today), today - day >= openDays, eps) }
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
