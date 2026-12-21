package pl.radiodrive.app.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class PodcastCommuteTest {
    private val now = 1_800_000_000_000L
    private val min = 60_000L

    private fun fe(id: String, minutes: Long, feed: String = "f", sched: Long = 0L): FeedEpisode {
        val ep = PodcastEpisode(id, id, "https://ex.pl/$id.mp3", pubDateMs = now - 1000, durationMs = minutes * min, scheduledMs = sched)
        return FeedEpisode(PodcastFeed(PodcastSubscription(feed, "P $feed"), listOf(ep)), 0)
    }

    @Test
    fun remainingTimeCountsProgressAndSpeed() {
        val ep = PodcastEpisode("a", "a", "u", durationMs = 60 * min)
        assertEquals(60, PodcastCommute.remainingMinutes(ep, null, 1f))
        assertEquals(40, PodcastCommute.remainingMinutes(ep, null, 1.5f))
        assertEquals(30, PodcastCommute.remainingMinutes(ep, 30 * min, 1f))
        assertEquals(0, PodcastCommute.remainingMinutes(ep, PodcastCodec.FINISHED, 1f))
        assertEquals(0, PodcastCommute.remainingMinutes(ep.copy(durationMs = 0), null, 1f))
    }

    @Test
    fun oneEpisodeThatFitsAndASetOfShorterOnes() {
        val candidates = listOf(fe("q1", 12), fe("q2", 14), fe("long", 75), fe("fit", 28), fe("soon", 30, sched = now + 3_600_000))
        val plan = PodcastCommute.plan(30, candidates, emptyMap(), { 1f }, now)
        assertEquals("fit", plan.single?.item?.episode?.guid)
        // in order of preference, fitting the trip; the announcement is never picked
        assertEquals(listOf("q1", "q2"), plan.set.map { it.item.episode.guid })
        assertEquals(26, plan.setMinutes)
    }

    @Test
    fun speedMakesALongerEpisodeFit() {
        val plan = PodcastCommute.plan(30, listOf(fe("e", 45, "fast")), emptyMap(), { if (it == "fast") 1.5f else 1f }, now)
        assertEquals("e", plan.single?.item?.episode?.guid)
        assertEquals(30, plan.single?.minutes)
    }

    @Test
    fun nothingSensible() {
        val plan = PodcastCommute.plan(15, listOf(fe("a", 90), fe("b", 2)), emptyMap(), { 1f }, now)
        assertNull(plan.single)
        assertTrue(plan.set.isEmpty())
        assertTrue(plan.isEmpty)
    }
}
