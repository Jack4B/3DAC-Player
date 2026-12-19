package pl.radiodrive.app.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate

class ExtrasAndYearStatsTest {
    @Test
    fun extrasRoundTrip() {
        val e = ExtrasSettings(
            autoBackupEnabled = true, autoBackupTreeUri = "content://x", dailyGoalMin = 45,
            podcastPrefs = mapOf("https://f" to PodcastPrefs(1.5f, 30)), podcastLastSeenMs = mapOf("https://f" to 5L),
            autoEqByDevice = mapOf("bt:AA" to "Sony WH-1000XM4")
        )
        assertEquals(e, ExtrasSettings.decode(e.encode()))
        assertEquals(ExtrasSettings(), ExtrasSettings.decode("garbage"))
    }

    @Test
    fun monthlyAggregatesSurvivePruning() {
        var json = ""
        val start = LocalDate.of(2026, 1, 10)
        json = ListeningStats.merge(json, start, mapOf("m" to 60_000L))
        json = ListeningStats.merge(json, start.plusDays(200), mapOf("r" to 120_000L))
        val year = ListeningStats.monthlySeries(json, 2026)
        assertEquals(60_000L, year[0].musicMs) // January kept although the day itself was pruned
        assertEquals(120_000L, year[6].radioMs) // July 29th
        assertEquals(0L, ListeningStats.dailySeries(json, start.plusDays(200), 60).first().totalMs)
    }

    @Test
    fun goalAndSummary() {
        val today = LocalDate.of(2026, 12, 20)
        var json = ListeningStats.merge("", today, mapOf("b" to 30 * 60_000L))
        json = ListeningStats.merge(json, today.minusDays(1), mapOf("m" to 50 * 60_000L))
        assertEquals(1.0f, ListeningStats.goalProgress(json, today, 30)!!, 0.001f)
        assertEquals(2, ListeningStats.goalDaysThisWeek(json, today, 30))
        val tops = ListeningStats.recordPlay("", "Kult", "Kaseta", "Arahja")
        val text = ListeningStats.weeklySummaryPl(json, tops, today, 30)
        assertTrue(text, text.startsWith("1 h 20 min w 7 dni") && text.contains("Kult") && text.contains("2/7"))
    }
}
