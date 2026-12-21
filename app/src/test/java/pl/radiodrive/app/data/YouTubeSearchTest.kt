package pl.radiodrive.app.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class YouTubeSearchTest {
    // the shape of www.youtube.com/results: ytInitialData with channel and video renderers deep inside
    private val html = """<html><script>var ytInitialData = {"contents":{"twoColumnSearchResultsRenderer":{"primaryContents":
      {"sectionListRenderer":{"contents":[{"itemSectionRenderer":{"contents":[
        {"channelRenderer":{"channelId":"UCQ9EabQx3Uf1E3NmY-y6rvg","title":{"simpleText":"Kanał Zero"},
          "thumbnail":{"thumbnails":[{"url":"//yt3.ggpht.com/a=s88"},{"url":"//yt3.ggpht.com/a=s176"}]},
          "subscriberCountText":{"simpleText":"@KanalZeroPL"},"videoCountText":{"simpleText":"1,9 mln subskrybentów"}}},
        {"videoRenderer":{"videoId":"LfKEECWV0-A","title":{"runs":[{"text":"Rozmowa "},{"text":"o gospodarce"}]},
          "ownerText":{"runs":[{"text":"Kanał Zero","navigationEndpoint":{"browseEndpoint":{"browseId":"UCQ9EabQx3Uf1E3NmY-y6rvg"}}}]},
          "thumbnail":{"thumbnails":[{"url":"https://i.ytimg.com/vi/LfKEECWV0-A/hq720.jpg"}]},
          "lengthText":{"simpleText":"1:24:40"},"publishedTimeText":{"simpleText":"3 dni temu"}}},
        {"videoRenderer":{"videoId":"4U3CTleepCw","title":{"runs":[{"text":"Przekaz dnia"}]},
          "ownerText":{"runs":[{"text":"Kanał Zero"}]},"upcomingEventData":{"startTime":"1766314800"}}},
        {"shelfRenderer":{"content":{"verticalListRenderer":{"items":[
          {"videoRenderer":{"videoId":"LfKEECWV0-A","title":{"runs":[{"text":"duplikat"}]}}}]}}}}
      ]}}]}}}}};</script></html>"""

    @Test
    fun resultsPageGivesChannelsAndVideos() {
        val r = YouTubeSearch.parseResultsPage(html)
        assertEquals("strona", r.source)
        assertEquals(1, r.channels.size)
        val ch = r.channels[0]
        assertEquals("Kanał Zero", ch.title)
        assertEquals("1,9 mln subskrybentów", ch.detail) // the audience, not the @handle
        assertEquals("https://yt3.ggpht.com/a=s176", ch.thumbnailUrl)
        assertEquals(YouTubeChannels.feedUrlFor("UCQ9EabQx3Uf1E3NmY-y6rvg"), ch.toSubscription().feedUrl)

        assertEquals(listOf("LfKEECWV0-A", "4U3CTleepCw"), r.videos.map { it.videoId }) // duplicate dropped
        val v = r.videos[0]
        assertEquals("Rozmowa o gospodarce", v.title)
        assertEquals(5_080L, v.durationSec)
        assertEquals("3 dni temu", v.published)
        assertEquals("UCQ9EabQx3Uf1E3NmY-y6rvg", v.channelId)
        assertTrue(r.videos[1].upcoming)
        assertEquals(1_766_314_800_000L, r.videos[1].toFeed().episodes[0].scheduledMs) // "Wkrótce · dziś 12:00"
    }

    @Test
    fun aVideoBecomesAnEpisodeOfItsChannel() {
        val v = YouTubeVideoHit("LfKEECWV0-A", "Rozmowa", "UCQ9EabQx3Uf1E3NmY-y6rvg", "Kanał Zero", durationSec = 5_080)
        val feed = v.toFeed()
        assertEquals(YouTubeChannels.feedUrlFor("UCQ9EabQx3Uf1E3NmY-y6rvg"), feed.subscription.feedUrl) // that channel's speed etc.
        assertEquals("ytaudio://LfKEECWV0-A", feed.episodes[0].audioUrl)
        assertEquals(5_080_000L, feed.episodes[0].durationMs)
        // an announced one cannot be played yet
        assertTrue(v.copy(upcoming = true).toFeed().episodes[0].isUpcoming(System.currentTimeMillis()))
    }

    @Test
    fun durationsAndAudience() {
        assertEquals(5_080L, YouTubeSearch.parseIsoDuration("PT1H24M40S"))
        assertEquals(45L, YouTubeSearch.parseIsoDuration("PT45S"))
        assertEquals(0L, YouTubeSearch.parseIsoDuration("P0D")) // live
        assertEquals(-1L, YouTubeSearch.parseClock(""))
        assertEquals(754L, YouTubeSearch.parseClock("12:34"))
        assertEquals("1,9 mln subskrybentów", YouTubeSearch.formatSubscribers(1_900_000))
        assertEquals("2 mln subskrybentów", YouTubeSearch.formatSubscribers(2_000_000))
        assertEquals("830 tys. subskrybentów", YouTubeSearch.formatSubscribers(830_500))
        assertTrue(YouTubeSearch.parseResultsPage("<html>captcha</html>").isEmpty)
    }

    @Test
    fun settingsSurviveEncoding() {
        val e = ExtrasSettings(podcastContinueQueue = false, youtubeApiKey = "AIza-test")
        val back = ExtrasSettings.decode(e.encode())
        assertEquals(false, back.podcastContinueQueue)
        assertEquals("AIza-test", back.youtubeApiKey)
        assertEquals(true, ExtrasSettings.decode("{}").podcastContinueQueue)
    }
}
