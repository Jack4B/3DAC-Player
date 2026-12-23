package pl.radiodrive.app.data

import android.content.Context
import java.io.File
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import java.security.MessageDigest
import pl.radiodrive.app.util.AppHttp
import pl.radiodrive.app.util.quietly

/** Pure decisions of the podcast worker: what is new, what to keep downloaded, where playback starts. */
object PodcastAutomation {

    /** Episodes published after [lastSeenMs]; nothing on the first check (no flood after subscribing). */
    fun newEpisodes(episodes: List<PodcastEpisode>, lastSeenMs: Long?, nowMs: Long = System.currentTimeMillis()): List<PodcastEpisode> {
        if (lastSeenMs == null || lastSeenMs <= 0L) return emptyList()
        // an announced premiere or live stream is news when it starts, not when it is announced
        return episodes.filter { it.pubDateMs > lastSeenMs && !it.isUpcoming(nowMs) }.sortedByDescending { it.pubDateMs }
    }

    fun newestPubDate(episodes: List<PodcastEpisode>, fallback: Long, nowMs: Long = System.currentTimeMillis()): Long =
        episodes.filterNot { it.isUpcoming(nowMs) }.maxOfOrNull { it.pubDateMs }?.takeIf { it > 0L } ?: fallback

    /** The [count] newest episodes that are not finished yet: these stay downloaded. */
    fun toKeepDownloaded(episodes: List<PodcastEpisode>, progress: Map<String, Long>, count: Int): List<PodcastEpisode> =
        episodes.sortedByDescending { it.pubDateMs }
            .filter { progress[it.audioUrl] != PodcastCodec.FINISHED }
            .take(count.coerceAtLeast(0))

    /** Every podcast has a notification of its own: one never replaces another's. */
    fun notificationId(feedUrl: String): Int = 6_000_000 + (feedUrl.hashCode() and 0xFFFFF)

    fun notificationTitle(podcastTitle: String, newCount: Int): String =
        if (newCount == 1) "Nowy odcinek: $podcastTitle" else "$podcastTitle: $newCount nowe odcinki"

    /** "12 nowych odcinków w 5 podcastach" (Polish plural forms). */
    fun digestTitle(episodes: Int, podcasts: Int): String {
        val eps = when {
            episodes == 1 -> "1 nowy odcinek"
            episodes % 10 in 2..4 && episodes % 100 !in 12..14 -> "$episodes nowe odcinki"
            else -> "$episodes nowych odcinków"
        }
        return if (podcasts == 1) "$eps w 1 podcaście" else "$eps w $podcasts podcastach"
    }

    fun notificationText(newEpisodes: List<PodcastEpisode>): String =
        newEpisodes.take(3).joinToString("\n") { it.title } +
            if (newEpisodes.size > 3) "\n…i ${newEpisodes.size - 3} więcej" else ""

    /**
     * Where an episode should start: skips the intro only from the very beginning, so resuming
     * in the middle (or replaying on purpose past the intro) is never moved.
     */
    fun startPositionMs(requestedMs: Long, skipIntroSec: Int, durationMs: Long = 0L): Long {
        val skip = skipIntroSec.coerceAtLeast(0) * 1000L
        if (skip <= 0L || requestedMs >= skip) return requestedMs.coerceAtLeast(0L)
        if (durationMs in 1..(skip * 2)) return requestedMs.coerceAtLeast(0L)
        return skip
    }

    /**
     * Playing has just run from [beforeMs] into the last [outroMs] of the episode. A jump there
     * (more than a few seconds at once) is the listener's choice, and short episodes are left alone.
     */
    fun entersOutro(beforeMs: Long, nowMs: Long, durationMs: Long, outroMs: Long): Boolean {
        if (outroMs <= 0L || durationMs < outroMs * 3) return false
        val from = durationMs - outroMs
        return beforeMs < from && nowMs >= from && nowMs - beforeMs in 0..6_000L
    }

    /**
     * Playing has just run from [beforeMs] past the start of a chapter: the one before it is over.
     * A jump there is the listener's choice and does not count.
     */
    fun endsChapter(chapterStartsMs: List<Long>, beforeMs: Long, nowMs: Long): Boolean =
        nowMs - beforeMs in 1..10_000L && chapterStartsMs.any { it > 0L && it in (beforeMs + 1)..nowMs }

    fun fileKey(audioUrl: String): String =
        MessageDigest.getInstance("SHA-1").digest(audioUrl.toByteArray()).joinToString("") { "%02x".format(it) }.take(24)

    fun extensionFor(audioUrl: String): String {
        val path = audioUrl.substringBefore('?').substringAfterLast('/')
        val ext = path.substringAfterLast('.', "").lowercase()
        return if (ext in setOf("mp3", "m4a", "aac", "ogg", "opus", "mp4", "wav", "flac")) ext else "mp3"
    }
}

/** Files on disk: the per-feed episode cache and auto-downloaded episodes. */
object PodcastStore {
    private const val CACHE_DIR = "podcast_feeds"
    private const val AUDIO_DIR = "podcast_audio"
    private const val MAX_DOWNLOAD_BYTES = 600L * 1024 * 1024

    private fun cacheFile(context: Context, feedUrl: String) =
        File(File(context.filesDir, CACHE_DIR), PodcastAutomation.fileKey(feedUrl) + ".json")

    fun saveFeed(context: Context, feed: PodcastFeed) {
        quietly {
            val f = cacheFile(context, feed.subscription.feedUrl)
            f.parentFile?.mkdirs()
            val tmp = File(f.parentFile, f.name + ".tmp")
            tmp.writeText(PodcastCodec.encodeEpisodes(feed))
            if (!tmp.renameTo(f)) { f.delete(); tmp.renameTo(f) }
        }
    }

    fun loadFeed(context: Context, feedUrl: String): PodcastFeed? = runCatching {
        val f = cacheFile(context, feedUrl)
        if (f.isFile) PodcastCodec.decodeEpisodes(f.readText()) else null
    }.getOrNull()

    /** The saved feed's change time (0 when none), so readers can skip unchanged files. */
    fun feedStamp(context: Context, feedUrl: String): Long = runCatching { cacheFile(context, feedUrl).lastModified() }.getOrDefault(0L)

    fun deleteFeed(context: Context, feedUrl: String) {
        quietly { cacheFile(context, feedUrl).delete() }
    }

    private fun audioDir(context: Context) = File(context.getExternalFilesDir(null) ?: context.filesDir, AUDIO_DIR)

    private fun audioFile(context: Context, audioUrl: String) =
        File(audioDir(context), PodcastAutomation.fileKey(audioUrl) + "." + PodcastAutomation.extensionFor(audioUrl))

    /** The downloaded copy of an episode, if complete. */
    fun downloadedFile(context: Context, audioUrl: String): File? =
        audioFile(context, audioUrl).takeIf { it.isFile && it.length() > 0L }

    fun deleteDownload(context: Context, audioUrl: String) {
        quietly { audioFile(context, audioUrl).delete() }
    }

    /** Everything downloaded so far, without files still being downloaded. */
    fun saved(context: Context): List<PodcastDownloads.Saved> = audioDir(context).listFiles().orEmpty()
        .filterNot { it.name.endsWith(".part") }
        .map { PodcastDownloads.Saved(it.name.substringBefore('.'), it.length(), it.lastModified()) }

    fun delete(context: Context, keys: Collection<String>) {
        if (keys.isEmpty()) return
        val gone = keys.toSet()
        audioDir(context).listFiles()?.forEach { if (it.name.substringBefore('.') in gone && !it.name.endsWith(".part")) it.delete() }
    }

    /**
     * Downloads one episode (follows redirects, size cap). Returns true when the file is ready.
     * [room] is asked how many bytes it may take, given its size (-1 when the server does not say).
     */
    fun download(context: Context, audioUrl: String, room: (Long) -> Long = { Long.MAX_VALUE }): Boolean {
        // YouTube channel episodes are never downloaded: they only play live through YouTube's player.
        if (!PodcastCodec.isHttpUrl(audioUrl)) return false
        if (downloadedFile(context, audioUrl) != null) return true
        val target = audioFile(context, audioUrl)
        target.parentFile?.mkdirs()
        val part = File(target.parentFile, target.name + ".part")
        var url = audioUrl
        repeat(6) {
            val conn = (URL(url).openConnection() as HttpURLConnection).apply {
                connectTimeout = 10_000
                readTimeout = 30_000
                instanceFollowRedirects = false
                setRequestProperty("User-Agent", AppHttp.USER_AGENT)
            }
            try {
                val code = conn.responseCode
                if (code in 300..399) {
                    val next = conn.getHeaderField("Location") ?: return false
                    url = URL(URL(url), next).toString()
                    if (!PodcastCodec.isHttpUrl(url)) return false
                    return@repeat
                }
                if (code != 200) return false
                val size = conn.contentLengthLong
                if (size > MAX_DOWNLOAD_BYTES) return false
                val allowed = room(size).coerceAtMost(MAX_DOWNLOAD_BYTES)
                if (allowed <= 0L || size > allowed) return false
                var total = 0L
                part.outputStream().use { out ->
                    conn.inputStream.use { input ->
                        val buf = ByteArray(64 * 1024)
                        while (true) {
                            val n = input.read(buf)
                            if (n < 0) break
                            total += n
                            if (total > allowed) { part.delete(); return false }
                            out.write(buf, 0, n)
                        }
                    }
                }
                return total > 0L && part.renameTo(target)
            } catch (e: IOException) {
                part.delete()
                return false
            } finally {
                conn.disconnect()
            }
        }
        return false
    }

    /** Removes downloads (and half-finished parts) whose url is not in [keepUrls]. */
    fun prune(context: Context, keepUrls: Collection<String>) {
        val keep = keepUrls.map { PodcastAutomation.fileKey(it) }.toSet()
        audioDir(context).listFiles()?.forEach { f ->
            if (f.name.endsWith(".part") || f.name.substringBefore('.') !in keep) f.delete()
        }
    }
}
