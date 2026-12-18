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

class ListeningStatsDetailsTest {
    private val today = LocalDate.of(2026, 12, 18)

    @Test
    fun streakCountsConsecutiveDaysAndToleratesEmptyToday() {
        var json = ""
        for (back in 1..4) json = ListeningStats.merge(json, today.minusDays(back.toLong()), mapOf("m" to 10 * 60_000L))
        json = ListeningStats.merge(json, today.minusDays(6), mapOf("r" to 10 * 60_000L))
        assertEquals(4, ListeningStats.streakDays(json, today))
        json = ListeningStats.merge(json, today, mapOf("b" to 5 * 60_000L))
        assertEquals(5, ListeningStats.streakDays(json, today))
        val series = ListeningStats.dailySeries(json, today, 7)
        assertEquals(7, series.size)
        assertEquals(today, series.last().date)
        assertEquals(5 * 60_000L, series.last().booksMs)
    }

    @Test
    fun topListsRankByPlays() {
        var json = ""
        repeat(3) { json = ListeningStats.recordPlay(json, "Dżem", "Detox", "Wehikuł czasu") }
        json = ListeningStats.recordPlay(json, "Perfect", "Perfect", "Autobiografia")
        val artists = ListeningStats.top(json, "a")
        assertEquals(listOf("Dżem", "Perfect"), artists.map { it.title })
        assertEquals(3, artists.first().plays)
        val tracks = ListeningStats.top(json, "t", 1)
        assertEquals("Wehikuł czasu", tracks.single().title)
        assertEquals("Dżem", tracks.single().subtitle)
    }
}
