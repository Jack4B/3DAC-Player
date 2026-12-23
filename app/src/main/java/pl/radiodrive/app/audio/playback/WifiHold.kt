package pl.radiodrive.app.audio.playback

import android.content.Context
import android.net.wifi.WifiManager
import android.os.Build
import pl.radiodrive.app.util.quietly

/** Keeps Wi-Fi awake while something plays from the network. */
internal class WifiHold(private val context: Context) {
    private val lock: WifiManager.WifiLock? by lazy { create() }

    private fun create(): WifiManager.WifiLock? {
        val wm = context.applicationContext.getSystemService(Context.WIFI_SERVICE) as? WifiManager ?: return null
        val lockMode = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            WifiManager.WIFI_MODE_FULL_LOW_LATENCY
        } else {
            @Suppress("DEPRECATION")
            WifiManager.WIFI_MODE_FULL_HIGH_PERF
        }
        return wm.createWifiLock(lockMode, "3DACPlayer:StreamWifiLock").apply {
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
