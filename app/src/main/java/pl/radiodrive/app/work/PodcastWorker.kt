package pl.radiodrive.app.work

import android.content.Context
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.flow.first
import pl.radiodrive.app.LaunchActions
import pl.radiodrive.app.RadioDriveApp
import pl.radiodrive.app.alarm.PremiereScheduler
import pl.radiodrive.app.audio.PlaybackEngineBridge
import pl.radiodrive.app.data.ListenNext
import pl.radiodrive.app.data.PodcastAutoQueue
import pl.radiodrive.app.data.PodcastAutomation
import pl.radiodrive.app.data.PodcastCodec
import pl.radiodrive.app.data.PodcastDownloads
import pl.radiodrive.app.data.PodcastEpisode
import pl.radiodrive.app.data.PodcastFeed
import pl.radiodrive.app.data.PodcastFeeds
import pl.radiodrive.app.data.PodcastQueue
import pl.radiodrive.app.data.PodcastStore
import pl.radiodrive.app.data.PodcastSubscription
import pl.radiodrive.app.data.TranscriptStore
import pl.radiodrive.app.util.quietly
import pl.radiodrive.app.widget.NewEpisodesWidgetProvider

/**
 * Checks subscribed podcasts every few hours: refreshes the episode cache (Android Auto reads it),
 * notifies about new episodes and, on unmetered networks only, keeps the newest unplayed ones downloaded.
 */
class PodcastWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {

    override suspend fun doWork(): Result {
        val app = applicationContext as RadioDriveApp
        val prefs = app.preferencesRepository
        val subs = prefs.podcastsFlow.first()
        val extras = prefs.extrasFlow.first()
        val progress = prefs.podcastProgressFlow.first()
        val unmetered = isUnmetered(app)
        val seenUpdates = mutableMapOf<String, Long>()
        val newest = mutableListOf<PodcastEpisode>()
        val now = System.currentTimeMillis()
        // Daily summary: everything published since the previous summary, once a day at most.
        val digestDue = extras.podcastDigest && now - extras.podcastLastDigestMs >= DIGEST_INTERVAL_MS
        val digest = mutableListOf<Pair<String, Int>>()
        val fetched = mutableListOf<PodcastFeed>()

        for (sub in subs) {
            if (isStopped) break
            val podPrefs = extras.prefsFor(sub.feedUrl)
            val cached = PodcastStore.loadFeed(app, sub.feedUrl)
            val feed = runCatching { PodcastFeeds.fetch(sub, podPrefs, cached) }.getOrNull()
                ?: cached
                ?: continue
            PodcastStore.saveFeed(app, feed)
            fetched += feed
            val lastSeen = extras.podcastLastSeenMs[sub.feedUrl]
            val fresh = PodcastAutomation.newEpisodes(feed.episodes, lastSeen)
            seenUpdates[sub.feedUrl] = PodcastAutomation.newestPubDate(feed.episodes, lastSeen ?: System.currentTimeMillis())
            if (digestDue && extras.podcastNotify && podPrefs.notify) {
                val since = maxOf(extras.podcastLastDigestMs, lastSeen ?: now, extras.podcastSubscribedAt[sub.feedUrl] ?: 0L)
                val count = feed.episodes.count { it.pubDateMs in (since + 1)..now && !it.isUpcoming(now) }
                if (count > 0) digest += sub.title to count
            }
            if (!extras.podcastDigest && fresh.isNotEmpty() && extras.podcastNotify && podPrefs.notify) {
                val id = PodcastAutomation.notificationId(sub.feedUrl)
                MaintenanceWorker.notify(
                    app,
                    id,
                    PodcastAutomation.notificationTitle(sub.title, fresh.size),
                    PodcastAutomation.notificationText(fresh),
                    open = LaunchActions.openPodcast(app, sub.feedUrl),
                    play = fresh.maxByOrNull { it.pubDateMs }?.let { LaunchActions.playEpisode(app, sub, it, id) },
                    channelId = CHANNEL_ID,
                    channelName = "Nowe odcinki podcastów"
                )
            }
            if (extras.podcastAutoDownload) {
                newest += PodcastAutomation.toKeepDownloaded(feed.episodes, progress, extras.podcastAutoDownloadCount)
            }
            if (unmetered) {
                // for "Moje odcinki" and reading without internet
                feed.episodes.take(TRANSCRIPTS_PER_PODCAST).filter { it.transcriptUrl.isNotBlank() }.forEach { ep ->
                    if (!isStopped) quietly { TranscriptStore.load(app, ep.audioUrl, ep.transcriptUrl) }
                }
            }
        }
        // Favourites: their new episodes go to "Do posłuchania" (before downloads, so they are kept offline too).
        val favourites = subs.filter { extras.prefsFor(it.feedUrl).autoQueue != PodcastAutoQueue.OFF }
        if (favourites.isNotEmpty()) {
            val feeds = favourites.mapNotNull { s -> PodcastStore.loadFeed(app, s.feedUrl)?.let { s.feedUrl to it } }.toMap()
            prefs.updateExtras { PodcastAutoQueue.apply(it, favourites, feeds, progress, now) }
        }
        quietly { PremiereScheduler.follow(app, fetched) }
        quietly { NewEpisodesWidgetProvider.refresh(app) }
        if (!isStopped) keepDownloads(app, subs, newest, unmetered, now)
        if (digestDue && !isStopped) {
            if (digest.isNotEmpty()) {
                val total = digest.sumOf { it.second }
                MaintenanceWorker.notify(
                    app,
                    DIGEST_NOTIFICATION_ID,
                    PodcastAutomation.digestTitle(total, digest.size),
                    digest.sortedByDescending { it.second }.joinToString(", ") { (title, n) -> "$title ($n)" },
                    open = LaunchActions.openNewEpisodes(app),
                    channelId = CHANNEL_ID,
                    channelName = "Nowe odcinki podcastów"
                )
            }
            prefs.updateExtras { it.copy(podcastLastDigestMs = now) }
        }
        if (!isStopped) {
            if (seenUpdates.isNotEmpty()) {
                prefs.updateExtras { it.copy(podcastLastSeenMs = it.podcastLastSeenMs.filterKeys { k -> subs.any { s -> s.feedUrl == k } } + seenUpdates) }
            }
        }
        return Result.success()
    }

    /** Downloads what is wanted (Wi‑Fi only) and deletes the rest, within the space set for episodes. */
    private suspend fun keepDownloads(app: RadioDriveApp, subs: List<PodcastSubscription>, newest: List<PodcastEpisode>, unmetered: Boolean, now: Long) {
        val prefs = app.preferencesRepository
        val extras = prefs.extrasFlow.first()
        val progress = prefs.podcastProgressFlow.first()
        val wanted = if (!extras.podcastAutoDownload) emptyList() else {
            val feeds = if (!extras.podcastPrefetchNext) emptyMap()
            else subs.mapNotNull { s -> PodcastStore.loadFeed(app, s.feedUrl)?.let { s.feedUrl to it } }.toMap()
            PodcastDownloads.wanted(
                listenNext = ListenNext.build(subs, feeds, extras, progress, prefs.recentPlaysFlow.first(), now),
                queue = PodcastQueue.withoutFinished(extras.podcastQueue, progress),
                newest = newest,
                prefetch = extras.podcastPrefetchNext
            )
        }
        // Downloaded by hand: stays until it is finished, whatever the limit.
        val again = extras.podcastDownloadsAgain.filter { PodcastStore.downloadedFile(app, it) != null }
        val byHand = PodcastDownloads.keptByHand(extras.podcastDownloadsKept, again) { progress[it] == PodcastCodec.FINISHED }
        if (byHand.size < extras.podcastDownloadsKept.size) {
            val done = extras.podcastDownloadsKept.toSet() - byHand.toSet()
            prefs.updateExtras { it.copy(podcastDownloadsKept = it.podcastDownloadsKept - done, podcastDownloadsAgain = it.podcastDownloadsAgain - done) }
        }
        val playing = PlaybackEngineBridge.snapshot.value.currentTrack?.uriString
        // Finished or unsubscribed episodes (or the feature switched off) free their space.
        PodcastStore.prune(app, wanted + byHand + listOfNotNull(playing))

        val limit = extras.podcastDownloadLimitMb * 1024L * 1024L
        val keys = wanted.map(PodcastAutomation::fileKey)
        val always = (byHand + listOfNotNull(playing)).map(PodcastAutomation::fileKey).toSet()
        fun makeRoom(size: Long, untouchable: Set<String>): Boolean {
            val free = PodcastDownloads.toFree(PodcastStore.saved(app), limit, size, emptySet(), keys, untouchable) ?: return false
            PodcastStore.delete(app, free.map { it.key })
            return true
        }
        if (limit > 0L) makeRoom(0L, always)
        if (unmetered) wanted.forEachIndexed { i, url ->
            if (isStopped) return
            quietly {
                PodcastStore.download(app, url) { size ->
                    when {
                        limit <= 0L -> Long.MAX_VALUE
                        // only less needed episodes give way, so nothing is downloaded over and over
                        !makeRoom(if (size > 0L) size else UNKNOWN_SIZE, always + keys.take(i)) -> 0L
                        else -> limit - PodcastStore.saved(app).sumOf { it.bytes }
                    }
                }
            }
        }
    }

    private fun isUnmetered(context: Context): Boolean {
        val cm = context.getSystemService(ConnectivityManager::class.java) ?: return false
        val caps = cm.getNetworkCapabilities(cm.activeNetwork) ?: return false
        return caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_NOT_METERED) && !cm.isActiveNetworkMetered
    }

    companion object {
        private const val WORK_NAME = "podcasts"
        private const val NOW_WORK_NAME = "podcasts_now"
        const val CHANNEL_ID = "podcast_episodes"
        private const val DIGEST_NOTIFICATION_ID = 5400
        private const val TRANSCRIPTS_PER_PODCAST = 5
        /** Assumed for an episode whose server does not say how big it is. */
        private const val UNKNOWN_SIZE = 60L * 1024 * 1024
        /** A little under a day, so a run every 6 hours keeps the summary at about the same time. */
        private const val DIGEST_INTERVAL_MS = 20L * 60 * 60 * 1000

        private val constraints = Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build()

        fun schedule(context: Context) {
            val request = PeriodicWorkRequestBuilder<PodcastWorker>(6, TimeUnit.HOURS)
                .setConstraints(constraints)
                .build()
            WorkManager.getInstance(context).enqueueUniquePeriodicWork(WORK_NAME, ExistingPeriodicWorkPolicy.KEEP, request)
        }

        /** One extra run soon, e.g. after turning on auto-download or subscribing. */
        fun runSoon(context: Context) {
            val request = OneTimeWorkRequestBuilder<PodcastWorker>().setConstraints(constraints).build()
            WorkManager.getInstance(context).enqueueUniqueWork(NOW_WORK_NAME, ExistingWorkPolicy.REPLACE, request)
        }
    }
}
