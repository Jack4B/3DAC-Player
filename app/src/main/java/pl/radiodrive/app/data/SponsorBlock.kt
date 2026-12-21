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
    enum class Category(val key: String, val label: String) {
        SPONSOR("sponsor", "Sponsor"),
        SELF_PROMO("selfpromo", "Autopromocja"),
        INTERACTION("interaction", "Przypomnienia o subskrypcji"),
        INTRO("intro", "Czołówka"),
        OUTRO("outro", "Napisy końcowe")
    }

    val DEFAULT_CATEGORIES: Set<String> = setOf(Category.SPONSOR.key, Category.SELF_PROMO.key, Category.INTERACTION.key)

    /** [category] is the first part's; [categories] lists every part of a merged run. */
    data class Segment(val startMs: Long, val endMs: Long, val category: String, val categories: List<String> = listOf(category))

    fun hashPrefix(videoId: String): String =
        MessageDigest.getInstance("SHA-256").digest(videoId.toByteArray()).joinToString("") { "%02x".format(it) }.take(4)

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
            .filter { it.optString("actionType", "skip") == "skip" && it.optString("category") in categories }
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

    /** The segment [positionMs] is in (not within its last second), if any. */
    fun segmentAt(segments: List<Segment>, positionMs: Long): Segment? =
        segments.firstOrNull { positionMs >= it.startMs && positionMs < it.endMs - 1_000L }

    fun label(category: String): String = Category.entries.firstOrNull { it.key == category }?.label ?: category

    /** Segments for one video; empty when there are none, null when the server did not answer. */
    fun fetch(videoId: String, categories: Set<String>): List<Segment>? {
        if (categories.isEmpty()) return emptyList()
        val cats = URLEncoder.encode(categories.joinToString(",", "[", "]") { "\"$it\"" }, "UTF-8")
        val conn = (URL("https://sponsor.ajay.app/api/skipSegments/${hashPrefix(videoId)}?categories=$cats").openConnection() as HttpURLConnection).apply {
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
