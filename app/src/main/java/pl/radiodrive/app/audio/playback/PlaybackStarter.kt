package pl.radiodrive.app.audio.playback

import android.app.NotificationChannel
import android.content.pm.ServiceInfo
import android.os.Build
import android.widget.Toast
import androidx.annotation.OptIn
import androidx.core.app.NotificationCompat
import androidx.core.app.ServiceCompat
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.session.DefaultMediaNotificationProvider
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import pl.radiodrive.app.R
import pl.radiodrive.app.audio.LibraryBrowser
import pl.radiodrive.app.audio.PlaybackEngineBridge
import pl.radiodrive.app.data.BookmarkExport
import pl.radiodrive.app.data.ListenNext
import pl.radiodrive.app.data.OfflineLibraryOrganizer
import pl.radiodrive.app.data.PodcastCodec
import pl.radiodrive.app.data.PodcastGroups
import pl.radiodrive.app.data.QueuedEpisode
import pl.radiodrive.app.model.PlaybackSource
import pl.radiodrive.app.util.quietly

/** Starts what was chosen outside the app: in Android Auto, by voice, or with "Słuchaj dalej". */
@OptIn(UnstableApi::class)
internal class PlaybackStarter(parts: PlaybackParts) : PlaybackPart(parts) {
    /** Starts playback of a browse-tree media id (radio:/audiobook:/offline:) on the main thread. */
    fun startPlaybackForMediaId(mediaId: String) {
        when {
            mediaId.startsWith("podcastplay:") -> {
                val body = mediaId.removePrefix("podcastplay:")
                val idx = body.substringBefore(':').toIntOrNull() ?: return
                val feed = library.podcastFeedFor(body.substringAfter(':')) ?: return
                val ep = feed.episodes.getOrNull(idx) ?: return
                if (ep.isUpcoming(System.currentTimeMillis())) return // announced, not started yet
                // the episodes around this one (a feed can hold up to 1000)
                val from = (idx - 20).coerceAtLeast(0)
                val tracks = feed.episodes.subList(from, (idx + 100).coerceAtMost(feed.episodes.size))
                    .map { PodcastCodec.toTrack(feed.subscription, it) }
                val start = saved.episodeStartMs(feed.subscription.feedUrl, ep)
                // the same as in the app: "Do posłuchania" follows when there is something on it
                val chosen = tracks[idx - from]
                val listFollows = saved.currentExtras.podcastContinueQueue && queue.listenQueueTracks().any { it.uriString != chosen.uriString }
                mainHandler.post {
                    if (listFollows) queue.playOfflineQueue(feed.subscription.title, listOf(chosen), 0, start)
                    else queue.playOfflineQueue(feed.subscription.title, tracks, idx - from, start)
                }
            }
            mediaId.startsWith("podgroupplay:") -> {
                val group = mediaId.removePrefix("podgroupplay:")
                val eps = library.newEpisodesOf(PodcastGroups.inGroup(saved.cachedPodcasts, group, saved.currentExtras))
                val first = eps.firstOrNull() ?: return
                val tracks = eps.map { PodcastCodec.toTrack(it.subscription, it.episode) }
                val start = saved.episodeStartMs(first.subscription.feedUrl, first.episode)
                mainHandler.post { queue.playOfflineQueue(group, tracks, 0, start) }
            }
            mediaId == LibraryBrowser.LISTEN_NEXT_ID -> {
                val next = library.listenNext()
                mainHandler.post { playEpisodes(next) }
            }
            mediaId.startsWith("epbookmark:") -> {
                val b = saved.cachedEpisodeBookmarks.firstOrNull { it.createdAtMs == mediaId.removePrefix("epbookmark:").toLongOrNull() } ?: return
                val feed = b.toFeed()
                val track = PodcastCodec.toTrack(feed.subscription, feed.episodes[0])
                mainHandler.post { queue.playOfflineQueue(b.podcast, listOf(track), 0, b.positionMs) }
            }
            mediaId.startsWith("podlistplay:") -> {
                val (list, items, idx) = library.resolveEpisodeListMediaId(mediaId) ?: return
                val item = items.getOrNull(idx) ?: return
                val tracks = items.map { PodcastCodec.toTrack(it.subscription, it.episode) }
                val start = saved.episodeStartMs(item.subscription.feedUrl, item.episode)
                mainHandler.post { queue.playOfflineQueue(list.queueTitle, tracks, idx, start) }
            }
            mediaId.startsWith("podqueue:") -> {
                val all = library.listenQueue()
                val idx = mediaId.removePrefix("podqueue:").toIntOrNull() ?: return
                val item = all.getOrNull(idx) ?: return
                val tracks = all.map { PodcastCodec.toTrack(it.subscription, it.episode) }
                val start = saved.episodeStartMs(item.subscription.feedUrl, item.episode)
                mainHandler.post { queue.playOfflineQueue("Do posłuchania", tracks, idx, start) }
            }
            mediaId.startsWith("playlistplay:") -> {
                val (playlist, tracks, idx) = library.resolvePlaylistMediaId(mediaId) ?: return
                mainHandler.post { queue.playOfflineQueue(playlist.name, tracks, idx) }
            }
            mediaId.startsWith("radio:") -> {
                val stId = mediaId.removePrefix("radio:")
                radio.stations.firstOrNull { it.id == stId }?.let { st ->
                    mainHandler.post { transport.playStation(st) }
                }
            }
            mediaId.startsWith("bookmark:") -> {
                val (bookId, ch, pos) = BookmarkExport.parseMediaId(mediaId) ?: return
                PlaybackEngineBridge.cachedAudiobooks.value.firstOrNull { it.id == bookId }?.let { book ->
                    mainHandler.post { books.playAudiobook(book, ch, pos, applyAutoRewind = false) }
                }
            }
            mediaId.startsWith("audiobook:") -> {
                val bookId = mediaId.removePrefix("audiobook:")
                PlaybackEngineBridge.cachedAudiobooks.value.firstOrNull { it.id == bookId }?.let { book ->
                    mainHandler.post { books.playAudiobook(book) }
                }
            }
            mediaId.startsWith("offline:") -> {
                val uriStr = mediaId.removePrefix("offline:")
                val folders = PlaybackEngineBridge.cachedFolders.value
                val allTracks = OfflineLibraryOrganizer.allTracks(folders)
                val target = allTracks.firstOrNull { it.uriString == uriStr } ?: return
                // Queue the track's own folder (album context) instead of the whole library
                val folderTracks = folders.firstOrNull { it.uriString == target.folderUriString }?.tracks.orEmpty()
                val all = folderTracks.ifEmpty { allTracks }
                val idx = all.indexOfFirst { it.uriString == uriStr }.coerceAtLeast(0)
                val title = target.album.ifBlank { target.folderName.ifBlank { "Biblioteka" } }
                mainHandler.post { queue.playOfflineQueue(title, all, idx) }
            }
        }
    }

    fun playFromSearch(query: String) {
        val best = library.searchLibraryItems(query).firstOrNull { it.mediaMetadata.isPlayable == true }
        if (best == null) {
            transport.resumeIfSilent()
            return
        }
        startPlaybackForMediaId(best.mediaId)
    }

    /** The queue "Słuchaj dalej", from where its first episode was left. False when it is empty. */
    fun playEpisodes(items: List<QueuedEpisode>): Boolean {
        val first = items.firstOrNull() ?: return false
        val tracks = items.map { PodcastCodec.toTrack(it.subscription, it.episode) }
        queue.playOfflineQueue(ListenNext.TITLE, tracks, 0, saved.episodeStartMs(first.subscription.feedUrl, first.episode))
        return true
    }

    fun toggleListenNext() = listenNext(pauseIfPlaying = true)

    fun playListenNext() = listenNext(pauseIfPlaying = false)

    /** [onEmpty]: there was nothing to play. */
    fun listenNext(pauseIfPlaying: Boolean, onEmpty: () -> Unit = {}) {
        val snap = PlaybackEngineBridge.snapshot.value
        val episodeLoaded = snap.activeSource == PlaybackSource.OFFLINE && localPlayer.mediaItemCount > 0 &&
            localPlayer.playbackState != Player.STATE_ENDED &&
            PodcastCodec.isEpisode(queue.currentOfflineQueue.getOrNull(localPlayer.currentMediaItemIndex))
        if (episodeLoaded) {
            if (pauseIfPlaying || !localPlayer.playWhenReady) transport.togglePlayPause()
            return
        }
        serviceScope.launch {
            saved.loadPodcastState()
            if (!playEpisodes(withContext(Dispatchers.IO) { library.listenNext() })) {
                Toast.makeText(service, R.string.listen_next_empty, Toast.LENGTH_LONG).show()
                onEmpty()
            }
        }
    }

    /**
     * The widget's "Słuchaj dalej" with the app closed: Android wants a notification within seconds
     * of such a start. It has the id of the player's own one, which takes its place.
     */
    fun startListenNextForeground() {
        quietly {
            val channelId = DefaultMediaNotificationProvider.DEFAULT_CHANNEL_ID
            service.getSystemService(android.app.NotificationManager::class.java)?.createNotificationChannel(
                NotificationChannel(
                    channelId,
                    service.getString(DefaultMediaNotificationProvider.DEFAULT_CHANNEL_NAME_RESOURCE_ID),
                    android.app.NotificationManager.IMPORTANCE_LOW
                )
            )
            ServiceCompat.startForeground(
                service,
                DefaultMediaNotificationProvider.DEFAULT_NOTIFICATION_ID,
                NotificationCompat.Builder(service, channelId)
                    .setSmallIcon(R.drawable.ic_widget_play)
                    .setContentTitle(service.getString(R.string.listen_next_title))
                    .setContentText(service.getString(R.string.listen_next_starting))
                    .setSilent(true)
                    .build(),
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PLAYBACK else 0
            )
        }
    }
}
