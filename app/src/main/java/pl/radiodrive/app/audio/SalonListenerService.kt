package pl.radiodrive.app.audio

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import androidx.core.app.NotificationCompat
import androidx.core.app.ServiceCompat
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import pl.radiodrive.app.MainActivity
import pl.radiodrive.app.R
import pl.radiodrive.app.RadioDriveApp
import pl.radiodrive.app.data.DryerDetector
import pl.radiodrive.app.data.SalonMode
import pl.radiodrive.app.util.quietly

/**
 * Salon mode, automatic activation: listens to the phone's microphone and switches the correction on
 * while the dryer runs. Only levels are computed; nothing is recorded or stored.
 *
 * A separate foreground service of type "microphone" (the playback service keeps its own type).
 * Android lets it start only while the app is on screen, so [MainActivity] starts it; it then keeps
 * listening in the background until Salon mode or automatic detection is switched off.
 */
class SalonListenerService : Service() {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private var started = false

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == ACTION_STOP) {
            val app = application as RadioDriveApp
            app.applicationScope.launch {
                app.preferencesRepository.updateExtras { it.copy(salon = it.salon.copy(autoDetect = false)) }
            }
            stopSelf()
            return START_NOT_STICKY
        }
        if (started) return START_STICKY
        if (!startInForeground(getString(R.string.salon_listening_quiet))) {
            stopSelf()
            return START_NOT_STICKY
        }
        if (!SalonMic.acquire(this, HOLDER)) {
            stopSelf()
            return START_NOT_STICKY
        }
        started = true
        SalonRuntime.setListening(true)
        observe()
        return START_STICKY
    }

    private fun startInForeground(text: String): Boolean = try {
        val type = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) ServiceInfo.FOREGROUND_SERVICE_TYPE_MICROPHONE else 0
        ServiceCompat.startForeground(this, NOTIFICATION_ID, notification(text), type)
        true
    } catch (_: Exception) {
        // Not allowed from the background (Android 14+) or no microphone permission.
        false
    }

    private fun observe() {
        val prefs = (application as RadioDriveApp).preferencesRepository
        // Stop as soon as the module or automatic detection is switched off.
        scope.launch {
            prefs.extrasFlow.map { it.salon.enabled && it.salon.autoDetect }.distinctUntilChanged().collect { on ->
                if (!on) stopSelf()
            }
        }
        // Detection thresholds follow the calibration of the headphones in use.
        scope.launch {
            combine(prefs.extrasFlow, PlaybackEngineBridge.snapshot.map { it.activeDeviceKey }.distinctUntilChanged()) { extras, key ->
                SalonMode.detectionThresholds(extras.salon.profileFor(key))
            }.distinctUntilChanged().collectLatest { (onDb, offDb) ->
                val detector = DryerDetector(onDb, offDb)
                SalonRuntime.micLevelDb.collect { level ->
                    if (level == null) return@collect
                    val was = SalonRuntime.dryerDetected.value
                    val now = detector.update(level, System.currentTimeMillis())
                    if (now != was) {
                        SalonRuntime.setDryerDetected(now)
                        refreshNotification(if (now) R.string.salon_listening_dryer else R.string.salon_listening_quiet)
                    }
                }
            }
        }
    }

    private fun refreshNotification(textRes: Int) {
        quietly { getSystemService(NotificationManager::class.java)?.notify(NOTIFICATION_ID, notification(getString(textRes))) }
    }

    private fun notification(text: String): Notification {
        getSystemService(NotificationManager::class.java)?.createNotificationChannel(
            NotificationChannel(CHANNEL_ID, getString(R.string.salon_channel), NotificationManager.IMPORTANCE_LOW)
        )
        val open = PendingIntent.getActivity(
            this, 61,
            Intent(this, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val stop = PendingIntent.getService(
            this, 62,
            Intent(this, SalonListenerService::class.java).setAction(ACTION_STOP),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_salon)
            .setContentTitle(getString(R.string.salon_title))
            .setContentText(text)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setSilent(true)
            .setContentIntent(open)
            .addAction(0, getString(R.string.salon_stop_listening), stop)
            .build()
    }

    override fun onDestroy() {
        scope.cancel()
        if (started) SalonMic.release(HOLDER)
        started = false
        SalonRuntime.setListening(false)
        SalonRuntime.setDryerDetected(false)
        super.onDestroy()
    }

    companion object {
        private const val CHANNEL_ID = "salon_listener"
        private const val NOTIFICATION_ID = 3601
        private const val HOLDER = "listener"
        private const val ACTION_STOP = "pl.radiodrive.app.salon.STOP_LISTENING"

        /** Starts listening; call only while the app is in the foreground. */
        fun start(context: Context) {
            if (SalonRuntime.listening.value || !SalonMic.hasPermission(context)) return
            quietly { context.startForegroundService(Intent(context, SalonListenerService::class.java)) }
        }

        fun stop(context: Context) {
            quietly { context.stopService(Intent(context, SalonListenerService::class.java)) }
        }
    }
}
