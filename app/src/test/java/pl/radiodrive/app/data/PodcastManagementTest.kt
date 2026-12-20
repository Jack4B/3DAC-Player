package pl.radiodrive.app.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class PodcastManagementTest {
    private val day = 24L * 60 * 60 * 1000
    private val now = 1_800_000_000_000L
    private val channel = "https://www.youtube.com/feeds/videos.xml?channel_id=UClhEl4bMD8_escGCCTmRAYg"

    private fun ep(id: String, title: String = id, ageDays: Long = 1) =
        PodcastEpisode(guid = id, title = title, audioUrl = "https://ex.pl/$id.mp3", pubDateMs = now - ageDays * day)

    @Test
    fun youTubeKindsPickTheChannelsLists() {
        val v = "https://www.youtube.com/feeds/videos.xml?playlist_id=UULFlhEl4bMD8_escGCCTmRAYg"
        val l = "https://www.youtube.com/feeds/videos.xml?playlist_id=UULVlhEl4bMD8_escGCCTmRAYg"
        val sh = "https://www.youtube.com/feeds/videos.xml?playlist_id=UUSHlhEl4bMD8_escGCCTmRAYg"
        // default: full videos and past live streams (Kanał Zero's shows), no Shorts
        assertEquals(listOf(v, l), PodcastFeeds.fetchUrlsFor(channel, PodcastPrefs()))
        assertEquals(listOf(l), PodcastFeeds.fetchUrlsFor(channel, PodcastPrefs(ytVideos = false)))
        assertEquals(listOf(sh), PodcastFeeds.fetchUrlsFor(channel, PodcastPrefs(ytVideos = false, ytLive = false, ytShorts = true)))
        // everything: the plain channel feed
        assertEquals(listOf(channel), PodcastFeeds.fetchUrlsFor(channel, PodcastPrefs(ytShorts = true)))
        assertEquals(listOf("https://ex.pl/rss"), PodcastFeeds.fetchUrlsFor("https://ex.pl/rss", PodcastPrefs()))
    }

    @Test
    fun listsMergeNewestFirstWithoutDuplicates() {
        val sub = PodcastSubscription(channel, "Kanał Zero", "YouTube", "https://avatar")
        val videos = PodcastFeed(PodcastSubscription("x", "Videos"), listOf(ep("v1", ageDays = 1), ep("v2", ageDays = 5)))
        val live = PodcastFeed(PodcastSubscription("y", "Live"), listOf(ep("l1", ageDays = 2), ep("v1", ageDays = 1)))
        val merged = PodcastFeeds.merge(sub, listOf(videos, live))
        assertEquals(listOf("v1", "l1", "v2"), merged.episodes.map { it.guid })
        assertEquals("https://avatar", merged.subscription.imageUrl)
    }

    @Test
    fun shortsAreMarkedAndFiltered() {
        val bytes = javaClass.getResourceAsStream("/youtube/channel_feed.xml")!!.readBytes()
        // the fixture's second entry is a Short
        val feed = PodcastCodec.parseRss(bytes, channel)!!
        val shorts = feed.episodes.filter { it.guid.startsWith(YouTubeChannels.SHORT_GUID_PREFIX) }
        assertEquals(1, shorts.size)
        assertEquals(1, PodcastFeeds.applyFilters(feed, PodcastPrefs()).episodes.size)
        assertEquals(2, PodcastFeeds.applyFilters(feed, PodcastPrefs(ytShorts = true)).episodes.size)
        // no avatar in a YouTube feed: the newest video's picture stands in
        assertTrue(feed.subscription.imageUrl.contains("ytimg.com"))
    }

    @Test
    fun titleFiltersIgnoreCaseAndAccents() {
        val feed = PodcastFeed(
            PodcastSubscription("https://ex.pl/rss", "P"),
            listOf(ep("a", "DWÓCH TYPÓW #12"), ep("b", "Pierwszy gwizdek – zwiastun"), ep("c", "Inny program"))
        )
        val only = PodcastFeeds.applyFilters(feed, PodcastPrefs(include = "dwoch typow, gwizdek"))
        assertEquals(listOf("a", "b"), only.episodes.map { it.guid })
        val both = PodcastFeeds.applyFilters(feed, PodcastPrefs(include = "dwoch typow, gwizdek", exclude = "Zwiastun"))
        assertEquals(listOf("a"), both.episodes.map { it.guid })
        assertEquals(3, PodcastFeeds.applyFilters(feed, PodcastPrefs()).episodes.size)
    }

    @Test
    fun prefsSurviveEncoding() {
        val prefs = PodcastPrefs(1.25f, 30, notify = false, ytVideos = false, ytLive = true, ytShorts = true, include = "a, b", exclude = "c")
        val back = ExtrasSettings.decode(ExtrasSettings(podcastPrefs = mapOf("u" to prefs), podcastSort = PodcastLibrary.SORT_NEW).encode())
        assertEquals(prefs, back.prefsFor("u"))
        assertEquals(PodcastLibrary.SORT_NEW, back.podcastSort)
        // old stored prefs (speed and intro only) read with the new defaults
        assertEquals(PodcastPrefs(), ExtrasSettings.decode("""{"podPrefs":{"u":{"s":1.0,"i":0}}}""").prefsFor("u"))
        // 3.3.0 stored "no Shorts" only: switched off there means Shorts on now
        assertEquals(true, ExtrasSettings.decode("""{"podPrefs":{"u":{"s":1.0,"i":0,"ns":false}}}""").prefsFor("u").ytShorts)
        assertEquals(false, ExtrasSettings.decode("""{"podPrefs":{"u":{"s":1.0,"i":0,"ns":true}}}""").prefsFor("u").ytShorts)
    }

    @Test
    fun sortingMovingAndHealth() {
        val a = PodcastSubscription("https://a", "Żurnalista")
        val b = PodcastSubscription("https://b", "Alfa")
        val c = PodcastSubscription("https://c", "Mówi")
        val feeds = mapOf(
            "https://a" to PodcastFeed(a, listOf(ep("a1", ageDays = 200))),
            "https://b" to PodcastFeed(b, listOf(ep("b1", ageDays = 3), ep("b2", ageDays = 4))),
            "https://c" to PodcastFeed(c, listOf(ep("c1", ageDays = 1)))
        )
        val subs = listOf(a, b, c)
        assertEquals(listOf("Alfa", "Mówi", "Żurnalista"), PodcastLibrary.sorted(subs, PodcastLibrary.SORT_TITLE, feeds, emptyMap(), now).map { it.title })
        assertEquals(listOf("https://c", "https://b", "https://a"), PodcastLibrary.sorted(subs, PodcastLibrary.SORT_LATEST, feeds, emptyMap(), now).map { it.feedUrl })
        assertEquals(listOf("https://b", "https://c", "https://a"), PodcastLibrary.sorted(subs, PodcastLibrary.SORT_NEW, feeds, emptyMap(), now).map { it.feedUrl })
        assertEquals(subs, PodcastLibrary.sorted(subs, PodcastLibrary.SORT_CUSTOM, feeds, emptyMap(), now))
        assertEquals(listOf(b, a, c), PodcastLibrary.move(subs, "https://b", -1))
        assertEquals(subs, PodcastLibrary.move(subs, "https://a", -1))
        assertTrue(PodcastLibrary.isInactive(feeds["https://a"], now))
        assertFalse(PodcastLibrary.isInactive(feeds["https://b"], now))
        assertFalse(PodcastLibrary.isInactive(null, now))
    }

    @Test
    fun opmlRoundTripAndForeignFiles() {
        val subs = listOf(
            PodcastSubscription("https://ex.pl/rss?a=1&b=2", "Tytuł \"z\" & znaki", "", "https://ex.pl/i.jpg"),
            PodcastSubscription(channel, "Kanał Zero", "YouTube")
        )
        val back = Opml.parse(Opml.export(subs).toByteArray())
        assertEquals(subs.map { it.feedUrl }, back.map { it.feedUrl })
        assertEquals("Tytuł \"z\" & znaki", back[0].title)
        assertEquals("https://ex.pl/i.jpg", back[0].imageUrl)
        val antennaPod = """<?xml version="1.0"?><opml version="1.0"><body>
            <outline text="Folder"><outline text="Pod A" type="rss" xmlUrl="https://a.pl/feed"/></outline>
            <outline text="no url"/><outline text="Pod A again" xmlUrl="https://a.pl/feed"/>
            <outline text="bad" xmlUrl="javascript:alert(1)"/></body></opml>"""
        assertEquals(listOf("Pod A"), Opml.parse(antennaPod.toByteArray()).map { it.title })
        assertTrue(Opml.parse("""<!DOCTYPE x [<!ENTITY e "x">]><opml/>""".toByteArray()).isEmpty())
    }

    @Test
    fun takeoutSubscriptionsAnyLanguage() {
        val en = "Channel Id,Channel Url,Channel Title\n" +
            "UClhEl4bMD8_escGCCTmRAYg,http://www.youtube.com/channel/UClhEl4bMD8_escGCCTmRAYg,Kanał Zero\n" +
            "UCSVbZqJ6HjLbOK2jvP-wWNw,http://www.youtube.com/channel/UCSVbZqJ6HjLbOK2jvP-wWNw,\"Inny, kanał\"\n"
        val rows = YouTubeSubscriptionsImport.parseCsv(en)
        assertEquals(listOf("Kanał Zero", "Inny, kanał"), rows.map { it.title })
        assertEquals(channel, rows[0].feedUrl)
        val pl = "Identyfikator kanału,Adres URL kanału,Tytuł kanału\nUClhEl4bMD8_escGCCTmRAYg,http://www.youtube.com/channel/UClhEl4bMD8_escGCCTmRAYg,Kanał Zero\n"
        assertEquals(1, YouTubeSubscriptionsImport.parseCsv(pl).size)
    }

    @Test
    fun playlistLinksBecomeFeeds() {
        assertEquals(
            "https://www.youtube.com/feeds/videos.xml?playlist_id=PLvLrA9jH7wQgeK3frVnhfoEM9xP3oWfqD",
            YouTubeChannels.playlistFeedFromLink("https://www.youtube.com/playlist?list=PLvLrA9jH7wQgeK3frVnhfoEM9xP3oWfqD")
        )
        assertTrue(YouTubeChannels.isYouTubeFeed("https://www.youtube.com/feeds/videos.xml?playlist_id=PLx"))
        assertEquals("UClhEl4bMD8_escGCCTmRAYg", YouTubeChannels.channelIdOfFeed(channel))
    }

    @Test
    fun singleVideosAreToldApartFromEpisodes() {
        val sub = PodcastSubscription(channel, "Kanał Zero")
        val episode = PodcastCodec.toTrack(sub, ep("a"))
        val video = PodcastCodec.toTrack(
            PodcastSubscription(YouTubeChannels.watchUrl("dQw4w9WgXcQ"), "Rick Astley"),
            PodcastEpisode("dQw4w9WgXcQ", "Rick Astley - Never Gonna Give You Up (Official Video)", YouTubeChannels.audioUrlFor("dQw4w9WgXcQ"))
        )
        assertTrue(PodcastCodec.isPodcastTrack(episode))
        assertFalse(PodcastCodec.isSingleYouTubeVideo(episode))
        assertTrue(PodcastCodec.isSingleYouTubeVideo(video))
        assertEquals(channel, PodcastCodec.feedUrlOf(episode))
    }
}
