package pl.radiodrive.app

import android.content.ComponentName
import android.content.Context
import android.os.SystemClock
import android.util.Log
import androidx.media3.session.MediaController
import androidx.media3.session.SessionToken
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import pl.radiodrive.app.audio.PlaybackEngineBridge
import pl.radiodrive.app.audio.RadioMediaService
import pl.radiodrive.app.data.DefaultStations
import pl.radiodrive.app.model.PlaybackSource
import pl.radiodrive.app.model.RadioStation
import java.util.concurrent.TimeUnit

/**
 * End-to-end radio on a real Android build: the media service starts, takes a controller and a
 * real station actually reaches "playing". Guards against regressions like "no station starts".
 * Needs internet; a station counts if any of a few defaults plays, so one stream outage does not fail CI.
 */
@RunWith(AndroidJUnit4::class)
class RadioPlaybackTest {
    private val ctx: Context = ApplicationProvider.getApplicationContext()
    private val instrumentation = InstrumentationRegistry.getInstrumentation()
    private lateinit var controller: MediaController

    @Before
    fun connect() {
        val token = SessionToken(ctx, ComponentName(ctx, RadioMediaService::class.java))
        controller = MediaController.Builder(ctx, token).buildAsync().get(30, TimeUnit.SECONDS)
        assertTrue("service command receiver missing", waitFor(10_000) { PlaybackEngineBridge.commandReceiver != null })
    }

    @After
    fun tearDown() {
        instrumentation.runOnMainSync {
            PlaybackEngineBridge.commandReceiver?.let { if (PlaybackEngineBridge.snapshot.value.isPlaying) it.togglePlayPause() }
            controller.release()
        }
        setTimeshift(false)
    }

    private fun waitFor(timeoutMs: Long, condition: () -> Boolean): Boolean {
        val end = SystemClock.elapsedRealtime() + timeoutMs
        while (SystemClock.elapsedRealtime() < end) {
            if (condition()) return true
            SystemClock.sleep(200)
        }
        return condition()
    }

    private fun play(station: RadioStation): Boolean {
        instrumentation.runOnMainSync { PlaybackEngineBridge.commandReceiver!!.playStation(station) }
        val ok = waitFor(40_000) {
            val s = PlaybackEngineBridge.snapshot.value
            s.activeSource == PlaybackSource.RADIO && s.currentStation?.id == station.id && s.isPlaying
        }
        Log.i(TAG, "${station.name}: ${if (ok) "playing" else "NOT playing, error=${PlaybackEngineBridge.snapshot.value.errorMessage}"}")
        if (!ok) return false
        // "Playing" must also mean audio flows through the DSP sink: the playback clock has to advance.
        val start = controllerPosition()
        val flowing = waitFor(12_000) { controllerPosition() - start >= 2_000L }
        Log.i(TAG, "${station.name}: audio ${if (flowing) "flowing" else "STALLED at ${controllerPosition()} ms"}")
        return flowing
    }

    private fun controllerPosition(): Long {
        var pos = 0L
        instrumentation.runOnMainSync { pos = controller.currentPosition }
        return pos
    }

    private fun setTimeshift(on: Boolean) = runBlocking {
        (ctx as RadioDriveApp).preferencesRepository.updateExtras { it.copy(radioTimeshift = on) }
    }

    private fun firstPlaying(stations: List<RadioStation>): RadioStation? = stations.firstOrNull { play(it) }

    @Test
    fun progressiveStationStartsPlaying() {
        val progressive = DefaultStations.list.filter { !it.streamUrl.contains(".m3u8") }.take(4)
        if (firstPlaying(progressive) == null) fail("None of ${progressive.map { it.name }} started playing")
    }

    @Test
    fun hlsStationStartsPlaying() {
        val hls = DefaultStations.list.filter { it.streamUrl.contains(".m3u8") }.take(3)
        if (hls.isEmpty()) return
        if (firstPlaying(hls) == null) fail("None of ${hls.map { it.name }} started playing")
    }

    @Test
    fun timeshiftRewindsAndReturnsLive() {
        setTimeshift(true)
        // Let the service observe the new setting before starting a station.
        SystemClock.sleep(1_000)
        val progressive = DefaultStations.list.filter { !it.streamUrl.contains(".m3u8") }.take(4)
        val station = firstPlaying(progressive) ?: return fail("No station started with timeshift on")
        assertTrue("timeshift inactive", PlaybackEngineBridge.snapshot.value.radioBehindLiveMs >= 0L)
        SystemClock.sleep(25_000) // build up some buffer
        instrumentation.runOnMainSync { PlaybackEngineBridge.commandReceiver!!.seekByDelta(-20_000L) }
        assertTrue(
            "did not move behind live on ${station.name}",
            waitFor(20_000) { PlaybackEngineBridge.snapshot.value.let { it.radioBehindLiveMs > 0L && it.isPlaying } }
        )
        instrumentation.runOnMainSync { PlaybackEngineBridge.commandReceiver!!.radioGoLive() }
        assertTrue(
            "did not return live",
            waitFor(20_000) { PlaybackEngineBridge.snapshot.value.let { it.radioBehindLiveMs == 0L && it.isPlaying } }
        )
    }

    private companion object {
        const val TAG = "RadioPlaybackTest"
    }
}
