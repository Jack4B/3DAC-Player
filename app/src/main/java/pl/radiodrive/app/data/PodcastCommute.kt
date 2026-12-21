package pl.radiodrive.app.data

import kotlin.math.abs

/** One episode for the drive, with what is left of it (at its podcast's speed). */
data class CommuteEpisode(val item: FeedEpisode, val minutes: Int)

/** "Dojazd" podcast picks: one episode that fits the trip, and a set of shorter ones that fill it. */
data class PodcastCommutePlan(
    val targetMinutes: Int,
    val single: CommuteEpisode?,
    val set: List<CommuteEpisode>
) {
    val setMinutes: Int get() = set.sumOf { it.minutes }
    val isEmpty: Boolean get() = single == null && set.isEmpty()
}

object PodcastCommute {
    /** Minutes still to hear, at [speed]; 0 when unknown (no length) or finished. */
    fun remainingMinutes(ep: PodcastEpisode, stored: Long?, speed: Float): Int {
        if (ep.durationMs <= 0L || stored == PodcastCodec.FINISHED) return 0
        val left = (ep.durationMs - (stored ?: 0L).coerceAtLeast(0L)).coerceAtLeast(0L)
        return (left / speed.coerceAtLeast(0.5f) / 60_000.0).toInt()
    }

    /**
     * [candidates] in order of preference ("Do posłuchania", then started, then new). The single
     * pick is the episode closest to the trip (70–115 % of it); the set adds episodes in order of
     * preference while they fit, and is offered only with two or more.
     */
    fun plan(
        targetMinutes: Int,
        candidates: List<FeedEpisode>,
        progress: Map<String, Long>,
        speedOf: (String) -> Float,
        nowMs: Long
    ): PodcastCommutePlan {
        val usable = candidates
            .distinctBy { it.episode.audioUrl }
            .filterNot { it.episode.isUpcoming(nowMs) }
            .map { CommuteEpisode(it, remainingMinutes(it.episode, progress[it.episode.audioUrl], speedOf(it.subscription.feedUrl))) }
            .filter { it.minutes >= 3 }
        val single = usable
            .filter { it.minutes in (targetMinutes * 0.7).toInt()..(targetMinutes * 1.15).toInt() }
            .minByOrNull { abs(it.minutes - targetMinutes) }
        val set = ArrayList<CommuteEpisode>()
        var total = 0
        val limit = (targetMinutes * 1.1).toInt()
        for (c in usable) {
            if (c == single) continue
            if (total + c.minutes <= limit) {
                set += c
                total += c.minutes
            }
            if (total >= targetMinutes * 0.85) break
        }
        val goodSet = set.size >= 2 && total >= targetMinutes * 0.6
        return PodcastCommutePlan(targetMinutes, single, if (goodSet) set else emptyList())
    }
}
