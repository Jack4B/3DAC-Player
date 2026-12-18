package pl.radiodrive.app.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class DefaultStationsTest {

    @Test
    fun radio357IsFirstAndAdFreeByDefault() {
        val first = DefaultStations.list.first()
        assertEquals(DefaultStations.RADIO_357_ID, first.id)
        assertEquals("357", first.code)
        assertTrue(first.isAdFree)
        assertTrue(first.streamUrl.contains("preroll=0"))
        assertTrue(first.backupStreamUrl.isNotBlank())
    }

    @Test
    fun everyDefaultStationHasLogoUrl() {
        assertTrue(DefaultStations.list.all { it.faviconUrl.startsWith("http") })
    }

    @Test
    fun patronUrlOverridesRadio357StreamOnly() {
        val customPatronUrl = "https://stream.example.com/patron/357-private"
        val resolved = DefaultStations.resolveStations(customPatronUrl, emptyList())
        val r357 = resolved.first { it.id == DefaultStations.RADIO_357_ID }
        assertEquals(customPatronUrl, r357.streamUrl)
        assertTrue(r357.subtitle.contains("Patrona"))
    }
}
