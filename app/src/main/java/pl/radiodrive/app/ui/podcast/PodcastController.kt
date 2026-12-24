package pl.radiodrive.app.ui.podcast

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.withContext
import pl.radiodrive.app.RadioDriveApp
import pl.radiodrive.app.alarm.PremiereScheduler
import pl.radiodrive.app.audio.ServiceCommandReceiver
import pl.radiodrive.app.data.AppPreferencesRepository
import pl.radiodrive.app.data.EpisodeBookmark
import pl.radiodrive.app.data.EpisodeBookmarks
import pl.radiodrive.app.data.ExtrasSettings
import pl.radiodrive.app.data.ListeningStats
import pl.radiodrive.app.data.PodcastAutoQueue
import pl.radiodrive.app.data.PodcastAutomation
import pl.radiodrive.app.data.PodcastClient
import pl.radiodrive.app.data.PodcastCodec
import pl.radiodrive.app.data.PodcastDirectory
import pl.radiodrive.app.data.PodcastEpisode
import pl.radiodrive.app.data.PodcastFeeds
import pl.radiodrive.app.data.PodcastInbox
import pl.radiodrive.app.data.PodcastLibrary
import pl.radiodrive.app.data.PodcastLibraryState
import pl.radiodrive.app.data.PodcastPage
import pl.radiodrive.app.data.PodcastPrefs
import pl.radiodrive.app.data.PodcastQueue
import pl.radiodrive.app.data.PodcastRecommendations
import pl.radiodrive.app.data.PodcastStore
import pl.radiodrive.app.data.PodcastSubscription
import pl.radiodrive.app.data.QueuedEpisode
import pl.radiodrive.app.data.StartedEpisodes
import pl.radiodrive.app.data.YouTubeChannels
import pl.radiodrive.app.data.YouTubeLinkResolver
import pl.radiodrive.app.data.YouTubeTrackImport
import pl.radiodrive.app.model.OfflineTrack
import pl.radiodrive.app.ui.screens.PodcastBrowseState
import pl.radiodrive.app.util.AppLog
import pl.radiodrive.app.util.quietly
import pl.radiodrive.app.widget.NewEpisodesWidgetProvider

/**
 * Everything the app does with podcasts apart from drawing them: subscriptions, the "Nowe" inbox,
 * "Do posłuchania", groups, bookmarks, YouTube channels and starting episodes. Lives as long as
 * [RadioDriveViewModel], which owns it.
 */
class PodcastController(
    internal val app: RadioDriveApp,
    internal val prefs: AppPreferencesRepository,
    internal val scope: CoroutineScope,
    internal val extras: StateFlow<ExtrasSettings>,
    internal val showFeedback: (String) -> Unit,
    /** Queue title, tracks, first track, position in it. */
    internal val playQueue: (String, List<OfflineTrack>, Int, Long) -> Unit,
    internal val command: ((ServiceCommandReceiver) -> Unit) -> Unit
) {
    val podcasts: StateFlow<List<PodcastSubscription>> = prefs.podcastsFlow
        .stateIn(scope, SharingStarted.WhileSubscribed(5_000), emptyList())

    val podcastProgress: StateFlow<Map<String, Long>> = prefs.podcastProgressFlow
        .stateIn(scope, SharingStarted.WhileSubscribed(5_000), emptyMap())

    internal val browse = MutableStateFlow(PodcastBrowseState())

    val podcastBrowse: StateFlow<PodcastBrowseState> = browse.asStateFlow()

    internal var podcastJob: Job? = null

    /** The episode now playing, with its podcast, when the current track is one (for the player). */
    fun podcastEpisodeFor(track: OfflineTrack?): Pair<PodcastSubscription, PodcastEpisode?>? {
        val feedUrl = PodcastCodec.feedUrlOf(track) ?: return null
        val feed = library.value.feeds[feedUrl] ?: browse.value.feed?.takeIf { it.subscription.feedUrl == feedUrl }
        val sub = podcasts.value.firstOrNull { it.feedUrl == feedUrl } ?: feed?.subscription
            ?: PodcastSubscription(feedUrl, track?.artist.orEmpty())
        val ep = feed?.episodes?.firstOrNull { it.audioUrl == track?.uriString }
            ?: extras.value.run { podcastQueue + podcastLists.flatMap { it.episodes } }.firstOrNull { it.audioUrl == track?.uriString }?.episode
        return sub to ep
    }

    fun openPodcast(sub: PodcastSubscription, subscribeOnSuccess: Boolean = false) {
        podcastJob?.cancel()
        browse.update { it.copy(loadingFeed = true, message = null) }
        podcastJob = scope.launch {
            val feed = withContext(Dispatchers.IO) {
                val previous = library.value.feeds[sub.feedUrl] ?: PodcastStore.loadFeed(app, sub.feedUrl)
                runCatching { PodcastFeeds.fetch(sub, extras.value.prefsFor(sub.feedUrl), previous) }.getOrNull()
            }
            if (feed == null) {
                browse.update { it.copy(loadingFeed = false, message = "Nie udało się pobrać kanału RSS.") }
                return@launch
            }
            // Keep a directory artwork/title when the feed itself has none.
            val merged = feed.copy(
                subscription = feed.subscription.copy(
                    title = feed.subscription.title.ifBlank { sub.title },
                    imageUrl = feed.subscription.imageUrl.ifBlank { sub.imageUrl }
                )
            )
            val ytMeta = browse.value.youtubeMeta
            val matchedIdx = ytMeta?.let {
                YouTubeLinkResolver.findMatchingEpisodeIndex(merged.episodes, it.title)
            }?.takeIf { it >= 0 }
            browse.update {
                it.copy(
                    loadingFeed = false,
                    feed = merged,
                    feedFound = null,
                    youtubeMatchedEpisodeIndex = matchedIdx
                )
            }
            if (subscribeOnSuccess) subscribePodcast(merged.subscription)
            if (subscribeOnSuccess || podcasts.value.any { it.feedUrl == merged.subscription.feedUrl }) {
                library.update { it.copy(feeds = it.feeds + (merged.subscription.feedUrl to merged)) }
                withContext(Dispatchers.IO) { PodcastStore.saveFeed(app, merged) }
            }
        }
    }

    fun addPodcastByUrl(rawInput: String) {
        val url = YouTubeLinkResolver.extractFirstUrl(rawInput) ?: rawInput.trim()
        if (YouTubeLinkResolver.isYouTubeUrl(url)) {
            // A playlist link (one show of a channel) is followed as its own podcast.
            if (YouTubeTrackImport.isPlaylistShare(url)) {
                YouTubeChannels.playlistFeedFromLink(url)?.let { feedUrl ->
                    browse.update { it.copy(youtubeMeta = null, searchResults = emptyList()) }
                    openPodcast(PodcastSubscription(feedUrl, "", "YouTube"))
                    return
                }
            }
            resolveYouTubeLink(url)
            return
        }
        openPodcast(PodcastSubscription(url, url), subscribeOnSuccess = true)
    }

    private fun resolveYouTubeLink(url: String) {
        podcastJob?.cancel()
        browse.update {
            it.copy(
                searching = true,
                loadingFeed = false,
                feed = null,
                directoryIndex = -1,
                message = null,
                youtubeMeta = null,
                youtubeMatchedEpisodeIndex = null
            )
        }
        podcastJob = scope.launch {
            val (meta, matches) = withContext(Dispatchers.IO) {
                val m = runCatching { YouTubeLinkResolver.fetchMetadata(url) }.getOrNull()
                    ?: return@withContext (null to emptyList())
                val seen = linkedMapOf<String, PodcastSubscription>()
                for (q in YouTubeLinkResolver.buildPodcastSearchQueries(m)) {
                    val found = runCatching { PodcastClient.search(q) }.getOrDefault(emptyList())
                    for (sub in found) seen.putIfAbsent(sub.feedUrl, sub)
                    if (seen.size >= 8) break
                }
                m to seen.values.toList()
            }
            if (meta == null) {
                browse.update {
                    it.copy(
                        searching = false,
                        message = "Nie udało się odczytać informacji o tym linku YouTube. Sprawdź adres lub połączenie."
                    )
                }
                return@launch
            }
            browse.update {
                it.copy(
                    searching = false,
                    youtubeMeta = meta,
                    searchResults = matches,
                    message = null
                )
            }
        }
    }

    /** Follows a YouTube channel as an audio podcast: episodes from its public feed, sound via the 3DAC engine. */
    fun followYouTubeChannel(url: String) {
        podcastJob?.cancel()
        browse.update { it.copy(loadingFeed = true, message = null) }
        podcastJob = scope.launch {
            val sub = withContext(Dispatchers.IO) {
                runCatching { YouTubeChannels.resolveSubscription(url) }.getOrNull()
            }
            if (sub == null) {
                browse.update {
                    it.copy(loadingFeed = false, message = "Nie udało się odczytać kanału YouTube. Sprawdź link lub połączenie.")
                }
                return@launch
            }
            browse.update { it.copy(youtubeMeta = null, searchResults = emptyList()) }
            openPodcast(sub, subscribeOnSuccess = true)
        }
    }

    /** From a notification: the saved page at once (it already has the new episode), also without the network. */
    fun openSavedPodcast(feedUrl: String) {
        podcastJob?.cancel()
        browse.update {
            it.copy(
                loadingFeed = true, feed = null, feedFound = null, youtubeMatchedEpisodeIndex = null, message = null,
                inboxFilter = null, inboxDay = null, directoryIndex = -1, selected = emptyList()
            )
        }
        podcastJob = scope.launch {
            val sub = prefs.podcastsFlow.first().firstOrNull { it.feedUrl == feedUrl }
            val saved = withContext(Dispatchers.IO) { PodcastStore.loadFeed(app, feedUrl) }
            when {
                saved != null -> {
                    val feed = if (sub == null) saved else saved.copy(subscription = PodcastLibrary.mergeSubscription(sub, saved.subscription))
                    if (sub != null) library.update { it.copy(feeds = it.feeds + (feedUrl to feed)) }
                    browse.update { it.copy(loadingFeed = false, feed = feed) }
                }
                sub != null -> openPodcast(sub)
                else -> {
                    browse.update { it.copy(loadingFeed = false) }
                    showFeedback("Tego podcastu nie ma już na Twojej liście.")
                }
            }
        }
    }

    fun closePodcastFeed() = browse.update { it.copy(feed = null, feedFound = null, selected = emptyList(), loadingFeed = false, youtubeMatchedEpisodeIndex = null) }

    internal val library = MutableStateFlow(PodcastLibraryState())

    val podcastLibrary: StateFlow<PodcastLibraryState> = library.asStateFlow()
    private var podcastLibraryJob: Job? = null

    fun loadPodcastLibrary() {
        youTube.loadYouTubeCatalog()
        scope.launch {
            val subs = prefs.podcastsFlow.first() // the stored list: just-added subscriptions included
            val cached = withContext(Dispatchers.IO) {
                subs.mapNotNull { sub -> PodcastStore.loadFeed(app, sub.feedUrl)?.let { sub.feedUrl to it } }.toMap()
            }
            library.update { st -> st.copy(feeds = st.feeds.filterKeys { k -> subs.any { it.feedUrl == k } } + cached) }
            val stale = System.currentTimeMillis() - library.value.lastRefreshMs > PODCAST_LIBRARY_STALE_MS
            if (subs.isNotEmpty() && (stale || subs.any { it.feedUrl !in cached })) refreshPodcastLibrary()
        }
    }

    /** Downloads every subscribed feed again (4 at a time), updates the cache and fills in missing covers. */
    fun refreshPodcastLibrary() {
        if (podcastLibraryJob?.isActive == true) return
        podcastLibraryJob = scope.launch {
            library.update { it.copy(refreshing = true) }
            val subs = prefs.podcastsFlow.first()
            val fresh = withContext(Dispatchers.IO) {
                val gate = Semaphore(4)
                coroutineScope {
                    subs.map { sub ->
                        async {
                            gate.acquire()
                            try {
                                val previous = library.value.feeds[sub.feedUrl]
                                runCatching { PodcastFeeds.fetch(sub, extras.value.prefsFor(sub.feedUrl), previous) }.getOrNull()?.let { feed ->
                                    val merged = feed.copy(subscription = PodcastLibrary.mergeSubscription(sub, feed.subscription))
                                    PodcastStore.saveFeed(app, merged)
                                    sub.feedUrl to merged
                                }
                            } finally {
                                gate.release()
                            }
                        }
                    }.awaitAll().filterNotNull().toMap()
                }
            }
            library.update {
                it.copy(
                    feeds = it.feeds.filterKeys { k -> subs.any { s -> s.feedUrl == k } } + fresh,
                    refreshing = false,
                    lastRefreshMs = System.currentTimeMillis(),
                    failed = subs.map { s -> s.feedUrl }.filterNot { u -> fresh.containsKey(u) }.toSet()
                )
            }
            // Subscriptions added by link may have no cover or author yet: take them from the feed.
            if (fresh.values.any { f -> subs.any { it.feedUrl == f.subscription.feedUrl && (it.imageUrl.isBlank() || it.author.isBlank()) } }) {
                prefs.updatePodcasts { list ->
                    list.map { s -> fresh[s.feedUrl]?.let { PodcastLibrary.mergeSubscription(s, it.subscription) } ?: s }
                }
            }
            autoQueueFavourites()
            quietly { PremiereScheduler.follow(app, fresh.values.toList()) }
            NewEpisodesWidgetProvider.refresh(app)
            val failedTitles = subs.filterNot { fresh.containsKey(it.feedUrl) }.map { it.title }
            if (failedTitles.isNotEmpty()) {
                AppLog.w("Podcasty", "Nie odświeżono ${failedTitles.size}/${subs.size}: " + failedTitles.take(10).joinToString(", "))
            }
            if (fresh.isEmpty() && subs.isNotEmpty()) showFeedback("Nie udało się odświeżyć podcastów. Sprawdź internet.")
        }
    }

    /** Favourite podcasts: puts their new episodes on "Do posłuchania". */
    private suspend fun autoQueueFavourites() {
        val subs = prefs.podcastsFlow.first()
        val feeds = library.value.feeds
        val progress = podcastProgress.value
        val now = System.currentTimeMillis()
        if (PodcastAutoQueue.apply(extras.value, subs, feeds, progress, now) === extras.value) return
        prefs.updateExtras { PodcastAutoQueue.apply(it, subs, feeds, progress, now) }
    }

    /** Group shown in the tab and in "Nowe" (null = all podcasts). */
    fun setPodcastGroupFilter(group: String?) = browse.update { it.copy(group = group, inboxFilter = null) }

    /** Listening time per followed podcast, for "Dla Ciebie". */
    val podcastListened: StateFlow<Map<String, Long>> = combine(prefs.listeningTopsFlow, prefs.recentPlaysFlow) { tops, recent ->
        val measured = ListeningStats.podcastTimes(tops).associate { it.feedUrl to it.ms }
        PodcastRecommendations.listened(measured, recent)
    }.stateIn(scope, SharingStarted.WhileSubscribed(5_000), emptyMap())

    /** When the started episodes were last listened to, for "W trakcie". */
    val podcastHeardAt: StateFlow<Map<String, Long>> = combine(prefs.podcastHeardAtFlow, prefs.recentPlaysFlow, StartedEpisodes::times)
        .stateIn(scope, SharingStarted.WhileSubscribed(5_000), emptyMap())

    /** Time saved by skipping silence, per podcast. */
    val silenceSaved: StateFlow<Map<String, Long>> = prefs.listeningTopsFlow
        .map { tops -> ListeningStats.podcastTimes(tops).filter { it.silenceSavedMs > 0L }.associate { it.feedUrl to it.silenceSavedMs } }
        .stateIn(scope, SharingStarted.WhileSubscribed(5_000), emptyMap())

    val episodeBookmarks: StateFlow<List<EpisodeBookmark>> = prefs.episodeBookmarksFlow
        .stateIn(scope, SharingStarted.WhileSubscribed(5_000), emptyList())

    fun addEpisodeBookmark(note: String = "") = command { it.addEpisodeBookmark(note) }

    fun deleteEpisodeBookmark(id: Long) {
        scope.launch { prefs.updateEpisodeBookmarks { EpisodeBookmarks.remove(it, id) } }
    }

    fun subscribePodcast(sub: PodcastSubscription) {
        scope.launch {
            prefs.updatePodcasts { list -> list.filterNot { it.feedUrl == sub.feedUrl } + sub }
            // Episodes already out count as seen: only later ones trigger a notification.
            val open = browse.value.feed?.takeIf { it.subscription.feedUrl == sub.feedUrl }
            if (open != null) {
                library.update { it.copy(feeds = it.feeds + (sub.feedUrl to open)) }
                withContext(Dispatchers.IO) { PodcastStore.saveFeed(app, open) }
                val newest = PodcastAutomation.newestPubDate(open.episodes, System.currentTimeMillis())
                prefs.updateExtras { it.copy(podcastLastSeenMs = it.podcastLastSeenMs + (sub.feedUrl to newest)) }
            }
        }
    }

    fun setPodcastPrefs(feedUrl: String, prefsValue: PodcastPrefs) {
        val before = extras.value.prefsFor(feedUrl)
        scope.launch {
            prefs.updateExtras {
                it.withPrefs(feedUrl, prefsValue)
            }
            // Filters decide which episodes the feed holds: fetch it again with the new ones.
            if (before.ytVideos != prefsValue.ytVideos || before.ytLive != prefsValue.ytLive || before.ytShorts != prefsValue.ytShorts ||
                before.include != prefsValue.include || before.exclude != prefsValue.exclude
            ) {
                refreshOnePodcast(feedUrl, prefsValue)
            }
        }
    }

    internal suspend fun refreshOnePodcast(feedUrl: String, prefsValue: PodcastPrefs = extras.value.prefsFor(feedUrl)) {
        val sub = podcasts.value.firstOrNull { it.feedUrl == feedUrl }
            ?: browse.value.feed?.subscription?.takeIf { it.feedUrl == feedUrl }
            ?: return
        val feed = withContext(Dispatchers.IO) {
            runCatching { PodcastFeeds.fetch(sub, prefsValue, library.value.feeds[feedUrl]) }.getOrNull()
        }
        if (feed == null) {
            showFeedback("Nie udało się odświeżyć „${sub.title}”.")
            library.update { it.copy(failed = it.failed + feedUrl) }
            return
        }
        val merged = feed.copy(subscription = PodcastLibrary.mergeSubscription(sub, feed.subscription))
        if (podcasts.value.any { it.feedUrl == feedUrl }) {
            withContext(Dispatchers.IO) { PodcastStore.saveFeed(app, merged) }
            library.update { it.copy(feeds = it.feeds + (feedUrl to merged), failed = it.failed - feedUrl) }
        }
        browse.update { b -> if (b.feed?.subscription?.feedUrl == feedUrl) b.copy(feed = merged) else b }
    }

    fun refreshPodcast(feedUrl: String) {
        scope.launch { refreshOnePodcast(feedUrl) }
    }

    fun browsePodcastCategory(index: Int) {
        val cat = PodcastDirectory.categories.getOrNull(index) ?: return
        podcastJob?.cancel()
        browse.update { it.copy(directoryIndex = index, directoryLoading = true, directory = emptyList(), message = null) }
        podcastJob = scope.launch {
            val result = withContext(Dispatchers.IO) {
                runCatching { PodcastClient.topChart(cat.genreId) }
            }
            browse.update {
                it.copy(
                    directoryLoading = false,
                    directory = result.getOrDefault(emptyList()),
                    message = when {
                        result.isFailure -> "Brak połączenia z katalogiem podcastów."
                        result.getOrNull().isNullOrEmpty() -> "Katalog nie zwrócił podcastów w tej kategorii."
                        else -> null
                    }
                )
            }
        }
    }

    fun closePodcastDirectory() = browse.update { it.copy(directoryIndex = -1, directory = emptyList(), directoryLoading = false) }

    /** Every subscription, however it was added (search, OPML, YouTube), gets the date its "new" starts from. */
    private fun observePodcastStartDates() {
        scope.launch {
            prefs.podcastsFlow.collect { subs ->
                val now = System.currentTimeMillis()
                val current = prefs.extrasFlow.first()
                if (PodcastInbox.withStartDates(current, subs, now) !== current) {
                    prefs.updateExtras { PodcastInbox.withStartDates(it, subs, now) }
                }
            }
        }
    }

    /** One of the three parts of the tab; coming to "Nowe" counts as a visit there. */
    fun openPage(page: PodcastPage) {
        val lastVisit = extras.value.podcastLastVisitMs
        browse.update {
            it.copy(page = page, inboxFilter = null, inboxDay = it.inboxDay.takeIf { _ -> it.page == page }, selected = emptyList(), inboxDividerMs = if (page == PodcastPage.NEW) lastVisit else it.inboxDividerMs)
        }
        scope.launch {
            prefs.updateExtras {
                it.copy(podcastPage = page, podcastLastVisitMs = if (page == PodcastPage.NEW) System.currentTimeMillis() else it.podcastLastVisitMs)
            }
        }
    }

    /** From a notification or the widget: the new episodes, whatever the tab showed before. */
    fun openNewEpisodes() {
        browse.update { it.copy(inboxInProgress = false, listOpen = null, inboxDay = null) }
        openPage(PodcastPage.NEW)
    }

    fun select(sub: PodcastSubscription, ep: PodcastEpisode) = browse.update { it.copy(selected = PodcastQueue.toggle(it.selected, QueuedEpisode(sub, ep))) }

    fun clearSelection() = browse.update { it.copy(selected = emptyList()) }

    fun setPodcastInboxView(inProgress: Boolean, byPodcast: Boolean) =
        browse.update { it.copy(inboxInProgress = inProgress, inboxByPodcast = byPodcast) }

    fun setPodcastInboxFilter(feedUrl: String?) = browse.update { it.copy(inboxFilter = feedUrl) }

    fun openInboxDay(day: Long, picked: Set<String>) = browse.update { it.copy(inboxDay = day, inboxDayPicked = picked, selected = emptyList()) }

    fun closeInboxDay() = browse.update { it.copy(inboxDay = null, inboxDayPicked = emptySet(), selected = emptyList()) }

    /** Also takes back the ticks: an episode ticked and then hidden would be acted on unseen. */
    fun pickInInboxDay(picked: Set<String>) = browse.update { it.copy(inboxDayPicked = picked, selected = emptyList()) }

    private val _podcastUndo = MutableStateFlow<String?>(null)

    /** Label of the inbox action that "Cofnij" can still take back. */
    val podcastUndo: StateFlow<String?> = _podcastUndo.asStateFlow()
    private var podcastUndoAction: (suspend () -> Unit)? = null

    private var podcastUndoJob: Job? = null

    internal fun offerPodcastUndo(label: String, undo: suspend () -> Unit) {
        podcastUndoJob?.cancel()
        podcastUndoAction = undo
        _podcastUndo.value = label
        podcastUndoJob = scope.launch {
            delay(UNDO_WINDOW_MS)
            _podcastUndo.value = null
            podcastUndoAction = null
        }
    }

    fun undoPodcastAction() {
        val action = podcastUndoAction ?: return
        podcastUndoJob?.cancel()
        podcastUndoAction = null
        _podcastUndo.value = null
        scope.launch { action() }
    }

    val play = PodcastPlayback(this)
    val details = EpisodeDetailsLoader(this)
    val episodes = EpisodeActions(this)
    val lists = EpisodeListsController(this)
    val youTube = YouTubeAccount(this)
    val manage = PodcastManager(this)
    val settings = PodcastSettings(this)
    val search = PodcastFinder(this)

    init {
        observePodcastStartDates()
    }
}

/** The Podcasts tab re-downloads feeds when they are older than this (pull-to-refresh is always possible). */
private const val PODCAST_LIBRARY_STALE_MS = 3L * 60 * 60 * 1000
