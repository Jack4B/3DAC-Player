package pl.radiodrive.app.ui.podcast

import android.net.Uri
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import pl.radiodrive.app.audio.PlaybackEngineBridge
import pl.radiodrive.app.data.Opml
import pl.radiodrive.app.data.PodcastAutomation
import pl.radiodrive.app.data.PodcastGroups
import pl.radiodrive.app.data.PodcastLibrary
import pl.radiodrive.app.data.PodcastRemoval
import pl.radiodrive.app.data.PodcastStore
import pl.radiodrive.app.data.PodcastSubscription
import pl.radiodrive.app.util.quietly

/** "Zarządzaj podcastami": order, groups, leaving podcasts, their downloaded files, OPML. */
class PodcastManager(center: PodcastController) : PodcastPart(center) {
    fun setPodcastGroup(feedUrls: Set<String>, name: String) {
        scope.launch { prefs.updateExtras { PodcastGroups.assign(it, feedUrls, name) } }
    }

    /** One podcast, keeping downloads and positions (in case it comes back); can be undone. */
    fun unsubscribePodcast(feedUrl: String) = unsubscribePodcasts(setOf(feedUrl), removeData = false)

    fun setPodcastSort(mode: String) {
        if (mode !in PodcastLibrary.SORT_MODES) return
        scope.launch { prefs.updateExtras { it.copy(podcastSort = mode) } }
    }

    fun movePodcast(feedUrl: String, delta: Int) {
        scope.launch {
            prefs.updatePodcasts { PodcastLibrary.move(it, feedUrl, delta) }
            if (extras.value.podcastSort != PodcastLibrary.SORT_CUSTOM) {
                prefs.updateExtras { it.copy(podcastSort = PodcastLibrary.SORT_CUSTOM) }
            }
        }
    }

    private val _podcastRemoval = MutableStateFlow<PodcastRemoval?>(null)
    val podcastRemoval: StateFlow<PodcastRemoval?> = _podcastRemoval.asStateFlow()

    private var removalJob: Job? = null
    private var removalSnapshot: List<PodcastSubscription>? = null

    private var removalCleanup: (suspend () -> Unit)? = null

    /**
     * Unsubscribes now; the rest (cached episodes, settings and, with [removeData], downloads and
     * listening positions) is cleared after a few seconds unless "Cofnij" is tapped.
     */
    fun unsubscribePodcasts(feedUrls: Set<String>, removeData: Boolean) {
        if (feedUrls.isEmpty()) return
        commitPendingRemoval()
        val before = podcasts.value
        val removed = before.filter { it.feedUrl in feedUrls }
        if (removed.isEmpty()) return
        val feedsSnapshot = library.value.feeds.filterKeys { it in feedUrls }
        removalSnapshot = before
        val cleanup: suspend () -> Unit = {
            prefs.updateExtras {
                it.copy(
                    podcastLastSeenMs = it.podcastLastSeenMs - feedUrls,
                    podcastPrefs = it.podcastPrefs - feedUrls,
                    podcastQueue = if (removeData) it.podcastQueue.filterNot { q -> q.subscription.feedUrl in feedUrls } else it.podcastQueue
                )
            }
            withContext(Dispatchers.IO) {
                feedUrls.forEach { url ->
                    val feed = feedsSnapshot[url] ?: PodcastStore.loadFeed(app, url)
                    if (removeData && feed != null) {
                        feed.episodes.forEach { ep -> PodcastStore.deleteDownload(app, ep.audioUrl) }
                        prefs.removePodcastProgress(feed.episodes.map { it.audioUrl })
                    }
                    PodcastStore.deleteFeed(app, url)
                }
            }
        }
        removalCleanup = cleanup
        _podcastRemoval.value = PodcastRemoval(removed.map { it.title }, removeData)
        scope.launch {
            prefs.updatePodcasts { list -> list.filterNot { it.feedUrl in feedUrls } }
            library.update { it.copy(feeds = it.feeds - feedUrls, failed = it.failed - feedUrls) }
        }
        // The app scope: the cleanup must finish even if the screen goes away meanwhile.
        removalJob = app.applicationScope.launch {
            delay(UNDO_WINDOW_MS)
            commitPendingRemoval()
        }
    }

    fun undoPodcastRemoval() {
        val snapshot = removalSnapshot ?: return
        removalJob?.cancel()
        removalJob = null
        removalCleanup = null
        removalSnapshot = null
        _podcastRemoval.value = null
        scope.launch {
            // Back in their old places; anything subscribed meanwhile stays at the end.
            prefs.updatePodcasts { now -> snapshot + now.filterNot { n -> snapshot.any { it.feedUrl == n.feedUrl } } }
            center.loadPodcastLibrary()
        }
    }

    private fun commitPendingRemoval() {
        val cleanup = removalCleanup ?: return
        removalCleanup = null
        removalSnapshot = null
        removalJob?.cancel()
        removalJob = null
        _podcastRemoval.value = null
        app.applicationScope.launch { quietly { cleanup() } }
    }

    fun deletePodcastDownloads(feedUrl: String) {
        val feed = library.value.feeds[feedUrl] ?: return
        scope.launch {
            withContext(Dispatchers.IO) {
                feed.episodes.forEach { PodcastStore.deleteDownload(app, it.audioUrl) }
            }
            val gone = feed.episodes.map { it.audioUrl }.toSet()
            prefs.updateExtras { it.copy(podcastDownloadsKept = it.podcastDownloadsKept - gone) }
            showFeedback("Usunięto pobrane odcinki „${feed.subscription.title}”.")
        }
    }

    /** Bytes of downloaded episodes per podcast, for the "Zarządzaj" list. */
    suspend fun podcastDownloadSizes(): Map<String, Long> = withContext(Dispatchers.IO) {
        library.value.feeds.mapValues { (_, feed) ->
            feed.episodes.sumOf { PodcastStore.downloadedFile(app, it.audioUrl)?.length() ?: 0L }
        }
    }

    fun exportOpml(uri: Uri) {
        scope.launch {
            showFeedback(runCatching {
                val now = SimpleDateFormat("EEE, dd MMM yyyy HH:mm:ss Z", Locale.US).format(Date())
                val text = Opml.export(podcasts.value, now)
                withContext(Dispatchers.IO) {
                    app.contentResolver.openOutputStream(uri, "wt")?.use { it.write(text.toByteArray(Charsets.UTF_8)) }
                        ?: error("brak dostępu do pliku")
                }
                "Zapisano ${podcasts.value.size} podcastów do pliku OPML."
            }.getOrElse { "Nie udało się zapisać OPML: ${it.localizedMessage ?: "błąd"}" })
        }
    }

    fun importOpml(uri: Uri) {
        scope.launch {
            showFeedback(runCatching {
                val bytes = withContext(Dispatchers.IO) {
                    app.contentResolver.openInputStream(uri)?.use { input ->
                        input.readBytes().also { require(it.size <= 4 * 1024 * 1024) { "plik jest za duży" } }
                    } ?: error("brak dostępu do pliku")
                }
                val found = Opml.parse(bytes)
                require(found.isNotEmpty()) { "w pliku nie ma adresów podcastów" }
                val existing = podcasts.value.map { it.feedUrl }.toSet()
                val added = found.filterNot { it.feedUrl in existing }
                prefs.updatePodcasts { list -> list + added.filterNot { a -> list.any { it.feedUrl == a.feedUrl } } }
                if (added.isNotEmpty()) center.refreshPodcastLibrary()
                if (added.isEmpty()) "Wszystkie podcasty z pliku już subskrybujesz."
                else "Dodano ${added.size} podcastów z pliku OPML."
            }.getOrElse { "Import OPML nieudany: ${it.localizedMessage ?: "błąd"}" })
        }
    }

    /** Number and bytes of all downloaded episodes. */
    suspend fun podcastDownloadsUsed(): Pair<Int, Long> = withContext(Dispatchers.IO) {
        PodcastStore.saved(app).let { all -> all.size to all.sumOf { it.bytes } }
    }

    /** Deletes every downloaded episode except the one being played. */
    suspend fun clearPodcastDownloads() {
        val playing = PlaybackEngineBridge.snapshot.value.currentTrack?.uriString
        val left = withContext(Dispatchers.IO) {
            PodcastStore.delete(app, PodcastStore.saved(app).map { it.key } - setOfNotNull(playing?.let(PodcastAutomation::fileKey)))
            PodcastStore.saved(app).size
        }
        prefs.updateExtras { e -> e.copy(podcastDownloadsKept = e.podcastDownloadsKept.filter { it == playing }) }
        showFeedback(if (left == 0) "Usunięto pobrane odcinki." else "Usunięto pobrane odcinki oprócz tego, który gra.")
    }
}

/** How long "Cofnij" is offered after removing podcasts. */
internal const val UNDO_WINDOW_MS = 6_000L
