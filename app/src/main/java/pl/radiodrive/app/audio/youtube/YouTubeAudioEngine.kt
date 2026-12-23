package pl.radiodrive.app.audio.youtube

import android.annotation.SuppressLint
import android.content.Context
import android.net.Uri
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.util.Base64
import android.view.View
import android.webkit.CookieManager
import android.webkit.RenderProcessGoneDetail
import android.webkit.WebChromeClient
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.webkit.JavaScriptReplyProxy
import androidx.webkit.WebMessageCompat
import androidx.webkit.WebViewCompat
import androidx.webkit.WebViewFeature
import java.io.ByteArrayInputStream
import java.io.FileNotFoundException
import java.io.IOException
import java.io.InterruptedIOException
import java.util.Locale
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicReference
import kotlin.math.abs
import org.json.JSONObject
import pl.radiodrive.app.data.YouTubeChannels
import pl.radiodrive.app.util.AppLog
import pl.radiodrive.app.util.quietly

/**
 * Plays a YouTube video's sound through the 3DAC engine without touching YouTube's streams.
 *
 * YouTube's own web player (the embeddable player, or the mobile watch page when a video does not
 * allow embedding) runs in an off-screen WebView. `youtube_audio_tap.js` takes the sound that player
 * has already decoded, silences the page and sends 16-bit PCM here; [YouTubeAudioDataSource] hands it
 * to ExoPlayer as a WAV stream, so it goes through the same DSP, audio focus, notification and
 * Android Auto path as any other episode. Seeking and pausing are sent to the YouTube player.
 */
// Holds only the application context and a WebView made from it, for the life of the playback service.
@SuppressLint("StaticFieldLeak")
object YouTubeAudioEngine {
    private const val TAG = "YouTubeAudio"
    const val CHANNELS = 2
    private const val BRIDGE = "DAC3"
    private val ORIGINS = setOf("https://www.youtube.com", "https://m.youtube.com")
    /** About 40 s of 48 kHz stereo 16-bit audio. */
    private const val PIPE_BYTES = 48_000 * 4 * 40
    /** Pause the YouTube player above this much unplayed audio, resume below [LOW_WATER]. */
    private const val HIGH_WATER = 48_000 * 4 * 25
    private const val LOW_WATER = 48_000 * 4 * 10
    private const val STALL_MS = 45_000L
    /** How long the watch page may take after the embedded player refused the video. */
    private const val WATCH_PAGE_MS = 15_000L
    private const val IDLE_TEARDOWN_MS = 20_000L

    data class StreamInfo(val sampleRate: Int, val durationSec: Double) {
        val isLive: Boolean get() = durationSec <= 0
    }

    private val main = Handler(Looper.getMainLooper())
    private lateinit var appContext: Context
    private var tapScriptTemplate: String = ""
    private var workletScript: ByteArray = ByteArray(0)
    /** Where the page loads the audio-thread half of the tap; answered by the app, never fetched. */
    private const val WORKLET_PATH = "/__3dac/tap-worklet.js"

    // ---- state of the current video (written on the main thread, read by the loader thread) ----
    private var webView: WebView? = null
    private var proxy: JavaScriptReplyProxy? = null
    @Volatile private var videoId: String? = null
    @Volatile private var info: StreamInfo? = null
    @Volatile private var error: String? = null
    /** YouTube itself says the video cannot be played (deleted, private): asking again is pointless. */
    @Volatile private var unavailable = false
    private var embedError: String? = null
    @Volatile private var lastDataMs = 0L
    @Volatile private var backpressurePaused = false
    @Volatile private var mediaTimeSec = 0.0
    private var sampleRate = 48_000
    private var usedWatchPage = false
    private var directMode = false
    private var directUserPaused = false
    private var lastStateT = -1.0
    /** Set after a seek until the player reports the new position; PCM meanwhile is old and dropped. */
    @Volatile private var seekTargetSec = -1.0
    private var seekSentAt = 0L
    /** Applies a short 8 ms fade-in on the next PCM chunk after seek/resume/drop to avoid clicks. */
    private var needFadeIn = true
    @Volatile private var readyLatch = CountDownLatch(1)
    private val pipe = PcmPipe(PIPE_BYTES)
    // what the page reported last, for the "buforowanie" note in the diagnostics log
    @Volatile private var pagePaused = false
    @Volatile private var pageAd = false
    @Volatile private var pageWaiting = false

    /** One line for the log: how much sound is waiting in the pipe and what the page is doing. */
    fun describeState(): String {
        val bps = WavHeader.bytesPerSecond(sampleRate, CHANNELS).toDouble()
        val pipeSec = if (bps > 0) pipe.available() / bps else 0.0
        val page = when {
            error != null -> "błąd: $error"
            directMode -> "tryb bez przechwytywania"
            pageAd -> "reklama YouTube"
            pageWaiting -> "YouTube czeka na dane z sieci"
            backpressurePaused -> "wstrzymana, bufor pełny"
            pagePaused -> "pauza"
            else -> "gra"
        }
        return "w kolejce %.1f s, strona: %s".format(Locale.ROOT, pipeSec, page)
    }

    /** Player position -> video time (the page runs ahead of what is heard; ads add stream time). */
    private val clock = StreamClock()
    private val teardown = Runnable { stopNow() }

    /**
     * Playback speed of YouTube episodes. YouTube's player speeds up itself (keeping the pitch), so
     * the stream carries [speed] seconds of video per second; set it before the stream opens.
     */
    @Volatile var speed: Float = 1f
        private set

    fun setSpeed(value: Float) {
        val s = value.coerceIn(0.5f, 3f)
        if (s == speed) return
        speed = s
        main.post { send("rate:$s") }
    }

    /** Sample rate of [id] when it is the video loaded now. */
    fun loadedSampleRate(id: String): Int? = info?.sampleRate?.takeIf { videoId == id && error == null }

    /** Stream info of [id] when already loaded and healthy, without disturbing playback. */
    fun loadedInfo(id: String): StreamInfo? = info?.takeIf { videoId == id && error == null }

    /** Real duration of [id] in media ms when loaded (null for live streams or unloaded videos). */
    fun loadedDurationMs(id: String): Long? =
        info?.takeIf { videoId == id && error == null && !it.isLive }?.let { (it.durationSec * 1000.0).toLong() }

    /**
     * Video time (ms) of [id] at [playerPositionMs] of the stream ExoPlayer plays: what the listener
     * hears, not where the page already is. Null when [id] is not the loaded video.
     */
    fun mediaTimeMsAt(id: String, playerPositionMs: Long): Long? {
        if (videoId != id || error != null || info == null) return null
        val sec = clock.videoAt(playerPositionMs.coerceAtLeast(0L) / 1000.0, speed.toDouble()) ?: return null
        return (sec * 1000.0).toLong().coerceAtLeast(0L)
    }

    /** Player position (ms) of [mediaMs] of [id] within what the player has buffered, else null. */
    fun bufferedPositionFor(id: String, mediaMs: Long, fromMs: Long, toMs: Long): Long? {
        if (videoId != id || error != null || info == null || toMs <= fromMs) return null
        return clock.streamFor(mediaMs / 1000.0, fromMs / 1000.0, toMs / 1000.0, speed.toDouble())?.let { (it * 1000.0).toLong() }
    }

    /** Grows each time the stream is opened somewhere else: a seek has reached the page. */
    val streamOpens: Int get() = clock.resets

    /** Syncs user pause/resume to the page in direct fallback mode so audio never keeps playing while paused. */
    fun setPlayerPlaying(playing: Boolean) {
        main.post {
            if (!directMode || webView == null) return@post
            directUserPaused = !playing
            if (playing) {
                lastDataMs = SystemClock.elapsedRealtime()
                if (!backpressurePaused) send("play")
            } else {
                send("pause")
            }
        }
    }

    fun init(context: Context) {
        if (this::appContext.isInitialized) return
        appContext = context.applicationContext
        tapScriptTemplate = runCatching {
            appContext.assets.open("youtube_audio_tap.js").bufferedReader().use { it.readText() }
        }.getOrDefault("")
        workletScript = runCatching {
            appContext.assets.open("youtube_audio_worklet.js").use { it.readBytes() }
        }.getOrDefault(ByteArray(0))
    }

    // ------------------------------------------------------------------ loader-thread API

    /**
     * Makes sure [id] is loaded and positioned at [startSec]; blocks until the stream format is known.
     * A seek within the loaded video only moves the YouTube player.
     */
    fun open(id: String, startSec: Double, timeoutMs: Long = 30_000): StreamInfo {
        check(this::appContext.isInitialized) { "YouTubeAudioEngine.init not called" }
        streamEnds.remove(id)
        val latchRef = AtomicReference<CountDownLatch>()
        val setup = CountDownLatch(1)
        main.post {
            main.removeCallbacks(teardown)
            if (videoId == id && webView != null && error == null) {
                pipe.clear()
                lastDataMs = SystemClock.elapsedRealtime()
                needFadeIn = true
                // DataSource asked for startSec = stream seconds × speed
                clock.reset(startSec / speed, startSec)
                if (startSec > 0.0 || mediaTimeSec > 1.0) {
                    // Audio still on its way from before the seek would click; wait for the new spot.
                    seekTargetSec = startSec
                    seekSentAt = SystemClock.elapsedRealtime()
                    send("seek:$startSec")
                }
                resumeIfBackpressured()
                // release() paused a page that plays by itself; a seek re-opens: play on unless the user paused
                if (directMode && !directUserPaused) send("play")
            } else {
                startNow(id, startSec)
            }
            latchRef.set(readyLatch)
            setup.countDown()
        }
        try {
            if (!setup.await(5, TimeUnit.SECONDS)) throw IOException("YouTube: brak odpowiedzi aplikacji")
            val latch = latchRef.get() ?: throw IOException("YouTube: brak synchronizacji")
            if (!latch.await(timeoutMs, TimeUnit.MILLISECONDS)) {
                throw error?.let { asException(it) } ?: IOException("YouTube nie odpowiada. Sprawdź internet.")
            }
        } catch (e: InterruptedException) {
            Thread.currentThread().interrupt()
            throw InterruptedIOException("przerwano")
        }
        if (videoId != id) throw IOException("YouTube: przełączono nagranie")
        error?.let { throw asException(it) }
        return info ?: throw IOException("YouTube: brak danych o nagraniu")
    }

    /** ExoPlayer tries again after any error but a missing file. */
    private fun asException(message: String): IOException =
        if (unavailable) FileNotFoundException("YouTube: $message") else IOException("YouTube: $message")

    /** Where (ms of the player's time) the stream of a video ended; forgotten when it is opened again. */
    private val streamEnds = ConcurrentHashMap<String, Long>()

    fun streamEndMs(id: String): Long? = streamEnds[id]

    /** The data source has read [id] to its end, [streamMs] into the stream. */
    fun noteStreamEnd(id: String, streamMs: Long) {
        // the stream also stops when another video takes the page over: that is no end
        if (videoId == id) streamEnds[id] = streamMs
    }

    /** Next PCM bytes; blocks while YouTube buffers. -1 when the video has ended. */
    fun read(id: String, dst: ByteArray, off: Int, len: Int): Int {
        while (true) {
            // Another video took over the page (the user moved on): this stream is over.
            if (videoId != id) return -1
            val n = pipe.read(dst, off, len, 1_000)
            // a page that broke in the middle also closes the pipe: ExoPlayer has to open it again
            if (n < 0) error?.let { throw IOException("YouTube: $it") }
            if (n != 0) {
                if (backpressurePaused && pipe.available() < LOW_WATER) main.post { resumeIfBackpressured() }
                return n
            }
            error?.let { throw IOException("YouTube: $it") }
            if (!backpressurePaused && SystemClock.elapsedRealtime() - lastDataMs > STALL_MS) {
                AppLog.e(TAG, "$id: brak dźwięku od ${STALL_MS / 1000} s")
                throw IOException("YouTube przestał odpowiadać. Sprawdź internet.")
            }
        }
    }

    /** ExoPlayer let go of the stream: keep the page a little in case it re-opens (seek), then stop. */
    fun release(id: String) {
        main.post {
            if (videoId == id) {
                main.removeCallbacks(teardown)
                if (directMode) {
                    // Direct mode outputs sound straight from the WebView; pause immediately so it never bleeds over Radio/Audiobook.
                    send("pause")
                    main.postDelayed(teardown, 2_000L)
                } else {
                    main.postDelayed(teardown, IDLE_TEARDOWN_MS)
                }
            }
        }
    }

    fun shutdown() = main.post { stopNow() }

    // ------------------------------------------------------------------ main thread

    private fun resumeIfBackpressured() {
        if (backpressurePaused) {
            backpressurePaused = false
            lastDataMs = SystemClock.elapsedRealtime()
            if (!directMode || !directUserPaused) send("play")
        }
    }

    private fun send(message: String) {
        if (!WebViewFeature.isFeatureSupported(WebViewFeature.WEB_MESSAGE_LISTENER)) return
        quietly { proxy?.postMessage(message) }
    }

    private fun stopNow() {
        main.removeCallbacks(teardown)
        webView?.let { wv ->
            quietly { wv.loadUrl("about:blank") }
            quietly { wv.destroy() }
        }
        webView = null
        proxy = null
        videoId = null
        pipe.end()
        // wake anyone still waiting for the old video to get ready
        readyLatch.countDown()
    }

    private fun startNow(id: String, startSec: Double) {
        stopNow()
        pipe.clear()
        videoId = id
        info = null
        error = null
        unavailable = false
        embedError = null
        usedWatchPage = false
        directMode = false
        directUserPaused = false
        backpressurePaused = false
        lastStateT = -1.0
        mediaTimeSec = startSec
        clock.reset(startSec / speed, startSec)
        seekTargetSec = -1.0
        needFadeIn = true
        lastDataMs = SystemClock.elapsedRealtime()
        readyLatch = CountDownLatch(1)
        if (!WebViewFeature.isFeatureSupported(WebViewFeature.WEB_MESSAGE_LISTENER)) {
            fail("zaktualizuj „Android System WebView” w Sklepie Play")
            return
        }
        val wv = runCatching { createWebView(tap = true) }.getOrElse {
            fail("brak WebView na tym telefonie")
            return
        }
        webView = wv
        loadPage(wv, id, startSec)
    }

    private fun fail(message: String) {
        AppLog.e(TAG, "$videoId: $message")
        error = message
        readyLatch.countDown()
        pipe.end()
    }

    @SuppressLint("SetJavaScriptEnabled")
    private fun createWebView(tap: Boolean): WebView {
        val wv = WebView(appContext)
        wv.settings.javaScriptEnabled = true
        wv.settings.domStorageEnabled = true
        wv.settings.mediaPlaybackRequiresUserGesture = false
        // The view is never on screen: keep its renderer at full priority anyway, or with the
        // screen off the system slows the decoder and the sound gets gaps (heard as crackles).
        wv.setRendererPriorityPolicy(WebView.RENDERER_PRIORITY_IMPORTANT, false)
        // An off-screen view still needs a size for the player to lay itself out. YouTube picks the
        // picture quality from the player size: the smallest one keeps the unseen video at 144p,
        // so mobile data goes on the sound (which keeps its full quality).
        wv.measure(
            View.MeasureSpec.makeMeasureSpec(256, View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(144, View.MeasureSpec.EXACTLY)
        )
        wv.layout(0, 0, 256, 144)
        // Decline YouTube's cookie consent so the player loads instead of the consent page.
        CookieManager.getInstance().setCookie("https://www.youtube.com", "SOCS=CAI; Path=/; Secure")
        CookieManager.getInstance().setCookie("https://m.youtube.com", "SOCS=CAI; Path=/; Secure")
        wv.webChromeClient = WebChromeClient()
        wv.webViewClient = object : WebViewClient() {
            override fun shouldOverrideUrlLoading(view: WebView, request: WebResourceRequest): Boolean {
                val host = request.url.host?.lowercase().orEmpty()
                // Stay on YouTube's player; links out of it are not followed.
                return !(host == "youtube.com" || host.endsWith(".youtube.com") || host.endsWith(".google.com"))
            }

            override fun shouldInterceptRequest(view: WebView, request: WebResourceRequest): WebResourceResponse? {
                val host = request.url.host?.lowercase().orEmpty()
                if (request.url.path != WORKLET_PATH || !(host == "www.youtube.com" || host == "m.youtube.com")) return null
                // The tap's AudioWorklet module, served under the page's own origin (its security
                // policy only runs YouTube's own scripts). It runs on the audio thread, so a busy
                // page no longer drops sound (heard as crackles).
                return WebResourceResponse(
                    "text/javascript", "utf-8", 200, "OK",
                    mapOf("Cache-Control" to "no-store"),
                    ByteArrayInputStream(workletScript)
                )
            }

            override fun onRenderProcessGone(view: WebView, detail: RenderProcessGoneDetail): Boolean {
                // The page renderer crashed or was killed for memory: stop this video cleanly.
                if (view === webView) {
                    webView = null
                    proxy = null
                    fail("odtwarzacz YouTube został zamknięty przez system")
                }
                quietly { view.destroy() }
                return true
            }

            override fun onPageFinished(view: WebView, url: String?) {
                if (!WebViewFeature.isFeatureSupported(WebViewFeature.DOCUMENT_START_SCRIPT)) {
                    view.evaluateJavascript(tapScript(tap), null)
                }
            }
        }
        if (WebViewFeature.isFeatureSupported(WebViewFeature.WEB_MESSAGE_LISTENER)) {
            WebViewCompat.addWebMessageListener(wv, BRIDGE, ORIGINS) { view, message, _, _, replyProxy ->
                if (view !== webView) return@addWebMessageListener
                proxy = replyProxy
                onMessage(message)
            }
        }
        if (WebViewFeature.isFeatureSupported(WebViewFeature.DOCUMENT_START_SCRIPT)) {
            WebViewCompat.addDocumentStartJavaScript(wv, tapScript(tap), ORIGINS)
        }
        wv.onResume()
        wv.resumeTimers()
        return wv
    }

    private fun tapScript(tap: Boolean): String {
        val binary = WebViewFeature.isFeatureSupported(WebViewFeature.WEB_MESSAGE_ARRAY_BUFFER)
        return tapScriptTemplate
            .replace("__BIN__", binary.toString())
            .replace("__TAP__", tap.toString())
            .replace("__RATE__", speed.toString())
    }

    private fun loadPage(wv: WebView, id: String, startSec: Double) {
        val start = startSec.toLong().coerceAtLeast(0)
        val url = if (!usedWatchPage) {
            "https://www.youtube.com/embed/$id?autoplay=1&playsinline=1&rel=0&start=$start"
        } else {
            "https://m.youtube.com/watch?v=$id&t=${start}s"
        }
        wv.loadUrl(url, mapOf("Referer" to "https://${appContext.packageName}/"))
    }

    /** The tap hears nothing (protected media): a fresh page plays the sound itself, ExoPlayer gets silence. */
    private fun restartDirect(id: String, atSec: Double) {
        webView?.let { wv ->
            quietly { wv.loadUrl("about:blank") }
            quietly { wv.destroy() }
        }
        proxy = null
        directMode = true
        directUserPaused = false
        lastStateT = -1.0
        lastDataMs = SystemClock.elapsedRealtime()
        val wv = runCatching { createWebView(tap = false) }.getOrElse {
            fail("brak WebView na tym telefonie")
            return
        }
        webView = wv
        loadPage(wv, id, atSec)
    }

    private fun onMessage(message: WebMessageCompat) {
        if (message.type == WebMessageCompat.TYPE_ARRAY_BUFFER) {
            onPcm(message.arrayBuffer)
            return
        }
        val text = message.data ?: return
        if (text.startsWith("B:")) {
            runCatching { Base64.decode(text.substring(2), Base64.DEFAULT) }.getOrNull()?.let(::onPcm)
            return
        }
        val o = runCatching { JSONObject(text) }.getOrNull() ?: return
        when (o.optString("k")) {
            "fmt" -> {
                sampleRate = o.optInt("rate", sampleRate).takeIf { it in 8_000..192_000 } ?: sampleRate
                if (speed != 1f) send("rate:$speed")
            }
            "ready" -> {
                if (info == null) {
                    AppLog.i(TAG, "$videoId: gotowy, ${o.optDouble("dur", -1.0).toInt()} s, ${o.optInt("rate")} Hz" + if (usedWatchPage) " (strona filmu)" else "")
                    val rate = o.optInt("rate", 0).takeIf { it in 8_000..192_000 } ?: sampleRate
                    sampleRate = rate
                    info = StreamInfo(rate, o.optDouble("dur", -1.0))
                    readyLatch.countDown()
                }
                if (speed != 1f) send("rate:$speed")
            }
            "st" -> {
                pageWaiting = o.optBoolean("w")
                onState(o.optDouble("t", 0.0), o.optBoolean("p"), o.optBoolean("ad"), o.optBoolean("e"))
            }
            "silent" -> {
                // The tap hears nothing (protected media): let the page play it itself.
                AppLog.w(TAG, "$videoId: przechwytywanie ciche, gra strona bezpośrednio (bez DSP)")
                restartDirect(videoId ?: return, o.optDouble("t", mediaTimeSec))
            }
            "err" -> {
                val msg = o.optString("m").ifBlank { "błąd odtwarzacza" }
                val wv = webView
                AppLog.w(TAG, "$videoId: błąd odtwarzacza YouTube: $msg")
                if (!usedWatchPage && wv != null && info == null) {
                    // Embedding switched off for this video: use the mobile watch page instead.
                    usedWatchPage = true
                    embedError = msg
                    loadPage(wv, videoId ?: return, mediaTimeSec)
                    // the watch page of a deleted video may just stay empty
                    main.postDelayed({
                        if (webView === wv && info == null && error == null) {
                            unavailable = true
                            fail(msg)
                        }
                    }, WATCH_PAGE_MS)
                } else {
                    unavailable = info == null
                    fail(embedError ?: msg)
                }
            }
            "log" -> AppLog.i(TAG, "$videoId: " + o.optString("m"))
        }
    }

    private fun onState(t: Double, paused: Boolean, ad: Boolean, ended: Boolean) {
        pagePaused = paused
        pageAd = ad
        if (!ad) mediaTimeSec = t
        if (seekTargetSec >= 0 && (abs(t - seekTargetSec) < 1.5 || SystemClock.elapsedRealtime() - seekSentAt > 3_000)) {
            seekTargetSec = -1.0
        }
        if (directMode && !paused) {
            // Sound comes out of the page itself; feed ExoPlayer silence at the same pace.
            val prev = lastStateT
            if (prev >= 0 && t > prev && t - prev < 2) {
                // seconds of video at [speed] take less time to play
                val frames = ((t - prev) / speed * sampleRate).toInt()
                onPcm(ByteArray(frames * CHANNELS * 2))
            }
        }
        lastStateT = t
        // after the silence above, so the note matches the audio written for this moment
        if (seekTargetSec < 0) clock.mark(t, ad)
        // right after a seek the page may still report the end it was at before
        if (ended && seekTargetSec < 0) pipe.end()
    }

    private fun onPcm(bytes: ByteArray) {
        if (bytes.isEmpty() || seekTargetSec >= 0) return
        lastDataMs = SystemClock.elapsedRealtime()
        val fadeFrames = (sampleRate / 125).coerceAtLeast(64) // ~8 ms anti-click ramp
        if (needFadeIn) {
            WavHeader.applyFadeIn16BitStereo(bytes, fadeFrames)
            needFadeIn = false
        }
        if (pipe.writeWhole(bytes)) {
            clock.written(bytes.size / (CHANNELS * 2), sampleRate)
        } else {
            // a gap in the sound: ramp the next chunk in
            needFadeIn = true
            AppLog.w(TAG, "bufor pełny, odrzucono ${bytes.size} B")
        }
        // The page pauses above HIGH_WATER and plays on from the same spot, so the stream stays
        // continuous: fading here would put a dip into the middle of the sound.
        if (!backpressurePaused && pipe.available() > HIGH_WATER) {
            backpressurePaused = true
            send("pause")
        }
    }

    /** `ytaudio://<id>` -> id, for the data source. */
    fun videoIdOf(uri: Uri): String? = YouTubeChannels.videoIdOf(uri.toString())
}
