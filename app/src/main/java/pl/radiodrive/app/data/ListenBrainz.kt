package pl.radiodrive.app.data

import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import org.json.JSONArray
import org.json.JSONObject
import pl.radiodrive.app.util.AppHttp

/** One listen for ListenBrainz (https://listenbrainz.readthedocs.io/en/latest/users/json.html). */
data class LbListen(
    val artist: String,
    val track: String,
    val release: String,
    val durationMs: Long,
    val listenedAtSec: Long
)

object ListenBrainzPayload {
    const val MAX_QUEUE = 1000
    private const val MAX_BATCH = 500

    /** Submit a listen once half the track or 4 minutes were heard; tracks under 30 s are skipped. */
    fun isScrobbleDue(audibleMs: Long, durationMs: Long): Boolean {
        if (durationMs in 1..29_999) return false
        val threshold = if (durationMs > 0) minOf(durationMs / 2, 240_000L) else 240_000L
        return audibleMs >= threshold
    }

    fun isSubmittable(artist: String, track: String): Boolean =
        artist.isNotBlank() && track.isNotBlank() && !artist.equals("Nieznany wykonawca", ignoreCase = true)

    private fun metadata(l: LbListen): JSONObject = JSONObject()
        .put("artist_name", l.artist.trim())
        .put("track_name", l.track.trim())
        .apply { if (l.release.isNotBlank()) put("release_name", l.release.trim()) }
        .put(
            "additional_info",
            JSONObject()
                .put("media_player", "3DAC Player")
                .put("submission_client", "3DAC Player")
                .apply { if (l.durationMs > 0) put("duration_ms", l.durationMs) }
        )

    fun playingNow(l: LbListen): String = JSONObject()
        .put("listen_type", "playing_now")
        .put("payload", JSONArray().put(JSONObject().put("track_metadata", metadata(l))))
        .toString()

    /** "single" for one listen, "import" for a backlog batch. */
    fun listens(items: List<LbListen>): String = JSONObject()
        .put("listen_type", if (items.size == 1) "single" else "import")
        .put(
            "payload",
            JSONArray().apply {
                items.take(MAX_BATCH).forEach { put(JSONObject().put("listened_at", it.listenedAtSec).put("track_metadata", metadata(it))) }
            }
        )
        .toString()

    fun encodeQueue(items: List<LbListen>): String = JSONArray().apply {
        items.takeLast(MAX_QUEUE).forEach {
            put(JSONObject().put("a", it.artist).put("t", it.track).put("r", it.release).put("d", it.durationMs).put("at", it.listenedAtSec))
        }
    }.toString()

    fun decodeQueue(raw: String): List<LbListen> {
        if (raw.isBlank()) return emptyList()
        return runCatching {
            val arr = JSONArray(raw)
            (0 until arr.length()).mapNotNull { i ->
                val o = arr.optJSONObject(i) ?: return@mapNotNull null
                LbListen(o.optString("a"), o.optString("t"), o.optString("r"), o.optLong("d"), o.optLong("at"))
                    .takeIf { isSubmittable(it.artist, it.track) && it.listenedAtSec > 0 }
            }
        }.getOrDefault(emptyList())
    }

    fun batchSize(): Int = MAX_BATCH
}

/** Minimal ListenBrainz HTTP client; the user token is sent only to api.listenbrainz.org. */
class ListenBrainzClient(private val token: String) {
    sealed interface Result {
        data object Ok : Result
        data object Unauthorized : Result
        data class Failed(val message: String, val retryable: Boolean) : Result
    }

    /** Returns the ListenBrainz user name for a valid token, null for an invalid one; throws on network errors. */
    fun validate(): String? {
        val conn = open("validate-token", "GET")
        return try {
            if (conn.responseCode != 200) return null
            val body = JSONObject(conn.inputStream.bufferedReader().use { it.readText() })
            if (body.optBoolean("valid")) body.optString("user_name").ifBlank { "?" } else null
        } finally {
            conn.disconnect()
        }
    }

    fun submit(json: String): Result = try {
        val conn = open("submit-listens", "POST")
        try {
            conn.doOutput = true
            conn.setRequestProperty("Content-Type", "application/json")
            conn.outputStream.use { it.write(json.toByteArray(Charsets.UTF_8)) }
            when (val code = conn.responseCode) {
                200 -> Result.Ok
                401 -> Result.Unauthorized
                400 -> Result.Failed("Odrzucone dane (400)", retryable = false)
                else -> Result.Failed("HTTP $code", retryable = true)
            }
        } finally {
            conn.disconnect()
        }
    } catch (e: IOException) {
        Result.Failed(e.message ?: "Brak sieci", retryable = true)
    }

    private fun open(path: String, method: String): HttpURLConnection =
        (URL("https://api.listenbrainz.org/1/$path").openConnection() as HttpURLConnection).apply {
            connectTimeout = 8_000
            readTimeout = 10_000
            requestMethod = method
            setRequestProperty("User-Agent", AppHttp.USER_AGENT)
            setRequestProperty("Authorization", "Token $token")
        }
}
