package pl.radiodrive.app.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.ZoneId

class YouTubeUpcomingTest {
    private val hour = 60L * 60 * 1000
    private val day = 24 * hour
    private val now = 1_797_850_000_000L // 2026-12-21, morning UTC
    private val warsaw = ZoneId.of("Europe/Warsaw")
    private val channel = "https://www.youtube.com/feeds/videos.xml?channel_id=UC4uWtFsAryV2p_UDvu0rraA"

    private fun entry(id: String, views: Int, published: String) = """
 <entry>
  <id>yt:video:$id</id><yt:videoId>$id</yt:videoId>
  <title>Odcinek $id</title>
  <link rel="alternate" href="https://www.youtube.com/watch?v=$id"/>
  <published>$published</published>
  <media:group><media:title>Odcinek $id</media:title>
   <media:thumbnail url="https://i1.ytimg.com/vi/$id/hqdefault.jpg" width="480" height="360"/>
   <media:community><media:statistics views="$views"/></media:community>
  </media:group>
 </entry>"""

    @Test
    fun noViewsMarksAPossibleAnnouncement() {
        val xml = """<?xml version="1.0"?><feed xmlns:yt="http://www.youtube.com/xml/schemas/2015" xmlns:media="http://search.yahoo.com/mrss/" xmlns="http://www.w3.org/2005/Atom">
 <title>Rymanowski Live</title>${entry("Dukaj000001", 0, "2026-12-19T10:00:00+00:00")}${entry("Paraf000001", 51234, "2026-12-18T10:00:00+00:00")}
</feed>"""
        val feed = PodcastCodec.parseRss(xml.toByteArray(), channel)!!
        val byId = feed.episodes.associateBy { it.guid.substringAfterLast(':') }
        assertEquals(PodcastEpisode.UPCOMING_UNKNOWN, byId.getValue("Dukaj000001").scheduledMs)
        assertEquals(0L, byId.getValue("Paraf000001").scheduledMs)
    }

    @Test
    fun startTimeFromTheVideoPage() {
        val slate = """{"playabilityStatus":{"status":"LIVE_STREAM_OFFLINE","liveStreamability":{"liveStreamabilityRenderer":{"offlineSlate":{"liveStreamOfflineSlateRenderer":{"scheduledStartTime":"1797879600"}}}}},"videoDetails":{"isUpcoming":true}}"""
        assertEquals(1_797_879_600_000L, YouTubeChannels.parseUpcomingStart(slate))
        val micro = """"isUpcoming":true ... "liveBroadcastDetails":{"isLiveNow":false,"startTimestamp":"2026-12-21T19:00:00+01:00"}"""
        assertEquals(java.time.OffsetDateTime.parse("2026-12-21T19:00:00+01:00").toInstant().toEpochMilli(), YouTubeChannels.parseUpcomingStart(micro))
        assertEquals(PodcastEpisode.UPCOMING_UNKNOWN, YouTubeChannels.parseUpcomingStart(""""isUpcoming":true"""))
        assertEquals(0L, YouTubeChannels.parseUpcomingStart(""""isLiveContent":true,"isLiveNow":true"""))
    }

    private fun ep(id: String, pub: Long, sched: Long = 0L) =
        PodcastEpisode(id, id, YouTubeChannels.audioUrlFor(id), pubDateMs = pub, scheduledMs = sched)

    @Test
    fun startTimesAreLookedUpRememberedAndBecomeTheAirDate() {
        val start = now + 10 * hour
        val announced = PodcastFeed(PodcastSubscription(channel, "R"), listOf(ep("Dukaj000001", now - 2 * day, PodcastEpisode.UPCOMING_UNKNOWN)))
        val lookups = mutableListOf<String>()
        val first = PodcastFeeds.resolveUpcoming(announced, null, now) { lookups += it; start }
        assertEquals(start, first.episodes.single().scheduledMs)
        assertTrue(first.episodes.single().isUpcoming(now))
        // far ahead: reused without asking YouTube again
        PodcastFeeds.resolveUpcoming(announced, first, now) { lookups += it; start }
        assertEquals(1, lookups.size)
        // after the stream (views now counted): the air time becomes its date, so it is new then
        val aired = PodcastFeed(announced.subscription, listOf(ep("Dukaj000001", now - 2 * day)))
        val later = start + 3 * hour
        val after = PodcastFeeds.resolveUpcoming(aired, first, later) { error("no lookup needed") }
        assertEquals(start, after.episodes.single().pubDateMs)
        assertFalse(after.episodes.single().isUpcoming(later))
        // YouTube not answering keeps "Wkrótce" without a time
        val unknown = PodcastFeeds.resolveUpcoming(announced, null, now) { null }
        assertEquals(PodcastEpisode.UPCOMING_UNKNOWN, unknown.episodes.single().scheduledMs)
        // an ordinary new video with no views yet
        val ordinary = PodcastFeeds.resolveUpcoming(announced, null, now) { 0L }
        assertEquals(0L, ordinary.episodes.single().scheduledMs)
    }

    @Test
    fun announcementsAreNotNewNorNews() {
        val sub = PodcastSubscription(channel, "R")
        val feed = PodcastFeed(sub, listOf(ep("soon", now - day, now + 5 * hour), ep("aired", now - 2 * hour), ep("unknown", now - hour, PodcastEpisode.UPCOMING_UNKNOWN)))
        val extras = ExtrasSettings(podcastSubscribedAt = mapOf(channel to now - 7 * day))
        assertEquals(listOf("aired"), PodcastInbox.episodes(listOf(sub), mapOf(channel to feed), extras, emptyMap(), now).map { it.episode.guid })
        // soonest first, unknown time last
        assertEquals(listOf("soon", "unknown"), PodcastInbox.upcoming(listOf(sub), mapOf(channel to feed), now).map { it.episode.guid })
        assertEquals(listOf("aired"), PodcastAutomation.newEpisodes(feed.episodes, now - 3 * day).map { it.guid })
        assertEquals(now - 2 * hour, PodcastAutomation.newestPubDate(feed.episodes, 0L, now))
    }

    @Test
    fun labelsAndCache() {
        val tonight = java.time.ZonedDateTime.of(2026, 12, 21, 19, 0, 0, 0, warsaw).toInstant().toEpochMilli()
        val tomorrow = tonight + day - 30 * 60 * 1000
        assertEquals("Wkrótce · dziś 19:00", PodcastCodec.upcomingLabel(tonight, now, warsaw))
        assertEquals("Wkrótce · jutro 18:30", PodcastCodec.upcomingLabel(tomorrow, now, warsaw))
        assertTrue(PodcastCodec.upcomingLabel(tonight + 3 * day, now, warsaw).startsWith("Wkrótce · 24 gru"))
        assertEquals("Wkrótce", PodcastCodec.upcomingLabel(PodcastEpisode.UPCOMING_UNKNOWN, now, warsaw))
        val feed = PodcastFeed(PodcastSubscription(channel, "R"), listOf(ep("Dukaj000001", now, tonight)))
        assertEquals(tonight, PodcastCodec.decodeEpisodes(PodcastCodec.encodeEpisodes(feed))!!.episodes.single().scheduledMs)
    }
}
