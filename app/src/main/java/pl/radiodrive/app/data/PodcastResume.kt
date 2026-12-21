package pl.radiodrive.app.data

/**
 * How far an episode goes back when it is picked up again: the longer the break, the more, so the
 * thread comes back. The same everywhere: in the app, from the notification and in the car.
 */
object PodcastResume {
    private const val MINUTE_MS = 60_000L
    private const val HOUR_MS = 60 * MINUTE_MS
    private const val DAY_MS = 24 * HOUR_MS
    /** From this rewind on, the app says that it went back. */
    const val TELL_FROM_MS = 30_000L

    /** [awayMs] null: it is not known when it was last played. */
    fun rewindMs(awayMs: Long?): Long = when {
        awayMs == null -> 15_000L
        awayMs >= 7 * DAY_MS -> 60_000L
        awayMs >= DAY_MS -> 30_000L
        awayMs >= HOUR_MS -> 15_000L
        else -> 5_000L
    }

    /**
     * After a pause with the episode still open. A short one goes on from the same word. A YouTube
     * stream has to be opened again to go back, so there it takes a longer break.
     */
    fun rewindAfterPauseMs(pausedMs: Long, youTube: Boolean): Long =
        if (pausedMs < (if (youTube) HOUR_MS else 10 * MINUTE_MS)) 0L else rewindMs(pausedMs)

    /** Where to start an episode left at [storedMs] (0 or [PodcastCodec.FINISHED]: from the beginning). */
    fun startMs(storedMs: Long, lastPlayedAtMs: Long?, nowMs: Long, skipIntroSec: Int, durationMs: Long): Long {
        val resume = if (storedMs > 0L) (storedMs - rewindMs(awayMs(lastPlayedAtMs, nowMs))).coerceAtLeast(0L) else 0L
        return PodcastAutomation.startPositionMs(resume, skipIntroSec, durationMs)
    }

    fun awayMs(lastPlayedAtMs: Long?, nowMs: Long): Long? =
        lastPlayedAtMs?.takeIf { it > 0L }?.let { (nowMs - it).coerceAtLeast(0L) }

    /** When each episode was last played (audio url -> time), from "Ostatnio odtwarzane". */
    fun lastPlayed(recent: List<RecentPlay>): Map<String, Long> =
        recent.filter { it.kind == RecentKind.PODCAST }.associate { it.trackUri to it.playedAtMs }

    fun message(rewindMs: Long): String =
        if (rewindMs >= MINUTE_MS) "Dłuższa przerwa – cofnięto o minutę dla przypomnienia." else "Dłuższa przerwa – cofnięto o ${rewindMs / 1000} s dla przypomnienia."
}
