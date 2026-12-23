package pl.radiodrive.app.ui.podcast

import androidx.core.app.NotificationManagerCompat
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import pl.radiodrive.app.alarm.PremiereScheduler
import pl.radiodrive.app.audio.PlaybackEngineBridge
import pl.radiodrive.app.data.FeedEpisode
import pl.radiodrive.app.data.PodcastCodec
import pl.radiodrive.app.data.PodcastEpisode
import pl.radiodrive.app.data.PodcastInbox
import pl.radiodrive.app.data.PodcastQueue
import pl.radiodrive.app.data.PodcastStore
import pl.radiodrive.app.data.PodcastSubscription
import pl.radiodrive.app.data.Premieres
import pl.radiodrive.app.data.QueuedEpisode
import pl.radiodrive.app.util.quietly
import pl.radiodrive.app.work.PodcastWorker

/** What is done to episodes: "Do posłuchania", played or skipped, downloaded, reminders of premieres. */
class EpisodeActions(center: PodcastController) : PodcastPart(center) {
    fun markPodcastPlayed(feedUrl: String) {
        val feed = library.value.feeds[feedUrl] ?: return
        scope.launch {
            prefs.setPodcastProgressAll(feed.episodes.associate { it.audioUrl to PodcastCodec.FINISHED })
            showFeedback("Oznaczono jako wysłuchane: ${countLabel(feed.episodes.size, "odcinek", "odcinki", "odcinków")}.")
        }
    }

    fun markPodcastEpisodePlayed(audioUrl: String, played: Boolean) {
        scope.launch {
            if (played) {
                prefs.finishPodcastEpisode(audioUrl)
                // A finished episode frees its space at once (unless it is the one playing).
                if (PlaybackEngineBridge.snapshot.value.currentTrack?.uriString != audioUrl) {
                    withContext(Dispatchers.IO) { PodcastStore.deleteDownload(app, audioUrl) }
                }
            } else {
                prefs.setPodcastProgress(audioUrl, 0L)
            }
        }
    }

    /** Puts the missing ones on "Do posłuchania"; when all are there, takes them off. */
    fun toggleQueue(items: List<QueuedEpisode>) {
        items.singleOrNull()?.let { return togglePodcastQueue(it.subscription, it.episode) }
        val urls = items.map { it.audioUrl }.toSet()
        if (items.any { !PodcastQueue.contains(extras.value.podcastQueue, it.audioUrl) }) queueEpisodes(items)
        else scope.launch { prefs.updateExtras { e -> e.copy(podcastQueue = e.podcastQueue.filterNot { it.audioUrl in urls }) } }
    }

    fun queueSelected() {
        queueEpisodes(browse.value.selected)
        center.clearSelection()
    }

    /** An announced premiere has not been heard by anyone yet. */
    fun markSelectedPlayed() {
        markPodcastEpisodesPlayed(browse.value.selected.filterNot { it.episode.isUpcoming(System.currentTimeMillis()) }.map { it.audioUrl })
        center.clearSelection()
    }

    fun togglePodcastQueue(sub: PodcastSubscription, ep: PodcastEpisode) {
        scope.launch {
            val queued = PodcastQueue.contains(extras.value.podcastQueue, ep.audioUrl)
            prefs.updateExtras { it.copy(podcastQueue = PodcastQueue.toggle(it.podcastQueue, QueuedEpisode(sub, ep))) }
            showFeedback(if (queued) "Usunięto z listy „Do posłuchania”." else "Dodano do listy „Do posłuchania”.")
            if (!queued && extras.value.podcastAutoDownload) quietly { PodcastWorker.runSoon(app) }
        }
    }

    fun togglePremiereReminder(sub: PodcastSubscription, ep: PodcastEpisode) {
        scope.launch {
            prefs.updateExtras { it.copy(premieres = Premieres.toggle(it.premieres, sub, ep)) }
            val on = Premieres.contains(prefs.extrasFlow.first().premieres, ep.audioUrl)
            PremiereScheduler.reschedule(app)
            showFeedback(
                when {
                    !on -> "Bez przypomnienia o „${ep.title}”."
                    !NotificationManagerCompat.from(app).areNotificationsEnabled() ->
                        "Przypomnienie jest ustawione, ale powiadomienia 3DAC Player są wyłączone w ustawieniach telefonu."
                    else -> "Dam znać, gdy się zacznie: ${PodcastCodec.upcomingLabel(ep.scheduledMs, System.currentTimeMillis())}."
                }
            )
        }
    }

    /** Marks episodes played (inbox swipe or "all"); "Cofnij" restores their old positions. */
    fun markPodcastEpisodesPlayed(audioUrls: List<String>) {
        if (audioUrls.isEmpty()) return
        val before = podcastProgress.value.filterKeys { it in audioUrls }
        scope.launch {
            prefs.setPodcastProgressAll(audioUrls.associateWith { PodcastCodec.FINISHED })
            center.offerPodcastUndo("Wysłuchane: ${countLabel(audioUrls.size, "odcinek", "odcinki", "odcinków")}") {
                prefs.removePodcastProgress(audioUrls.filterNot { it in before })
                prefs.correctPodcastProgress(before)
            }
        }
    }

    /** "Pomiń": out of the inbox without marking anything played. */
    fun dismissPodcastEpisodes(audioUrls: List<String>) {
        if (audioUrls.isEmpty()) return
        scope.launch {
            prefs.updateExtras { it.copy(podcastDismissed = PodcastInbox.dismiss(it.podcastDismissed, audioUrls)) }
            center.offerPodcastUndo("Pominięte: ${countLabel(audioUrls.size, "odcinek", "odcinki", "odcinków")}") {
                prefs.updateExtras { it.copy(podcastDismissed = it.podcastDismissed.filterNot { u -> u in audioUrls }) }
            }
        }
    }

    /** Adds episodes to "Do posłuchania" (swipe or "all"); "Cofnij" takes them off again. */
    fun queuePodcastEpisodes(episodes: List<FeedEpisode>) = queueEpisodes(episodes.map { QueuedEpisode(it.subscription, it.episode) })

    fun queueEpisodes(episodes: List<QueuedEpisode>) {
        if (episodes.isEmpty()) return
        val items = episodes.filterNot { PodcastQueue.contains(extras.value.podcastQueue, it.audioUrl) }
        if (items.isEmpty()) return showFeedback("To już jest na liście „Do posłuchania”.")
        val urls = items.map { it.audioUrl }
        scope.launch {
            prefs.updateExtras { e ->
                e.copy(podcastQueue = items.fold(e.podcastQueue, PodcastQueue::add))
            }
            center.offerPodcastUndo("Do posłuchania: ${countLabel(urls.size, "odcinek", "odcinki", "odcinków")}") {
                prefs.updateExtras { e -> e.copy(podcastQueue = e.podcastQueue.filterNot { it.audioUrl in urls }) }
            }
            if (extras.value.podcastAutoDownload) quietly { PodcastWorker.runSoon(app) }
        }
    }

    fun downloadPodcastEpisode(audioUrl: String) {
        if (!PodcastCodec.isHttpUrl(audioUrl)) {
            showFeedback("Odcinków z YouTube nie da się pobrać – grają tylko na żywo.")
            return
        }
        showFeedback("Pobieram odcinek…")
        app.applicationScope.launch {
            // remembered first, so that the background check does not take it for an unneeded file
            val finished = prefs.podcastProgressFlow.first()[audioUrl] == PodcastCodec.FINISHED
            prefs.updateExtras {
                it.copy(
                    podcastDownloadsKept = it.podcastDownloadsKept - audioUrl + audioUrl,
                    podcastDownloadsAgain = if (finished) it.podcastDownloadsAgain - audioUrl + audioUrl else it.podcastDownloadsAgain - audioUrl
                )
            }
            val ok = withContext(Dispatchers.IO) { runCatching { PodcastStore.download(app, audioUrl) }.getOrDefault(false) }
            if (!ok) prefs.updateExtras { it.copy(podcastDownloadsKept = it.podcastDownloadsKept - audioUrl) }
            showFeedback(if (ok) "Odcinek pobrany – zagra bez internetu." else "Nie udało się pobrać odcinka.")
        }
    }

    fun placeInPodcastQueue(audioUrl: String, beforeUrl: String?) {
        scope.launch { prefs.updateExtras { it.copy(podcastQueue = PodcastQueue.place(it.podcastQueue, audioUrl, beforeUrl)) } }
    }

    /** Off "Do posłuchania"; "Cofnij" puts it back where it was. */
    fun removeFromPodcastQueue(audioUrl: String) {
        val before = extras.value.podcastQueue
        scope.launch {
            prefs.updateExtras { it.copy(podcastQueue = PodcastQueue.remove(it.podcastQueue, audioUrl)) }
            center.offerPodcastUndo("Usunięto z „Do posłuchania”") {
                prefs.updateExtras { it.copy(podcastQueue = PodcastQueue.putBack(it.podcastQueue, before, audioUrl)) }
            }
        }
    }

    /** Out of "W trakcie": starts from the beginning next time, and does not come back as a new one. */
    fun forgetStarted(audioUrl: String) {
        val snapshot = PlaybackEngineBridge.snapshot.value
        // its place is being saved all the time
        if (snapshot.isPlaying && snapshot.currentTrack?.uriString == audioUrl) return showFeedback("Ten odcinek właśnie gra.")
        val place = podcastProgress.value[audioUrl] ?: return
        scope.launch {
            prefs.correctPodcastProgress(mapOf(audioUrl to 0L))
            center.offerPodcastUndo("Usunięto z „W trakcie”") { prefs.correctPodcastProgress(mapOf(audioUrl to place)) }
        }
    }

    /** The same for many at once ("Zaczęte dawno temu"). */
    fun forgetStartedMany(audioUrls: List<String>) {
        val playing = PlaybackEngineBridge.snapshot.value.currentTrack?.uriString
        val before = podcastProgress.value.filterKeys { it in audioUrls && it != playing }
        if (before.isEmpty()) return
        scope.launch {
            prefs.correctPodcastProgress(before.mapValues { 0L })
            center.offerPodcastUndo("Usunięto z „W trakcie”: ${countLabel(before.size, "odcinek", "odcinki", "odcinków")}") { prefs.correctPodcastProgress(before) }
        }
    }
}
