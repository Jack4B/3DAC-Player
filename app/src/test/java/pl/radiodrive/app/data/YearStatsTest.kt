package pl.radiodrive.app.data

import org.junit.Assert.assertEquals
import org.junit.Test
import pl.radiodrive.app.ui.screens.timeLabel
import java.time.LocalDate

class YearStatsTest {
    private val hour = 3_600_000L

    @Test
    fun countsEveryYearApart() {
        var json = YearStats.recordPlay("", 2026, "Kult", "Arahja")
        json = YearStats.recordPlay(json, 2026, "Kult", "Polska")
        json = YearStats.recordPlay(json, 2027, "Hey", "Teksański")
        assertEquals(listOf(YearStats.Entry("Kult", "", 2)), YearStats.top(json, 2026, YearStats.Kind.ARTIST))
        assertEquals(listOf(YearStats.Entry("Teksański", "Hey", 1)), YearStats.top(json, 2027, YearStats.Kind.TRACK))
    }

    @Test
    fun addsUpTimeOfStationsAndBooks() {
        var json = YearStats.recordTime("", 2026, YearStats.Kind.STATION, "Radio 357", "", 40_000L)
        json = YearStats.recordTime(json, 2026, YearStats.Kind.STATION, "Radio 357", "", 30_500L)
        json = YearStats.recordTime(json, 2026, YearStats.Kind.STATION, "Trójka", "", 30_000L)
        json = YearStats.recordTime(json, 2026, YearStats.Kind.BOOK, "Lód", "Jacek Dukaj", 2 * hour)
        // under a minute is not shown
        assertEquals(listOf(YearStats.Entry("Radio 357", "", 70_000L)), YearStats.top(json, 2026, YearStats.Kind.STATION))
        assertEquals(listOf(YearStats.Entry("Lód", "Jacek Dukaj", 2 * hour)), YearStats.top(json, 2026, YearStats.Kind.BOOK))
        assertEquals(json, YearStats.recordTime(json, 2026, YearStats.Kind.BOOK, "", "", hour))
    }

    @Test
    fun startsFromWhatWasCountedBeforeInTheOnlyYear() {
        val stats = ListeningStats.merge("", LocalDate.of(2026, 12, 20), mapOf("m" to hour))
        var tops = ListeningStats.recordPlay("", "Kult", "Spokojnie", "Arahja")
        tops = ListeningStats.recordPodcastTime(tops, "http://f", "Raport", 5 * hour)
        val json = YearStats.startFrom("", stats, tops)
        assertEquals(listOf(YearStats.Entry("Kult", "", 1)), YearStats.top(json, 2026, YearStats.Kind.ARTIST))
        assertEquals(listOf(YearStats.Entry("Arahja", "Kult", 1)), YearStats.top(json, 2026, YearStats.Kind.TRACK))
        assertEquals(listOf(YearStats.Entry("Raport", "", 5 * hour)), YearStats.top(json, 2026, YearStats.Kind.PODCAST))
        // once started it is not done again
        assertEquals(json, YearStats.startFrom(json, stats, ListeningStats.recordPlay(tops, "Hey", "", "X")))
        // two years: no telling which one it was
        val two = ListeningStats.merge(stats, LocalDate.of(2027, 1, 2), mapOf("m" to hour))
        assertEquals("", YearStats.startFrom("", two, tops))
    }

    @Test
    fun keepsTheLastYearsAndNotTooManyEntries() {
        var json = ""
        (2026..2033).forEach { json = YearStats.recordPlay(json, it, "Kult", "Arahja") }
        assertEquals(emptyList<YearStats.Entry>(), YearStats.top(json, 2028, YearStats.Kind.ARTIST))
        assertEquals(1, YearStats.top(json, 2029, YearStats.Kind.ARTIST).size)
        repeat(3) { json = YearStats.recordPlay(json, 2033, "Kult", "Arahja") }
        (1..230).forEach { json = YearStats.recordPlay(json, 2033, "A$it", "T$it") }
        val artists = YearStats.top(json, 2033, YearStats.Kind.ARTIST, 1000)
        assertEquals("Kult", artists.first().title)
        assertEquals(true, artists.size <= 200 && artists.any { it.title == "A230" })
    }

    @Test
    fun timesOnCardsAreShort() {
        assertEquals("45 min", timeLabel(45 * 60_000L))
        assertEquals("2 h", timeLabel(2 * hour))
        assertEquals("7 h 20 min", timeLabel(7 * hour + 20 * 60_000L))
        assertEquals("41 h", timeLabel(41 * hour + 20 * 60_000L))
    }

    @Test
    fun cardsOnlyForWhatThereIs() {
        val stats = ListeningStats.merge("", LocalDate.of(2026, 12, 20), mapOf("r" to 3 * hour, "b" to hour))
        val empty = YearStats.summary("", stats, 2026)
        assertEquals(4 * hour, empty.totalMs)
        assertEquals(12, empty.bestMonth?.month)
        assertEquals(listOf(YearStats.Card.OVERVIEW), YearStats.cards(empty))
        val json = YearStats.recordTime(YearStats.recordPlay("", 2026, "Kult", "Arahja"), 2026, YearStats.Kind.STATION, "Trójka", "", hour)
        assertEquals(
            listOf(YearStats.Card.OVERVIEW, YearStats.Card.ARTISTS, YearStats.Card.TRACKS, YearStats.Card.STATIONS, YearStats.Card.POSTER),
            YearStats.cards(YearStats.summary(json, stats, 2026))
        )
        assertEquals(listOf(2026), YearStats.years(json, stats))
        assertEquals(emptyList<Int>(), YearStats.years("", ""))
    }
}
