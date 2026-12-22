package pl.radiodrive.app.audio

import android.content.Context
import android.net.Uri
import android.os.Bundle
import androidx.annotation.OptIn
import androidx.core.net.toUri
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.util.UnstableApi
import androidx.media3.session.MediaConstants
import pl.radiodrive.app.data.ArtworkProvider
import pl.radiodrive.app.data.PodcastCodec
import pl.radiodrive.app.data.PodcastEpisode
import pl.radiodrive.app.data.PodcastFeed
import pl.radiodrive.app.data.PodcastStore
import pl.radiodrive.app.model.Audiobook
import pl.radiodrive.app.model.AudiobookChapter
import pl.radiodrive.app.model.OfflineTrack
import pl.radiodrive.app.model.RadioStation
import pl.radiodrive.app.util.TimeFormatters

/**
 * Builds the MediaItems the player, the media session and the Android Auto browse tree use for
 * stations, audiobooks, chapters, tracks and podcast episodes.
 */
@OptIn(UnstableApi::class)
class LibraryMediaItems(private val context: Context) {

    fun station(station: RadioStation): MediaItem =
        MediaItem.Builder()
            .setMediaId("radio:${station.id}")
            .setUri(station.streamUrl)
            .setMediaMetadata(
                MediaMetadata.Builder()
                    .setTitle(station.name)
                    .setSubtitle(station.subtitle)
                    .setArtworkUri(artworkUri(station.faviconUrl))
                    .setIsBrowsable(false)
                    .setIsPlayable(true)
                    .build()
            )
            .build()

    fun audiobook(book: Audiobook): MediaItem =
        MediaItem.Builder()
            .setMediaId("audiobook:${book.id}")
            .setMediaMetadata(
                MediaMetadata.Builder()
                    .setTitle(book.title)
                    .setSubtitle("${book.author} · ${(book.progressFraction * 100).toInt()}%")
                    .setArtworkUri(artworkUri(book.artworkPath))
                    .setIsBrowsable(false)
                    .setIsPlayable(true)
                    .build()
            )
            .build()

    /** Audiobook chapter item; chapters embedded in a single M4B/MP3 are clipped out of that file. */
    fun chapter(book: Audiobook, ch: AudiobookChapter): MediaItem {
        val builder = MediaItem.Builder()
            .setMediaId("book:${book.id}:${ch.chapterIndex}")
            .setUri(ch.fileUri.toUri())
            .setMediaMetadata(
                MediaMetadata.Builder()
                    .setTitle(ch.title)
                    .setArtist(book.author)
                    .setAlbumTitle(book.title)
                    .setArtworkUri(artworkUri(book.artworkPath))
                    .setIsPlayable(true)
                    .setIsBrowsable(false)
                    .build()
            )
        ch.clipRange?.let { (start, end) ->
            builder.setClippingConfiguration(
                MediaItem.ClippingConfiguration.Builder()
                    .setStartPositionMs(start)
                    .setEndPositionMs(end)
                    .build()
            )
        }
        return builder.build()
    }

    fun track(track: OfflineTrack): MediaItem =
        MediaItem.Builder()
            .setMediaId("offline:${track.uriString}")
            .setUri(playableUri(track))
            .setMediaMetadata(
                MediaMetadata.Builder()
                    .setTitle(track.title)
                    .setArtist(track.artist)
                    .setAlbumTitle(track.album.ifBlank { track.folderName })
                    .setArtworkUri(artworkUri(track.artworkPath))
                    .setIsBrowsable(false)
                    .setIsPlayable(true)
                    .build()
            )
            .build()

    fun node(id: String, title: String, gridChildren: Boolean = false, artwork: String? = null): MediaItem {
        val meta = MediaMetadata.Builder()
            .setTitle(title)
            .setArtworkUri(artworkUri(artwork))
            .setIsBrowsable(true)
            .setIsPlayable(false)
        if (gridChildren) {
            // Children of this node (e.g. albums) are shown as grid tiles in Android Auto
            meta.setExtras(Bundle().apply {
                putInt(MediaConstants.EXTRAS_KEY_CONTENT_STYLE_BROWSABLE, MediaConstants.EXTRAS_VALUE_CONTENT_STYLE_GRID_ITEM)
            })
        }
        return MediaItem.Builder().setMediaId(id).setMediaMetadata(meta.build()).build()
    }

    fun artworkUri(artwork: String?): Uri? =
        ArtworkProvider.uriFor(context, artwork)

    /** A podcast episode plays from its auto-downloaded copy when there is one. */
    fun playableUri(track: OfflineTrack): Uri {
        if (PodcastCodec.isPodcastTrack(track)) {
            PodcastStore.downloadedFile(context, track.uriString)?.let { return Uri.fromFile(it) }
        }
        return track.uriString.toUri()
    }

    /** An episode in the Android Auto podcast list; [stored] is its saved progress (or FINISHED). */
    fun podcastEpisode(feed: PodcastFeed, idx: Int, ep: PodcastEpisode, stored: Long?): MediaItem {
        val now = System.currentTimeMillis()
        val upcoming = ep.isUpcoming(now)
        val status = when {
            upcoming -> PodcastCodec.upcomingLabel(ep.scheduledMs, now)
            stored == PodcastCodec.FINISHED -> "Wysłuchany"
            stored != null && stored > 0L -> "Wznów od ${TimeFormatters.formatTimestamp(stored)}"
            PodcastStore.downloadedFile(context, ep.audioUrl) != null -> "Pobrany"
            else -> feed.subscription.title
        }
        return MediaItem.Builder()
            .setMediaId("podcastplay:$idx:${feed.subscription.feedUrl}")
            .setMediaMetadata(
                MediaMetadata.Builder()
                    .setTitle(ep.title)
                    .setSubtitle(status)
                    .setArtworkUri(artworkUri(ep.imageUrl.ifBlank { feed.subscription.imageUrl }))
                    .setIsBrowsable(false)
                    .setIsPlayable(!upcoming)
                    .build()
            )
            .build()
    }

    companion object {
        fun trackSubtitle(track: OfflineTrack?, fallbackQueue: String): String {
            if (track == null) return fallbackQueue
            return listOf(track.artist, track.album.ifBlank { track.folderName })
                .map { it.trim() }
                .filter { it.isNotEmpty() }
                .distinct()
                .joinToString(" · ")
        }
    }
}
