package pl.radiodrive.app.data

import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Test
import java.time.LocalDateTime
import java.time.ZoneId

class InboxDaysTest {
    private val zone = ZoneId.of("Europe/Warsaw")
    private fun at(text: String) = LocalDateTime.parse(text).atZone(zone).toInstant().toEpochMilli()
    private val now = at("2026-12-24T09:00")

    private fun new(title: String, podcast: String, date: String) =
        FeedEpisode(PodcastFeed(PodcastSubscription(podcast, podcast), listOf(PodcastEpisode(title, title, "https://x.pl/$title.mp3", pubDateMs = at(date)))), 0)

    private fun List<FeedEpisode>.titles() = map { it.episode.title }

    @Test
    fun everyDayHasItsEpisodes() {
        val days = InboxDays.of(
            listOf(
                new("jutro", "A", "2026-12-25T01:00"), new("rano", "A", "2026-12-24T00:05"), new("wieczorem", "B", "2026-12-23T23:55"),
                new("tydzien", "A", "2026-12-18T12:00"), new("dawno", "A", "2026-12-17T12:00"), new("rok", "A", "2025-12-31T12:00")
            ),
            now, zone = zone
        )
        assertEquals(
            listOf("Dzisiaj, 24 grudnia", "Wczoraj, 23 grudnia", "Piątek, 18 grudnia", "Czwartek, 17 grudnia", "Środa, 31 grudnia 2025"),
            days.map { it.title }
        )
        assertEquals(listOf("jutro", "rano"), days.first().episodes.titles())
        assertEquals(listOf(false, false, false, true, true), days.map { it.isOld })
        assertEquals("Wczoraj, 23 grudnia", InboxDays.title(days[1].day, now, zone))
        assertEquals(listOf("Dzisiaj czw 24 gru", "Wczoraj śr 23 gru", "Piątek pt 18 gru"), days.take(3).map { "${it.name} ${it.weekday} ${it.number} ${it.month}" })
        assertEquals(listOf(true, false), InboxDays.of(listOf(new("nd", "A", "2026-12-20T12:00"), new("sb", "A", "2026-12-19T12:00")), now, zone = zone).map { it.isSunday })
    }

    @Test
    fun onlyThePickedPodcastsAreShown() {
        val day = listOf(new("1", "Zero", "2026-12-23T12:00"), new("2", "Sport", "2026-12-23T11:00"), new("3", "Zero", "2026-12-23T10:00"), new("4", "Auto", "2026-12-23T09:00"))
        assertEquals(listOf("Zero" to 2, "Auto" to 1, "Sport" to 1), InboxDays.sources(day).map { it.subscription.title to it.count })
        assertEquals(listOf("1", "3", "4"), InboxDays.fromPicked(day, setOf("Zero", "Auto")).titles())
        assertEquals(4, InboxDays.fromPicked(day, emptySet()).size)
        // all of the picked ones already heard
        assertEquals(4, InboxDays.fromPicked(day, setOf("Historia")).size)
    }

    @Test
    fun theLookOfTheListIsKept() {
        val mine = InboxLayout(perSection = 0, openDays = 3, byPodcast = true, covers = false)
        assertEquals(mine, ExtrasSettings.decode(ExtrasSettings(inboxLayout = mine).encode()).inboxLayout)
        // five of a day until it is changed, also with something odd saved
        assertEquals(5, ExtrasSettings.decode(null).inboxLayout.perSection)
        assertEquals(InboxLayout(), InboxLayout.decode(JSONObject().put("n", 400).put("days", -1)))
        val eps = listOf(new("dzis", "A", "2026-12-24T08:00"), new("wczoraj", "A", "2026-12-23T08:00"))
        assertEquals(listOf(false, true), InboxDays.of(eps, now, openDays = 1, zone = zone).map { it.isOld })
    }
}
