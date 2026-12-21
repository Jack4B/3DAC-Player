package pl.radiodrive.app.audio

import android.app.PendingIntent
import android.app.Service
import android.content.Intent
import android.os.Build
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import pl.radiodrive.app.RadioDriveApp
import pl.radiodrive.app.alarm.AlarmScheduler
import pl.radiodrive.app.alarm.AlarmSource
import pl.radiodrive.app.data.OfflineLibraryOrganizer
import pl.radiodrive.app.model.RadioStation
import pl.radiodrive.app.util.quietly

/**
 * The wake-up alarm ("Budzik"): starts what was chosen for it with a gradual fade-in, and wakes up
 * with something else when that does not play. Runs on the main thread.
 */
internal class AlarmPlayback(
    private val service: Service,
    private val app: RadioDriveApp,
    private val scope: CoroutineScope,
    private val player: ServiceCommandReceiver,
    private val stations: () -> List<RadioStation>,
    private val isAnythingPlaying: () -> Boolean,
    /** Of whichever player is heard now. */
    private val setVolume: (Float) -> Unit
) {
    private var job: Job? = null
    private var ringtone: android.media.Ringtone? = null

    /** The volume is being raised: nothing else may change it. */
    @Volatile
    var isFading = false
        private set

    fun start() {
        showInForeground()
        play()
    }

    fun release() {
        job?.cancel()
        ringtone?.stop()
    }

    private fun notification(text: String): android.app.Notification {
        val nm = service.getSystemService(android.app.NotificationManager::class.java)
        nm?.createNotificationChannel(
            android.app.NotificationChannel(CHANNEL_ID, "Budzik", android.app.NotificationManager.IMPORTANCE_HIGH)
        )
        val stop = PendingIntent.getService(
            service,
            43,
            Intent(service, RadioMediaService::class.java).setAction(AlarmScheduler.ACTION_ALARM_STOP),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val open = PendingIntent.getActivity(
            service,
            44,
            Intent(service, pl.radiodrive.app.MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        return androidx.core.app.NotificationCompat.Builder(service, CHANNEL_ID)
            .setSmallIcon(pl.radiodrive.app.R.drawable.ic_widget_play)
            .setContentTitle("Budzik 3DAC")
            .setContentText(text)
            .setCategory(androidx.core.app.NotificationCompat.CATEGORY_ALARM)
            .setPriority(androidx.core.app.NotificationCompat.PRIORITY_HIGH)
            .setContentIntent(open)
            .addAction(0, "Zatrzymaj", stop)
            .setOngoing(true)
            .build()
    }

    private fun showInForeground() {
        quietly {
            androidx.core.app.ServiceCompat.startForeground(
                service,
                NOTIFICATION_ID,
                notification("Dzień dobry! Włączam muzykę…"),
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                    android.content.pm.ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PLAYBACK
                } else 0
            )
        }
    }

    /**
     * Starts the configured alarm source with a gradual fade-in. If nothing is audible after 25 s
     * (no network, station down) it falls back to the offline library, and finally to the system alarm sound.
     */
    private fun play() {
        job?.cancel()
        job = scope.launch {
            val config = app.preferencesRepository.alarmFlow.first()
            withTimeoutOrNull(5_000L) { while (stations().isEmpty()) delay(100L) }
            val fadeSec = config.fadeInSec
            isFading = fadeSec > 0
            setVolume(if (fadeSec > 0) 0.05f else 1f)
            when (config.source) {
                AlarmSource.LAST_STATION -> player.playLastStation()
                AlarmSource.STATION ->
                    stations().firstOrNull { it.id == config.stationId }?.let { player.playStation(it) } ?: player.playLastStation()
                AlarmSource.PLAYLIST -> {
                    val playlist = app.preferencesRepository.playlistsFlow.first().firstOrNull { it.id == config.playlistId }
                    val folders = ensureMusicLibraryLoaded()
                    val tracks = playlist?.let {
                        pl.radiodrive.app.data.PlaylistCodec.resolve(it.entries, OfflineLibraryOrganizer.allTracks(folders))
                    }.orEmpty()
                    if (tracks.isNotEmpty()) player.playOfflineQueue(playlist?.name ?: "Budzik", tracks, 0) else player.playLastStation()
                }
                AlarmSource.RESUME -> player.resumePlayback()
            }
            val started = withTimeoutOrNull(25_000L) {
                while (!isAnythingPlaying()) delay(500L)
                true
            } ?: false
            if (!started) {
                val folders = ensureMusicLibraryLoaded()
                val all = OfflineLibraryOrganizer.allTracks(folders)
                if (all.isNotEmpty()) {
                    player.playOfflineQueue("Budzik (offline)", all.shuffled().take(50), 0)
                    withTimeoutOrNull(10_000L) { while (!isAnythingPlaying()) delay(500L) }
                }
                if (!isAnythingPlaying()) {
                    playSystemAlarmSound()
                    isFading = false
                    return@launch
                }
            }
            // Media3 now shows the playback notification; drop the temporary alarm one.
            androidx.core.app.NotificationManagerCompat.from(service).cancel(NOTIFICATION_ID)
            if (fadeSec > 0) {
                val steps = fadeSec * 4
                for (i in 1..steps) {
                    if (!isFading) break
                    setVolume(0.05f + 0.95f * i / steps)
                    delay(250L)
                }
            }
            isFading = false
            setVolume(1f)
        }
    }

    /** The UI normally fills the library cache; when the alarm cold-starts the process, read it from the DB. */
    private suspend fun ensureMusicLibraryLoaded(): List<pl.radiodrive.app.model.OfflineFolder> {
        PlaybackEngineBridge.cachedFolders.value.takeIf { it.isNotEmpty() }?.let { return it }
        val loaded = withContext(Dispatchers.IO) {
            runCatching {
                app.libraryIndexer.loadCachedMusic(app.preferencesRepository.folderUrisFlow.first())
            }.getOrDefault(emptyList())
        }
        if (loaded.isNotEmpty() && PlaybackEngineBridge.cachedFolders.value.isEmpty()) {
            PlaybackEngineBridge.updateCachedFolders(loaded)
        }
        return PlaybackEngineBridge.cachedFolders.value.ifEmpty { loaded }
    }

    private fun playSystemAlarmSound() {
        val uri = android.media.RingtoneManager.getActualDefaultRingtoneUri(service, android.media.RingtoneManager.TYPE_ALARM)
            ?: android.media.RingtoneManager.getDefaultUri(android.media.RingtoneManager.TYPE_NOTIFICATION)
            ?: return
        ringtone?.stop()
        ringtone = android.media.RingtoneManager.getRingtone(service, uri)?.apply {
            audioAttributes = android.media.AudioAttributes.Builder()
                .setUsage(android.media.AudioAttributes.USAGE_ALARM)
                .setContentType(android.media.AudioAttributes.CONTENT_TYPE_SONIFICATION)
                .build()
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) isLooping = true
            play()
        }
        service.getSystemService(android.app.NotificationManager::class.java)
            ?.notify(NOTIFICATION_ID, notification("Brak sieci i muzyki offline – dzwonek systemowy."))
        scope.launch {
            delay(5 * 60_000L)
            ringtone?.stop()
            ringtone = null
        }
    }

    /** "Zatrzymaj" in the notification. */
    fun stop() {
        job?.cancel()
        isFading = false
        ringtone?.stop()
        ringtone = null
        setVolume(1f)
        if (isAnythingPlaying()) player.togglePlayPause()
        androidx.core.app.NotificationManagerCompat.from(service).cancel(NOTIFICATION_ID)
        if (!isAnythingPlaying()) {
            androidx.core.app.ServiceCompat.stopForeground(service, androidx.core.app.ServiceCompat.STOP_FOREGROUND_REMOVE)
        }
    }

    private companion object {
        const val CHANNEL_ID = "alarm"
        const val NOTIFICATION_ID = 4107
    }
}
