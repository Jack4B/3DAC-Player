package pl.radiodrive.app.data

import kotlin.math.abs
import org.json.JSONArray
import org.json.JSONObject
import pl.radiodrive.app.util.TimeFormatters

/** A marked moment of a podcast episode; holds enough to play it even after unsubscribing. */
data class EpisodeBookmark(
    val audioUrl: String,
    val feedUrl: String,
    val podcast: String,
    val title: String,
    val image: String = "",
    /** In the episode's own time. */
    val positionMs: Long,
    val note: String = "",
    /** Also the bookmark's id. */
    val createdAtMs: Long
) {
    fun toFeed(): PodcastFeed = PodcastFeed(
        PodcastSubscription(feedUrl, podcast, imageUrl = image),
        listOf(PodcastEpisode(guid = audioUrl, title = title, audioUrl = audioUrl, imageUrl = image))
    )
}

object EpisodeBookmarks {
    const val MAX = 500

    fun add(list: List<EpisodeBookmark>, b: EpisodeBookmark): List<EpisodeBookmark> {
        // two taps within a few seconds are one moment
        val same = list.firstOrNull { it.audioUrl == b.audioUrl && abs(it.positionMs - b.positionMs) < 3_000L }
        return if (same != null && b.note.isBlank()) list else (listOf(b) + list.filterNot { it === same }).take(MAX)
    }

    fun remove(list: List<EpisodeBookmark>, id: Long): List<EpisodeBookmark> = list.filterNot { it.createdAtMs == id }

    fun ofEpisode(list: List<EpisodeBookmark>, audioUrl: String): List<EpisodeBookmark> =
        list.filter { it.audioUrl == audioUrl }.sortedBy { it.positionMs }

    /** Text for the share sheet: a YouTube link opens at that second. */
    fun shareText(b: EpisodeBookmark): String {
        val videoId = YouTubeChannels.videoIdOf(b.audioUrl)
        val at = TimeFormatters.formatTimestamp(b.positionMs)
        return buildString {
            if (b.note.isNotBlank()) append(b.note).append('\n')
            append(b.title).append(" – ").append(b.podcast).append(", od ").append(at)
            if (videoId != null) append("\nhttps://youtu.be/$videoId?t=${b.positionMs / 1000}")
            else if (PodcastCodec.isHttpUrl(b.audioUrl)) append('\n').append(b.audioUrl)
        }
    }

    fun encode(list: List<EpisodeBookmark>): String = JSONArray().apply {
        list.forEach {
            put(
                JSONObject().put("u", it.audioUrl).put("f", it.feedUrl).put("pt", it.podcast).put("t", it.title)
                    .put("im", it.image).put("p", it.positionMs).put("n", it.note).put("at", it.createdAtMs)
            )
        }
    }.toString()

    fun decode(raw: String?): List<EpisodeBookmark> {
        val arr = raw?.takeIf { it.isNotBlank() }?.let { runCatching { JSONArray(it) }.getOrNull() } ?: return emptyList()
        return (0 until arr.length()).mapNotNull { i ->
            val o = arr.optJSONObject(i) ?: return@mapNotNull null
            val url = o.optString("u")
            if (!PodcastCodec.isEpisodeUrl(url)) return@mapNotNull null
            EpisodeBookmark(
                url, o.optString("f"), o.optString("pt"), o.optString("t").ifBlank { "Odcinek" }, o.optString("im"),
                o.optLong("p").coerceAtLeast(0L), o.optString("n").take(500), o.optLong("at")
            )
        }
    }
}
