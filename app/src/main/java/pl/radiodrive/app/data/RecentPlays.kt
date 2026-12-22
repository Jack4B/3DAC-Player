package pl.radiodrive.app.data

import org.json.JSONArray
import org.json.JSONObject
import pl.radiodrive.app.model.Audiobook
import pl.radiodrive.app.model.PlaybackSource
import pl.radiodrive.app.model.PlayerUiState

/** What a "Ostatnio odtwarzane" entry is, so it can be resumed the right way. */
enum class RecentKind { RADIO, MUSIC, AUDIOBOOK, PODCAST }

/**
 * One thing listened to recently, across all sources: a station, an album or playlist (with the
 * track it was on), an audiobook or a podcast episode. Holds enough to resume it later even when
 * the podcast is no longer subscribed.
 */
data class RecentPlay(
    val kind: RecentKind,
    val title: String,
    val subtitle: String = "",
    val artwork: String = "",
    val positionMs: Long = 0L,
    val durationMs: Long = 0L,
    val playedAtMs: Long = 0L,
    val stationId: String = "",
    val trackUri: String = "",
    val queueTitle: String = "",
    val audiobookId: String = "",
    val chapterIndex: Int = 0,
    val feedUrl: String = ""
) {
    /** One entry per station, album/playlist, audiobook and podcast episode. */
    val id: String
        get() = when (kind) {
            RecentKind.RADIO -> "radio:$stationId"
            RecentKind.MUSIC -> "music:" + queueTitle.ifBlank { trackUri }
            RecentKind.AUDIOBOOK -> "book:$audiobookId"
            RecentKind.PODCAST -> "podcast:$trackUri"
        }

    /** 0..1 when the position means something (not for radio). */
    val progress: Float
        get() = if (kind == RecentKind.RADIO || durationMs <= 0L) 0f else (positionMs.toFloat() / durationMs).coerceIn(0f, 1f)
}

object RecentPlays {
    const val MAX = 30

    /** The entry of what is in the player now, playing or paused; null when there is nothing. */
    fun idOf(state: PlayerUiState): String? = when (state.activeSource) {
        PlaybackSource.RADIO -> state.currentStation?.id?.let { "radio:$it" }
        PlaybackSource.AUDIOBOOK -> state.currentAudiobook?.id?.let { "book:$it" }
        PlaybackSource.OFFLINE -> state.currentTrack?.let { track ->
            if (PodcastCodec.isPodcastTrack(track)) "podcast:${track.uriString}"
            else "music:" + state.currentQueueTitle.ifBlank { track.uriString }
        }
    }

    /** An audiobook from the library as an entry, where it was left. */
    fun of(book: Audiobook): RecentPlay = RecentPlay(
        kind = RecentKind.AUDIOBOOK,
        title = book.title,
        subtitle = book.author,
        artwork = book.artworkPath,
        positionMs = book.elapsedTotalMs,
        durationMs = book.totalDurationMs,
        playedAtMs = book.lastPlayedAtMs.takeIf { book.isStarted } ?: 0L,
        audiobookId = book.id,
        chapterIndex = book.currentChapterIndex
    )

    /** [entry] moves to the front; an older entry for the same thing is replaced. */
    fun upsert(list: List<RecentPlay>, entry: RecentPlay): List<RecentPlay> =
        (listOf(entry) + list.filterNot { it.id == entry.id }).take(MAX)

    fun remove(list: List<RecentPlay>, id: String): List<RecentPlay> = list.filterNot { it.id == id }

    fun encode(list: List<RecentPlay>): String = JSONArray().apply {
        list.forEach { r ->
            put(
                JSONObject()
                    .put("k", r.kind.name)
                    .put("t", r.title)
                    .put("s", r.subtitle)
                    .put("a", r.artwork)
                    .put("p", r.positionMs)
                    .put("d", r.durationMs)
                    .put("at", r.playedAtMs)
                    .put("st", r.stationId)
                    .put("tu", r.trackUri)
                    .put("q", r.queueTitle)
                    .put("b", r.audiobookId)
                    .put("c", r.chapterIndex)
                    .put("f", r.feedUrl)
            )
        }
    }.toString()

    fun decode(raw: String?): List<RecentPlay> {
        if (raw.isNullOrBlank()) return emptyList()
        val arr = runCatching { JSONArray(raw) }.getOrNull() ?: return emptyList()
        return (0 until arr.length()).mapNotNull { i ->
            val o = arr.optJSONObject(i) ?: return@mapNotNull null
            val kind = runCatching { RecentKind.valueOf(o.optString("k")) }.getOrNull() ?: return@mapNotNull null
            RecentPlay(
                kind = kind,
                title = o.optString("t").ifBlank { return@mapNotNull null },
                subtitle = o.optString("s"),
                artwork = o.optString("a"),
                positionMs = o.optLong("p").coerceAtLeast(0L),
                durationMs = o.optLong("d").coerceAtLeast(0L),
                playedAtMs = o.optLong("at"),
                stationId = o.optString("st"),
                trackUri = o.optString("tu"),
                queueTitle = o.optString("q"),
                audiobookId = o.optString("b"),
                chapterIndex = o.optInt("c").coerceAtLeast(0),
                feedUrl = o.optString("f")
            )
        }.distinctBy { it.id }.take(MAX)
    }
}
