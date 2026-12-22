package pl.radiodrive.app.data

import pl.radiodrive.app.audio.LibrarySearch

/** Episode lists of all subscriptions, from the disk cache and refreshed on demand. */
data class PodcastLibraryState(
    val feeds: Map<String, PodcastFeed> = emptyMap(),
    val refreshing: Boolean = false,
    val lastRefreshMs: Long = 0L,
    /** Subscriptions whose feed could not be fetched in the last refresh. */
    val failed: Set<String> = emptySet()
)

/** A YouTube link shared to the app: the channel to follow and, for a video, the video itself. */
data class SharedYouTubeState(
    val loading: Boolean = true,
    val meta: YouTubeLinkMeta? = null,
    val channel: PodcastSubscription? = null,
    val subscribed: Boolean = false,
    val error: String = ""
)

/** Podcasts just removed, while "Cofnij" can still bring them back. */
data class PodcastRemoval(val titles: List<String>, val withData: Boolean) {
    val label: String get() = if (titles.size == 1) "Usunięto „${titles.first()}”" else "Usunięto ${titles.size} podcasty"
}

/** The "Subskrypcje YouTube" import: channels from Takeout, which to add and how. */
data class YouTubeSubsImportState(
    val rows: List<YouTubeChannelRow> = emptyList(),
    val loading: Boolean = false,
    /** Looking for each channel's audio podcast in Apple's directory. */
    val checking: Boolean = false,
    val checked: Int = 0,
    /** Channel id -> the creator's audio podcast (RSS), when one was found. */
    val rss: Map<String, PodcastSubscription> = emptyMap(),
    val error: String = "",
    /** The list came from the signed-in YouTube account (not a Takeout file). */
    val fromAccount: Boolean = false,
    /** Channels to tick at once (e.g. new subscriptions since the last check). */
    val preselected: Set<String> = emptySet()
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

    // ---------- "Zarządzaj": order and health ----------

    const val SORT_CUSTOM = "custom"
    const val SORT_TITLE = "title"
    const val SORT_LATEST = "latest"
    const val SORT_NEW = "new"
    val SORT_MODES = listOf(SORT_CUSTOM, SORT_TITLE, SORT_LATEST, SORT_NEW)
    /** A podcast with nothing new for this long is listed as inactive. */
    const val INACTIVE_DAYS = 90

    fun sortLabel(mode: String): String = when (mode) {
        SORT_TITLE -> "Alfabetycznie"
        SORT_LATEST -> "Najnowszy odcinek"
        SORT_NEW -> "Najwięcej nowych"
        else -> "Własna kolejność"
    }

    fun latestPubDate(feed: PodcastFeed?): Long = feed?.episodes?.maxOfOrNull { it.pubDateMs } ?: 0L

    /** Known to publish (has dated episodes) but nothing for [INACTIVE_DAYS]. */
    fun isInactive(feed: PodcastFeed?, nowMs: Long): Boolean {
        val latest = latestPubDate(feed)
        return latest > 0L && nowMs - latest > INACTIVE_DAYS * DAY_MS
    }

    /** Subscriptions in the chosen order; the stored list order is the custom one. */
    fun sorted(
        subs: List<PodcastSubscription>,
        mode: String,
        feeds: Map<String, PodcastFeed>,
        progress: Map<String, Long>,
        nowMs: Long,
        newCountOf: (String) -> Int = { newCount(feeds[it], progress, nowMs) }
    ): List<PodcastSubscription> = when (mode) {
        SORT_TITLE -> subs.sortedBy { LibrarySearchKey.of(it.title) }
        SORT_LATEST -> subs.sortedByDescending { latestPubDate(feeds[it.feedUrl]) }
        SORT_NEW -> subs.sortedWith(
            compareByDescending<PodcastSubscription> { newCountOf(it.feedUrl) }
                .thenByDescending { latestPubDate(feeds[it.feedUrl]) }
        )
        else -> subs
    }

    /** Moves the subscription at [from] one step up (-1) or down (+1) in the custom order. */
    fun move(subs: List<PodcastSubscription>, feedUrl: String, delta: Int): List<PodcastSubscription> {
        val from = subs.indexOfFirst { it.feedUrl == feedUrl }
        val to = from + delta
        if (from < 0 || to !in subs.indices) return subs
        return subs.toMutableList().apply { add(to, removeAt(from)) }
    }

    /** The stored subscription wins for the title; the feed fills in a missing cover or author. */
    fun mergeSubscription(stored: PodcastSubscription, fromFeed: PodcastSubscription): PodcastSubscription = stored.copy(
        title = stored.title.ifBlank { fromFeed.title },
        author = stored.author.ifBlank { fromFeed.author },
        imageUrl = stored.imageUrl.ifBlank { fromFeed.imageUrl }
    )
}

/** Accent- and case-blind sort key ("Żurnalista" sorts with "Z"). */
internal object LibrarySearchKey {
    fun of(s: String): String = LibrarySearch.normalize(s)
}
