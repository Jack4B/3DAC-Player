package pl.radiodrive.app.data

import kotlin.math.ln
import kotlin.math.pow

/** User's podcast groups ("Polityka", "Historia"…): each podcast is in one group or in none. */
object PodcastGroups {
    const val MAX_NAME = 30

    /** Groups that hold a followed podcast, alphabetically. */
    fun names(subs: List<PodcastSubscription>, extras: ExtrasSettings): List<String> =
        subs.map { groupOf(it.feedUrl, extras) }.filter { it.isNotBlank() }.distinct().sortedBy { it.lowercase() }

    fun groupOf(feedUrl: String, extras: ExtrasSettings): String = extras.prefsFor(feedUrl).group

    fun inGroup(subs: List<PodcastSubscription>, group: String, extras: ExtrasSettings): List<PodcastSubscription> =
        subs.filter { groupOf(it.feedUrl, extras) == group }

    /** Puts podcasts in a group (blank = in none). "historia" joins an existing "Historia". */
    fun assign(extras: ExtrasSettings, feedUrls: Collection<String>, name: String): ExtrasSettings {
        val clean = name.trim().replace(Regex("\\s+"), " ").take(MAX_NAME)
        val existing = extras.podcastPrefs.values.map { it.group }.firstOrNull { it.equals(clean, ignoreCase = true) }
        val group = existing ?: clean
        return feedUrls.fold(extras) { e, url -> e.withPrefs(url, e.prefsFor(url).copy(group = group)) }
    }
}

/** Favourite podcasts: their new episodes go to "Do posłuchania" on their own. */
object PodcastAutoQueue {
    const val OFF = 0
    const val AT_END = 1
    const val AT_FRONT = 2
    const val MAX_REMEMBERED = 2_000

    /**
     * Queues episodes published since the podcast became a favourite. Each is queued once: taken off
     * the list by hand, it stays off. Unchanged [extras] come back as the same object.
     */
    fun apply(
        extras: ExtrasSettings,
        subs: List<PodcastSubscription>,
        feeds: Map<String, PodcastFeed>,
        progress: Map<String, Long>,
        nowMs: Long
    ): ExtrasSettings {
        val favourites = subs.filter { extras.prefsFor(it.feedUrl).autoQueue != OFF }
        if (favourites.isEmpty()) return extras
        val done = extras.podcastAutoQueued.toSet()
        // newest first
        val fresh = PodcastInbox.episodes(favourites, feeds, extras, progress, nowMs).filter {
            it.episode.audioUrl !in done && it.episode.pubDateMs > extras.prefsFor(it.subscription.feedUrl).autoQueueSinceMs
        }
        if (fresh.isEmpty()) return extras
        val (front, end) = fresh.partition { extras.prefsFor(it.subscription.feedUrl).autoQueue == AT_FRONT }
        // Counted as added when published: queued by two phones, it stays off once either takes it off.
        fun items(list: List<FeedEpisode>) = list.map { QueuedEpisode(it.subscription, it.episode, addedAtMs = it.episode.pubDateMs) }
        val queue = (items(front) + extras.podcastQueue + items(end.asReversed())).take(PodcastQueue.MAX_SIZE)
        return extras.copy(
            podcastQueue = queue,
            podcastAutoQueued = (extras.podcastAutoQueued + fresh.map { it.episode.audioUrl }).takeLast(MAX_REMEMBERED)
        )
    }
}

/**
 * "Dla Ciebie": new episodes of the podcasts one actually listens to, worked out on the phone from
 * listening time and episodes left unfinished. Nothing is sent anywhere.
 */
object PodcastRecommendations {
    private const val DAY_MS = 24L * 60 * 60 * 1000
    private const val MIN_LISTENED_MS = 10 * 60_000L
    /** Age at which an episode counts half as much. */
    private const val HALF_LIFE_DAYS = 3.0

    /** How much each podcast is liked: listening time, less for episodes dropped early. */
    fun affinity(
        subs: List<PodcastSubscription>,
        feeds: Map<String, PodcastFeed>,
        progress: Map<String, Long>,
        listenedMs: Map<String, Long>,
        nowMs: Long
    ): Map<String, Double> = subs.mapNotNull { sub ->
        val listened = listenedMs[sub.feedUrl] ?: 0L
        if (listened < MIN_LISTENED_MS) return@mapNotNull null
        val dropped = feeds[sub.feedUrl]?.episodes.orEmpty().count { ep ->
            val pos = progress[ep.audioUrl] ?: return@count false
            val early = if (ep.durationMs > 0) pos < ep.durationMs / 2 else pos < MIN_LISTENED_MS
            pos > 0L && early && nowMs - ep.pubDateMs > 7 * DAY_MS
        }
        sub.feedUrl to ln(1.0 + listened / 60_000.0) / (1.0 + 0.5 * dropped)
    }.toMap()

    /** At most one episode per podcast; empty until there are two podcasts to choose between. */
    fun pick(inbox: List<FeedEpisode>, affinity: Map<String, Double>, nowMs: Long, limit: Int = 3): List<FeedEpisode> {
        if (affinity.size < 2) return emptyList()
        return inbox.mapNotNull { fe ->
            val liking = affinity[fe.subscription.feedUrl] ?: return@mapNotNull null
            val days = (nowMs - fe.episode.pubDateMs).coerceAtLeast(0L) / DAY_MS.toDouble()
            fe to liking * 0.5.pow(days / HALF_LIFE_DAYS)
        }.sortedByDescending { it.second }.map { it.first }.distinctBy { it.subscription.feedUrl }.take(limit)
    }

    /** Suggested channels, categories one listens to first; the rest keep their order. */
    fun orderCatalog(channels: List<CatalogChannel>, listenedMs: Map<String, Long>): List<CatalogChannel> {
        val byCategory = channels.groupBy { it.category }
            .mapValues { (_, list) -> list.sumOf { listenedMs[YouTubeChannels.feedUrlFor(it.channelId)] ?: 0L } }
        return channels.sortedByDescending { byCategory[it.category] ?: 0L }
    }

    /**
     * Listening time per podcast: measured since 3.8.1, and before that at least what
     * "Ostatnio odtwarzane" remembers, so the suggestions do not start from nothing.
     */
    fun listened(measuredMs: Map<String, Long>, recent: List<RecentPlay>): Map<String, Long> {
        val remembered = recent.filter { it.kind == RecentKind.PODCAST && it.feedUrl.isNotBlank() }
            .groupBy { it.feedUrl }.mapValues { (_, l) -> l.sumOf { it.positionMs.coerceAtLeast(0L) } }
        return (measuredMs.keys + remembered.keys).associateWith { maxOf(measuredMs[it] ?: 0L, remembered[it] ?: 0L) }
    }
}

/** What the search field of the Podcasts tab looks through. */
enum class PodcastSearchMode(val prefix: String) { PODCASTS("p|"), YOUTUBE("y|"), MY_EPISODES("e|") }

/** Last searches in the Podcasts tab: "p|historia", "y|kanał zero" or "e|dukaj" (own episodes), newest first. */
object PodcastSearchHistory {
    const val MAX = 12

    data class Entry(val query: String, val mode: PodcastSearchMode)

    fun add(list: List<String>, query: String, mode: PodcastSearchMode): List<String> {
        val q = query.trim().take(100)
        if (q.length < 2) return list
        val key = mode.prefix + q
        return (listOf(key) + list.filterNot { it.equals(key, ignoreCase = true) }).take(MAX)
    }

    fun entries(list: List<String>): List<Entry> = list.mapNotNull { s ->
        PodcastSearchMode.entries.firstOrNull { s.startsWith(it.prefix) }?.let { Entry(s.drop(it.prefix.length), it) }
    }
}
