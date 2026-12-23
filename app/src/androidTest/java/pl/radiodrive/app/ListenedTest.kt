package pl.radiodrive.app

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import pl.radiodrive.app.data.AppPreferencesRepository
import pl.radiodrive.app.data.Listened
import pl.radiodrive.app.data.ListeningStats
import pl.radiodrive.app.data.PodcastCodec
import pl.radiodrive.app.data.YearStats
import pl.radiodrive.app.model.PlaybackSource
import java.time.LocalDate

/** What was listened to is written down in one go: the days, the year and the podcasts. */
@RunWith(AndroidJUnit4::class)
class ListenedTest {
    private val prefs = AppPreferencesRepository(ApplicationProvider.getApplicationContext<Context>())
    private val day = LocalDate.of(2031, 5, 6)
    private val feed = "https://example.com/listened.xml"
    private val episode = "https://example.com/listened.mp3"

    @Test
    fun allOfItIsCountedOnce() = runBlocking {
        val heard = Listened(
            bySourceMs = mapOf(ListeningStats.sourceKey(PlaybackSource.OFFLINE, true) to 30_000L),
            byHourMs = mapOf(7 to 30_000L),
            titles = mapOf(Listened.Title(YearStats.Kind.STATION, "Radio Testowe") to 120_000L),
            podcasts = mapOf(feed to Listened.PodcastTime("Podcast testowy", 90_000L, 4_000L)),
            episodes = mapOf(episode to Listened.EpisodeTime(feed, 90_000L))
        )
        val before = podcastTime()
        prefs.addListened(day, heard)
        prefs.addListened(day, heard)
        prefs.addListened(day, Listened())

        val year = YearStats.summary(prefs.yearStatsFlow.first(), prefs.listeningStatsFlow.first(), 2031)
        assertEquals(listOf("Radio Testowe" to 240_000L), year.stations.map { it.title to it.amount })
        assertEquals(before + 180_000L, podcastTime())
        assertEquals(60_000L, ListeningStats.dailySeries(prefs.listeningStatsFlow.first(), day, 1).single().totalMs)
    }

    @Test
    fun aForgottenEpisodeLeavesNothingBehind() = runBlocking {
        prefs.setPodcastProgress(episode, 5_000L)
        assertEquals(true, episode in prefs.podcastHeardAtFlow.first())
        prefs.removePodcastProgress(listOf(episode))
        assertEquals(false, episode in prefs.podcastHeardAtFlow.first())
        assertEquals(false, episode in prefs.podcastProgressFlow.first())
        prefs.setPodcastProgress(episode, PodcastCodec.FINISHED)
        prefs.removePodcastProgress(listOf(episode))
    }

    private suspend fun podcastTime() = ListeningStats.podcastTimes(prefs.listeningTopsFlow.first()).firstOrNull { it.feedUrl == feed }?.ms ?: 0L
}
