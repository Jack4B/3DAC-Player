package pl.radiodrive.app.data

import kotlin.math.abs
import kotlin.math.roundToInt
import pl.radiodrive.app.model.Audiobook
import pl.radiodrive.app.model.AudiobookChapter

/**
 * Chapters for an audiobook that is one long file without any: readers pause longer between chapters
 * than between sentences, so the longest pauses are good places to divide it.
 */
object SilenceChapters {
    const val WINDOW_MS = 50
    const val MIN_BOOK_MS = 20 * 60_000L
    private const val MIN_PAUSE_MS = 1_500L
    private const val MIN_PART_MS = 3 * 60_000L
    /** A longer part is divided further, at the longest pause in it. */
    private const val MAX_PART_MS = 30 * 60_000L
    private const val LONG_PART_EDGE_MS = 5 * 60_000L
    /** Speech starts this long after the cut. */
    private const val LEAD_IN_MS = 300L
    private const val SILENT_DB = -90f
    private val TITLE = Regex("Część \\d+")

    data class Pause(val startMs: Long, val endMs: Long) {
        val lengthMs: Long get() = endMs - startMs
    }

    /** One long file, not divided by its author or by us. */
    fun canSplit(book: Audiobook): Boolean =
        book.chapters.size == 1 && book.chapters[0].clipRange == null && book.chapters[0].durationMs >= MIN_BOOK_MS

    /** Divided here, so it can be put back together. */
    fun isSplit(book: Audiobook): Boolean =
        book.chapters.size > 1 && book.chapters.all { it.clipRange != null && TITLE.matches(it.title) }

    /** Below this level it is a pause; null when speech does not stand out from the background. */
    internal fun threshold(levelsDb: FloatArray): Float? {
        if (levelsDb.isEmpty()) return null
        val sorted = levelsDb.sortedArray()
        fun percentile(p: Int) = sorted[(sorted.lastIndex * p / 100f).roundToInt()]
        val speech = percentile(70)
        if (speech <= SILENT_DB) return null
        val background = maxOf(percentile(2), speech - 45f)
        return if (speech - background < 12f) null else background + (speech - background) * 0.35f
    }

    /** Pauses of at least [MIN_PAUSE_MS]; a click or a breath (up to two windows) does not break one. */
    fun pauses(levelsDb: FloatArray, windowMs: Int = WINDOW_MS): List<Pause> {
        val limit = threshold(levelsDb) ?: return emptyList()
        val found = ArrayList<Pause>()
        var start = -1
        var lastQuiet = -1
        fun close() {
            if (start >= 0) {
                val pause = Pause(start.toLong() * windowMs, (lastQuiet + 1L) * windowMs)
                if (pause.lengthMs >= MIN_PAUSE_MS) found += pause
            }
            start = -1
        }
        levelsDb.forEachIndexed { i, level ->
            if (level < limit) {
                if (start < 0) start = i
                lastQuiet = i
            } else if (start >= 0 && i - lastQuiet > 2) {
                close()
            }
        }
        close()
        return found
    }

    /** Where the parts begin (without the first one, at 0). */
    fun cuts(pauses: List<Pause>, totalMs: Long): List<Long> {
        val byLength = pauses.sortedByDescending { it.lengthMs }
        val expected = (totalMs / MAX_PART_MS).toInt().coerceAtLeast(1)
        val strong = (byLength.getOrNull(expected - 1) ?: byLength.lastOrNull() ?: return emptyList()).lengthMs * 0.6
        fun cutOf(p: Pause) = maxOf(p.startMs, p.endMs - LEAD_IN_MS)

        val cuts = sortedSetOf(0L, totalMs)
        for (pause in byLength) {
            if (pause.lengthMs < strong) break
            val at = cutOf(pause)
            if (cuts.none { abs(it - at) < MIN_PART_MS }) cuts += at
        }
        fun divide(from: Long, to: Long) {
            if (to - from <= MAX_PART_MS) return
            val at = byLength.map(::cutOf).firstOrNull { it >= from + LONG_PART_EDGE_MS && it <= to - LONG_PART_EDGE_MS } ?: return
            cuts += at
            divide(from, at)
            divide(at, to)
        }
        cuts.toList().zipWithNext().forEach { (from, to) -> divide(from, to) }
        return cuts.filter { it > 0L && it < totalMs }
    }

    /** [chapter] divided into parts, or an empty list when no pause is clear enough. */
    fun split(chapter: AudiobookChapter, levelsDb: FloatArray): List<AudiobookChapter> {
        val total = if (chapter.durationMs > 0L) chapter.durationMs else levelsDb.size.toLong() * WINDOW_MS
        val cuts = cuts(pauses(levelsDb), total)
        if (cuts.isEmpty()) return emptyList()
        return (listOf(0L) + cuts + total).zipWithNext().mapIndexed { i, (from, to) ->
            chapter.copy(
                uriString = EmbeddedChapters.virtualUri(chapter.fileUri, from, to),
                title = "Część ${i + 1}",
                chapterIndex = i,
                durationMs = to - from
            )
        }
    }

    /** The whole file as one chapter again. */
    fun join(book: Audiobook): List<AudiobookChapter> {
        val first = book.chapters.firstOrNull() ?: return emptyList()
        return listOf(first.copy(uriString = first.fileUri, title = book.title, chapterIndex = 0, durationMs = book.totalDurationMs))
    }
}
