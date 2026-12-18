package pl.radiodrive.app.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import pl.radiodrive.app.model.Audiobook
import pl.radiodrive.app.model.AudiobookChapter
import pl.radiodrive.app.model.AudiobookFilter
import pl.radiodrive.app.model.AudiobookSortOrder

class AudiobookOrganizerAndStationsTest {

    private fun sampleBook(
        id: String,
        title: String,
        author: String,
        durationMs: Long = 3_600_000L,
        posMs: Long = 0L,
        lastPlayedAtMs: Long = 0L,
        completed: Boolean = false
    ) = Audiobook(
        id = id,
        title = title,
        author = author,
        rootFolderUri = "content://books",
        rootFolderName = "Książki",
        chapters = listOf(AudiobookChapter("content://$id/1", id, "Rozdział 1", 0, durationMs)),
        currentPositionMs = posMs,
        lastPlayedAtMs = lastPlayedAtMs,
        isCompleted = completed
    )

    @Test
    fun sortsByAuthorAndGroupsIntoAlphabeticalAuthorSections() {
        val books = listOf(
            sampleBook("1", "Ostatnie życzenie", "Andrzej Sapkowski"),
            sampleBook("2", "Lalka", "Bolesław Prus"),
            sampleBook("3", "Chrzest ognia", "Andrzej Sapkowski"),
            sampleBook("4", "Bez autora", "")
        )

        val sorted = AudiobookLibraryOrganizer.filterAndSort(books, "", AudiobookFilter.ALL, AudiobookSortOrder.AUTHOR_ASC)
        assertEquals(listOf("3", "1", "2", "4"), sorted.map { it.id })

        val sections = AudiobookLibraryOrganizer.groupByAuthor(sorted)
        assertEquals(3, sections.size)
        assertEquals("Andrzej Sapkowski", sections[0].author)
        assertEquals(listOf("Chrzest ognia", "Ostatnie życzenie"), sections[0].books.map { it.title })
        assertEquals("Bolesław Prus", sections[1].author)
        assertEquals("Nieznany autor", sections[2].author)
    }

    @Test
    fun sortsByRecentDurationAndProgressCorrectly() {
        val b1 = sampleBook("1", "Krótka", "Autor A", durationMs = 1_000_000L, posMs = 800_000L, lastPlayedAtMs = 100L)
        val b2 = sampleBook("2", "Długa", "Autor B", durationMs = 9_000_000L, posMs = 100_000L, lastPlayedAtMs = 500L)

        assertEquals(listOf("2", "1"), AudiobookLibraryOrganizer.filterAndSort(listOf(b1, b2), "", AudiobookFilter.ALL, AudiobookSortOrder.RECENT).map { it.id })
        assertEquals(listOf("2", "1"), AudiobookLibraryOrganizer.filterAndSort(listOf(b1, b2), "", AudiobookFilter.ALL, AudiobookSortOrder.DURATION_DESC).map { it.id })
        assertEquals(listOf("1", "2"), AudiobookLibraryOrganizer.filterAndSort(listOf(b1, b2), "", AudiobookFilter.ALL, AudiobookSortOrder.PROGRESS_DESC).map { it.id })
    }

    @Test
    fun bookInfoCleanerStripsAudiobookNoiseAndHtml() {
        assertEquals("Wiedźmin - Miecz przeznaczenia", BookInfoRepository.cleanBookTitleForSearch("Wiedźmin - Miecz przeznaczenia (Audiobook PL) [mp3]"))
        assertEquals("Powieść fantasy o łowcy potworów.", BookInfoRepository.stripHtml("<p>Powieść <b>fantasy</b>&nbsp;o łowcy potworów.</p>"))
    }

    @Test
    fun defaultStationsCanBeHiddenAndRestoredCleanly() {
        val hidden = setOf("radio_zet", "tok_fm")
        val resolved = DefaultStations.resolveStations("", emptyList(), hiddenDefaultIds = hidden)
        assertFalse(resolved.any { it.id == "radio_zet" || it.id == "tok_fm" })
        assertTrue(resolved.any { it.id == DefaultStations.RADIO_357_ID })
        assertEquals(DefaultStations.list.size - 2, resolved.size)

        val restored = DefaultStations.resolveStations("", emptyList(), hiddenDefaultIds = emptySet())
        assertEquals(DefaultStations.list.size, restored.size)
    }
}
