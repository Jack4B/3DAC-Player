package pl.radiodrive.app.data

import java.util.Locale

/** Which episodes are kept on the phone, and what makes room when their space is limited. */
object PodcastDownloads {
    /** Limits to choose from, in MB; 0 = none. */
    val LIMITS_MB = listOf(0, 1024, 2048, 5120)
    /** Episodes from the top of "Słuchaj dalej" that are kept ready. */
    const val PREFETCH = 3

    /** A downloaded file; [key] is [PodcastAutomation.fileKey] of its address. */
    data class Saved(val key: String, val bytes: Long, val savedAtMs: Long)

    /**
     * Episodes to keep, the most needed first: the start of "Słuchaj dalej", "Do posłuchania", then the
     * newest of each podcast. YouTube is never downloaded.
     */
    fun wanted(listenNext: List<QueuedEpisode>, queue: List<QueuedEpisode>, newest: List<PodcastEpisode>, prefetch: Boolean): List<String> {
        val next = if (prefetch) listenNext.filter { PodcastCodec.isHttpUrl(it.audioUrl) }.take(PREFETCH) else emptyList()
        return (next.map { it.audioUrl } + queue.map { it.audioUrl } + newest.sortedByDescending { it.pubDateMs }.map { it.audioUrl })
            .filter { PodcastCodec.isHttpUrl(it) }
            .distinct()
    }

    /**
     * Downloaded by hand and still needed: until the end of the episode, or, when it had been finished
     * before ([again]), until it is heard once more (the player deletes it then).
     */
    fun keptByHand(kept: List<String>, again: Collection<String>, finished: (String) -> Boolean): List<String> =
        kept.filter { !finished(it) || it in again }

    /**
     * Files to delete so that [needBytes] more fit in [limitBytes]: finished episodes first, then the
     * oldest nobody waits for, then the least needed of [wanted]. Those in [untouchable] stay. Null when
     * that would not be enough (nothing is deleted then).
     */
    fun toFree(
        saved: List<Saved>,
        limitBytes: Long,
        needBytes: Long,
        finished: Set<String>,
        wanted: List<String>,
        untouchable: Set<String>
    ): List<Saved>? {
        var over = saved.sumOf { it.bytes } + needBytes - limitBytes
        if (limitBytes <= 0L || over <= 0L) return emptyList()
        val rank = wanted.withIndex().associate { (i, key) -> key to i }
        val order = saved.filterNot { it.key in untouchable }.sortedWith(
            compareByDescending<Saved> { it.key in finished }
                .thenBy { it.key in rank }
                .thenByDescending { rank[it.key] ?: 0 }
                .thenBy { it.savedAtMs }
        )
        val free = mutableListOf<Saved>()
        for (s in order) {
            if (over <= 0L) break
            free += s
            over -= s.bytes
        }
        // Not enough room for one more; without [needBytes] whatever can go should go.
        return if (over > 0L && needBytes > 0L) null else free
    }

    /** "640 MB", "1,2 GB" */
    fun sizeLabel(bytes: Long): String {
        val mb = bytes / (1024.0 * 1024.0)
        return when {
            bytes <= 0L -> "0 MB"
            mb < 1.0 -> "poniżej 1 MB"
            mb < 1000.0 -> "${mb.toInt()} MB"
            else -> "%.1f GB".format(Locale.forLanguageTag("pl-PL"), mb / 1024.0)
        }
    }

    fun limitLabel(mb: Int): String = if (mb <= 0) "Bez limitu" else "${mb / 1024} GB"
}
