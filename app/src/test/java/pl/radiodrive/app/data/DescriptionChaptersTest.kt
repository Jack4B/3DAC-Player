package pl.radiodrive.app.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class DescriptionChaptersTest {
    @Test
    fun realYouTubeDescriptions() {
        val plain = DescriptionChapters.parse("Partner odcinka…\n\n00:00 Intro\n02:35 10 szybkich pytań do Głodka\n05:21 Czy Głodek to prawdziwe nazwisko?\n1:02:03 Koniec")
        assertEquals(listOf(0L, 155_000L, 321_000L, 3_723_000L), plain.map { it.startMs })
        assertEquals("10 szybkich pytań do Głodka", plain[1].title)

        val dashes = DescriptionChapters.parse("00:00 - Wstęp: 27 lat\n02:11 - Czy flipper to przedsiębiorca?\n06:20 - 800 000 zł frycowego")
        assertEquals("Wstęp: 27 lat", dashes[0].title)
        assertEquals("800 000 zł frycowego", dashes[2].title)

        // a broadcast time in the text is not a chapter
        val withAdvert = DescriptionChapters.parse("🎧 Nowe Kryminatorium w każdy poniedziałek o 17:00 na YouTube!\n0:00 – wstęp\n1:09 – wywiad na pokładzie\n7:58 – brak kontaktu z Kim")
        assertEquals(3, withAdvert.size)
        assertEquals("wstęp", withAdvert[0].title)
    }

    @Test
    fun podcastFeedsWithHtmlAndOneLine() {
        val html = DescriptionChapters.parse("<p>Rozmowa.</p><p>00:00 Wstęp</p><p>05:10 A &amp; B</p><ul><li>12:30 | Pytania</li></ul>")
        assertEquals(listOf("Wstęp", "A & B", "Pytania"), html.map { it.title })
        val oneLine = DescriptionChapters.parse("W odcinku: (00:00) Intro (02:11) Temat pierwszy (1:00:05) Podsumowanie")
        assertEquals(listOf("Intro", "Temat pierwszy", "Podsumowanie"), oneLine.map { it.title })
        val ranges = DescriptionChapters.parse("00:00 - 02:10 Wstęp\n02:10 - 09:00 Rozmowa\n09:00 - 12:00 Koniec")
        assertEquals(listOf("Wstęp", "Rozmowa", "Koniec"), ranges.map { it.title })
    }

    @Test
    fun otherTimesAreNotChapters() {
        assertTrue(DescriptionChapters.parse("18:00 kolacja\n19:00 koncert\n20:30 powrót").isEmpty()) // a timetable
        assertTrue(DescriptionChapters.parse("00:00 start\n10:00 środek").isEmpty()) // too few
        assertTrue(DescriptionChapters.parse("00:10 a\n09:00 b\n00:20 c\n08:00 d\n00:30 e").isEmpty()) // no order
        assertTrue(DescriptionChapters.parse("").isEmpty())
        // beyond the end of the episode
        assertEquals(3, DescriptionChapters.parse("00:00 a\n01:00 b\n02:00 c\n59:00 d", durationMs = 600_000).size)
    }

    @Test
    fun feedsCarryThemAndTheCacheKeepsThem() {
        val rss = """<?xml version="1.0"?><rss version="2.0" xmlns:content="http://purl.org/rss/1.0/modules/content/"><channel><title>P</title><item><title>O</title>
            <enclosure url="https://a.pl/1.mp3" type="audio/mpeg"/><description>Krótko</description>
            <content:encoded><![CDATA[<p>00:00 Wstęp</p><p>03:00 Temat</p><p>09:00 Koniec</p>]]></content:encoded></item></channel></rss>"""
        val feed = PodcastCodec.parseRss(rss.toByteArray(), "https://a.pl/rss")!!
        assertEquals(listOf("Wstęp", "Temat", "Koniec"), feed.episodes[0].chapters.map { it.title })
        assertEquals(feed.episodes[0].chapters, PodcastCodec.decodeEpisodes(PodcastCodec.encodeEpisodes(feed))!!.episodes[0].chapters)
    }

    @Test
    fun descriptionFromTheVideoPage() {
        val html = "x\"videoDetails\":{\"lengthSeconds\":\"900\",\"shortDescription\":\"Cytat \\\"ważny\\\" \\\\ koniec\\n00:00 Wstęp\\n01:00 \\u0026 dalej\\n02:00 C\",\"isCrawlable\":true}"
        val d = YouTubeChannels.parseDescription(html)!!
        assertTrue(d.startsWith("Cytat \"ważny\" \\ koniec\n"))
        assertEquals("& dalej", DescriptionChapters.parse(d)[1].title)
        assertNull(YouTubeChannels.parseDescription("<html>captcha</html>"))
        assertNull(YouTubeChannels.parseDescription("\"shortDescription\":\"ucięte w poło"))
    }

    @Test
    fun videoPictures() {
        val feed = "https://i4.ytimg.com/vi/LfKEECWV0-A/hqdefault.jpg"
        assertTrue(YouTubeArtwork.isLetterboxed(feed))
        assertEquals("https://i.ytimg.com/vi/LfKEECWV0-A/hq720.jpg", YouTubeArtwork.wide(feed))
        // already 16:9, or a channel's round picture
        assertFalse(YouTubeArtwork.isLetterboxed("https://i.ytimg.com/vi/LfKEECWV0-A/mqdefault.jpg"))
        assertFalse(YouTubeArtwork.isLetterboxed("https://i.ytimg.com/vi/LfKEECWV0-A/hq720.jpg?sqp=x"))
        assertFalse(YouTubeArtwork.isVideoThumbnail("https://yt3.ggpht.com/abc=s176"))
        assertEquals("https://a.pl/c.jpg", YouTubeArtwork.wide("https://a.pl/c.jpg"))
    }
}
