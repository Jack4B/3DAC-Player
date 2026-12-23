package pl.radiodrive.app.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class AutoListsTest {
    private val day = 24L * 60 * 60 * 1000
    private val now = 100 * day
    private val a = PodcastSubscription("https://a.pl/rss", "A")
    private val b = PodcastSubscription("https://b.pl/rss", "B")
    private fun ep(id: String, daysAgo: Int, minutes: Int, startsAt: Long = 0L) =
        PodcastEpisode(id, id, url(id), pubDateMs = now - daysAgo * day, durationMs = minutes * 60_000L, scheduledMs = startsAt)
    private fun url(id: String) = "https://x.pl/$id.mp3"
    private val feeds = mapOf(
        a.feedUrl to PodcastFeed(a, listOf(ep("a1", 1, 60), ep("a2", 10, 30), ep("a3", 50, 0), ep("soon", 0, 0, startsAt = now + day))),
        b.feedUrl to PodcastFeed(b, listOf(ep("b1", 3, 20), ep("b2", 40, 40)))
    )
    private val extras = PodcastGroups.assign(ExtrasSettings(), listOf(b.feedUrl), "Historia")
    private fun ids(rule: EpisodeRule, progress: Map<String, Long> = emptyMap(), subs: List<PodcastSubscription> = listOf(a, b)) =
        AutoLists.build(rule, subs, feeds, extras, progress, now).map { it.episode.guid }

    @Test
    fun aRuleChoosesByPodcastLengthAndAge() {
        assertEquals(listOf("a1", "b1", "a2", "b2", "a3"), ids(EpisodeRule())) // the premiere is not there yet
        assertEquals(listOf("b1", "b2"), ids(EpisodeRule(group = "Historia")))
        assertEquals(listOf("a1", "a2", "a3"), ids(EpisodeRule(feeds = listOf(a.feedUrl))))
        // of unknown length: cannot be promised to fit
        assertEquals(listOf("b1", "a2", "b2"), ids(EpisodeRule(maxMinutes = 40)))
        assertEquals(1, AutoLists.ofUnknownLength(EpisodeRule(maxMinutes = 40), listOf(a, b), feeds, extras, emptyMap(), now))
        assertEquals(0, AutoLists.ofUnknownLength(EpisodeRule(), listOf(a, b), feeds, extras, emptyMap(), now))
        assertEquals(listOf("a1", "b1"), ids(EpisodeRule(days = 7)))
        // unfollowed podcasts do not turn "these" into "all"
        assertEquals(emptyList<String>(), ids(EpisodeRule(feeds = listOf(a.feedUrl)), subs = listOf(b)))
    }

    @Test
    fun theOrderIsTheChosenOne() {
        assertEquals(listOf("a3", "b2", "a2", "b1", "a1"), ids(EpisodeRule(order = EpisodeRule.Order.OLDEST)))
        assertEquals(listOf("b1", "a2", "b2", "a1", "a3"), ids(EpisodeRule(order = EpisodeRule.Order.SHORTEST)))
    }

    @Test
    fun finishedAndHiddenEpisodesLeave() {
        val progress = mapOf(url("a1") to PodcastCodec.FINISHED, url("b1") to 5_000L)
        assertEquals(listOf("b1", "a2", "b2", "a3"), ids(EpisodeRule(), progress))
        assertEquals(listOf("b1", "b2", "a3"), ids(AutoLists.hide(EpisodeRule(), url("a2")), progress))
    }

    @Test
    fun aListIsMadeChangedAndSaved() {
        val rule = EpisodeRule("", listOf(a.feedUrl), 40, 30, EpisodeRule.Order.SHORTEST)
        var lists = EpisodeLists.setRule(emptyList(), null, " Krótkie ", rule, 5L)
        val id = lists.single().id
        assertEquals("Krótkie", lists.single().name)
        lists = EpisodeLists.hide(lists, id, url("a2"))
        assertEquals(listOf(url("a2")), lists.single().rule?.hidden)
        // its episodes are worked out, never saved
        val filled = AutoLists.fill(lists, listOf(a, b), feeds, extras, emptyMap(), now)
        assertTrue(EpisodeLists.toPlay(filled.single(), emptyMap(), null, now).first.isEmpty()) // a2 was the only one
        val all = AutoLists.fill(EpisodeLists.setRule(lists, id, "Wszystko", EpisodeRule(), 9L), listOf(a, b), feeds, extras, emptyMap(), now)
        assertEquals(5, all.single().episodes.size)
        assertEquals(all.map { it.copy(episodes = emptyList()) }, EpisodeLists.decode(EpisodeLists.encode(all)))
        assertEquals(lists, EpisodeLists.decode(EpisodeLists.encode(lists)))
        // a list filled by hand stays as it was
        val byHand = listOf(EpisodeList(1L, "X", listOf(QueuedEpisode(a, ep("a1", 1, 60)))))
        assertEquals(byHand, AutoLists.fill(byHand, listOf(a), feeds, extras, emptyMap(), now))
        assertNull(EpisodeLists.decode(EpisodeLists.encode(byHand)).single().rule)
        // adding by hand under the same name makes a list of its own
        assertEquals(2, EpisodeLists.create(lists, "Krótkie", byHand.single().episodes, 9L).size)
    }

    @Test
    fun aChangedRuleIsNewerForOtherDevices() {
        val before = EpisodeLists.setRule(emptyList(), null, "X", EpisodeRule(), 5L)
        val after = EpisodeLists.setRule(before, before.single().id, "X", EpisodeRule(maxMinutes = 20), 9L)
        val old = ExtrasSettings(podcastLists = before)
        assertEquals(77L, EpisodeLists.stamp(old, old.copy(podcastLists = after), 77L).podcastLists.single().changedAtMs)
        assertEquals(old, EpisodeLists.stamp(old, old, 77L))
    }

    @Test
    fun theRuleIsToldInWords() {
        val subs = listOf(a, b)
        assertEquals("wszystkie podcasty · od najnowszych", AutoLists.describe(EpisodeRule(), subs))
        assertEquals("grupa Historia · do 40 min · z 30 dni · od najkrótszych", AutoLists.describe(EpisodeRule("Historia", maxMinutes = 40, days = 30, order = EpisodeRule.Order.SHORTEST), subs))
        assertEquals("A i B · od najnowszych", AutoLists.describe(EpisodeRule(feeds = listOf(a.feedUrl, b.feedUrl)), subs))
    }
}
