package pl.radiodrive.app.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate

class ListeningStatsTest {
    private val today = LocalDate.of(2026, 12, 18)

    @Test
    fun mergeAccumulatesAndPrunesOldDays() {
        var json = ListeningStats.merge("", today.minusDays(90), mapOf("r" to 60_000L))
        json = ListeningStats.merge(json, today, mapOf("m" to 30 * 60_000L))
        json = ListeningStats.merge(json, today, mapOf("m" to 15 * 60_000L, "b" to 0L))
        val totals = ListeningStats.totals(json, today, 30)
        assertEquals(45 * 60_000L, totals["m"])
        assertEquals(0L, totals["r"]) // 90 days old -> pruned
        assertTrue(!json.contains(today.minusDays(90).toString()))
    }

    @Test
    fun summaryFormatsHoursAndMinutes() {
        val json = ListeningStats.merge("", today, mapOf("b" to 95 * 60_000L))
        assertEquals("1 h 35 min", ListeningStats.fmt(95 * 60_000L))
        assertTrue(ListeningStats.summaryPl(json, today).startsWith("Dziś: 1 h 35 min"))
        assertEquals("", ListeningStats.summaryPl("", today))
    }
}
