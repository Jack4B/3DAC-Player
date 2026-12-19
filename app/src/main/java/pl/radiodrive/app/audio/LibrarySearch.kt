package pl.radiodrive.app.audio

import java.text.Normalizer
import java.util.Locale

/** Case- and Polish-diacritics-insensitive matching for Android Auto / voice search. */
object LibrarySearch {
    private val combiningMarks = Regex("\\p{Mn}+")
    private val spaces = Regex("\\s+")

    fun normalize(text: String): String {
        val lowered = text.lowercase(Locale.ROOT).replace('ł', 'l')
        return Normalizer.normalize(lowered, Normalizer.Form.NFD)
            .replace(combiningMarks, "")
            .replace(spaces, " ")
            .trim()
    }

    /** Every word of the (already normalized) query must appear in at least one of the fields. */
    fun matches(normalizedQuery: String, vararg fields: String): Boolean {
        if (normalizedQuery.isBlank()) return false
        val haystack = fields.joinToString(" ") { normalize(it) }
        return normalizedQuery.split(' ').all { it.isNotBlank() && haystack.contains(it) }
    }

    /**
     * Relevance of a match (0 = no match): the title equal to the query beats a title starting with it,
     * which beats all words in the title, which beats words spread over the other fields.
     */
    fun score(normalizedQuery: String, title: String, vararg others: String): Int {
        if (!matches(normalizedQuery, title, *others)) return 0
        val t = normalize(title)
        val words = normalizedQuery.split(' ').filter { it.isNotBlank() }
        return when {
            t == normalizedQuery -> 100
            t.startsWith(normalizedQuery) -> 80
            words.all { w -> t.split(' ').any { it.startsWith(w) } } -> 60
            words.all { t.contains(it) } -> 50
            else -> 30
        }
    }
}
