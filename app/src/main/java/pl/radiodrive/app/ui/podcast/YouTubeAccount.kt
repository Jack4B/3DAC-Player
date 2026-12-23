package pl.radiodrive.app.ui.podcast

import android.net.Uri
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import pl.radiodrive.app.data.PodcastClient
import pl.radiodrive.app.data.PodcastSubscription
import pl.radiodrive.app.data.SharedYouTubeState
import pl.radiodrive.app.data.YouTubeApi
import pl.radiodrive.app.data.YouTubeCatalog
import pl.radiodrive.app.data.YouTubeChannelRow
import pl.radiodrive.app.data.YouTubeChannels
import pl.radiodrive.app.data.YouTubeLinkResolver
import pl.radiodrive.app.data.YouTubeSubsImportState
import pl.radiodrive.app.data.YouTubeSubscriptionsImport

/** Channels from YouTube: a shared link, the list from Google Takeout or the signed-in account, the suggested ones. */
class YouTubeAccount(center: PodcastController) : PodcastPart(center) {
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

    /** Shows cached episode lists at once; refreshes from the network when stale or incomplete. */
    private val _youTubeCatalog = MutableStateFlow(YouTubeCatalog())
    val youTubeCatalog: StateFlow<YouTubeCatalog> = _youTubeCatalog.asStateFlow()

    private var youTubeCatalogLoaded = false

    /** "Popularne kanały YouTube": the list in the app at once, a newer one from GitHub at most daily. */
    internal fun loadYouTubeCatalog() {
        if (youTubeCatalogLoaded) return
        youTubeCatalogLoaded = true
        scope.launch(Dispatchers.IO) {
            _youTubeCatalog.value = YouTubeCatalog.load(app)
            YouTubeCatalog.refreshIfStale(app)?.let { fresh ->
                if (fresh.version >= _youTubeCatalog.value.version) _youTubeCatalog.value = fresh
            }
        }
    }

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
            center.refreshPodcastLibrary()
        }
    }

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
}

/** Channels checked for an audio podcast in one go (each is one directory search). */
private const val MAX_RSS_CHECKS = 150
/** How often the YouTube subscriptions are checked for new channels (when signed in). */
private const val YT_CHECK_INTERVAL_MS = 7L * 24 * 60 * 60 * 1000
