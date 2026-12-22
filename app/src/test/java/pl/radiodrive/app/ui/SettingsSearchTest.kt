package pl.radiodrive.app.ui

import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import pl.radiodrive.app.ui.screens.SettingsSearch
import pl.radiodrive.app.ui.screens.SettingsSection

class SettingsSearchTest {
    private fun first(query: String) = SettingsSearch.find(query).firstOrNull()?.title

    @Test
    fun findsByEverydayAndTechnicalWords() {
        assertEquals("Budzik", first("alarm"))
        assertEquals("Czarne tło", first("AMOLED"))
        assertEquals("Dźwięk bez żadnych zmian", first("bit-perfect"))
        assertEquals("Kopia zapasowa (plik JSON)", first("backup"))
        assertEquals("Praca w tle", first("bateria tle"))
    }

    @Test
    fun polishLettersAndCaseDoNotMatter() {
        assertEquals("Pełny dźwięk przy cichym słuchaniu", first("PELNY dzwiek"))
        assertEquals(SettingsSearch.find("głośność"), SettingsSearch.find("glosnosc"))
        assertTrue(SettingsSearch.find("głośność").isNotEmpty())
    }

    @Test
    fun emptyUnknownAndHidden() {
        assertTrue(SettingsSearch.find("  ").isEmpty())
        assertTrue(SettingsSearch.find("xyzabc").isEmpty())
        assertTrue(SettingsSearch.find("suszarka", setOf(SettingsSection.SALON)).isEmpty())
    }

    /** A renamed option would still be found, but not scrolled to. */
    @Test
    fun everyTitleIsOnAScreen() {
        val screens = File("src/main/java/pl/radiodrive/app/ui/screens").listFiles()!!
            .filter { it.name != "SettingsSearch.kt" }.joinToString("\n") { it.readText() }
        val missing = SettingsSearch.entries.map { it.title }.filter { "\"$it\"" !in screens }
        assertTrue("not on any settings screen: $missing", missing.isEmpty())
        assertEquals(SettingsSearch.entries.size, SettingsSearch.entries.distinctBy { it.title }.size)
    }
}
