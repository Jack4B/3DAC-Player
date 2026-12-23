package pl.radiodrive.app.data

import org.junit.Assert.assertEquals
import org.junit.Test

class StartedEpisodesTest {
    private val day = 24L * 60 * 60 * 1000
    private val now = 1_800_000_000_000L
    private val sub = PodcastSubscription("a", "A")

    private fun feed(vararg ages: Pair<String, Int>) =
        PodcastFeed(sub, ages.map { (id, days) -> PodcastEpisode(guid = id, title = id, audioUrl = id, pubDateMs = now - days * day) })

    private fun started(feed: PodcastFeed) = feed.episodes.indices.map { FeedEpisode(feed, it) }
    private fun ids(list: List<FeedEpisode>) = list.map { it.episode.guid }

    @Test
    fun lastListenedToIsFirst() {
        val f = feed("newest" to 1, "yesterday" to 90, "early" to 50, "late" to 60)
        // the last two were heard before the times were noted: the later one is further in the saved positions
        val progress = linkedMapOf("early" to 5L, "late" to 5L, "newest" to 5L, "yesterday" to 5L)
        val heard = mapOf("newest" to now - 3 * day, "yesterday" to now - day)
        assertEquals(
            listOf("yesterday", "newest", "late", "early"),
            ids(PodcastInbox.inProgress(listOf(sub), mapOf("a" to f), progress, heard))
        )
    }

    @Test
    fun longAgoMeansNotTouchedForAMonth() {
        val f = feed("oldButHeard" to 400, "left" to 50, "unknownOld" to 45, "unknownFresh" to 10, "noDate" to 0)
        val heard = mapOf("oldButHeard" to now - 2 * day, "left" to now - 31 * day)
        val undated = f.copy(episodes = f.episodes.map { if (it.guid == "noDate") it.copy(pubDateMs = 0L) else it })
        assertEquals(listOf("left", "unknownOld"), ids(StartedEpisodes.longAgo(started(undated), heard, now)))
    }

    @Test
    fun timesComeFromBothPlaces() {
        val recent = listOf(
            RecentPlay(kind = RecentKind.PODCAST, title = "x", trackUri = "x", playedAtMs = 50),
            RecentPlay(kind = RecentKind.MUSIC, title = "m", trackUri = "m", playedAtMs = 60)
        )
        assertEquals(mapOf("x" to 50L, "y" to 7L), StartedEpisodes.times(mapOf("x" to 20L, "y" to 7L), recent))
    }

    @Test
    fun theOldestTimesAreForgotten() {
        val before = (1..500).associate { "e$it" to it.toLong() }
        val after = StartedEpisodes.heard(before, listOf("new", "e1"), now)
        assertEquals(500, after.size)
        assertEquals(now, after["e1"])
        assertEquals(now, after["new"])
        assertEquals(null, after["e2"])
    }
}
