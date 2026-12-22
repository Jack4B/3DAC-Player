package pl.radiodrive.app

import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.os.SystemClock
import androidx.core.content.ContextCompat
import androidx.media3.session.MediaController
import androidx.media3.session.SessionToken
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import pl.radiodrive.app.audio.PlaybackEngineBridge
import pl.radiodrive.app.audio.RadioMediaService
import pl.radiodrive.app.data.PodcastEpisode
import pl.radiodrive.app.data.PodcastSubscription
import pl.radiodrive.app.data.QueuedEpisode
import pl.radiodrive.app.data.RecentKind
import pl.radiodrive.app.data.RecentPlay
import pl.radiodrive.app.model.LastSessionState
import pl.radiodrive.app.model.PlaybackSource

/**
 * A closed player: the last episode waits after the app is opened, and "Słuchaj dalej" from the
 * widget starts the service on its own. The episode's address does not exist, so nothing sounds;
 * what counts is that it is put in the player and that Android does not stop the service.
 */
@RunWith(AndroidJUnit4::class)
class ListenNextServiceTest {
    private val ctx: Context = ApplicationProvider.getApplicationContext()
    private val prefs get() = (ctx as RadioDriveApp).preferencesRepository
    private val instrumentation = InstrumentationRegistry.getInstrumentation()
    private val service = Intent(ctx, RadioMediaService::class.java)
    private val url = "https://podcast.invalid/${SystemClock.elapsedRealtime()}.mp3"
    private val entry = RecentPlay(
        RecentKind.PODCAST, title = "Odcinek testowy", subtitle = "Podcast testowy", positionMs = 600_000L, durationMs = 3_600_000L,
        playedAtMs = System.currentTimeMillis(), trackUri = url, feedUrl = "https://podcast.invalid/rss"
    )
    private var controller: MediaController? = null

    @Before
    fun leaveAnEpisodeInTheMiddle() {
        stopService()
        runBlocking {
            prefs.upsertRecentPlay(entry)
            prefs.setPodcastProgress(url, 600_000L)
        }
    }

    @After
    fun cleanUp() {
        instrumentation.runOnMainSync {
            controller?.run { stop(); clearMediaItems(); release() }
        }
        stopService()
        runBlocking {
            prefs.removeRecentPlay(entry.id)
            prefs.saveLastSession(LastSessionState(source = PlaybackSource.RADIO))
        }
    }

    private fun stopService() {
        ctx.stopService(service)
        waitFor(10_000) { PlaybackEngineBridge.commandReceiver == null }
    }

    private fun waitFor(timeoutMs: Long, condition: () -> Boolean): Boolean {
        val end = SystemClock.elapsedRealtime() + timeoutMs
        while (SystemClock.elapsedRealtime() < end) {
            if (condition()) return true
            SystemClock.sleep(100)
        }
        return condition()
    }

    private fun connect() {
        val token = SessionToken(ctx, ComponentName(ctx, RadioMediaService::class.java))
        controller = MediaController.Builder(ctx, token).buildAsync().get(30, TimeUnit.SECONDS)
    }

    private fun episodeInPlayer() = PlaybackEngineBridge.snapshot.value.let { it.activeSource == PlaybackSource.OFFLINE && it.currentTrack?.uriString == url }

    @Test
    fun lastEpisodeWaitsAfterRestart() {
        runBlocking { prefs.saveLastSession(LastSessionState(source = PlaybackSource.OFFLINE, trackUri = url, positionMs = 600_000L)) }
        connect()
        assertTrue("episode not restored", waitFor(20_000) { episodeInPlayer() })
        var position = 0L
        var plays = true
        instrumentation.runOnMainSync {
            position = controller!!.currentPosition
            plays = controller!!.playWhenReady
        }
        // a few seconds back after a short break
        assertEquals(595_000L, position)
        assertFalse(plays)
    }

    /** "Do posłuchania" changed while an episode is in the player: what follows it changes too. */
    @Test
    fun whatFollowsKeepsUpWithTheList() {
        fun queued(name: String) = QueuedEpisode(
            PodcastSubscription("https://podcast.invalid/$name", name, "", ""),
            PodcastEpisode(guid = "$url/$name", title = name, audioUrl = "$url/$name.mp3")
        )
        fun next() = PlaybackEngineBridge.snapshot.value.let { s -> s.currentQueueTracks.drop(s.currentQueueIndex + 1).map { it.title } }
        val before = runBlocking { prefs.extrasFlow.first() }
        try {
            runBlocking {
                prefs.updateExtras { it.copy(podcastQueue = emptyList(), podcastContinueQueue = true) }
                prefs.saveLastSession(LastSessionState(source = PlaybackSource.OFFLINE, trackUri = url, positionMs = 600_000L))
            }
            connect()
            assertTrue("episode not restored", waitFor(20_000) { episodeInPlayer() })
            runBlocking { prefs.updateExtras { it.copy(podcastQueue = listOf(queued("A"), queued("B"))) } }
            assertTrue("added: ${next()}", waitFor(10_000) { next() == listOf("A", "B") })
            runBlocking { prefs.updateExtras { it.copy(podcastQueue = listOf(queued("B"))) } }
            assertTrue("removed: ${next()}", waitFor(10_000) { next() == listOf("B") })
            var items = 0
            instrumentation.runOnMainSync { items = controller!!.mediaItemCount }
            assertEquals(2, items)
        } finally {
            runBlocking { prefs.updateExtras { it.copy(podcastQueue = before.podcastQueue, podcastContinueQueue = before.podcastContinueQueue) } }
        }
    }

    @Test
    fun widgetStartsAClosedPlayer() {
        ContextCompat.startForegroundService(ctx, Intent(service).setAction(RadioMediaService.ACTION_LISTEN_NEXT))
        assertTrue("episode not started", waitFor(20_000) { episodeInPlayer() })
        // Android ends the whole app when such a service stops without having shown its notification
        stopService()
        SystemClock.sleep(2_000)
    }
}
