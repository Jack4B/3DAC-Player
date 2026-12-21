package pl.radiodrive.app.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** "Słuchaj dalej", going back after a break and searching in own episodes. */
class ListenNextTest {
    private val minute = 60_000L
    private val hour = 60 * minute
    private val day = 24 * hour
    private val now = 1_800_000_000_000L

    private fun sub(id: String, title: String = id.uppercase()) = PodcastSubscription("https://$id.pl/rss", title)
    private fun url(id: String) = "https://x.pl/$id.mp3"
    private fun ep(id: String, ageDays: Double, title: String = id, description: String = "", chapters: List<PodcastChapter> = emptyList()) =
        PodcastEpisode(
            guid = id, title = title, audioUrl = url(id), pubDateMs = now - (ageDays * day).toLong(), durationMs = hour,
            description = description, chapters = chapters
        )
    private fun played(sub: PodcastSubscription, id: String, agoMs: Long, positionMs: Long = 20 * minute) = RecentPlay(
        RecentKind.PODCAST, title = id, subtitle = sub.title, positionMs = positionMs, durationMs = hour, playedAtMs = now - agoMs,
        trackUri = url(id), feedUrl = sub.feedUrl
    )

    private val a = sub("a"); private val b = sub("b"); private val c = sub("c")
    private val feeds = listOf(
        PodcastFeed(a, listOf(ep("a2", 1.0), ep("a1", 3.0))),
        PodcastFeed(b, listOf(ep("b2", 0.5), ep("b1", 2.0))),
        PodcastFeed(c, listOf(ep("c2", 0.1), ep("c1", 0.2)))
    ).associateBy { it.subscription.feedUrl }
    private val subs = listOf(a, b, c)
    private val extras = ExtrasSettings(podcastInboxSinceMs = now - 100 * day)

    private fun ids(l: List<QueuedEpisode>) = l.map { it.episode.guid }

    @Test
    fun unfinishedThenFavouritesThenTheListThenOtherNew() {
        val e = extras.copy(podcastQueue = listOf(QueuedEpisode(c, ep("waiting", 30.0)), QueuedEpisode(b, ep("b1", 2.0))))
            .withPrefs(b.feedUrl, PodcastPrefs(autoQueue = PodcastAutoQueue.AT_END, autoQueueSinceMs = now))
        val recent = listOf(played(a, "a1", hour), played(a, "done", 2 * hour))
        val progress = mapOf(url("a1") to 20 * minute, url("done") to PodcastCodec.FINISHED)
        val next = ListenNext.build(subs, feeds, e, progress, recent, now)
        // of the podcasts that are not favourites only the newest episode
        assertEquals(listOf("a1", "b2", "b1", "waiting", "c2", "a2"), ids(next))
        assertEquals(40 * minute, ListenNext.remainingMs(next.take(1), progress))
        assertEquals(100 * minute, ListenNext.remainingMs(next.take(2), progress))
    }

    @Test
    fun afterRestartTheLastEpisodeWaits() {
        fun q(id: String) = QueuedEpisode(a, ep(id, 1.0))
        val next = listOf(q("a1"), q("a2"), q("a3"))
        val old = played(a, "old", 40 * day)
        fun after(id: String, progress: Map<String, Long> = emptyMap()) = ids(ListenNext.afterRestart(url(id), next, listOf(old), progress))
        assertEquals(listOf("a2", "a1", "a3"), after("a2"))
        // finished: on with the rest
        assertEquals(listOf("a1", "a2", "a3"), after("a2", mapOf(url("a2") to PodcastCodec.FINISHED)))
        // too old for "Słuchaj dalej", but it was the last thing played
        val fromHistory = ListenNext.afterRestart(url("old"), next, listOf(old), emptyMap())
        assertEquals(listOf(url("old"), url("a1"), url("a2"), url("a3")), fromHistory.map { it.audioUrl })
        assertEquals(listOf("a1", "a2", "a3"), after("unknown"))
    }

    @Test
    fun givenUpEpisodesDoNotComeBack() {
        val recent = listOf(played(a, "a1", 15 * day)) + (1..5).map { played(sub("z"), "z$it", it * hour) }
        val progress = recent.associate { it.trackUri to it.positionMs }
        val next = ListenNext.build(emptyList(), emptyMap(), extras, progress, recent, now)
        // also of podcasts not followed: from the history alone, the three last ones
        assertEquals(listOf("z1", "z2", "z3"), next.map { it.episode.title })
        assertEquals("Z", next.first().subscription.title)
        assertTrue(ListenNext.build(emptyList(), emptyMap(), extras, emptyMap(), emptyList(), now).isEmpty())
    }

    @Test
    fun announcedEpisodesAreLeftOut() {
        val soon = ep("soon", 0.0).copy(scheduledMs = now + hour)
        val next = ListenNext.build(emptyList(), emptyMap(), extras.copy(podcastQueue = listOf(QueuedEpisode(a, soon), QueuedEpisode(a, ep("ok", 1.0)))), emptyMap(), emptyList(), now)
        assertEquals(listOf("ok"), ids(next))
    }

    @Test
    fun countsInPolish() {
        assertEquals(
            listOf("1 odcinek", "2 odcinki", "5 odcinków", "12 odcinków", "22 odcinki"),
            listOf(1, 2, 5, 12, 22).map(ListenNext::countLabel)
        )
    }

    @Test
    fun theLongerTheBreakTheFurtherBack() {
        assertEquals(listOf(5_000L, 15_000L, 30_000L, 60_000L), listOf(minute, 2 * hour, 2 * day, 30 * day).map { PodcastResume.rewindMs(it) })
        fun start(stored: Long, ago: Long?, intro: Int = 0) = PodcastResume.startMs(stored, ago?.let { now - it }, now, intro, hour)
        assertEquals(20 * minute - 60_000L, start(20 * minute, 10 * day))
        assertEquals(20 * minute - 15_000L, start(20 * minute, null))
        assertEquals(0L, start(10_000L, 10 * day))
        assertEquals(0L, start(PodcastCodec.FINISHED, 10 * day))
        assertEquals(45_000L, start(50_000L, 10 * day, intro = 45)) // not back into the intro it skips
        // the clock was set back: as if played just now
        assertEquals(20 * minute - 5_000L, start(20 * minute, -hour))
    }

    @Test
    fun aShortPauseGoesOnFromTheSameWord() {
        assertEquals(0L, PodcastResume.rewindAfterPauseMs(9 * minute, youTube = false))
        assertEquals(5_000L, PodcastResume.rewindAfterPauseMs(11 * minute, youTube = false))
        assertEquals(0L, PodcastResume.rewindAfterPauseMs(11 * minute, youTube = true))
        assertEquals(15_000L, PodcastResume.rewindAfterPauseMs(2 * hour, youTube = true))
        assertEquals("Dłuższa przerwa – cofnięto o minutę dla przypomnienia.", PodcastResume.message(PodcastResume.rewindMs(8 * day)))
    }

    // ---------- search ----------

    private val zero = PodcastFeed(
        sub("zero", "Kanał Zero"),
        listOf(
            ep("z1", 1.0, "Jacek Dukaj o przyszłości", "Rozmowa o książkach."),
            ep("z2", 2.0, "Poranek", "Gość: Dukaj. ".repeat(1) + "W programie także przegląd prasy.", listOf(PodcastChapter(0, "Wstęp"), PodcastChapter(90_000, "Sztuczna inteligencja w szkole"))),
            ep("z3", 0.5, "Wieczór", "Długi wstęp o wszystkim i o niczym, który ciągnie się przez dwa zdania. Potem Łódź i żużel w jednym zdaniu, a na koniec jeszcze wiele innych słów, których już na ekranie zwyczajnie nie widać, bo opis jest na to za długi.")
        )
    )
    private fun find(q: String, vararg f: PodcastFeed) = EpisodeSearch.search(q, f.toList())

    @Test
    fun titlesComeBeforeChaptersAndDescriptions() {
        val other = PodcastFeed(sub("ai"), listOf(ep("i1", 5.0, "Dukaj"), ep("i2", 0.1, "Nic")))
        assertEquals(listOf("z1", "i1", "z2"), find("dukaj", zero, other).map { it.episode.guid })
        val chapter = find("inteligencja szkole", zero).single()
        assertEquals("z2", chapter.episode.guid)
        assertEquals(90_000L, chapter.chapter?.startMs)
        assertNull(find("dukaj", zero).first().chapter)
    }

    @Test
    fun podcastNameHelpsButIsNotEnough() {
        assertEquals(listOf("z1", "z2"), find("kanał zero dukaj", zero).map { it.episode.guid })
        assertTrue(find("kanał zero", zero).isEmpty())
        assertTrue(find("x", zero).isEmpty())
        assertTrue(find("dukaj kosmos", zero).isEmpty())
    }

    @Test
    fun otherEndingsAndAccentsAreFound() {
        assertEquals(listOf("z1", "z2"), find("Dukaja", zero).map { it.episode.guid })
        assertEquals("z2", find("o sztucznej inteligencji", zero).single().episode.guid)
        val hit = find("zuzel lodz", zero).single()
        assertEquals("z3", hit.episode.guid)
        assertTrue(hit.snippet, hit.snippet.startsWith("…") && hit.snippet.endsWith("…") && hit.snippet.contains("Łódź i żużel"))
    }
}
