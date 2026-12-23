package pl.radiodrive.app.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class PodcastSyncTest {
    private val pod = PodcastSubscription("https://a.pl/rss", "A")
    private fun q(id: String) = QueuedEpisode(pod, PodcastEpisode(id, id, url(id)))
    private fun url(id: String) = "https://a.pl/$id.mp3"
    private fun ids(e: ExtrasSettings) = e.podcastQueue.map { it.episode.guid }

    /** Two phones, each changing its settings through [PodcastSync.stamp] like the app does, and a shared file. */
    private class Phone(var extras: ExtrasSettings = ExtrasSettings(), var marks: List<EpisodeBookmark> = emptyList()) {
        fun edit(now: Long, change: (ExtrasSettings) -> ExtrasSettings) { extras = PodcastSync.stamp(extras, change(extras), now) }
        fun delete(id: Long) {
            marks = EpisodeBookmarks.remove(marks, id)
            extras = extras.copy(podcastBookmarksDeleted = extras.podcastBookmarksDeleted + id)
        }
        fun sync(file: PodcastSyncState, finished: Set<String> = emptySet()): PodcastSyncState {
            val m = PodcastSync.merge(PodcastSync.stateOf(extras, marks), file, finished)
            extras = PodcastSync.applyTo(extras, m)
            marks = m.bookmarks
            // through the file and back
            return PodcastSync.decode(PodcastSync.encode(m)).also { assertEquals(m, it) }
        }
    }

    @Test
    fun theLaterChangeOfAPodcastWins() {
        val a = Phone(); val b = Phone()
        a.edit(100) { PodcastGroups.assign(it, listOf(pod.feedUrl), "Historia") }
        b.sync(a.sync(PodcastSyncState()))
        assertEquals("Historia", b.extras.prefsFor(pod.feedUrl).group)
        b.edit(200) { it.withPrefs(pod.feedUrl, it.prefsFor(pod.feedUrl).copy(speed = 1.5f)) }
        a.edit(150) { it.withPrefs(pod.feedUrl, it.prefsFor(pod.feedUrl).copy(speed = 2f)) }
        val file = b.sync(PodcastSyncState())
        a.sync(file)
        assertEquals(1.5f, a.extras.prefsFor(pod.feedUrl).speed)
        // back to the defaults travels too
        a.edit(300) { it.withPrefs(pod.feedUrl, PodcastPrefs()) }
        b.sync(a.sync(file))
        assertEquals("", b.extras.prefsFor(pod.feedUrl).group)
        assertEquals(1f, b.extras.prefsFor(pod.feedUrl).speed)
    }

    @Test
    fun unfollowingOnOnePhoneKeepsTheOthersSettings() {
        val a = Phone(); val b = Phone()
        a.edit(100) { PodcastGroups.assign(it, listOf(pod.feedUrl), "Historia") }
        val file = b.sync(a.sync(PodcastSyncState()))
        a.edit(200) { it.copy(podcastPrefs = it.podcastPrefs - pod.feedUrl) }
        b.sync(a.sync(file))
        assertEquals("Historia", b.extras.prefsFor(pod.feedUrl).group)
    }

    @Test
    fun theListKeepsAdditionsAndRemovalsOfBothPhones() {
        val a = Phone(); val b = Phone()
        a.edit(100) { it.copy(podcastQueue = listOf(q("1"), q("2"), q("3"))) }
        var file = b.sync(a.sync(PodcastSyncState()))
        assertEquals(listOf("1", "2", "3"), ids(b.extras))
        // offline: A adds 4; later B takes 1 off and moves 3 up
        a.edit(200) { it.copy(podcastQueue = PodcastQueue.add(it.podcastQueue, q("4"))) }
        b.edit(300) { it.copy(podcastQueue = PodcastQueue.remove(it.podcastQueue, url("1"))) }
        b.edit(310) { it.copy(podcastQueue = PodcastQueue.place(it.podcastQueue, url("3"), url("2"))) }
        file = b.sync(a.sync(file))
        a.sync(file)
        assertEquals(listOf("3", "2", "4"), ids(a.extras)) // B's order, A's addition, 1 gone
        assertEquals(ids(a.extras), ids(b.extras))
        // put back later: it stays
        b.edit(400) { it.copy(podcastQueue = PodcastQueue.add(it.podcastQueue, q("1"))) }
        a.sync(b.sync(file))
        assertTrue("1" in ids(a.extras))
        // heard to the end on either phone: off both lists
        a.sync(b.sync(file), finished = setOf(url("2")))
        assertFalse("2" in ids(a.extras))
    }

    @Test
    fun aFavouritesEpisodeRemovedOnceStaysOffOnBothPhones() {
        val now = 1_800_000_000_000L
        val fav = ExtrasSettings(podcastInboxSinceMs = 1L).withPrefs(pod.feedUrl, PodcastPrefs(autoQueue = PodcastAutoQueue.AT_END, autoQueueSinceMs = 1L))
        val feeds = mapOf(pod.feedUrl to PodcastFeed(pod, listOf(PodcastEpisode("1", "1", url("1"), pubDateMs = now - 1000))))
        val a = Phone(fav); val b = Phone(fav)
        a.edit(now) { PodcastAutoQueue.apply(it, listOf(pod), feeds, emptyMap(), now) }
        a.edit(now + 10) { it.copy(podcastQueue = emptyList()) }
        // the other phone queues it by itself only afterwards
        b.edit(now + 500) { PodcastAutoQueue.apply(it, listOf(pod), feeds, emptyMap(), now) }
        assertEquals(listOf("1"), ids(b.extras))
        b.sync(a.sync(PodcastSyncState()))
        assertTrue(ids(b.extras).isEmpty())
    }

    @Test
    fun bookmarksAreAddedAndDeletedEverywhere() {
        fun mark(id: Long) = EpisodeBookmark(url("1"), pod.feedUrl, "A", "1", positionMs = id * 1000, createdAtMs = id)
        val a = Phone(marks = listOf(mark(1), mark(2))); val b = Phone(marks = listOf(mark(3)))
        val file = b.sync(a.sync(PodcastSyncState()))
        a.sync(file)
        assertEquals(listOf(3L, 2L, 1L), a.marks.map { it.createdAtMs })
        a.delete(2)
        b.sync(a.sync(file))
        assertEquals(listOf(3L, 1L), b.marks.map { it.createdAtMs })
    }

    @Test
    fun theWholeFileAndOlderOnes() {
        val state = PodcastSyncState(prefs = mapOf(pod.feedUrl to PodcastPrefs(group = "AI", changedAtMs = 5)), queue = listOf(q("1").copy(addedAtMs = 3)), queueAtMs = 4)
        val r = ProgressSync.merge(SyncSnapshot(), SyncSnapshot(podcastState = state), 1L, "T")
        assertEquals("Pobrano z innych urządzeń — ustawienia podcastów: 1, „Do posłuchania”: 1.", ProgressSync.summary(r.changes))
        assertEquals(state, ProgressSync.decode(ProgressSync.encode(r.merged)).podcastState)
        // a file written before 3.8.2 changes nothing here
        val old = ProgressSync.decode("""{"app":"3DAC Player","v":1}""")
        assertNull(ProgressSync.merge(SyncSnapshot(podcastState = state), old, 1L, "T").changes.podcastState)
    }
}
