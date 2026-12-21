package pl.radiodrive.app.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test
import pl.radiodrive.app.model.PlaybackSource
import java.time.LocalDate

class PodcastOrganizingTest {
    private val day = 24L * 60 * 60 * 1000
    private val now = 1_800_000_000_000L
    private fun sub(id: String) = PodcastSubscription("https://$id.pl/rss", id.uppercase())
    private fun ep(id: String, ageDays: Double, durationMs: Long = 3_600_000L) =
        PodcastEpisode(guid = id, title = id, audioUrl = "https://x.pl/$id.mp3", pubDateMs = now - (ageDays * day).toLong(), durationMs = durationMs)
    private val a = sub("a"); private val b = sub("b"); private val c = sub("c")
    private fun feeds(vararg f: Pair<PodcastSubscription, List<PodcastEpisode>>) = f.associate { (s, e) -> s.feedUrl to PodcastFeed(s, e) }
    private val since = ExtrasSettings(podcastInboxSinceMs = now - 100 * day)

    @Test
    fun groupsAreAssignedAndMerged() {
        var e = PodcastGroups.assign(since, listOf(a.feedUrl, b.feedUrl), "  Historia ")
        e = PodcastGroups.assign(e, listOf(c.feedUrl), "historia") // the same group, however typed
        assertEquals(listOf("Historia"), PodcastGroups.names(listOf(a, b, c), e))
        assertEquals(listOf(a, b, c), PodcastGroups.inGroup(listOf(a, b, c), "Historia", e))
        e = PodcastGroups.assign(e, listOf(a.feedUrl), "")
        assertEquals(listOf(b, c), PodcastGroups.inGroup(listOf(a, b, c), "Historia", e))
        assertEquals(PodcastPrefs(), e.prefsFor(a.feedUrl))
        assertSame(since, PodcastGroups.assign(since, listOf(a.feedUrl), "")) // nothing set, nothing stored
        assertTrue(PodcastGroups.names(listOf(a), e).isEmpty()) // a group without followed podcasts disappears
    }

    @Test
    fun favouritesQueueTheirNewEpisodesOnce() {
        val f = feeds(a to listOf(ep("a3", 0.1), ep("a2", 0.5), ep("a1", 9.0)), b to listOf(ep("b2", 0.2), ep("b1", 0.3)), c to listOf(ep("c1", 0.1)))
        val subs = listOf(a, b, c)
        val waiting = QueuedEpisode(c, ep("old", 20.0))
        val e = since.copy(podcastQueue = listOf(waiting))
            .withPrefs(a.feedUrl, PodcastPrefs(autoQueue = PodcastAutoQueue.AT_FRONT, autoQueueSinceMs = now - 5 * day))
            .withPrefs(b.feedUrl, PodcastPrefs(autoQueue = PodcastAutoQueue.AT_END, autoQueueSinceMs = now - 5 * day))
        val q = PodcastAutoQueue.apply(e, subs, f, emptyMap(), now)
        // newest first at the front, in order of publication at the end; a1 is older than the switch, c is not a favourite
        assertEquals(listOf("a3", "a2", "old", "b1", "b2"), q.podcastQueue.map { it.episode.guid })
        // taken off by hand: does not come back
        val removed = q.copy(podcastQueue = PodcastQueue.remove(q.podcastQueue, "https://x.pl/a3.mp3"))
        assertSame(removed, PodcastAutoQueue.apply(removed, subs, f, emptyMap(), now))
        assertSame(since, PodcastAutoQueue.apply(since, subs, f, emptyMap(), now))
    }

    @Test
    fun eachPodcastCanTidyItsNewEpisodes() {
        val f = feeds(a to listOf(ep("a1", 3.0)), b to listOf(ep("b1", 40.0)), c to listOf(ep("c1", 40.0)))
        val e = since.copy(podcastAutoHideDays = 30)
            .withPrefs(a.feedUrl, PodcastPrefs(autoHideDays = 2)).withPrefs(b.feedUrl, PodcastPrefs(autoHideDays = 0))
        assertEquals(listOf("b1"), PodcastInbox.episodes(listOf(a, b, c), f, e, emptyMap(), now).map { it.episode.guid })
    }

    @Test
    fun forYouFollowsWhatIsListenedTo() {
        val subs = listOf(a, b, c)
        val f = feeds(a to listOf(ep("a2", 1.0), ep("a1", 1.5)), b to listOf(ep("b1", 0.5), ep("bOld", 30.0), ep("bOld2", 31.0), ep("bOld3", 32.0)), c to listOf(ep("c1", 0.1)))
        val inbox = PodcastInbox.episodes(subs, f, since.copy(podcastAutoHideDays = 0), emptyMap(), now)
        val listened = mapOf(a.feedUrl to 10 * 3_600_000L, b.feedUrl to 10 * 3_600_000L)
        val even = PodcastRecommendations.affinity(subs, f, emptyMap(), listened, now)
        assertEquals(listOf("b1", "a2"), PodcastRecommendations.pick(inbox, even, now).map { it.episode.guid }) // one per podcast; c is never played
        // b's episodes keep being dropped after a few minutes
        val dropped = mapOf("https://x.pl/bOld.mp3" to 60_000L, "https://x.pl/bOld2.mp3" to 60_000L, "https://x.pl/bOld3.mp3" to 60_000L)
        val tired = PodcastRecommendations.affinity(subs, f, dropped, listened, now)
        assertEquals("a2", PodcastRecommendations.pick(inbox, tired, now).first().episode.guid)
        assertTrue(PodcastRecommendations.pick(inbox, mapOf(a.feedUrl to 1.0), now).isEmpty()) // nothing to choose between
        // what "Ostatnio odtwarzane" remembers counts from the start
        val recent = listOf(RecentPlay(RecentKind.PODCAST, "t", positionMs = 5_000L, trackUri = "u", feedUrl = a.feedUrl), RecentPlay(RecentKind.MUSIC, "m", positionMs = 9L))
        assertEquals(mapOf(a.feedUrl to 5_000L), PodcastRecommendations.listened(emptyMap(), recent))
    }

    @Test
    fun outroEndsOnlyWhenPlayingRunsIntoIt() {
        val dur = 3_600_000L; val outro = 60_000L
        assertTrue(PodcastAutomation.entersOutro(dur - 60_400, dur - 59_900, dur, outro))
        assertFalse(PodcastAutomation.entersOutro(1_000_000, dur - 30_000, dur, outro)) // jumped there on purpose
        assertFalse(PodcastAutomation.entersOutro(dur - 50_000, dur - 49_500, dur, outro)) // already inside
        assertFalse(PodcastAutomation.entersOutro(60_000, 60_500, 120_000, outro)) // a short one
        assertFalse(PodcastAutomation.entersOutro(dur - 100, dur, dur, 0))
    }

    @Test
    fun bookmarksKeepAndShareTheMoment() {
        val b = EpisodeBookmark("ytaudio://LfKEECWV0-A", YouTubeChannels.feedUrlFor("UClhEl4bMD8_escGCCTmRAYg"), "Kanał Zero", "Rozmowa", positionMs = 754_300, note = "ważne", createdAtMs = 1)
        assertEquals("ważne\nRozmowa – Kanał Zero, od 12:34\nhttps://youtu.be/LfKEECWV0-A?t=754", EpisodeBookmarks.shareText(b))
        val list = EpisodeBookmarks.add(emptyList(), b)
        assertEquals(list, EpisodeBookmarks.decode(EpisodeBookmarks.encode(list)))
        assertSame(list, EpisodeBookmarks.add(list, b.copy(note = "", positionMs = 755_000, createdAtMs = 2))) // a double tap
        assertEquals(2, EpisodeBookmarks.add(list, b.copy(positionMs = 10_000, createdAtMs = 3)).size)
        assertEquals(754_300L, b.toFeed().episodes[0].let { EpisodeBookmarks.ofEpisode(list, it.audioUrl)[0].positionMs })
        assertTrue(EpisodeBookmarks.decode("śmieci").isEmpty())
    }

    @Test
    fun podcastsHaveTheirOwnStatistics() {
        assertEquals("p", ListeningStats.sourceKey(PlaybackSource.OFFLINE, podcast = true))
        assertEquals("m", ListeningStats.sourceKey(PlaybackSource.OFFLINE))
        val today = LocalDate.of(2026, 12, 21)
        val json = ListeningStats.merge("", today, mapOf("m" to 60_000L, "p" to 120_000L))
        val d = ListeningStats.dailySeries(json, today, 1)[0]
        assertEquals(60_000L, d.musicMs); assertEquals(120_000L, d.podcastsMs); assertEquals(180_000L, d.totalMs)
        var tops = ListeningStats.recordPodcastTime("", a.feedUrl, "A", 90_000)
        tops = ListeningStats.recordPodcastTime(tops, b.feedUrl, "B", 200_000)
        tops = ListeningStats.recordPodcastTime(tops, a.feedUrl, "A", 200_000)
        assertEquals(listOf("A" to 290_000L, "B" to 200_000L), ListeningStats.podcastTimes(tops).map { it.title to it.ms })
        assertEquals("X", ListeningStats.top(ListeningStats.recordPlay(tops, "X", "", ""), "a")[0].title) // music counts live beside
    }

    @Test
    fun settingsAndQueueSurviveEncoding() {
        val p = PodcastPrefs(group = "Historia", autoQueue = 2, autoQueueSinceMs = 5L, autoHideDays = 0, skipOutroSec = 60, skipSilence = true)
        val e = ExtrasSettings(podcastLeveling = true, podcastForYou = false, podcastAutoQueued = listOf("u"), podcastSearches = listOf("y|x")).withPrefs(a.feedUrl, p)
        val back = ExtrasSettings.decode(e.encode())
        assertEquals(e, back)
        assertEquals(PodcastPrefs.AUTO_HIDE_GENERAL, ExtrasSettings.decode("""{"podPrefs":{"https://a.pl/rss":{"s":1.5}}}""").prefsFor(a.feedUrl).autoHideDays)
        // the queue keeps the episode's own cover; for videos queued earlier it is known from the id
        val yt = QueuedEpisode(a, PodcastEpisode("g", "t", "ytaudio://LfKEECWV0-A"))
        assertEquals(YouTubeArtwork.feedThumbnail("LfKEECWV0-A"), PodcastQueue.decode(PodcastQueue.encode(listOf(yt)))[0].episode.imageUrl)
        val withImage = QueuedEpisode(a, ep("a1", 1.0).copy(imageUrl = "https://a.pl/1.jpg"))
        assertEquals("https://a.pl/1.jpg", PodcastQueue.decode(PodcastQueue.encode(listOf(withImage)))[0].episode.imageUrl)
    }

    @Test
    fun searchHistoryIsShortAndUnique() {
        var h = PodcastSearchHistory.add(emptyList(), " historia ", PodcastSearchMode.PODCASTS)
        h = PodcastSearchHistory.add(h, "kanał zero", PodcastSearchMode.YOUTUBE)
        h = PodcastSearchHistory.add(h, "Historia", PodcastSearchMode.PODCASTS)
        h = PodcastSearchHistory.add(h, "historia", PodcastSearchMode.MY_EPISODES)
        assertEquals(
            listOf("historia" to PodcastSearchMode.MY_EPISODES, "Historia" to PodcastSearchMode.PODCASTS, "kanał zero" to PodcastSearchMode.YOUTUBE),
            PodcastSearchHistory.entries(h).map { it.query to it.mode }
        )
        assertEquals(h, PodcastSearchHistory.add(h, "x", PodcastSearchMode.YOUTUBE))
    }

    @Test
    fun chapterEndsOnlyWhenPlayedThrough() {
        val starts = listOf(0L, 60_000L, 120_000L)
        assertTrue(PodcastAutomation.endsChapter(starts, 59_800, 60_000))
        assertTrue(PodcastAutomation.endsChapter(starts, 119_000, 120_500))
        assertFalse(PodcastAutomation.endsChapter(starts, 60_000, 60_500)) // the new chapter has begun
        assertFalse(PodcastAutomation.endsChapter(starts, 10_000, 60_500)) // jumped to it
        assertFalse(PodcastAutomation.endsChapter(starts, 61_000, 59_000)) // went back
        assertFalse(PodcastAutomation.endsChapter(starts, -500, 500)) // the start of the episode
        assertFalse(PodcastAutomation.endsChapter(emptyList(), 59_800, 60_000))
    }

    @Test
    fun savedSilenceIsKeptPerPodcast() {
        var json = ListeningStats.recordPodcastTime("", "f", "Podcast", 90_000)
        json = ListeningStats.recordSilenceSaved(json, "f", 700)
        json = ListeningStats.recordSilenceSaved(json, "f", 800)
        json = ListeningStats.recordSilenceSaved(json, "f", 0)
        json = ListeningStats.recordPodcastTime(json, "f", "Podcast", 10_000)
        assertEquals(ListeningStats.PodcastTime("f", "Podcast", 100_000, 1_500), ListeningStats.podcastTimes(json).single())
    }
}
