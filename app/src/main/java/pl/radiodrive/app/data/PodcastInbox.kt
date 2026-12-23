package pl.radiodrive.app.data

import java.time.Instant
import java.time.ZoneId
import java.time.temporal.ChronoUnit

/**
 * The "Nowe" inbox: every episode published after a podcast was followed stays here until it is
 * played, started, marked played, skipped or queued, so nothing slips by with many subscriptions.
 * Optionally, episodes older than [ExtrasSettings.podcastAutoHideDays] drop out on their own.
 */
object PodcastInbox {
    private const val DAY_MS = 24L * 60 * 60 * 1000
    const val DEFAULT_AUTO_HIDE_DAYS = 30
    val AUTO_HIDE_CHOICES = listOf(7, 14, 30, 0)
    /** Podcasts followed before the inbox existed keep the last two weeks as new, like before. */
    const val MIGRATION_LOOKBACK_DAYS = 14
    /** A newly followed podcast brings its last week, not its whole back catalogue. */
    const val NEW_SUBSCRIPTION_LOOKBACK_DAYS = 7
    /** The tab's preview: a few per podcast, so a daily show does not hide the rest. */
    const val PREVIEW_SIZE = 8
    const val PREVIEW_PER_PODCAST = 3
    const val MAX_DISMISSED = 3_000

    fun inboxStart(extras: ExtrasSettings, feedUrl: String, nowMs: Long): Long =
        extras.podcastSubscribedAt[feedUrl]
            ?: extras.podcastInboxSinceMs.takeIf { it > 0L }
            ?: (nowMs - MIGRATION_LOOKBACK_DAYS * DAY_MS)

    fun isInInbox(
        ep: PodcastEpisode,
        feedUrl: String,
        extras: ExtrasSettings,
        progress: Map<String, Long>,
        queued: Set<String>,
        dismissed: Set<String>,
        nowMs: Long
    ): Boolean {
        if (ep.pubDateMs <= 0L || ep.pubDateMs > nowMs + DAY_MS) return false
        if (ep.isUpcoming(nowMs)) return false // announced, shown under "Wkrótce"
        if (ep.pubDateMs <= inboxStart(extras, feedUrl, nowMs)) return false
        if (progress.containsKey(ep.audioUrl)) return false // started or finished
        if (ep.audioUrl in queued || ep.audioUrl in dismissed) return false
        val hideDays = extras.prefsFor(feedUrl).autoHideDays.takeIf { it >= 0 } ?: extras.podcastAutoHideDays
        return hideDays <= 0 || nowMs - ep.pubDateMs <= hideDays * DAY_MS
    }

    /** All inbox episodes across [subs], newest first. */
    fun episodes(
        subs: List<PodcastSubscription>,
        feeds: Map<String, PodcastFeed>,
        extras: ExtrasSettings,
        progress: Map<String, Long>,
        nowMs: Long
    ): List<FeedEpisode> {
        val queued = extras.podcastQueue.map { it.audioUrl }.toSet()
        val dismissed = extras.podcastDismissed.toSet()
        return subs.flatMap { sub ->
            val feed = feeds[sub.feedUrl] ?: return@flatMap emptyList()
            val withSub = feed.copy(subscription = PodcastLibrary.mergeSubscription(sub, feed.subscription))
            withSub.episodes.indices
                .filter { isInInbox(withSub.episodes[it], sub.feedUrl, extras, progress, queued, dismissed, nowMs) }
                .map { FeedEpisode(withSub, it) }
        }.distinctBy { it.episode.audioUrl }.sortedByDescending { it.episode.pubDateMs }
    }

    fun count(feed: PodcastFeed?, extras: ExtrasSettings, progress: Map<String, Long>, nowMs: Long): Int {
        if (feed == null) return 0
        val queued = extras.podcastQueue.map { it.audioUrl }.toSet()
        val dismissed = extras.podcastDismissed.toSet()
        return feed.episodes.count { isInInbox(it, feed.subscription.feedUrl, extras, progress, queued, dismissed, nowMs) }
    }

    /** Announced premieres and live streams ("Wkrótce"), soonest first; unknown times last. */
    fun upcoming(subs: List<PodcastSubscription>, feeds: Map<String, PodcastFeed>, nowMs: Long): List<FeedEpisode> =
        subs.flatMap { sub ->
            val feed = feeds[sub.feedUrl] ?: return@flatMap emptyList()
            val withSub = feed.copy(subscription = PodcastLibrary.mergeSubscription(sub, feed.subscription))
            withSub.episodes.indices.filter { withSub.episodes[it].isUpcoming(nowMs) }.map { FeedEpisode(withSub, it) }
        }.distinctBy { it.episode.audioUrl }
            .sortedBy { fe -> fe.episode.scheduledMs.takeIf { it > 0L } ?: Long.MAX_VALUE }

    /** Started but not finished ("W trakcie"), last listened to first. */
    fun inProgress(
        subs: List<PodcastSubscription>,
        feeds: Map<String, PodcastFeed>,
        progress: Map<String, Long>,
        heardAt: Map<String, Long> = emptyMap()
    ): List<FeedEpisode> {
        val started = subs.flatMap { sub ->
            val feed = feeds[sub.feedUrl] ?: return@flatMap emptyList()
            val withSub = feed.copy(subscription = PodcastLibrary.mergeSubscription(sub, feed.subscription))
            withSub.episodes.indices
                .filter { i -> progress[withSub.episodes[i].audioUrl].let { it != null && it > 0L && it != PodcastCodec.FINISHED } }
                .map { FeedEpisode(withSub, it) }
        }.distinctBy { it.episode.audioUrl }
        return StartedEpisodes.lastHeardFirst(started, progress, heardAt)
    }

    /** The few shown in the tab: newest first, at most [perPodcast] from one podcast. */
    fun preview(all: List<FeedEpisode>, size: Int = PREVIEW_SIZE, perPodcast: Int = PREVIEW_PER_PODCAST): List<FeedEpisode> {
        val taken = HashMap<String, Int>()
        return all.filter { fe ->
            val n = taken[fe.subscription.feedUrl] ?: 0
            if (n >= perPodcast) false else { taken[fe.subscription.feedUrl] = n + 1; true }
        }.take(size)
    }

    enum class DateGroup(val label: String) { TODAY("Dzisiaj"), YESTERDAY("Wczoraj"), WEEK("W tym tygodniu"), EARLIER("Wcześniej") }

    fun groupOf(pubDateMs: Long, nowMs: Long, zone: ZoneId = ZoneId.systemDefault()): DateGroup {
        val day = Instant.ofEpochMilli(pubDateMs).atZone(zone).toLocalDate()
        val today = Instant.ofEpochMilli(nowMs).atZone(zone).toLocalDate()
        val days = ChronoUnit.DAYS.between(day, today)
        return when {
            days <= 0L -> DateGroup.TODAY
            days == 1L -> DateGroup.YESTERDAY
            days < 7L -> DateGroup.WEEK
            else -> DateGroup.EARLIER
        }
    }

    /** Subscriptions without a start date get one: the migration window once, else the last week. */
    fun withStartDates(extras: ExtrasSettings, subs: List<PodcastSubscription>, nowMs: Long): ExtrasSettings {
        val firstRun = extras.podcastInboxSinceMs <= 0L
        val since = if (firstRun) nowMs - MIGRATION_LOOKBACK_DAYS * DAY_MS else extras.podcastInboxSinceMs
        val missing = subs.map { it.feedUrl }.filter { it !in extras.podcastSubscribedAt }
        val start = if (firstRun) since else nowMs - NEW_SUBSCRIPTION_LOOKBACK_DAYS * DAY_MS
        val kept = extras.podcastSubscribedAt.filterKeys { k -> subs.any { it.feedUrl == k } }
        if (missing.isEmpty() && !firstRun && kept.size == extras.podcastSubscribedAt.size) return extras
        return extras.copy(
            podcastInboxSinceMs = since,
            podcastSubscribedAt = kept + missing.associateWith { start }
        )
    }

    /** Skipped episodes, newest last, capped. */
    fun dismiss(current: List<String>, urls: Collection<String>): List<String> =
        (current.filterNot { it in urls } + urls).takeLast(MAX_DISMISSED)
}
