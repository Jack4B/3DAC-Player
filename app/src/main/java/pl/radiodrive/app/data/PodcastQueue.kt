package pl.radiodrive.app.data

import org.json.JSONArray
import org.json.JSONObject

/** One episode on the "Do posłuchania" list, with enough of its podcast to play it offline. */
data class QueuedEpisode(
    val subscription: PodcastSubscription,
    val episode: PodcastEpisode,
    /** When it was put on the list (for the sync between phones). */
    val addedAtMs: Long = 0L
) {
    val audioUrl: String get() = episode.audioUrl
}

/** The "Do posłuchania" list: order kept by the user, finished episodes drop off. */
object PodcastQueue {
    const val MAX_SIZE = 200

    fun contains(queue: List<QueuedEpisode>, audioUrl: String): Boolean = queue.any { it.audioUrl == audioUrl }

    /** Adds to the end (or moves nothing when already queued). */
    fun add(queue: List<QueuedEpisode>, item: QueuedEpisode): List<QueuedEpisode> =
        if (contains(queue, item.audioUrl)) queue else (queue + item).takeLast(MAX_SIZE)

    fun remove(queue: List<QueuedEpisode>, audioUrl: String): List<QueuedEpisode> = queue.filterNot { it.audioUrl == audioUrl }

    fun toggle(queue: List<QueuedEpisode>, item: QueuedEpisode): List<QueuedEpisode> =
        if (contains(queue, item.audioUrl)) remove(queue, item.audioUrl) else add(queue, item)

    /** An episode taken off returns before the one that followed it in [before]. */
    fun putBack(queue: List<QueuedEpisode>, before: List<QueuedEpisode>, audioUrl: String): List<QueuedEpisode> {
        val at = before.indexOfFirst { it.audioUrl == audioUrl }
        if (at < 0 || contains(queue, audioUrl)) return queue
        val next = before.drop(at + 1).firstOrNull { contains(queue, it.audioUrl) }
        return place(add(queue, before[at]), audioUrl, next?.audioUrl)
    }

    /** [audioUrl] right before [beforeUrl], or at the end when that is null. */
    fun place(queue: List<QueuedEpisode>, audioUrl: String, beforeUrl: String?): List<QueuedEpisode> {
        val item = queue.firstOrNull { it.audioUrl == audioUrl } ?: return queue
        if (audioUrl == beforeUrl) return queue
        val rest = queue.filterNot { it.audioUrl == audioUrl }
        val to = rest.indexOfFirst { it.audioUrl == beforeUrl }.takeIf { it >= 0 } ?: rest.size
        return rest.toMutableList().apply { add(to, item) }
    }

    fun withoutFinished(queue: List<QueuedEpisode>, progress: Map<String, Long>): List<QueuedEpisode> =
        queue.filterNot { progress[it.audioUrl] == PodcastCodec.FINISHED }

    /** Without announced premieres too: one in the middle would stop everything after it. */
    fun playable(queue: List<QueuedEpisode>, progress: Map<String, Long>, nowMs: Long): List<QueuedEpisode> =
        withoutFinished(queue, progress).filterNot { it.episode.isUpcoming(nowMs) }

    fun encode(queue: List<QueuedEpisode>): JSONArray = JSONArray().apply {
        queue.forEach { q ->
            val e = q.episode
            val s = q.subscription
            put(
                JSONObject()
                    .put("f", s.feedUrl).put("pt", s.title).put("pa", s.author).put("pi", s.imageUrl)
                    .put("g", e.guid).put("t", e.title).put("u", e.audioUrl).put("d", e.pubDateMs).put("l", e.durationMs)
                    .apply {
                        if (e.chaptersUrl.isNotBlank()) put("cu", e.chaptersUrl)
                        if (e.transcriptUrl.isNotBlank()) put("tr", e.transcriptUrl)
                        if (e.chapters.isNotEmpty()) put("ch", PodcastCodec.encodeChapters(e.chapters))
                        if (e.imageUrl.isNotBlank()) put("im", e.imageUrl)
                        // a premiere with a known start: playable from then on
                        if (e.scheduledMs > 0L) put("sch", e.scheduledMs)
                        if (q.addedAtMs > 0L) put("ad", q.addedAtMs)
                    }
            )
        }
    }

    fun decode(arr: JSONArray?): List<QueuedEpisode> {
        if (arr == null) return emptyList()
        return (0 until arr.length()).mapNotNull { i ->
            val o = arr.optJSONObject(i) ?: return@mapNotNull null
            val feed = o.optString("f")
            val audio = o.optString("u")
            if (!PodcastCodec.isHttpUrl(feed) || !PodcastCodec.isEpisodeUrl(audio)) return@mapNotNull null
            QueuedEpisode(
                PodcastSubscription(feed, o.optString("pt").ifBlank { feed }, o.optString("pa"), o.optString("pi")),
                PodcastEpisode(
                    guid = o.optString("g").ifBlank { audio },
                    title = o.optString("t").ifBlank { "Odcinek" },
                    audioUrl = audio,
                    pubDateMs = o.optLong("d"),
                    durationMs = o.optLong("l"),
                    chaptersUrl = o.optString("cu").takeIf { PodcastCodec.isHttpUrl(it) }.orEmpty(),
                    transcriptUrl = o.optString("tr").takeIf { PodcastCodec.isHttpUrl(it) }.orEmpty(),
                    chapters = PodcastCodec.decodeChapters(o.optJSONArray("ch")),
                    // queued before 3.8.1: a video's own picture is known from its id, not the channel's newest one
                    imageUrl = o.optString("im").takeIf { PodcastCodec.isHttpUrl(it) }
                        ?: YouTubeChannels.videoIdOf(audio)?.let { YouTubeArtwork.feedThumbnail(it) }.orEmpty(),
                    scheduledMs = o.optLong("sch").coerceAtLeast(0L)
                ),
                o.optLong("ad")
            )
        }.distinctBy { it.audioUrl }.take(MAX_SIZE)
    }
}
