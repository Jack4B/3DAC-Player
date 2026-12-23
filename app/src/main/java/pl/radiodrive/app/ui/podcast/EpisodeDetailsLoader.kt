package pl.radiodrive.app.ui.podcast

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import pl.radiodrive.app.data.DescriptionChapters
import pl.radiodrive.app.data.PodcastChapter
import pl.radiodrive.app.data.PodcastClient
import pl.radiodrive.app.data.PodcastEpisode
import pl.radiodrive.app.data.PodcastSubscription
import pl.radiodrive.app.data.TranscriptLine
import pl.radiodrive.app.data.TranscriptStore
import pl.radiodrive.app.data.YouTubeChannels
import pl.radiodrive.app.util.AppLog

/** What an episode is about: its description, chapters and transcript. */
class EpisodeDetailsLoader(center: PodcastController) : PodcastPart(center) {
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
        val feedUrl = library.value.feeds.entries.firstOrNull { (_, f) -> f.episodes.any { it.audioUrl == audioUrl } }?.key ?: return
        val ep = savedEpisode(feedUrl, audioUrl) ?: return
        scope.launch { wholeDescription(feedUrl, ep) }
    }

    private fun savedEpisode(feedUrl: String, audioUrl: String): PodcastEpisode? =
        listOfNotNull(browse.value.feed?.takeIf { it.subscription.feedUrl == feedUrl }, library.value.feeds[feedUrl])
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

    fun loadPodcastChapters(ep: PodcastEpisode) {
        val st = browse.value
        if (ep.audioUrl in st.chapters || ep.audioUrl in st.loadingChapters) return
        if (ep.chapters.isNotEmpty() || ep.chaptersUrl.isBlank()) {
            browse.update { it.copy(chapters = it.chapters + (ep.audioUrl to ep.chapters)) }
            return
        }
        browse.update { it.copy(loadingChapters = it.loadingChapters + ep.audioUrl) }
        scope.launch {
            val list = withContext(Dispatchers.IO) {
                runCatching { PodcastClient.fetchChapters(ep.chaptersUrl) }.getOrDefault(emptyList())
            }
            browse.update { it.copy(chapters = it.chapters + (ep.audioUrl to list), loadingChapters = it.loadingChapters - ep.audioUrl) }
        }
    }
}
