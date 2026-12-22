package pl.radiodrive.app.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import pl.radiodrive.app.data.PodcastDownloads.Saved

class PodcastDownloadsTest {
    private fun ep(id: String, date: Long = 0L) = PodcastEpisode(id, id, "https://x/$id.mp3", pubDateMs = date)
    private fun q(id: String) = QueuedEpisode(PodcastSubscription("https://x/feed", "P"), ep(id))

    @Test
    fun mostNeededComeFirstWithoutYouTube() {
        val yt = QueuedEpisode(PodcastSubscription("https://y/feed", "Y"), PodcastEpisode("v", "v", "ytaudio://abcdefghijk"))
        val next = listOf(yt, q("n1"), q("n2"), q("n3"), q("n4"))
        val wanted = PodcastDownloads.wanted(next, listOf(q("q1"), q("n2")), listOf(ep("old", 1), ep("new", 2)), prefetch = true)
        assertEquals(listOf("n1", "n2", "n3", "q1", "new", "old").map { "https://x/$it.mp3" }, wanted)
        assertEquals("https://x/q1.mp3", PodcastDownloads.wanted(next, listOf(q("q1")), emptyList(), prefetch = false).single())
    }

    @Test
    fun finishedGoFirstThenTheOldestThenTheLeastNeeded() {
        val saved = listOf(Saved("done", 10, 9), Saved("old", 10, 1), Saved("newer", 10, 5), Saved("w1", 10, 2), Saved("w2", 10, 3))
        fun free(need: Long) = PodcastDownloads.toFree(saved, 50, need, setOf("done"), listOf("w1", "w2"), emptySet())?.map { it.key }
        assertEquals(emptyList<String>(), free(0))
        assertEquals(listOf("done"), free(5))
        assertEquals(listOf("done", "old", "newer", "w2"), free(40))
        assertNull(free(60))
    }

    @Test
    fun nothingIsDeletedForAnEpisodeThatWouldNotFitAnyway() {
        val saved = listOf(Saved("w1", 30, 1), Saved("hand", 30, 2))
        // the third most needed must not push out the first
        assertNull(PodcastDownloads.toFree(saved, 60, 20, emptySet(), listOf("w1", "w3"), setOf("hand", "w1")))
        // a smaller limit was set: what can go goes, what was downloaded by hand stays
        assertEquals(listOf("w1"), PodcastDownloads.toFree(saved, 20, 0, emptySet(), listOf("w1"), setOf("hand"))?.map { it.key })
        assertTrue(PodcastDownloads.toFree(saved, 0, 1_000, emptySet(), emptyList(), emptySet())!!.isEmpty())
    }

    @Test
    fun repeatedRunsAreStable() {
        // three wanted of 25, room for two: the third is refused each time and nothing is deleted
        val wanted = listOf("a", "b", "c")
        val have = mutableListOf<Saved>()
        repeat(3) { run ->
            wanted.forEachIndexed { i, key ->
                if (have.any { it.key == key }) return@forEachIndexed
                val free = PodcastDownloads.toFree(have, 60, 25, emptySet(), wanted, wanted.take(i).toSet()) ?: return@forEachIndexed
                have -= free.toSet()
                have += Saved(key, 25, run.toLong())
            }
            assertEquals(listOf("a", "b"), have.map { it.key })
            assertTrue(have.all { it.savedAtMs == 0L })
        }
    }

    @Test
    fun labelsAndSettings() {
        assertEquals("640 MB", PodcastDownloads.sizeLabel(640L * 1024 * 1024))
        assertEquals("1,5 GB", PodcastDownloads.sizeLabel(1536L * 1024 * 1024))
        assertEquals("0 MB", PodcastDownloads.sizeLabel(0))
        assertEquals(listOf("Bez limitu", "1 GB", "2 GB", "5 GB"), PodcastDownloads.LIMITS_MB.map(PodcastDownloads::limitLabel))
        val e = ExtrasSettings(podcastDownloadLimitMb = 2048, podcastPrefetchNext = false, podcastDownloadsKept = listOf("https://x/a.mp3"))
        assertEquals(e, ExtrasSettings.decode(e.encode()))
        assertEquals(0, ExtrasSettings.decode("""{"podDlMb":77}""").podcastDownloadLimitMb)
        assertTrue(ExtrasSettings.decode("{}").podcastPrefetchNext)
    }

    @Test
    fun aFinishedEpisodeDownloadedToBeHeardAgainStays() {
        val kept = listOf("new", "finished", "again")
        assertEquals(listOf("new", "again"), PodcastDownloads.keptByHand(kept, listOf("again")) { it != "new" })
        val e = ExtrasSettings(podcastDownloadsAgain = listOf("again"), audiobookSort = pl.radiodrive.app.model.AudiobookSortOrder.SERIES)
        assertEquals(e, ExtrasSettings.decode(e.encode()))
    }
}
