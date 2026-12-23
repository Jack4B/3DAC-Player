package pl.radiodrive.app.ui.podcast

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import pl.radiodrive.app.data.EpisodeBookmark
import pl.radiodrive.app.data.FeedEpisode
import pl.radiodrive.app.data.ListenNext
import pl.radiodrive.app.data.PodcastCodec
import pl.radiodrive.app.data.PodcastEpisode
import pl.radiodrive.app.data.PodcastFeed
import pl.radiodrive.app.data.PodcastLibrary
import pl.radiodrive.app.data.PodcastQueue
import pl.radiodrive.app.data.PodcastResume
import pl.radiodrive.app.data.PodcastStore
import pl.radiodrive.app.data.PodcastSubscription
import pl.radiodrive.app.data.QueuedEpisode
import pl.radiodrive.app.data.RecentPlay
import pl.radiodrive.app.model.OfflineTrack

/** Starting episodes: one of them, a podcast, "Do posłuchania", a set; each from where it was left. */
class PodcastPlayback(center: PodcastController) : PodcastPart(center) {
    /** From the feed when it is known (so the rest of the queue follows), else just that episode. */
    fun playEpisodeBookmark(b: EpisodeBookmark) {
        val feed = library.value.feeds[b.feedUrl]
        val index = feed?.episodes?.indexOfFirst { it.audioUrl == b.audioUrl } ?: -1
        if (feed != null && index >= 0) playPodcastEpisodeAt(feed, index, b.positionMs) else playPodcastEpisodeAt(b.toFeed(), 0, b.positionMs)
    }

    /** Plays the list from [index]; each episode resumes where it was left. */
    fun playPodcastQueue(index: Int) {
        val queue = PodcastQueue.withoutFinished(extras.value.podcastQueue, podcastProgress.value)
        val item = queue.getOrNull(index) ?: return
        if (refuseUpcoming(item.episode)) return
        val playable = PodcastQueue.playable(queue, emptyMap(), System.currentTimeMillis())
        val tracks = playable.map { PodcastCodec.toTrack(it.subscription, it.episode) }
        playQueue("Do posłuchania", tracks, playable.indexOf(item), podcastStartMs(item.subscription.feedUrl, item.episode, null))
    }

    /** An announced premiere or live stream cannot be played yet: say when it starts. */
    internal fun refuseUpcoming(ep: PodcastEpisode): Boolean {
        val now = System.currentTimeMillis()
        if (!ep.isUpcoming(now)) return false
        showFeedback(PodcastCodec.upcomingLabel(ep.scheduledMs, now).let { "„${ep.title}” – $it." })
        return true
    }

    fun playPodcastEpisode(feed: PodcastFeed, index: Int) {
        val ep = feed.episodes.getOrNull(index) ?: return
        if (refuseUpcoming(ep)) return
        val (tracks, start) = podcastPlayOrder(feed, index)
        playQueue(feed.subscription.title, tracks, start, podcastStartMs(feed.subscription.feedUrl, ep, null))
    }

    /** From the description of an episode: with the rest of its podcast when that is known. */
    fun playEpisodeOf(sub: PodcastSubscription, ep: PodcastEpisode, positionMs: Long?) {
        val feed = listOfNotNull(browse.value.feed, library.value.feeds[sub.feedUrl])
            .firstOrNull { f -> f.subscription.feedUrl == sub.feedUrl && f.episodes.any { it.audioUrl == ep.audioUrl } } ?: PodcastFeed(sub, listOf(ep))
        val index = feed.episodes.indexOfFirst { it.audioUrl == ep.audioUrl }
        if (positionMs == null) playPodcastEpisode(feed, index) else playPodcastEpisodeAt(feed, index, positionMs)
    }

    /** Starts an episode at a chapter. */
    fun playPodcastEpisodeAt(feed: PodcastFeed, index: Int, positionMs: Long) {
        val ep = feed.episodes.getOrNull(index) ?: return
        if (refuseUpcoming(ep)) return
        val (tracks, start) = podcastPlayOrder(feed, index)
        playQueue(feed.subscription.title, tracks, start, podcastStartMs(feed.subscription.feedUrl, ep, positionMs))
    }

    /**
     * What plays after the chosen episode: "Do posłuchania" when that setting is on and the list
     * has something else in it, otherwise the podcast's own episodes around it.
     */
    private fun podcastPlayOrder(feed: PodcastFeed, index: Int): Pair<List<OfflineTrack>, Int> {
        val ep = feed.episodes[index]
        if (extras.value.podcastContinueQueue) {
            val rest = PodcastQueue.playable(extras.value.podcastQueue, podcastProgress.value, System.currentTimeMillis())
                .filterNot { it.audioUrl == ep.audioUrl }
            if (rest.isNotEmpty()) {
                val first = PodcastCodec.toTrack(feed.subscription, ep)
                return (listOf(first) + rest.map { PodcastCodec.toTrack(it.subscription, it.episode) }) to 0
            }
        }
        return podcastQueueWindow(feed, index)
    }

    /**
     * A tap on the "Nowe odcinki" widget or a notification: plays that episode from the saved feed.
     * [known] is used when it is not there (a podcast that is not followed); [onStarted] once it plays.
     */
    fun playNewEpisode(feedUrl: String, audioUrl: String, known: EpisodeBookmark? = null, onStarted: () -> Unit = {}) {
        scope.launch {
            val feed = library.value.feeds[feedUrl]
                ?: withContext(Dispatchers.IO) { PodcastStore.loadFeed(app, feedUrl) }
            val sub = prefs.podcastsFlow.first().firstOrNull { it.feedUrl == feedUrl }
            val merged = if (sub != null && feed != null) feed.copy(subscription = PodcastLibrary.mergeSubscription(sub, feed.subscription)) else feed
            val index = merged?.episodes?.indexOfFirst { it.audioUrl == audioUrl } ?: -1
            when {
                merged != null && index >= 0 -> playPodcastEpisode(merged, index)
                known != null -> playPodcastEpisode(known.toFeed(), 0)
                else -> {
                    showFeedback("Nie znaleziono odcinka – odśwież podcasty.")
                    return@launch
                }
            }
            if (merged?.episodes?.getOrNull(index)?.isUpcoming(System.currentTimeMillis()) != true) onStarted()
        }
    }

    /** Episodes of different podcasts as one queue ("Dojazd" set); each resumes where it was left. */
    fun playPodcastSet(items: List<FeedEpisode>, title: String) =
        playEpisodes(items.map { QueuedEpisode(it.subscription, it.episode) }, title)

    /** "Słuchaj dalej": the unfinished episode, then what follows it. */
    fun playListenNext(items: List<QueuedEpisode>) = playEpisodes(items, ListenNext.TITLE)

    private fun playEpisodes(items: List<QueuedEpisode>, title: String) {
        val playable = items.filterNot { it.episode.isUpcoming(System.currentTimeMillis()) }
        val first = playable.firstOrNull() ?: return
        val tracks = playable.map { PodcastCodec.toTrack(it.subscription, it.episode) }
        playQueue(title, tracks, 0, podcastStartMs(first.subscription.feedUrl, first.episode, null))
    }

    /** A feed can hold up to 1000 episodes: the player queue gets the ones around the chosen one. */
    private fun podcastQueueWindow(feed: PodcastFeed, index: Int): Pair<List<OfflineTrack>, Int> {
        val from = (index - 20).coerceAtLeast(0)
        val to = (index + 100).coerceAtMost(feed.episodes.size)
        val tracks = feed.episodes.subList(from, to).map { PodcastCodec.toTrack(feed.subscription, it) }
        return tracks to (index - from)
    }

    internal fun podcastStartMs(feedUrl: String, ep: PodcastEpisode, explicitMs: Long?): Long {
        if (explicitMs != null) return explicitMs.coerceAtLeast(0L)
        val stored = podcastProgress.value[ep.audioUrl] ?: 0L
        val lastPlayed = lastPlayedEpisodes.value[ep.audioUrl]
        if (stored > 0L) tellRewind(lastPlayed)
        return PodcastResume.startMs(stored, lastPlayed, System.currentTimeMillis(), extras.value.prefsFor(feedUrl).skipIntroSec, ep.durationMs)
    }

    private val lastPlayedEpisodes: StateFlow<Map<String, Long>> = prefs.recentPlaysFlow.map { PodcastResume.lastPlayed(it) }
        .stateIn(scope, SharingStarted.Eagerly, emptyMap())

    /** After a longer break the episode goes back further: say so, or it looks like a lost place. */
    private fun tellRewind(lastPlayedAtMs: Long?) {
        val away = PodcastResume.awayMs(lastPlayedAtMs, System.currentTimeMillis()) ?: return
        PodcastResume.rewindMs(away).let { if (it >= PodcastResume.TELL_FROM_MS) showFeedback(PodcastResume.message(it)) }
    }

    /** From "Ostatnio odtwarzane": the episode where it stopped, also of a podcast no longer followed. */
    fun resumeRecentPodcast(entry: RecentPlay) {
        scope.launch {
            val feed = library.value.feeds[entry.feedUrl]
                ?: withContext(Dispatchers.IO) { PodcastStore.loadFeed(app, entry.feedUrl) }
            val index = feed?.episodes?.indexOfFirst { it.audioUrl == entry.trackUri } ?: -1
            val stored = podcastProgress.value[entry.trackUri]
            // finished meanwhile: from the start; otherwise the newer of the two positions
            val left = when {
                stored == PodcastCodec.FINISHED -> 0L
                stored != null && stored > entry.positionMs -> stored
                else -> entry.positionMs
            }
            if (left > 0L) tellRewind(entry.playedAtMs)
            val position = (left - PodcastResume.rewindMs(PodcastResume.awayMs(entry.playedAtMs, System.currentTimeMillis()))).coerceAtLeast(0L)
            if (feed != null && index >= 0) {
                playPodcastEpisodeAt(feed, index, position)
            } else {
                // Unsubscribed podcast or a single shared video: just this episode.
                val sub = PodcastSubscription(entry.feedUrl, entry.subtitle.ifBlank { "Podcast" }, "", entry.artwork)
                val ep = PodcastEpisode(
                    guid = entry.trackUri,
                    title = entry.title,
                    audioUrl = entry.trackUri,
                    durationMs = entry.durationMs,
                    imageUrl = entry.artwork
                )
                playPodcastEpisodeAt(PodcastFeed(sub, listOf(ep)), 0, position)
            }
        }
    }
}
