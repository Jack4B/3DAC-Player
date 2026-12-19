package pl.radiodrive.app.audio

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import pl.radiodrive.app.alarm.RecordingSchedule
import java.io.ByteArrayOutputStream
import java.io.File
import java.util.Calendar
import java.util.TimeZone

class RadioSongClipTest {
    private var clock = 0L

    private fun ring(capacity: Long = 1000L) = TimeshiftRing(File.createTempFile("ring", ".bin"), capacity, now = { clock })

    private fun TimeshiftRing.record(seconds: Int) = repeat(seconds) {
        clock += 1000
        val start = writePos.toInt()
        write(ByteArray(100) { i -> ((start + i) % 251).toByte() }, 0, 100)
    }

    @Test
    fun songBoundariesFollowTitleMarks() {
        val r = ring()
        assertNull(r.songAt(0))
        r.markTitle("Artist A - Song A")
        r.record(3)
        r.markTitle("Artist B - Song B")
        r.record(2)
        val a = r.songAt(150)!!
        assertEquals("Artist A - Song A", a.title)
        assertEquals(0L, a.start)
        assertEquals(300L, a.end)
        assertTrue(a.finished && a.startsInBuffer)
        val b = r.songAt(450)!!
        assertFalse(b.finished)
        assertEquals(500L, b.end)
        assertEquals(100.0 / 1000.0, r.bytesPerMs(), 1e-9)

        // Copy song A and check the bytes.
        val out = ByteArrayOutputStream()
        assertEquals(300L, r.copyRange(a.start, a.end, out))
        assertArrayEquals(ByteArray(300) { (it % 251).toByte() }, out.toByteArray())

        // After the buffer wraps, song A's start is gone.
        r.record(9)
        assertFalse(r.songAt(r.oldestPos)!!.startsInBuffer)
        r.close()
    }

    @Test
    fun rangeIsPaddedAndClamped() {
        val song = TimeshiftSong("x", start = 2000, end = 5000, finished = true, startsInBuffer = true)
        val range = RadioSongClip.range(song, bytesPerMs = 1.0, oldest = 0, newest = 10_000)
        assertEquals(2000L - RadioSongClip.PAD_MS, range.first)
        assertEquals(5000L + RadioSongClip.PAD_MS - 1, range.last)
        val clamped = RadioSongClip.range(song.copy(finished = false), 1.0, oldest = 2200, newest = 5000)
        assertEquals(2200L, clamped.first)
        assertEquals(4999L, clamped.last)
    }

    @Test
    fun titlesAndNames() {
        assertEquals("Dawid Podsiadło" to "Małomiasteczkowy", RadioSongClip.splitTitle("Dawid Podsiadło - Małomiasteczkowy"))
        assertEquals(null to "Audycja", RadioSongClip.splitTitle("Audycja"))
        assertEquals("AC_DC Back.mp3".replace("_", ""), RadioSongClip.fileName("AC/DC Back", "mp3"))
        val tag = RadioSongClip.id3v2("Tytuł", "Wykonawca", null)
        assertEquals("ID3", String(tag, 0, 3, Charsets.US_ASCII))
        val size = (tag[6].toInt() shl 21) or (tag[7].toInt() shl 14) or (tag[8].toInt() shl 7) or tag[9].toInt()
        assertEquals(tag.size - 10, size)
        assertTrue(String(tag, Charsets.ISO_8859_1).contains("TIT2"))
        assertTrue(String(tag, Charsets.ISO_8859_1).contains("TPE1"))
        assertFalse(String(tag, Charsets.ISO_8859_1).contains("TALB"))
    }

    @Test
    fun schedulesRoundTripAndPickTheNextStart() {
        val tz = TimeZone.getTimeZone("Europe/Warsaw")
        val sat = RecordingSchedule("a", "357", "Radio 357", "https://x", 10, 0, 120, setOf(Calendar.SATURDAY))
        val once = RecordingSchedule("b", "ns", "Nowy Świat", "https://y", 8, 30, 60)
        assertEquals(listOf(sat, once), RecordingSchedule.decodeList(RecordingSchedule.encodeList(listOf(sat, once))))
        // Friday 2026-12-18 12:00 local.
        val now = Calendar.getInstance(tz).apply { set(2026, Calendar.DECEMBER, 18, 12, 0, 0); set(Calendar.MILLISECOND, 0) }.timeInMillis
        val (first, at) = RecordingSchedule.nextOf(listOf(sat, once), now, tz)!!
        assertEquals("b", first.id) // tomorrow 08:30 comes before Saturday 10:00
        val c = Calendar.getInstance(tz).apply { timeInMillis = at }
        assertEquals(Calendar.SATURDAY, c.get(Calendar.DAY_OF_WEEK))
        assertEquals(8, c.get(Calendar.HOUR_OF_DAY))
        assertNull(RecordingSchedule.nextOf(listOf(sat.copy(enabled = false)), now, tz))
        assertEquals("So · 10:00–12:00", sat.label())
    }
}
