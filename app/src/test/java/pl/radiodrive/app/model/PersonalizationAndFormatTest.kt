package pl.radiodrive.app.model

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import pl.radiodrive.app.ui.screens.formatCacheSize

class PersonalizationAndFormatTest {

    @Test
    fun parseOrderRestoresCustomSequenceAndAppendsMissingTabs() {
        val parsed = MainTab.parseOrder("audiobooks,radio")
        assertEquals(listOf(MainTab.AUDIOBOOKS, MainTab.RADIO, MainTab.HOME, MainTab.MUSIC, MainTab.PODCASTS), parsed)
    }

    @Test
    fun parseOrderHandlesDuplicatesUnknownTokensAndBlankInput() {
        assertEquals(MainTab.defaultOrder, MainTab.parseOrder(""))
        assertEquals(
            listOf(MainTab.MUSIC, MainTab.AUDIOBOOKS, MainTab.HOME, MainTab.RADIO, MainTab.PODCASTS),
            MainTab.parseOrder("music, unknown, music, audiobooks")
        )
    }

    @Test
    fun serializeAndParseRoundTripIsStable() {
        val custom = listOf(MainTab.PODCASTS, MainTab.AUDIOBOOKS, MainTab.MUSIC, MainTab.RADIO, MainTab.HOME)
        val csv = MainTab.serializeOrder(custom)
        assertEquals("podcasts,audiobooks,music,radio,home", csv)
        assertEquals(custom, MainTab.parseOrder(csv))
    }

    @Test
    fun audioFormatBadgeFormatsLosslessAndStreamSpecsCleanly() {
        val flac = AudioFormatBadge(codec = "FLAC", sampleRateHz = 48000, bitrateKbps = 940, channelCount = 2)
        assertEquals("FLAC · 48 kHz · 940 kbps", flac.toDisplayString())

        val cdFlac = AudioFormatBadge(codec = "FLAC", sampleRateHz = 44100, bitrateKbps = 0, channelCount = 2)
        assertEquals("FLAC · 44.1 kHz", cdFlac.toDisplayString())

        val empty = AudioFormatBadge()
        assertEquals("", empty.toDisplayString())
    }

    @Test
    fun allEqPresetsHaveFiveValidBandsAndSafeBassBoost() {
        EqPreset.entries.forEach { preset ->
            assertEquals("Preset ${preset.name} must have 5 bands", 5, preset.bandGainsDb.size)
            preset.bandGainsDb.forEach { gain ->
                assertTrue("Band gain $gain out of range for ${preset.name}", gain in -6f..6f)
            }
            assertTrue("Bass boost out of range for ${preset.name}", preset.defaultBassBoost in 0..1000)
        }
    }

    @Test
    fun cacheSizeFormatsCleanlyInKbAndMb() {
        assertEquals("0 KB", formatCacheSize(0L))
        assertEquals("512 KB", formatCacheSize(512 * 1024L))
        assertEquals("2.5 MB", formatCacheSize((2.5 * 1024 * 1024).toLong()))
    }
}
