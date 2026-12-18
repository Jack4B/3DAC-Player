package pl.radiodrive.app.audio

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class LibrarySearchTest {
    @Test
    fun normalizeStripsPolishDiacriticsAndCase() {
        assertEquals("zazolc gesla jazn", LibrarySearch.normalize("  Zażółć   GĘŚLĄ jaźń "))
        assertEquals("lodz", LibrarySearch.normalize("Łódź"))
    }

    @Test
    fun allQueryWordsMustMatchAcrossFields() {
        val q = LibrarySearch.normalize("radio nowy")
        assertTrue(LibrarySearch.matches(q, "Radio Nowy Świat", "RNS"))
        assertTrue(LibrarySearch.matches(LibrarySearch.normalize("sapkowski wiedzmin"), "Wiedźmin: Ostatnie życzenie", "Andrzej Sapkowski"))
        assertFalse(LibrarySearch.matches(q, "Radio 357", "357"))
        assertFalse(LibrarySearch.matches("", "anything"))
    }
}
