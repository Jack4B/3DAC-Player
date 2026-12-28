package pl.radiodrive.app

import android.annotation.SuppressLint
import android.util.Base64
import android.view.View
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

/** 3.8.27: in the phone's WebView the sound goes on without the picture, and rests while paused. */
@RunWith(AndroidJUnit4::class)
class Release3827Test {
    private val instrumentation = InstrumentationRegistry.getInstrumentation()
    private lateinit var web: WebView

    @After
    fun tearDown() = instrumentation.runOnMainSync { web.destroy() }

    private fun asset(name: String): ByteArray = instrumentation.targetContext.assets.open(name).use { it.readBytes() }

    /** A page with a video built like YouTube's, and a stand-in for the app that counts the sound it gets. */
    @SuppressLint("SetJavaScriptEnabled")
    private fun openPage() {
        val tone = instrumentation.context.assets.open("tone.mp3").use { Base64.encodeToString(it.readBytes(), Base64.NO_WRAP) }
        val tap = String(asset("youtube_audio_tap.js")).replace("__BIN__", "true").replace("__TAP__", "true").replace("__RATE__", "1.0")
        val worklet = asset("youtube_audio_worklet.js")
        val page = """
            <html><body><div class="html5-video-player"><video src="data:audio/mpeg;base64,$tone" autoplay loop></video></div>
            <script>
            var sound = 0, made = null;
            var Real = window.AudioContext;
            window.AudioContext = function (o) { made = new Real(o); return made; };
            window.DAC3 = { postMessage: function (m) { if (typeof m !== 'string') sound += m.byteLength; } };
            </script>
            <script>$tap</script></body></html>
        """.trimIndent()
        instrumentation.runOnMainSync {
            web = WebView(instrumentation.targetContext)
            web.settings.javaScriptEnabled = true
            web.settings.mediaPlaybackRequiresUserGesture = false
            web.measure(View.MeasureSpec.makeMeasureSpec(256, View.MeasureSpec.EXACTLY), View.MeasureSpec.makeMeasureSpec(144, View.MeasureSpec.EXACTLY))
            web.layout(0, 0, 256, 144)
            web.webViewClient = object : WebViewClient() {
                override fun shouldInterceptRequest(view: WebView, request: WebResourceRequest): WebResourceResponse? =
                    if (request.url.path == "/__3dac/tap-worklet.js") WebResourceResponse("text/javascript", "utf-8", worklet.inputStream()) else null
            }
            web.onResume()
            web.loadDataWithBaseURL("https://player.test/", page, "text/html", "utf-8", null)
        }
    }

    private fun js(code: String): String {
        val done = CountDownLatch(1)
        var answer = ""
        instrumentation.runOnMainSync { web.evaluateJavascript(code) { answer = it.trim('"'); done.countDown() } }
        assertTrue("no answer from the page", done.await(10, TimeUnit.SECONDS))
        return answer
    }

    private fun sound(): Long = js("sound").toDouble().toLong()

    private fun waitFor(what: String, seconds: Int = 25, ready: () -> Boolean) {
        val end = System.currentTimeMillis() + seconds * 1000L
        while (!ready()) {
            assertTrue("$what: ${js("JSON.stringify([sound, made && made.state, document.querySelector('video').currentTime])")}", System.currentTimeMillis() < end)
            Thread.sleep(200)
        }
    }

    private val picture get() = js("document.querySelector('video').style.display")

    private fun waitForMoreSound(what: String) {
        val before = sound()
        waitFor(what) { sound() > before + SECOND }
    }

    @Test
    fun soundGoesOnWithoutThePictureAndRestsWhilePaused() {
        openPage()
        waitFor("the picture is no longer drawn") { picture == "none" }
        waitForMoreSound("sound without the picture")

        // an advert is shown as it was
        js("document.querySelector('.html5-video-player').classList.add('ad-showing')")
        waitFor("the picture is back for an advert") { picture == "" }
        js("document.querySelector('.html5-video-player').classList.remove('ad-showing')")

        js("DAC3.onmessage({ data: 'pause' })")
        waitFor("paused, the sound graph sleeps") { js("made.state") == "suspended" }
        val atRest = sound()
        Thread.sleep(1_000)
        assertEquals(atRest, sound())

        js("DAC3.onmessage({ data: 'play' })")
        waitForMoreSound("sound after the pause")
        assertEquals("running", js("made.state"))
    }

    private companion object {
        /** A second of 16-bit stereo at 48 kHz. */
        const val SECOND = 192_000L
    }
}
