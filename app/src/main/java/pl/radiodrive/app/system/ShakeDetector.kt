package pl.radiodrive.app.system

import android.content.Context
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import kotlin.math.sqrt

/**
 * Detects a deliberate shake: two acceleration peaks above [thresholdG] within [windowMs],
 * then ignores further peaks for [cooldownMs]. Pure logic in [onSample]; [ShakeListener] wires it to the sensor.
 */
class ShakeDetector(
    private val thresholdG: Float = 2.3f,
    private val windowMs: Long = 900L,
    private val cooldownMs: Long = 2_000L
) {
    private var firstPeakMs = -1L
    private var lastPeakMs = -1L
    private var lastShakeMs = Long.MIN_VALUE / 2

    fun onSample(x: Float, y: Float, z: Float, timeMs: Long): Boolean {
        val g = sqrt(x * x + y * y + z * z) / SensorManager.GRAVITY_EARTH
        if (g < thresholdG) return false
        if (timeMs - lastShakeMs < cooldownMs) return false
        if (lastPeakMs >= 0 && timeMs - lastPeakMs < 120L) return false // same peak
        if (firstPeakMs < 0 || timeMs - firstPeakMs > windowMs) {
            firstPeakMs = timeMs
            lastPeakMs = timeMs
            return false
        }
        firstPeakMs = -1L
        lastPeakMs = -1L
        lastShakeMs = timeMs
        return true
    }
}

class ShakeListener(context: Context, private val onShake: () -> Unit) : SensorEventListener {
    private val sensorManager = context.getSystemService(Context.SENSOR_SERVICE) as? SensorManager
    private val detector = ShakeDetector()
    var isRegistered = false
        private set

    fun register() {
        if (isRegistered) return
        val sensor = sensorManager?.getDefaultSensor(Sensor.TYPE_ACCELEROMETER) ?: return
        isRegistered = sensorManager.registerListener(this, sensor, SensorManager.SENSOR_DELAY_UI)
    }

    fun unregister() {
        if (!isRegistered) return
        sensorManager?.unregisterListener(this)
        isRegistered = false
    }

    override fun onSensorChanged(event: SensorEvent) {
        val v = event.values
        if (detector.onSample(v[0], v[1], v[2], event.timestamp / 1_000_000L)) onShake()
    }

    override fun onAccuracyChanged(sensor: Sensor?, accuracy: Int) = Unit
}
