package pl.radiodrive.app.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import pl.radiodrive.app.model.AudiobookChapter

class PlacesTest {
    private val min = 60_000L
    private val hour = 60 * min

    private fun at(ms: Long, id: String = "book") = Place(id, true, "Lalka", ms, ms, 10 * hour)

    // ---------- jumps

    private class Player(val watch: JumpWatch = JumpWatch()) {
        var now = 1_000_000L
        fun play(from: Long, seconds: Int, id: String = "book"): Long {
            var ms = from
            repeat(seconds) { now += 1_000; ms += 1_000; watch.seen(Place(id, true, "", ms, ms, 36_000_000L), now, false) }
            return ms
        }
        fun jump(to: Long, own: Boolean = false, id: String = "book"): Place? { now += 1_000; return watch.seen(Place(id, true, "", to, to, 36_000_000L), now, own) }
    }

    @Test
    fun aLongJumpIsOfferedBack() {
        val p = Player()
        val left = p.play(3 * hour, 20)
        assertEquals(left, p.jump(5 * hour)?.wholeMs)
        assertEquals(left, p.watch.offer(p.now)?.wholeMs)
        p.play(5 * hour, 25)
        assertNull(p.watch.offer(p.now))
    }

    @Test
    fun lookingForThePlaceKeepsTheFirstOne() {
        val p = Player()
        val left = p.play(3 * hour, 20)
        p.jump(5 * hour)
        p.play(5 * hour, 5)
        assertNull(p.jump(2 * hour))
        assertEquals(left, p.watch.offer(p.now)?.wholeMs)
        // found by hand
        p.jump(left + 5_000)
        assertNull(p.watch.offer(p.now))
    }

    @Test
    fun ordinaryPlayingAndSkippingIsNoJump() {
        val p = Player()
        val left = p.play(hour, 20)
        assertNull(p.jump(left + 60_000)) // a minute forward
        assertNull(p.jump(left + 5 * min, own = true)) // an advert skipped by the app
        // another book, which starts at 0 and then moves to where it was left
        assertNull(p.jump(0L, id = "other"))
        assertNull(p.jump(2 * hour, id = "other"))
        // the end, then from the beginning again
        p.play(10 * hour - 20_000, 18, id = "other")
        p.play(10 * hour - 5_000, 2, id = "other")
        assertNull(p.jump(0L, id = "other"))
    }

    @Test
    fun aPausedBookMovedByAccidentIsOfferedToo() {
        val p = Player()
        repeat(10) { p.jump(3 * hour) }
        assertEquals(3 * hour, p.jump(hour)?.wholeMs)
    }

    @Test
    fun historyKeepsAFewPlacesOfEachItem() {
        var list = emptyList<Place>()
        repeat(12) { list = PlaceHistory.add(list, at(it * hour)) }
        list = PlaceHistory.add(list, at(5 * min, "other"))
        assertEquals(8, PlaceHistory.of(list, "book").size)
        assertEquals(11 * hour, PlaceHistory.of(list, "book").first().wholeMs)
        assertEquals(list.size, PlaceHistory.add(list, at(11 * hour + 10_000)).size) // the same moment
        assertEquals(list, PlaceHistory.decode(PlaceHistory.encode(list)))
    }

    // ---------- falling asleep

    private class Night(hourOfStart: Int) {
        val start = 100 * 3_600_000L
        val watch = SleepWatch { (hourOfStart + ((it - start) / 3_600_000L).toInt()) % 24 }
        var now = start
        var touched = start
        var ms = 0L
        var found: AsleepPlace? = null
        fun run(minutes: Int, playing: Boolean, id: String = "book") {
            repeat(minutes * 60) {
                now += 1_000
                if (playing) ms += 1_000
                watch.tick(now, Place(id, true, "", ms, ms), playing, touched)?.let { f -> found = f }
            }
        }
        fun touch() { touched = now + 1; now += 1_000; watch.tick(now, Place("book", true, "", ms, ms), false, touched)?.let { f -> found = f } }
    }

    @Test
    fun theSleepTimerLeavesThePlaceOfTheLastTouch() {
        val n = Night(22)
        n.run(20, playing = true)
        n.touch()
        val place = n.ms
        n.run(30, playing = true)
        n.run(1, playing = false)
        val found = n.found
        assertNotNull(found)
        assertTrue(found!!.place.wholeMs - place in 0..2_000)
        assertTrue(found.heardMs in 29 * min..31 * min)
        assertFalse(SleepWatch.asks(found, found.endedAtMs + 10 * min, null)) // still awake
        assertTrue(SleepWatch.asks(found, found.endedAtMs + 7 * hour, null))
        assertFalse(SleepWatch.asks(found, found.endedAtMs + 30 * hour, null))
        assertFalse(SleepWatch.asks(found, found.endedAtMs + 7 * hour, found.place)) // already there
        assertEquals(found, AsleepPlace.decode(found.encode()))
    }

    @Test
    fun playingAllNightIsNoticedInTheMorning() {
        val n = Night(23)
        n.run(1, playing = true)
        n.run(7 * 60, playing = true)
        assertNull(n.found)
        n.touch()
        assertTrue(n.found!!.untilTouched)
        assertTrue(n.found!!.place.wholeMs < 5_000)
        assertTrue(SleepWatch.asks(n.found!!, n.now, null))
    }

    @Test
    fun aGapBetweenEpisodesIsNotTheEnd() {
        val n = Night(22)
        n.run(30, playing = true)
        repeat(5) { n.now += 1_000; n.watch.tick(n.now, null, false, n.touched)?.let { n.found = it } }
        n.run(30, playing = true)
        assertNull(n.found)
    }

    @Test
    fun upSoonAfterTheEndTakesItBack() {
        val n = Night(22)
        n.run(40, playing = true)
        n.run(10, playing = false)
        assertNotNull(n.found)
        n.touch()
        assertTrue(n.watch.takenBack)
        val other = Night(22)
        other.run(40, playing = true)
        other.run(7 * 60, playing = false)
        other.touch()
        assertFalse(other.watch.takenBack)
    }

    @Test
    fun aWorkingDayIsNotANight() {
        val n = Night(9)
        n.run(5 * 60, playing = true)
        n.touch()
        n.run(30, playing = true)
        n.run(1, playing = false)
        assertNull(n.found)
    }

    @Test
    fun pausedByHandIsNotSleep() {
        val n = Night(22)
        n.run(40, playing = true)
        n.touch()
        n.run(2, playing = false)
        assertNull(n.found)
    }

    @Test
    fun aPlaceIsFoundInABookDividedAnew() {
        fun chapters(vararg minutes: Int) = minutes.mapIndexed { i, m -> AudiobookChapter("$i", "b", "Rozdział ${i + 1}", i, m * 60_000L) }
        val place = Place("b", isBook = true, title = "Lód", positionMs = 5 * 60_000L, wholeMs = 35 * 60_000L, chapterIndex = 1)
        assertEquals(1 to 5 * 60_000L, place.inBook(chapters(30, 30)))
        assertEquals(3 to 5 * 60_000L, place.inBook(chapters(10, 10, 10, 30)))
        // lengths not known: the chapter itself
        assertEquals(1 to 5 * 60_000L, place.inBook(chapters(0, 0)))
    }
}
