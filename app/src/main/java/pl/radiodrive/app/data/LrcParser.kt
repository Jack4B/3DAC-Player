package pl.radiodrive.app.data

data class LyricLine(
    val timeMs: Long,
    val text: String,
    /** When each word is sung; empty when the file has only the times of whole lines. */
    val words: List<LyricWord> = emptyList()
)

/** A word begins at [timeMs] and at the character [start] of its line. */
data class LyricWord(val timeMs: Long, val start: Int)

/**
 * Pure Kotlin parser for time-synced LRC files and Radio ICY "Artist - Title" strings.
 */
object LrcParser {

    private val TIME_TAG_REGEX = Regex("""\[(\d{1,3}):(\d{2})(?:[.:](\d{1,3}))?]""")
    /** Times of single words ("enhanced LRC"): <01:02.50> */
    private val WORD_TAG_REGEX = Regex("""<(\d{1,3}):(\d{2})(?:[.:](\d{1,3}))?>""")
    private val NOISE_BRACKETS_REGEX = Regex(
        """\s*[\(\[](?:official\s+video|official\s+audio|lyrics?|radio\s+edit|remaster(?:ed)?(?:\s+\d{4})?|hd|hq|feat\.?[^)\]]*|ft\.?[^)\]]*)[\)\]]""",
        RegexOption.IGNORE_CASE
    )

    /** The words can be moved this far either way. */
    const val MAX_OFFSET_MS = 15_000
    const val OFFSET_STEP_MS = 500

    /** Every line and word [offsetMs] later (earlier when negative). */
    fun shift(lines: List<LyricLine>, offsetMs: Int): List<LyricLine> =
        if (offsetMs == 0) lines
        else lines.map { l ->
            l.copy(timeMs = (l.timeMs + offsetMs).coerceAtLeast(0L), words = l.words.map { it.copy(timeMs = (it.timeMs + offsetMs).coerceAtLeast(0L)) })
        }

    fun parseLrc(rawLrc: String): List<LyricLine> {
        if (rawLrc.isBlank()) return emptyList()
        val result = mutableListOf<LyricLine>()

        rawLrc.lineSequence().forEach { rawLine ->
            val line = rawLine.trim()
            if (line.isEmpty()) return@forEach

            val matches = TIME_TAG_REGEX.findAll(line).toList()
            if (matches.isEmpty()) return@forEach

            val (lyricText, words) = splitWords(TIME_TAG_REGEX.replace(line, ""))
            if (lyricText.isEmpty()) return@forEach

            for (m in matches) {
                // a line repeated at several times has word times for the first one only
                result.add(LyricLine(timeMs = timeOf(m) ?: continue, text = lyricText, words = if (matches.size == 1) words else emptyList()))
            }
        }

        return result.sortedBy { it.timeMs }
    }

    private fun timeOf(m: MatchResult): Long? {
        val min = m.groupValues[1].toLongOrNull() ?: return null
        val sec = m.groupValues[2].toLongOrNull() ?: return null
        val fracRaw = m.groupValues[3]
        val msPart = when (fracRaw.length) {
            0 -> 0L
            1 -> (fracRaw.toLongOrNull() ?: 0L) * 100L
            2 -> (fracRaw.toLongOrNull() ?: 0L) * 10L
            else -> fracRaw.take(3).toLongOrNull() ?: 0L
        }
        return min * 60_000L + sec * 1_000L + msPart
    }

    /** The line without the times of words, and where each of them begins. */
    private fun splitWords(raw: String): Pair<String, List<LyricWord>> {
        val tags = WORD_TAG_REGEX.findAll(raw).toList()
        if (tags.isEmpty()) return raw.trim() to emptyList()
        val text = StringBuilder()
        val words = mutableListOf<LyricWord>()
        fun append(part: String) {
            // tags stand between spaces: do not leave two in a row
            text.append(if (text.isEmpty() || text.last() == ' ') part.trimStart() else part)
        }
        append(raw.substring(0, tags.first().range.first))
        tags.forEachIndexed { i, tag ->
            val part = raw.substring(tag.range.last + 1, tags.getOrNull(i + 1)?.range?.first ?: raw.length)
            // the last tag often marks only the end of the line
            if (part.isBlank()) { append(part); return@forEachIndexed }
            if (part.first() == ' ' && text.isNotEmpty() && text.last() != ' ') text.append(' ')
            timeOf(tag)?.let { words += LyricWord(it, text.length) }
            append(part.trimStart())
        }
        return text.toString().trimEnd() to words
    }

    /** How many characters of [line] have been sung by [positionMs]: all of them when only the line has a time. */
    fun sungChars(line: LyricLine, positionMs: Long): Int {
        if (line.words.isEmpty()) return line.text.length
        val next = line.words.indexOfFirst { it.timeMs > positionMs }
        return if (next < 0) line.text.length else line.words[next].start
    }

    /**
     * Returns the index of the currently active synced lyric line for [positionMs],
     * or -1 if playback hasn't reached the first line yet.
     */
    fun activeLineIndex(lines: List<LyricLine>, positionMs: Long): Int {
        if (lines.isEmpty() || positionMs < lines.first().timeMs) return -1
        var low = 0
        var high = lines.lastIndex
        var ans = 0
        while (low <= high) {
            val mid = (low + high) ushr 1
            if (lines[mid].timeMs <= positionMs) {
                ans = mid
                low = mid + 1
            } else {
                high = mid - 1
            }
        }
        return ans
    }

    /**
     * Splits a live Radio ICY title like "Dawid Podsiadło - Małomiasteczkowy (Radio Edit)"
     * or cleans a local track's artist + title into clean (artist, title) search terms.
     */
    fun parseArtistAndTitle(rawTitle: String, fallbackArtist: String = ""): Pair<String, String> {
        val cleanedRaw = NOISE_BRACKETS_REGEX.replace(rawTitle.trim(), "").trim()
        val cleanedFallback = fallbackArtist.trim()
            .takeIf { !it.equals("Nieznany wykonawca", ignoreCase = true) }
            .orEmpty()

        val separators = listOf(" - ", " — ", " – ", " : ", " · ")
        if (cleanedFallback.isBlank()) {
            for (sep in separators) {
                val idx = cleanedRaw.indexOf(sep)
                if (idx > 0 && idx + sep.length < cleanedRaw.length) {
                    val left = cleanedRaw.substring(0, idx).trim()
                    val right = cleanedRaw.substring(idx + sep.length).trim()
                    if (left.isNotBlank() && right.isNotBlank()) {
                        return left to right
                    }
                }
            }
        }
        return cleanedFallback to cleanedRaw
    }
}
