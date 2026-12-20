package pl.radiodrive.app.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class RecentPlaysTest {
    private fun podcast(url: String, pos: Long = 0L) =
        RecentPlay(RecentKind.PODCAST, "Odcinek $url", "Nauka. To Lubię", positionMs = pos, durationMs = 1000L, trackUri = url, feedUrl = "https://f")

    @Test
    fun newestFirstOneEntryPerThing() {
        var list = emptyList<RecentPlay>()
        list = RecentPlays.upsert(list, RecentPlay(RecentKind.RADIO, "Radio 357", stationId = "357"))
        list = RecentPlays.upsert(list, podcast("a", 100))
        list = RecentPlays.upsert(list, RecentPlay(RecentKind.MUSIC, "Album", trackUri = "t1", queueTitle = "Album"))
        // same album, another track: replaces, moves to front
        list = RecentPlays.upsert(list, RecentPlay(RecentKind.MUSIC, "Album", trackUri = "t2", queueTitle = "Album"))
        list = RecentPlays.upsert(list, podcast("a", 500))
        assertEquals(listOf("podcast:a", "music:Album", "radio:357"), list.map { it.id })
        assertEquals(500L, list.first().positionMs)
        assertEquals("t2", list[1].trackUri)
        assertEquals(0.5f, list.first().progress, 0.001f)
        assertEquals(0f, list.last().progress, 0f)
        assertEquals(listOf("music:Album", "radio:357"), RecentPlays.remove(list, "podcast:a").map { it.id })
    }

    @Test
    fun keepsAtMostThirty() {
        var list = emptyList<RecentPlay>()
        repeat(40) { list = RecentPlays.upsert(list, podcast("e$it")) }
        assertEquals(RecentPlays.MAX, list.size)
        assertEquals("podcast:e39", list.first().id)
    }

    @Test
    fun survivesEncoding() {
        val list = listOf(
            podcast("ytaudio://tjB_fvQs0VI", 42_000L),
            RecentPlay(RecentKind.AUDIOBOOK, "Książka", "Autor · Rozdział 3", audiobookId = "b1", chapterIndex = 2, positionMs = 7L, playedAtMs = 9L)
        )
        assertEquals(list, RecentPlays.decode(RecentPlays.encode(list)))
        assertTrue(RecentPlays.decode("nonsense").isEmpty())
        assertTrue(RecentPlays.decode("""[{"k":"UNKNOWN","t":"x"},{"k":"RADIO","t":""}]""").isEmpty())
    }

    @Test
    fun bigFeedsAreCachedWhole() {
        val sub = PodcastSubscription("https://f", "P")
        val eps = (1..400).map { PodcastEpisode("g$it", "E$it", "https://f/$it.mp3", pubDateMs = it.toLong(), description = "x".repeat(900)) }
        val back = PodcastCodec.decodeEpisodes(PodcastCodec.encodeEpisodes(PodcastFeed(sub, eps)))!!
        assertEquals(400, back.episodes.size)
        // descriptions are kept, shortened
        assertEquals(400, back.episodes.first().description.length)
    }
}
