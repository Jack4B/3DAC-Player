package pl.radiodrive.app.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class PodcastLibraryTest {
    private val day = 24L * 60 * 60 * 1000
    private val now = 1_800_000_000_000L

    private fun ep(id: String, ageDays: Long) =
        PodcastEpisode(guid = id, title = id, audioUrl = "https://ex.pl/$id.mp3", pubDateMs = now - ageDays * day)

    private fun feed(url: String, vararg eps: PodcastEpisode) =
        PodcastFeed(PodcastSubscription(url, "Feed $url", "Autor", "https://ex.pl/$url.jpg"), eps.toList())

    @Test
    fun newMeansRecentAndUntouched() {
        assertTrue(PodcastLibrary.isNew(ep("a", 1), emptyMap(), now))
        assertFalse(PodcastLibrary.isNew(ep("a", 30), emptyMap(), now))
        assertFalse(PodcastLibrary.isNew(ep("a", 1), mapOf("https://ex.pl/a.mp3" to 10L), now))
        assertFalse(PodcastLibrary.isNew(ep("a", 0).copy(pubDateMs = 0L), emptyMap(), now))
        val f = feed("f", ep("a", 1), ep("b", 2), ep("c", 40))
        assertEquals(2, PodcastLibrary.newCount(f, emptyMap(), now))
        assertEquals(0, PodcastLibrary.newCount(null, emptyMap(), now))
    }

    @Test
    fun storedSubscriptionWins() {
        val merged = PodcastLibrary.mergeSubscription(
            PodcastSubscription("u", "Mój tytuł"),
            PodcastSubscription("u", "Feed", "Autor", "https://i")
        )
        assertEquals(PodcastSubscription("u", "Mój tytuł", "Autor", "https://i"), merged)
    }

    @Test
    fun episodeCoverAndDescriptionSurviveParseAndCache() {
        val rss = """<?xml version="1.0" encoding="UTF-8"?>
<rss version="2.0" xmlns:itunes="http://www.itunes.com/dtds/podcast-1.0.dtd">
<channel>
  <title>P</title>
  <description><![CDATA[<p>O czym <b>jest</b> podcast</p>]]></description>
  <itunes:image href="https://ex.pl/show.jpg"/>
  <item>
    <title>E1</title><guid>e1</guid>
    <pubDate>Mon, 01 Jan 2024 10:00:00 +0000</pubDate>
    <itunes:image href="https://ex.pl/e1.jpg"/>
    <enclosure url="https://ex.pl/e1.mp3" type="audio/mpeg"/>
  </item>
  <item>
    <title>E0</title><guid>e0</guid>
    <pubDate>Sun, 31 Dec 2023 10:00:00 +0000</pubDate>
    <enclosure url="https://ex.pl/e0.mp3" type="audio/mpeg"/>
  </item>
</channel>
</rss>"""
        val parsed = PodcastCodec.parseRss(rss.toByteArray(), "https://ex.pl/feed")!!
        assertEquals("O czym jest podcast", parsed.description.trim())
        assertEquals("https://ex.pl/e1.jpg", parsed.episodes[0].imageUrl)
        assertEquals("https://ex.pl/e1.jpg", parsed.episodes[0].coverFor(parsed.subscription))
        assertEquals("https://ex.pl/show.jpg", parsed.episodes[1].coverFor(parsed.subscription))
        val cached = PodcastCodec.decodeEpisodes(PodcastCodec.encodeEpisodes(parsed))!!
        assertEquals(parsed.description, cached.description)
        assertEquals(parsed.episodes.map { it.imageUrl }, cached.episodes.map { it.imageUrl })
    }
}
