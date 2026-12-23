package pl.radiodrive.app.data

import kotlin.random.Random
import org.junit.Assert.assertEquals
import org.junit.Test
import pl.radiodrive.app.model.OfflineTrack

class PlayOrderTest {
    private fun track(ms: Long) = OfflineTrack(
        uriString = "u$ms", title = "T", artist = "", album = "", folderUriString = "f", folderName = "F", durationMs = ms, fileName = "t.mp3"
    )

    @Test
    fun shuffledQueueStartsWithTheTrackThatPlays() {
        repeat(20) { seed ->
            val order = PlayOrder.shuffled(10, 7, Random(seed))
            assertEquals(7, order.first())
            assertEquals((0..9).toList(), order.sorted())
        }
        assertEquals(listOf(0, 1), PlayOrder.shuffled(2, -1).sorted())
    }

    @Test
    fun newTracksPlayWhereTheyWereAsked() {
        // queue of four, playing the third (place 2), which is second in the order
        val order = listOf(3, 2, 0, 1)
        // "Zagraj następne": into the queue after place 2, right after it in the order
        assertEquals(listOf(4, 2, 3, 0, 1), PlayOrder.withNew(order, at = 3, count = 1, position = 2))
        // "Dodaj do kolejki"
        assertEquals(listOf(3, 2, 0, 1, 4, 5), PlayOrder.withNew(order, at = 4, count = 2, position = 4))
        assertEquals(listOf(0), PlayOrder.withNew(emptyList(), 0, 1, 9))
    }

    @Test
    fun aRowIsMoved() {
        assertEquals(listOf("b", "c", "a"), PlayOrder.moved(listOf("a", "b", "c"), 0, 2))
        assertEquals(listOf("c", "a", "b"), PlayOrder.moved(listOf("a", "b", "c"), 2, 0))
        assertEquals(listOf("a", "b"), PlayOrder.moved(listOf("a", "b"), 0, 2))
    }

    @Test
    fun anOrderThatDoesNotFitIsNotShown() {
        assertEquals(listOf(2, 0, 1), PlayOrder.shown(3, listOf(2, 0, 1)))
        assertEquals(listOf(0, 1, 2), PlayOrder.shown(3, emptyList()))
        assertEquals(listOf(0, 1), PlayOrder.shown(2, listOf(2, 0, 1)))
        assertEquals(listOf(0, 1), PlayOrder.shown(2, listOf(2, 0)))
    }

    @Test
    fun timeLeftIsToldOnlyWhenKnown() {
        val tracks = listOf(track(100_000), track(200_000), track(300_000))
        assertEquals(450_000L, PlayOrder.leftMs(tracks, 1, 50_000))
        assertEquals(600_000L, PlayOrder.leftMs(tracks, 0, 0))
        assertEquals(300_000L, PlayOrder.leftMs(tracks, 1, 999_000))
        assertEquals(0L, PlayOrder.leftMs(tracks + track(0), 1, 0))
        assertEquals(0L, PlayOrder.leftMs(emptyList(), 0, 0))
    }
}
