package pl.radiodrive.app.ui.podcast

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import pl.radiodrive.app.BuildConfig
import pl.radiodrive.app.data.EpisodeSearch
import pl.radiodrive.app.data.PodcastAutomation
import pl.radiodrive.app.data.PodcastClient
import pl.radiodrive.app.data.PodcastFeed
import pl.radiodrive.app.data.PodcastLibrary
import pl.radiodrive.app.data.PodcastSearchHistory
import pl.radiodrive.app.data.PodcastSearchMode
import pl.radiodrive.app.data.PodcastStore
import pl.radiodrive.app.data.TranscriptStore
import pl.radiodrive.app.data.YouTubeChannels
import pl.radiodrive.app.data.YouTubeLinkResolver
import pl.radiodrive.app.data.YouTubeSearch
import pl.radiodrive.app.util.AppLog

/** Looking for podcasts, YouTube videos and episodes of the followed podcasts. */
class PodcastFinder(center: PodcastController) : PodcastPart(center) {
    fun searchPodcasts(term: String) {
        val extracted = YouTubeLinkResolver.extractFirstUrl(term)
        if (extracted != null && YouTubeLinkResolver.isYouTubeUrl(extracted)) {
            center.addPodcastByUrl(extracted)
            return
        }
        rememberPodcastSearch(term, PodcastSearchMode.PODCASTS)
        center.podcastJob?.cancel()
        browse.update { it.copy(searching = true, message = null, youtubeMeta = null, youtubeMatchedEpisodeIndex = null) }
        center.podcastJob = scope.launch {
            // Apple's podcast directory and, in parallel, a YouTube channel of exactly this name.
            val (result, channels) = withContext(Dispatchers.IO) {
                val yt = async { runCatching { YouTubeChannels.findByName(term) }.getOrDefault(emptyList()) }
                val apple = runCatching { PodcastClient.search(term) }
                apple to yt.await()
            }
            val merged = (channels + result.getOrDefault(emptyList())).distinctBy { it.feedUrl }
            browse.update {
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

    fun clearPodcastSearch() {
        youTubeSearchJob?.cancel()
        episodeSearchJob?.cancel()
        browse.update {
            it.copy(
                searchResults = emptyList(), message = null, youtubeMeta = null, searching = false, ytResults = null, ytSearching = false,
                episodesFound = null, episodeSearching = false
            )
        }
    }

    private fun rememberPodcastSearch(query: String, mode: PodcastSearchMode) {
        scope.launch { prefs.updateExtras { it.copy(podcastSearches = PodcastSearchHistory.add(it.podcastSearches, query, mode)) } }
    }

    fun clearPodcastSearches() {
        scope.launch { prefs.updateExtras { it.copy(podcastSearches = emptyList()) } }
    }

    private var youTubeSearchJob: Job? = null

    fun searchYouTube(query: String) {
        val q = query.trim()
        if (q.length < 2) return
        rememberPodcastSearch(q, PodcastSearchMode.YOUTUBE)
        youTubeSearchJob?.cancel()
        browse.update { it.copy(ytSearching = true, message = null) }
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
            browse.update {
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

    private var episodeSearchJob: Job? = null

    /** "Moje odcinki": titles, chapters and descriptions of all followed podcasts. */
    fun searchMyEpisodes(query: String) {
        val q = query.trim()
        if (q.length < EpisodeSearch.MIN_QUERY) return
        rememberPodcastSearch(q, PodcastSearchMode.MY_EPISODES)
        episodeSearchJob?.cancel()
        browse.update { it.copy(episodeSearching = true, message = null) }
        episodeSearchJob = scope.launch {
            val feeds = ownFeeds()
            val found = withContext(Dispatchers.Default) { EpisodeSearch.search(q, feeds) }
            if (found.isNotEmpty()) browse.update { it.copy(episodesFound = found) }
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
            browse.update {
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
        val feed = browse.value.feed ?: return
        if (query.trim().length < EpisodeSearch.MIN_QUERY) {
            browse.update { it.copy(feedFound = null) }
            return
        }
        episodeSearchJob = scope.launch {
            delay(200L)
            // only the episodes count here, not the podcast's own name
            val nameless = feed.copy(subscription = feed.subscription.copy(title = ""))
            val found = withContext(Dispatchers.Default) { EpisodeSearch.search(query, listOf(nameless), limit = 200) }
            browse.update { b ->
                if (b.feed?.subscription?.feedUrl != feed.subscription.feedUrl) b
                else b.copy(feedFound = found.mapNotNull { f -> b.feed.episodes.indexOfFirst { it.audioUrl == f.episode.audioUrl }.takeIf { it >= 0 }?.let { f.copy(feed = b.feed, index = it) } })
            }
        }
    }

    /** Followed podcasts with the names and covers they are shown with. */
    private suspend fun ownFeeds(): List<PodcastFeed> = prefs.podcastsFlow.first().mapNotNull { sub ->
        val feed = library.value.feeds[sub.feedUrl] ?: withContext(Dispatchers.IO) { PodcastStore.loadFeed(app, sub.feedUrl) }
        feed?.copy(subscription = PodcastLibrary.mergeSubscription(sub, feed.subscription))
    }
}
