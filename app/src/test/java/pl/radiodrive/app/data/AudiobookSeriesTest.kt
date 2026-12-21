package pl.radiodrive.app.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import pl.radiodrive.app.model.Audiobook
import pl.radiodrive.app.model.AudiobookChapter

class AudiobookSeriesTest {
    private fun book(title: String, author: String = "Andrzej Sapkowski", id: String = "book:$title", done: Boolean = false, root: String = "Audiobooki") =
        Audiobook(id, title, author, "root", root, chapters = listOf(AudiobookChapter("u$title", id, "1", 0, 60_000L)), isCompleted = done)

    private fun detect(text: String, author: String = "") = AudiobookSeries.detect(text, author)?.let { it.series to it.number }

    @Test
    fun volumeIsReadFromCommonTitles() {
        assertEquals("Wiedźmin" to 3f, detect("Wiedźmin, tom 3 - Krew elfów"))
        assertEquals("Wiedźmin" to 3f, detect("Wiedźmin. Tom 3. Krew elfów"))
        assertEquals("Wiedźmin" to 3f, detect("Krew elfów (Wiedźmin, tom 3)"))
        assertEquals("Wiedźmin" to 3f, detect("Krew elfów (Wiedźmin #3)"))
        assertEquals("Wiedźmin" to 3f, detect("Krew elfów [Wiedźmin 3]"))
        assertEquals("Wiedźmin" to 3f, detect("Wiedźmin 03 - Krew elfów"))
        assertEquals("Wiedźmin" to 3f, detect("Wiedźmin_03_Krew elfów".replace("_Krew", " - Krew")))
        assertEquals("Wiedźmin" to 3f, detect("Wiedźmin 3"))
        assertEquals("Wiedźmin" to 3f, detect("Krew elfów. Cykl Wiedźmin. Tom 3"))
        assertEquals("Krew elfów" to 2f, detect("Krew elfów (cz. 2)"))
        assertEquals("Diuna" to 4f, detect("Diuna tom IV"))
        assertEquals("Achaja" to 2f, detect("Achaja T. 2"))
        assertEquals("Mroczna Wieża" to 4.5f, detect("Mroczna Wieża 4.5 - Wiatr przez dziurkę od klucza"))
        assertEquals("Wiedźmin" to 3f, detect("Andrzej Sapkowski - Wiedźmin 3 - Krew elfów", "Andrzej Sapkowski"))
    }

    @Test
    fun ordinaryTitlesHaveNoVolume() {
        listOf("Rok 1984", "1984", "Lalka", "Paragraf 22b", "Trzej muszkieterowie", "20 000 mil podmorskiej żeglugi", "03 - Krew elfów", "Tom Sawyer", "Wojna 1939 - 1945")
            .forEach { assertNull(it, detect(it)) }
    }

    @Test
    fun volumesComeTogetherInOrder() {
        val books = listOf(book("Wiedźmin 10 - Sezon burz"), book("Lalka", "Bolesław Prus"), book("Wiedźmin 2 - Miecz przeznaczenia"), book("Ostatnie życzenie (Wiedźmin, tom 1)"))
        val all = AudiobookSeries.all(books)
        assertEquals(listOf("Wiedźmin"), all.map { it.title })
        assertEquals(listOf(1f, 2f, 10f), all.single().volumes.map { it.number })
        assertEquals("tom 10", all.single().volumes.last().label)
        val together = AudiobookSeries.together(books, all).map { it.title }
        assertEquals(listOf("Ostatnie życzenie (Wiedźmin, tom 1)", "Wiedźmin 2 - Miecz przeznaczenia", "Wiedźmin 10 - Sezon burz", "Lalka"), together)
    }

    @Test
    fun oneVolumeIsNoSeriesAndAuthorsAreNotMixed() {
        assertTrue(AudiobookSeries.all(listOf(book("Diuna 1", "Frank Herbert"))).isEmpty())
        val mixed = listOf(book("Opowiadania tom 1", "Stanisław Lem"), book("Opowiadania tom 2", "Marek Hłasko", id = "b2"))
        assertTrue(AudiobookSeries.all(mixed).isEmpty())
        // the same volume twice is not a series either
        assertTrue(AudiobookSeries.all(listOf(book("Diuna 1", id = "a"), book("Diuna 1", id = "b"))).isEmpty())
    }

    @Test
    fun folderNameHelpsWhenTheTagDoesNot() {
        fun id(folder: String) = "book:content://x/tree/primary%3AAudio/document/primary%3AAudio%2F" + java.net.URLEncoder.encode(folder, "UTF-8").replace("+", "%20")
        val a = book("Ostatnie życzenie", id = id("Wiedźmin 01 - Ostatnie życzenie"))
        val b = book("Miecz przeznaczenia", id = id("Wiedźmin 02 - Miecz przeznaczenia"))
        assertEquals("Wiedźmin 01 - Ostatnie życzenie", AudiobookSeries.folderName(a.id))
        assertEquals(listOf(a, b), AudiobookSeries.all(listOf(b, a)).single().volumes.map { it.book })
        // numbered folders inside a chosen folder with the series' name
        val c = book("Krew elfów", id = id("03 - Krew elfów"), root = "Wiedźmin")
        assertEquals(SeriesPlace("Wiedźmin", 3f), AudiobookSeries.placeOf(c))
        assertNull(AudiobookSeries.placeOf(c.copy(rootFolderName = "Moje audiobooki")))
    }

    @Test
    fun choiceMadeByHandWins() {
        val a = book("Krew elfów", id = "a")
        val b = book("Czas pogardy", id = "b", author = "")
        val wrong = book("Apollo 13", id = "c")
        val wrong2 = book("Apollo 11", id = "d")
        val choices = mapOf("a" to SeriesChoice("Wiedźmin", 3f), "b" to SeriesChoice("wiedzmin", 4f), "c" to SeriesChoice(""))
        val all = AudiobookSeries.all(listOf(b, a, wrong, wrong2), choices)
        assertEquals(listOf("a", "b"), all.single().volumes.map { it.book.id })
        assertNull(AudiobookSeries.placeOf(wrong, choices))
        val saved = ExtrasSettings.decode(ExtrasSettings(bookSeries = choices + ("e" to SeriesChoice("Diuna"))).encode())
        assertEquals(choices + ("e" to SeriesChoice("Diuna")), saved.bookSeries)
    }

    @Test
    fun nextVolumeSkipsFinishedOnes() {
        val v1 = book("Diuna 1", done = true)
        val v2 = book("Diuna 2", done = true)
        val v3 = book("Diuna 3")
        val all = AudiobookSeries.all(listOf(v3, v2, v1))
        assertEquals(v3, AudiobookSeries.next(v1.id, all)?.book)
        assertNull(AudiobookSeries.next(v3.id, all))
        assertNull(AudiobookSeries.next("inna", all))
    }

    @Test
    fun afterTheEndTheNextVolumeIsOffered() {
        val v1 = book("Diuna 1", done = true).copy(lastPlayedAtMs = 9)
        val v2 = book("Diuna 2")
        val other = book("Lalka").copy(lastPlayedAtMs = 5, currentPositionMs = 1_000)
        val books = listOf(other, v2, v1)
        val all = AudiobookSeries.all(books)
        assertEquals(v2 to 2f, AudiobookSeries.featured(books, null, all)?.let { it.first to it.second?.number })
        assertEquals(v2, AudiobookSeries.featured(books, v1, all)?.first)
        // the book being listened to stays first, and so does a finished one without a next volume
        assertEquals(other to null, AudiobookSeries.featured(books, other, all))
        assertEquals(v1 to null, AudiobookSeries.featured(books, v1, emptyList()))
        assertNull(AudiobookSeries.featured(emptyList(), null, emptyList()))
    }

    @Test
    fun shelfHasASectionForEachSeries() {
        val books = listOf(book("Diuna 2"), book("Lalka"), book("Diuna 1"))
        val sections = AudiobookLibraryOrganizer.groupBySeries(books, AudiobookSeries.all(books))
        assertEquals(listOf("Diuna" to listOf("Diuna 1", "Diuna 2"), "Poza cyklami" to listOf("Lalka")), sections.map { s -> s.author to s.books.map { it.title } })
        // a search that shows one volume still shows it under its series
        assertEquals(listOf("Diuna"), AudiobookLibraryOrganizer.groupBySeries(books.take(1), AudiobookSeries.all(books)).map { it.author })
        assertTrue(AudiobookLibraryOrganizer.groupBySeries(books, emptyList()).isEmpty())
    }
}
