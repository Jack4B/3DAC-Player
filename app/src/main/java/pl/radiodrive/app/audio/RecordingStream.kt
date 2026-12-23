package pl.radiodrive.app.audio

import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream

/**
 * The sound of a station, read for as long as the recording lasts: when the connection drops it
 * connects again and goes on in the same file.
 */
internal class RecordingStream(
    private val connect: () -> Connection,
    private val isOver: () -> Boolean,
    private val onBytes: (Long) -> Unit,
    private val pause: suspend (Long) -> Unit = { delay(it) }
) {
    class Connection(val input: InputStream, val contentType: String?, val disconnect: () -> Unit)

    /** [open] makes the file once the kind of sound is known. Throws when the station cannot be reached any more. */
    suspend fun copyTo(open: (contentType: String?) -> OutputStream) {
        val buf = ByteArray(64 * 1024)
        var out: OutputStream? = null
        var total = 0L
        var shown = 0L
        var failures = 0
        try {
            while (!isOver()) {
                try {
                    val connection = connect()
                    try {
                        val file = out ?: open(connection.contentType).also { out = it }
                        while (!isOver()) {
                            currentCoroutineContext().ensureActive()
                            val n = connection.input.read(buf)
                            if (n < 0) throw IOException("stacja przerwała połączenie")
                            if (n == 0) continue
                            writeTo(file, buf, n)
                            failures = 0
                            total += n
                            if (total - shown > SHOW_EVERY_BYTES || shown == 0L) {
                                shown = total
                                onBytes(total)
                            }
                        }
                    } finally {
                        connection.disconnect()
                    }
                } catch (e: IOException) {
                    if (e is NoRoom || ++failures > (if (total == 0L) MAX_FAILURES_AT_START else MAX_FAILURES)) throw e
                    pause((2_000L * failures).coerceAtMost(15_000L))
                }
            }
        } finally {
            onBytes(total)
        }
    }

    private class NoRoom(cause: IOException) : IOException("nie da się zapisać pliku: ${cause.message}", cause)

    private fun writeTo(file: OutputStream, buf: ByteArray, n: Int) {
        try {
            file.write(buf, 0, n)
        } catch (e: IOException) {
            // connecting again would not help
            throw NoRoom(e)
        }
    }

    private companion object {
        const val SHOW_EVERY_BYTES = 256 * 1024
        const val MAX_FAILURES_AT_START = 3
        /** About ten minutes without the station. */
        const val MAX_FAILURES = 40
    }
}
