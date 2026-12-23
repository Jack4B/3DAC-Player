package pl.radiodrive.app.audio

import android.app.PendingIntent
import android.bluetooth.BluetoothA2dp
import android.bluetooth.BluetoothProfile
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.Build
import android.os.Handler
import android.os.Looper
import androidx.annotation.OptIn
import androidx.core.app.ServiceCompat
import androidx.core.content.ContextCompat
import androidx.media3.common.util.UnstableApi
import androidx.media3.session.MediaLibraryService
import androidx.media3.session.MediaSession
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.launch
import pl.radiodrive.app.LaunchActions
import pl.radiodrive.app.RadioDriveApp
import pl.radiodrive.app.alarm.AlarmScheduler
import pl.radiodrive.app.audio.playback.PlaybackParts
import pl.radiodrive.app.audio.youtube.YouTubeAudioEngine
import pl.radiodrive.app.data.DefaultStations
import pl.radiodrive.app.data.Place
import pl.radiodrive.app.model.Audiobook
import pl.radiodrive.app.model.OfflineFolder
import pl.radiodrive.app.model.OfflineTrack
import pl.radiodrive.app.model.PlaybackSource
import pl.radiodrive.app.model.RadioStation
import pl.radiodrive.app.model.RepeatModeOption
import pl.radiodrive.app.util.quietly

/**
 * The playback service. What it does is in its [parts]; here is only what Android and the app
 * ask it for, and the order in which it starts and ends.
 */
@OptIn(UnstableApi::class)
class RadioMediaService : MediaLibraryService(), ServiceCommandReceiver {

    private lateinit var parts: PlaybackParts

    private val bluetoothReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            if (intent?.action == BluetoothA2dp.ACTION_CONNECTION_STATE_CHANGED) {
                val state = intent.getIntExtra(BluetoothProfile.EXTRA_STATE, BluetoothProfile.STATE_DISCONNECTED)
                if (state == BluetoothProfile.STATE_CONNECTED) {
                    if (parts.settings.bluetoothAutoPlay) parts.transport.resumeIfSilent()
                } else if (state == BluetoothProfile.STATE_DISCONNECTED) {
                    parts.books.saveAutoParkingSnapshotIfAudiobook()
                }
            }
        }
    }

    private val unlockReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) = PlaybackEngineBridge.touched()
    }

    override fun onCreate() {
        super.onCreate()
        parts = PlaybackParts(
            this, application as RadioDriveApp, Handler(Looper.getMainLooper()), CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
        )
        PlaybackEngineBridge.commandReceiver = this
        YouTubeAudioEngine.init(this)
        parts.createPlayers()

        val sessionActivity = PendingIntent.getActivity(
            this,
            0,
            LaunchActions.openPlayer(this),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        parts.mediaSession = MediaLibrarySession.Builder(this, parts.radio.player, parts.sessionCallback)
            .setSessionActivity(sessionActivity)
            .setMediaButtonPreferences(parts.outside.currentSessionButtons)
            .build()
        parts.outside.observeSessionButtons()

        parts.sound.start()
        observePreferences()
        parts.lastSession.observeAndRestoreLastSession()
        parts.ticker.start()
        parts.outside.observeWidgetState()
        parts.saved.observePlaylists()
        parts.saved.observePodcastsAndExtras()
        quietly {
            val filter = IntentFilter(BluetoothA2dp.ACTION_CONNECTION_STATE_CHANGED)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                registerReceiver(bluetoothReceiver, filter, RECEIVER_EXPORTED)
            } else {
                @Suppress("DEPRECATION")
                registerReceiver(bluetoothReceiver, filter)
            }
        }
        quietly {
            ContextCompat.registerReceiver(this, unlockReceiver, IntentFilter(Intent.ACTION_USER_PRESENT), ContextCompat.RECEIVER_NOT_EXPORTED)
        }
    }

    private fun observePreferences() {
        parts.sound.observeDeviceProfiles()
        parts.scope.launch {
            combine(
                parts.app.preferencesRepository.settingsFlow,
                parts.app.preferencesRepository.customStationsFlow
            ) { settings, customStations ->
                settings to DefaultStations.resolveStations(
                    settings.patron357Url,
                    customStations,
                    settings.hiddenDefaultStationIds
                )
            }.collect { (settings, stations) ->
                val prevSettings = parts.settings
                parts.settings = settings
                if (PlaybackEngineBridge.snapshot.value.activeSource == PlaybackSource.OFFLINE) {
                    parts.queue.applyPlayOrder(settings)
                }

                parts.radio.updateStations(stations, settings.defaultStationId)
                parts.sound.settingsChanged(prevSettings, settings)

                PlaybackEngineBridge.updateSnapshot { snap ->
                    snap.copy(
                        currentStation = parts.radio.current,
                        activeDeviceProfileLabel = parts.sound.activeDeviceLabel,
                        adGuard = snap.adGuard.copy(
                            enabled = settings.adSkipEnabled,
                            action = settings.adSkipAction
                        )
                    )
                }
            }
        }
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            AlarmScheduler.ACTION_ALARM_PLAY -> {
                parts.alarm.start(intent.getStringExtra(AlarmScheduler.EXTRA_CONFIG)?.let(pl.radiodrive.app.alarm.AlarmConfig::decode))
                return START_NOT_STICKY
            }
            AlarmScheduler.ACTION_ALARM_STOP -> {
                parts.alarm.stop()
                return START_NOT_STICKY
            }
            AlarmScheduler.ACTION_ALARM_SNOOZE -> {
                parts.alarm.snooze()
                return START_NOT_STICKY
            }
            ACTION_LISTEN_NEXT -> {
                parts.starter.startListenNextForeground()
                parts.starter.listenNext(pauseIfPlaying = true, onEmpty = {
                    ServiceCompat.stopForeground(this, ServiceCompat.STOP_FOREGROUND_REMOVE)
                    if (!parts.wantsToPlay()) stopSelf(startId)
                })
                return START_NOT_STICKY
            }
        }
        return super.onStartCommand(intent, flags, startId)
    }

    // ---- what the app asks for ----

    override fun playStation(station: RadioStation) = parts.transport.playStation(station)

    override fun playLastStation() = parts.lastSession.playLastStation()

    override fun radioSaveSong() = parts.radio.saveSong()

    override fun radioGoLive() = parts.radio.goLive()

    override fun triggerManualAdSkip() = parts.radio.toggleAdSkip()

    override fun cancelAdSkipAndReturn() = parts.radio.cancelAdSkipAndReturn()

    override fun playOfflineFolder(folder: OfflineFolder, startTrackIndex: Int) = parts.queue.playOfflineFolder(folder, startTrackIndex)

    override fun playOfflineQueue(queueTitle: String, tracks: List<OfflineTrack>, startTrackIndex: Int, startPositionMs: Long) =
        parts.queue.playOfflineQueue(queueTitle, tracks, startTrackIndex, startPositionMs)

    override fun jumpToQueueIndex(index: Int, play: Boolean) = parts.queue.jumpToQueueIndex(index, play)

    override fun enqueueTracks(tracks: List<OfflineTrack>, playNext: Boolean) = parts.queue.enqueueTracks(tracks, playNext)

    override fun removeFromQueue(index: Int, uri: String) = parts.queue.removeFromQueue(index, uri)

    override fun moveInQueue(from: Int, to: Int, uri: String) = parts.queue.moveInQueue(from, to, uri)

    override fun putBackInQueue(track: OfflineTrack, index: Int, position: Int) = parts.queue.putBackInQueue(track, index, position)

    override fun setRepeatMode(mode: RepeatModeOption) = parts.queue.setRepeatMode(mode)

    override fun setShuffle(enabled: Boolean) = parts.queue.setShuffle(enabled)

    override fun playAudiobook(audiobook: Audiobook, chapterIndex: Int, positionMs: Long, applyAutoRewind: Boolean) =
        parts.books.playAudiobook(audiobook, chapterIndex, positionMs, applyAutoRewind)

    override fun resumeLatestAudiobook() = parts.books.resumeLatestAudiobook()

    override fun reloadAudiobookChapters(updated: Audiobook) = parts.books.reloadAudiobookChapters(updated)

    override fun setAudiobookPlaybackSpeed(speed: Float) = parts.books.setAudiobookPlaybackSpeed(speed)

    override fun setAudiobookAudioFx(skipSilence: Boolean, loudnessGainDb: Int) = parts.books.setAudiobookAudioFx(skipSilence, loudnessGainDb)

    override fun addEpisodeBookmark(note: String) = parts.episodes.addBookmark(note)

    override fun toggleListenNext() = parts.starter.toggleListenNext()

    override fun playListenNext() = parts.starter.playListenNext()

    override fun playFromSearch(query: String) = parts.starter.playFromSearch(query)

    override fun resumePlayback() = parts.lastSession.resumePlayback()

    override fun togglePlayPause() = parts.transport.togglePlayPause()

    override fun pausePlayback() = parts.transport.pausePlayback()

    override fun skipNext() = parts.transport.skipNext()

    override fun skipPrevious() = parts.transport.skipPrevious()

    override fun seekTo(positionMs: Long) = parts.transport.seekTo(positionMs)

    override fun seekByDelta(deltaMs: Long) = parts.transport.seekByDelta(deltaMs)

    override fun goToPlace(place: Place) = parts.transport.goToPlace(place)

    override fun cycleAbLoop() = parts.abLoop.cycleAbLoop()

    override fun clearAbLoop() = parts.abLoop.clearAbLoop()

    override fun setSleepTimerMinutes(minutes: Int) = parts.sleepTimer.set(minutes)

    override fun setSleepAtEpisodeChapterEnd(trackUri: String, chapterStartsMs: List<Long>) {
        setSleepTimerMinutes(0) // ends a running countdown
        parts.episodes.sleepAtChapterEnd(trackUri, chapterStartsMs)
        PlaybackEngineBridge.updateSnapshot { it.copy(sleepTimerRemainingSec = SleepTimer.END_OF_EPISODE_CHAPTER) }
    }

    override fun stopAlarm() = parts.alarm.stop()

    override fun snoozeAlarm() = parts.alarm.snooze()

    override fun refreshGpsRoadNoiseTracker() = parts.sound.refreshGpsRoadNoiseTracker()

    override fun stopIfDeleted(deletedTrackUris: Set<String>, deletedAudiobookId: String?) =
        parts.transport.stopIfDeleted(deletedTrackUris, deletedAudiobookId)

    // ---- the end ----

    override fun onGetSession(controllerInfo: MediaSession.ControllerInfo): MediaLibrarySession? = parts.mediaSession

    override fun onTaskRemoved(rootIntent: Intent?) {
        parts.savePlace()
        if (!parts.wantsToPlay()) stopSelf()
    }

    override fun onDestroy() {
        YouTubeAudioEngine.shutdown()
        parts.savePlace()
        parts.listening.flush()
        parts.episodes.deleteFinishedPodcastDownloads(keepCurrent = false)
        parts.sound.stop()
        PlaybackEngineBridge.commandReceiver = null
        parts.outside.showStopped()
        parts.wifi.hold(false)
        quietly { unregisterReceiver(bluetoothReceiver) }
        quietly { unregisterReceiver(unlockReceiver) }
        parts.release()
        super.onDestroy()
    }

    companion object {
        /** "Słuchaj dalej" from a widget, also with the app closed. */
        const val ACTION_LISTEN_NEXT = "pl.radiodrive.app.action.SERVICE_LISTEN_NEXT"
    }
}
