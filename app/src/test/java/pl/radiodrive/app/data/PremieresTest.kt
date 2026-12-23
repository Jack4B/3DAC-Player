package pl.radiodrive.app.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class PremieresTest {
    private val sub = PodcastSubscription("https://yt/feed", "Kanał Zero")
    private fun ep(id: String, start: Long) = PodcastEpisode(id, "Film $id", "ytaudio://$id", scheduledMs = start)

    @Test
    fun aReminderIsSetAndTakenBack() {
        val one = Premieres.toggle(emptyList(), sub, ep("a", 5_000))
        val two = Premieres.toggle(one, sub, ep("b", 3_000))
        assertEquals(3_000L, Premieres.nextStartMs(two))
        assertEquals(listOf("ytaudio://b"), Premieres.due(two, 4_000).map { it.audioUrl })
        assertEquals(two, Premieres.decode(Premieres.encode(two)))
        assertEquals(one, Premieres.toggle(two, sub, ep("b", 3_000)))
    }

    @Test
    fun aMovedPremiereMovesItsReminder() {
        val list = Premieres.toggle(emptyList(), sub, ep("a", 5_000))
        assertEquals(9_000L, Premieres.follow(list, PodcastFeed(sub, listOf(ep("a", 9_000)))).single().startMs)
        // started, or no longer on the channel's list: the time stays
        assertEquals(list, Premieres.follow(list, PodcastFeed(sub, listOf(ep("a", 0)))))
        assertEquals(list, Premieres.follow(list, PodcastFeed(sub, emptyList())))
    }

    @Test
    fun aStartedPremiereGoesToTheFront() {
        val r = Premieres.toggle(emptyList(), sub, ep("a", 5_000)).single()
        val queue = listOf(QueuedEpisode(sub, ep("x", 0)), QueuedEpisode(sub, ep("a", 5_000)))
        val after = Premieres.toFront(queue, r)
        assertEquals(listOf("ytaudio://a", "ytaudio://x"), after.map { it.audioUrl })
        assertFalse(after.first().episode.isUpcoming(1_000))
        assertTrue(Premieres.isTooLate(r, 5_000 + 4 * 3_600_000L))
    }
}
