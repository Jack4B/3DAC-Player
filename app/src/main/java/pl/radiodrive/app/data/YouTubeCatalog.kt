package pl.radiodrive.app.data

import android.content.Context
import org.json.JSONObject
import pl.radiodrive.app.util.AppHttp
import pl.radiodrive.app.util.quietly
import java.io.ByteArrayOutputStream
import java.io.File
import java.net.HttpURLConnection
import java.net.URL

/** A YouTube channel suggested in the Podcasts tab. */
data class CatalogChannel(
    val channelId: String,
    val title: String,
    val category: String = "",
    val description: String = "",
    val imageUrl: String = ""
) {
    fun toSubscription() = PodcastSubscription(YouTubeChannels.feedUrlFor(channelId), title, "YouTube", imageUrl)
}

/**
 * "Popularne kanały YouTube" and switches that change without an app release. The list ships with
 * the app (assets/youtube_channels.json) and is refreshed at most daily from the same file on the
 * repository's main branch, so a channel can be added or a feature switched on by editing that file.
 */
data class YouTubeCatalog(
    val version: Int = 0,
    /** Shows "Połącz z YouTube" (Google sign-in) to everybody once the app is verified by Google. */
    val youtubeLogin: Boolean = false,
    val channels: List<CatalogChannel> = emptyList()
) {
    companion object {
        const val REMOTE_URL = "https://raw.githubusercontent.com/Jack4B/3DAC-Player/main/app/src/main/assets/youtube_channels.json"
        private const val ASSET = "youtube_channels.json"
        private const val CACHE = "youtube_channels.json"
        private const val MAX_BYTES = 256 * 1024
        private const val REFRESH_MS = 24L * 60 * 60 * 1000
        private val CHANNEL_ID = Regex("""^UC[A-Za-z0-9_-]{22}$""")

        fun parse(json: String): YouTubeCatalog? = runCatching {
            val o = JSONObject(json)
            val arr = o.optJSONArray("channels") ?: return null
            val channels = (0 until arr.length()).mapNotNull { i ->
                val c = arr.optJSONObject(i) ?: return@mapNotNull null
                val id = c.optString("channelId").trim()
                val title = c.optString("title").trim()
                if (!CHANNEL_ID.matches(id) || title.isEmpty()) return@mapNotNull null
                CatalogChannel(
                    channelId = id,
                    title = title.take(100),
                    category = c.optString("category").take(60),
                    description = c.optString("description").take(300),
                    imageUrl = c.optString("imageUrl").takeIf { it.startsWith("https://") }.orEmpty()
                )
            }.distinctBy { it.channelId }
            YouTubeCatalog(o.optInt("version"), o.optBoolean("youtubeLogin"), channels)
        }.getOrNull()

        private fun cacheFile(context: Context) = File(context.filesDir, CACHE)

        /** The newest list on the phone: the downloaded copy, else the one in the app. */
        fun load(context: Context): YouTubeCatalog {
            val cached = runCatching { cacheFile(context).takeIf { it.isFile }?.readText() }.getOrNull()?.let(::parse)
            val bundled = runCatching { context.assets.open(ASSET).bufferedReader().use { it.readText() } }.getOrNull()?.let(::parse)
            return listOfNotNull(cached, bundled).maxByOrNull { it.version } ?: YouTubeCatalog()
        }

        /** Downloads the list when the copy on the phone is older than a day. Returns it when it changed. */
        fun refreshIfStale(context: Context, nowMs: Long = System.currentTimeMillis()): YouTubeCatalog? {
            val file = cacheFile(context)
            if (file.isFile && nowMs - file.lastModified() < REFRESH_MS) return null
            val text = download() ?: return null
            val parsed = parse(text)?.takeIf { it.channels.isNotEmpty() } ?: return null
            quietly {
                val tmp = File(file.parentFile, file.name + ".tmp")
                tmp.writeText(text)
                if (!tmp.renameTo(file)) { file.delete(); tmp.renameTo(file) }
            }
            return parsed
        }

        private fun download(): String? {
            val conn = (URL(REMOTE_URL).openConnection() as HttpURLConnection).apply {
                connectTimeout = 8_000
                readTimeout = 10_000
                setRequestProperty("User-Agent", AppHttp.USER_AGENT)
            }
            return try {
                if (conn.responseCode != 200) return null
                conn.inputStream.use { input ->
                    val out = ByteArrayOutputStream()
                    val buf = ByteArray(8 * 1024)
                    while (true) {
                        val n = input.read(buf)
                        if (n < 0) break
                        out.write(buf, 0, n)
                        if (out.size() > MAX_BYTES) return null
                    }
                    out.toString("UTF-8")
                }
            } catch (_: Exception) {
                null
            } finally {
                conn.disconnect()
            }
        }
    }
}
