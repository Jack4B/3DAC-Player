package pl.radiodrive.app.ui.podcast

import kotlinx.coroutines.launch
import pl.radiodrive.app.data.InboxLayout
import pl.radiodrive.app.data.PodcastDownloads
import pl.radiodrive.app.data.PodcastInbox
import pl.radiodrive.app.util.quietly
import pl.radiodrive.app.work.PodcastWorker

/** The switches of Settings → "Podcasty i YouTube". */
class PodcastSettings(center: PodcastController) : PodcastPart(center) {
    fun setPodcastLeveling(on: Boolean) {
        scope.launch { prefs.updateExtras { it.copy(podcastLeveling = on) } }
    }

    fun setPodcastForYou(on: Boolean) {
        scope.launch { prefs.updateExtras { it.copy(podcastForYou = on) } }
    }

    fun setPodcastNotify(enabled: Boolean) {
        scope.launch { prefs.updateExtras { it.copy(podcastNotify = enabled) } }
    }

    fun setPodcastAutoDownload(enabled: Boolean, count: Int) {
        scope.launch {
            prefs.updateExtras { it.copy(podcastAutoDownload = enabled, podcastAutoDownloadCount = count.coerceIn(1, 10)) }
            quietly { PodcastWorker.runSoon(app) }
            showFeedback(if (enabled) {
                "Nowe odcinki będą pobierane przez Wi‑Fi (do $count na podcast)."
            } else {
                "Automatyczne pobieranie wyłączone — pobrane pliki zostaną usunięte."
            })
        }
    }

    fun setPodcastDownloadLimit(mb: Int) {
        if (mb !in PodcastDownloads.LIMITS_MB) return
        scope.launch {
            prefs.updateExtras { it.copy(podcastDownloadLimitMb = mb) }
            quietly { PodcastWorker.runSoon(app) }
        }
    }

    fun setPodcastPrefetchNext(enabled: Boolean) {
        scope.launch {
            prefs.updateExtras { it.copy(podcastPrefetchNext = enabled) }
            quietly { PodcastWorker.runSoon(app) }
        }
    }

    fun setPremiereToQueue(enabled: Boolean) {
        scope.launch { prefs.updateExtras { it.copy(premiereToQueue = enabled) } }
    }

    fun setPodcastAutoHideDays(days: Int) {
        if (days !in PodcastInbox.AUTO_HIDE_CHOICES) return
        scope.launch { prefs.updateExtras { it.copy(podcastAutoHideDays = days) } }
    }

    fun setInboxLayout(layout: InboxLayout) {
        scope.launch { prefs.updateExtras { it.copy(inboxLayout = layout) } }
    }

    fun setPodcastContinueQueue(enabled: Boolean) {
        scope.launch { prefs.updateExtras { it.copy(podcastContinueQueue = enabled) } }
    }

    fun setYouTubeApiKey(key: String) {
        scope.launch { prefs.updateExtras { it.copy(youtubeApiKey = key.trim()) } }
    }

    fun setSponsorBlock(enabled: Boolean, categories: List<String>) {
        scope.launch { prefs.updateExtras { it.copy(sponsorBlock = enabled, sponsorBlockCategories = categories) } }
    }

    fun setPodcastDigest(enabled: Boolean) {
        scope.launch { prefs.updateExtras { it.copy(podcastDigest = enabled) } }
    }
}
