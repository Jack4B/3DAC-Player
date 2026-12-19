package pl.radiodrive.app.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class PodcastCodecTest {
    private val rss = """<?xml version="1.0" encoding="UTF-8"?>
<rss version="2.0" xmlns:itunes="http://www.itunes.com/dtds/podcast-1.0.dtd">
<channel>
  <title>Mój Podcast</title>
  <itunes:author>Autor</itunes:author>
  <itunes:image href="https://ex.pl/cover.jpg"/>
  <item>
    <title>Odcinek 1</title>
    <guid>ep1</guid>
    <pubDate>Mon, 01 Jan 2024 10:00:00 +0000</pubDate>
    <itunes:duration>1:02:03</itunes:duration>
    <enclosure url="https://ex.pl/1.mp3" type="audio/mpeg" length="1"/>
    <description><![CDATA[<p>Opis &amp; więcej</p>]]></description>
  </item>
  <item>
    <title>Odcinek 2</title>
    <pubDate>Tue, 02 Jan 2024 10:00:00 +0000</pubDate>
    <itunes:duration>125</itunes:duration>
    <enclosure url="https://ex.pl/2.mp3" type="audio/mpeg"/>
  </item>
  <item><title>Wideo</title><enclosure url="https://ex.pl/v.mp4" type="video/mp4"/></item>
  <item><title>Bez pliku</title></item>
</channel>
</rss>"""

    @Test
    fun parsesFeedNewestFirst() {
        val feed = PodcastCodec.parseRss(rss.toByteArray(), "https://ex.pl/feed")!!
        assertEquals("Mój Podcast", feed.subscription.title)
        assertEquals("Autor", feed.subscription.author)
        assertEquals("https://ex.pl/cover.jpg", feed.subscription.imageUrl)
        assertEquals(listOf("Odcinek 2", "Odcinek 1"), feed.episodes.map { it.title })
        assertEquals(3_723_000L, feed.episodes[1].durationMs)
        assertEquals("https://ex.pl/2.mp3", feed.episodes[0].guid) // no guid -> audio url
        assertTrue(feed.episodes[1].description.startsWith("Opis & więcej"))
    }

    @Test
    fun rejectsDoctypeAndGarbage() {
        val evil = """<?xml version="1.0"?><!DOCTYPE r [<!ENTITY x SYSTEM "file:///etc/passwd">]><rss><channel><title>&x;</title></channel></rss>"""
        assertNull(PodcastCodec.parseRss(evil.toByteArray(), "https://ex.pl/f"))
        assertNull(PodcastCodec.parseRss("nope".toByteArray(), "https://ex.pl/f"))
    }

    @Test
    fun durationsAndStorage() {
        assertEquals(125_000L, PodcastCodec.parseDuration("2:05"))
        assertEquals(0L, PodcastCodec.parseDuration("abc"))
        val subs = listOf(PodcastSubscription("https://ex.pl/f", "T", "A", "https://ex.pl/i.jpg"))
        assertEquals(subs, PodcastCodec.decodeSubs(PodcastCodec.encodeSubs(subs)))
        val progress = mapOf("https://ex.pl/1.mp3" to 1234L, "https://ex.pl/2.mp3" to PodcastCodec.FINISHED)
        assertEquals(progress, PodcastCodec.decodeProgress(PodcastCodec.encodeProgress(progress)))
    }

    @Test
    fun itunesSearch() {
        val json = """{"results":[{"collectionName":"A","artistName":"B","feedUrl":"https://f.pl/rss","artworkUrl600":"https://i"},{"collectionName":"no feed"}]}"""
        assertEquals(listOf(PodcastSubscription("https://f.pl/rss", "A", "B", "https://i")), PodcastCodec.parseItunesSearch(json))
    }
}
