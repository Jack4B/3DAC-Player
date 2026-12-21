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
import kotlinx.coroutines.flow.first
import pl.radiodrive.app.RadioDriveApp
import pl.radiodrive.app.data.PodcastAutomation
import pl.radiodrive.app.data.PodcastFeeds
import pl.radiodrive.app.data.PodcastQueue
import pl.radiodrive.app.data.PodcastStore
import java.util.concurrent.TimeUnit
import pl.radiodrive.app.util.quietly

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
        val keep = mutableListOf<String>()
        var notificationId = NOTIFICATION_BASE
        val now = System.currentTimeMillis()
        // Daily summary: everything published since the previous summary, once a day at most.
        val digestDue = extras.podcastDigest && now - extras.podcastLastDigestMs >= DIGEST_INTERVAL_MS
        val digest = mutableListOf<Pair<String, Int>>()

        for (sub in subs) {
            if (isStopped) break
            val podPrefs = extras.prefsFor(sub.feedUrl)
            val cached = PodcastStore.loadFeed(app, sub.feedUrl)
            val feed = runCatching { PodcastFeeds.fetch(sub, podPrefs, cached) }.getOrNull()
                ?: cached
                ?: continue
            PodcastStore.saveFeed(app, feed)
            val lastSeen = extras.podcastLastSeenMs[sub.feedUrl]
            val fresh = PodcastAutomation.newEpisodes(feed.episodes, lastSeen)
            seenUpdates[sub.feedUrl] = PodcastAutomation.newestPubDate(feed.episodes, lastSeen ?: System.currentTimeMillis())
            if (digestDue && extras.podcastNotify && podPrefs.notify) {
                val since = maxOf(extras.podcastLastDigestMs, lastSeen ?: now, extras.podcastSubscribedAt[sub.feedUrl] ?: 0L)
                val count = feed.episodes.count { it.pubDateMs in (since + 1)..now && !it.isUpcoming(now) }
                if (count > 0) digest += sub.title to count
            }
            if (!extras.podcastDigest && fresh.isNotEmpty() && extras.podcastNotify && podPrefs.notify) {
                MaintenanceWorker.notify(
                    app,
                    notificationId++,
                    PodcastAutomation.notificationTitle(sub.title, fresh.size),
                    PodcastAutomation.notificationText(fresh),
                    channelId = CHANNEL_ID,
                    channelName = "Nowe odcinki podcastów"
                )
            }
            if (extras.podcastAutoDownload) {
                val wanted = PodcastAutomation.toKeepDownloaded(feed.episodes, progress, extras.podcastAutoDownloadCount)
                keep += wanted.map { it.audioUrl }
                if (unmetered) {
                    wanted.forEach { ep -> if (!isStopped) quietly { PodcastStore.download(app, ep.audioUrl) } }
                }
            }
        }
        // Favourites: their new episodes go to "Do posłuchania" (before downloads, so they are kept offline too).
        val favourites = subs.filter { extras.prefsFor(it.feedUrl).autoQueue != pl.radiodrive.app.data.PodcastAutoQueue.OFF }
        if (favourites.isNotEmpty()) {
            val feeds = favourites.mapNotNull { s -> PodcastStore.loadFeed(app, s.feedUrl)?.let { s.feedUrl to it } }.toMap()
            prefs.updateExtras { pl.radiodrive.app.data.PodcastAutoQueue.apply(it, favourites, feeds, progress, now) }
        }
        quietly { pl.radiodrive.app.widget.NewEpisodesWidgetProvider.refresh(app) }
        if (extras.podcastAutoDownload) {
            // "Do posłuchania" episodes are kept offline too.
            val queued = PodcastQueue.withoutFinished(prefs.extrasFlow.first().podcastQueue, progress)
            keep += queued.map { it.audioUrl }
            if (unmetered) queued.forEach { q -> if (!isStopped) quietly { PodcastStore.download(app, q.audioUrl) } }
        }
        if (digestDue && !isStopped) {
            if (digest.isNotEmpty()) {
                val total = digest.sumOf { it.second }
                MaintenanceWorker.notify(
                    app,
                    NOTIFICATION_BASE,
                    PodcastAutomation.digestTitle(total, digest.size),
                    digest.sortedByDescending { it.second }.joinToString(", ") { (title, n) -> "$title ($n)" },
                    channelId = CHANNEL_ID,
                    channelName = "Nowe odcinki podcastów"
                )
            }
            prefs.updateExtras { it.copy(podcastLastDigestMs = now) }
        }
        if (!isStopped) {
            // Finished or unsubscribed episodes (or the feature switched off) free their space.
            PodcastStore.prune(app, keep)
            if (seenUpdates.isNotEmpty()) {
                prefs.updateExtras { it.copy(podcastLastSeenMs = it.podcastLastSeenMs.filterKeys { k -> subs.any { s -> s.feedUrl == k } } + seenUpdates) }
            }
        }
        return Result.success()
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
        private const val NOTIFICATION_BASE = 5400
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
