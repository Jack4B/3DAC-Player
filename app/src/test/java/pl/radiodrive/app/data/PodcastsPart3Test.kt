package pl.radiodrive.app.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class PodcastsPart3Test {
    private val rss = """<?xml version="1.0" encoding="UTF-8"?>
<rss version="2.0" xmlns:itunes="http://www.itunes.com/dtds/podcast-1.0.dtd"
     xmlns:podcast="https://podcastindex.org/namespace/1.0" xmlns:psc="http://podlove.org/simple-chapters">
<channel>
  <title>Rozdziały</title>
  <item>
    <title>Z plikiem rozdziałów</title>
    <pubDate>Tue, 02 Jan 2024 10:00:00 +0000</pubDate>
    <enclosure url="https://ex.pl/2.mp3" type="audio/mpeg"/>
    <podcast:chapters url="https://ex.pl/2.json" type="application/json+chapters"/>
  </item>
  <item>
    <title>Z rozdziałami w kanale</title>
    <pubDate>Mon, 01 Jan 2024 10:00:00 +0000</pubDate>
    <enclosure url="https://ex.pl/1.mp3" type="audio/mpeg"/>
    <psc:chapters version="1.2">
      <psc:chapter start="00:00:00.000" title="Wstęp"/>
      <psc:chapter start="00:12:30.500" title="Gość"/>
      <psc:chapter start="1:02:03" title=""/>
      <psc:chapter start="zła" title="Pominięty"/>
    </psc:chapters>
  </item>
</channel>
</rss>"""

    @Test
    fun parsesBothChapterKinds() {
        val feed = PodcastCodec.parseRss(rss.toByteArray(), "https://ex.pl/feed")!!
        val withUrl = feed.episodes.first { it.audioUrl.endsWith("2.mp3") }
        assertEquals("https://ex.pl/2.json", withUrl.chaptersUrl)
        assertTrue(withUrl.hasChapters)
        val inline = feed.episodes.first { it.audioUrl.endsWith("1.mp3") }
        assertEquals(listOf(0L, 750_500L, 3_723_000L), inline.chapters.map { it.startMs })
        assertEquals("Rozdział 3", inline.chapters[2].title)

        // Survives the on-disk episode cache.
        val back = PodcastCodec.decodeEpisodes(PodcastCodec.encodeEpisodes(feed))!!
        assertEquals(withUrl.chaptersUrl, back.episodes.first { it.audioUrl == withUrl.audioUrl }.chaptersUrl)
        assertEquals(inline.chapters, back.episodes.first { it.audioUrl == inline.audioUrl }.chapters)
    }

    @Test
    fun parsesChaptersJsonAndFindsCurrentChapter() {
        val json = """{"version":"1.2.0","chapters":[
            {"startTime":95.5,"title":"Drugi"},
            {"startTime":0,"title":"Pierwszy"},
            {"startTime":200,"title":"Ukryty","toc":false},
            {"title":"Bez czasu"},
            {"startTime":300,"title":"Trzeci"}]}"""
        val ch = PodcastCodec.parseChaptersJson(json)
        assertEquals(listOf("Pierwszy", "Drugi", "Trzeci"), ch.map { it.title })
        assertEquals(95_500L, ch[1].startMs)
        assertEquals(-1, PodcastCodec.chapterAt(listOf(PodcastChapter(5_000, "a")), 1_000))
        assertEquals(1, PodcastCodec.chapterAt(ch, 120_000))
        assertEquals(2, PodcastCodec.chapterAt(ch, 9_000_000))
        assertTrue(PodcastCodec.parseChaptersJson("nie json").isEmpty())
        assertEquals(null, PodcastCodec.parseNormalPlayTime("1:2:3:4"))
        assertEquals(62_250L, PodcastCodec.parseNormalPlayTime("01:02.25"))
    }

    @Test
    fun readsTopChartAndKeepsItsOrder() {
        val top = javaClass.getResource("/podcasts/top.json")!!.readText()
        val ids = PodcastCodec.parseTopChartIds(top)
        assertEquals(listOf("1453823757", "1581712659", "360084272"), ids)
        val lookup = """{"resultCount":2,"results":[
            {"collectionId":360084272,"collectionName":"Trzeci","artistName":"C","feedUrl":"https://c.pl/rss"},
            {"collectionId":1453823757,"collectionName":"Pierwszy","artistName":"A","feedUrl":"https://a.pl/rss","artworkUrl600":"https://a.pl/a.jpg"},
            {"collectionId":5,"collectionName":"Bez kanału"}]}"""
        val ordered = PodcastCodec.orderByIds(PodcastCodec.parseItunesLookup(lookup), ids)
        assertEquals(listOf("Pierwszy", "Trzeci"), ordered.map { it.title })
        assertEquals("https://a.pl/a.jpg", ordered[0].imageUrl)
        assertTrue(PodcastDirectory.categories.first().genreId == null)
    }

    private fun q(n: Int) = QueuedEpisode(
        PodcastSubscription("https://ex.pl/feed", "Pod", "Autor", "https://ex.pl/c.jpg"),
        PodcastEpisode("g$n", "Odcinek $n", "https://ex.pl/$n.mp3", pubDateMs = n * 1000L, durationMs = 60_000L,
            chapters = if (n == 1) listOf(PodcastChapter(0, "Start")) else emptyList())
    )

    @Test
    fun queueKeepsOrderAndDropsFinished() {
        var queue = PodcastQueue.add(emptyList(), q(1))
        queue = PodcastQueue.add(queue, q(2))
        queue = PodcastQueue.add(queue, q(1)) // already there
        queue = PodcastQueue.add(queue, q(3))
        assertEquals(listOf(1, 2, 3).map { "https://ex.pl/$it.mp3" }, queue.map { it.audioUrl })
        queue = PodcastQueue.place(queue, "https://ex.pl/3.mp3", "https://ex.pl/2.mp3")
        assertEquals("https://ex.pl/3.mp3", queue[1].audioUrl)
        assertEquals(queue, PodcastQueue.place(queue, "https://ex.pl/1.mp3", "https://ex.pl/3.mp3")) // already there
        assertEquals(listOf(3, 2, 1).map { "https://ex.pl/$it.mp3" }, PodcastQueue.place(queue, "https://ex.pl/1.mp3", null).map { it.audioUrl })
        queue = PodcastQueue.toggle(queue, q(2))
        assertFalse(PodcastQueue.contains(queue, "https://ex.pl/2.mp3"))
        val left = PodcastQueue.withoutFinished(queue, mapOf("https://ex.pl/1.mp3" to PodcastCodec.FINISHED, "https://ex.pl/3.mp3" to 5_000L))
        assertEquals(listOf("https://ex.pl/3.mp3"), left.map { it.audioUrl })

        val extras = ExtrasSettings(podcastQueue = queue, syncUri = "content://x/y", syncAuto = false, lastSyncMs = 7, lastSyncResult = "ok")
        val back = ExtrasSettings.decode(extras.encode())
        assertEquals(queue, back.podcastQueue)
        assertEquals("content://x/y", back.syncUri)
        assertFalse(back.syncAuto)
        assertEquals(7L, back.lastSyncMs)
    }

    private fun book(id: String, title: String, chapter: Int, pos: Long, last: Long, done: Boolean = false) =
        SyncBook(id, title, "Autor", chapter, pos, 1.0f, done, last)

    @Test
    fun syncFollowsTheLastDeviceAndMergesEverythingElse() {
        val local = SyncSnapshot(
            podcastProgress = mapOf("a" to 10_000L, "b" to PodcastCodec.FINISHED, "c" to 50_000L),
            books = listOf(book("L1", "Wiedźmin", 3, 1_000, last = 100_000), book("L2", "Lalka", 1, 5_000, last = 900_000)),
            favoriteStations = setOf("357"),
            podcasts = listOf(PodcastSubscription("https://a.pl/rss", "A"))
        )
        val remote = SyncSnapshot(
            podcastProgress = mapOf("a" to 40_000L, "b" to 2_000L, "c" to PodcastCodec.FINISHED, "d" to 7_000L),
            books = listOf(
                book("R1", "Wiedzmin", 5, 2_000, last = 500_000), // same book, other id, played later there
                book("L2", "Lalka", 0, 0, last = 100_000), // older than here: ignored
                book("R3", "Solaris", 2, 3_000, last = 50_000) // not in this library: kept in the file
            ),
            favoriteStations = setOf("nowy"),
            podcasts = listOf(PodcastSubscription("https://a.pl/rss", "A"), PodcastSubscription("https://b.pl/rss", "B"))
        )
        val r = ProgressSync.merge(local, remote, nowMs = 1_000_000, device = "Pixel")
        assertEquals(mapOf("a" to 40_000L, "c" to PodcastCodec.FINISHED, "d" to 7_000L), r.changes.podcastProgress)
        assertEquals(PodcastCodec.FINISHED, r.merged.podcastProgress["b"])
        assertEquals(setOf("L1"), r.changes.books.keys)
        assertEquals(5, r.changes.books["L1"]!!.chapterIndex)
        assertEquals(setOf("nowy"), r.changes.newFavoriteStations)
        assertEquals(listOf("https://b.pl/rss"), r.changes.newPodcasts.map { it.feedUrl })
        assertEquals(3, r.merged.books.size)
        assertTrue(r.merged.books.any { it.title == "Solaris" })
        assertEquals("L1", r.merged.books.first { it.title == "Wiedźmin" }.id)
        assertTrue(ProgressSync.summary(r.changes).contains("książki: 1"))

        // The file round-trips, and syncing again finds nothing new.
        val file = ProgressSync.decode(ProgressSync.encode(r.merged))
        assertEquals(r.merged.copy(books = r.merged.books), file.copy(books = file.books))
        val again = ProgressSync.merge(r.merged, file, nowMs = 2_000_000, device = "Pixel")
        assertTrue(again.changes.isEmpty)
        assertEquals("Wszystko było aktualne.", ProgressSync.summary(again.changes))
    }

    @Test
    fun syncFileValidation() {
        assertEquals(SyncSnapshot(), ProgressSync.decode(""))
        val foreign = runCatching { ProgressSync.decode("""{"settings":{}}""") }
        assertTrue(foreign.isFailure)
        val newer = runCatching { ProgressSync.decode("""{"app":"3DAC Player","v":99}""") }
        assertTrue(newer.exceptionOrNull()!!.message!!.contains("nowsza"))
        assertEquals(ProgressSync.bookKey("Wiedźmin", "Sapkowski"), ProgressSync.bookKey("WIEDZMIN ", "sapkowski"))
    }
}
