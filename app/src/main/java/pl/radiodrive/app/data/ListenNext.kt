package pl.radiodrive.app.data

/**
 * "Słuchaj dalej": one tap and the podcasts simply go on. First what was left unfinished, then new
 * episodes of favourites, then "Do posłuchania", then other new episodes.
 */
object ListenNext {
    const val TITLE = "Słuchaj dalej"
    const val MAX = 20
    private const val DAY_MS = 24L * 60 * 60 * 1000
    /** An episode left longer ago was probably given up. */
    private const val UNFINISHED_DAYS = 14
    private const val MAX_UNFINISHED = 3

    fun build(
        subs: List<PodcastSubscription>,
        feeds: Map<String, PodcastFeed>,
        extras: ExtrasSettings,
        progress: Map<String, Long>,
        recent: List<RecentPlay>,
        nowMs: Long
    ): List<QueuedEpisode> = build(
        extras, progress, recent, PodcastInbox.episodes(subs, feeds, extras, progress, nowMs), nowMs
    ) { feedUrl, audioUrl ->
        feeds[feedUrl]?.let { feed ->
            feed.episodes.firstOrNull { it.audioUrl == audioUrl }?.let { ep ->
                val sub = subs.firstOrNull { it.feedUrl == feedUrl }
                QueuedEpisode(if (sub != null) PodcastLibrary.mergeSubscription(sub, feed.subscription) else feed.subscription, ep)
            }
        }
    }

    /** [inbox]: new episodes, newest first. [find]: an episode of a followed podcast by feed and audio url. */
    fun build(
        extras: ExtrasSettings,
        progress: Map<String, Long>,
        recent: List<RecentPlay>,
        inbox: List<FeedEpisode>,
        nowMs: Long,
        find: (feedUrl: String, audioUrl: String) -> QueuedEpisode?
    ): List<QueuedEpisode> {
        val queue = PodcastQueue.withoutFinished(extras.podcastQueue, progress)
        val unfinished = recent
            .filter { it.kind == RecentKind.PODCAST && nowMs - it.playedAtMs <= UNFINISHED_DAYS * DAY_MS }
            .filter { (progress[it.trackUri] ?: 0L) > 0L }
            .sortedByDescending { it.playedAtMs }
            .take(MAX_UNFINISHED)
            .map { r -> queue.firstOrNull { it.audioUrl == r.trackUri } ?: find(r.feedUrl, r.trackUri) ?: r.toQueued() }
        val new = inbox.map { QueuedEpisode(it.subscription, it.episode) }
        fun favourite(q: QueuedEpisode) = extras.prefsFor(q.subscription.feedUrl).autoQueue != PodcastAutoQueue.OFF
        val (favouriteQueued, otherQueued) = queue.partition(::favourite)
        val (favouriteNew, otherNew) = new.partition(::favourite)
        return (unfinished + favouriteNew + favouriteQueued + otherQueued + otherNew.distinctBy { it.subscription.feedUrl })
            .filterNot { it.episode.isUpcoming(nowMs) }
            .distinctBy { it.audioUrl }
            .take(MAX)
    }

    /**
     * What waits in the player after the app was closed: the episode played last ([lastUrl]), then
     * [next]. A finished one gives way to the rest; one missing from [next] comes from the history.
     */
    fun afterRestart(lastUrl: String, next: List<QueuedEpisode>, recent: List<RecentPlay>, progress: Map<String, Long>): List<QueuedEpisode> {
        if (progress[lastUrl] == PodcastCodec.FINISHED) return next
        val last = next.firstOrNull { it.audioUrl == lastUrl }
            ?: recent.firstOrNull { it.kind == RecentKind.PODCAST && it.trackUri == lastUrl }?.toQueued()
            ?: return next
        return (listOf(last) + next.filter { it.audioUrl != lastUrl }).take(MAX)
    }

    /** What is left to hear, as far as the lengths are known. */
    fun remainingMs(items: List<QueuedEpisode>, progress: Map<String, Long>): Long = items.sumOf { q ->
        (q.episode.durationMs - (progress[q.audioUrl] ?: 0L).coerceAtLeast(0L)).coerceAtLeast(0L)
    }

    /** "1 odcinek", "3 odcinki", "12 odcinków". */
    fun countLabel(n: Int): String = when {
        n == 1 -> "1 odcinek"
        n % 10 in 2..4 && n % 100 !in 12..14 -> "$n odcinki"
        else -> "$n odcinków"
    }

    /** An episode of a podcast that is not followed, or a single shared video. */
    private fun RecentPlay.toQueued() = QueuedEpisode(
        PodcastSubscription(feedUrl, subtitle.ifBlank { "Podcast" }, "", artwork),
        PodcastEpisode(guid = trackUri, title = title, audioUrl = trackUri, durationMs = durationMs, imageUrl = artwork)
    )
}
