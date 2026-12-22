package pl.radiodrive.app.data

import java.net.URLDecoder
import pl.radiodrive.app.audio.LibrarySearch
import pl.radiodrive.app.model.Audiobook

/** A book's place in a series set by hand; a blank [series] takes it out of any. */
data class SeriesChoice(val series: String, val number: Float? = null)

/** What a title or a folder's name says about the series. */
data class SeriesPlace(val series: String, val number: Float)

data class SeriesVolume(val book: Audiobook, val number: Float?) {
    /** "tom 3", "tom 2.5", or blank when the number is not known. */
    val label: String get() = number?.let { "tom ${numberText(it)}" }.orEmpty()

    companion object {
        fun numberText(n: Float): String = if (n % 1f == 0f) n.toInt().toString() else n.toString()
    }
}

/** At least two volumes, in the order to listen to them. */
data class BookSeries(val key: String, val title: String, val volumes: List<SeriesVolume>)

/**
 * Series of audiobooks: "Wiedźmin, tom 3", "Krew elfów (Wiedźmin #3)", "Wiedźmin 03 - Krew elfów".
 * Worked out from the title (the album tag) and the folder's name; what the user set by hand wins.
 */
object AudiobookSeries {
    private const val MARK = """(?:tom|część|czesc|cz|księga|ksiega|vol|volume|part|book|nr|t(?=\s*\.))\s*\.?"""
    private const val NUMBER = """0*(\d{1,2}(?:[.,]5)?)(?![\d.,]*\d)"""
    private val opt = setOf(RegexOption.IGNORE_CASE)

    /** "Krew elfów (Wiedźmin, tom 3)", "Krew elfów [Wiedźmin #3]" */
    private val bracketed = Regex("""^(.*?)\s*[(\[]\s*([^()\[\]]*?)[\s,.:;–—-]*(?:\b$MARK\s*|#\s*)(?:$NUMBER|([ivx]{1,5})\b)\s*[)\]]\s*$""", opt)
    /** "Krew elfów (Wiedźmin 3)" */
    private val bracketedPlain = Regex("""^.+?\s*[(\[]\s*([^()\[\]]*?\p{L}{2}[^()\[\]]*?)\s+$NUMBER\s*[)\]]\s*$""", opt)
    /** "Wiedźmin, tom 3 - Krew elfów", "Wiedźmin #3" */
    private val marked = Regex("""^(.+?)[\s,.:;_–—(\[-]*(?:(?<![\p{L}\d])$MARK\s*|#\s*)(?:$NUMBER|([ivx]{1,5})(?![\p{L}\d])).*$""", opt)
    /** "Wiedźmin 03 - Krew elfów", "Wiedźmin 3" */
    private val plain = Regex("""^(.+?)[\s_–—-]+$NUMBER(?:\s*[-–—.:_]\s*\D.*)?$""", opt)
    /** "03 - Krew elfów": the series may be the folder above */
    private val numberFirst = Regex("""^(?:$MARK\s*)?$NUMBER\s*[-–—.:_)]\s*\D.*$""", opt)
    private val named = Regex("""(?:^|[\s.,(-])(?:cykl|seria|series)\b[\s:„"]+(.+)$""", opt)
    private val genericFolders = Regex("""audio|book|książ|ksiaz|download|pobrane|muzyka|music|sdcard""", opt)
    private val roman = mapOf(
        "i" to 1, "ii" to 2, "iii" to 3, "iv" to 4, "v" to 5, "vi" to 6, "vii" to 7, "viii" to 8, "ix" to 9, "x" to 10,
        "xi" to 11, "xii" to 12, "xiii" to 13, "xiv" to 14, "xv" to 15
    )

    /** The series in a title, e.g. of the album tag; null when there is no volume number in it. */
    fun detect(text: String, author: String = ""): SeriesPlace? {
        val t = withoutAuthor(text.replace('_', ' ').replace(Regex("\\s+"), " ").trim(), author)
        bracketed.matchEntire(t)?.let { m ->
            val (before, inside, digits, rom) = m.destructured
            place(inside.ifBlank { before }, digits, rom)?.let { return it }
        }
        bracketedPlain.matchEntire(t)?.let { m -> place(m.groupValues[1], m.groupValues[2], "")?.let { return it } }
        marked.matchEntire(t)?.let { m -> place(m.groupValues[1], m.groupValues[2], m.groupValues[3])?.let { return it } }
        plain.matchEntire(t)?.let { m -> place(m.groupValues[1], m.groupValues[2], "")?.let { return it } }
        return null
    }

    private fun place(rawSeries: String, digits: String, romanDigits: String): SeriesPlace? {
        val series = clean(rawSeries)
        if (series.count { it.isLetter() } < 2) return null
        val number = digits.replace(',', '.').toFloatOrNull() ?: roman[romanDigits.lowercase()]?.toFloat() ?: return null
        return SeriesPlace(series, number)
    }

    private fun clean(raw: String): String {
        val name = named.find(raw)?.groupValues?.get(1) ?: raw
        return name.trim { it.isWhitespace() || it in ",.:;-–—_([„”\"" }
    }

    /** "Andrzej Sapkowski - Wiedźmin 3" without the author in front. */
    private fun withoutAuthor(text: String, author: String): String {
        if (author.length < 3 || author.any { it.isDigit() } || !text.startsWith(author, ignoreCase = true)) return text
        val rest = text.substring(author.length)
        return if (Regex("""^\s*[-–—:_].*""").matches(rest)) rest.trimStart(' ', '-', '–', '—', ':', '_') else text
    }

    /** The folder (or file) a book was read from, out of its document id. */
    internal fun folderName(bookId: String): String = runCatching {
        val path = URLDecoder.decode(bookId.substringAfterLast('/'), "UTF-8")
        val name = path.substringAfterLast('/').substringAfterLast(':')
        if (bookId.startsWith("book_file:")) name.substringBeforeLast('.') else name
    }.getOrDefault("")

    fun placeOf(book: Audiobook, choices: Map<String, SeriesChoice> = emptyMap()): SeriesPlace? {
        choices[book.id]?.let { c -> return if (c.series.isBlank() || c.number == null) null else SeriesPlace(c.series, c.number) }
        val folder = folderName(book.id)
        return detect(book.title, book.author) ?: detect(folder, book.author) ?: fromParent(book, folder)
    }

    /** "03 - Krew elfów" inside a chosen folder "Wiedźmin". */
    private fun fromParent(book: Audiobook, folder: String): SeriesPlace? {
        val parent = book.rootFolderName
        if (parent.isBlank() || genericFolders.containsMatchIn(parent)) return null
        val number = (numberFirst.matchEntire(folder) ?: numberFirst.matchEntire(book.title))?.groupValues?.get(1) ?: return null
        return place(parent, number, "")
    }

    private fun keyOf(series: String): String = LibrarySearch.normalize(series).replace(Regex("[^\\p{L}\\d]+"), " ").trim()

    private fun authorWords(author: String): Set<String> {
        val a = LibrarySearch.normalize(author)
        if (a.isBlank() || a == "autor nieznany" || a == "nieznany autor") return emptySet()
        return a.split(Regex("[^\\p{L}]+")).filter { it.length >= 3 }.toSet()
    }

    private class Entry(val book: Audiobook, val series: String, val number: Float?, val byHand: Boolean)

    fun all(books: List<Audiobook>, choices: Map<String, SeriesChoice> = emptyMap()): List<BookSeries> {
        val entries = books.mapNotNull { b ->
            val c = choices[b.id]
            if (c != null) {
                if (c.series.isBlank()) null else Entry(b, c.series.trim(), c.number, byHand = true)
            } else placeOf(b)?.let { Entry(b, it.series, it.number, byHand = false) }
        }
        return entries.groupBy { keyOf(it.series) }.filterKeys { it.isNotBlank() }.flatMap { (key, list) ->
            sameAuthor(list).mapIndexedNotNull { i, group ->
                val enough = group.size >= 2 && (group.any { it.byHand } || group.mapNotNull { it.number }.distinct().size >= 2)
                if (!enough) return@mapIndexedNotNull null
                BookSeries(
                    key = if (i == 0) key else "$key#$i",
                    // a name typed by hand first, else the one most volumes have
                    title = (group.filter { it.byHand }.ifEmpty { group }).groupingBy { it.series }.eachCount().maxBy { it.value }.key,
                    volumes = group.sortedWith(compareBy({ it.number ?: Float.MAX_VALUE }, { it.book.title.lowercase() }))
                        .map { SeriesVolume(it.book, it.number) }
                )
            }
        }.sortedBy { it.title.lowercase() }
    }

    /** "Opowiadania, tom 1" by two people are two series; an unknown author fits any. */
    private fun sameAuthor(list: List<Entry>): List<List<Entry>> {
        val groups = mutableListOf<Pair<MutableSet<String>, MutableList<Entry>>>()
        for (e in list.sortedByDescending { it.byHand }) {
            val words = authorWords(e.book.author)
            val fits = groups.firstOrNull { (known, _) -> e.byHand || words.isEmpty() || known.isEmpty() || known.any { it in words } }
            if (fits == null) groups += words.toMutableSet() to mutableListOf(e) else { fits.first += words; fits.second += e }
        }
        return groups.map { it.second }
    }

    fun seriesOf(bookId: String, all: List<BookSeries>): BookSeries? = all.firstOrNull { s -> s.volumes.any { it.book.id == bookId } }

    /** What to listen to after [bookId]: the next volume not finished yet. */
    fun next(bookId: String, all: List<BookSeries>): SeriesVolume? {
        val volumes = seriesOf(bookId, all)?.volumes ?: return null
        val at = volumes.indexOfFirst { it.book.id == bookId }
        return volumes.drop(at + 1).firstOrNull { !it.book.isCompleted && it.book.chapters.isNotEmpty() }
    }

    /**
     * The book to offer first: the one being listened to (or last), and after its end the next volume.
     * The volume is null when the book is offered for another reason.
     */
    fun featured(books: List<Audiobook>, current: Audiobook?, all: List<BookSeries>): Pair<Audiobook, SeriesVolume?>? {
        val last = current ?: books.filter { it.lastPlayedAtMs > 0L }.maxByOrNull { it.lastPlayedAtMs }
        if (last?.isCompleted == true) next(last.id, all)?.let { return it.book to it }
        val book = current
            ?: books.filter { it.isStarted }.maxByOrNull { it.lastPlayedAtMs }
            ?: books.firstOrNull { !it.isCompleted }
        return book?.let { it to null }
    }

    /** Keeps each series together, in order, where its first book was; other books stay in place. */
    fun together(books: List<Audiobook>, all: List<BookSeries>): List<Audiobook> {
        val byId = books.associateBy { it.id }
        val done = mutableSetOf<String>()
        return books.flatMap { b ->
            if (b.id in done) return@flatMap emptyList()
            val group = seriesOf(b.id, all)?.volumes?.mapNotNull { byId[it.book.id] } ?: listOf(b)
            done += group.map { it.id }
            group
        }
    }
}
