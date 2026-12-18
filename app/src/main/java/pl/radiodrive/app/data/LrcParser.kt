package pl.radiodrive.app.data

data class LyricLine(
    val timeMs: Long,
    val text: String
)

/**
 * Pure Kotlin parser for time-synced LRC files and Radio ICY "Artist - Title" strings.
 */
object LrcParser {

    private val TIME_TAG_REGEX = Regex("""\[(\d{1,3}):(\d{2})(?:[.:](\d{1,3}))?]""")
    private val NOISE_BRACKETS_REGEX = Regex(
        """\s*[\(\[](?:official\s+video|official\s+audio|lyrics?|radio\s+edit|remaster(?:ed)?(?:\s+\d{4})?|hd|hq|feat\.?[^)\]]*|ft\.?[^)\]]*)[\)\]]""",
        RegexOption.IGNORE_CASE
    )

    fun parseLrc(rawLrc: String): List<LyricLine> {
        if (rawLrc.isBlank()) return emptyList()
        val result = mutableListOf<LyricLine>()

        rawLrc.lineSequence().forEach { rawLine ->
            val line = rawLine.trim()
            if (line.isEmpty()) return@forEach

            val matches = TIME_TAG_REGEX.findAll(line).toList()
            if (matches.isEmpty()) return@forEach

            val lyricText = TIME_TAG_REGEX.replace(line, "").trim()
            if (lyricText.isEmpty()) return@forEach

            for (m in matches) {
                val min = m.groupValues[1].toLongOrNull() ?: continue
                val sec = m.groupValues[2].toLongOrNull() ?: continue
                val fracRaw = m.groupValues[3]
                val msPart = when (fracRaw.length) {
                    0 -> 0L
                    1 -> (fracRaw.toLongOrNull() ?: 0L) * 100L
                    2 -> (fracRaw.toLongOrNull() ?: 0L) * 10L
                    else -> fracRaw.take(3).toLongOrNull() ?: 0L
                }
                val totalMs = min * 60_000L + sec * 1_000L + msPart
                result.add(LyricLine(timeMs = totalMs, text = lyricText))
            }
        }

        return result.sortedBy { it.timeMs }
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

        val separators = listOf(" - ", " — ", " – ", " : ")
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
