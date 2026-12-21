package pl.radiodrive.app.audio

import androidx.media3.common.C
import androidx.media3.common.Player
import org.junit.Assert.assertEquals
import org.junit.Test
import pl.radiodrive.app.data.YouTubeArtwork
import java.lang.reflect.Proxy

class EpisodeTimePlayerTest {
    private val seeks = mutableListOf<String>()

    /** A stream at 700 s of 1500 s, 20 s buffered, second in the queue. */
    private val raw = Proxy.newProxyInstance(Player::class.java.classLoader, arrayOf(Player::class.java)) { _, m, args ->
        when (m.name) {
            "getCurrentPosition", "getContentPosition" -> 700_000L
            "getDuration", "getContentDuration" -> 1_500_000L
            "getBufferedPosition", "getContentBufferedPosition" -> 720_000L
            "getTotalBufferedDuration" -> 20_000L
            "getBufferedPercentage" -> 48
            "getCurrentMediaItemIndex" -> 1
            "getSeekBackIncrement" -> 5_000L
            "getSeekForwardIncrement" -> 15_000L
            "seekTo" -> { seeks += "raw " + args.joinToString(); null }
            else -> null
        }
    } as Player

    private fun time(position: Long?, duration: Long?) = object : EpisodeTime {
        override fun positionMs() = position
        override fun durationMs() = duration
        override fun seekTo(positionMs: Long) { seeks += "episode $positionMs" }
    }

    @Test
    fun aYouTubeEpisodeIsShownInItsOwnTime() {
        // a minute of adverts so far, and the declared stream is longer than the video
        val p = EpisodeTimePlayer(raw, time(640_000L, 1_200_000L))
        assertEquals(640_000L, p.currentPosition)
        assertEquals(1_200_000L, p.duration)
        assertEquals(660_000L, p.bufferedPosition)
        assertEquals(55, p.bufferedPercentage)
        p.seekTo(300_000L)
        p.seekTo(1, 310_000L)
        p.seekForward()
        p.seekTo(2, 0L) // another item of the queue
        assertEquals(listOf("episode 300000", "episode 310000", "episode 655000", "raw 2, 0"), seeks)
        assertEquals(C.TIME_UNSET, EpisodeTimePlayer(raw, time(0L, null)).duration) // not known yet
    }

    @Test
    fun everythingElseIsUntouched() {
        val p = EpisodeTimePlayer(raw, time(null, null))
        assertEquals(700_000L, p.currentPosition)
        assertEquals(1_500_000L, p.duration)
        assertEquals(720_000L, p.bufferedPosition)
        assertEquals(48, p.bufferedPercentage)
        p.seekTo(5L)
        assertEquals(listOf("raw 5"), seeks)
    }

    @Test
    fun systemSurfacesGetAPictureWithoutBars() {
        assertEquals("https://i.ytimg.com/vi/LfKEECWV0-A/mqdefault.jpg", YouTubeArtwork.withoutBars("https://i4.ytimg.com/vi/LfKEECWV0-A/hqdefault.jpg"))
        assertEquals("https://a.pl/c.jpg", YouTubeArtwork.withoutBars("https://a.pl/c.jpg"))
    }
}
