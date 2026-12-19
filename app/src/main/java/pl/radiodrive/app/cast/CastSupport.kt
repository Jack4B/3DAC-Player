package pl.radiodrive.app.cast

import android.content.Context
import androidx.core.net.toUri
import androidx.mediarouter.media.MediaRouteSelector
import androidx.mediarouter.media.MediaRouter
import com.google.android.gms.cast.CastMediaControlIntent
import com.google.android.gms.cast.MediaInfo
import com.google.android.gms.cast.MediaLoadRequestData
import com.google.android.gms.cast.MediaMetadata
import com.google.android.gms.cast.framework.CastContext
import com.google.android.gms.cast.framework.CastOptions
import com.google.android.gms.cast.framework.CastSession
import com.google.android.gms.cast.framework.OptionsProvider
import com.google.android.gms.cast.framework.SessionManagerListener
import com.google.android.gms.common.images.WebImage
import pl.radiodrive.app.util.quietly

/** Google Cast with the Default Media Receiver: no own receiver app is needed for audio. */
class CastOptionsProvider : OptionsProvider {
    override fun getCastOptions(context: Context): CastOptions = CastOptions.Builder()
        .setReceiverApplicationId(CastMediaControlIntent.DEFAULT_MEDIA_RECEIVER_APPLICATION_ID)
        .setStopReceiverApplicationWhenEndingSession(true)
        .build()

    override fun getAdditionalSessionProviders(context: Context) = null
}

/**
 * Chromecast side of remote playback. All calls on the main thread (Cast SDK rule). Devices
 * without Google Play services simply never list a Chromecast.
 */
internal class CastBridge(private val context: Context, private val listener: Listener) {
    interface Listener {
        fun onCastRoutes(routes: List<MediaRouter.RouteInfo>)
        fun onCastSessionStarted(session: CastSession)
        fun onCastSessionEnded(error: String?)
    }

    private val castContext: CastContext? = runCatching { CastContext.getSharedInstance(context) }.getOrNull()
    private val router: MediaRouter? = if (castContext != null) runCatching { MediaRouter.getInstance(context) }.getOrNull() else null
    private val selector: MediaRouteSelector = MediaRouteSelector.Builder()
        .addControlCategory(CastMediaControlIntent.categoryForCast(CastMediaControlIntent.DEFAULT_MEDIA_RECEIVER_APPLICATION_ID))
        .build()

    val available: Boolean get() = castContext != null && router != null

    private val routerCallback = object : MediaRouter.Callback() {
        override fun onRouteAdded(router: MediaRouter, route: MediaRouter.RouteInfo) = publish()
        override fun onRouteRemoved(router: MediaRouter, route: MediaRouter.RouteInfo) = publish()
        override fun onRouteChanged(router: MediaRouter, route: MediaRouter.RouteInfo) = publish()
    }

    private val sessionListener = object : SessionManagerListener<CastSession> {
        override fun onSessionStarted(session: CastSession, sessionId: String) = listener.onCastSessionStarted(session)
        override fun onSessionResumed(session: CastSession, wasSuspended: Boolean) = listener.onCastSessionStarted(session)
        override fun onSessionStartFailed(session: CastSession, error: Int) = listener.onCastSessionEnded("Nie udało się połączyć z Chromecastem (kod $error).")
        override fun onSessionEnded(session: CastSession, error: Int) = listener.onCastSessionEnded(null)
        override fun onSessionResumeFailed(session: CastSession, error: Int) = listener.onCastSessionEnded(null)
        override fun onSessionSuspended(session: CastSession, reason: Int) = Unit
        override fun onSessionStarting(session: CastSession) = Unit
        override fun onSessionEnding(session: CastSession) = Unit
        override fun onSessionResuming(session: CastSession, sessionId: String) = Unit
    }

    private fun publish() {
        val r = router ?: return
        listener.onCastRoutes(r.routes.filter { !it.isDefault && it.isEnabled && it.matchesSelector(selector) })
    }

    fun startDiscovery() {
        val r = router ?: return
        r.addCallback(selector, routerCallback, MediaRouter.CALLBACK_FLAG_REQUEST_DISCOVERY)
        castContext?.sessionManager?.addSessionManagerListener(sessionListener, CastSession::class.java)
        publish()
    }

    fun stopDiscovery() {
        router?.removeCallback(routerCallback)
    }

    fun connect(routeId: String) {
        val r = router ?: return
        r.routes.firstOrNull { it.id == routeId }?.let { r.selectRoute(it) }
    }

    fun currentSession(): CastSession? = castContext?.sessionManager?.currentCastSession

    fun disconnect() {
        quietly { castContext?.sessionManager?.endCurrentSession(true) }
        router?.let { r -> quietly { r.selectRoute(r.defaultRoute) } }
    }

    fun load(session: CastSession, media: RemoteMedia, url: String) {
        val meta = MediaMetadata(MediaMetadata.MEDIA_TYPE_MUSIC_TRACK).apply {
            putString(MediaMetadata.KEY_TITLE, media.title)
            if (media.subtitle.isNotBlank()) putString(MediaMetadata.KEY_ARTIST, media.subtitle)
            if (media.artworkUrl.isNotBlank()) addImage(WebImage(media.artworkUrl.toUri()))
        }
        val info = MediaInfo.Builder(url)
            .setContentType(media.mimeType)
            .setStreamType(if (media.isLive) MediaInfo.STREAM_TYPE_LIVE else MediaInfo.STREAM_TYPE_BUFFERED)
            .setMetadata(meta)
            .build()
        session.remoteMediaClient?.load(
            MediaLoadRequestData.Builder()
                .setMediaInfo(info)
                .setAutoplay(true)
                .setCurrentTime(if (media.isLive) 0L else media.startPositionMs)
                .build()
        )
    }
}
