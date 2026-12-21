package pl.radiodrive.app.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate
import java.time.ZoneOffset

class PodcastAdviceTest {
    private val today = LocalDate.of(2026, 12, 21) // a Monday
    private val feed = "https://x/feed"

    private fun heard(json: String, url: String, day: LocalDate, sec: Long = 600) =
        ListeningStats.recordEpisodeTime(ListeningStats.recordPodcastTime(json, feed, "P", sec * 1000), url, feed, sec * 1000, day)

    @Test
    fun finishedAndGivenUpEpisodesAreCounted() {
        var json = heard("", "a", today.minusDays(20))
        json = heard(json, "b", today.minusDays(20))
        json = heard(json, "c", today.minusDays(20))
        json = heard(json, "tried", today.minusDays(20), sec = 20)
        json = heard(json, "fresh", today.minusDays(3))
        json = ListeningStats.recordEpisodeFinished(json, "a")
        // only marked as played, never listened to
        json = ListeningStats.recordEpisodeFinished(json, "x")
        json = ListeningStats.settleEpisodes(json, today) { it == "c" }
        val t = ListeningStats.podcastTimes(json).single()
        assertEquals(1 to 1, t.finished to t.abandoned)
        assertEquals(today.minusDays(3).toEpochDay(), t.lastDay)
        assertEquals(today.minusDays(20), ListeningStats.episodesSince(json))
        // counted once
        assertEquals(json, ListeningStats.settleEpisodes(json, today) { false })
        // the tops of music are not touched
        assertEquals(1, ListeningStats.top(ListeningStats.recordPlay(json, "A", "", "T"), "a").size)
    }

    @Test
    fun weeksStartOnMonday() {
        var json = ListeningStats.merge("", today.minusDays(1), mapOf("p" to 60_000L, "m" to 5_000L))
        json = ListeningStats.merge(json, today, mapOf("p" to 30_000L))
        val weeks = ListeningStats.podcastWeeks(json, today)
        assertEquals(8, weeks.size)
        assertEquals(ListeningStats.WeekStat(today, 30_000L), weeks.last())
        assertEquals(ListeningStats.WeekStat(today.minusDays(7), 60_000L), weeks[6])
        assertEquals(60_000L, ListeningStats.podcastWeeks(json, today.minusDays(1)).last().podcastsMs)
    }

    private fun ms(daysAgo: Long) = today.minusDays(daysAgo).atStartOfDay(ZoneOffset.UTC).toInstant().toEpochMilli()
    private fun hints(times: List<ListeningStats.PodcastTime>, extras: ExtrasSettings, recent: List<RecentPlay> = emptyList(), since: LocalDate? = today.minusDays(100)) =
        PodcastAdvice.hints(listOf(PodcastSubscription(feed, "P")), times, extras, recent, since, today, ZoneOffset.UTC).map { it.reason }

    @Test
    fun hintsGiveTheReason() {
        assertEquals("Od 7 mies. nie ma nowego odcinka.", hints(emptyList(), ExtrasSettings(podcastLastSeenMs = mapOf(feed to ms(210)))).single())
        val left = ListeningStats.PodcastTime(feed, "P", 1, finished = 1, abandoned = 4, lastDay = today.toEpochDay())
        assertEquals("Zwykle nie słuchasz do końca: porzucone 4, skończone 1.", hints(listOf(left), ExtrasSettings()).single())
        assertEquals("Nie słuchasz go od co najmniej 60 dni.", hints(listOf(left.copy(abandoned = 0, lastDay = today.toEpochDay() - 60)), ExtrasSettings()).single())
    }

    @Test
    fun nothingIsSaidWithoutEnoughData() {
        val extras = ExtrasSettings(podcastSubscribedAt = mapOf(feed to ms(10)), podcastLastSeenMs = mapOf(feed to ms(2)))
        assertTrue(hints(emptyList(), extras).isEmpty())
        assertTrue(hints(emptyList(), ExtrasSettings(), since = null).isEmpty())
        assertTrue(hints(emptyList(), ExtrasSettings(), since = today.minusDays(5)).isEmpty())
        val recent = RecentPlay(RecentKind.PODCAST, "t", playedAtMs = ms(1), feedUrl = feed)
        assertTrue(hints(emptyList(), ExtrasSettings(), listOf(recent)).isEmpty())
    }
}
