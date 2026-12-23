package pl.radiodrive.app.data

import org.junit.Assert.assertEquals
import org.junit.Test

class PodcastQueuePutBackTest {
    private val sub = PodcastSubscription("https://a.pl/rss", "A")
    private fun q(id: String) = QueuedEpisode(sub, PodcastEpisode(id, id, "https://a.pl/$id.mp3"))
    private fun ids(queue: List<QueuedEpisode>) = queue.joinToString("") { it.episode.guid }

    @Test
    fun anEpisodeTakenOffReturnsToItsPlace() {
        val before = listOf("1", "2", "3", "4").map(::q)
        fun after(url: String, vararg left: String) = ids(PodcastQueue.putBack(left.map(::q), before, q(url).audioUrl))
        assertEquals("1234", after("2", "1", "3", "4"))
        assertEquals("1234", after("4", "1", "2", "3"))
        assertEquals("124", after("2", "1", "4")) // the next one has gone too
        assertEquals("1345", after("1", "3", "4", "5")) // something new came in the meantime
        assertEquals("123", after("2", "1", "2", "3")) // already back
        assertEquals("13", after("9", "1", "3")) // was never there
    }
}
