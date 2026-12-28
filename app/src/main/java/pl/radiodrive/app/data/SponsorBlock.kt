package pl.radiodrive.app.data

import org.json.JSONArray
import pl.radiodrive.app.util.AppHttp
import java.io.ByteArrayOutputStream
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import java.security.MessageDigest

/**
 * SponsorBlock (sponsor.ajay.app): a community database of parts of YouTube videos such as paid
 * sponsor reads, self-promotion and "subscribe" reminders, used to skip them in YouTube episodes.
 * The video is looked up by the first characters of its id's hash, so the server does not learn
 * which video is being played.
 */
object SponsorBlock {
    enum class Category(val key: String, val label: String, val about: String) {
        SPONSOR("sponsor", "Sponsor", "Płatna reklama w środku filmu."),
        SELF_PROMO("selfpromo", "Autopromocja", "Własny sklep, zbiórka, inne kanały autora."),
        INTERACTION("interaction", "Przypomnienia o subskrypcji", "„Zostaw łapkę w górę i dzwoneczek”."),
        INTRO("intro", "Czołówka", "Animacja z logo i muzyka na początku."),
        OUTRO("outro", "Napisy końcowe", "Podziękowania i plansze na końcu."),
        HOOK("hook", "Powitania i pożegnania", "Też zapowiedź tego filmu na jego początku."),
        PREVIEW("preview", "Zapowiedzi i streszczenia", "Urywki, które i tak wrócą w dalszej części."),
        FILLER("filler", "Dygresje i żarty", "Wszystko, co nie jest na temat. Potrafi wyciąć sporo rozmowy.")
    }

    val DEFAULT_CATEGORIES: Set<String> = setOf(Category.SPONSOR.key, Category.SELF_PROMO.key, Category.INTERACTION.key)

    const val PREFIX_LENGTH = 5

    /** "mute": only the sound is unwanted, the picture matters. Here there is only sound, so it is skipped too. */
    private val ACTIONS = listOf("skip", "mute")

    /** [category] is the first part's; [categories] lists every part of a merged run. */
    data class Segment(val startMs: Long, val endMs: Long, val category: String, val categories: List<String> = listOf(category))

    /** Five characters, as the service recommends: thousands of videos share them. */
    fun hashPrefix(videoId: String): String =
        MessageDigest.getInstance("SHA-256").digest(videoId.toByteArray()).joinToString("") { "%02x".format(it) }.take(PREFIX_LENGTH)

    /** Segments of [videoId] from the hash-prefix answer (which lists several videos). */
    fun parse(json: String, videoId: String, categories: Set<String>): List<Segment> = runCatching {
        val arr = JSONArray(json)
        (0 until arr.length()).asSequence()
            .mapNotNull { arr.optJSONObject(it) }
            .filter { it.optString("videoID") == videoId }
            .flatMap { v ->
                val segs = v.optJSONArray("segments") ?: JSONArray()
                (0 until segs.length()).asSequence().mapNotNull { segs.optJSONObject(it) }
            }
            .filter { it.optString("actionType", "skip") in ACTIONS && it.optString("category") in categories }
            .mapNotNull { s ->
                val range = s.optJSONArray("segment") ?: return@mapNotNull null
                val start = (range.optDouble(0, -1.0) * 1000).toLong()
                val end = (range.optDouble(1, -1.0) * 1000).toLong()
                // too short to be worth a jump, or broken
                if (start < 0 || end - start < 1_000L) null else Segment(start, end, s.optString("category"))
            }
            .sortedBy { it.startMs }
            .toList()
            .let(::merge)
    }.getOrDefault(emptyList())

    /**
     * Parts that touch or overlap (less than [toleranceMs] apart), e.g. a sponsor read followed by
     * self-promotion, become one jump: two jumps in a row cut the sound twice.
     */
    fun merge(segments: List<Segment>, toleranceMs: Long = 1_000L): List<Segment> {
        val out = mutableListOf<Segment>()
        for (s in segments.sortedBy { it.startMs }) {
            val last = out.lastOrNull()
            if (last != null && s.startMs <= last.endMs + toleranceMs) {
                out[out.size - 1] = last.copy(
                    endMs = maxOf(last.endMs, s.endMs),
                    categories = (last.categories + s.categories).distinct()
                )
            } else {
                out += s
            }
        }
        return out
    }

    /** "Sponsor, Autopromocja" */
    fun label(segment: Segment): String = segment.categories.joinToString(", ") { label(it) }

    /** One of [segments] starts within [ms] from [positionMs]. */
    fun startsWithin(segments: List<Segment>, positionMs: Long, ms: Long): Boolean =
        segments.any { it.startMs - positionMs in 0..ms }

    /** The segment [positionMs] is in (not within its last second), if any. */
    fun segmentAt(segments: List<Segment>, positionMs: Long): Segment? =
        segments.firstOrNull { positionMs >= it.startMs && positionMs < it.endMs - 1_000L }

    /**
     * How long to wait before asking about the playing video again. Parts of a fresh video are often
     * marked while it is being listened to; [misses] is the number of questions in a row without an answer.
     */
    fun nextCheckMs(misses: Int): Long = when (misses) {
        0 -> 15 * 60_000L
        1 -> 20_000L
        2 -> 60_000L
        else -> 5 * 60_000L
    }

    fun url(videoId: String, categories: Set<String>): String {
        fun list(items: Collection<String>) = URLEncoder.encode(items.joinToString(",", "[", "]") { "\"$it\"" }, "UTF-8")
        return "https://sponsor.ajay.app/api/skipSegments/${hashPrefix(videoId)}?categories=${list(categories)}&actionTypes=${list(ACTIONS)}"
    }

    fun label(category: String): String = Category.entries.firstOrNull { it.key == category }?.label ?: category

    /** Segments for one video; empty when there are none, null when the server did not answer. */
    fun fetch(videoId: String, categories: Set<String>): List<Segment>? {
        if (categories.isEmpty()) return emptyList()
        val conn = (URL(url(videoId, categories)).openConnection() as HttpURLConnection).apply {
            connectTimeout = 6_000
            readTimeout = 8_000
            setRequestProperty("User-Agent", AppHttp.USER_AGENT)
        }
        return try {
            when (conn.responseCode) {
                404 -> emptyList() // nothing marked
                200 -> conn.inputStream.use { input ->
                    val out = ByteArrayOutputStream()
                    val buf = ByteArray(8 * 1024)
                    while (true) {
                        val n = input.read(buf)
                        if (n < 0) break
                        out.write(buf, 0, n)
                        if (out.size() > 512 * 1024) return null
                    }
                    parse(out.toString("UTF-8"), videoId, categories)
                }
                else -> null
            }
        } catch (_: Exception) {
            null
        } finally {
            conn.disconnect()
        }
    }
}
