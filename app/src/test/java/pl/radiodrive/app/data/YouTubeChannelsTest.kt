package pl.radiodrive.app.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class YouTubeChannelsTest {

    @Test
    fun audioUrls() {
        assertEquals("ytaudio://tjB_fvQs0VI", YouTubeChannels.audioUrlFor("tjB_fvQs0VI"))
        assertEquals("tjB_fvQs0VI", YouTubeChannels.videoIdOf("ytaudio://tjB_fvQs0VI"))
        assertNull(YouTubeChannels.videoIdOf("ytaudio://bad"))
        assertNull(YouTubeChannels.videoIdOf("https://ex.pl/a.mp3"))
        assertTrue(PodcastCodec.isEpisodeUrl("ytaudio://tjB_fvQs0VI"))
        assertFalse(PodcastCodec.isEpisodeUrl("javascript:alert(1)"))
    }

    @Test
    fun channelLinks() {
        assertEquals("UClhEl4bMD8_escGCCTmRAYg", YouTubeChannels.channelIdFromUrl("https://www.youtube.com/channel/UClhEl4bMD8_escGCCTmRAYg"))
        assertNull(YouTubeChannels.channelIdFromUrl("https://www.youtube.com/@KanalZeroPL"))
        assertTrue(YouTubeChannels.isChannelPageUrl("https://www.youtube.com/@KanalZeroPL"))
        assertTrue(YouTubeChannels.isChannelPageUrl("https://youtube.com/c/Something"))
        assertFalse(YouTubeChannels.isChannelPageUrl("https://www.youtube.com/watch?v=tjB_fvQs0VI"))
        assertEquals(
            "https://www.youtube.com/feeds/videos.xml?channel_id=UClhEl4bMD8_escGCCTmRAYg",
            YouTubeChannels.feedUrlFor("UClhEl4bMD8_escGCCTmRAYg")
        )
    }

    @Test
    fun readsChannelPageHead() {
        val html = """<html><head><meta property="og:title" content="Kanał Zero">
            <meta property="og:image" content="https://yt3.googleusercontent.com/abc=s900-c-k">
            <link rel="alternate" type="application/rss+xml" title="RSS" href="https://www.youtube.com/feeds/videos.xml?channel_id=UClhEl4bMD8_escGCCTmRAYg">
            </head></html>"""
        val page = YouTubeChannels.parseChannelPage(html)!!
        assertEquals("UClhEl4bMD8_escGCCTmRAYg", page.channelId)
        assertEquals("Kanał Zero", page.title)
        assertEquals("https://yt3.googleusercontent.com/abc=s900-c-k", page.imageUrl)
        assertNull(YouTubeChannels.parseChannelPage("<html></html>"))
    }

    @Test
    fun channelFeedBecomesAudioEpisodes() {
        val bytes = javaClass.getResourceAsStream("/youtube/channel_feed.xml")!!.readBytes()
        val url = "https://www.youtube.com/feeds/videos.xml?channel_id=UClhEl4bMD8_escGCCTmRAYg"
        val feed = PodcastCodec.parseRss(bytes, url)!!
        assertEquals("Kanał Zero", feed.subscription.title)
        assertEquals(2, feed.episodes.size)
        val ep = feed.episodes.first { it.audioUrl == "ytaudio://tjB_fvQs0VI" }
        assertTrue(ep.title.startsWith("KRYCHOWIAK"))
        assertEquals("https://i1.ytimg.com/vi/tjB_fvQs0VI/hqdefault.jpg", ep.imageUrl)
        assertTrue(ep.description.contains("Pierwszy gwizdek"))
        assertTrue(ep.pubDateMs > 0)
        // survives the episode cache and the listening queue
        val cached = PodcastCodec.decodeEpisodes(PodcastCodec.encodeEpisodes(feed))!!
        assertEquals(feed.episodes.map { it.audioUrl }, cached.episodes.map { it.audioUrl })
    }

    @Test
    fun channelNamesAndHandles() {
        assertEquals("kanalzero", YouTubeChannels.nameKey("Kanał Zero"))
        assertEquals("kanalzero", YouTubeChannels.nameKey("  KANAŁ  ZERO! "))
        assertEquals(listOf("kanalzero", "kanalzeropl", "kanalzeroofficial", "kanalzerotv"), YouTubeChannels.handleCandidates("kanał zero"))
        assertTrue(YouTubeChannels.handleCandidates("ab").isEmpty())
    }

    @Test
    fun duplicateDirectoryResultsCollapse() {
        val json = """{"results":[{"collectionName":"A","feedUrl":"https://f.pl/rss"},{"collectionName":"A","feedUrl":"https://f.pl/rss"},{"collectionName":"B","feedUrl":"https://g.pl/rss"}]}"""
        assertEquals(listOf("A", "B"), PodcastCodec.parseItunesSearch(json).map { it.title })
    }
}
