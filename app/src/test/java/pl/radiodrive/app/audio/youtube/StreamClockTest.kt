package pl.radiodrive.app.audio.youtube

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class StreamClockTest {
    private val rate = 48_000

    /** Feeds [seconds] of audio with the page reporting every 0.25 s. */
    private fun StreamClock.play(fromVideo: Double, seconds: Double, speed: Double = 1.0, ad: Boolean = false): Double {
        var v = fromVideo
        repeat((seconds / 0.25).toInt()) {
            written(rate / 4, rate)
            if (!ad) v += 0.25 * speed
            mark(v, ad)
        }
        return v
    }

    @Test
    fun emptyClockKnowsNothing() {
        assertNull(StreamClock().videoAt(1.0, 1.0))
    }

    @Test
    fun heardPositionLagsThePageByTheBuffer() {
        val c = StreamClock()
        c.reset(0.0, 0.0)
        // the page played 70 s (a minute of it sits in the buffer after a pause); the listener is at 10 s
        val page = c.play(0.0, 70.0)
        assertEquals(70.0, page, 1e-9)
        assertEquals(10.0, c.videoAt(10.0, 1.0)!!, 0.01)
    }

    @Test
    fun adsDoNotMoveTheVideo() {
        val c = StreamClock()
        c.reset(0.0, 0.0)
        var v = c.play(0.0, 20.0)
        c.play(v, 30.0, ad = true) // 30 s of advert in the stream at 20 s of video
        v = c.play(v, 20.0)
        assertEquals(20.0, c.videoAt(20.0 + 10.0, 1.0)!!, 0.3) // during the ad the video waits at 20 s
        assertEquals(15.0, c.videoAt(15.0, 1.0)!!, 0.3)
        assertEquals(30.0, c.videoAt(20.0 + 30.0 + 10.0, 1.0)!!, 0.3)
        assertEquals(40.0, v, 1e-9)
    }

    @Test
    fun speedAndSeekMapStreamToVideo() {
        val c = StreamClock()
        // re-opened at 600 s of video at 1.5x: the stream position is 400 s
        c.reset(400.0, 600.0)
        c.play(600.0, 20.0, speed = 1.5)
        assertEquals(615.0, c.videoAt(410.0, 1.5)!!, 0.01)
        // before the first note: the start of the stream
        assertEquals(600.0, c.videoAt(390.0, 1.5)!!, 0.01)
    }

    @Test
    fun pausedPageDoesNotPileUpNotes() {
        val c = StreamClock(maxAnchors = 10)
        c.reset(0.0, 0.0)
        c.play(0.0, 2.0)
        repeat(100) { c.mark(2.0, false) } // paused: same time, no audio
        assertEquals(1.0, c.videoAt(1.0, 1.0)!!, 0.01)
    }

    @Test
    fun seeksFindTheBufferedSpotDespiteAdverts() {
        val c = StreamClock()
        c.reset(0.0, 0.0)
        var v = c.play(0.0, 20.0)
        c.play(v, 30.0, ad = true)
        v = c.play(v, 60.0) // stream 50..110 s holds video 20..80 s
        // listening at stream 60 (video 30); +30 s of the episode is video 60 = stream 90, not 60 + 30 by luck
        assertEquals(30.0, c.videoAt(60.0, 1.0)!!, 0.3)
        assertEquals(90.0, c.streamFor(60.0, 60.0, 110.0, 1.0)!!, 0.3)
        // back 15 s is behind the player: open the stream again
        assertNull(c.streamFor(15.0, 60.0, 110.0, 1.0))
        assertNull(c.streamFor(200.0, 60.0, 110.0, 1.0))
        val before = c.resets
        c.reset(15.0, 15.0)
        assertEquals(before + 1, c.resets)
    }
}
