package pl.radiodrive.app.audio.youtube

import androidx.media3.exoplayer.DefaultLoadControl
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class YouTubeBufferingTest {
    private val control = YouTubeAwareLoadControl(DefaultLoadControl(), youTubeActive = { true })

    @Test
    fun afterAStallTheCushionIsBigger() {
        // start / seek: two seconds are enough
        assertFalse(control.shouldStartYouTube(1_500_000, 1f, rebuffering = false))
        assertTrue(control.shouldStartYouTube(2_000_000, 1f, rebuffering = false))
        // after running dry while playing: wait for six, so the next gap does not stop it again
        assertFalse(control.shouldStartYouTube(3_000_000, 1f, rebuffering = true))
        assertTrue(control.shouldStartYouTube(6_000_000, 1f, rebuffering = true))
    }

    @Test
    fun streamLeavesRoomForAdvertsAndMapsBack() {
        // 1 h 24 min 40 s with several advert breaks: far more than a minute of room
        val video = 5_080.0
        val stream = YouTubeAudioDataSource.streamSecondsFor(video, 1.0)
        assertTrue(stream - video > 600)
        assertEquals(video, YouTubeAudioDataSource.videoSecondsFor(stream, 1.0), 1e-6)
        // at 1.5x the stream is shorter, and still maps back to the video
        val fast = YouTubeAudioDataSource.streamSecondsFor(video, 1.5)
        assertEquals(video, YouTubeAudioDataSource.videoSecondsFor(fast, 1.5), 1e-6)
    }
}
