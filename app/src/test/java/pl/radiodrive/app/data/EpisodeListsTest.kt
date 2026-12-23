package pl.radiodrive.app.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class EpisodeListsTest {
    private val pod = PodcastSubscription("https://a.pl/rss", "A")
    private fun url(id: String) = "https://a.pl/$id.mp3"
    private fun q(id: String, startsAt: Long = 0L) = QueuedEpisode(pod, PodcastEpisode(id, id, url(id), scheduledMs = startsAt))
    private fun ids(list: EpisodeList) = list.episodes.map { it.episode.guid }

    @Test
    fun aListIsMadeFilledAndPutInOrder() {
        var lists = EpisodeLists.create(emptyList(), "  Na podróż ", listOf(q("1")), 100L)
        val id = lists.single().id
        assertEquals("Na podróż", lists.single().name)
        lists = EpisodeLists.toggle(EpisodeLists.toggle(lists, id, listOf(q("2"))), id, listOf(q("3")))
        assertEquals(listOf("1", "2", "3"), ids(lists.single()))
        assertEquals(listOf("3", "1", "2"), ids(EpisodeLists.place(lists, id, url("3"), url("1")).single()))
        assertEquals(listOf("1", "3"), ids(EpisodeLists.toggle(lists, id, listOf(q("2"))).single()))
        // the same name adds to that list, a blank one makes nothing
        assertEquals(listOf("1", "2", "3", "4"), ids(EpisodeLists.create(lists, "na PODRÓŻ", listOf(q("4")), 200L).single()))
        assertEquals(lists, EpisodeLists.create(lists, "  ", listOf(q("4")), 200L))
        // two made in the same moment are still two
        assertEquals(2, EpisodeLists.create(lists, "Druga", emptyList(), 100L).map { it.id }.distinct().size)
        assertEquals(lists, EpisodeLists.rename(lists, id, " "))
    }

    @Test
    fun finishedEpisodesStayButAreNotPlayedAgain() {
        val list = EpisodeList(1L, "X", listOf(q("1"), q("2"), q("3"), q("4", startsAt = 5_000L)))
        val progress = mapOf(url("1") to PodcastCodec.FINISHED, url("2") to 10L)
        fun played(from: String?, p: Map<String, Long> = progress, now: Long = 1_000L) =
            EpisodeLists.toPlay(list, p, from, now).let { (items, start) -> items.map { it.episode.guid } to start }
        assertEquals(listOf("2", "3") to 0, played(null))
        assertEquals(listOf("2", "3") to 1, played(url("3")))
        assertEquals(listOf("1", "2", "3") to 0, played(url("1"))) // chosen by hand
        assertEquals(listOf("2", "3", "4") to 0, played(null, now = 6_000L)) // the premiere has started
        val all = listOf("1", "2", "3").associate { url(it) to PodcastCodec.FINISHED }
        assertEquals(listOf("1", "2", "3") to 0, played(null, all))
        assertEquals(listOf("2", "3", "4"), ids(EpisodeLists.dropFinished(listOf(list), 1L, progress).single()))
    }

    @Test
    fun severalEpisodesGoOnAListTogether() {
        val lists = listOf(EpisodeList(1L, "X", listOf(q("1"))))
        val some = listOf(q("1"), q("2"), q("3"))
        // the ones already there stay, the rest joins them
        val filled = EpisodeLists.toggle(lists, 1L, some)
        assertEquals(listOf("1", "2", "3"), ids(filled.single()))
        // all there: all are taken off
        assertEquals(emptyList<String>(), ids(EpisodeLists.toggle(filled, 1L, some).single()))
        assertEquals(listOf("1", "2", "3"), ids(EpisodeLists.create(emptyList(), "Nowa", some, 2L).single()))
    }

    @Test
    fun aListIsChosenForStart() {
        val lists = EpisodeLists.setOnStart(listOf(EpisodeList(1L, "A"), EpisodeList(2L, "B")), 2L, true)
        assertEquals(listOf(false, true), lists.map { it.onStart })
        val e = ExtrasSettings(podcastLists = lists, podcastPage = PodcastPage.SHOWS)
        assertEquals(e, ExtrasSettings.decode(e.encode()))
        // from a version without these
        assertEquals(PodcastPage.LISTEN, ExtrasSettings.decode("{}").podcastPage)
    }

    @Test
    fun theQueueOfAListIsRecognised() {
        assertTrue(EpisodeList.isQueueTitle(EpisodeList(1L, "Historia").queueTitle))
        assertFalse(EpisodeList.isQueueTitle("Historia"))
    }

    @Test
    fun listsAreStored() {
        val e = ExtrasSettings(podcastLists = listOf(EpisodeList(5L, "X", listOf(q("1", startsAt = 9L)), 7L)), podcastListsRemoved = mapOf(3L to 4L))
        assertEquals(e, ExtrasSettings.decode(e.encode()))
    }

    private class Phone(var extras: ExtrasSettings = ExtrasSettings()) {
        val lists get() = extras.podcastLists
        fun edit(now: Long, change: (List<EpisodeList>) -> List<EpisodeList>) {
            extras = PodcastSync.stamp(extras, extras.copy(podcastLists = change(lists)), now)
        }
        fun sync(file: PodcastSyncState, now: Long): PodcastSyncState {
            val m = PodcastSync.merge(PodcastSync.stateOf(extras, emptyList()), file, emptySet())
            extras = PodcastSync.stamp(extras, PodcastSync.applyTo(extras, m), now)
            assertEquals(m, PodcastSync.stateOf(extras, emptyList())) // storing it is not another change
            return PodcastSync.decode(PodcastSync.encode(m)).also { assertEquals(m, it) }
        }
    }

    @Test
    fun twoPhonesShareTheLists() {
        val a = Phone(); val b = Phone()
        a.edit(100) { EpisodeLists.create(it, "Podróż", listOf(q("1")), 100L) }
        b.edit(110) { EpisodeLists.create(it, "Sen", listOf(q("2")), 110L) }
        var file = b.sync(a.sync(PodcastSyncState(), 120), 121)
        a.sync(file, 122)
        assertEquals(listOf("Podróż", "Sen"), a.lists.map { it.name })
        assertEquals(a.lists, b.lists)
        // the later change wins
        a.edit(200) { EpisodeLists.rename(it, 100L, "Wakacje") }
        file = b.sync(a.sync(file, 210), 211)
        assertEquals("Wakacje", b.lists.first().name)
        // deleted on one, it goes from the other
        val before = b.lists.first()
        b.edit(300) { l -> l.filterNot { it.id == 100L } }
        file = a.sync(b.sync(file, 310), 311)
        assertEquals(listOf("Sen"), a.lists.map { it.name })
        // and "Cofnij" brings it back on both
        b.edit(320) { EpisodeLists.restore(it, before) }
        a.sync(b.sync(file, 330), 331)
        assertEquals(listOf("Wakacje", "Sen"), a.lists.map { it.name })
        assertEquals(a.lists, b.lists)
    }

    @Test
    fun undoPutsAnEpisodeBack() {
        val a = Phone()
        a.edit(100) { EpisodeLists.create(it, "X", listOf(q("1")), 100L) }
        val before = a.lists.single()
        a.edit(200) { EpisodeLists.remove(it, 100L, url("1")) }
        a.edit(300) { EpisodeLists.restore(it, before) }
        assertEquals(listOf("1"), ids(a.lists.single()))
        assertEquals(300L, a.lists.single().changedAtMs)
    }

    @Test
    fun aDescriptionKeepsItsParagraphs() {
        assertEquals(
            "Rozmowa o „książkach” & filmach.\n\nW odcinku:\n• pierwszy\n• drugi\n\nWięcej: https://x.pl/a",
            DescriptionText.plain("<p>Rozmowa o &bdquo;książkach&rdquo; &amp;\n filmach.</p><p>W odcinku:</p><ul><li>pierwszy</li><li>drugi</li></ul><p>Więcej: <a href=\"https://x.pl/a\">https://x.pl/a</a></p>")
        )
        assertEquals("Linia 1\nLinia 2\n\nGość 5 < 6", DescriptionText.plain("Linia 1\r\nLinia 2\n\n\n\nGość 5 < 6"))
        assertEquals("ż – &nieznane;", DescriptionText.plain("&#380; &#x2013; &nieznane;"))
        assertEquals("cały tekst", DescriptionText.longest("", "cały", "<b>cały tekst</b>"))
        val text = "Strona (https://x.pl/a?b=1), i http://y.pl."
        assertEquals(listOf("https://x.pl/a?b=1", "http://y.pl"), DescriptionText.links(text).map { text.substring(it) })
    }

    @Test
    fun theWholeDescriptionIsReadFromTheFeed() {
        val long = "zdanie ".repeat(200).trim()
        val rss = """<rss xmlns:itunes="http://www.itunes.com/dtds/podcast-1.0.dtd" xmlns:content="http://purl.org/rss/1.0/modules/content/"><channel><title>A</title><item>
            <title>T</title><guid>1</guid><enclosure url="https://a.pl/1.mp3" type="audio/mpeg"/><itunes:summary>Krótko</itunes:summary>
            <content:encoded><![CDATA[<p>Wstęp</p><p>$long</p>]]></content:encoded></item></channel></rss>""".toByteArray()
        assertEquals("Krótko", PodcastCodec.parseRss(rss, pod.feedUrl)!!.episodes.single().description)
        assertEquals("Wstęp\n\n$long", PodcastCodec.parseRss(rss, pod.feedUrl, wholeDescriptions = true)!!.episodes.single().description)
    }
}
