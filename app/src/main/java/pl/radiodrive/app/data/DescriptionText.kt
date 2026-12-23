package pl.radiodrive.app.data

/** An episode's description as text to read: paragraphs and lists kept, tags and entities gone. */
object DescriptionText {
    private const val MAX_CHARS = 12_000
    /** With the blank space before it, so a list keeps together with the line that announces it. */
    private val LIST_ITEM = Regex("\\s*(<[uo]l\\b[^>]*>\\s*)*<li\\b[^>]*>", RegexOption.IGNORE_CASE)
    private val LINE_BREAK = Regex("<br\\b[^>]*>|</(tr|h\\d)>", RegexOption.IGNORE_CASE)
    private val PARAGRAPH = Regex("</(p|div|ul|ol)>", RegexOption.IGNORE_CASE)
    private val HTML = Regex("</?(p|br|div|ul|ol|li|a|b|i|em|strong|span|h\\d)\\b[^>]*>", RegexOption.IGNORE_CASE)
    private val TAG = Regex("</?[a-zA-Z][^>]*>|<!--.*?-->", RegexOption.DOT_MATCHES_ALL)
    private val ENTITY = Regex("&(#x?[0-9a-fA-F]{1,6}|[a-zA-Z]{2,8});")
    private val SPACES = Regex("[ \\t\\u00a0]+")
    private val EMPTY_LINES = Regex("\\n{3,}")
    private val LINK = Regex("https?://[^\\s<>\"„”]+")
    private val NAMED = mapOf(
        "amp" to "&", "lt" to "<", "gt" to ">", "quot" to "\"", "apos" to "'", "nbsp" to " ", "ndash" to "–", "mdash" to "—",
        "bdquo" to "„", "rdquo" to "”", "ldquo" to "“", "lsquo" to "‘", "rsquo" to "’", "hellip" to "…", "bull" to "•", "oacute" to "ó", "Oacute" to "Ó"
    )

    fun plain(raw: String): String {
        // in HTML a new line in the source means nothing, in plain text it does
        val source = if (HTML.containsMatchIn(raw)) raw.replace('\r', ' ').replace('\n', ' ') else raw.replace("\r\n", "\n")
        val text = source.replace(LINE_BREAK, "\n").replace(PARAGRAPH, "\n\n").replace(LIST_ITEM, "\n• ").replace(TAG, "")
        return ENTITY.replace(text) { entity(it.groupValues[1]) ?: it.value }
            .lineSequence().joinToString("\n") { it.replace(SPACES, " ").trim() }
            .replace(EMPTY_LINES, "\n\n").trim().take(MAX_CHARS)
    }

    /** Feeds repeat the description in several fields, some of them cut. */
    fun longest(vararg raw: String): String = raw.map { plain(it) }.maxByOrNull { it.length }.orEmpty()

    /** Where the links are, without the punctuation that follows them. */
    fun links(text: String): List<IntRange> = LINK.findAll(text).map { m ->
        m.range.first..(m.range.first + m.value.trimEnd('.', ',', ';', ':', ')', '!', '?').length - 1)
    }.toList()

    private fun entity(name: String): String? {
        if (!name.startsWith("#")) return NAMED[name]
        val hex = name.startsWith("#x", ignoreCase = true)
        val code = (if (hex) name.drop(2) else name.drop(1)).toIntOrNull(if (hex) 16 else 10) ?: return null
        return if (Character.isValidCodePoint(code) && code > 0) String(Character.toChars(code)) else null
    }
}
