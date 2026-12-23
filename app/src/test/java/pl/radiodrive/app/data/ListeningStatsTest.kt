package pl.radiodrive.app.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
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
        assertEquals("7 dni: 1 h 35 min · dziś: 1 h 35 min", ListeningStats.summaryPl(json, today))
        assertEquals("", ListeningStats.summaryPl("", today))
    }
}

class ListeningStatsDetailsTest {
    private val today = LocalDate.of(2026, 12, 18)

    @Test
    fun hoursOfTheDayAreCountedApart() {
        var json = ListeningStats.merge("", today, mapOf("b" to 50 * 60_000L), mapOf(22 to 30 * 60_000L, 23 to 20 * 60_000L))
        json = ListeningStats.merge(json, today.minusDays(1), mapOf("m" to 5 * 60_000L), mapOf(7 to 5 * 60_000L, 0 to 10 * 60_000L))
        json = ListeningStats.merge(json, today.minusDays(8), mapOf("m" to 5 * 60_000L), mapOf(7 to 99 * 60_000L))
        val hours = ListeningStats.hours(json, today, 7)
        assertEquals(listOf(10L, 5L, 30L, 20L), listOf(0, 7, 22, 23).map { hours[it] / 60_000L })
        assertEquals(22, ListeningStats.favouriteHour(hours))
        // the hours do not add to the day's time
        assertEquals(50 * 60_000L, ListeningStats.dailySeries(json, today, 1).single().totalMs)
        assertNull(ListeningStats.favouriteHour(ListeningStats.hours("", today, 7)))
    }

    @Test
    fun twoWeeksAreCompared() {
        assertNull(ListeningStats.comparisonPl(ListeningStats.merge("", today, mapOf("b" to 60 * 60_000L)), today, 7))
        val before = ListeningStats.merge("", today.minusDays(7), mapOf("b" to 60 * 60_000L))
        fun with(minutes: Int) = ListeningStats.comparisonPl(ListeningStats.merge(before, today.minusDays(6), mapOf("r" to minutes * 60_000L)), today, 7)
        assertEquals("O 30 min więcej niż w poprzednie 7 dni", with(90))
        assertEquals("O 20 min mniej niż w poprzednie 7 dni", with(40))
        assertEquals("Tyle samo, co w poprzednie 7 dni", with(60))
    }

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
