package pl.radiodrive.app.audio

import android.content.Context
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import android.os.Handler
import android.util.Log
import pl.radiodrive.app.util.quietly

/** Tells once when the phone gets a network again, or a different one. Called and answers on the main thread. */
internal class NetworkReturn(context: Context, private val handler: Handler) {
    private val connectivity = context.getSystemService(ConnectivityManager::class.java)
    private var callback: ConnectivityManager.NetworkCallback? = null
    private var timeout: Runnable? = null

    val isWaiting: Boolean get() = callback != null

    val isOnline: Boolean
        get() = runCatching {
            connectivity.getNetworkCapabilities(connectivity.activeNetwork)?.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET) == true
        }.getOrDefault(true)

    fun await(forMs: Long, onTimeout: () -> Unit, onBack: () -> Unit) {
        cancel()
        val now = runCatching { connectivity.activeNetwork }.getOrNull()
        val waiting = object : ConnectivityManager.NetworkCallback() {
            override fun onAvailable(network: Network) {
                if (network == now) return
                handler.post {
                    if (callback !== this) return@post
                    cancel()
                    onBack()
                }
            }
        }
        runCatching { connectivity.registerDefaultNetworkCallback(waiting) }
            .onSuccess { callback = waiting }
            .onFailure { Log.w("NetworkReturn", "Cannot watch the network", it) }
        timeout = Runnable {
            cancel()
            onTimeout()
        }.also { handler.postDelayed(it, forMs) }
    }

    fun cancel() {
        callback?.let { quietly { connectivity.unregisterNetworkCallback(it) } }
        callback = null
        timeout?.let(handler::removeCallbacks)
        timeout = null
    }
}
