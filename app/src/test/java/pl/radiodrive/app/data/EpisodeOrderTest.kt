package pl.radiodrive.app.data

import org.junit.Assert.assertEquals
import org.junit.Test
import pl.radiodrive.app.model.OfflineTrack

class EpisodeOrderTest {
    private fun t(id: String, feed: String = "f$id") = OfflineTrack(id, id, "", "", 0, "podcast:$feed", feed)
    private fun next(played: List<OfflineTrack>, upcoming: List<OfflineTrack>, list: List<OfflineTrack>, vararg before: String) =
        EpisodeOrder.upcoming(played, upcoming, list, before.toSet()).joinToString("") { it.uriString }

    private val a = t("a")
    private val b = t("b")
    private val c = t("c")
    private val d = t("d")

    @Test
    fun theListAddedWhileListeningFollows() {
        assertEquals("bc", next(listOf(a), listOf(b), listOf(b, c), "b"))
        // the episode itself was on the list and has just left it as finished
        assertEquals("bc", next(listOf(a), listOf(b, c), listOf(b, c), "a", "b", "c"))
        // it is on the list itself: not a second time
        assertEquals("b", next(listOf(a), listOf(b), listOf(a, b), "a", "b"))
    }

    @Test
    fun removedAndMovedEpisodesFollowTheList() {
        assertEquals("c", next(listOf(a), listOf(b, c), listOf(c), "b", "c"))
        assertEquals("cbd", next(listOf(a), listOf(b, c, d), listOf(c, b, d), "b", "c", "d"))
        assertEquals("", next(listOf(a), listOf(b), emptyList(), "b"))
    }

    @Test
    fun theListTakesThePlaceOfThePodcastsOwnOlderEpisodes() {
        val old = listOf(t("x", "fa"), t("y", "fa"))
        assertEquals("b", next(listOf(a), old, listOf(b)))
        assertEquals("xy", next(listOf(a), old, emptyList()))
        // nothing was to follow at all
        assertEquals("bc", next(listOf(a), emptyList(), listOf(b, c)))
    }

    @Test
    fun aSetOfItsOwnKeepsItsOrder() {
        // "Dojazd": b and c from different podcasts, not on the list
        assertEquals("bcd", next(listOf(a), listOf(b, c), listOf(d)))
        // b waits on the list, c does not; the others are added after them
        assertEquals("bcd", next(listOf(a), listOf(b, c), listOf(d, b), "b"))
    }

    @Test
    fun aPremiereDoesNotStopTheList() {
        val sub = PodcastSubscription("https://x.pl/rss", "X", "", "")
        fun q(id: String, at: Long = 0L) = QueuedEpisode(sub, PodcastEpisode(guid = id, title = id, audioUrl = "https://x.pl/$id.mp3", scheduledMs = at))
        val list = listOf(q("a"), q("soon", at = 10_000L), q("b"), q("heard"))
        val playable = PodcastQueue.playable(list, mapOf("https://x.pl/heard.mp3" to PodcastCodec.FINISHED), 5_000L)
        assertEquals(listOf("a", "b"), playable.map { it.episode.title })
    }
}
