package pl.radiodrive.app.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class PodcastAutomationTest {

    private fun ep(n: Int, date: Long, dur: Long = 3_600_000L) =
        PodcastEpisode(guid = "g$n", title = "Odcinek $n", audioUrl = "https://cdn.example.com/ep$n.mp3?x=1", pubDateMs = date, durationMs = dur)

    private val eps = listOf(ep(1, 1_000L), ep(2, 2_000L), ep(3, 3_000L))

    @Test
    fun firstCheckNeverNotifies() {
        assertTrue(PodcastAutomation.newEpisodes(eps, null).isEmpty())
        assertTrue(PodcastAutomation.newEpisodes(eps, 0L).isEmpty())
    }

    @Test
    fun onlyEpisodesAfterLastSeenAreNewNewestFirst() {
        val fresh = PodcastAutomation.newEpisodes(eps, 1_500L)
        assertEquals(listOf("g3", "g2"), fresh.map { it.guid })
        assertEquals(3_000L, PodcastAutomation.newestPubDate(eps, 0L))
        assertEquals(42L, PodcastAutomation.newestPubDate(emptyList(), 42L))
    }

    @Test
    fun keepsNewestUnfinishedEpisodes() {
        val progress = mapOf(eps[2].audioUrl to PodcastCodec.FINISHED, eps[1].audioUrl to 60_000L)
        val keep = PodcastAutomation.toKeepDownloaded(eps, progress, 2)
        assertEquals(listOf("g2", "g1"), keep.map { it.guid })
        assertTrue(PodcastAutomation.toKeepDownloaded(eps, emptyMap(), 0).isEmpty())
    }

    @Test
    fun notificationTexts() {
        assertEquals("Nowy odcinek: Raport", PodcastAutomation.notificationTitle("Raport", 1))
        assertEquals("Raport: 4 nowe odcinki", PodcastAutomation.notificationTitle("Raport", 4))
        val many = (1..5).map { ep(it, it.toLong()) }
        val text = PodcastAutomation.notificationText(many)
        assertTrue(text.startsWith("Odcinek 1\nOdcinek 2\nOdcinek 3"))
        assertTrue(text.endsWith("…i 2 więcej"))
    }

    @Test
    fun skipIntroOnlyFromTheBeginning() {
        assertEquals(30_000L, PodcastAutomation.startPositionMs(0L, 30))
        assertEquals(30_000L, PodcastAutomation.startPositionMs(10_000L, 30))
        assertEquals(120_000L, PodcastAutomation.startPositionMs(120_000L, 30))
        assertEquals(0L, PodcastAutomation.startPositionMs(0L, 0))
        // A short clip is never skipped into the middle.
        assertEquals(0L, PodcastAutomation.startPositionMs(0L, 30, durationMs = 45_000L))
        assertEquals(30_000L, PodcastAutomation.startPositionMs(0L, 30, durationMs = 0L))
    }

    @Test
    fun fileNamesAreStableAndSafe() {
        val a = PodcastAutomation.fileKey("https://a.example/x.mp3")
        assertEquals(a, PodcastAutomation.fileKey("https://a.example/x.mp3"))
        assertEquals(24, a.length)
        assertTrue(a.all { it in '0'..'9' || it in 'a'..'f' })
        assertEquals("m4a", PodcastAutomation.extensionFor("https://a.example/ep.M4A?token=1"))
        assertEquals("mp3", PodcastAutomation.extensionFor("https://a.example/stream?id=5"))
        assertEquals("mp3", PodcastAutomation.extensionFor("https://a.example/file.exe"))
    }

    @Test
    fun episodeCacheRoundTrip() {
        val feed = PodcastFeed(PodcastSubscription("https://feed.example/rss", "Raport", "Autor", "https://img.example/a.jpg"), eps)
        val back = PodcastCodec.decodeEpisodes(PodcastCodec.encodeEpisodes(feed))
        assertNotNull(back)
        assertEquals(feed.subscription, back!!.subscription)
        assertEquals(eps.map { it.copy(description = "") }, back.episodes)
        assertEquals(2, PodcastCodec.decodeEpisodes(PodcastCodec.encodeEpisodes(feed, limit = 2))!!.episodes.size)
        assertNull(PodcastCodec.decodeEpisodes("{\"url\":\"file:///etc\"}"))
        assertNull(PodcastCodec.decodeEpisodes("garbage"))
    }

    @Test
    fun podcastPrefsSurviveExtrasRoundTrip() {
        val extras = ExtrasSettings(podcastPrefs = mapOf("https://feed.example/rss" to PodcastPrefs(1.5f, 45)), podcastAutoDownload = true, podcastAutoDownloadCount = 3)
        val back = ExtrasSettings.decode(extras.encode())
        assertEquals(PodcastPrefs(1.5f, 45), back.prefsFor("https://feed.example/rss"))
        assertEquals(PodcastPrefs(), back.prefsFor("https://other.example/rss"))
        assertTrue(back.podcastAutoDownload)
        assertEquals(3, back.podcastAutoDownloadCount)
    }
}
