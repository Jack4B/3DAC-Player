package pl.radiodrive.app.widget

import org.junit.Assert.assertEquals
import org.junit.Test
import pl.radiodrive.app.data.FeedEpisode
import pl.radiodrive.app.data.PodcastEpisode
import pl.radiodrive.app.data.PodcastFeed
import pl.radiodrive.app.data.PodcastSubscription

class NewEpisodesWidgetTest {
    private val hour = 60 * 60 * 1000L
    private val now = 1_000 * hour

    @Test
    fun subtitleShowsPodcastAgeAndLength() {
        assertEquals("Kanał Zero · 3 godz. temu · 1 h 25 min", NewEpisodesWidgetProvider.subtitle("Kanał Zero", now - 3 * hour, 85 * 60_000L, now))
        assertEquals("Nauka · 20 min temu · 45 min", NewEpisodesWidgetProvider.subtitle("Nauka", now - hour / 3, 45 * 60_000L, now))
        assertEquals("Nauka · wczoraj", NewEpisodesWidgetProvider.subtitle("Nauka", now - 30 * hour, 0L, now))
        assertEquals("Nauka · 4 dni temu", NewEpisodesWidgetProvider.subtitle("Nauka", now - 100 * hour, 30_000L, now))
    }

    @Test
    fun rowsTakeThreeNewestWithFallbackCover() {
        val sub = PodcastSubscription("https://a.pl/rss", "A", imageUrl = "https://a.pl/cover.jpg")
        val eps = (1..5).map { PodcastEpisode(guid = "$it", title = "Odc $it", audioUrl = "https://a.pl/$it.mp3", pubDateMs = now - it * hour) }
            .mapIndexed { i, e -> if (i == 0) e.copy(imageUrl = "https://a.pl/1.jpg") else e }
        val feed = PodcastFeed(sub, eps)
        val rows = NewEpisodesWidgetProvider.rowsFor(eps.indices.map { FeedEpisode(feed, it) }, now)
        assertEquals(listOf("Odc 1", "Odc 2", "Odc 3"), rows.map { it.title })
        assertEquals(listOf("https://a.pl/1.jpg", "https://a.pl/cover.jpg", "https://a.pl/cover.jpg"), rows.map { it.artwork })
        assertEquals("https://a.pl/2.mp3", rows[1].audioUrl)
    }
}
