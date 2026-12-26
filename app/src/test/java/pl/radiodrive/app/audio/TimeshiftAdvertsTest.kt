package pl.radiodrive.app.audio

import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Test
import java.io.File
import kotlin.concurrent.thread

/** Adverts in the recorded part of a live station are jumped over. 100 bytes are one second. */
class TimeshiftAdvertsTest {
    @Volatile
    private var clock = 0L
    private lateinit var ring: TimeshiftRing
    private var skipAds = true
    private val cursor = TimeshiftCursor { skipAds }
    private val told = mutableListOf<String>()

    @Before
    fun setUp() {
        ring = TimeshiftRing(File.createTempFile("ring", ".bin"), capacity = 100_000L, now = { clock })
        ring.contentType = "audio/mpeg"
    }

    @After
    fun tearDown() = ring.close()

    private fun record(seconds: Int) = repeat(seconds) {
        clock += 1000
        ring.write(ByteArray(100), 0, 100)
    }

    private fun title(name: String) = ring.markEvent { told += "$name @$it" }
    private fun adStart(maxMs: Long = 480_000L) = ring.markAdStart(maxMs) { told += "ads @$it" }
    private fun adEnd() {
        ring.markAdEnd()
        title("end")
    }

    private fun pass(pos: Long) = ring.passAdverts(pos, cursor) { at, ms -> told += "skipped ${ms / 1000} s @$at" }

    /** Reads like the player does, from [from] up to [until]; returns the places where it jumped. */
    private fun listen(from: Long, until: Long): List<Pair<Long, Long>> {
        val buf = ByteArray(730) // not a round number of seconds
        val jumps = mutableListOf<Pair<Long, Long>>()
        var pos = from
        while (pos < until) {
            val next = pass(pos)
            if (next != pos) jumps += pos to next
            pos = next
            pos += ring.read(pos, buf, 0, minOf(buf.size.toLong(), until - pos).toInt(), 100, cursor.onPurpose)
        }
        return jumps
    }

    private fun songAdsSong() {
        title("one")
        record(60)
        adStart()
        record(120)
        adEnd()
        title("two")
        record(200)
    }

    @Test
    fun finishedAdvertsAreJumpedOver() {
        songAdsSong()
        assertEquals(listOf(6_000L to 18_000L), listen(0, 30_000))
        assertEquals("the adverts are not announced", listOf("one @0", "skipped 120 s @6000", "end @18000", "two @18000"), told)
    }

    @Test
    fun withSkippingOffEverythingIsPlayed() {
        songAdsSong()
        skipAds = false
        assertEquals(emptyList<Pair<Long, Long>>(), listen(0, 30_000))
        assertEquals(listOf("one @0", "end @18000", "two @18000"), told)
    }

    @Test
    fun formatsThatNeedTheirBeginningAreNotCut() {
        ring.contentType = "application/ogg"
        songAdsSong()
        assertEquals(emptyList<Pair<Long, Long>>(), listen(0, 30_000))
        assertEquals("said once, so that something else can play", listOf("one @0", "ads @6000", "end @18000", "two @18000"), told)
    }

    @Test
    fun liveAdvertsAreAnnouncedAtOnce() {
        title("one")
        record(10)
        adStart()
        record(1)
        assertEquals(1_000L, pass(1_000))
        ring.read(1_000, ByteArray(100), 0, 100, 100)
        record(1)
        assertEquals(1_100L, pass(1_100))
        assertEquals("once", listOf("ads @1000"), told)
    }

    @Test
    fun waitsForTheEndWhileThePlayerHasSound() {
        record(60)
        adStart()
        record(100)
        cursor.bufferedMs = 30_000L
        var next = -1L
        val reader = thread { next = pass(6_000) }
        reader.join(400)
        assertEquals("still waiting", -1L, next)
        record(20)
        adEnd()
        reader.join(5_000)
        assertEquals(18_000L, next)
        assertEquals(listOf("skipped 120 s @6000"), told)
    }

    @Test
    fun advertsThatStartDuringAPauseAreWaitedFor() {
        record(60)
        adStart()
        cursor.paused = true
        cursor.bufferedMs = 20_000L
        var next = -1L
        val reader = thread { next = pass(6_000) }
        record(1)
        reader.join(400)
        assertEquals("not read into the player", -1L, next)
        record(89)
        adEnd()
        reader.join(5_000)
        assertEquals(15_000L, next)
        assertEquals(listOf("skipped 90 s @6000"), told)
    }

    @Test
    fun goesOnLiveWhenTheAdvertsLastLongerThanTheDelay() {
        record(60)
        adStart()
        record(100)
        cursor.bufferedMs = 5_000L
        assertEquals("all of it so far was adverts", 16_000L, pass(6_000))
        assertEquals(listOf("ads @6000"), told)
        // the sound from before the adverts is still in the player
        assertEquals(105_000L, ring.heardBehindMs(16_000, 5_000))
        assertEquals("already read past them", 0L, ring.heardBehindMs(16_000, 0))
        record(1)
        assertEquals(16_000L, pass(16_000))
        assertEquals(listOf("ads @6000"), told)
    }

    @Test
    fun theDelayCountsWhatWasJumpedOver() {
        songAdsSong()
        listen(0, 20_000)
        assertEquals(180_000L, ring.behindMsForPosition(20_000))
        // 20 s read after the adverts, 30 s in the player: 10 s of the song before them is still to come
        assertEquals(330_000L, ring.heardBehindMs(20_000, 30_000))
        assertEquals("after them", 190_000L, ring.heardBehindMs(20_000, 10_000))
        ring.forgetJumps()
        assertEquals(210_000L, ring.heardBehindMs(20_000, 30_000))
    }

    @Test
    fun goingBackIntoSkippedAdvertsPlaysThem() {
        songAdsSong()
        assertEquals("not jumped over yet", -1L, ring.skippedAdvertsAt(10_000))
        assertEquals(120_000L, ring.advertsMsAt(10_000))
        listen(0, 20_000)
        assertEquals(6_000L, ring.skippedAdvertsAt(10_000))
        assertEquals(-1L, ring.skippedAdvertsAt(18_000))
        told.clear()
        cursor.onPurpose = 6_000L
        assertEquals(emptyList<Pair<Long, Long>>(), listen(10_000, 20_000))
        assertEquals(listOf("end @18000", "two @18000"), told)
    }

    @Test
    fun advertsWithoutAnEndStopAtTheLimit() {
        record(60)
        adStart(maxMs = 30_000L)
        record(200)
        assertEquals(listOf(6_000L to 9_000L), listen(0, 20_000))
    }

    @Test
    fun severalInARowAreOneBreak() {
        record(60)
        adStart(maxMs = 30_000L)
        record(31) // ended by its length, the next one comes a moment later
        adStart(maxMs = 30_000L)
        record(20)
        adStart(maxMs = 30_000L)
        record(20)
        adEnd()
        record(100)
        assertEquals(listOf(6_000L to 13_100L), listen(0, 20_000))
        // a new break after a song
        adStart()
        record(30)
        adEnd()
        record(30)
        assertEquals(listOf(23_100L to 26_100L), listen(20_000, 28_000))
    }

    @Test
    fun aTitleIsShownAgainAfterAJumpButNotInsideAdverts() {
        songAdsSong()
        ring.replayEventAt(10_000)
        assertEquals(emptyList<String>(), told)
        ring.replayEventAt(5_000)
        assertEquals(listOf("one @5000"), told)
    }
}
