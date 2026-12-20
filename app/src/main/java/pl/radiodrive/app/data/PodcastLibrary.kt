package pl.radiodrive.app.data

/** Episode lists of all subscriptions, from the disk cache and refreshed on demand. */
data class PodcastLibraryState(
    val feeds: Map<String, PodcastFeed> = emptyMap(),
    val refreshing: Boolean = false,
    val lastRefreshMs: Long = 0L
)

/** One episode inside a known feed, so it can be played with the rest of that feed as the queue. */
data class FeedEpisode(val feed: PodcastFeed, val index: Int) {
    val episode: PodcastEpisode get() = feed.episodes[index]
    val subscription: PodcastSubscription get() = feed.subscription
}

/** "What is new" logic for the Podcasts tab. Pure functions, so they can be unit-tested. */
object PodcastLibrary {
    private const val DAY_MS = 24L * 60 * 60 * 1000
    /** An episode counts as new for this long after it was published. */
    const val NEW_WINDOW_DAYS = 14
    /** A daily show must not push every other podcast out of "Nowe odcinki". */
    const val MAX_PER_PODCAST = 3

    /** Unfinished, never started episodes from the last [NEW_WINDOW_DAYS] days. */
    fun isNew(ep: PodcastEpisode, progress: Map<String, Long>, nowMs: Long): Boolean =
        progress[ep.audioUrl] == null &&
            ep.pubDateMs > 0L &&
            nowMs - ep.pubDateMs in 0L..NEW_WINDOW_DAYS * DAY_MS

    fun newCount(feed: PodcastFeed?, progress: Map<String, Long>, nowMs: Long): Int =
        feed?.episodes?.count { isNew(it, progress, nowMs) } ?: 0

    /**
     * Newest episodes across [subscriptions] that are not finished yet, newest first,
     * at most [MAX_PER_PODCAST] per podcast. Uses the subscription's own title and cover.
     */
    fun latestEpisodes(
        subscriptions: List<PodcastSubscription>,
        feeds: Map<String, PodcastFeed>,
        progress: Map<String, Long>,
        nowMs: Long,
        limit: Int = 20
    ): List<FeedEpisode> = subscriptions.flatMap { sub ->
        val feed = feeds[sub.feedUrl] ?: return@flatMap emptyList()
        val withSub = feed.copy(subscription = mergeSubscription(sub, feed.subscription))
        withSub.episodes.indices
            .filter { i ->
                val ep = withSub.episodes[i]
                progress[ep.audioUrl] != PodcastCodec.FINISHED && ep.pubDateMs in 1L..nowMs + DAY_MS
            }
            .take(MAX_PER_PODCAST)
            .map { FeedEpisode(withSub, it) }
    }.distinctBy { it.episode.audioUrl }.sortedByDescending { it.episode.pubDateMs }.take(limit)

    /** The stored subscription wins for the title; the feed fills in a missing cover or author. */
    fun mergeSubscription(stored: PodcastSubscription, fromFeed: PodcastSubscription): PodcastSubscription = stored.copy(
        title = stored.title.ifBlank { fromFeed.title },
        author = stored.author.ifBlank { fromFeed.author },
        imageUrl = stored.imageUrl.ifBlank { fromFeed.imageUrl }
    )
}
