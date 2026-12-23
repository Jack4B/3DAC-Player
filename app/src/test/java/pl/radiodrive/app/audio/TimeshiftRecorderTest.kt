package pl.radiodrive.app.audio

import android.net.Uri
import androidx.media3.common.C
import androidx.media3.datasource.DataSource
import androidx.media3.datasource.DataSpec
import androidx.media3.datasource.TransferListener
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test
import java.io.File
import java.io.IOException
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.atomic.AtomicInteger

class TimeshiftRecorderTest {
    /** Each connection gives this many bytes and ends. */
    private class Server(private val bytes: List<Int>) : DataSource.Factory {
        val connections = AtomicInteger()

        override fun createDataSource() = object : DataSource {
            private var left = bytes.getOrElse(connections.getAndIncrement()) { 0 }

            override fun addTransferListener(transferListener: TransferListener) = Unit
            override fun open(dataSpec: DataSpec): Long = C.LENGTH_UNSET.toLong()
            override fun getUri(): Uri? = null
            override fun close() = Unit
            override fun read(buffer: ByteArray, offset: Int, length: Int): Int {
                if (left == 0) return C.RESULT_END_OF_INPUT
                return minOf(left, length).also { left -= it }
            }
        }
    }

    private fun record(server: Server, received: Int): List<Long> {
        val ring = TimeshiftRing(File.createTempFile("ring", ".bin"), capacity = 10_000L, now = { System.nanoTime() / 1_000_000L })
        val waits = CopyOnWriteArrayList<Long>()
        val recorder = TimeshiftRecorder(server, ring, pause = { waits += it }, open = {})
        recorder.start()
        try {
            ring.read(received.toLong(), ByteArray(10), 0, 10, 10_000L)
            fail("the recorder should have given up")
        } catch (e: IOException) {
            assertTrue(e.toString(), e.message.orEmpty().contains("bez dźwięku"))
        } finally {
            recorder.stop()
            ring.close()
        }
        return waits
    }

    @Test
    fun serverThatHangsUpAtOnceIsNotAskedWithoutEnd() {
        val server = Server(emptyList())
        assertEquals(listOf(1_000L, 2_000L, 3_000L, 4_000L), record(server, received = 0))
        assertEquals(5, server.connections.get())
    }

    @Test
    fun soundInBetweenGivesTheTriesBack() {
        val server = Server(listOf(100, 0, 0, 50))
        assertEquals(listOf(1_000L, 2_000L, 1_000L, 2_000L, 3_000L, 4_000L), record(server, received = 150))
    }
}
