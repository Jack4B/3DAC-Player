package pl.radiodrive.app.audio

import android.net.Uri
import androidx.annotation.OptIn
import androidx.media3.common.C
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.BaseDataSource
import androidx.media3.datasource.DataSource
import androidx.media3.datasource.DataSpec
import java.io.File
import java.io.IOException
import java.io.InterruptedIOException
import java.io.RandomAccessFile

/**
 * Rolling on-disk buffer of a live radio stream (compressed bytes, ICY metadata already removed).
 * Positions are absolute byte counts since the station started; only the last [capacity] bytes
 * are kept. A time index maps positions to wall-clock time, so "1:30 behind live" can be found.
 * Pure JVM: the clock is injectable for tests.
 */
class TimeshiftRing(
    private val file: File,
    val capacity: Long,
    private val now: () -> Long = { android.os.SystemClock.elapsedRealtime() }
) {
    private val raf = RandomAccessFile(file, "rw").apply { setLength(0) }
    private val lock = Object()
    private val index = ArrayDeque<LongArray>() // [timeMs, position]
    private val events = ArrayList<Pair<Long, () -> Unit>>()

    @Volatile
    var writePos: Long = 0L
        private set

    @Volatile
    private var closed = false

    @Volatile
    private var failure: IOException? = null

    val oldestPos: Long get() = (writePos - capacity).coerceAtLeast(0L)

    fun write(buf: ByteArray, off: Int, len: Int) {
        if (len <= 0) return
        synchronized(lock) {
            if (closed) return
            var done = 0
            while (done < len) {
                val phys = (writePos + done) % capacity
                val chunk = minOf((len - done).toLong(), capacity - phys).toInt()
                raf.seek(phys)
                raf.write(buf, off + done, chunk)
                done += chunk
            }
            writePos += len
            val t = now()
            if (index.isEmpty() || t - index.last()[0] >= INDEX_STEP_MS) index.addLast(longArrayOf(t, writePos))
            while (index.size > 2 && index[1][1] < oldestPos) index.removeFirst()
            // Keep the newest event before the buffer start: it still describes what plays there.
            while (events.size > 1 && events[1].first <= oldestPos) events.removeAt(0)
            lock.notifyAll()
        }
    }

    /** Runs [action] when playback reads past the current write position (e.g. a new ICY title). */
    fun markEvent(action: () -> Unit) {
        synchronized(lock) {
            events.add(writePos to action)
            if (events.size > MAX_EVENTS) events.removeAt(0)
        }
    }

    /** After a jump to [pos]: runs the newest event at or before it, so the shown title matches the audio. */
    fun replayEventAt(pos: Long) {
        val action = synchronized(lock) { events.lastOrNull { it.first <= pos }?.second }
        action?.let { runCatching(it) }
    }

    /**
     * Reads at absolute [pos], waiting up to [timeoutMs] for data. Returns bytes read, or -1 at the
     * end (closed). Data that has already been overwritten is skipped: [Overrun] tells where to go.
     */
    fun read(pos: Long, buf: ByteArray, off: Int, len: Int, timeoutMs: Long): Int {
        val due = mutableListOf<() -> Unit>()
        val n = synchronized(lock) {
            val deadline = now() + timeoutMs
            while (!closed && failure == null && pos >= writePos) {
                val wait = deadline - now()
                if (wait <= 0) throw InterruptedIOException("Brak danych ze strumienia radia")
                try {
                    lock.wait(minOf(wait, 200L))
                } catch (_: InterruptedException) {
                    Thread.currentThread().interrupt()
                    throw InterruptedIOException("Przerwano odczyt bufora radia")
                }
            }
            if (pos < writePos) {
                if (pos < oldestPos) throw Overrun(oldestPos + capacity / 50)
                val phys = pos % capacity
                val count = minOf(len.toLong(), writePos - pos, capacity - phys).toInt()
                raf.seek(phys)
                raf.readFully(buf, off, count)
                val end = pos + count
                for ((at, action) in events) if (at in (pos + 1)..end) due += action
                count
            } else {
                failure?.let { throw it }
                -1
            }
        }
        due.forEach { runCatching(it) }
        return n
    }

    /** Position that was live [behindMs] ago (clamped to what is still buffered). */
    fun positionForBehindMs(behindMs: Long): Long = synchronized(lock) {
        if (behindMs <= 0L || index.isEmpty()) return writePos
        val target = now() - behindMs
        var prev: LongArray? = null
        for (e in index) {
            if (e[0] >= target) {
                val p = prev ?: return e[1].coerceAtLeast(oldestPos)
                val frac = (target - p[0]).toDouble() / (e[0] - p[0]).coerceAtLeast(1)
                return (p[1] + (e[1] - p[1]) * frac).toLong().coerceIn(oldestPos, writePos)
            }
            prev = e
        }
        return index.last()[1].coerceIn(oldestPos, writePos)
    }

    /** How long ago [pos] was live. */
    fun behindMsForPosition(pos: Long): Long = synchronized(lock) {
        if (index.isEmpty() || pos >= writePos) return 0L
        var prev: LongArray? = null
        for (e in index) {
            if (e[1] >= pos) {
                val p = prev ?: return (now() - e[0]).coerceAtLeast(0L)
                val frac = (pos - p[1]).toDouble() / (e[1] - p[1]).coerceAtLeast(1)
                return (now() - (p[0] + (e[0] - p[0]) * frac).toLong()).coerceAtLeast(0L)
            }
            prev = e
        }
        (now() - index.last()[0]).coerceAtLeast(0L)
    }

    /** How far back the buffer reaches right now. */
    fun maxBehindMs(): Long = behindMsForPosition(oldestPos)

    fun fail(e: IOException) {
        synchronized(lock) { failure = e; lock.notifyAll() }
    }

    fun close() {
        synchronized(lock) {
            closed = true
            lock.notifyAll()
            runCatching { raf.close() }
            runCatching { file.delete() }
        }
    }

    class Overrun(val resumeAt: Long) : IOException("Bufor cofania został nadpisany")

    private companion object {
        const val INDEX_STEP_MS = 500L
        const val MAX_EVENTS = 500
    }
}

/** Where the player reads from; the service sets [startAt] before (re)preparing the player. */
class TimeshiftCursor {
    @Volatile
    var startAt: Long? = null

    @Volatile
    var readPos: Long = 0L
}

/** Feeds ExoPlayer from the ring, waiting at the live edge like a normal network stream. */
@OptIn(UnstableApi::class)
class TimeshiftDataSource(private val ring: TimeshiftRing, private val cursor: TimeshiftCursor) : BaseDataSource(true) {
    @OptIn(UnstableApi::class)
    class Factory(private val ring: TimeshiftRing, private val cursor: TimeshiftCursor) : DataSource.Factory {
        override fun createDataSource(): DataSource = TimeshiftDataSource(ring, cursor)
    }

    private var uri: Uri? = null
    private var pos = 0L
    private var opened = false

    override fun open(dataSpec: DataSpec): Long {
        uri = dataSpec.uri
        transferInitializing(dataSpec)
        // A retry after a load error continues where reading stopped instead of jumping back.
        val jump = cursor.startAt
        pos = (jump ?: cursor.readPos).coerceIn(ring.oldestPos, ring.writePos)
        cursor.startAt = null
        if (jump != null) ring.replayEventAt(pos)
        cursor.readPos = pos
        opened = true
        transferStarted(dataSpec)
        return C.LENGTH_UNSET.toLong()
    }

    override fun read(buffer: ByteArray, offset: Int, length: Int): Int {
        if (length == 0) return 0
        val n = try {
            ring.read(pos, buffer, offset, length, READ_TIMEOUT_MS)
        } catch (o: TimeshiftRing.Overrun) {
            pos = o.resumeAt
            ring.read(pos, buffer, offset, length, READ_TIMEOUT_MS)
        }
        if (n < 0) return C.RESULT_END_OF_INPUT
        pos += n
        cursor.readPos = pos
        bytesTransferred(n)
        return n
    }

    override fun getUri(): Uri? = uri

    override fun close() {
        if (opened) {
            opened = false
            transferEnded()
        }
    }

    private companion object {
        const val READ_TIMEOUT_MS = 15_000L
    }
}

/**
 * Keeps reading the live stream into the ring on its own thread, also while playback is paused.
 * Reconnects a few times after network errors before giving up.
 */
@OptIn(UnstableApi::class)
class TimeshiftRecorder(
    private val upstream: DataSource.Factory,
    private val uri: Uri,
    private val ring: TimeshiftRing
) {
    @Volatile
    private var running = true
    private var source: DataSource? = null
    private val thread = Thread({ loop() }, "radio-timeshift").apply { isDaemon = true }

    fun start() = thread.start()

    private fun loop() {
        val buf = ByteArray(16 * 1024)
        var failures = 0
        while (running) {
            try {
                val ds = upstream.createDataSource()
                source = ds
                ds.open(DataSpec(uri))
                failures = 0
                while (running) {
                    val n = ds.read(buf, 0, buf.size)
                    if (n == C.RESULT_END_OF_INPUT) break
                    if (n > 0) ring.write(buf, 0, n)
                }
            } catch (e: IOException) {
                if (!running) break
                if (++failures > MAX_RECONNECTS) {
                    ring.fail(e)
                    break
                }
                try {
                    Thread.sleep(1_000L * failures)
                } catch (_: InterruptedException) {
                    break
                }
            } finally {
                runCatching { source?.close() }
                source = null
            }
        }
    }

    fun stop() {
        running = false
        runCatching { source?.close() }
        thread.interrupt()
    }

    private companion object {
        const val MAX_RECONNECTS = 4
    }
}
