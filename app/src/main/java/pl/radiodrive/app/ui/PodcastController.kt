package pl.radiodrive.app.ui

import android.net.Uri
import androidx.core.app.NotificationManagerCompat
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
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
import pl.radiodrive.app.BuildConfig
import pl.radiodrive.app.RadioDriveApp
import pl.radiodrive.app.alarm.PremiereScheduler
import pl.radiodrive.app.audio.PlaybackEngineBridge
import pl.radiodrive.app.audio.ServiceCommandReceiver
import pl.radiodrive.app.data.AppPreferencesRepository
import pl.radiodrive.app.data.DescriptionChapters
import pl.radiodrive.app.data.EpisodeBookmark
import pl.radiodrive.app.data.EpisodeBookmarks
import pl.radiodrive.app.data.EpisodeList
import pl.radiodrive.app.data.EpisodeLists
import pl.radiodrive.app.data.EpisodeSearch
import pl.radiodrive.app.data.ExtrasSettings
import pl.radiodrive.app.data.FeedEpisode
import pl.radiodrive.app.data.ListenNext
import pl.radiodrive.app.data.ListeningStats
import pl.radiodrive.app.data.Opml
import pl.radiodrive.app.data.PodcastAutoQueue
import pl.radiodrive.app.data.PodcastAutomation
import pl.radiodrive.app.data.PodcastChapter
import pl.radiodrive.app.data.PodcastClient
import pl.radiodrive.app.data.PodcastCodec
import pl.radiodrive.app.data.PodcastDirectory
import pl.radiodrive.app.data.PodcastDownloads
import pl.radiodrive.app.data.PodcastEpisode
import pl.radiodrive.app.data.PodcastFeed
import pl.radiodrive.app.data.PodcastFeeds
import pl.radiodrive.app.data.PodcastGroups
import pl.radiodrive.app.data.PodcastInbox
import pl.radiodrive.app.data.PodcastLibrary
import pl.radiodrive.app.data.PodcastLibraryState
import pl.radiodrive.app.data.PodcastPrefs
import pl.radiodrive.app.data.PodcastQueue
import pl.radiodrive.app.data.PodcastRecommendations
import pl.radiodrive.app.data.PodcastRemoval
import pl.radiodrive.app.data.PodcastResume
import pl.radiodrive.app.data.PodcastSearchHistory
import pl.radiodrive.app.data.PodcastSearchMode
import pl.radiodrive.app.data.PodcastStore
import pl.radiodrive.app.data.PodcastSubscription
import pl.radiodrive.app.data.Premieres
import pl.radiodrive.app.data.QueuedEpisode
import pl.radiodrive.app.data.RecentPlay
import pl.radiodrive.app.data.SharedYouTubeState
import pl.radiodrive.app.data.TranscriptLine
import pl.radiodrive.app.data.TranscriptStore
import pl.radiodrive.app.data.YouTubeApi
import pl.radiodrive.app.data.YouTubeCatalog
import pl.radiodrive.app.data.YouTubeChannelRow
import pl.radiodrive.app.data.YouTubeChannels
import pl.radiodrive.app.data.YouTubeLinkResolver
import pl.radiodrive.app.data.YouTubeSearch
import pl.radiodrive.app.data.YouTubeSubsImportState
import pl.radiodrive.app.data.YouTubeSubscriptionsImport
import pl.radiodrive.app.data.YouTubeTrackImport
import pl.radiodrive.app.model.OfflineTrack
import pl.radiodrive.app.ui.screens.PodcastBrowseState
import pl.radiodrive.app.util.AppLog
import pl.radiodrive.app.util.plural
import pl.radiodrive.app.util.quietly
import pl.radiodrive.app.widget.NewEpisodesWidgetProvider
import pl.radiodrive.app.work.PodcastWorker

/**
 * Everything the app does with podcasts apart from drawing them: subscriptions, the "Nowe" inbox,
 * "Do posłuchania", groups, bookmarks, YouTube channels and starting episodes. Lives as long as
 * [RadioDriveViewModel], which owns it.
 */
class PodcastController(
    private val app: RadioDriveApp,
    private val prefs: AppPreferencesRepository,
    private val scope: CoroutineScope,
    private val extras: StateFlow<ExtrasSettings>,
    private val showFeedback: (String) -> Unit,
    /** Queue title, tracks, first track, position in it. */
    private val playQueue: (String, List<OfflineTrack>, Int, Long) -> Unit,
    private val command: ((ServiceCommandReceiver) -> Unit) -> Unit
) {
    val podcasts: StateFlow<List<PodcastSubscription>> = prefs.podcastsFlow
        .stateIn(scope, SharingStarted.WhileSubscribed(5_000), emptyList())
    val podcastProgress: StateFlow<Map<String, Long>> = prefs.podcastProgressFlow
        .stateIn(scope, SharingStarted.WhileSubscribed(5_000), emptyMap())
    private val _podcastBrowse = MutableStateFlow(PodcastBrowseState())
    val podcastBrowse: StateFlow<PodcastBrowseState> = _podcastBrowse.asStateFlow()
    private var podcastJob: Job? = null

    fun searchPodcasts(term: String) {
        val extracted = YouTubeLinkResolver.extractFirstUrl(term)
        if (extracted != null && YouTubeLinkResolver.isYouTubeUrl(extracted)) {
            addPodcastByUrl(extracted)
            return
        }
        rememberPodcastSearch(term, PodcastSearchMode.PODCASTS)
        podcastJob?.cancel()
        _podcastBrowse.update { it.copy(searching = true, message = null, youtubeMeta = null, youtubeMatchedEpisodeIndex = null) }
        podcastJob = scope.launch {
            // Apple's podcast directory and, in parallel, a YouTube channel of exactly this name.
            val (result, channels) = withContext(Dispatchers.IO) {
                val yt = async { runCatching { YouTubeChannels.findByName(term) }.getOrDefault(emptyList()) }
                val apple = runCatching { PodcastClient.search(term) }
                apple to yt.await()
            }
            val merged = (channels + result.getOrDefault(emptyList())).distinctBy { it.feedUrl }
            _podcastBrowse.update {
                it.copy(
                    searching = false,
                    searchResults = merged,
                    message = when {
                        merged.isNotEmpty() -> null
                        result.isFailure -> "Brak połączenia z katalogiem podcastów."
                        else -> "Nic nie znaleziono."
                    }
                )
            }
        }
    }

    /** The episode now playing, with its podcast, when the current track is one (for the player). */
    fun podcastEpisodeFor(track: OfflineTrack?): Pair<PodcastSubscription, PodcastEpisode?>? {
        val feedUrl = PodcastCodec.feedUrlOf(track) ?: return null
        val feed = _podcastLibrary.value.feeds[feedUrl] ?: _podcastBrowse.value.feed?.takeIf { it.subscription.feedUrl == feedUrl }
        val sub = podcasts.value.firstOrNull { it.feedUrl == feedUrl } ?: feed?.subscription
            ?: PodcastSubscription(feedUrl, track?.artist.orEmpty())
        val ep = feed?.episodes?.firstOrNull { it.audioUrl == track?.uriString }
            ?: extras.value.run { podcastQueue + podcastLists.flatMap { it.episodes } }.firstOrNull { it.audioUrl == track?.uriString }?.episode
        return sub to ep
    }

    /** What the player shows about an episode beyond the feed: chapters and the whole description. */
    data class EpisodeDetails(val chapters: List<PodcastChapter> = emptyList(), val description: String = "")

    private val _episodeDetails = MutableStateFlow<Map<String, EpisodeDetails>>(emptyMap())
    val episodeDetails: StateFlow<Map<String, EpisodeDetails>> = _episodeDetails.asStateFlow()
    private val loadingEpisodeDetails = mutableSetOf<String>()

    /**
     * Chapters of the episode in the player: the feed's own, its chapters file, or for a YouTube video
     * the ones in its description, read from the video's page (the feed only describes the newest 15).
     */
    fun loadEpisodeDetails(audioUrl: String, ep: PodcastEpisode?, durationMs: Long) {
        if (audioUrl in _episodeDetails.value || ep?.chapters?.isNotEmpty() == true) return
        val videoId = YouTubeChannels.videoIdOf(audioUrl)
        val chaptersUrl = ep?.chaptersUrl.orEmpty()
        if ((videoId == null && chaptersUrl.isBlank()) || !loadingEpisodeDetails.add(audioUrl)) return
        scope.launch {
            val found = withContext(Dispatchers.IO) {
                runCatching {
                    if (videoId == null) EpisodeDetails(PodcastClient.fetchChapters(chaptersUrl))
                    else YouTubeChannels.fetchDescription(videoId)?.let {
                        EpisodeDetails(DescriptionChapters.parse(it, durationMs), it.trim())
                    }
                }.getOrNull()
            }
            loadingEpisodeDetails.remove(audioUrl)
            // null: no answer (offline, captcha); asked again next time the player opens it
            if (found != null) remember(audioUrl, found)
            if (videoId != null) AppLog.i("Rozdziały", "$videoId: " + if (found == null) "strona filmu bez opisu" else "${found.chapters.size} z opisu filmu")
        }
    }

    /** "Opis odcinka" from the menu of an episode on a list; null when it is closed. */
    data class EpisodeInfo(val subscription: PodcastSubscription, val episode: PodcastEpisode, val loading: Boolean = false)

    private val _episodeInfo = MutableStateFlow<EpisodeInfo?>(null)
    val episodeInfo: StateFlow<EpisodeInfo?> = _episodeInfo.asStateFlow()
    private var episodeInfoJob: Job? = null

    /** Shows what is known at once, then the whole description and the chapters. */
    fun openEpisodeInfo(sub: PodcastSubscription, ep: PodcastEpisode) {
        episodeInfoJob?.cancel()
        // an episode from one of the lists carries no description of its own
        val known = savedEpisode(sub.feedUrl, ep.audioUrl) ?: ep
        _episodeInfo.value = EpisodeInfo(sub, known, loading = true)
        episodeInfoJob = scope.launch {
            val details = wholeDescription(sub.feedUrl, known)
            _episodeInfo.update { now ->
                now?.copy(
                    loading = false,
                    episode = known.copy(
                        description = details?.description?.takeIf { it.isNotBlank() } ?: known.description,
                        chapters = known.chapters.ifEmpty { details?.chapters.orEmpty() }
                    )
                )
            }
        }
    }

    fun closeEpisodeInfo() {
        episodeInfoJob?.cancel()
        _episodeInfo.value = null
    }

    /** "Opis" in the player: the saved one may be cut. */
    fun loadWholeDescription(audioUrl: String) {
        val feedUrl = _podcastLibrary.value.feeds.entries.firstOrNull { (_, f) -> f.episodes.any { it.audioUrl == audioUrl } }?.key ?: return
        val ep = savedEpisode(feedUrl, audioUrl) ?: return
        scope.launch { wholeDescription(feedUrl, ep) }
    }

    private fun savedEpisode(feedUrl: String, audioUrl: String): PodcastEpisode? =
        listOfNotNull(_podcastBrowse.value.feed?.takeIf { it.subscription.feedUrl == feedUrl }, _podcastLibrary.value.feeds[feedUrl])
            .firstNotNullOfOrNull { feed -> feed.episodes.firstOrNull { it.audioUrl == audioUrl } }

    /** The description as its author wrote it, from the video's page or the podcast's feed, with the chapters; null when there is no answer. */
    private suspend fun wholeDescription(feedUrl: String, ep: PodcastEpisode): EpisodeDetails? {
        val url = ep.audioUrl
        _episodeDetails.value[url]?.takeIf { it.description.isNotBlank() }?.let { return it }
        val found = withContext(Dispatchers.IO) {
            runCatching {
                val videoId = YouTubeChannels.videoIdOf(url)
                if (videoId != null) return@runCatching YouTubeChannels.fetchDescription(videoId)?.let {
                    EpisodeDetails(DescriptionChapters.parse(it, ep.durationMs), it.trim())
                }
                // the saved one is shortened, and often only the summary of a longer text
                val text = PodcastClient.fetchFeed(feedUrl, wholeDescriptions = true)?.episodes?.firstOrNull { it.audioUrl == url || it.guid == ep.guid }?.description.orEmpty()
                val chapters = _episodeDetails.value[url]?.chapters.orEmpty().ifEmpty {
                    if (ep.chapters.isEmpty() && ep.chaptersUrl.isNotBlank()) runCatching { PodcastClient.fetchChapters(ep.chaptersUrl) }.getOrDefault(emptyList())
                    else ep.chapters
                }
                EpisodeDetails(chapters, text)
            }.getOrNull()
        }
        // without its chapters the player would not ask for them again
        if (found != null && found.description.isNotBlank() && (ep.chaptersUrl.isBlank() || found.chapters.isNotEmpty())) remember(url, found)
        return found
    }

    private fun remember(audioUrl: String, details: EpisodeDetails) =
        _episodeDetails.update { (it + (audioUrl to details)).entries.toList().takeLast(50).associate { e -> e.key to e.value } }

    /** The transcript of the episode in the player; null until it is opened. */
    data class EpisodeTranscript(val audioUrl: String, val loading: Boolean = true, val lines: List<TranscriptLine> = emptyList())

    private val _transcript = MutableStateFlow<EpisodeTranscript?>(null)
    val transcript: StateFlow<EpisodeTranscript?> = _transcript.asStateFlow()
    private var transcriptJob: Job? = null

    fun loadTranscript(audioUrl: String, transcriptUrl: String) {
        val now = _transcript.value
        if (now?.audioUrl == audioUrl && (now.loading || now.lines.isNotEmpty())) return
        transcriptJob?.cancel()
        _transcript.value = EpisodeTranscript(audioUrl)
        transcriptJob = scope.launch {
            val lines = withContext(Dispatchers.IO) { runCatching { TranscriptStore.load(app, audioUrl, transcriptUrl) }.getOrNull() }
            _transcript.value = EpisodeTranscript(audioUrl, loading = false, lines = lines.orEmpty())
        }
    }

    fun openPodcast(sub: PodcastSubscription, subscribeOnSuccess: Boolean = false) {
        podcastJob?.cancel()
        _podcastBrowse.update { it.copy(loadingFeed = true, message = null) }
        podcastJob = scope.launch {
            val feed = withContext(Dispatchers.IO) {
                val previous = _podcastLibrary.value.feeds[sub.feedUrl] ?: PodcastStore.loadFeed(app, sub.feedUrl)
                runCatching { PodcastFeeds.fetch(sub, extras.value.prefsFor(sub.feedUrl), previous) }.getOrNull()
            }
            if (feed == null) {
                _podcastBrowse.update { it.copy(loadingFeed = false, message = "Nie udało się pobrać kanału RSS.") }
                return@launch
            }
            // Keep a directory artwork/title when the feed itself has none.
            val merged = feed.copy(
                subscription = feed.subscription.copy(
                    title = feed.subscription.title.ifBlank { sub.title },
                    imageUrl = feed.subscription.imageUrl.ifBlank { sub.imageUrl }
                )
            )
            val ytMeta = _podcastBrowse.value.youtubeMeta
            val matchedIdx = ytMeta?.let {
                YouTubeLinkResolver.findMatchingEpisodeIndex(merged.episodes, it.title)
            }?.takeIf { it >= 0 }
            _podcastBrowse.update {
                it.copy(
                    loadingFeed = false,
                    feed = merged,
                    feedFound = null,
                    youtubeMatchedEpisodeIndex = matchedIdx
                )
            }
            if (subscribeOnSuccess) subscribePodcast(merged.subscription)
            if (subscribeOnSuccess || podcasts.value.any { it.feedUrl == merged.subscription.feedUrl }) {
                _podcastLibrary.update { it.copy(feeds = it.feeds + (merged.subscription.feedUrl to merged)) }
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
                    _podcastBrowse.update { it.copy(youtubeMeta = null, searchResults = emptyList()) }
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
        _podcastBrowse.update {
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
                _podcastBrowse.update {
                    it.copy(
                        searching = false,
                        message = "Nie udało się odczytać informacji o tym linku YouTube. Sprawdź adres lub połączenie."
                    )
                }
                return@launch
            }
            _podcastBrowse.update {
                it.copy(
                    searching = false,
                    youtubeMeta = meta,
                    searchResults = matches,
                    message = null
                )
            }
        }
    }

    // ---------- a YouTube link shared to the app ("Udostępnij" -> 3DAC) ----------

    private val _sharedYouTube = MutableStateFlow<SharedYouTubeState?>(null)
    val sharedYouTube: StateFlow<SharedYouTubeState?> = _sharedYouTube.asStateFlow()
    private var sharedYouTubeJob: Job? = null

    /** Looks up the channel (and video) of a shared link for the one-tap "Dodać kanał?" dialog. */
    fun prepareSharedYouTube(url: String) {
        sharedYouTubeJob?.cancel()
        _sharedYouTube.value = SharedYouTubeState(loading = true)
        sharedYouTubeJob = scope.launch {
            val (meta, channel) = withContext(Dispatchers.IO) {
                val m = runCatching { YouTubeLinkResolver.fetchMetadata(url) }.getOrNull()
                val c = runCatching { YouTubeChannels.resolveSubscription(url) }.getOrNull()
                m to c
            }
            _sharedYouTube.value = if (meta == null && channel == null) {
                SharedYouTubeState(loading = false, error = "Nie udało się odczytać tego linku YouTube. Sprawdź internet.")
            } else {
                SharedYouTubeState(
                    loading = false,
                    meta = meta,
                    channel = channel,
                    subscribed = channel != null && prefs.podcastsFlow.first().any { it.feedUrl == channel.feedUrl }
                )
            }
        }
    }

    fun dismissSharedYouTube() {
        sharedYouTubeJob?.cancel()
        _sharedYouTube.value = null
    }

    /** Follows a YouTube channel as an audio podcast: episodes from its public feed, sound via the 3DAC engine. */
    fun followYouTubeChannel(url: String) {
        podcastJob?.cancel()
        _podcastBrowse.update { it.copy(loadingFeed = true, message = null) }
        podcastJob = scope.launch {
            val sub = withContext(Dispatchers.IO) {
                runCatching { YouTubeChannels.resolveSubscription(url) }.getOrNull()
            }
            if (sub == null) {
                _podcastBrowse.update {
                    it.copy(loadingFeed = false, message = "Nie udało się odczytać kanału YouTube. Sprawdź link lub połączenie.")
                }
                return@launch
            }
            _podcastBrowse.update { it.copy(youtubeMeta = null, searchResults = emptyList()) }
            openPodcast(sub, subscribeOnSuccess = true)
        }
    }

    fun clearPodcastSearch() {
        youTubeSearchJob?.cancel()
        episodeSearchJob?.cancel()
        _podcastBrowse.update {
            it.copy(
                searchResults = emptyList(), message = null, youtubeMeta = null, searching = false, ytResults = null, ytSearching = false,
                episodesFound = null, episodeSearching = false
            )
        }
    }

    /** From a notification: the saved page at once (it already has the new episode), also without the network. */
    fun openSavedPodcast(feedUrl: String) {
        podcastJob?.cancel()
        _podcastBrowse.update {
            it.copy(
                loadingFeed = true, feed = null, feedFound = null, youtubeMatchedEpisodeIndex = null, message = null,
                inboxOpen = false, inboxFilter = null, directoryIndex = -1
            )
        }
        podcastJob = scope.launch {
            val sub = prefs.podcastsFlow.first().firstOrNull { it.feedUrl == feedUrl }
            val saved = withContext(Dispatchers.IO) { PodcastStore.loadFeed(app, feedUrl) }
            when {
                saved != null -> {
                    val feed = if (sub == null) saved else saved.copy(subscription = PodcastLibrary.mergeSubscription(sub, saved.subscription))
                    if (sub != null) _podcastLibrary.update { it.copy(feeds = it.feeds + (feedUrl to feed)) }
                    _podcastBrowse.update { it.copy(loadingFeed = false, feed = feed) }
                }
                sub != null -> openPodcast(sub)
                else -> {
                    _podcastBrowse.update { it.copy(loadingFeed = false) }
                    showFeedback("Tego podcastu nie ma już na Twojej liście.")
                }
            }
        }
    }

    fun closePodcastFeed() = _podcastBrowse.update { it.copy(feed = null, feedFound = null, loadingFeed = false, youtubeMatchedEpisodeIndex = null) }

    // ---------- Podcasts tab: episodes of all subscriptions ----------

    private val _podcastLibrary = MutableStateFlow(PodcastLibraryState())
    val podcastLibrary: StateFlow<PodcastLibraryState> = _podcastLibrary.asStateFlow()
    private var podcastLibraryJob: Job? = null

    /** Shows cached episode lists at once; refreshes from the network when stale or incomplete. */
    private val _youTubeCatalog = MutableStateFlow(YouTubeCatalog())
    val youTubeCatalog: StateFlow<YouTubeCatalog> = _youTubeCatalog.asStateFlow()
    private var youTubeCatalogLoaded = false

    /** "Popularne kanały YouTube": the list in the app at once, a newer one from GitHub at most daily. */
    private fun loadYouTubeCatalog() {
        if (youTubeCatalogLoaded) return
        youTubeCatalogLoaded = true
        scope.launch(Dispatchers.IO) {
            _youTubeCatalog.value = YouTubeCatalog.load(app)
            YouTubeCatalog.refreshIfStale(app)?.let { fresh ->
                if (fresh.version >= _youTubeCatalog.value.version) _youTubeCatalog.value = fresh
            }
        }
    }

    fun loadPodcastLibrary() {
        loadYouTubeCatalog()
        scope.launch {
            val subs = prefs.podcastsFlow.first() // the stored list: just-added subscriptions included
            val cached = withContext(Dispatchers.IO) {
                subs.mapNotNull { sub -> PodcastStore.loadFeed(app, sub.feedUrl)?.let { sub.feedUrl to it } }.toMap()
            }
            _podcastLibrary.update { st -> st.copy(feeds = st.feeds.filterKeys { k -> subs.any { it.feedUrl == k } } + cached) }
            val stale = System.currentTimeMillis() - _podcastLibrary.value.lastRefreshMs > PODCAST_LIBRARY_STALE_MS
            if (subs.isNotEmpty() && (stale || subs.any { it.feedUrl !in cached })) refreshPodcastLibrary()
        }
    }

    /** Downloads every subscribed feed again (4 at a time), updates the cache and fills in missing covers. */
    fun refreshPodcastLibrary() {
        if (podcastLibraryJob?.isActive == true) return
        podcastLibraryJob = scope.launch {
            _podcastLibrary.update { it.copy(refreshing = true) }
            val subs = prefs.podcastsFlow.first()
            val fresh = withContext(Dispatchers.IO) {
                val gate = Semaphore(4)
                coroutineScope {
                    subs.map { sub ->
                        async {
                            gate.acquire()
                            try {
                                val previous = _podcastLibrary.value.feeds[sub.feedUrl]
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
            _podcastLibrary.update {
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
        val feeds = _podcastLibrary.value.feeds
        val progress = podcastProgress.value
        val now = System.currentTimeMillis()
        if (PodcastAutoQueue.apply(extras.value, subs, feeds, progress, now) === extras.value) return
        prefs.updateExtras { PodcastAutoQueue.apply(it, subs, feeds, progress, now) }
    }

    fun setPodcastGroup(feedUrls: Set<String>, name: String) {
        scope.launch { prefs.updateExtras { PodcastGroups.assign(it, feedUrls, name) } }
    }

    /** Group shown in the tab and in "Nowe" (null = all podcasts). */
    fun setPodcastGroupFilter(group: String?) = _podcastBrowse.update { it.copy(group = group, inboxFilter = null) }

    fun setPodcastLeveling(on: Boolean) {
        scope.launch { prefs.updateExtras { it.copy(podcastLeveling = on) } }
    }

    fun setPodcastForYou(on: Boolean) {
        scope.launch { prefs.updateExtras { it.copy(podcastForYou = on) } }
    }

    private fun rememberPodcastSearch(query: String, mode: PodcastSearchMode) {
        scope.launch { prefs.updateExtras { it.copy(podcastSearches = PodcastSearchHistory.add(it.podcastSearches, query, mode)) } }
    }

    fun clearPodcastSearches() {
        scope.launch { prefs.updateExtras { it.copy(podcastSearches = emptyList()) } }
    }

    /** Listening time per followed podcast, for "Dla Ciebie". */
    val podcastListened: StateFlow<Map<String, Long>> = combine(prefs.listeningTopsFlow, prefs.recentPlaysFlow) { tops, recent ->
        val measured = ListeningStats.podcastTimes(tops).associate { it.feedUrl to it.ms }
        PodcastRecommendations.listened(measured, recent)
    }.stateIn(scope, SharingStarted.WhileSubscribed(5_000), emptyMap())

    /** Time saved by skipping silence, per podcast. */
    val silenceSaved: StateFlow<Map<String, Long>> = prefs.listeningTopsFlow
        .map { tops -> ListeningStats.podcastTimes(tops).filter { it.silenceSavedMs > 0L }.associate { it.feedUrl to it.silenceSavedMs } }
        .stateIn(scope, SharingStarted.WhileSubscribed(5_000), emptyMap())

    // ---------- bookmarks in episodes ----------

    val episodeBookmarks: StateFlow<List<EpisodeBookmark>> = prefs.episodeBookmarksFlow
        .stateIn(scope, SharingStarted.WhileSubscribed(5_000), emptyList())

    fun addEpisodeBookmark(note: String = "") = command { it.addEpisodeBookmark(note) }

    fun deleteEpisodeBookmark(id: Long) {
        scope.launch { prefs.updateEpisodeBookmarks { EpisodeBookmarks.remove(it, id) } }
    }

    /** From the feed when it is known (so the rest of the queue follows), else just that episode. */
    fun playEpisodeBookmark(b: EpisodeBookmark) {
        val feed = _podcastLibrary.value.feeds[b.feedUrl]
        val index = feed?.episodes?.indexOfFirst { it.audioUrl == b.audioUrl } ?: -1
        if (feed != null && index >= 0) playPodcastEpisodeAt(feed, index, b.positionMs) else playPodcastEpisodeAt(b.toFeed(), 0, b.positionMs)
    }

    fun subscribePodcast(sub: PodcastSubscription) {
        scope.launch {
            prefs.updatePodcasts { list -> list.filterNot { it.feedUrl == sub.feedUrl } + sub }
            // Episodes already out count as seen: only later ones trigger a notification.
            val open = _podcastBrowse.value.feed?.takeIf { it.subscription.feedUrl == sub.feedUrl }
            if (open != null) {
                _podcastLibrary.update { it.copy(feeds = it.feeds + (sub.feedUrl to open)) }
                withContext(Dispatchers.IO) { PodcastStore.saveFeed(app, open) }
                val newest = PodcastAutomation.newestPubDate(open.episodes, System.currentTimeMillis())
                prefs.updateExtras { it.copy(podcastLastSeenMs = it.podcastLastSeenMs + (sub.feedUrl to newest)) }
            }
        }
    }

    /** One podcast, keeping downloads and positions (in case it comes back); can be undone. */
    fun unsubscribePodcast(feedUrl: String) = unsubscribePodcasts(setOf(feedUrl), removeData = false)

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

    private suspend fun refreshOnePodcast(feedUrl: String, prefsValue: PodcastPrefs = extras.value.prefsFor(feedUrl)) {
        val sub = podcasts.value.firstOrNull { it.feedUrl == feedUrl }
            ?: _podcastBrowse.value.feed?.subscription?.takeIf { it.feedUrl == feedUrl }
            ?: return
        val feed = withContext(Dispatchers.IO) {
            runCatching { PodcastFeeds.fetch(sub, prefsValue, _podcastLibrary.value.feeds[feedUrl]) }.getOrNull()
        }
        if (feed == null) {
            showFeedback("Nie udało się odświeżyć „${sub.title}”.")
            _podcastLibrary.update { it.copy(failed = it.failed + feedUrl) }
            return
        }
        val merged = feed.copy(subscription = PodcastLibrary.mergeSubscription(sub, feed.subscription))
        if (podcasts.value.any { it.feedUrl == feedUrl }) {
            withContext(Dispatchers.IO) { PodcastStore.saveFeed(app, merged) }
            _podcastLibrary.update { it.copy(feeds = it.feeds + (feedUrl to merged), failed = it.failed - feedUrl) }
        }
        _podcastBrowse.update { b -> if (b.feed?.subscription?.feedUrl == feedUrl) b.copy(feed = merged) else b }
    }

    fun refreshPodcast(feedUrl: String) {
        scope.launch { refreshOnePodcast(feedUrl) }
    }

    // ---------- "Zarządzaj" ----------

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
        val feedsSnapshot = _podcastLibrary.value.feeds.filterKeys { it in feedUrls }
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
            _podcastLibrary.update { it.copy(feeds = it.feeds - feedUrls, failed = it.failed - feedUrls) }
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
            loadPodcastLibrary()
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

    fun markPodcastPlayed(feedUrl: String) {
        val feed = _podcastLibrary.value.feeds[feedUrl] ?: return
        scope.launch {
            prefs.setPodcastProgressAll(feed.episodes.associate { it.audioUrl to PodcastCodec.FINISHED })
            showFeedback("Oznaczono jako wysłuchane: ${countLabel(feed.episodes.size, "odcinek", "odcinki", "odcinków")}.")
        }
    }

    fun deletePodcastDownloads(feedUrl: String) {
        val feed = _podcastLibrary.value.feeds[feedUrl] ?: return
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
        _podcastLibrary.value.feeds.mapValues { (_, feed) ->
            feed.episodes.sumOf { PodcastStore.downloadedFile(app, it.audioUrl)?.length() ?: 0L }
        }
    }

    // ---------- YouTube subscriptions (Google Takeout) ----------

    private val _youTubeSubs = MutableStateFlow(YouTubeSubsImportState())
    val youTubeSubs: StateFlow<YouTubeSubsImportState> = _youTubeSubs.asStateFlow()
    private var youTubeSubsJob: Job? = null

    fun loadYouTubeSubscriptions(uri: Uri) {
        youTubeSubsJob?.cancel()
        _youTubeSubs.value = YouTubeSubsImportState(loading = true)
        youTubeSubsJob = scope.launch {
            _youTubeSubs.value = runCatching {
                val text = withContext(Dispatchers.IO) {
                    app.contentResolver.openInputStream(uri)?.use { input ->
                        val bytes = input.readBytes()
                        require(bytes.size <= 4 * 1024 * 1024) { "plik jest za duży" }
                        String(bytes, Charsets.UTF_8)
                    } ?: error("brak dostępu do pliku")
                }
                val rows = YouTubeSubscriptionsImport.parseCsv(text)
                require(rows.isNotEmpty()) { "to nie jest plik subscriptions.csv z YouTube" }
                YouTubeSubsImportState(rows = rows)
            }.getOrElse { YouTubeSubsImportState(error = "Nie udało się wczytać: ${it.localizedMessage ?: "błąd"}") }
        }
    }

    /** For each channel, looks for the creator's audio podcast (same name) in Apple's directory. */
    fun checkYouTubeSubscriptionsRss() {
        val rows = _youTubeSubs.value.rows.take(MAX_RSS_CHECKS)
        if (rows.isEmpty() || _youTubeSubs.value.checking) return
        youTubeSubsJob?.cancel()
        _youTubeSubs.update { it.copy(checking = true, checked = 0) }
        youTubeSubsJob = scope.launch {
            for ((i, row) in rows.withIndex()) {
                val match = withContext(Dispatchers.IO) {
                    val key = YouTubeChannels.nameKey(row.title)
                    runCatching { PodcastClient.search(row.title) }.getOrDefault(emptyList())
                        .firstOrNull { YouTubeChannels.nameKey(it.title) == key || YouTubeChannels.nameKey(it.author) == key }
                }
                _youTubeSubs.update { s -> s.copy(checked = i + 1, rss = if (match != null) s.rss + (row.channelId to match) else s.rss) }
                delay(300) // Apple's directory refuses rapid-fire searches
            }
            _youTubeSubs.update { it.copy(checking = false) }
        }
    }

    /** Subscribes the chosen channels: the audio podcast (RSS) where [preferRss] has it, else YouTube. */
    fun addYouTubeChannels(selected: Set<String>, preferRss: Set<String>) {
        val state = _youTubeSubs.value
        val subs = state.rows.filter { it.channelId in selected }.map { row ->
            state.rss[row.channelId]?.takeIf { row.channelId in preferRss }
                ?: PodcastSubscription(row.feedUrl, row.title, "YouTube", "")
        }
        if (subs.isEmpty()) return
        scope.launch {
            prefs.updatePodcasts { list -> list + subs.filterNot { s -> list.any { it.feedUrl == s.feedUrl } }.distinctBy { it.feedUrl } }
            _youTubeSubs.value = YouTubeSubsImportState()
            showFeedback("Dodano ${subs.size} do Twoich podcastów. Pobieram odcinki…")
            refreshPodcastLibrary()
        }
    }

    // ---------- YouTube account (Google sign-in, read-only subscriptions) ----------

    /** New subscriptions found by the weekly check, offered in the Podcasts tab. */
    private val _ytNewChannels = MutableStateFlow<List<YouTubeChannelRow>>(emptyList())
    val ytNewChannels: StateFlow<List<YouTubeChannelRow>> = _ytNewChannels.asStateFlow()

    fun youTubeCheckDue(nowMs: Long = System.currentTimeMillis()): Boolean =
        extras.value.ytConnected && nowMs - extras.value.ytLastCheckMs > YT_CHECK_INTERVAL_MS

    fun onYouTubeLoginStarted() {
        _youTubeSubs.value = YouTubeSubsImportState(loading = true, fromAccount = true)
    }

    /** Google sign-in did not give access (cancelled, no Play services, app not registered yet). */
    fun onYouTubeLoginFailed(message: String) {
        _youTubeSubs.value = YouTubeSubsImportState(error = message)
    }

    /**
     * With a fresh access token: [interactive] shows the whole list to choose from; the weekly
     * silent check only remembers channels subscribed on YouTube since the last check.
     */
    fun onYouTubeAccessToken(token: String, interactive: Boolean) {
        scope.launch {
            val result = withContext(Dispatchers.IO) {
                runCatching { YouTubeApi.fetchSubscriptions(token) }
            }
            val rows = result.getOrElse { e ->
                if (interactive) {
                    _youTubeSubs.value = YouTubeSubsImportState(
                        error = if (e is YouTubeApi.NotAuthorized) "YouTube nie dał dostępu do listy subskrypcji. Spróbuj zalogować się ponownie."
                        else "Nie udało się pobrać subskrypcji: ${e.localizedMessage ?: "błąd"}"
                    )
                }
                return@launch
            }
            val known = extras.value.ytKnownChannels.toSet()
            val subscribed = prefs.podcastsFlow.first().map { it.feedUrl }.toSet()
            prefs.updateExtras {
                it.copy(ytConnected = true, ytKnownChannels = rows.map { r -> r.channelId }, ytLastCheckMs = System.currentTimeMillis())
            }
            if (interactive) {
                _youTubeSubs.value = YouTubeSubsImportState(
                    rows = rows,
                    fromAccount = true,
                    error = if (rows.isEmpty()) "Na tym koncie YouTube nie ma subskrypcji." else ""
                )
            } else if (known.isNotEmpty()) {
                _ytNewChannels.value = rows.filter { it.channelId !in known && it.feedUrl !in subscribed }
            }
        }
    }

    /** "Nowe subskrypcje na YouTube": the channel picker with just the new ones, ticked. */
    fun reviewNewYouTubeChannels() {
        val rows = _ytNewChannels.value
        _ytNewChannels.value = emptyList()
        if (rows.isEmpty()) return
        _youTubeSubs.value = YouTubeSubsImportState(rows = rows, fromAccount = true, preselected = rows.map { it.channelId }.toSet())
    }

    fun dismissNewYouTubeChannels() {
        _ytNewChannels.value = emptyList()
    }

    /** Forgets the connection in the app (access itself is removed in the Google account settings). */
    fun disconnectYouTube() {
        scope.launch {
            prefs.updateExtras { it.copy(ytConnected = false, ytKnownChannels = emptyList(), ytLastCheckMs = 0L) }
            _ytNewChannels.value = emptyList()
            showFeedback("Odłączono konto YouTube od aplikacji.")
        }
    }

    fun clearYouTubeSubscriptions() {
        youTubeSubsJob?.cancel()
        _youTubeSubs.value = YouTubeSubsImportState()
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
                if (added.isNotEmpty()) refreshPodcastLibrary()
                if (added.isEmpty()) "Wszystkie podcasty z pliku już subskrybujesz."
                else "Dodano ${added.size} podcastów z pliku OPML."
            }.getOrElse { "Import OPML nieudany: ${it.localizedMessage ?: "błąd"}" })
        }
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

    // ---------- chapters ----------

    fun loadPodcastChapters(ep: PodcastEpisode) {
        val st = _podcastBrowse.value
        if (ep.audioUrl in st.chapters || ep.audioUrl in st.loadingChapters) return
        if (ep.chapters.isNotEmpty() || ep.chaptersUrl.isBlank()) {
            _podcastBrowse.update { it.copy(chapters = it.chapters + (ep.audioUrl to ep.chapters)) }
            return
        }
        _podcastBrowse.update { it.copy(loadingChapters = it.loadingChapters + ep.audioUrl) }
        scope.launch {
            val list = withContext(Dispatchers.IO) {
                runCatching { PodcastClient.fetchChapters(ep.chaptersUrl) }.getOrDefault(emptyList())
            }
            _podcastBrowse.update { it.copy(chapters = it.chapters + (ep.audioUrl to list), loadingChapters = it.loadingChapters - ep.audioUrl) }
        }
    }

    // ---------- directory ----------

    fun browsePodcastCategory(index: Int) {
        val cat = PodcastDirectory.categories.getOrNull(index) ?: return
        podcastJob?.cancel()
        _podcastBrowse.update { it.copy(directoryIndex = index, directoryLoading = true, directory = emptyList(), message = null) }
        podcastJob = scope.launch {
            val result = withContext(Dispatchers.IO) {
                runCatching { PodcastClient.topChart(cat.genreId) }
            }
            _podcastBrowse.update {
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

    fun closePodcastDirectory() = _podcastBrowse.update { it.copy(directoryIndex = -1, directory = emptyList(), directoryLoading = false) }

    // ---------- "Do posłuchania" ----------

    fun togglePodcastQueue(sub: PodcastSubscription, ep: PodcastEpisode) {
        scope.launch {
            val queued = PodcastQueue.contains(extras.value.podcastQueue, ep.audioUrl)
            prefs.updateExtras { it.copy(podcastQueue = PodcastQueue.toggle(it.podcastQueue, QueuedEpisode(sub, ep))) }
            showFeedback(if (queued) "Usunięto z listy „Do posłuchania”." else "Dodano do listy „Do posłuchania”.")
            if (!queued && extras.value.podcastAutoDownload) quietly { PodcastWorker.runSoon(app) }
        }
    }

    // ---------- the user's own lists of episodes ----------

    private val _listPick = MutableStateFlow<QueuedEpisode?>(null)
    /** The episode that "Dodaj do listy…" is open for. */
    val listPick: StateFlow<QueuedEpisode?> = _listPick.asStateFlow()

    fun pickEpisodeLists(sub: PodcastSubscription, ep: PodcastEpisode) { _listPick.value = QueuedEpisode(sub, ep) }

    fun closeListPick() { _listPick.value = null }

    private val _listRenamed = MutableStateFlow<Long?>(null)
    /** The own list whose name is being changed. */
    val listRenamed: StateFlow<Long?> = _listRenamed.asStateFlow()

    fun askEpisodeListName(id: Long?) { _listRenamed.value = id }

    fun openEpisodeList(id: Long) = _podcastBrowse.update { it.copy(listOpen = id) }

    fun closeEpisodeList() = _podcastBrowse.update { it.copy(listOpen = null) }

    private fun editLists(edit: (List<EpisodeList>) -> List<EpisodeList>) {
        scope.launch { prefs.updateExtras { it.copy(podcastLists = edit(it.podcastLists)) } }
    }

    /** The same with "Cofnij", which brings back the list as it was. */
    private fun editListWithUndo(id: Long, label: (EpisodeList) -> String, edit: (List<EpisodeList>) -> List<EpisodeList>) {
        val before = episodeList(id) ?: return
        editLists(edit)
        offerPodcastUndo(label(before)) { prefs.updateExtras { it.copy(podcastLists = EpisodeLists.restore(it.podcastLists, before)) } }
    }

    private fun episodeList(id: Long): EpisodeList? = extras.value.podcastLists.firstOrNull { it.id == id }

    fun toggleOnEpisodeList(id: Long, item: QueuedEpisode) = editLists { EpisodeLists.toggle(it, id, item) }

    fun createEpisodeList(name: String, first: QueuedEpisode?) {
        val full = extras.value.podcastLists.size >= EpisodeLists.MAX_LISTS
        if (full) showFeedback("Masz już ${EpisodeLists.MAX_LISTS} list – usuń którąś, aby dodać nową.")
        else editLists { EpisodeLists.create(it, name, first, System.currentTimeMillis()) }
    }

    fun renameEpisodeList(id: Long, name: String) = editLists { EpisodeLists.rename(it, id, name) }

    fun placeOnEpisodeList(id: Long, audioUrl: String, beforeUrl: String?) = editLists { EpisodeLists.place(it, id, audioUrl, beforeUrl) }

    fun removeFromEpisodeList(id: Long, audioUrl: String) =
        editListWithUndo(id, { "Usunięto z listy „${it.name}”" }) { EpisodeLists.remove(it, id, audioUrl) }

    fun dropFinishedFromEpisodeList(id: Long) =
        editListWithUndo(id, { "Usunięto wysłuchane z listy „${it.name}”" }) { EpisodeLists.dropFinished(it, id, podcastProgress.value) }

    fun deleteEpisodeList(id: Long) {
        editListWithUndo(id, { "Usunięto listę „${it.name}”" }) { lists -> lists.filterNot { it.id == id } }
        closeEpisodeList()
    }

    /** The whole list to "Do posłuchania". */
    fun queueEpisodeList(id: Long) {
        val left = episodeList(id)?.let { PodcastQueue.withoutFinished(it.episodes, podcastProgress.value) }.orEmpty()
        queuePodcastEpisodes(left.map { FeedEpisode(PodcastFeed(it.subscription, listOf(it.episode)), 0) })
    }

    /** Plays the list, or from one of its episodes on. */
    fun playEpisodeList(id: Long, fromUrl: String?) {
        val list = episodeList(id) ?: return
        list.episodes.firstOrNull { it.audioUrl == fromUrl }?.let { if (refuseUpcoming(it.episode)) return }
        val (items, start) = EpisodeLists.toPlay(list, podcastProgress.value, fromUrl, System.currentTimeMillis())
        val first = items.getOrNull(start) ?: return
        playQueue(list.queueTitle, items.map { PodcastCodec.toTrack(it.subscription, it.episode) }, start, podcastStartMs(first.subscription.feedUrl, first.episode, null))
    }

    // ---------- reminders of premieres ----------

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

    fun setPremiereToQueue(enabled: Boolean) {
        scope.launch { prefs.updateExtras { it.copy(premiereToQueue = enabled) } }
    }

    // ---------- "Nowe" inbox ----------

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

    fun openPodcastInbox() {
        val lastVisit = extras.value.podcastLastVisitMs
        _podcastBrowse.update { it.copy(inboxOpen = true, inboxDividerMs = lastVisit) }
        scope.launch { prefs.updateExtras { it.copy(podcastLastVisitMs = System.currentTimeMillis()) } }
    }

    fun closePodcastInbox() = _podcastBrowse.update { it.copy(inboxOpen = false, inboxFilter = null) }

    fun setPodcastInboxView(inProgress: Boolean, byPodcast: Boolean) =
        _podcastBrowse.update { it.copy(inboxInProgress = inProgress, inboxByPodcast = byPodcast) }

    fun setPodcastInboxFilter(feedUrl: String?) = _podcastBrowse.update { it.copy(inboxFilter = feedUrl) }

    private val _podcastUndo = MutableStateFlow<String?>(null)
    /** Label of the inbox action that "Cofnij" can still take back. */
    val podcastUndo: StateFlow<String?> = _podcastUndo.asStateFlow()
    private var podcastUndoAction: (suspend () -> Unit)? = null
    private var podcastUndoJob: Job? = null

    private fun offerPodcastUndo(label: String, undo: suspend () -> Unit) {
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

    private fun countLabel(n: Int, one: String, few: String, many: String): String = plural(n, one, few, many)

    /** Marks episodes played (inbox swipe or "all"); "Cofnij" restores their old positions. */
    fun markPodcastEpisodesPlayed(audioUrls: List<String>) {
        if (audioUrls.isEmpty()) return
        val before = podcastProgress.value.filterKeys { it in audioUrls }
        scope.launch {
            prefs.setPodcastProgressAll(audioUrls.associateWith { PodcastCodec.FINISHED })
            offerPodcastUndo("Wysłuchane: ${countLabel(audioUrls.size, "odcinek", "odcinki", "odcinków")}") {
                prefs.removePodcastProgress(audioUrls.filterNot { it in before })
                prefs.setPodcastProgressAll(before)
            }
        }
    }

    /** "Pomiń": out of the inbox without marking anything played. */
    fun dismissPodcastEpisodes(audioUrls: List<String>) {
        if (audioUrls.isEmpty()) return
        scope.launch {
            prefs.updateExtras { it.copy(podcastDismissed = PodcastInbox.dismiss(it.podcastDismissed, audioUrls)) }
            offerPodcastUndo("Pominięte: ${countLabel(audioUrls.size, "odcinek", "odcinki", "odcinków")}") {
                prefs.updateExtras { it.copy(podcastDismissed = it.podcastDismissed.filterNot { u -> u in audioUrls }) }
            }
        }
    }

    /** Adds episodes to "Do posłuchania" (swipe or "all"); "Cofnij" takes them off again. */
    fun queuePodcastEpisodes(episodes: List<FeedEpisode>) {
        if (episodes.isEmpty()) return
        val items = episodes.filterNot { PodcastQueue.contains(extras.value.podcastQueue, it.episode.audioUrl) }
        if (items.isEmpty()) return showFeedback("To już jest na liście „Do posłuchania”.")
        val urls = items.map { it.episode.audioUrl }
        scope.launch {
            prefs.updateExtras { e ->
                e.copy(podcastQueue = items.fold(e.podcastQueue) { q, fe -> PodcastQueue.add(q, QueuedEpisode(fe.subscription, fe.episode)) })
            }
            offerPodcastUndo("Do posłuchania: ${countLabel(urls.size, "odcinek", "odcinki", "odcinków")}") {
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

    fun setPodcastAutoHideDays(days: Int) {
        if (days !in PodcastInbox.AUTO_HIDE_CHOICES) return
        scope.launch { prefs.updateExtras { it.copy(podcastAutoHideDays = days) } }
    }

    fun setPodcastContinueQueue(enabled: Boolean) {
        scope.launch { prefs.updateExtras { it.copy(podcastContinueQueue = enabled) } }
    }

    fun setYouTubeApiKey(key: String) {
        scope.launch { prefs.updateExtras { it.copy(youtubeApiKey = key.trim()) } }
    }

    // ---------- YouTube search (videos and channels) ----------

    private var youTubeSearchJob: Job? = null

    fun searchYouTube(query: String) {
        val q = query.trim()
        if (q.length < 2) return
        rememberPodcastSearch(q, PodcastSearchMode.YOUTUBE)
        youTubeSearchJob?.cancel()
        _podcastBrowse.update { it.copy(ytSearching = true, message = null) }
        youTubeSearchJob = scope.launch {
            val key = extras.value.youtubeApiKey.ifBlank { BuildConfig.YOUTUBE_API_KEY }
            val found = withContext(Dispatchers.IO) {
                runCatching {
                    YouTubeSearch.search(q, key) { AppLog.w("YouTubeSearch", it) }
                }.getOrNull()
            }
            AppLog.i(
                "YouTubeSearch",
                "„$q”: " + if (found == null) "błąd" else "${found.channels.size} kanałów, ${found.videos.size} filmów (${found.source})"
            )
            _podcastBrowse.update {
                it.copy(
                    ytSearching = false,
                    ytResults = found?.takeUnless { r -> r.isEmpty },
                    message = when {
                        found == null -> "Nie udało się połączyć z YouTube."
                        found.isEmpty -> "YouTube nic nie znalazł (albo poprosił o potwierdzenie, że nie jesteś robotem – spróbuj za chwilę)."
                        else -> null
                    }
                )
            }
        }
    }

    // ---------- search in own episodes ----------

    private var episodeSearchJob: Job? = null

    /** "Moje odcinki": titles, chapters and descriptions of all followed podcasts. */
    fun searchMyEpisodes(query: String) {
        val q = query.trim()
        if (q.length < EpisodeSearch.MIN_QUERY) return
        rememberPodcastSearch(q, PodcastSearchMode.MY_EPISODES)
        episodeSearchJob?.cancel()
        _podcastBrowse.update { it.copy(episodeSearching = true, message = null) }
        episodeSearchJob = scope.launch {
            val feeds = ownFeeds()
            val found = withContext(Dispatchers.Default) { EpisodeSearch.search(q, feeds) }
            if (found.isNotEmpty()) _podcastBrowse.update { it.copy(episodesFound = found) }
            // then what was said in them, which takes longer
            val said = withContext(Dispatchers.IO) {
                val saved = TranscriptStore.savedKeys(app)
                if (saved.isEmpty()) emptyList()
                else EpisodeSearch.searchTranscripts(q, feeds, found.map { it.episode.audioUrl }.toSet()) { ep ->
                    ensureActive()
                    if (PodcastAutomation.fileKey(ep.audioUrl) in saved) TranscriptStore.saved(app, ep.audioUrl) else null
                }
            }
            val all = found + said
            _podcastBrowse.update {
                it.copy(
                    episodeSearching = false,
                    episodesFound = all.takeIf { l -> l.isNotEmpty() },
                    message = if (all.isEmpty()) "Nie ma takich słów w odcinkach Twoich podcastów." else null
                )
            }
        }
    }

    /** Search inside the open podcast, as one types; a blank query shows all episodes again. */
    fun filterOpenPodcast(query: String) {
        episodeSearchJob?.cancel()
        val feed = _podcastBrowse.value.feed ?: return
        if (query.trim().length < EpisodeSearch.MIN_QUERY) {
            _podcastBrowse.update { it.copy(feedFound = null) }
            return
        }
        episodeSearchJob = scope.launch {
            delay(200L)
            // only the episodes count here, not the podcast's own name
            val nameless = feed.copy(subscription = feed.subscription.copy(title = ""))
            val found = withContext(Dispatchers.Default) { EpisodeSearch.search(query, listOf(nameless), limit = 200) }
            _podcastBrowse.update { b ->
                if (b.feed?.subscription?.feedUrl != feed.subscription.feedUrl) b
                else b.copy(feedFound = found.mapNotNull { f -> b.feed.episodes.indexOfFirst { it.audioUrl == f.episode.audioUrl }.takeIf { it >= 0 }?.let { f.copy(feed = b.feed, index = it) } })
            }
        }
    }

    /** Followed podcasts with the names and covers they are shown with. */
    private suspend fun ownFeeds(): List<PodcastFeed> = prefs.podcastsFlow.first().mapNotNull { sub ->
        val feed = _podcastLibrary.value.feeds[sub.feedUrl] ?: withContext(Dispatchers.IO) { PodcastStore.loadFeed(app, sub.feedUrl) }
        feed?.copy(subscription = PodcastLibrary.mergeSubscription(sub, feed.subscription))
    }

    fun setSponsorBlock(enabled: Boolean, categories: List<String>) {
        scope.launch { prefs.updateExtras { it.copy(sponsorBlock = enabled, sponsorBlockCategories = categories) } }
    }

    fun setPodcastDigest(enabled: Boolean) {
        scope.launch { prefs.updateExtras { it.copy(podcastDigest = enabled) } }
    }

    fun placeInPodcastQueue(audioUrl: String, beforeUrl: String?) {
        scope.launch { prefs.updateExtras { it.copy(podcastQueue = PodcastQueue.place(it.podcastQueue, audioUrl, beforeUrl)) } }
    }

    fun removeFromPodcastQueue(audioUrl: String) {
        scope.launch { prefs.updateExtras { it.copy(podcastQueue = PodcastQueue.remove(it.podcastQueue, audioUrl)) } }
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
    private fun refuseUpcoming(ep: PodcastEpisode): Boolean {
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
        val feed = listOfNotNull(_podcastBrowse.value.feed, _podcastLibrary.value.feeds[sub.feedUrl])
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
            val feed = _podcastLibrary.value.feeds[feedUrl]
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

    private fun podcastStartMs(feedUrl: String, ep: PodcastEpisode, explicitMs: Long?): Long {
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
            val feed = _podcastLibrary.value.feeds[entry.feedUrl]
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

    init {
        observePodcastStartDates()
    }
}

/** The Podcasts tab re-downloads feeds when they are older than this (pull-to-refresh is always possible). */
private const val PODCAST_LIBRARY_STALE_MS = 3L * 60 * 60 * 1000
/** How long "Cofnij" is offered after removing podcasts. */
private const val UNDO_WINDOW_MS = 6_000L
/** Channels checked for an audio podcast in one go (each is one directory search). */
private const val MAX_RSS_CHECKS = 150
/** How often the YouTube subscriptions are checked for new channels (when signed in). */
private const val YT_CHECK_INTERVAL_MS = 7L * 24 * 60 * 60 * 1000
