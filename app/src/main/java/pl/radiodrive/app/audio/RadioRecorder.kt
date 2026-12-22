package pl.radiodrive.app.audio

import android.content.ContentValues
import android.content.Context
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import androidx.compose.runtime.compositionLocalOf
import java.io.File
import java.io.OutputStream
import java.net.HttpURLConnection
import java.net.URL
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import pl.radiodrive.app.model.RadioStation
import pl.radiodrive.app.util.AppHttp
import pl.radiodrive.app.util.quietly

data class RadioRecordingState(
    val active: Boolean = false,
    val stationName: String = "",
    val startedAtMs: Long = 0L,
    val bytes: Long = 0L,
    val fileName: String = "",
    val message: String? = null
)

/** What the radio card needs: the state and a start/stop toggle for the current station. */
class RadioRecordingUi(val state: RadioRecordingState, val toggle: () -> Unit)

val LocalRadioRecording = compositionLocalOf<RadioRecordingUi?> { null }

/**
 * Records a radio stream to Music/3DAC Player (MediaStore; app music folder before Android 10).
 * Uses its own connection to the stream without ICY metadata, so the bytes are a playable MP3/AAC file.
 */
class RadioRecorder(private val context: Context, private val scope: CoroutineScope) {
    private val _state = MutableStateFlow(RadioRecordingState())
    val state: StateFlow<RadioRecordingState> = _state.asStateFlow()
    private var job: Job? = null

    fun toggle(station: RadioStation?) {
        if (_state.value.active) stop() else if (station != null) start(station)
    }

    fun start(station: RadioStation) = start(station.name, station.streamUrl)

    /** Records [streamUrl] for at most [maxDurationMs]; false when a recording is already running. */
    fun start(stationName: String, streamUrl: String, maxDurationMs: Long = MAX_DURATION_MS): Boolean {
        if (job?.isActive == true) return false
        val startedAt = System.currentTimeMillis()
        _state.value = RadioRecordingState(active = true, stationName = stationName, startedAtMs = startedAt)
        job = scope.launch {
            var target: Target? = null
            try {
                val conn = openStream(streamUrl)
                try {
                    val ext = extensionFor(conn.contentType)
                    val name = recordingFileName(stationName, startedAt, ext)
                    target = createTarget(name, mimeFor(ext))
                    _state.update { it.copy(fileName = name) }
                    target.stream.use { out ->
                        conn.inputStream.use { input ->
                            val buf = ByteArray(64 * 1024)
                            var total = 0L
                            var lastUi = 0L
                            while (isActive) {
                                val n = input.read(buf)
                                if (n < 0) break
                                out.write(buf, 0, n)
                                total += n
                                if (total - lastUi > 256 * 1024) {
                                    lastUi = total
                                    _state.update { it.copy(bytes = total) }
                                }
                                if (System.currentTimeMillis() - startedAt > maxDurationMs) break
                            }
                            _state.update { it.copy(bytes = total) }
                        }
                    }
                } finally {
                    conn.disconnect()
                }
                target.finish()
                _state.update { it.copy(active = false, message = "Zapisano nagranie: ${it.fileName} (Muzyka/3DAC Player)") }
            } catch (e: Exception) {
                val saved = _state.value.bytes > 0
                quietly { target?.finish?.invoke() }
                _state.update {
                    it.copy(
                        active = false,
                        message = if (saved && e is CancellationException) {
                            "Zapisano nagranie: ${it.fileName} (Muzyka/3DAC Player)"
                        } else if (saved) {
                            "Nagrywanie przerwane (${e.message ?: "błąd sieci"}). Zapisano to, co udało się nagrać."
                        } else {
                            "Nie udało się nagrać: ${e.message ?: "błąd sieci"}"
                        }
                    )
                }
                if (e is CancellationException) throw e
            }
        }
        return true
    }

    fun stop() {
        job?.cancel()
    }

    fun clearMessage() = _state.update { it.copy(message = null) }

    private class Target(val stream: OutputStream, val finish: () -> Unit)

    /**
     * Saves a file to Music/3DAC Player: [write] fills it. Runs on the caller's thread (use IO).
     * Returns the file name shown to the user.
     */
    fun saveFile(name: String, mime: String, write: (OutputStream) -> Unit): String {
        val target = createTarget(name, mime)
        target.stream.use(write)
        target.finish()
        return name
    }

    private fun openStream(url: String): HttpURLConnection {
        var current = url
        repeat(5) {
            val conn = (URL(current).openConnection() as HttpURLConnection).apply {
                connectTimeout = 10_000
                readTimeout = 20_000
                instanceFollowRedirects = false
                setRequestProperty("User-Agent", AppHttp.STREAM_USER_AGENT)
                setRequestProperty("Icy-MetaData", "0")
            }
            val code = conn.responseCode
            if (code in 300..399) {
                val next = conn.getHeaderField("Location")
                conn.disconnect()
                current = URL(URL(current), next ?: throw IllegalStateException("Przekierowanie bez adresu")).toString()
                return@repeat
            }
            if (code != 200) {
                conn.disconnect()
                throw IllegalStateException("HTTP $code")
            }
            val type = conn.contentType.orEmpty()
            if (type.contains("mpegurl", ignoreCase = true) || type.contains("x-scpls", ignoreCase = true)) {
                conn.disconnect()
                throw IllegalStateException("Ta stacja nadaje jako lista HLS/PLS – nagrywanie nieobsługiwane")
            }
            return conn
        }
        throw IllegalStateException("Za dużo przekierowań")
    }

    private fun createTarget(name: String, mime: String): Target {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            val resolver = context.contentResolver
            val values = ContentValues().apply {
                put(MediaStore.Audio.Media.DISPLAY_NAME, name)
                put(MediaStore.Audio.Media.MIME_TYPE, mime)
                put(MediaStore.Audio.Media.RELATIVE_PATH, Environment.DIRECTORY_MUSIC + "/3DAC Player")
                put(MediaStore.Audio.Media.IS_PENDING, 1)
            }
            val uri: Uri = resolver.insert(MediaStore.Audio.Media.EXTERNAL_CONTENT_URI, values)
                ?: throw IllegalStateException("Brak dostępu do folderu Muzyka")
            val out = resolver.openOutputStream(uri) ?: throw IllegalStateException("Nie można zapisać pliku")
            return Target(out) {
                resolver.update(uri, ContentValues().apply { put(MediaStore.Audio.Media.IS_PENDING, 0) }, null, null)
            }
        }
        val dir = File(context.getExternalFilesDir(Environment.DIRECTORY_MUSIC), "3DAC Player").apply { mkdirs() }
        return Target(File(dir, name).outputStream()) {}
    }

    companion object {
        const val MAX_DURATION_MS = 3L * 60 * 60 * 1000

        fun extensionFor(contentType: String?): String {
            val t = contentType.orEmpty().lowercase(Locale.ROOT)
            return when {
                "aac" in t || "aacp" in t -> "aac"
                "ogg" in t || "opus" in t -> "ogg"
                "flac" in t -> "flac"
                else -> "mp3"
            }
        }

        fun mimeFor(ext: String): String = when (ext) {
            "aac" -> "audio/aac"
            "ogg" -> "audio/ogg"
            "flac" -> "audio/flac"
            else -> "audio/mpeg"
        }

        fun recordingFileName(stationName: String, startedAtMs: Long, ext: String): String {
            val safe = stationName.replace(Regex("[^\\p{L}\\p{N} ._-]"), "").replace(Regex("\\s+"), " ").trim().ifBlank { "Radio" }.take(40)
            val stamp = SimpleDateFormat("yyyy-MM-dd_HH-mm", Locale.US).format(Date(startedAtMs))
            return "$safe $stamp.$ext"
        }
    }
}
