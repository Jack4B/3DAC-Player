package pl.radiodrive.app.data

import pl.radiodrive.app.model.AudiobookChapter

/** A place in an audiobook counted from its start, which stays true when the chapters are divided differently. */
object BookPosition {
    fun whole(chapters: List<AudiobookChapter>, chapterIndex: Int, positionMs: Long): Long =
        chapters.take(chapterIndex.coerceAtLeast(0)).sumOf { it.durationMs.coerceAtLeast(0L) } + positionMs.coerceAtLeast(0L)

    /** The chapter that holds [wholeMs], and the position in it. */
    fun locate(chapters: List<AudiobookChapter>, wholeMs: Long): Pair<Int, Long> {
        var left = wholeMs.coerceAtLeast(0L)
        chapters.forEachIndexed { i, chapter ->
            val length = chapter.durationMs.coerceAtLeast(0L)
            if (left < length || i == chapters.lastIndex) return i to left.coerceAtMost(length)
            left -= length
        }
        return 0 to 0L
    }

    /**
     * Where a position saved elsewhere (sync, backup) is here. [savedChapters] is how many chapters the
     * book had there (0 = not written down); the same number means the same division.
     */
    fun fromElsewhere(chapters: List<AudiobookChapter>, chapterIndex: Int, positionMs: Long, savedChapters: Int, savedWholeMs: Long): Pair<Int, Long> =
        if (savedChapters <= 0 || savedChapters == chapters.size || chapters.isEmpty()) {
            val chapter = chapterIndex.coerceIn(0, chapters.lastIndex.coerceAtLeast(0))
            val length = chapters.getOrNull(chapter)?.durationMs ?: 0L
            // An older version wrote no chapter count: a position past the chapter gives the difference away.
            if (length > 0L && positionMs > length + 1_000L) locate(chapters, whole(chapters, chapter, positionMs)) else chapter to positionMs
        } else {
            locate(chapters, savedWholeMs)
        }
}
