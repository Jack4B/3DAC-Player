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
}
