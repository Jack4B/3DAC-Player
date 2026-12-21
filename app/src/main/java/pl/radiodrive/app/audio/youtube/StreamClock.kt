package pl.radiodrive.app.audio.youtube

/**
 * Maps a position in the WAV stream ExoPlayer plays to the video's own time.
 *
 * The page runs ahead of what is heard by everything buffered in between (a few seconds while
 * playing, up to a minute or more after a pause), and YouTube ads add stream time without moving
 * the video. So the video's current time is not the episode position the listener is at: each time
 * the page reports its time, the clock notes which stream second the audio written so far reached,
 * and a player position is looked up among those notes.
 */
class StreamClock(private val maxAnchors: Int = 4_000) {

    private class Anchor(val streamSec: Double, val videoSec: Double, val ad: Boolean)

    private val anchors = ArrayDeque<Anchor>()
    private var writtenEndSec = 0.0
    private var lastVideoSec = 0.0

    /** A stream (re)opened at [streamSec] of the player's timeline, showing [videoSec] of the video. */
    @Synchronized
    fun reset(streamSec: Double, videoSec: Double) {
        anchors.clear()
        writtenEndSec = streamSec
        lastVideoSec = videoSec
        anchors.addLast(Anchor(streamSec, videoSec, ad = false))
    }

    /** [frames] of audio were handed to the player. */
    @Synchronized
    fun written(frames: Int, sampleRate: Int) {
        if (frames > 0 && sampleRate > 0) writtenEndSec += frames.toDouble() / sampleRate
    }

    /** The page reports [videoSec] (frozen during an [ad]) for the audio written so far. */
    @Synchronized
    fun mark(videoSec: Double, ad: Boolean) {
        if (!ad) lastVideoSec = videoSec
        val last = anchors.lastOrNull()
        // No new audio since the last note: just refresh it (a paused page keeps reporting).
        if (last != null && writtenEndSec - last.streamSec < 0.05) {
            anchors.removeLast()
        }
        anchors.addLast(Anchor(writtenEndSec, lastVideoSec, ad))
        while (anchors.size > maxAnchors) anchors.removeFirst()
    }

    /** Video seconds at [streamSec] of the player's timeline; null before the stream started. */
    @Synchronized
    fun videoAt(streamSec: Double, speed: Double): Double? {
        if (anchors.isEmpty()) return null
        // The last note at or before the position; positions before the first note use the first.
        var a = anchors.first()
        for (x in anchors) {
            if (x.streamSec <= streamSec) a = x else break
        }
        if (a.ad) return a.videoSec
        val ahead = (streamSec - a.streamSec).coerceAtLeast(0.0)
        return a.videoSec + ahead * speed
    }
}
