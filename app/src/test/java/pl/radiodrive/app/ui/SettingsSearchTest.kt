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
        assertEquals("Kopia zapasowa", first("backup"))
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

    @Test
    fun oldNamesStillLeadToTheRenamedOptions() {
        assertEquals("Graj po połączeniu z autem", first("auto-start po połączeniu Bluetooth"))
        assertEquals("Zakładka po zgaszeniu silnika", first("auto-postój"))
        assertEquals("Cofanie i pauza radia", first("timeshift"))
        assertEquals("ListenBrainz", first("scrobbling"))
        assertEquals(SettingsSection.ALARM, SettingsSearch.find("budzik").first().section)
    }

    /** The search opens "Zaawansowane" by [SettingsSearch.Entry.advanced], so it must match where the option is. */
    @Test
    fun advancedMeansInsideTheClosedPart() {
        val pages = mapOf(
            SettingsSection.AUDIO to "SettingsAudio", SettingsSection.RADIO to "SettingsRadio",
            SettingsSection.LIBRARY to "SettingsLibrary", SettingsSection.CAR_BATTERY to "SettingsCarBattery"
        )
        pages.forEach { (section, file) ->
            val source = File("src/main/java/pl/radiodrive/app/ui/screens/$file.kt").readText()
            val advancedFrom = source.indexOf("    SettingsAdvanced(")
            assertTrue(file, advancedFrom > 0)
            SettingsSearch.entries.filter { it.section == section }.forEach {
                assertEquals(it.title, source.indexOf("\"${it.title}\"") > advancedFrom, it.advanced)
            }
        }
        assertTrue(SettingsSearch.entries.filter { it.section !in pages }.none { it.advanced })
        assertTrue(SettingsSearch.isAdvanced("Shizuku"))
        assertTrue(!SettingsSearch.isAdvanced("Budzik") && !SettingsSearch.isAdvanced(null))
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
