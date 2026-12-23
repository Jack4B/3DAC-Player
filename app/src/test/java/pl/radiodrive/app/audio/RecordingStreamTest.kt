package pl.radiodrive.app.audio

import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.IOException
import java.io.OutputStream

class RecordingStreamTest {
    private val waits = mutableListOf<Long>()
    private val file = ByteArrayOutputStream()
    private var bytes = 0L
    private var files = 0

    /** Each connection gives its sound and drops; null: no connection at all. */
    private fun record(sounds: List<String?>, length: Int = Int.MAX_VALUE, out: OutputStream = file) = runBlocking {
        val left = sounds.toMutableList()
        RecordingStream(
            connect = {
                val sound = left.removeFirstOrNull() ?: throw IOException("brak sieci")
                RecordingStream.Connection(ByteArrayInputStream(sound.toByteArray()), "audio/mpeg") {}
            },
            isOver = { file.size() >= length },
            onBytes = { bytes = it },
            pause = { waits += it }
        ).copyTo { files++; out }
    }

    @Test
    fun goesOnInTheSameFileAfterTheConnectionDrops() {
        record(listOf("raz", null, null, "dwa"), length = 6)
        assertEquals("razdwa", file.toString())
        assertEquals(1, files)
        assertEquals(6L, bytes)
        assertEquals(listOf(2_000L, 4_000L, 6_000L), waits)
    }

    @Test
    fun givesUpAfterManyTriesAndKeepsWhatItHas() {
        val e = assertThrows(IOException::class.java) { record(listOf("raz")) }
        assertEquals("brak sieci", e.message)
        assertEquals("raz", file.toString())
        assertEquals(3L, bytes)
        assertEquals(40, waits.size)
        assertEquals(15_000L, waits.last())
    }

    @Test
    fun stationThatNeverAnswersIsReportedSoon() {
        assertThrows(IOException::class.java) { record(emptyList()) }
        assertEquals(3, waits.size)
        assertEquals(0, files)
        assertEquals(0L, bytes)
    }

    @Test
    fun fullStorageEndsItAtOnce() {
        val full = object : OutputStream() {
            override fun write(b: Int) = throw IOException("No space left on device")
            override fun write(b: ByteArray, off: Int, len: Int) = throw IOException("No space left on device")
        }
        val e = assertThrows(IOException::class.java) { record(listOf("raz", "dwa"), out = full) }
        assertTrue(e.message.orEmpty(), e.message.orEmpty().contains("No space"))
        assertTrue(waits.isEmpty())
    }
}
