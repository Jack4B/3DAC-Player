package pl.radiodrive.app.audio

import android.Manifest
import android.annotation.SuppressLint
import android.content.Context
import android.content.pm.PackageManager
import android.location.Location
import android.location.LocationListener
import android.location.LocationManager
import android.os.Bundle
import android.os.Looper
import androidx.core.content.ContextCompat
import pl.radiodrive.app.util.quietly

/** Speed of the car from the GPS, for the compensation of road noise. */
internal class RoadSpeedTracker(private val context: Context, private val onChange: () -> Unit) {
    private val locationManager = context.getSystemService(Context.LOCATION_SERVICE) as? LocationManager
    private var isGpsListening: Boolean = false
    /** Smoothed speed; 0 when unknown. */
    var kmh: Double = 0.0
        private set

    private val gpsSpeedListener = object : LocationListener {
        override fun onLocationChanged(location: Location) {
            val rawKmh = if (location.hasSpeed()) location.speed * 3.6 else 0.0
            kmh = RoadNoiseAcousticEngine.smoothSpeedKmh(kmh, rawKmh)
            onChange()
        }

        @Deprecated("Deprecated in API 29")
        override fun onStatusChanged(provider: String?, status: Int, extras: Bundle?) {}
        override fun onProviderEnabled(provider: String) {}
        override fun onProviderDisabled(provider: String) {
            kmh = 0.0
            onChange()
        }
    }

    /** Starts or stops listening to the GPS. */
    @SuppressLint("MissingPermission")
    fun update(shouldListen: Boolean) {
        val lm = locationManager ?: return
        val hasPerm = ContextCompat.checkSelfPermission(context, Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED ||
            ContextCompat.checkSelfPermission(context, Manifest.permission.ACCESS_COARSE_LOCATION) == PackageManager.PERMISSION_GRANTED

        if (shouldListen && hasPerm) {
            if (!isGpsListening) {
                quietly {
                    val provider = when {
                        lm.isProviderEnabled(LocationManager.GPS_PROVIDER) -> LocationManager.GPS_PROVIDER
                        lm.isProviderEnabled(LocationManager.NETWORK_PROVIDER) -> LocationManager.NETWORK_PROVIDER
                        else -> null
                    }
                    if (provider != null) {
                        lm.requestLocationUpdates(provider, 1500L, 5f, gpsSpeedListener, Looper.getMainLooper())
                        isGpsListening = true
                    }
                }
            }
        } else {
            if (isGpsListening) {
                quietly { lm.removeUpdates(gpsSpeedListener) }
                isGpsListening = false
            }
            if (!shouldListen && kmh > 0.0) {
                kmh = 0.0
            }
        }
    }

    fun stop() {
        if (isGpsListening) {
            quietly { locationManager?.removeUpdates(gpsSpeedListener) }
            isGpsListening = false
        }
    }
}
