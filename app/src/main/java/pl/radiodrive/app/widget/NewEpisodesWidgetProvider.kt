package pl.radiodrive.app.widget

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.view.View
import android.widget.RemoteViews
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import pl.radiodrive.app.LaunchActions
import pl.radiodrive.app.MainActivity
import pl.radiodrive.app.R
import pl.radiodrive.app.RadioDriveApp
import pl.radiodrive.app.audio.RadioMediaService
import pl.radiodrive.app.data.FeedEpisode
import pl.radiodrive.app.data.PodcastFeed
import pl.radiodrive.app.data.PodcastInbox
import pl.radiodrive.app.data.PodcastStore
import pl.radiodrive.app.util.quietly

/**
 * "Nowe odcinki" home-screen widget: the three newest episodes of the inbox with their covers.
 * Tapping one opens the app and plays it (a widget may start an activity, not a media service);
 * the header opens the inbox. "Słuchaj dalej" starts, pauses and resumes the podcasts without the
 * app: a tap on a widget is one of the few moments Android lets a closed player start. It reads the same saved feeds and settings as the Podcasts tab.
 */
class NewEpisodesWidgetProvider : AppWidgetProvider() {

    override fun onUpdate(context: Context, appWidgetManager: AppWidgetManager, appWidgetIds: IntArray) {
        val app = context.applicationContext as? RadioDriveApp ?: return
        val pending = goAsync()
        app.applicationScope.launch {
            try {
                refreshNow(app)
            } finally {
                pending.finish()
            }
        }
    }

    data class Row(val feedUrl: String, val audioUrl: String, val title: String, val subtitle: String, val artwork: String)

    companion object {
        const val ROWS = 3
        private val ROW_IDS = intArrayOf(R.id.new_ep_row1, R.id.new_ep_row2, R.id.new_ep_row3)
        private val ART_IDS = intArrayOf(R.id.new_ep_art1, R.id.new_ep_art2, R.id.new_ep_art3)
        private val TITLE_IDS = intArrayOf(R.id.new_ep_title1, R.id.new_ep_title2, R.id.new_ep_title3)
        private val SUB_IDS = intArrayOf(R.id.new_ep_sub1, R.id.new_ep_sub2, R.id.new_ep_sub3)

        private val lock = Mutex()
        /** Saved feeds by URL with the file's change time, so a refresh does not re-read unchanged ones. */
        private val feedCache = HashMap<String, Pair<Long, PodcastFeed?>>()
        private val artCache = LinkedHashMap<String, Bitmap?>()

        /** Re-reads the inbox and redraws, when such a widget is placed. Safe from any thread. */
        fun refresh(context: Context) {
            val app = context.applicationContext as? RadioDriveApp ?: return
            if (idsOf(app) == null) return
            app.applicationScope.launch { quietly { refreshNow(app) } }
        }

        private fun idsOf(context: Context): IntArray? {
            val manager = AppWidgetManager.getInstance(context) ?: return null
            return runCatching { manager.getAppWidgetIds(ComponentName(context, NewEpisodesWidgetProvider::class.java)) }
                .getOrNull()?.takeIf { it.isNotEmpty() }
        }

        private suspend fun refreshNow(app: RadioDriveApp) = lock.withLock {
            val ids = idsOf(app) ?: return@withLock
            val prefs = app.preferencesRepository
            val subs = prefs.podcastsFlow.first()
            val extras = prefs.extrasFlow.first()
            val progress = prefs.podcastProgressFlow.first()
            val feeds = subs.mapNotNull { sub -> cachedFeed(app, sub.feedUrl)?.let { sub.feedUrl to it } }.toMap()
            feedCache.keys.retainAll(subs.map { it.feedUrl }.toSet())
            val now = System.currentTimeMillis()
            val inbox = PodcastInbox.episodes(subs, feeds, extras, progress, now)
            render(app, ids, rowsFor(inbox, now), inbox.size)
        }

        private fun cachedFeed(context: Context, feedUrl: String): PodcastFeed? {
            val stamp = PodcastStore.feedStamp(context, feedUrl)
            feedCache[feedUrl]?.let { (s, feed) -> if (s == stamp) return feed }
            val feed = PodcastStore.loadFeed(context, feedUrl)
            feedCache[feedUrl] = stamp to feed
            return feed
        }

        /** The three newest inbox rows; pure, so it is unit-tested. */
        fun rowsFor(inbox: List<FeedEpisode>, nowMs: Long): List<Row> = inbox.take(ROWS).map { fe ->
            Row(
                feedUrl = fe.subscription.feedUrl,
                audioUrl = fe.episode.audioUrl,
                title = fe.episode.title.ifBlank { fe.subscription.title },
                subtitle = subtitle(fe.subscription.title, fe.episode.pubDateMs, fe.episode.durationMs, nowMs),
                artwork = fe.episode.imageUrl.ifBlank { fe.subscription.imageUrl }
            )
        }

        /** "Kanał Zero · 3 godz. temu · 1 h 25 min" */
        fun subtitle(podcast: String, pubDateMs: Long, durationMs: Long, nowMs: Long): String {
            val parts = mutableListOf(podcast)
            if (pubDateMs > 0L) parts += age(nowMs - pubDateMs)
            if (durationMs >= 60_000L) {
                val min = durationMs / 60_000L
                parts += if (min >= 60) "${min / 60} h ${min % 60} min" else "$min min"
            }
            return parts.filter { it.isNotBlank() }.joinToString(" · ")
        }

        private fun age(ms: Long): String {
            val min = (ms / 60_000L).coerceAtLeast(0L)
            return when {
                min < 60 -> "$min min temu"
                min < 24 * 60 -> "${min / 60} godz. temu"
                min < 2 * 24 * 60 -> "wczoraj"
                else -> "${min / (24 * 60)} dni temu"
            }
        }

        private fun artwork(context: Context, path: String): Bitmap? {
            if (path.isBlank()) return null
            if (artCache.containsKey(path)) return artCache[path]
            val bmp = WidgetArtwork.decode(context, path)
            artCache[path] = bmp
            while (artCache.size > 12) artCache.remove(artCache.keys.first())
            return bmp
        }

        private fun render(context: Context, ids: IntArray, rows: List<Row>, total: Int) {
            val manager = AppWidgetManager.getInstance(context) ?: return
            val views = RemoteViews(context.packageName, R.layout.widget_new_episodes)
            views.setTextViewText(R.id.new_ep_count, if (total > 0) total.toString() else "")
            views.setViewVisibility(R.id.new_ep_empty, if (rows.isEmpty()) View.VISIBLE else View.GONE)
            views.setOnClickPendingIntent(R.id.new_ep_header, launch(context, LaunchActions.OPEN_NEW_EPISODES, 100, null))
            views.setOnClickPendingIntent(R.id.new_ep_empty, launch(context, LaunchActions.OPEN_NEW_EPISODES, 100, null))
            views.setOnClickPendingIntent(R.id.new_ep_listen_next, listenNext(context))
            for (i in 0 until ROWS) {
                val row = rows.getOrNull(i)
                if (row == null) {
                    // Keep the space so the rows do not stretch; an empty widget shows the text instead.
                    views.setViewVisibility(ROW_IDS[i], if (rows.isEmpty()) View.GONE else View.INVISIBLE)
                    continue
                }
                views.setViewVisibility(ROW_IDS[i], View.VISIBLE)
                views.setTextViewText(TITLE_IDS[i], row.title)
                views.setTextViewText(SUB_IDS[i], row.subtitle)
                val art = artwork(context, row.artwork)
                if (art != null) views.setImageViewBitmap(ART_IDS[i], art) else views.setImageViewResource(ART_IDS[i], R.mipmap.ic_launcher)
                views.setContentDescription(ROW_IDS[i], "${context.getString(R.string.widget_play)}: ${row.title}")
                views.setOnClickPendingIntent(ROW_IDS[i], launch(context, LaunchActions.PLAY_NEW_EPISODE, 101 + i, row))
            }
            quietly { manager.updateAppWidget(ids, views) }
        }

        private fun listenNext(context: Context): PendingIntent = PendingIntent.getForegroundService(
            context,
            110,
            Intent(context, RadioMediaService::class.java).setAction(RadioMediaService.ACTION_LISTEN_NEXT),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        private fun launch(context: Context, action: String, requestCode: Int, row: Row?): PendingIntent {
            val intent = Intent(context, MainActivity::class.java)
                .setAction(action)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP)
            if (row != null) {
                intent.putExtra(LaunchActions.EXTRA_FEED_URL, row.feedUrl).putExtra(LaunchActions.EXTRA_AUDIO_URL, row.audioUrl)
            }
            return PendingIntent.getActivity(context, requestCode, intent, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
        }
    }
}
