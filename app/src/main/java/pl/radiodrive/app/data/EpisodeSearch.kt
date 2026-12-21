package pl.radiodrive.app.data

import pl.radiodrive.app.audio.LibrarySearch

/** An episode found by [EpisodeSearch]: in its title, in one of its [chapter] titles or in its description. */
data class EpisodeFound(
    val feed: PodcastFeed,
    val index: Int,
    /** The words are in this chapter: playing can start there. */
    val chapter: PodcastChapter? = null,
    /** The part of the description with the words, when that is where they are. */
    val snippet: String = "",
    /** The words are said at this moment (found in the transcript); -1 = not known. */
    val saidAtMs: Long = -1L
) {
    val episode: PodcastEpisode get() = feed.episodes[index]
}

/** "Moje odcinki": finds episodes of followed podcasts by title, chapters, description and podcast. */
object EpisodeSearch {
    const val MIN_QUERY = 2
    const val LIMIT = 50
    private const val SNIPPET_BEFORE = 40
    private const val SNIPPET_CHARS = 140

    /**
     * Every word has to be somewhere in the episode or its podcast's name, and at least one in the
     * episode itself (a podcast's name alone would bring its whole archive). Titles come first,
     * then chapters, then descriptions; within each, the newest first.
     */
    fun search(rawQuery: String, feeds: Collection<PodcastFeed>, limit: Int = LIMIT): List<EpisodeFound> {
        val words = wordsOf(rawQuery)
        if (words.isEmpty()) return emptyList()
        // Nothing with these exact words: Polish endings differ ("Dukaja" – "Dukaj"), so try the stems.
        return find(words, feeds, limit).ifEmpty {
            val stems = words.map(::stem)
            if (stems == words) emptyList() else find(stems, feeds, limit)
        }
    }

    /**
     * The same in what was said, for episodes with a transcript on the phone ([saved]: its saved form).
     * Slower, so it runs after [search]; episodes in [except] were found already. Newest first.
     */
    fun searchTranscripts(
        rawQuery: String,
        feeds: Collection<PodcastFeed>,
        except: Set<String>,
        limit: Int = LIMIT,
        saved: (PodcastEpisode) -> String?
    ): List<EpisodeFound> {
        val words = wordsOf(rawQuery)
        if (words.isEmpty()) return emptyList()
        val stems = words.map(::stem)
        val exact = ArrayList<EpisodeFound>()
        val similar = ArrayList<EpisodeFound>()
        for (feed in feeds) feed.episodes.forEachIndexed { i, ep ->
            if (ep.audioUrl in except) return@forEachIndexed
            val text = saved(ep) ?: return@forEachIndexed
            fun found(line: TranscriptLine) = EpisodeFound(feed, i, snippet = "„${line.text}”", saidAtMs = line.startMs)
            val line = Transcripts.findSaved(text, words)
            if (line != null) exact += found(line)
            else if (exact.isEmpty() && stems != words) Transcripts.findSaved(text, stems)?.let { similar += found(it) }
        }
        return exact.ifEmpty { similar }.sortedByDescending { it.episode.pubDateMs }.distinctBy { it.episode.audioUrl }.take(limit)
    }

    private fun wordsOf(rawQuery: String): List<String> {
        val q = LibrarySearch.normalize(rawQuery)
        if (q.length < MIN_QUERY) return emptyList()
        val all = q.split(' ').filter { it.isNotBlank() }.distinct()
        // "o", "w", "z" are in every text
        return all.filter { it.length > 1 }.ifEmpty { all }
    }

    private fun stem(word: String): String = when {
        word.length >= 8 -> word.dropLast(2)
        word.length >= 5 -> word.dropLast(1)
        else -> word
    }

    private fun find(words: List<String>, feeds: Collection<PodcastFeed>, limit: Int): List<EpisodeFound> {
        val hits = ArrayList<Pair<Int, EpisodeFound>>()
        for (feed in feeds) {
            val podcast = LibrarySearch.normalize(feed.subscription.title)
            // words the podcast's name already has need not be repeated in the episode
            val own = words.filterNot { podcast.contains(it) }
            feed.episodes.forEachIndexed { i, ep -> match(own, words, feed, i, ep)?.let { hits += it } }
        }
        return hits
            .sortedWith(compareBy<Pair<Int, EpisodeFound>> { it.first }.thenByDescending { it.second.episode.pubDateMs })
            .distinctBy { it.second.episode.audioUrl }
            .take(limit)
            .map { it.second }
    }

    private fun match(own: List<String>, words: List<String>, feed: PodcastFeed, index: Int, ep: PodcastEpisode): Pair<Int, EpisodeFound>? {
        val needed = own.ifEmpty { words }
        val title = LibrarySearch.normalize(ep.title)
        if (needed.all { title.contains(it) }) return 0 to EpisodeFound(feed, index)
        val left = needed.filterNot { title.contains(it) }
        val chapters = ep.chapters.map { it to LibrarySearch.normalize(it.title) }
        chapters.firstOrNull { (_, t) -> left.all { t.contains(it) } }?.let { (chapter, _) ->
            return 1 to EpisodeFound(feed, index, chapter = chapter)
        }
        if (ep.description.isBlank() && chapters.isEmpty()) return null
        val description = LibrarySearch.normalize(ep.description)
        if (!left.all { w -> description.contains(w) || chapters.any { it.second.contains(w) } }) return null
        return 2 to EpisodeFound(feed, index, snippet = snippet(ep.description, left))
    }

    /** About a line and a half of [text] around the first of [words]. */
    internal fun snippet(text: String, words: List<String>): String {
        val clean = text.replace(Regex("\\s+"), " ").trim()
        val normalized = LibrarySearch.normalize(clean)
        val at = words.map { normalized.indexOf(it) }.filter { it >= 0 }.minOrNull() ?: return ""
        // removing accents keeps the length of ordinary text, so the place is the same in both
        val near = (at - SNIPPET_BEFORE).coerceIn(0, clean.length)
        val from = if (near == 0) 0 else clean.indexOf(' ', near).let { if (it in 0..at) it + 1 else near }
        val to = (from + SNIPPET_CHARS).coerceAtMost(clean.length)
        return (if (from > 0) "…" else "") + clean.substring(from, to).trim() + (if (to < clean.length) "…" else "")
    }
}
