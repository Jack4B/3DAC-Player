package pl.radiodrive.app.data

import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId

/** Followed podcasts that are perhaps not worth following any more, with the reason. */
object PodcastAdvice {
    data class Hint(val feedUrl: String, val title: String, val reason: String)

    private const val SILENT_DAYS = 180L
    private const val UNHEARD_DAYS = 45L
    private const val MIN_ABANDONED = 3
    private const val MAX = 4

    /**
     * [times]: [ListeningStats.podcastTimes]; [since]: the day episodes started to be counted. Without
     * enough data about a podcast nothing is said about it.
     */
    fun hints(
        subs: List<PodcastSubscription>,
        times: List<ListeningStats.PodcastTime>,
        extras: ExtrasSettings,
        recent: List<RecentPlay>,
        since: LocalDate?,
        today: LocalDate,
        zone: ZoneId = ZoneId.systemDefault()
    ): List<Hint> {
        fun daysAgo(ms: Long): Long = today.toEpochDay() - Instant.ofEpochMilli(ms).atZone(zone).toLocalDate().toEpochDay()
        val byFeed = times.associateBy { it.feedUrl }
        return subs.mapNotNull { sub ->
            val t = byFeed[sub.feedUrl]
            val newest = extras.podcastLastSeenMs[sub.feedUrl]?.takeIf { it > 0L }?.let(::daysAgo)
            val followed = extras.podcastSubscribedAt[sub.feedUrl]?.takeIf { it > 0L }?.let(::daysAgo)
            val counted = since?.let { today.toEpochDay() - it.toEpochDay() } ?: 0L
            val heard = listOfNotNull(
                t?.lastDay?.takeIf { it > 0L }?.let { today.toEpochDay() - it },
                recent.filter { it.kind == RecentKind.PODCAST && it.feedUrl == sub.feedUrl }.maxOfOrNull { it.playedAtMs }?.let(::daysAgo)
            ).minOrNull()
            val unheard = heard ?: minOf(counted, followed ?: counted)
            val reason = when {
                newest != null && newest >= SILENT_DAYS -> 0 to "Od ${newest / 30} mies. nie ma nowego odcinka."
                t != null && t.abandoned >= MIN_ABANDONED && t.abandoned >= t.finished * 2 ->
                    1 to "Zwykle nie słuchasz do końca: porzucone ${t.abandoned}, skończone ${t.finished}."
                unheard >= UNHEARD_DAYS -> 2 to "Nie słuchasz go od co najmniej $unheard dni."
                else -> null
            }
            reason?.let { (order, text) -> order to Hint(sub.feedUrl, sub.title, text) }
        }.sortedBy { it.first }.map { it.second }.take(MAX)
    }
}
