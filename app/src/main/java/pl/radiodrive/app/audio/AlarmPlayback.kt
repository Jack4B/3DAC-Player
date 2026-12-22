package pl.radiodrive.app.audio

import android.app.Notification
import android.app.NotificationChannel
import android.app.PendingIntent
import android.app.Service
import android.content.Intent
import android.content.pm.ServiceInfo
import android.media.AudioAttributes
import android.media.AudioManager
import android.media.Ringtone
import android.media.RingtoneManager
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.app.ServiceCompat
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import pl.radiodrive.app.R
import pl.radiodrive.app.RadioDriveApp
import pl.radiodrive.app.alarm.AlarmConfig
import pl.radiodrive.app.alarm.AlarmScheduler
import pl.radiodrive.app.alarm.AlarmSource
import pl.radiodrive.app.data.OfflineLibraryOrganizer
import pl.radiodrive.app.data.PlaylistCodec
import pl.radiodrive.app.model.OfflineFolder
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
    private val lastStation: suspend () -> RadioStation?,
    private val resume: suspend () -> Unit,
    private val isAnythingPlaying: () -> Boolean,
    /** Plays or tries to (a station that lost the network for a moment): nobody has paused it. */
    private val isWanted: () -> Boolean,
    /** Of whichever player is heard now. */
    private val setVolume: (Float) -> Unit
) {
    private var job: Job? = null
    private var ringtone: Ringtone? = null

    /** The volume is being raised: nothing else may change it. */
    @Volatile
    var isFading = false
        private set

    /** The alarm playing now. */
    private var active: AlarmConfig? = null
    /** Media volume before the alarm and the one it set, to put back afterwards. */
    private var volumeBefore: Pair<Int, Int>? = null
    private var notifications = 0

    /** [trial]: plays this instead of the saved alarm. */
    fun start(trial: AlarmConfig? = null) {
        AlarmScheduler.cancelSnooze(service)
        showInForeground()
        play(trial)
    }

    fun release() {
        job?.cancel()
        ringtone?.stop()
        setRinging(false)
    }

    private fun setRinging(ringing: Boolean) = PlaybackEngineBridge.updateSnapshot { it.copy(alarmRinging = ringing) }

    private fun raiseMediaVolume(percent: Int) {
        val am = service.getSystemService(AudioManager::class.java) ?: return
        quietly {
            val current = am.getStreamVolume(AudioManager.STREAM_MUSIC)
            val index = AlarmConfig.volumeIndex(percent, current, am.getStreamMaxVolume(AudioManager.STREAM_MUSIC)) ?: return
            am.setStreamVolume(AudioManager.STREAM_MUSIC, index, 0)
            volumeBefore = current to index
        }
    }

    /** Unless it was changed by hand in the meantime. */
    private fun restoreMediaVolume() {
        val (before, set) = volumeBefore ?: return
        volumeBefore = null
        val am = service.getSystemService(AudioManager::class.java) ?: return
        quietly { if (am.getStreamVolume(AudioManager.STREAM_MUSIC) == set) am.setStreamVolume(AudioManager.STREAM_MUSIC, before, 0) }
    }

    private fun serviceAction(requestCode: Int, action: String): PendingIntent = PendingIntent.getService(
        service,
        requestCode,
        Intent(service, RadioMediaService::class.java).setAction(action),
        PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
    )

    /** [ringing]: with "Drzemka"; otherwise it only waits to ring again. */
    private fun notification(text: String, ringing: Boolean = true): Notification {
        val nm = service.getSystemService(android.app.NotificationManager::class.java)
        nm?.createNotificationChannel(
            NotificationChannel(CHANNEL_ID, "Budzik", android.app.NotificationManager.IMPORTANCE_HIGH)
        )
        val open = PendingIntent.getActivity(
            service,
            44,
            Intent(service, pl.radiodrive.app.MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val builder = NotificationCompat.Builder(service, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_widget_play)
            .setContentTitle("Budzik 3DAC")
            .setContentText(text)
            .setCategory(NotificationCompat.CATEGORY_ALARM)
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setContentIntent(open)
            // the alarm is heard already; the first one still pops up
            .setSilent(notifications++ > 0)
            .setOngoing(true)
        if (ringing) {
            builder.addAction(0, active?.let { "Drzemka ${it.snoozeMin} min" } ?: "Drzemka", serviceAction(46, AlarmScheduler.ACTION_ALARM_SNOOZE))
        }
        return builder
            .addAction(0, if (ringing) "Zatrzymaj" else "Wyłącz budzik", serviceAction(43, AlarmScheduler.ACTION_ALARM_STOP))
            .build()
    }

    private fun show(notification: Notification) {
        quietly { service.getSystemService(android.app.NotificationManager::class.java)?.notify(NOTIFICATION_ID, notification) }
    }

    private fun showInForeground() {
        notifications = 0
        quietly {
            ServiceCompat.startForeground(
                service,
                NOTIFICATION_ID,
                notification("Dzień dobry! Włączam muzykę…"),
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                    ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PLAYBACK
                } else 0
            )
        }
    }

    /**
     * Starts the configured alarm source with a gradual fade-in. If nothing is audible after 25 s
     * (no network, station down) it falls back to the offline library, and finally to the system alarm sound.
     */
    private fun play(trial: AlarmConfig?) {
        job?.cancel()
        ringtone?.stop()
        ringtone = null
        // quiet from the very first sound
        isFading = true
        job = scope.launch {
            val config = trial ?: app.preferencesRepository.alarmFlow.first()
            active = config
            restoreMediaVolume()
            raiseMediaVolume(config.volumePercent)
            setRinging(true)
            withTimeoutOrNull(5_000L) { while (stations().isEmpty()) delay(100L) }
            val fadeSec = config.fadeInSec
            isFading = fadeSec > 0
            setVolume(if (fadeSec > 0) FADE_FROM else 1f)
            when (config.source) {
                AlarmSource.LAST_STATION -> playLastStation()
                AlarmSource.STATION ->
                    stations().firstOrNull { it.id == config.stationId }?.let { player.playStation(it) } ?: playLastStation()
                AlarmSource.PLAYLIST -> {
                    val playlist = app.preferencesRepository.playlistsFlow.first().firstOrNull { it.id == config.playlistId }
                    val folders = ensureMusicLibraryLoaded()
                    val tracks = playlist?.let {
                        PlaylistCodec.resolve(it.entries, OfflineLibraryOrganizer.allTracks(folders))
                    }.orEmpty()
                    if (tracks.isNotEmpty()) player.playOfflineQueue(playlist?.name ?: "Budzik", tracks, 0) else playLastStation()
                }
                AlarmSource.RESUME -> resume()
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
            val controls = launch { keepControlsShown() }
            if (fadeSec > 0) {
                val steps = fadeSec * 4
                for (i in 1..steps) {
                    if (!isFading) break
                    setVolume(FADE_FROM + (1f - FADE_FROM) * i / steps)
                    delay(250L)
                }
            }
            isFading = false
            setVolume(1f)
            controls.join()
        }
    }

    private suspend fun playLastStation() {
        lastStation()?.let(player::playStation)
    }

    /**
     * "Drzemka" and "Zatrzymaj" stay until the music is paused, at most [CONTROLS_MS]. The player's
     * own notification replaces the first one when it takes over, so it is shown again.
     */
    private suspend fun keepControlsShown() {
        var silentFor = 0
        var elapsed = 0L
        while (elapsed < CONTROLS_MS && silentFor < 3) {
            delay(2_000L)
            elapsed += 2_000L
            silentFor = if (isWanted()) 0 else silentFor + 1
            if (elapsed <= 6_000L) show(notification("Dzień dobry! Budzik gra."))
        }
        if (silentFor > 0) restoreMediaVolume()
        finish()
    }

    /** The alarm is over; what plays, plays on. */
    private fun finish() {
        setRinging(false)
        active = null
        volumeBefore = null
        NotificationManagerCompat.from(service).cancel(NOTIFICATION_ID)
    }

    /** The UI normally fills the library cache; when the alarm cold-starts the process, read it from the DB. */
    private suspend fun ensureMusicLibraryLoaded(): List<OfflineFolder> {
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
        val uri = RingtoneManager.getActualDefaultRingtoneUri(service, RingtoneManager.TYPE_ALARM)
            ?: RingtoneManager.getDefaultUri(RingtoneManager.TYPE_NOTIFICATION)
            ?: return finish()
        ringtone?.stop()
        ringtone = RingtoneManager.getRingtone(service, uri)?.apply {
            audioAttributes = AudioAttributes.Builder()
                .setUsage(AudioAttributes.USAGE_ALARM)
                .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                .build()
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) isLooping = true
            play()
        }
        show(notification("Brak sieci i muzyki offline – dzwonek systemowy."))
        val playing = ringtone
        scope.launch {
            delay(5 * 60_000L)
            if (ringtone !== playing) return@launch
            ringtone?.stop()
            ringtone = null
            restoreMediaVolume()
            finish()
        }
    }

    /** "Zatrzymaj": also when the station is still connecting, and while it waits after "Drzemka". */
    fun stop() {
        AlarmScheduler.cancelSnooze(service)
        silence()
    }

    /** "Drzemka": silence now, the same again in a few minutes. */
    fun snooze() {
        val minutes = (active ?: AlarmConfig()).snoozeMin
        val at = System.currentTimeMillis() + minutes * 60_000L
        silence()
        AlarmScheduler.snooze(service, at)
        val time = SimpleDateFormat("HH:mm", Locale.ROOT).format(Date(at))
        show(notification("Drzemka do $time", ringing = false))
        PlaybackEngineBridge.postUserMessage("Drzemka: budzik zagra o $time.")
    }

    private fun silence() {
        job?.cancel()
        ringtone?.stop()
        ringtone = null
        player.pausePlayback()
        isFading = false
        setVolume(1f)
        restoreMediaVolume()
        finish()
        ServiceCompat.stopForeground(service, ServiceCompat.STOP_FOREGROUND_REMOVE)
    }

    companion object {
        /** The volume a fade-in starts from. */
        const val FADE_FROM = 0.05f
        private const val CHANNEL_ID = "alarm"
        private const val NOTIFICATION_ID = 4107
        private const val CONTROLS_MS = 30 * 60_000L
    }
}
