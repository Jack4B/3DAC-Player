package pl.radiodrive.app.audio

import androidx.annotation.OptIn
import androidx.media3.common.C
import androidx.media3.common.ForwardingPlayer
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi

/** Position and length as the app shows them; null where the player's own are right. */
interface EpisodeTime {
    fun positionMs(): Long?
    fun durationMs(): Long?
    fun seekTo(positionMs: Long)
}

/**
 * The local player as the notification, the lock screen, a watch and Android Auto see it.
 *
 * The stream of a YouTube episode is longer than the video: adverts play inside it and there is
 * room for more at the end. The raw player would therefore show a wrong length, run ahead after an
 * advert and jump to the wrong place; here all of that is in the episode's time.
 */
@OptIn(UnstableApi::class)
class EpisodeTimePlayer(player: Player, private val time: EpisodeTime) : ForwardingPlayer(player) {
    override fun getCurrentPosition(): Long = time.positionMs() ?: super.getCurrentPosition()
    override fun getContentPosition(): Long = time.positionMs() ?: super.getContentPosition()
    override fun getDuration(): Long = duration() ?: super.getDuration()
    override fun getContentDuration(): Long = duration() ?: super.getContentDuration()
    override fun getBufferedPosition(): Long = buffered() ?: super.getBufferedPosition()
    override fun getContentBufferedPosition(): Long = buffered() ?: super.getContentBufferedPosition()

    override fun getBufferedPercentage(): Int {
        val end = duration() ?: return super.getBufferedPercentage()
        val at = buffered() ?: return super.getBufferedPercentage()
        return if (end <= 0L) 0 else (at * 100 / end).toInt().coerceIn(0, 100)
    }

    override fun seekTo(positionMs: Long) = if (time.positionMs() == null) super.seekTo(positionMs) else time.seekTo(positionMs)

    override fun seekTo(mediaItemIndex: Int, positionMs: Long) =
        if (mediaItemIndex != currentMediaItemIndex || positionMs == C.TIME_UNSET) super.seekTo(mediaItemIndex, positionMs) else seekTo(positionMs)

    override fun seekBack() = seekBy(-seekBackIncrement)
    override fun seekForward() = seekBy(seekForwardIncrement)

    private fun seekBy(deltaMs: Long) {
        val end = duration.takeIf { it > 0L } ?: Long.MAX_VALUE
        seekTo((currentPosition + deltaMs).coerceIn(0L, end))
    }

    private fun duration(): Long? = if (time.positionMs() == null) null else time.durationMs() ?: C.TIME_UNSET

    private fun buffered(): Long? = time.positionMs()?.let { at ->
        val ahead = super.getTotalBufferedDuration().coerceAtLeast(0L)
        time.durationMs()?.let { minOf(at + ahead, it) } ?: (at + ahead)
    }
}
