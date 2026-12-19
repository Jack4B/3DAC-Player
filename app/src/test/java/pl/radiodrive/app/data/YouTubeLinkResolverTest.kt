package pl.radiodrive.app.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class YouTubeLinkResolverTest {

    @Test
    fun detectsAndExtractsVideoIdsAcrossAllYouTubeUrlFormats() {
        val urls = listOf(
            "https://www.youtube.com/watch?v=dQw4w9WgXcQ&t=42s",
            "https://youtu.be/dQw4w9WgXcQ?si=abc123",
            "https://m.youtube.com/watch?v=dQw4w9WgXcQ",
            "https://music.youtube.com/watch?v=dQw4w9WgXcQ",
            "https://www.youtube.com/shorts/dQw4w9WgXcQ",
            "https://www.youtube.com/live/dQw4w9WgXcQ?feature=share",
            "https://www.youtube.com/embed/dQw4w9WgXcQ"
        )
        for (url in urls) {
            assertTrue("Should recognise YouTube URL: $url", YouTubeLinkResolver.isYouTubeUrl(url))
            assertEquals("dQw4w9WgXcQ", YouTubeLinkResolver.extractVideoId(url))
            assertEquals("https://www.youtube.com/watch?v=dQw4w9WgXcQ", YouTubeLinkResolver.canonicalVideoUrl(url))
        }

        assertTrue(YouTubeLinkResolver.isYouTubeUrl("https://www.youtube.com/@NaukowyBelkot"))
        assertNull(YouTubeLinkResolver.extractVideoId("https://www.youtube.com/@NaukowyBelkot"))
        assertFalse(YouTubeLinkResolver.isYouTubeUrl("https://feeds.simplecast.com/abc123"))
        assertFalse(YouTubeLinkResolver.isYouTubeUrl("notyoutube.com/watch?v=dQw4w9WgXcQ"))
    }

    @Test
    fun extractsFirstUrlFromAndroidShareText() {
        val shared = "Raport o stanie świata — odcinek 250 https://youtu.be/AbCdEf12345?si=test!"
        assertEquals("https://youtu.be/AbCdEf12345?si=test", YouTubeLinkResolver.extractFirstUrl(shared))
        assertTrue(YouTubeLinkResolver.isYouTubeUrl(shared))
        assertEquals("AbCdEf12345", YouTubeLinkResolver.extractVideoId(shared))
    }

    @Test
    fun parsesOEmbedJsonAndBuildsSmartPodcastSearchQueries() {
        val json = """
            {
              "title": "Dlaczego wszechświat przyspiesza? [4K] | Naukowy Bełkot #215",
              "author_name": "Uwaga! Naukowy Bełkot",
              "author_url": "https://www.youtube.com/@NaukowyBelkot",
              "thumbnail_url": "https://i.ytimg.com/vi/dQw4w9WgXcQ/hqdefault.jpg"
            }
        """.trimIndent()
        val meta = YouTubeLinkResolver.parseOEmbedJson(json, "https://www.youtube.com/watch?v=dQw4w9WgXcQ", "dQw4w9WgXcQ")
        assertNotNull(meta)
        assertEquals("Uwaga! Naukowy Bełkot", meta!!.authorName)
        assertEquals("Dlaczego wszechświat przyspiesza? [4K] | Naukowy Bełkot #215", meta.title)

        val queries = YouTubeLinkResolver.buildPodcastSearchQueries(meta)
        assertEquals("Uwaga! Naukowy Bełkot", queries.first())
        assertTrue(queries.any { it.contains("wszechświat przyspiesza", ignoreCase = true) })
    }

    @Test
    fun fallsBackToChannelHandleWhenOEmbedNotAvailable() {
        val meta = YouTubeLinkResolver.fallbackMetaFromChannelUrl("https://www.youtube.com/@Raport_o_stanie_swiata", null)
        assertNotNull(meta)
        assertEquals("Raport o stanie swiata", meta!!.authorName)
    }

    @Test
    fun matchesVideoTitleToCorrespondingPodcastEpisode() {
        val episodes = listOf(
            PodcastEpisode("1", "Odcinek 214: Czarne dziury i grawitacja", "https://example.com/1.mp3"),
            PodcastEpisode("2", "Dlaczego wszechświat przyspiesza i czym jest ciemna energia", "https://example.com/2.mp3"),
            PodcastEpisode("3", "Odcinek 216: Jak działają szczepionki mRNA", "https://example.com/3.mp3")
        )
        assertEquals(
            1,
            YouTubeLinkResolver.findMatchingEpisodeIndex(
                episodes,
                "Dlaczego wszechświat przyspiesza? [4K] | Naukowy Bełkot"
            )
        )
        assertEquals(
            -1,
            YouTubeLinkResolver.findMatchingEpisodeIndex(episodes, "Zupełnie inny temat kulinarny")
        )
    }

    @Test
    fun podcastCodecAlsoParsesAtomAudioFeeds() {
        val atom = """
            <?xml version="1.0" encoding="utf-8"?>
            <feed xmlns="http://www.w3.org/2005/Atom">
              <title>Atom Audio Show</title>
              <author><name>Jan Kowalski</name></author>
              <entry>
                <id>ep-1</id>
                <title>Pierwszy odcinek Atom</title>
                <published>2026-12-01T10:00:00Z</published>
                <link rel="enclosure" type="audio/mpeg" href="https://cdn.example.com/ep1.mp3" />
                <summary>Opis odcinka</summary>
              </entry>
            </feed>
        """.trimIndent()
        val parsed = PodcastCodec.parseRss(atom.toByteArray(), "https://cdn.example.com/feed.atom")
        assertNotNull(parsed)
        assertEquals("Atom Audio Show", parsed!!.subscription.title)
        assertEquals("Jan Kowalski", parsed.subscription.author)
        assertEquals(1, parsed.episodes.size)
        assertEquals("https://cdn.example.com/ep1.mp3", parsed.episodes.first().audioUrl)
    }
}
