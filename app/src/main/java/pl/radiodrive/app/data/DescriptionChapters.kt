package pl.radiodrive.app.data

/**
 * Chapters a creator typed into the episode's description, one per line:
 * "00:00 Wstęp", "02:11 - Czy flipper…", "• 1:02:03 | Pytania", "(12:30) Temat".
 *
 * The time has to open the line, so "nowy odcinek w poniedziałek o 17:00" is not a chapter, and
 * there must be a few of them in order, so one time mentioned in passing is not a chapter list.
 */
object DescriptionChapters {
    private const val MIN_CHAPTERS = 3
    /** A list starts at the beginning of the episode; "18:00 kolacja, 19:00 koncert" is a timetable. */
    private const val FIRST_BY_MS = 10 * 60_000L
    private const val MAX_TITLE = 120

    private val BLOCK_TAGS = Regex("""(?i)<\s*/?\s*(?:br|p|li|ul|ol|div|tr|h[1-6])\b[^>]*>""")
    private val TAGS = Regex("<[^>]+>")
    /** "(00:00) Intro (02:11) Temat" on one line: each bracketed time opens a new one. */
    private val BRACKETED = Regex("""(?=[(\[](?:\d{1,2}:)?\d{1,2}:\d{2}[)\]])""")
    private const val TIME = """(?:\d{1,2}:)?\d{1,2}:\d{2}"""
    private val LINE = Regex("""^[^\p{L}\p{N}]{0,8}($TIME)(?![\d:])[)\]]?(?:\s*[-–—]\s*$TIME(?![\d:]))?[\s\-–—|:.•)\]]*(.*)$""")

    /** [raw] is the untouched description (line breaks matter; HTML is fine). [durationMs] 0 = unknown. */
    fun parse(raw: String, durationMs: Long = 0L): List<PodcastChapter> {
        if (!raw.contains(':')) return emptyList()
        val text = raw.replace(BLOCK_TAGS, "\n").replace(TAGS, "")
            .replace("&nbsp;", " ").replace("&amp;", "&").replace("&quot;", "\"").replace("&#39;", "'")
            .replace(BRACKETED, "\n")
        val found = text.lineSequence().mapNotNull { line ->
            val m = LINE.find(line.trim()) ?: return@mapNotNull null
            val start = timeMs(m.groupValues[1]) ?: return@mapNotNull null
            PodcastChapter(start, m.groupValues[2].trim().take(MAX_TITLE))
        }.toList()
        if (found.size < MIN_CHAPTERS || found.first().startMs > FIRST_BY_MS) return emptyList()
        // In order, apart from an odd typo; a list that jumps back and forth is something else.
        val ordered = mutableListOf<PodcastChapter>()
        for (c in found) {
            if (durationMs > 0L && c.startMs >= durationMs) continue
            if (ordered.isEmpty() || c.startMs > ordered.last().startMs) ordered += c
        }
        if (ordered.size < MIN_CHAPTERS || ordered.size * 4 < found.size * 3) return emptyList()
        return PodcastCodec.tidyChapters(ordered)
    }

    private fun timeMs(s: String): Long? {
        val p = s.split(':').map { it.toLong() }
        if (p.last() > 59 || (p.size == 3 && p[1] > 59)) return null
        return p.fold(0L) { acc, v -> acc * 60 + v } * 1000L
    }
}
