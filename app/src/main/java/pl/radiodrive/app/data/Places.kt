package pl.radiodrive.app.data

import kotlin.math.abs
import org.json.JSONArray
import org.json.JSONObject
import pl.radiodrive.app.model.AudiobookChapter
import pl.radiodrive.app.util.TimeFormatters

/** A moment of an audiobook or an episode that can be gone back to, also when something else plays. */
data class Place(
    /** Id of the book, or the episode's audio address. */
    val id: String,
    val isBook: Boolean,
    val title: String,
    /** In the chapter of a book, or in the episode's own time. */
    val positionMs: Long,
    /** Counted from the beginning of the whole book; the same as [positionMs] in an episode. */
    val wholeMs: Long,
    val durationMs: Long = 0L,
    val chapterIndex: Int = 0,
    /** Blank when the book has one chapter. */
    val chapter: String = "",
    val feedUrl: String = "",
    val podcast: String = "",
    val image: String = "",
    val atMs: Long = 0L
) {
    /** "1:12:30", with the chapter in a book that has more of them. */
    val label: String get() = TimeFormatters.formatTimestamp(positionMs).let { if (chapter.isBlank()) it else "$chapter, $it" }

    /** The chapter and the position in it; the book may be divided differently than when this was written down. */
    fun inBook(chapters: List<AudiobookChapter>): Pair<Int, Long> =
        if (chapters.any { it.durationMs <= 0L }) chapterIndex.coerceIn(0, chapters.lastIndex.coerceAtLeast(0)) to positionMs
        else BookPosition.locate(chapters, wholeMs)

    fun toBookmark() = EpisodeBookmark(id, feedUrl, podcast, title, image, positionMs, createdAtMs = atMs)

    fun encode(): JSONObject = JSONObject().put("id", id).put("b", isBook).put("t", title).put("p", positionMs).put("w", wholeMs)
        .put("d", durationMs).put("ci", chapterIndex).put("c", chapter).put("f", feedUrl).put("pt", podcast).put("im", image).put("at", atMs)

    companion object {
        fun decode(o: JSONObject?): Place? {
            val id = o?.optString("id").orEmpty()
            if (o == null || id.isBlank()) return null
            return Place(
                id, o.optBoolean("b"), o.optString("t"), o.optLong("p").coerceAtLeast(0L), o.optLong("w").coerceAtLeast(0L), o.optLong("d"),
                o.optInt("ci").coerceAtLeast(0), o.optString("c"), o.optString("f"), o.optString("pt"), o.optString("im"), o.optLong("at")
            )
        }
    }
}

/** Places left by a jump, newest first. */
object PlaceHistory {
    private const val MAX = 60
    private const val MAX_PER_ITEM = 8
    private const val SAME_MS = 60_000L

    fun add(list: List<Place>, place: Place): List<Place> {
        val rest = list.filterNot { it.id == place.id && abs(it.wholeMs - place.wholeMs) < SAME_MS }
        val sameItem = rest.filter { it.id == place.id }.take(MAX_PER_ITEM - 1).toSet()
        return (listOf(place) + rest.filter { it.id != place.id || it in sameItem }).take(MAX)
    }

    fun of(list: List<Place>, id: String?): List<Place> = list.filter { it.id == id }

    fun encode(list: List<Place>): JSONArray = JSONArray().apply { list.forEach { put(it.encode()) } }

    fun decode(array: JSONArray?): List<Place> =
        if (array == null) emptyList() else (0 until array.length()).mapNotNull { Place.decode(array.optJSONObject(it)) }.take(MAX)
}

/**
 * Notices a long jump inside one book or episode (the bar moved by accident, another chapter) and
 * keeps the place it started from. Fed with the present place about once a second.
 */
class JumpWatch {
    private var last: Place? = null
    private var lastAtMs = 0L
    private var sameItemSinceMs = 0L
    private var origin: Place? = null
    private var jumpedAtMs = 0L

    /** Where to go back to; offered for [OFFER_MS] after the last jump. */
    fun offer(nowMs: Long): Place? = origin?.takeIf { nowMs - jumpedAtMs < OFFER_MS }

    /** [own]: the app itself moved on (an advert skipped, a repeated fragment). Returns a place to write down. */
    fun seen(place: Place?, nowMs: Long, own: Boolean): Place? {
        val before = last
        val sinceMs = nowMs - lastAtMs
        last = place
        lastAtMs = nowMs
        if (place == null || before == null || before.id != place.id) {
            sameItemSinceMs = nowMs
            origin = null
            return null
        }
        val moved = place.wholeMs - before.wholeMs
        // played on at up to 3x
        val jumped = !own && (moved < -MIN_JUMP_MS || moved > MIN_JUMP_MS + sinceMs.coerceAtLeast(0L) * 3)
        if (!jumped) return null
        // a new item starts at 0 and only then moves to where it was left
        if (nowMs - sameItemSinceMs < SETTLED_MS) return null
        // played to the end and started again
        if (before.durationMs > 0L && before.wholeMs > before.durationMs - END_MS) return null
        val searching = offer(nowMs)
        jumpedAtMs = nowMs
        if (searching != null) {
            // still looking for the place: the first one is the one that was lost
            if (abs(place.wholeMs - searching.wholeMs) < BACK_MS) origin = null
            return null
        }
        origin = before.copy(atMs = nowMs)
        return origin
    }

    companion object {
        const val MIN_JUMP_MS = 90_000L
        const val OFFER_MS = 20_000L
        private const val SETTLED_MS = 5_000L
        private const val END_MS = 10_000L
        private const val BACK_MS = 30_000L
    }
}

/** Listening that nobody touched for a long time at night: [place] is where the phone was last touched. */
data class AsleepPlace(
    val place: Place,
    val touchedAtMs: Long,
    /** How much played after that. */
    val heardMs: Long,
    val endedAtMs: Long,
    /** It played until somebody came back; otherwise it had stopped by itself. */
    val untilTouched: Boolean
) {
    fun encode(): JSONObject = JSONObject().put("pl", place.encode()).put("t", touchedAtMs).put("h", heardMs).put("e", endedAtMs).put("u", untilTouched)

    companion object {
        fun decode(o: JSONObject?): AsleepPlace? {
            val place = Place.decode(o?.optJSONObject("pl")) ?: return null
            return AsleepPlace(place, o!!.optLong("t"), o.optLong("h"), o.optLong("e"), o.optBoolean("u"))
        }
    }
}

/** Works out where someone fell asleep. Fed about once a second with what plays and when the phone was last touched. */
class SleepWatch(private val hourOf: (Long) -> Int) {
    private var mark: Place? = null
    private var markedAtMs = 0L
    private var heardMs = 0L
    private var lastTickMs = 0L
    private var playedLast = false
    private var stoppedAtMs = 0L
    private var told = false

    /** Somebody was still up soon after the end: what the last [tick] had found does not count. */
    var takenBack = false
        private set

    fun tick(nowMs: Long, place: Place?, playing: Boolean, touchedAtMs: Long): AsleepPlace? {
        if (playing && playedLast) heardMs += (nowMs - lastTickMs).coerceIn(0L, 2_000L)
        lastTickMs = nowMs
        if (playing) stoppedAtMs = 0L else if (playedLast) stoppedAtMs = nowMs
        playedLast = playing
        takenBack = false
        val found = if (touchedAtMs > markedAtMs) {
            // stopped long ago, or still playing after hours
            val stopped = stoppedAtMs
            val result = when {
                told -> null
                stopped > 0L && touchedAtMs - stopped >= AWAKE_MS -> found(STOPPED_HEARD_MS, stopped, false)
                stopped == 0L || touchedAtMs - stopped < STOP_SURE_MS -> found(PLAYED_HEARD_MS, touchedAtMs, true)
                else -> null
            }
            takenBack = told && touchedAtMs - stopped < AWAKE_MS
            mark = place
            markedAtMs = touchedAtMs
            heardMs = 0L
            told = false
            result
        } else if (!told && stoppedAtMs > 0L && nowMs - stoppedAtMs >= STOP_SURE_MS) {
            found(STOPPED_HEARD_MS, stoppedAtMs, false)?.also { told = true }
        } else null
        if (mark == null && playing && place != null) {
            mark = place
            markedAtMs = nowMs
            heardMs = 0L
        }
        return found
    }

    private fun found(minHeardMs: Long, endedAtMs: Long, untilTouched: Boolean): AsleepPlace? {
        val place = mark ?: return null
        if (heardMs < minHeardMs || !isNight(hourOf(markedAtMs))) return null
        return AsleepPlace(place, markedAtMs, heardMs, endedAtMs, untilTouched)
    }

    companion object {
        /** Nobody touched the phone for this long and the sound went out by itself (sleep timer, end of the list). */
        const val STOPPED_HEARD_MS = 10 * 60_000L
        /** It was still playing when somebody came back. */
        const val PLAYED_HEARD_MS = 3 * 60 * 60_000L
        /** Back within this time after the end: awake after all. */
        const val AWAKE_MS = 45 * 60_000L
        private const val VALID_MS = 16 * 60 * 60_000L
        /** Longer than the gap between two episodes. */
        private const val STOP_SURE_MS = 10_000L
        /** Closer than this there is nothing to go back to. */
        private const val SAME_PLACE_MS = 2 * 60_000L

        fun isNight(hour: Int): Boolean = hour >= 20 || hour < 5

        /** Whether to ask about [found] now; when not, it can be forgotten. */
        fun asks(found: AsleepPlace, nowMs: Long, current: Place?): Boolean {
            val since = nowMs - found.endedAtMs
            if (since !in 0..VALID_MS || (!found.untilTouched && since < AWAKE_MS)) return false
            return current == null || current.id != found.place.id || abs(current.wholeMs - found.place.wholeMs) >= SAME_PLACE_MS
        }
    }
}
