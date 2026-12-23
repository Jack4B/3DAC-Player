package pl.radiodrive.app.data

import org.json.JSONArray
import org.json.JSONObject

/** "Przypomnij": an announced premiere or live stream to be told about when it starts. */
data class PremiereReminder(
    val audioUrl: String,
    val feedUrl: String,
    val title: String,
    val podcast: String,
    val image: String,
    val startMs: Long
) {
    fun toQueued(): QueuedEpisode = QueuedEpisode(
        PodcastSubscription(feedUrl, podcast),
        PodcastEpisode(guid = audioUrl, title = title, audioUrl = audioUrl, imageUrl = image, pubDateMs = startMs)
    )
}

object Premieres {
    private const val MAX = 50
    /** A reminder the phone could not give in time (switched off) is still worth something for a while. */
    private const val LATE_MS = 3 * 60 * 60_000L

    fun contains(list: List<PremiereReminder>, audioUrl: String): Boolean = list.any { it.audioUrl == audioUrl }

    fun toggle(list: List<PremiereReminder>, sub: PodcastSubscription, ep: PodcastEpisode): List<PremiereReminder> =
        if (contains(list, ep.audioUrl)) list.filterNot { it.audioUrl == ep.audioUrl }
        else (list + PremiereReminder(ep.audioUrl, sub.feedUrl, ep.title, sub.title, ep.imageUrl, ep.scheduledMs)).takeLast(MAX)

    fun nextStartMs(list: List<PremiereReminder>): Long? = list.minOfOrNull { it.startMs }

    fun due(list: List<PremiereReminder>, nowMs: Long): List<PremiereReminder> = list.filter { it.startMs <= nowMs }

    fun isTooLate(reminder: PremiereReminder, nowMs: Long): Boolean = nowMs - reminder.startMs > LATE_MS

    /** The channel moved the start: the reminder moves with it. */
    fun follow(list: List<PremiereReminder>, feed: PodcastFeed): List<PremiereReminder> = list.map { r ->
        val ep = feed.episodes.firstOrNull { it.audioUrl == r.audioUrl }
        if (ep == null || ep.scheduledMs <= 0L || ep.scheduledMs == r.startMs) r else r.copy(startMs = ep.scheduledMs, title = ep.title)
    }

    /** [reminder] at the front of "Do posłuchania". */
    fun toFront(queue: List<QueuedEpisode>, reminder: PremiereReminder): List<QueuedEpisode> {
        val known = queue.firstOrNull { it.audioUrl == reminder.audioUrl } ?: reminder.toQueued()
        // it has started: no longer "Wkrótce"
        val started = known.copy(episode = known.episode.copy(scheduledMs = 0L))
        return (listOf(started) + queue.filterNot { it.audioUrl == reminder.audioUrl }).take(PodcastQueue.MAX_SIZE)
    }

    fun encode(list: List<PremiereReminder>): JSONArray = JSONArray().apply {
        list.forEach {
            put(JSONObject().put("u", it.audioUrl).put("f", it.feedUrl).put("t", it.title).put("pt", it.podcast).put("im", it.image).put("s", it.startMs))
        }
    }

    fun decode(array: JSONArray?): List<PremiereReminder> = if (array == null) emptyList() else (0 until array.length()).mapNotNull { i ->
        val o = array.optJSONObject(i) ?: return@mapNotNull null
        val url = o.optString("u").ifBlank { return@mapNotNull null }
        PremiereReminder(url, o.optString("f"), o.optString("t"), o.optString("pt"), o.optString("im"), o.optLong("s"))
    }.take(MAX)
}
