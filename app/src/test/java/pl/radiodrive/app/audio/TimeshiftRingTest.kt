package pl.radiodrive.app.audio

import org.junit.After
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Before
import org.junit.Test
import java.io.File
import java.io.InterruptedIOException

class TimeshiftRingTest {
    @Volatile
    private var clock = 0L
    private lateinit var file: File
    private lateinit var ring: TimeshiftRing

    @Before
    fun setUp() {
        file = File.createTempFile("ring", ".bin")
        ring = TimeshiftRing(file, capacity = 1000L, now = { clock })
    }

    @After
    fun tearDown() = ring.close()

    private fun bytes(from: Int, n: Int) = ByteArray(n) { ((from + it) % 251).toByte() }

    /** Writes 100 bytes per simulated second, [seconds] times. */
    private fun record(seconds: Int) {
        repeat(seconds) {
            clock += 1000
            val start = ring.writePos.toInt()
            ring.write(bytes(start, 100), 0, 100)
        }
    }

    @Test
    fun readsBackWhatWasWritten() {
        record(3)
        val buf = ByteArray(300)
        var pos = 0L
        while (pos < 300) pos += ring.read(pos, buf, pos.toInt(), (300 - pos).toInt(), 100)
        assertArrayEquals(bytes(0, 300), buf)
    }

    @Test
    fun wrapsAroundAndKeepsOnlyCapacity() {
        record(15) // 1500 bytes into a 1000-byte ring
        assertEquals(1500L, ring.writePos)
        assertEquals(500L, ring.oldestPos)
        val buf = ByteArray(200)
        val n = ring.read(900, buf, 0, 200, 100) // crosses the physical end of the file
        assertTrue(n > 0)
        assertArrayEquals(bytes(900, n), buf.copyOf(n))
    }

    @Test
    fun overwrittenPositionReportsWhereToResume() {
        record(15)
        try {
            ring.read(100, ByteArray(10), 0, 10, 100)
            fail("expected overrun")
        } catch (o: TimeshiftRing.Overrun) {
            assertTrue(o.resumeAt >= ring.oldestPos)
        }
    }

    @Test
    fun readAtLiveEdgeTimesOutWithoutData() {
        record(1)
        val realStart = System.currentTimeMillis()
        try {
            // The deadline uses the injected clock: move it past the timeout while the reader waits.
            Thread { Thread.sleep(50); clock += 10_000 }.start()
            ring.read(100, ByteArray(10), 0, 10, 1000)
            fail("expected timeout")
        } catch (_: InterruptedIOException) {
            assertTrue(System.currentTimeMillis() - realStart < 5_000)
        }
    }

    @Test
    fun closeEndsAWaitingReader() {
        record(1)
        Thread { Thread.sleep(50); ring.close() }.start()
        assertEquals(-1, ring.read(100, ByteArray(10), 0, 10, 60_000))
        assertTrue(!file.exists())
    }

    @Test
    fun mapsTimeBehindLiveToPositions() {
        record(8) // 800 bytes, one entry per second
        assertEquals(800L, ring.positionForBehindMs(0))
        assertEquals(500L, ring.positionForBehindMs(3_000))
        assertEquals(3_000L, ring.behindMsForPosition(500))
        assertEquals(0L, ring.behindMsForPosition(800))
        // Asking further back than kept clamps to the oldest data.
        assertEquals(ring.oldestPos.coerceAtLeast(100L), ring.positionForBehindMs(60_000))
        assertTrue(ring.maxBehindMs() >= 7_000)
    }

    @Test
    fun eventsFireWhenPlaybackReachesThem() {
        val fired = mutableListOf<String>()
        ring.markEvent { fired += "A" } // at position 0
        record(2)
        ring.markEvent { fired += "B" } // at position 200
        record(2)
        val buf = ByteArray(100)
        ring.read(0, buf, 0, 100, 100)
        assertEquals("the first title, marked before any sound", listOf("A"), fired)
        ring.read(100, buf, 0, 100, 100)
        assertEquals(listOf("A"), fired)
        ring.read(200, buf, 0, 100, 100)
        assertEquals(listOf("A", "B"), fired)
        // A jump back replays the title that was current there.
        ring.replayEventAt(50)
        assertEquals(listOf("A", "B", "A"), fired)
        ring.replayEventAt(350)
        assertEquals(listOf("A", "B", "A", "B"), fired)
    }
}
