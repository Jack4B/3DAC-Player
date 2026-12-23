package pl.radiodrive.app.data

/** "W trakcie": when its episodes were listened to, and which of them have been waiting for long. */
object StartedEpisodes {
    private const val DAY_MS = 24L * 60 * 60 * 1000
    /** Not touched for this long: worth asking whether it is still wanted. */
    const val LONG_AGO_DAYS = 30
    private const val MAX = 500

    /** [audioUrls] are being listened to now; the oldest ones are forgotten first. */
    fun heard(before: Map<String, Long>, audioUrls: Collection<String>, nowMs: Long): Map<String, Long> {
        val all = before + audioUrls.associateWith { nowMs }
        return if (all.size <= MAX) all else all.entries.sortedByDescending { it.value }.take(MAX).associate { it.key to it.value }
    }

    /** What is known from "Ostatnio odtwarzane" and from the noted times. */
    fun times(noted: Map<String, Long>, recent: List<RecentPlay>): Map<String, Long> {
        val played = PodcastResume.lastPlayed(recent)
        return (noted.keys + played.keys).associateWith { maxOf(noted[it] ?: 0L, played[it] ?: 0L) }
    }

    /**
     * Those without a time were heard before the times were noted (3.8.20). Their own order is known
     * all the same: a position saved goes to the end of [progress].
     */
    fun lastHeardFirst(started: List<FeedEpisode>, progress: Map<String, Long>, heardAt: Map<String, Long>): List<FeedEpisode> {
        val turn = progress.keys.withIndex().associate { (i, url) -> url to i }
        return started.sortedWith(
            compareByDescending<FeedEpisode> { heardAt[it.episode.audioUrl] ?: 0L }.thenByDescending { turn[it.episode.audioUrl] ?: -1 }
        )
    }

    /** Left alone for over [LONG_AGO_DAYS]; without a time, only what was published before that. */
    fun longAgo(started: List<FeedEpisode>, heardAt: Map<String, Long>, nowMs: Long): List<FeedEpisode> {
        val limit = nowMs - LONG_AGO_DAYS * DAY_MS
        return started.filter { (heardAt[it.episode.audioUrl] ?: it.episode.pubDateMs.takeIf { d -> d > 0L } ?: nowMs) < limit }
    }
}
