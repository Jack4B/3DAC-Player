package pl.radiodrive.app.widget

import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import androidx.core.graphics.scale
import androidx.core.net.toUri
import java.io.ByteArrayOutputStream
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import pl.radiodrive.app.data.YouTubeArtwork
import pl.radiodrive.app.util.AppHttp

/** 2x2 widget: artwork, title, progress and 30-second skips (station switching for radio). */
class PlayerWidgetLargeProvider : AppWidgetProvider() {
    override fun onUpdate(context: Context, appWidgetManager: AppWidgetManager, appWidgetIds: IntArray) {
        PlayerWidgetProvider.renderLargeFromCache(context, appWidgetManager, appWidgetIds)
    }
}

/** Small, downscaled artwork for RemoteViews (whose bitmaps travel over Binder). Call off the main thread. */
object WidgetArtwork {
    private const val TARGET_PX = 256
    private const val MAX_DOWNLOAD = 4 * 1024 * 1024

    @Volatile
    private var cachedPath: String? = null

    @Volatile
    private var cachedBitmap: Bitmap? = null

    fun load(context: Context, path: String): Bitmap? {
        if (path.isBlank()) return null
        if (path == cachedPath) return cachedBitmap
        val bytes = runCatching { readBytes(context, path) }.getOrNull()
        val bmp = bytes?.let { decodeScaled(it, YouTubeArtwork.isLetterboxed(path)) }
        cachedPath = path
        cachedBitmap = bmp
        return bmp
    }

    /** Decodes [path] without touching the single-entry cache of the player widget. */
    fun decode(context: Context, path: String): Bitmap? =
        runCatching { readBytes(context, path) }.getOrNull()?.let { decodeScaled(it, YouTubeArtwork.isLetterboxed(path)) }

    private fun readBytes(context: Context, path: String): ByteArray? = when {
        path.startsWith("http://") || path.startsWith("https://") -> download(path)
        path.startsWith("content://") -> context.contentResolver.openInputStream(path.toUri())?.use { it.readBytes() }
        else -> File(path.removePrefix("file://")).takeIf { it.isFile && it.length() < MAX_DOWNLOAD }?.readBytes()
    }

    private fun download(url: String): ByteArray? {
        val conn = (URL(url).openConnection() as HttpURLConnection).apply {
            connectTimeout = 5_000
            readTimeout = 8_000
            setRequestProperty("User-Agent", AppHttp.USER_AGENT)
        }
        return try {
            if (conn.responseCode != 200 || conn.contentLengthLong > MAX_DOWNLOAD) null
            else conn.inputStream.use { input ->
                val out = ByteArrayOutputStream()
                val buf = ByteArray(16 * 1024)
                while (true) {
                    val n = input.read(buf)
                    if (n < 0) break
                    out.write(buf, 0, n)
                    if (out.size() > MAX_DOWNLOAD) return null
                }
                out.toByteArray()
            }
        } finally {
            conn.disconnect()
        }
    }

    /** The middle square; [letterboxed] pictures lose their black bars first. */
    private fun decodeScaled(bytes: ByteArray, letterboxed: Boolean): Bitmap? {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
        if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return null
        var sample = 1
        while (bounds.outWidth / (sample * 2) >= TARGET_PX && bounds.outHeight / (sample * 2) >= TARGET_PX) sample *= 2
        val decoded = BitmapFactory.decodeByteArray(bytes, 0, bytes.size, BitmapFactory.Options().apply { inSampleSize = sample }) ?: return null
        val side = minOf(decoded.width, if (letterboxed) decoded.height * 3 / 4 else decoded.height)
        val square = Bitmap.createBitmap(decoded, (decoded.width - side) / 2, (decoded.height - side) / 2, side, side)
        return if (side > TARGET_PX) square.scale(TARGET_PX, TARGET_PX) else square
    }
}
