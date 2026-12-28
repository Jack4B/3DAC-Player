package pl.radiodrive.app.audio.playback

import android.content.Context
import android.net.wifi.WifiManager
import android.os.Build
import pl.radiodrive.app.util.quietly

/**
 * Keeps Wi-Fi awake while something plays from the network, on Android 9 and older. From Android 10
 * the lock an app may take works only with the app on the screen, where it costs battery and gives
 * nothing: what plays is read well ahead.
 */
internal class WifiHold(private val context: Context) {
    private val lock: WifiManager.WifiLock? by lazy { create() }

    private fun create(): WifiManager.WifiLock? {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) return null
        val wm = context.applicationContext.getSystemService(Context.WIFI_SERVICE) as? WifiManager ?: return null
        @Suppress("DEPRECATION")
        return wm.createWifiLock(WifiManager.WIFI_MODE_FULL_HIGH_PERF, "3DACPlayer:StreamWifiLock").apply {
            setReferenceCounted(false)
        }
    }

    fun hold(shouldHold: Boolean) {
        val lock = lock ?: return
        quietly {
            if (shouldHold && !lock.isHeld) lock.acquire()
            else if (!shouldHold && lock.isHeld) lock.release()
        }
    }
}
