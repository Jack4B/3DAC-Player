package pl.radiodrive.app.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.ZoneId

class PodcastInboxTest {
    private val day = 24L * 60 * 60 * 1000
    private val now = 1_800_000_000_000L
    private val utc = ZoneId.of("UTC")

    private fun ep(id: String, ageDays: Double) =
        PodcastEpisode(guid = id, title = id, audioUrl = "https://ex.pl/$id.mp3", pubDateMs = now - (ageDays * day).toLong())

    private fun feed(url: String, vararg eps: PodcastEpisode) = PodcastFeed(PodcastSubscription(url, "P $url"), eps.toList())

    @Test
    fun episodesStayUntilHandledNotJustTwoWeeks() {
        val f = feed("a", ep("fresh", 1.0), ep("month", 25.0), ep("old", 40.0), ep("before", 70.0))
        val extras = ExtrasSettings(podcastSubscribedAt = mapOf("a" to now - 60 * day), podcastInboxSinceMs = now - 60 * day)
        val subs = listOf(f.subscription)
        // 25 days old is still new (the old 14-day window dropped it); auto-hide after 30 days
        assertEquals(listOf("fresh", "month"), PodcastInbox.episodes(subs, mapOf("a" to f), extras, emptyMap(), now).map { it.episode.guid })
        // never hide: everything after following the podcast
        val forever = extras.copy(podcastAutoHideDays = 0)
        assertEquals(listOf("fresh", "month", "old"), PodcastInbox.episodes(subs, mapOf("a" to f), forever, emptyMap(), now).map { it.episode.guid })
    }

    @Test
    fun playedStartedSkippedOrQueuedLeaveTheInbox() {
        val f = feed("a", ep("p", 1.0), ep("s", 1.0), ep("d", 1.0), ep("q", 1.0), ep("n", 1.0))
        val extras = ExtrasSettings(
            podcastSubscribedAt = mapOf("a" to now - 7 * day),
            podcastDismissed = listOf("https://ex.pl/d.mp3"),
            podcastQueue = listOf(QueuedEpisode(f.subscription, f.episodes[3]))
        )
        val progress = mapOf("https://ex.pl/p.mp3" to PodcastCodec.FINISHED, "https://ex.pl/s.mp3" to 60_000L)
        val inbox = PodcastInbox.episodes(listOf(f.subscription), mapOf("a" to f), extras, progress, now)
        assertEquals(listOf("n"), inbox.map { it.episode.guid })
        assertEquals(1, PodcastInbox.count(f, extras, progress, now))
        assertEquals(listOf("s"), PodcastInbox.inProgress(listOf(f.subscription), mapOf("a" to f), progress).map { it.episode.guid })
    }

    @Test
    fun episodesBeforeFollowingAreNotNew() {
        val f = feed("a", ep("after", 2.0), ep("before", 9.0))
        val extras = ExtrasSettings(podcastSubscribedAt = mapOf("a" to now - 7 * day))
        assertEquals(listOf("after"), PodcastInbox.episodes(listOf(f.subscription), mapOf("a" to f), extras, emptyMap(), now).map { it.episode.guid })
    }

    @Test
    fun startDatesForOldAndNewSubscriptions() {
        val subs = listOf(PodcastSubscription("a", "A"), PodcastSubscription("b", "B"))
        // first run: existing podcasts keep the last two weeks
        val first = PodcastInbox.withStartDates(ExtrasSettings(), subs, now)
        assertEquals(now - 14 * day, first.podcastInboxSinceMs)
        assertEquals(now - 14 * day, first.podcastSubscribedAt["a"])
        // later: a newly followed podcast brings its last week; a removed one is forgotten
        val later = PodcastInbox.withStartDates(first, listOf(subs[1], PodcastSubscription("c", "C")), now + day)
        assertEquals(setOf("b", "c"), later.podcastSubscribedAt.keys)
        assertEquals(now + day - 7 * day, later.podcastSubscribedAt["c"])
        assertEquals(first.podcastInboxSinceMs, later.podcastInboxSinceMs)
        // nothing to do: the same object back
        assertTrue(PodcastInbox.withStartDates(later, listOf(subs[1], PodcastSubscription("c", "C")), now + day) === later)
    }

    @Test
    fun previewCapsPerPodcast() {
        val daily = feed("d", ep("d1", 0.1), ep("d2", 0.2), ep("d3", 0.3), ep("d4", 0.4), ep("d5", 0.5))
        val weekly = feed("w", ep("w1", 3.0))
        val extras = ExtrasSettings(podcastSubscribedAt = mapOf("d" to now - 7 * day, "w" to now - 7 * day))
        val all = PodcastInbox.episodes(listOf(daily.subscription, weekly.subscription), mapOf("d" to daily, "w" to weekly), extras, emptyMap(), now)
        assertEquals(6, all.size)
        assertEquals(listOf("d1", "d2", "d3", "w1"), PodcastInbox.preview(all).map { it.episode.guid })
    }

    @Test
    fun dateGroupsAndDismissCap() {
        assertEquals(PodcastInbox.DateGroup.TODAY, PodcastInbox.groupOf(now - 1000, now, utc))
        assertEquals(PodcastInbox.DateGroup.YESTERDAY, PodcastInbox.groupOf(now - day, now, utc))
        assertEquals(PodcastInbox.DateGroup.WEEK, PodcastInbox.groupOf(now - 3 * day, now, utc))
        assertEquals(PodcastInbox.DateGroup.EARLIER, PodcastInbox.groupOf(now - 10 * day, now, utc))
        val many = PodcastInbox.dismiss((1..3_000).map { "u$it" }, listOf("x", "u1"))
        assertEquals(PodcastInbox.MAX_DISMISSED, many.size)
        assertEquals("u1", many.last())
        assertFalse("u2" in many)
    }

    @Test
    fun settingsSurviveEncoding() {
        val e = ExtrasSettings(
            podcastSubscribedAt = mapOf("a" to 5L), podcastInboxSinceMs = 4L, podcastDismissed = listOf("x"),
            podcastLastVisitMs = 3L, podcastAutoHideDays = 7, podcastDigest = true, podcastLastDigestMs = 2L
        )
        val back = ExtrasSettings.decode(e.encode())
        assertEquals(e.podcastSubscribedAt, back.podcastSubscribedAt)
        assertEquals(listOf("x"), back.podcastDismissed)
        assertEquals(7, back.podcastAutoHideDays)
        assertTrue(back.podcastDigest)
        assertEquals(30, ExtrasSettings.decode("{}").podcastAutoHideDays)
    }

    @Test
    fun digestTitlePlurals() {
        assertEquals("1 nowy odcinek w 1 podcaście", PodcastAutomation.digestTitle(1, 1))
        assertEquals("3 nowe odcinki w 2 podcastach", PodcastAutomation.digestTitle(3, 2))
        assertEquals("12 nowych odcinków w 5 podcastach", PodcastAutomation.digestTitle(12, 5))
        assertEquals("22 nowe odcinki w 5 podcastach", PodcastAutomation.digestTitle(22, 5))
    }
}
