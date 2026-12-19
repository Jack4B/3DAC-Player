package pl.radiodrive.app.cast

import android.content.Context
import androidx.core.net.toUri
import android.net.wifi.WifiManager
import android.os.Handler
import android.os.Looper
import androidx.mediarouter.media.MediaRouter
import com.google.android.gms.cast.framework.CastSession
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import pl.radiodrive.app.audio.PlaybackEngineBridge
import pl.radiodrive.app.util.quietly

enum class RemoteKind { CAST, DLNA }

data class RemoteDevice(val id: String, val name: String, val kind: RemoteKind)

data class RemotePlaybackState(
    val scanning: Boolean = false,
    val devices: List<RemoteDevice> = emptyList(),
    val castAvailable: Boolean = false,
    val connected: RemoteDevice? = null,
    val connecting: Boolean = false,
    val media: RemoteMedia? = null,
    val playing: Boolean = false,
    val volume: Int? = null,
    val message: String? = null
)

/**
 * "Odtwarzaj na urządzeniu": hands the item playing now to a Chromecast or a DLNA renderer.
 * The phone pauses and becomes the remote; files from the library are served over Wi‑Fi.
 */
class RemotePlayback(context: Context, private val scope: CoroutineScope) : CastBridge.Listener {
    private val appContext = context.applicationContext
    private val main = Handler(Looper.getMainLooper())
    private val server by lazy { MediaShareServer(appContext) }
    private var cast: CastBridge? = null
    private var dlna = emptyMap<String, DlnaRenderer>()
    private var castRoutes = emptyList<MediaRouter.RouteInfo>()
    private var scanJob: Job? = null
    private var pendingCast: Pair<RemoteMedia, String>? = null

    private val _state = MutableStateFlow(RemotePlaybackState())
    val state: StateFlow<RemotePlaybackState> = _state.asStateFlow()

    private fun castBridge(): CastBridge? {
        if (cast == null) cast = runCatching { CastBridge(appContext, this) }.getOrNull()
        return cast
    }

    /** Starts looking for devices (sheet opened). */
    fun startDiscovery() {
        main.post {
            val c = castBridge()
            _state.update { it.copy(castAvailable = c?.available == true) }
            c?.startDiscovery()
        }
        scanDlna()
    }

    fun stopDiscovery() {
        main.post { cast?.stopDiscovery() }
        scanJob?.cancel()
        _state.update { it.copy(scanning = false) }
    }

    fun scanDlna() {
        scanJob?.cancel()
        _state.update { it.copy(scanning = true, message = null) }
        scanJob = scope.launch {
            val found = withContext(Dispatchers.IO) {
                val wifi = appContext.getSystemService(WifiManager::class.java)
                val lock = runCatching { wifi?.createMulticastLock("3dac-dlna")?.apply { setReferenceCounted(false); acquire() } }.getOrNull()
                try {
                    runCatching { Dlna.discover() }.getOrDefault(emptyList())
                } finally {
                    quietly { lock?.release() }
                }
            }
            dlna = found.associateBy { it.id }
            publishDevices()
            _state.update { it.copy(scanning = false) }
        }
    }

    private fun publishDevices() {
        val list = castRoutes.map { RemoteDevice(it.id, it.name, RemoteKind.CAST) } +
            dlna.values.sortedBy { it.name }.map { RemoteDevice(it.id, it.name, RemoteKind.DLNA) }
        _state.update { it.copy(devices = list) }
    }

    override fun onCastRoutes(routes: List<MediaRouter.RouteInfo>) {
        castRoutes = routes
        publishDevices()
    }

    override fun onCastSessionStarted(session: CastSession) {
        val pending = pendingCast ?: return
        pendingCast = null
        cast?.load(session, pending.first, pending.second)
        _state.update { it.copy(connecting = false, playing = true) }
    }

    override fun onCastSessionEnded(error: String?) {
        if (_state.value.connected?.kind == RemoteKind.CAST) {
            server.stop()
            _state.update { it.copy(connected = null, connecting = false, playing = false, media = null, message = error) }
        } else if (error != null) {
            _state.update { it.copy(connecting = false, message = error) }
        }
    }

    /** Sends what plays now to [device]. */
    fun playOn(device: RemoteDevice) {
        val media = RemoteMedia.fromSnapshot(PlaybackEngineBridge.snapshot.value)
        if (media == null) {
            _state.update { it.copy(message = "Najpierw włącz coś na telefonie: stację, utwór, odcinek lub audiobook.") }
            return
        }
        val url = if (media.isLocal) {
            server.share(media.uri.toUri(), media.mimeType) ?: run {
                _state.update { it.copy(message = "Pliki z telefonu można wysłać tylko przez Wi‑Fi: połącz się z tą samą siecią co urządzenie.") }
                return
            }
        } else media.uri
        // The phone becomes the remote.
        if (PlaybackEngineBridge.snapshot.value.isPlaying) PlaybackEngineBridge.commandReceiver?.togglePlayPause()
        _state.update { it.copy(connected = device, connecting = true, media = media, message = null, volume = null) }
        when (device.kind) {
            RemoteKind.CAST -> main.post {
                val c = cast ?: return@post
                val session = c.currentSession()
                if (session != null && session.castDevice?.deviceId != null && session.isConnected) {
                    c.load(session, media, url)
                    _state.update { it.copy(connecting = false, playing = true) }
                } else {
                    pendingCast = media to url
                    c.connect(device.id)
                }
            }
            RemoteKind.DLNA -> {
                val r = dlna[device.id] ?: return
                scope.launch(Dispatchers.IO) {
                    val result = runCatching { Dlna.play(r, media, url) }
                    val vol = runCatching { Dlna.volume(r) }.getOrNull()
                    _state.update {
                        if (result.isSuccess) it.copy(connecting = false, playing = true, volume = vol)
                        else it.copy(connecting = false, connected = null, media = null, message = "${r.name} nie przyjął nagrania: ${result.exceptionOrNull()?.message}")
                    }
                }
            }
        }
    }

    fun togglePlay() {
        val st = _state.value
        val device = st.connected ?: return
        val play = !st.playing
        when (device.kind) {
            RemoteKind.CAST -> main.post {
                cast?.currentSession()?.remoteMediaClient?.let { if (play) it.play() else it.pause() }
            }
            RemoteKind.DLNA -> dlna[device.id]?.let { r ->
                scope.launch(Dispatchers.IO) { quietly { if (play) Dlna.resume(r) else Dlna.pause(r) } }
            }
        }
        _state.update { it.copy(playing = play) }
    }

    fun changeVolume(delta: Int) {
        val device = _state.value.connected ?: return
        when (device.kind) {
            RemoteKind.CAST -> main.post {
                val s = cast?.currentSession() ?: return@post
                val v = (s.volume + delta / 100.0).coerceIn(0.0, 1.0)
                quietly { s.volume = v }
                _state.update { it.copy(volume = (v * 100).toInt()) }
            }
            RemoteKind.DLNA -> dlna[device.id]?.let { r ->
                scope.launch(Dispatchers.IO) {
                    val now = _state.value.volume ?: runCatching { Dlna.volume(r) }.getOrNull() ?: 30
                    val v = (now + delta).coerceIn(0, 100)
                    if (runCatching { Dlna.setVolume(r, v) }.isSuccess) _state.update { it.copy(volume = v) }
                }
            }
        }
    }

    /** Stops on the device; [resumeHere] continues on the phone. */
    fun stop(resumeHere: Boolean) {
        val device = _state.value.connected
        when (device?.kind) {
            RemoteKind.CAST -> main.post { cast?.disconnect() }
            RemoteKind.DLNA -> dlna[device.id]?.let { r -> scope.launch(Dispatchers.IO) { quietly { Dlna.stop(r) } } }
            null -> Unit
        }
        pendingCast = null
        server.stop()
        _state.update { it.copy(connected = null, connecting = false, playing = false, media = null) }
        if (resumeHere && !PlaybackEngineBridge.snapshot.value.isPlaying) PlaybackEngineBridge.commandReceiver?.togglePlayPause()
    }

    fun clearMessage() = _state.update { it.copy(message = null) }
}
