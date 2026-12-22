package pl.radiodrive.app.util

import android.content.Context
import android.os.Build
import android.util.Log
import androidx.webkit.WebViewCompat
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * A small diagnostic log for "Zgłoś problem": the last few hundred events (YouTube playback, feed
 * refreshes, radio errors, crashes) kept in memory and in a file in the app's own storage. Nothing
 * leaves the phone unless the user copies or shares it.
 */
object AppLog {
    private const val MAX_LINES = 400
    private const val FILE = "diagnostics.log"
    private const val CRASH_FILE = "last_crash.txt"
    private val lines = ArrayDeque<String>()
    private val lock = Any()
    private var dir: File? = null
    private val timeFormat = SimpleDateFormat("MM-dd HH:mm:ss", Locale.US)

    fun init(context: Context) {
        val d = context.filesDir
        dir = d
        synchronized(lock) {
            if (lines.isEmpty()) {
                runCatching { File(d, FILE).takeIf { it.isFile }?.readLines() }.getOrNull()
                    ?.takeLast(MAX_LINES)?.forEach { lines.addLast(it) }
            }
        }
        installCrashHandler()
    }

    fun i(tag: String, message: String) = add("I", tag, message, null)
    fun w(tag: String, message: String, error: Throwable? = null) = add("W", tag, message, error)
    fun e(tag: String, message: String, error: Throwable? = null) = add("E", tag, message, error)

    private fun add(level: String, tag: String, message: String, error: Throwable?) {
        val text = buildString {
            append(synchronized(timeFormat) { timeFormat.format(Date()) }).append(' ').append(level).append(' ').append(tag).append(": ")
            append(message.replace('\n', ' ').take(500))
            if (error != null) append(" – ").append(error.javaClass.simpleName).append(": ").append(error.message?.take(200).orEmpty())
        }
        when (level) {
            "E" -> Log.e(tag, message, error)
            "W" -> Log.w(tag, message, error)
            else -> Log.i(tag, message)
        }
        synchronized(lock) {
            lines.addLast(text)
            while (lines.size > MAX_LINES) lines.removeFirst()
        }
        persistSoon()
    }

    @Volatile private var dirty = false
    @Volatile private var writer: Thread? = null

    /** Writes the file at most every few seconds, off the caller's thread. */
    private fun persistSoon() {
        dirty = true
        if (writer?.isAlive == true) return
        writer = Thread {
            quietly { Thread.sleep(3_000) }
            if (dirty) {
                dirty = false
                writeNow()
            }
        }.apply { isDaemon = true; start() }
    }

    private fun writeNow() {
        val d = dir ?: return
        val snapshot = synchronized(lock) { lines.toList() }
        quietly { File(d, FILE).writeText(snapshot.joinToString("\n") + "\n") }
    }

    fun recent(): List<String> = synchronized(lock) { lines.toList() }

    fun clear() {
        synchronized(lock) { lines.clear() }
        dir?.let { d -> quietly { File(d, FILE).delete() }; quietly { File(d, CRASH_FILE).delete() } }
    }

    /** The last crash (stack trace) the app recorded, if any. */
    fun lastCrash(): String? = dir?.let { d -> runCatching { File(d, CRASH_FILE).takeIf { it.isFile }?.readText() }.getOrNull() }

    private fun installCrashHandler() {
        val previous = Thread.getDefaultUncaughtExceptionHandler()
        if (previous is CrashRecorder) return
        Thread.setDefaultUncaughtExceptionHandler(CrashRecorder(previous))
    }

    private class CrashRecorder(private val next: Thread.UncaughtExceptionHandler?) : Thread.UncaughtExceptionHandler {
        override fun uncaughtException(t: Thread, e: Throwable) {
            quietly {
                val d = dir
                if (d != null) {
                    File(d, CRASH_FILE).writeText(
                        "${Date()} wątek ${t.name}\n" + e.stackTraceToString().take(12_000)
                    )
                }
                add("E", "Crash", "Aplikacja zamknęła się z błędem w wątku ${t.name}", e)
                writeNow()
            }
            next?.uncaughtException(t, e)
        }
    }

    /** Text for "Kopiuj" / "Udostępnij": device, versions, last crash and recent events. */
    fun report(context: Context, appVersion: String): String = buildString {
        append("3DAC Player ").append(appVersion).append('\n')
        append("Android ").append(Build.VERSION.RELEASE).append(" (API ").append(Build.VERSION.SDK_INT).append("), ")
        append(Build.MANUFACTURER).append(' ').append(Build.MODEL).append('\n')
        val webView = runCatching { WebViewCompat.getCurrentWebViewPackage(context)?.versionName }.getOrNull()
        append("WebView: ").append(webView ?: "?").append('\n')
        lastCrash()?.let { append("\n--- Ostatnia awaria ---\n").append(it.take(4_000)).append('\n') }
        append("\n--- Ostatnie zdarzenia ---\n")
        recent().takeLast(200).forEach { append(it).append('\n') }
    }
}
