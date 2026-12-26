package pl.radiodrive.app.audio

import android.net.Uri
import android.os.SystemClock
import androidx.annotation.OptIn
import androidx.media3.common.C
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.BaseDataSource
import androidx.media3.datasource.DataSource
import androidx.media3.datasource.DataSpec
import java.io.File
import java.io.IOException
import java.io.InterruptedIOException
import java.io.OutputStream
import java.io.RandomAccessFile
import pl.radiodrive.app.util.quietly

/**
 * Rolling on-disk buffer of a live radio stream (compressed bytes, ICY metadata already removed).
 * Positions are absolute byte counts since the station started; only the last [capacity] bytes
 * are kept. A time index maps positions to wall-clock time, so "1:30 behind live" can be found.
 * Pure JVM: the clock is injectable for tests.
 */
class TimeshiftRing(
    private val file: File,
    val capacity: Long,
    private val now: () -> Long = { SystemClock.elapsedRealtime() }
) {
    private val raf = RandomAccessFile(file, "rw").apply { setLength(0) }
    @Suppress("PLATFORM_CLASS_MAPPED_TO_KOTLIN") // wait()/notifyAll() need a java.lang.Object monitor
    private val lock = Object()
    private val index = ArrayDeque<LongArray>() // [timeMs, position]
    private val events = ArrayList<Event>()
    private val breaks = ArrayList<AdBreak>()
    private val jumps = ArrayList<LongRange>() // adverts jumped over since reading last started somewhere
    private val titles = ArrayList<Pair<Long, String>>() // [position, ICY stream title]

    /** Content-Type of the stream (for the extension of saved songs). */
    @Volatile
    var contentType: String? = null

    @Volatile
    var writePos: Long = 0L
        private set

    @Volatile
    private var closed = false

    @Volatile
    private var failure: IOException? = null

    /** [action] gets the position where it applies: the listener gets there later than the reading. */
    private class Event(val at: Long, val ad: Boolean, val action: (Long) -> Unit)

    /** Adverts between two positions; [end] is null while they are on the air, but not after [untilMs]. */
    private class AdBreak(val start: Long, var untilMs: Long, val announce: (Long) -> Unit) {
        var end: Long? = null
        var skipped = false
    }

    /** MP3 and AAC go on from any place; other formats need their beginning, so nothing is cut out of them. */
    private val cutsAnywhere: Boolean
        get() = contentType.orEmpty().lowercase().let { "mpeg" in it || "mp3" in it || "aac" in it }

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
            while (events.size > 1 && events[1].at <= oldestPos) events.removeAt(0)
            breaks.lastOrNull()?.let { if (it.end == null && t >= it.untilMs) it.end = writePos }
            breaks.removeAll { b -> b.end.let { it != null && it <= oldestPos } }
            while (titles.size > 1 && titles[1].first <= oldestPos) titles.removeAt(0)
            lock.notifyAll()
        }
    }

    /** Runs [action] when what is written next is read (e.g. a new ICY title). [ad]: it announces an advert. */
    fun markEvent(ad: Boolean = false, action: (Long) -> Unit) {
        synchronized(lock) {
            events.add(Event(writePos, ad, action))
            if (events.size > MAX_EVENTS) events.removeAt(0)
        }
    }

    /**
     * Adverts start here and last until [markAdEnd], at most [maxMs]. [announce] runs when they are
     * reached and cannot be jumped over, because they are still on the air.
     */
    fun markAdStart(maxMs: Long, announce: (Long) -> Unit) {
        synchronized(lock) {
            val until = now() + maxMs
            val last = breaks.lastOrNull()
            val lastEnd = last?.end
            when {
                last == null || (lastEnd != null && behindMsForPosition(lastEnd) > JOIN_MS) -> breaks.add(AdBreak(writePos, until, announce))
                // the next advert of the same break
                else -> {
                    last.end = null
                    last.untilMs = maxOf(last.untilMs, until)
                    events.add(Event(writePos, ad = true, announce))
                }
            }
        }
    }

    fun markAdEnd() {
        synchronized(lock) { breaks.lastOrNull()?.let { if (it.end == null) it.end = writePos } }
    }

    private fun breakAt(pos: Long): AdBreak? = breaks.firstOrNull { b -> pos >= b.start && b.end.let { it == null || pos < it } }

    private fun lengthMs(from: Long, to: Long): Long = behindMsForPosition(from) - behindMsForPosition(to)

    /**
     * Where to read next when [pos] is reached: the end of the adverts that start there. While they
     * are still on the air, playing the buffered sound gives them time to end; when it runs out,
     * reading goes on live and the adverts are announced. [onSkipped] gets the place and the length.
     */
    fun passAdverts(pos: Long, cursor: TimeshiftCursor, onSkipped: (at: Long, ms: Long) -> Unit): Long {
        val step = synchronized(lock) {
            var step = stepFrom(pos, cursor, onSkipped)
            while (step == null) {
                try {
                    lock.wait(200L)
                } catch (_: InterruptedException) {
                    Thread.currentThread().interrupt()
                    throw InterruptedIOException("Przerwano odczyt bufora radia")
                }
                step = stepFrom(pos, cursor, onSkipped)
            }
            step
        }
        step.then?.let { quietly(it) }
        return step.next
    }

    private class Step(val next: Long, val then: (() -> Unit)? = null)

    /** Null: wait a moment, the adverts at [pos] are still on the air. */
    private fun stepFrom(pos: Long, cursor: TimeshiftCursor, onSkipped: (at: Long, ms: Long) -> Unit): Step? {
        val b = breakAt(pos)
        if (b == null || closed || failure != null || !cursor.skipAds() || b.start == cursor.onPurpose) return Step(pos)
        val end = b.end
        val length = lengthMs(pos, end ?: writePos)
        return when {
            !cutsAnywhere || (end == null && length < WORTH_SKIPPING_MS && !cursor.paused) -> {
                val first = cursor.announced != b.start
                cursor.announced = b.start
                Step(pos) { if (first) b.announce(pos) }
            }
            end != null && length < WORTH_SKIPPING_MS -> Step(pos)
            end != null -> {
                b.skipped = true
                jumps.add(LongRange(pos, end))
                Step(end) { onSkipped(pos, length) }
            }
            cursor.bufferedMs <= WAIT_BUFFER_MS -> {
                jumps.add(LongRange(pos, writePos))
                cursor.announced = b.start
                Step(writePos) { b.announce(pos) }
            }
            else -> null
        }
    }

    /** Reading starts somewhere else: what the player held is gone. */
    fun forgetJumps() = synchronized(lock) { jumps.clear() }

    /** The start of the adverts at [pos] when they were jumped over before, otherwise -1. */
    fun skippedAdvertsAt(pos: Long): Long = synchronized(lock) { breakAt(pos)?.takeIf { it.skipped }?.start ?: -1L }

    /** How long the adverts at [pos] last (so far), 0 outside of them. */
    fun advertsMsAt(pos: Long): Long = synchronized(lock) { breakAt(pos)?.let { lengthMs(it.start, it.end ?: writePos) } ?: 0L }

    /** How far behind live the listener is, with [bufferedMs] of sound read before [readPos] still to be heard. */
    fun heardBehindMs(readPos: Long, bufferedMs: Long): Long = synchronized(lock) {
        var pos = readPos
        var left = bufferedMs.coerceAtLeast(0L)
        for (jump in jumps.asReversed()) {
            if (jump.last > pos) continue
            val since = lengthMs(jump.last, pos)
            if (left <= since) break
            left -= since
            pos = jump.first
        }
        behindMsForPosition(pos) + left
    }

    /** Remembers that a song called [title] starts at the current write position. */
    fun markTitle(title: String) {
        synchronized(lock) {
            titles.add(writePos to title)
            if (titles.size > MAX_EVENTS) titles.removeAt(0)
        }
    }

    /**
     * The song that plays at [pos]: from its title mark to the next one (or to the live edge while
     * it is still on air). Null when no title is known there or it starts before the buffer.
     */
    fun songAt(pos: Long): TimeshiftSong? = synchronized(lock) {
        val i = titles.indexOfLast { it.first <= pos }
        if (i < 0) return null
        val (start, title) = titles[i]
        val next = titles.getOrNull(i + 1)?.first
        TimeshiftSong(title, start, next ?: writePos, finished = next != null, startsInBuffer = start >= oldestPos)
    }

    /** Bytes per millisecond of the stream, from the time index (0 when unknown). */
    fun bytesPerMs(): Double = synchronized(lock) {
        if (index.size < 2) return 0.0
        val a = index.first()
        val b = index.last()
        if (b[0] <= a[0]) 0.0 else (b[1] - a[1]).toDouble() / (b[0] - a[0])
    }

    /** Copies the buffered bytes [from, to) to [out]; returns how many were written. */
    fun copyRange(from: Long, to: Long, out: OutputStream): Long {
        val buf = ByteArray(64 * 1024)
        var pos = from
        var total = 0L
        while (true) {
            val n = synchronized(lock) {
                if (closed) return total
                if (pos < oldestPos) pos = oldestPos
                val end = minOf(to, writePos)
                if (pos >= end) return@synchronized -1
                val phys = pos % capacity
                val count = minOf(buf.size.toLong(), end - pos, capacity - phys).toInt()
                raf.seek(phys)
                raf.readFully(buf, 0, count)
                count
            }
            if (n < 0) break
            out.write(buf, 0, n)
            pos += n
            total += n
        }
        return total
    }

    /** After a jump to [pos]: runs the newest event before it, so the shown title matches the audio. */
    fun replayEventAt(pos: Long) {
        val event = synchronized(lock) { events.lastOrNull { it.at < pos && !it.ad }.takeIf { breakAt(pos) == null } }
        event?.let { quietly { it.action(pos) } }
    }

    /**
     * Reads at absolute [pos], waiting up to [timeoutMs] for data. Returns bytes read, or -1 at the
     * end (closed). Data that has already been overwritten is skipped: [Overrun] tells where to go.
     */
    fun read(pos: Long, buf: ByteArray, off: Int, len: Int, timeoutMs: Long, onPurpose: Long = -1L): Int {
        val due = mutableListOf<Event>()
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
                // stops where adverts start: there it is decided whether to read them
                val stop = breaks.firstOrNull { it.start > pos }?.start ?: writePos
                val count = minOf(len.toLong(), stop - pos, capacity - phys).toInt()
                raf.seek(phys)
                raf.readFully(buf, off, count)
                val end = pos + count
                events.filterTo(due) { it.at in pos until end && !(it.ad && breakAt(it.at)?.start == onPurpose) }
                count
            } else {
                failure?.let { throw it }
                -1
            }
        }
        due.forEach { quietly { it.action(it.at) } }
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
            quietly { raf.close() }
            quietly { file.delete() }
        }
    }

    class Overrun(val resumeAt: Long) : IOException("Bufor cofania został nadpisany")

    private companion object {
        const val INDEX_STEP_MS = 500L
        const val MAX_EVENTS = 500
        /** Adverts this close after the last ones belong to the same break. */
        const val JOIN_MS = 3_000L
        const val WORTH_SKIPPING_MS = 3_000L
        /** Sound that must stay in the player while waiting for adverts to end. */
        const val WAIT_BUFFER_MS = 8_000L
    }
}

/** A song in the timeshift buffer, by byte positions. */
data class TimeshiftSong(
    val title: String,
    val start: Long,
    val end: Long,
    /** The next title has started, so the song is complete. */
    val finished: Boolean,
    /** Its beginning is still in the buffer. */
    val startsInBuffer: Boolean
)

/** Where the player reads from; the service sets [startAt] before (re)preparing the player. */
class TimeshiftCursor(val skipAds: () -> Boolean = { false }) {
    @Volatile
    var startAt: Long? = null

    @Volatile
    var readPos: Long = 0L

    /** Sound the player holds and has not played yet. */
    @Volatile
    var bufferedMs: Long = 0L

    /** Nobody listens now, although the player still reads ahead. */
    @Volatile
    var paused: Boolean = false

    /** Start of the adverts to play after all: someone went back into them. */
    @Volatile
    var onPurpose: Long = -1L

    /** Start of the adverts announced last, so that it happens once. */
    @Volatile
    var announced: Long = -1L
}

/** Feeds ExoPlayer from the ring, waiting at the live edge like a normal network stream. */
@OptIn(UnstableApi::class)
class TimeshiftDataSource(
    private val ring: TimeshiftRing,
    private val cursor: TimeshiftCursor,
    private val onAdsSkipped: (at: Long, ms: Long) -> Unit = { _, _ -> }
) : BaseDataSource(true) {
    @OptIn(UnstableApi::class)
    class Factory(
        private val ring: TimeshiftRing,
        private val cursor: TimeshiftCursor,
        private val onAdsSkipped: (at: Long, ms: Long) -> Unit
    ) : DataSource.Factory {
        override fun createDataSource(): DataSource = TimeshiftDataSource(ring, cursor, onAdsSkipped)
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
        pos = ring.passAdverts(pos, cursor, onAdsSkipped)
        val n = try {
            ring.read(pos, buffer, offset, length, READ_TIMEOUT_MS, cursor.onPurpose)
        } catch (o: TimeshiftRing.Overrun) {
            pos = o.resumeAt
            ring.read(pos, buffer, offset, length, READ_TIMEOUT_MS, cursor.onPurpose)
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
    private val ring: TimeshiftRing,
    private val pause: (Long) -> Unit = Thread::sleep,
    private val open: (DataSource) -> Unit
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
                open(ds)
                ds.responseHeaders.entries.firstOrNull { it.key.equals("Content-Type", ignoreCase = true) }
                    ?.value?.firstOrNull()?.let { ring.contentType = it }
                var received = false
                while (running) {
                    val n = ds.read(buf, 0, buf.size)
                    if (n == C.RESULT_END_OF_INPUT) break
                    if (n > 0) {
                        ring.write(buf, 0, n)
                        // only sound counts as connected: a server may accept and hang up at once
                        failures = 0
                        received = true
                    }
                }
                if (running && !received) throw IOException("Stacja rozłączyła się bez dźwięku")
            } catch (e: IOException) {
                if (!running) break
                if (++failures > MAX_RECONNECTS) {
                    ring.fail(e)
                    break
                }
                try {
                    pause(1_000L * failures)
                } catch (_: InterruptedException) {
                    break
                }
            } finally {
                quietly { source?.close() }
                source = null
            }
        }
    }

    fun stop() {
        running = false
        quietly { source?.close() }
        thread.interrupt()
    }

    private companion object {
        const val MAX_RECONNECTS = 4
    }
}
