package pl.radiodrive.app.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class TranscriptsTest {
    @Test
    fun vttCaptionsBecomeSentences() {
        val vtt = """
            WEBVTT

            NOTE test

            1
            00:01.000 --> 00:03.000 align:start
            <v Anna>Dzień dobry, witam
            w podcaście

            00:00:03.100 --> 00:00:05.000
            <v Anna>o książkach &amp; filmach.

            00:00:05.200 --> 00:00:07.000
            <v Jan>Cześć!
        """.trimIndent()
        assertEquals(
            listOf(
                TranscriptLine(1_000, "Dzień dobry, witam w podcaście o książkach & filmach.", "Anna"),
                TranscriptLine(5_200, "Cześć!", "Jan")
            ),
            Transcripts.parse(vtt)
        )
    }

    @Test
    fun srtWithWindowsLineEndsAndALongPause() {
        val srt = "1\r\n00:00:01,500 --> 00:00:02,000\r\nRaz\r\n\r\n2\r\n01:00:00,000 --> 01:00:01,000\r\n<i>Dwa</i>\r\n"
        assertEquals(listOf(TranscriptLine(1_500, "Raz"), TranscriptLine(3_600_000, "Dwa")), Transcripts.parse(srt))
    }

    @Test
    fun jsonWithSingleWords() {
        val json = """{"version":"1.0.0","segments":[
            {"speaker":"A","startTime":0.5,"endTime":0.9,"body":"Ala"},
            {"speaker":"A","startTime":1.0,"endTime":1.2,"body":"ma"},
            {"speaker":"A","startTime":1.2,"endTime":1.4,"body":"kota"},
            {"speaker":"A","startTime":1.4,"endTime":1.4,"body":"."},
            {"startTime":"x","body":"zepsute"}]}"""
        assertEquals(listOf(TranscriptLine(500, "Ala ma kota.", "A")), Transcripts.parse(json))
        assertTrue(Transcripts.parse("{nie json").isEmpty())
    }

    @Test
    fun plainTextAndHtmlHaveNoTimes() {
        val html = Transcripts.parse("<html><head><title>x</title></head><body><p>Pierwszy <b>akapit</b></p><p>Drugi</p></body></html>")
        assertEquals(listOf("Pierwszy akapit", "Drugi"), html.map { it.text })
        assertEquals(-1, Transcripts.lineAt(html, 5_000))
        assertEquals(2, Transcripts.parse("Jeden\n\nDwa").size)
    }

    @Test
    fun lineFollowsPlaying() {
        val lines = listOf(TranscriptLine(1_000, "a"), TranscriptLine(5_000, "b"))
        assertEquals(listOf(-1, 0, 0, 1), listOf(0L, 1_000L, 4_999L, 9_000L).map { Transcripts.lineAt(lines, it) })
        assertEquals(listOf(1), Transcripts.find(lines, "B"))
    }

    @Test
    fun feedOffersTheFormatWithTimes() {
        val rss = """<rss xmlns:podcast="https://podcastindex.org/namespace/1.0"><channel><title>P</title><item><title>E</title>
            <enclosure url="https://x/e.mp3" type="audio/mpeg"/>
            <podcast:transcript url="https://x/e.html" type="text/html"/>
            <podcast:transcript url="https://x/e.srt" type="application/x-subrip"/>
            <podcast:transcript url="https://x/e.vtt" type="text/vtt; charset=utf-8"/>
            <podcast:transcript url="ftp://x/e.json" type="application/json"/></item></channel></rss>"""
        val feed = PodcastCodec.parseRss(rss.toByteArray(), "https://x/feed")!!
        assertEquals("https://x/e.vtt", feed.episodes.single().transcriptUrl)
        assertEquals(feed.episodes, PodcastCodec.decodeEpisodes(PodcastCodec.encodeEpisodes(feed))!!.episodes)
        val queued = PodcastQueue.decode(PodcastQueue.encode(listOf(QueuedEpisode(feed.subscription, feed.episodes.single()))))
        assertEquals("https://x/e.vtt", queued.single().episode.transcriptUrl)
    }

    @Test
    fun savedFormKeepsEverythingAndCanBeSearched() {
        val lines = listOf(TranscriptLine(0, "Mówimy o Łodzi", "Ola"), TranscriptLine(9_000, "i o pociągach\tdo Gdańska"))
        val raw = Transcripts.encode(lines)
        assertEquals(listOf(lines[0], lines[1].copy(text = "i o pociągach do Gdańska")), Transcripts.decode(raw))
        assertEquals(0L, Transcripts.findSaved(raw, listOf("lodzi"))?.startMs)
        assertEquals(9_000L, Transcripts.findSaved(raw, listOf("gdanska", "pociagach"))?.startMs)
        // both words, but in different sentences: where the longer one is
        assertEquals(9_000L, Transcripts.findSaved(raw, listOf("lodzi", "pociagach"))?.startMs)
        assertNull(Transcripts.findSaved(raw, listOf("lodzi", "rower")))
    }

    @Test
    fun myEpisodesAreFoundByWhatWasSaid() {
        val feed = PodcastFeed(
            PodcastSubscription("https://x/feed", "P"),
            listOf(PodcastEpisode("1", "Pierwszy", "https://x/1.mp3", pubDateMs = 1), PodcastEpisode("2", "Drugi", "https://x/2.mp3", pubDateMs = 2), PodcastEpisode("3", "Trzeci", "https://x/3.mp3"))
        )
        val texts = mapOf(
            "https://x/1.mp3" to Transcripts.encode(listOf(TranscriptLine(7_000, "Gościem jest Jacek Dukaj."))),
            "https://x/2.mp3" to Transcripts.encode(listOf(TranscriptLine(-1, "Nowa książka Dukaja")))
        )
        fun find(q: String, except: Set<String> = emptySet()) = EpisodeSearch.searchTranscripts(q, listOf(feed), except) { texts[it.audioUrl] }
        assertEquals(listOf("2" to -1L), find("Dukaja").map { it.episode.guid to it.saidAtMs })
        assertEquals(listOf("2" to -1L, "1" to 7_000L), find("dukaj").map { it.episode.guid to it.saidAtMs })
        assertEquals("„Gościem jest Jacek Dukaj.”", find("dukaj", setOf("https://x/2.mp3")).single().snippet)
        assertEquals(1, find("Dukaje", setOf("https://x/2.mp3")).size)
        assertTrue(find("rower").isEmpty())
    }
}
