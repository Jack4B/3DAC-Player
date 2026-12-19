package pl.radiodrive.app.data

import org.junit.Assert.assertEquals
import org.junit.Test
import pl.radiodrive.app.model.RadioHistoryEntry

class RadioHistoryStoreTest {
    private val now = 1_800_000_000_000L
    private val entries = listOf(
        RadioHistoryEntry("Radio 357", "Dawid Podsiadło – Małomiasteczkowy", now - 1_000),
        RadioHistoryEntry("Nowy Świat", "Kult – Arahja", now - 2_000),
        RadioHistoryEntry("Radio 357", "Old song", now - RadioHistoryStore.MAX_AGE_MS - 1)
    )

    @Test
    fun roundTripDropsExpired() {
        val decoded = RadioHistoryStore.decode(RadioHistoryStore.encode(entries), now)
        assertEquals(entries.take(2), decoded)
        assertEquals(emptyList<RadioHistoryEntry>(), RadioHistoryStore.decode("not json", now))
    }

    @Test
    fun filterIgnoresCaseAndDiacritics() {
        assertEquals(1, RadioHistoryStore.filter(entries, "malomiasteczkowy", null).size)
        assertEquals(2, RadioHistoryStore.filter(entries, "", "Radio 357").size)
        assertEquals(1, RadioHistoryStore.filter(entries, "swiat", null).size)
    }

    @Test
    fun dayLabels() {
        assertEquals("Dziś", RadioHistoryStore.dayLabel(now, now))
        assertEquals("Wczoraj", RadioHistoryStore.dayLabel(now - 24L * 3600 * 1000, now))
    }
}
