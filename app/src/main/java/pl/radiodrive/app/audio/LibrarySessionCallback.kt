package pl.radiodrive.app.audio

import android.os.Bundle
import android.os.Handler
import androidx.annotation.OptIn
import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.session.CommandButton
import androidx.media3.session.LibraryResult
import androidx.media3.session.MediaConstants
import androidx.media3.session.MediaLibraryService.LibraryParams
import androidx.media3.session.MediaLibraryService.MediaLibrarySession
import androidx.media3.session.MediaSession
import androidx.media3.session.SessionCommand
import androidx.media3.session.SessionError
import androidx.media3.session.SessionResult
import com.google.common.collect.ImmutableList
import com.google.common.util.concurrent.Futures
import com.google.common.util.concurrent.ListenableFuture
import kotlinx.coroutines.flow.first

/** What Android Auto, the car, a headset and the assistant ask the session for. */
@OptIn(UnstableApi::class)
internal class LibrarySessionCallback(private val host: Host) : MediaLibrarySession.Callback {
    interface Host {
        val library: LibraryBrowser
        val buttons: List<CommandButton>
        val handler: Handler
        fun pressButton(action: String)
        fun resumePlayback()
        fun resumeIfSilent()
        fun play(mediaId: String)
    }

    override fun onConnect(
        session: MediaSession,
        controller: MediaSession.ControllerInfo
    ): MediaSession.ConnectionResult =
        MediaSession.ConnectionResult.AcceptedResultBuilder()
            .setAvailablePlayerCommands(MediaSession.ConnectionResult.DEFAULT_PLAYER_COMMANDS)
            .setAvailableSessionCommands(
                SessionButtons.withCustomCommands(MediaSession.ConnectionResult.DEFAULT_SESSION_AND_LIBRARY_COMMANDS)
            )
            .setMediaButtonPreferences(host.buttons)
            .build()

    override fun onCustomCommand(
        session: MediaSession,
        controller: MediaSession.ControllerInfo,
        customCommand: SessionCommand,
        args: Bundle
    ): ListenableFuture<SessionResult> {
        if (customCommand.customAction !in SessionButtons.ALL_ACTIONS) {
            return Futures.immediateFuture(SessionResult(SessionError.ERROR_NOT_SUPPORTED))
        }
        host.pressButton(customCommand.customAction)
        return Futures.immediateFuture(SessionResult(SessionResult.RESULT_SUCCESS))
    }

    override fun onGetLibraryRoot(
        session: MediaLibrarySession,
        browser: MediaSession.ControllerInfo,
        params: LibraryParams?
    ): ListenableFuture<LibraryResult<MediaItem>> {
        // Root hints for Android Auto / Automotive: lists for categories, grid tiles for albums,
        // plus "search supported" so the car shows the search button and accepts voice queries.
        val rootExtras = Bundle().apply {
            putBoolean(EXTRA_SEARCH_SUPPORTED, true)
            putInt(MediaConstants.EXTRAS_KEY_CONTENT_STYLE_BROWSABLE, MediaConstants.EXTRAS_VALUE_CONTENT_STYLE_LIST_ITEM)
            putInt(MediaConstants.EXTRAS_KEY_CONTENT_STYLE_PLAYABLE, MediaConstants.EXTRAS_VALUE_CONTENT_STYLE_LIST_ITEM)
        }
        val rootParams = LibraryParams.Builder()
            .setExtras(rootExtras)
            .setOffline(params?.isOffline ?: false)
            .setRecent(params?.isRecent ?: false)
            .build()
        return Futures.immediateFuture(LibraryResult.ofItem(host.library.root(), rootParams))
    }

    override fun onSearch(
        session: MediaLibrarySession,
        browser: MediaSession.ControllerInfo,
        query: String,
        params: LibraryParams?
    ): ListenableFuture<LibraryResult<Void>> {
        val count = host.library.searchLibraryItems(query).size
        session.notifySearchResultChanged(browser, query, count, params)
        return Futures.immediateFuture(LibraryResult.ofVoid())
    }

    override fun onGetSearchResult(
        session: MediaLibrarySession,
        browser: MediaSession.ControllerInfo,
        query: String,
        page: Int,
        pageSize: Int,
        params: LibraryParams?
    ): ListenableFuture<LibraryResult<ImmutableList<MediaItem>>> {
        val all = host.library.searchLibraryItems(query)
        val size = pageSize.takeIf { it > 0 } ?: all.size.coerceAtLeast(1)
        val paged = all.drop((page.coerceAtLeast(0)) * size).take(size)
        return Futures.immediateFuture(LibraryResult.ofItemList(ImmutableList.copyOf(paged), params))
    }

    override fun onGetChildren(
        session: MediaLibrarySession,
        browser: MediaSession.ControllerInfo,
        parentId: String,
        page: Int,
        pageSize: Int,
        params: LibraryParams?
    ): ListenableFuture<LibraryResult<ImmutableList<MediaItem>>> {
        return Futures.immediateFuture(LibraryResult.ofItemList(ImmutableList.copyOf(host.library.children(parentId)), params))
    }

    override fun onPlaybackResumption(
        mediaSession: MediaSession,
        controller: MediaSession.ControllerInfo,
        isForPlayback: Boolean
    ): ListenableFuture<MediaSession.MediaItemsWithStartPosition> {
        // "Play" pressed on a car head unit / headset / system media controls while nothing is
        // loaded (e.g. after the app was killed). Our own engine restores the full session
        // (queue, audiobook state, DSP, the right player). We deliberately do not hand items to
        // Media3: it would set them on whichever player the session currently wraps and race
        // with that restore. Media3 then only calls play() on the still-empty player (no-op).
        // A metadata-only request (isForPlayback = false, e.g. System UI preparing its card) must not start audio.
        if (isForPlayback) host.handler.post { host.resumePlayback() }
        return Futures.immediateFailedFuture(
            UnsupportedOperationException("Playback resumption is handled by RadioMediaService")
        )
    }

    override fun onAddMediaItems(
        mediaSession: MediaSession,
        controller: MediaSession.ControllerInfo,
        mediaItems: MutableList<MediaItem>
    ): ListenableFuture<MutableList<MediaItem>> {
        val first = mediaItems.firstOrNull()
        val voiceQuery = first?.requestMetadata?.searchQuery
        if (first != null && first.mediaId.isBlank() && voiceQuery != null) {
            // "Hey Google, zagraj <X> w 3DAC Player": play the best match, or resume on an empty query
            val best = host.library.searchLibraryItems(voiceQuery).firstOrNull { it.mediaMetadata.isPlayable == true }
            if (best == null) {
                host.handler.post { host.resumeIfSilent() }
                return Futures.immediateFuture(mutableListOf())
            }
            return onAddMediaItems(mediaSession, controller, mutableListOf(best))
        }
        if (first != null) host.play(first.mediaId)
        // Media3 strips MediaItem.localConfiguration from items sent by controllers (Android Auto,
        // Bluetooth/Assistant). Returning them unresolved hands URI-less items to ExoPlayer, which
        // throws. Playback itself is driven by the posted commands above, so here we only return
        // items that carry a playable URI and drop anything we cannot resolve.
        val resolved = mediaItems.mapNotNull { host.library.resolvePlayableMediaItem(it) }
        return Futures.immediateFuture(resolved.toMutableList())
    }

    private companion object {
        /** Legacy MediaBrowserCompat root hint read by Android Auto to show the search button. */
        const val EXTRA_SEARCH_SUPPORTED = "android.media.browse.SEARCH_SUPPORTED"
    }
}
