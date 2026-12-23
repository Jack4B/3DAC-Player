package pl.radiodrive.app.audio

import android.app.NotificationChannel
import android.app.PendingIntent
import android.bluetooth.BluetoothA2dp
import android.bluetooth.BluetoothProfile
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.ServiceInfo
import android.media.AudioDeviceCallback
import android.media.AudioDeviceInfo
import android.media.AudioManager
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.net.wifi.WifiManager
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.util.Log
import android.widget.Toast
import androidx.annotation.OptIn
import androidx.core.app.NotificationCompat
import androidx.core.app.ServiceCompat
import androidx.core.content.ContextCompat
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.PlaybackException
import androidx.media3.common.PlaybackParameters
import androidx.media3.common.Player
import androidx.media3.common.Tracks
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.DefaultDataSource
import androidx.media3.exoplayer.DefaultLoadControl
import androidx.media3.exoplayer.DefaultRenderersFactory
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.analytics.AnalyticsListener
import androidx.media3.exoplayer.audio.AudioSink
import androidx.media3.exoplayer.audio.DefaultAudioSink
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import androidx.media3.extractor.DefaultExtractorsFactory
import androidx.media3.session.CommandButton
import androidx.media3.session.DefaultMediaNotificationProvider
import androidx.media3.session.MediaLibraryService
import androidx.media3.session.MediaSession
import java.util.Locale
import kotlin.math.abs
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import pl.radiodrive.app.LaunchActions
import pl.radiodrive.app.R
import pl.radiodrive.app.RadioDriveApp
import pl.radiodrive.app.alarm.AlarmScheduler
import pl.radiodrive.app.audio.youtube.SchemeRoutingDataSource
import pl.radiodrive.app.audio.youtube.YouTubeAudioEngine
import pl.radiodrive.app.audio.youtube.YouTubeAwareLoadControl
import pl.radiodrive.app.data.AudiobookSeries
import pl.radiodrive.app.data.AutoEq
import pl.radiodrive.app.data.BookPosition
import pl.radiodrive.app.data.BookmarkExport
import pl.radiodrive.app.data.DefaultStations
import pl.radiodrive.app.data.EpisodeBookmark
import pl.radiodrive.app.data.EpisodeBookmarks
import pl.radiodrive.app.data.EpisodeList
import pl.radiodrive.app.data.EpisodeOrder
import pl.radiodrive.app.data.EpisodeTrouble
import pl.radiodrive.app.data.ExtrasSettings
import pl.radiodrive.app.data.HearingCorrection
import pl.radiodrive.app.data.ListenNext
import pl.radiodrive.app.data.OfflineLibraryOrganizer
import pl.radiodrive.app.data.ParametricEq
import pl.radiodrive.app.data.Place
import pl.radiodrive.app.data.PodcastCodec
import pl.radiodrive.app.data.PodcastEpisode
import pl.radiodrive.app.data.PodcastGroups
import pl.radiodrive.app.data.PodcastResume
import pl.radiodrive.app.data.PodcastSubscription
import pl.radiodrive.app.data.QueuedEpisode
import pl.radiodrive.app.data.RecentKind
import pl.radiodrive.app.data.RecentPlay
import pl.radiodrive.app.data.SalonMode
import pl.radiodrive.app.data.SmartPlaylists
import pl.radiodrive.app.data.UserPlaylist
import pl.radiodrive.app.model.AppSettings
import pl.radiodrive.app.model.Audiobook
import pl.radiodrive.app.model.DeviceAudioProfile
import pl.radiodrive.app.model.LastSessionState
import pl.radiodrive.app.model.OfflineFolder
import pl.radiodrive.app.model.OfflineTrack
import pl.radiodrive.app.model.PlaybackSource
import pl.radiodrive.app.model.RadioStation
import pl.radiodrive.app.model.RepeatModeOption
import pl.radiodrive.app.util.AppLog
import pl.radiodrive.app.util.TimeFormatters
import pl.radiodrive.app.util.quietly
import pl.radiodrive.app.widget.ListenNextTileService
import pl.radiodrive.app.widget.PlaybackTileService
import pl.radiodrive.app.widget.PlayerWidgetProvider
import pl.radiodrive.app.widget.SalonTileService
import pl.radiodrive.app.widget.WidgetArtwork

@OptIn(UnstableApi::class)
class RadioMediaService : MediaLibraryService(), ServiceCommandReceiver {

    private val mainHandler = Handler(Looper.getMainLooper())
    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

    private lateinit var app: RadioDriveApp
    private lateinit var radio: RadioPlayback
    private val radioPlayer: ExoPlayer get() = radio.player
    private lateinit var localPlayer: ExoPlayer
    private var mediaLibrarySession: MediaLibrarySession? = null
    private var wifiLock: WifiManager.WifiLock? = null
    private val radioDsp = AudioDspController()
    private val localDsp = AudioDspController()
    private val audiophileProcessor = SonoraAudiophileProcessor()
    /** Mirrors [audiophileProcessor] for the tail player of a true crossfade, so the fade-out sounds the same. */
    private val crossfadeTailProcessor = SonoraAudiophileProcessor()
    private lateinit var crossfadeTailPlayer: ExoPlayer
    private lateinit var trueCrossfade: TrueCrossfadeController
    private val mediaItems by lazy { LibraryMediaItems(this) }
    private val radioAudiophileProcessor = SonoraAudiophileProcessor()

    private val bluetoothReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            if (intent?.action == BluetoothA2dp.ACTION_CONNECTION_STATE_CHANGED) {
                val state = intent.getIntExtra(BluetoothProfile.EXTRA_STATE, BluetoothProfile.STATE_DISCONNECTED)
                if (state == BluetoothProfile.STATE_CONNECTED) {
                    if (currentSettings.bluetoothAutoPlay) resumeIfSilent()
                } else if (state == BluetoothProfile.STATE_DISCONNECTED) {
                    saveAutoParkingSnapshotIfAudiobook()
                }
            }
        }
    }

    private val unlockReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) = PlaybackEngineBridge.touched()
    }

    private var lastAutoParkingBookmarkMs: Long = 0L

    private fun saveAutoParkingSnapshotIfAudiobook() {
        if (!currentSettings.autoParkingBookmarkEnabled) return
        if (PlaybackEngineBridge.snapshot.value.activeSource != PlaybackSource.AUDIOBOOK) return
        val now = System.currentTimeMillis()
        if (now - lastAutoParkingBookmarkMs < 60_000L) return
        lastAutoParkingBookmarkMs = now
        addBookmarkAtCurrentPosition("Postój (Bluetooth)")
    }

    /** Adds a bookmark at the current audiobook position (notification / car button, parking). */
    private fun addBookmarkAtCurrentPosition(note: String) {
        if (PlaybackEngineBridge.snapshot.value.activeSource != PlaybackSource.AUDIOBOOK) return
        val book = currentAudiobook ?: return
        val chIdx = localPlayer.currentMediaItemIndex.coerceIn(0, book.chapters.lastIndex.coerceAtLeast(0))
        val posMs = localPlayer.currentPosition.coerceAtLeast(0L)
        val chTitle = book.chapters.getOrNull(chIdx)?.title ?: "Rozdział ${chIdx + 1}"
        persistCurrentAudiobookProgress(force = true)

        serviceScope.launch(Dispatchers.IO) {
            app.libraryDatabase.addAudiobookBookmark(
                audiobookId = book.id,
                chapterIndex = chIdx,
                chapterTitle = chTitle,
                positionMs = posMs,
                note = note
            )
            val refreshed = app.libraryDatabase.loadAudiobooks(
                app.preferencesRepository.audiobookFolderUrisFlow.first()
            )
            PlaybackEngineBridge.updateCachedAudiobooks(refreshed)
            refreshed.firstOrNull { it.id == book.id }?.let { updated ->
                currentAudiobook = updated
                PlaybackEngineBridge.updateSnapshot { it.copy(currentAudiobook = updated) }
            }
        }
    }

    private var currentSettings: AppSettings = AppSettings()
    private var currentFolder: OfflineFolder? = null
    private var currentOfflineQueue: List<OfflineTrack> = emptyList()
    private var currentQueueTitle: String = ""
    private var currentAudiobook: Audiobook? = null
    private var currentAudiobookSpeed: Float = 1.0f
    private var currentSkipSilence: Boolean = false
    private var currentLoudnessGainDb: Int = 0

    private var progressJob: Job? = null
    /** Something moved while nothing played: the position on the screen must follow at once. */
    private val progressWake = Channel<Unit>(Channel.CONFLATED)
    private var lastPersistedBookPosMs = -1L
    private var lastPersistedBookChapter = -1
    private var lastPersistedSessionKey: String = ""
    private var hasUserInitiatedPlayback = false
    private var hasRestoredLastSession = false
    /** The restored episode has not played yet: closing the app must not count as listening to it. */
    private var restoredEpisodeWaits = false

    private var abLoopStartMs: Long? = null
    private var abLoopEndMs: Long? = null

    private var activeDeviceKey: String = "SPEAKER"
    private var activeDeviceLabel: String = "Głośnik telefonu"
    private var savedDeviceProfiles: Map<String, DeviceAudioProfile> = emptyMap()
    private var isApplyingDeviceProfile = false
    private var lastSystemVolumeFraction: Double = 1.0
    private var audioManager: AudioManager? = null

    private val roadSpeed by lazy { RoadSpeedTracker(this) { applyEffectiveDspForActiveSource() } }

    private fun updateGpsRoadNoiseTracker() =
        roadSpeed.update(shouldListen = currentSettings.roadNoiseDspEnabled && !currentSettings.bitPerfectDirect)

    private val salonWatch = SalonWatch(this) { audioManager }
    private val places by lazy {
        PlaceTracker(app, { currentExtras }, { readSystemMusicVolumeFraction(audioManager) }, { activeDeviceKey })
    }
    private val skippedSilence = SkippedSilenceMeter()
    private val listening: ListeningRecorder by lazy { ListeningRecorder(app, localPlayer, skippedSilence, episodes) { currentOfflineQueue } }

    private val sleepTimer: SleepTimerControl = SleepTimerControl(this, serviceScope, object : SleepTimerControl.Host {
        override val player get() = localPlayer
        override val radio get() = this@RadioMediaService.radio
        override val episodes get() = this@RadioMediaService.episodes
        override val settings get() = currentSettings
        override fun saveBookProgress() = persistCurrentAudiobookProgress(force = true)
        override fun beforeStop() = places.stoppedByApp()
    })

    private val sessionCallback: LibrarySessionCallback = LibrarySessionCallback(object : LibrarySessionCallback.Host {
        override val library get() = this@RadioMediaService.library
        override val buttons get() = currentSessionButtons
        override val handler get() = mainHandler
        override fun pressButton(action: String) = handleSessionButton(action)
        override fun resumePlayback() = this@RadioMediaService.resumePlayback()
        override fun resumeIfSilent() = this@RadioMediaService.resumeIfSilent()
        override fun play(mediaId: String) = startPlaybackForMediaId(mediaId)
    })

    private val audioDeviceCallback = object : AudioDeviceCallback() {
        override fun onAudioDevicesAdded(addedDevices: Array<out AudioDeviceInfo>?) {
            mainHandler.post { handleAudioOutputDeviceChanged() }
        }

        override fun onAudioDevicesRemoved(removedDevices: Array<out AudioDeviceInfo>?) {
            mainHandler.post { handleAudioOutputDeviceChanged() }
        }
    }

    override fun onCreate() {
        super.onCreate()
        app = application as RadioDriveApp
        PlaybackEngineBridge.commandReceiver = this
        YouTubeAudioEngine.init(this)

        val audioAttributes = AudioAttributes.Builder()
            .setUsage(C.USAGE_MEDIA)
            .setContentType(C.AUDIO_CONTENT_TYPE_MUSIC)
            .build()

        radio = RadioPlayback(this, audioAttributes, radioAudiophileProcessor, radioHost)

        // Flagship Hi-Res FLAC + Audiobook RenderersFactory:
        // - AudiophileHiResAudioSink intercepts 24-bit/32-bit/Float FLAC directly (bypassing Media3's
        //   DefaultAudioSink audioProcessorChain skip!) so 64-bit DSP + Live FLAC Auditor ALWAYS run
        //   with ZERO 16-bit truncation!
        // - AudiophileAudioProcessorChain handles 16-bit PCM (MP3/AAC/16-bit FLAC/Audiobooks with speed & skip-silence).
        val localAudiophileRenderersFactory = object : DefaultRenderersFactory(this) {
            override fun buildAudioSink(
                context: Context,
                enableFloatOutput: Boolean,
                enableAudioTrackPlaybackParams: Boolean
            ): AudioSink {
                val delegate = DefaultAudioSink.Builder(context)
                    .setEnableFloatOutput(true)
                    .setEnableAudioOutputPlaybackParameters(false)
                    .setAudioProcessorChain(AudiophileAudioProcessorChain(audiophileProcessor, silenceMeter = skippedSilence))
                    .build()
                return AudiophileHiResAudioSink(delegate, audiophileProcessor)
            }
        }.setExtensionRendererMode(DefaultRenderersFactory.EXTENSION_RENDERER_MODE_PREFER)

        // Files start at once; YouTube episodes get their own start / after-stall thresholds.
        val hiResLocalLoadControl = YouTubeAwareLoadControl(
            DefaultLoadControl.Builder()
                .setBufferDurationsMs(20_000, 60_000, 1_000, 2_500)
                .setPrioritizeTimeOverSizeThresholds(false)
                .build(),
            youTubeActive = { episodes.youTubeBuffering }
        )

        // ytaudio:// (YouTube channels) is the PCM of YouTube's own player, piped in as WAV;
        // everything else goes through the usual file / content / http sources.
        val localSourceFactory = DefaultMediaSourceFactory(
            SchemeRoutingDataSource.Factory(DefaultDataSource.Factory(this)),
            // files without a seek table (raw AAC, some MP3) can still be moved in, and divided into parts
            DefaultExtractorsFactory().setConstantBitrateSeekingEnabled(true)
        )
        localPlayer = ExoPlayer.Builder(this, localAudiophileRenderersFactory)
            .setMediaSourceFactory(localSourceFactory)
            .setLoadControl(hiResLocalLoadControl)
            .setAudioAttributes(audioAttributes, true)
            .setHandleAudioBecomingNoisy(true)
            .setWakeMode(C.WAKE_MODE_LOCAL)
            .build()
        localPlayer.addListener(localPlayerListener)
        localPlayer.addAnalyticsListener(object : AnalyticsListener {
            private var lastLogMs = 0L
            private var count = 0

            override fun onAudioUnderrun(
                eventTime: AnalyticsListener.EventTime,
                bufferSize: Int,
                bufferSizeMs: Long,
                elapsedSinceLastFeedMs: Long
            ) {
                // The sound card ran dry (heard as a crackle): note it for "Zgłoś problem".
                count++
                val now = SystemClock.elapsedRealtime()
                if (now - lastLogMs < 10_000L) return
                lastLogMs = now
                val track = currentOfflineQueue.getOrNull(localPlayer.currentMediaItemIndex)
                val what = if (episodes.isYouTubeTrack(track)) "YouTube" else "lokalne"
                AppLog.w("Player", "przerwa w wyjściu audio ($what): $count×, bufor $bufferSizeMs ms, ${elapsedSinceLastFeedMs} ms bez danych")
                count = 0
            }
        })

        // Second local player for true crossfades: same DSP, no audio focus of its own.
        val crossfadeRenderersFactory = object : DefaultRenderersFactory(this) {
            override fun buildAudioSink(
                context: Context,
                enableFloatOutput: Boolean,
                enableAudioTrackPlaybackParams: Boolean
            ): AudioSink {
                val delegate = DefaultAudioSink.Builder(context)
                    .setEnableFloatOutput(true)
                    .setEnableAudioOutputPlaybackParameters(false)
                    .setAudioProcessorChain(AudiophileAudioProcessorChain(crossfadeTailProcessor))
                    .build()
                return AudiophileHiResAudioSink(delegate, crossfadeTailProcessor)
            }
        }.setExtensionRendererMode(DefaultRenderersFactory.EXTENSION_RENDERER_MODE_PREFER)
        crossfadeTailPlayer = ExoPlayer.Builder(this, crossfadeRenderersFactory)
            .setAudioAttributes(audioAttributes, false)
            .setHandleAudioBecomingNoisy(false)
            .setWakeMode(C.WAKE_MODE_LOCAL)
            .build()
        trueCrossfade = TrueCrossfadeController(localPlayer, crossfadeTailPlayer, mainHandler, audiophileProcessor, crossfadeTailProcessor)

        initWifiLock()

        val sessionActivity = PendingIntent.getActivity(
            this,
            0,
            LaunchActions.openPlayer(this),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        mediaLibrarySession = MediaLibrarySession.Builder(this, radioPlayer, sessionCallback)
            .setSessionActivity(sessionActivity)
            .setMediaButtonPreferences(currentSessionButtons)
            .build()
        observeSessionButtons()

        audiophileProcessor.dspCore.onSpectrumFrame = { bands ->
            if (PlaybackEngineBridge.snapshot.value.activeSource != PlaybackSource.RADIO) {
                spectrumPacer.offer(bands)
            }
        }
        audiophileProcessor.dspCore.onMasteringTelemetry = { telemetry ->
            if (PlaybackEngineBridge.snapshot.value.activeSource != PlaybackSource.RADIO) {
                PlaybackEngineBridge.updateMasteringTelemetry(telemetry)
            }
        }
        radioAudiophileProcessor.dspCore.onSpectrumFrame = { bands ->
            if (PlaybackEngineBridge.snapshot.value.activeSource == PlaybackSource.RADIO) {
                spectrumPacer.offer(bands)
            }
        }
        radioAudiophileProcessor.dspCore.onMasteringTelemetry = { telemetry ->
            if (PlaybackEngineBridge.snapshot.value.activeSource == PlaybackSource.RADIO) {
                PlaybackEngineBridge.updateMasteringTelemetry(telemetry)
            }
        }

        audioManager = getSystemService(Context.AUDIO_SERVICE) as? AudioManager
        val (initKey, initLabel) = detectActiveAudioDeviceIdentity(audioManager)
        activeDeviceKey = initKey
        activeDeviceLabel = initLabel
        PlaybackEngineBridge.updateSnapshot { it.copy(activeDeviceProfileLabel = initLabel, activeDeviceKey = initKey) }
        quietly { audioManager?.registerAudioDeviceCallback(audioDeviceCallback, mainHandler) }

        observePreferences()
        observeAndRestoreLastSession()
        startProgressTicker()
        observeWidgetState()
        observePlaylists()
        observePodcastsAndExtras()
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

    private fun applyLoudnessGain(gainDb: Int) {
        currentLoudnessGainDb = gainDb.coerceIn(0, 9)
        localDsp.attachToSession(localPlayer.audioSessionId)
        localDsp.updateLoudnessGain(currentLoudnessGainDb)
    }

    private fun initWifiLock() {
        val wm = applicationContext.getSystemService(Context.WIFI_SERVICE) as? WifiManager ?: return
        val lockMode = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            WifiManager.WIFI_MODE_FULL_LOW_LATENCY
        } else {
            @Suppress("DEPRECATION")
            WifiManager.WIFI_MODE_FULL_HIGH_PERF
        }
        wifiLock = wm.createWifiLock(lockMode, "3DACPlayer:StreamWifiLock").apply {
            setReferenceCounted(false)
        }
    }

    private fun updateWifiLock(shouldHold: Boolean) {
        val lock = wifiLock ?: return
        quietly {
            if (shouldHold && !lock.isHeld) lock.acquire()
            else if (!shouldHold && lock.isHeld) lock.release()
        }
    }

    private fun observePreferences() {
        serviceScope.launch {
            app.preferencesRepository.deviceProfilesFlow.collect { map ->
                savedDeviceProfiles = map
            }
        }
        serviceScope.launch {
            combine(
                app.preferencesRepository.settingsFlow,
                app.preferencesRepository.customStationsFlow
            ) { settings, customStations ->
                settings to DefaultStations.resolveStations(
                    settings.patron357Url,
                    customStations,
                    settings.hiddenDefaultStationIds
                )
            }.collect { (settings, stations) ->
                val prevSettings = currentSettings
                currentSettings = settings
                if (PlaybackEngineBridge.snapshot.value.activeSource == PlaybackSource.OFFLINE) {
                    applyPlayOrder(settings)
                }

                radio.updateStations(stations, settings.defaultStationId)

                applyEffectiveDspForActiveSource()
                updateGpsRoadNoiseTracker()

                // Auto-save DSP profile for the active output device when user tweaks DSP settings
                if (settings.perDeviceAudioProfilesEnabled && !isApplyingDeviceProfile && hasDspSettingsChanged(prevSettings, settings)) {
                    val profile = buildDeviceProfileFromSettings(activeDeviceKey, activeDeviceLabel, settings)
                    serviceScope.launch(Dispatchers.IO) {
                        app.preferencesRepository.saveDeviceAudioProfile(profile)
                    }
                }

                PlaybackEngineBridge.updateSnapshot { snap ->
                    snap.copy(
                        currentStation = radio.current,
                        activeDeviceProfileLabel = activeDeviceLabel,
                        adGuard = snap.adGuard.copy(
                            enabled = settings.adSkipEnabled,
                            action = settings.adSkipAction
                        )
                    )
                }
            }
        }
    }

    private fun handleAudioOutputDeviceChanged() {
        val (newKey, newLabel) = detectActiveAudioDeviceIdentity(audioManager)
        if (newKey == activeDeviceKey) return
        activeDeviceKey = newKey
        activeDeviceLabel = newLabel
        PlaybackEngineBridge.updateSnapshot { it.copy(activeDeviceProfileLabel = newLabel, activeDeviceKey = newKey) }
        // The AutoEQ correction follows the headphones that are actually playing.
        if (currentExtras.autoEqByDevice.isNotEmpty() || currentExtras.salon.enabled) applyEffectiveDspForActiveSource()

        if (!currentSettings.perDeviceAudioProfilesEnabled) return
        val saved = savedDeviceProfiles[newKey] ?: return
        serviceScope.launch {
            isApplyingDeviceProfile = true
            try {
                app.preferencesRepository.applyDeviceAudioProfileToSettings(saved)
            } finally {
                delay(250L)
                isApplyingDeviceProfile = false
            }
        }
    }

    override fun refreshGpsRoadNoiseTracker() {
        updateGpsRoadNoiseTracker()
        applyEffectiveDspForActiveSource()
    }

    override fun stopIfDeleted(deletedTrackUris: Set<String>, deletedAudiobookId: String?) {
        val snap = PlaybackEngineBridge.snapshot.value
        val activeTrackDeleted = snap.activeSource == PlaybackSource.OFFLINE &&
            snap.currentTrack?.uriString in deletedTrackUris
        val activeBookDeleted = snap.activeSource == PlaybackSource.AUDIOBOOK &&
            deletedAudiobookId != null &&
            snap.currentAudiobook?.id == deletedAudiobookId

        if (activeTrackDeleted || activeBookDeleted) {
            localPlayer.stop()
            localPlayer.clearMediaItems()
            clearAbLoop()
            clearSpectrum()
            PlaybackEngineBridge.clearMasteringTelemetry()
            if (activeTrackDeleted) {
                currentOfflineQueue = emptyList()
                currentQueueTitle = ""
            }
            if (activeBookDeleted) {
                currentAudiobook = null
            }
            PlaybackEngineBridge.updateSnapshot {
                it.copy(
                    isPlaying = false,
                    isBuffering = false,
                    currentTrack = if (activeTrackDeleted) null else it.currentTrack,
                    currentQueueTracks = if (activeTrackDeleted) emptyList() else it.currentQueueTracks,
                    currentAudiobook = if (activeBookDeleted) null else it.currentAudiobook,
                    positionMs = 0L,
                    durationMs = 0L
                )
            }
        } else if (snap.activeSource == PlaybackSource.OFFLINE && deletedTrackUris.isNotEmpty() && currentOfflineQueue.isNotEmpty()) {
            // Remove deleted items from in-memory queue metadata
            val remaining = currentOfflineQueue.filter { it.uriString !in deletedTrackUris }
            if (remaining.size != currentOfflineQueue.size) {
                currentOfflineQueue = remaining
                PlaybackEngineBridge.updateSnapshot { it.copy(currentQueueTracks = remaining) }
            }
        }
    }

    /**
     * Restores the exact last listening state (Radio station, Offline FLAC/MP3 track + position,
     * or Audiobook chapter + position) on cold app launch so the user picks up right where they left off.
     */
    private fun observeAndRestoreLastSession() {
        serviceScope.launch {
            combine(
                app.preferencesRepository.lastSessionFlow,
                PlaybackEngineBridge.cachedFolders,
                PlaybackEngineBridge.cachedAudiobooks
            ) { session, folders, books ->
                Triple(session, folders, books)
            }.collect { (session, folders, books) ->
                if (hasRestoredLastSession || hasUserInitiatedPlayback) return@collect
                if (session == null) return@collect
                val settings = app.preferencesRepository.settingsFlow.first()
                if (!settings.resumeLastSessionOnStart) {
                    hasRestoredLastSession = true
                    return@collect
                }

                when (session.source) {
                    PlaybackSource.RADIO -> {
                        val st = radio.stations.firstOrNull { it.id == session.stationId }
                            ?: radio.stations.firstOrNull() ?: return@collect
                        hasRestoredLastSession = true
                        radio.current = st
                        PlaybackEngineBridge.updateSnapshot { snap ->
                            snap.copy(
                                activeSource = PlaybackSource.RADIO,
                                currentStation = st,
                                liveTitle = st.name,
                                liveSubtitle = st.subtitle,
                                liveArtworkPath = st.faviconUrl
                            )
                        }
                        if (settings.autoPlayOnStartup) {
                            playStation(st)
                        }
                    }
                    PlaybackSource.OFFLINE -> {
                        if (PodcastCodec.isEpisodeUrl(session.trackUri)) {
                            restoreEpisode(session, settings)
                            return@collect
                        }
                        if (folders.isEmpty()) return@collect // Wait for SQLite cache load (<15ms)
                        val allTracks = OfflineLibraryOrganizer.allTracks(folders)
                        val targetTrack = allTracks.firstOrNull { it.uriString == session.trackUri }
                            ?: return@collect
                        hasRestoredLastSession = true

                        val sameAlbum = if (targetTrack.album.isNotBlank()) {
                            allTracks.filter { it.album.equals(targetTrack.album, ignoreCase = true) }
                        } else emptyList()
                        val folderTracks = folders.firstOrNull { it.uriString == targetTrack.folderUriString }?.tracks.orEmpty()
                        val queue = when {
                            sameAlbum.size >= 2 && (session.queueTitle.isBlank() || session.queueTitle.equals(targetTrack.album, ignoreCase = true)) -> sameAlbum
                            folderTracks.isNotEmpty() -> folderTracks
                            else -> listOf(targetTrack)
                        }
                        val safeIdx = queue.indexOfFirst { it.uriString == targetTrack.uriString }.coerceAtLeast(0)
                        val safePos = session.positionMs.coerceIn(0L, targetTrack.durationMs.takeIf { it > 0L } ?: Long.MAX_VALUE)
                        val queueTitle = session.queueTitle.ifBlank { targetTrack.album.ifBlank { targetTrack.folderName } }

                        currentQueueTitle = queueTitle
                        currentOfflineQueue = queue
                        mediaLibrarySession?.player = sessionLocalPlayer
                        PlaybackEngineBridge.updateSnapshot { snap ->
                            snap.copy(
                                activeSource = PlaybackSource.OFFLINE,
                                currentQueueTitle = queueTitle,
                                currentQueueTracks = queue,
                                currentQueueIndex = safeIdx,
                                currentFolder = folders.firstOrNull { it.uriString == targetTrack.folderUriString },
                                currentTrack = targetTrack,
                                liveTitle = targetTrack.title,
                                liveSubtitle = LibraryMediaItems.trackSubtitle(targetTrack, queueTitle),
                                liveArtworkPath = targetTrack.artworkPath,
                                positionMs = safePos,
                                durationMs = targetTrack.durationMs
                            )
                        }
                        applyEffectiveDspForActiveSource()
                        updateGpsRoadNoiseTracker()
                        applyPlayOrder(settings)
                        localPlayer.setMediaItems(queue.map { mediaItems.track(it) }, safeIdx, safePos)
                        localPlayer.prepare()
                        if (settings.autoPlayOnStartup) {
                            localPlayer.play()
                        }
                    }
                    PlaybackSource.AUDIOBOOK -> {
                        if (books.isEmpty()) return@collect // Wait for SQLite cache load (<15ms)
                        val book = books.firstOrNull { it.id == session.audiobookId }
                            ?: books.firstOrNull { it.isStarted }
                            ?: return@collect
                        if (book.chapters.isEmpty()) return@collect
                        hasRestoredLastSession = true

                        val safeIdx = session.chapterIndex.coerceIn(0, book.chapters.lastIndex)
                        val activeChapter = book.chapters[safeIdx]
                        val safePos = session.positionMs.coerceIn(0L, activeChapter.durationMs.takeIf { it > 0L } ?: Long.MAX_VALUE)

                        currentAudiobook = book
                        currentAudiobookSpeed = book.playbackSpeed.coerceIn(0.6f, 2.5f)
                        currentSkipSilence = book.skipSilence
                        currentLoudnessGainDb = book.loudnessGainDb
                        mediaLibrarySession?.player = sessionLocalPlayer
                        PlaybackEngineBridge.updateSnapshot { snap ->
                            snap.copy(
                                activeSource = PlaybackSource.AUDIOBOOK,
                                currentAudiobook = book,
                                currentChapterIndex = safeIdx,
                                playbackSpeed = currentAudiobookSpeed,
                                skipSilence = currentSkipSilence,
                                loudnessGainDb = currentLoudnessGainDb,
                                liveTitle = book.title,
                                liveSubtitle = "${book.author} · ${activeChapter.title}",
                                liveArtworkPath = book.artworkPath,
                                positionMs = safePos,
                                durationMs = activeChapter.durationMs
                            )
                        }
                        applyEffectiveDspForActiveSource()
                        updateGpsRoadNoiseTracker()
                        localPlayer.shuffleModeEnabled = false
                        localPlayer.repeatMode = Player.REPEAT_MODE_OFF
                        localPlayer.skipSilenceEnabled = currentSkipSilence
                        localPlayer.playbackParameters = PlaybackParameters(currentAudiobookSpeed)
                        val items = book.chapters.map { ch -> mediaItems.chapter(book, ch) }
                        localPlayer.setMediaItems(items, safeIdx, safePos)
                        localPlayer.prepare()
                        applyLoudnessGain(currentLoudnessGainDb)
                        if (settings.autoPlayOnStartup) {
                            localPlayer.play()
                        }
                    }
                }
            }
        }
    }

    /** The queue "Słuchaj dalej" goes on with after the app was closed, the last episode first. */
    private suspend fun episodesAfterRestart(session: LastSessionState): List<QueuedEpisode> {
        loadPodcastState()
        // reads the saved feeds
        val next = withContext(Dispatchers.IO) { library.listenNext() }
        return ListenNext.afterRestart(session.trackUri, next, cachedRecentPlays, cachedPodcastProgress)
    }

    /**
     * The last episode waits in the player where it was left, with what follows it. Nothing is
     * loaded until play is pressed, so opening the app uses no data and starts no YouTube page.
     */
    private suspend fun restoreEpisode(session: LastSessionState, settings: AppSettings) {
        val eps = episodesAfterRestart(session)
        if (hasRestoredLastSession || hasUserInitiatedPlayback) return
        val first = eps.firstOrNull() ?: return
        hasRestoredLastSession = true
        val queue = eps.map { PodcastCodec.toTrack(it.subscription, it.episode) }
        val startMs = episodeStartMs(first.subscription.feedUrl, first.episode)
        val title = ListenNext.TITLE
        if (settings.autoPlayOnStartup) {
            playOfflineQueue(title, queue, 0, startMs)
            return
        }
        val track = queue.first()
        val speed = currentExtras.prefsFor(first.subscription.feedUrl).speed
        val youTube = episodes.isYouTubeTrack(track)
        if (youTube) YouTubeAudioEngine.setSpeed(speed)
        val playerMs = if (youTube) (startMs / speed).toLong() else startMs
        restoredEpisodeWaits = true
        currentQueueTitle = title
        currentOfflineQueue = queue
        mediaLibrarySession?.player = sessionLocalPlayer
        PlaybackEngineBridge.updateSnapshot { snap ->
            snap.copy(
                activeSource = PlaybackSource.OFFLINE,
                currentQueueTitle = title,
                currentQueueTracks = queue,
                currentQueueIndex = 0,
                currentTrack = track,
                liveTitle = track.title,
                liveSubtitle = LibraryMediaItems.trackSubtitle(track, title),
                liveArtworkPath = track.artworkPath,
                positionMs = playerMs,
                durationMs = if (youTube) (track.durationMs / speed).toLong() else track.durationMs
            )
        }
        applyEffectiveDspForActiveSource()
        updateGpsRoadNoiseTracker()
        applyPlayOrder(settings)
        localPlayer.setMediaItems(queue.map { mediaItems.track(it) }, 0, playerMs)
        episodes.applyPodcastSpeedIfNeeded()
    }

    private fun persistLastSessionSnapshot(force: Boolean = false) {
        val snap = PlaybackEngineBridge.snapshot.value
        if (restoredEpisodeWaits && snap.activeSource == PlaybackSource.OFFLINE) return
        val state = when (snap.activeSource) {
            PlaybackSource.RADIO -> {
                val stId = radio.current?.id ?: snap.currentStation?.id ?: return
                LastSessionState(source = PlaybackSource.RADIO, stationId = stId)
            }
            PlaybackSource.OFFLINE -> {
                val track = currentOfflineQueue.getOrNull(localPlayer.currentMediaItemIndex) ?: snap.currentTrack ?: return
                // the episode's own time (unaffected by YouTube ads and scaled speed)
                val pos = episodes.currentMediaPositionMs(track)
                LastSessionState(
                    source = PlaybackSource.OFFLINE,
                    queueTitle = currentQueueTitle.ifBlank { snap.currentQueueTitle },
                    trackUri = track.uriString,
                    positionMs = pos
                )
            }
            PlaybackSource.AUDIOBOOK -> {
                val book = currentAudiobook ?: snap.currentAudiobook ?: return
                val chIdx = localPlayer.currentMediaItemIndex.coerceIn(0, book.chapters.lastIndex.coerceAtLeast(0))
                val pos = localPlayer.currentPosition.coerceAtLeast(0L)
                LastSessionState(
                    source = PlaybackSource.AUDIOBOOK,
                    audiobookId = book.id,
                    chapterIndex = chIdx,
                    positionMs = pos
                )
            }
        }
        val key = "${state.source}:${state.stationId}:${state.trackUri}:${state.audiobookId}:${state.chapterIndex}:${state.positionMs / 2000L}"
        if (!force && key == lastPersistedSessionKey) return
        lastPersistedSessionKey = key
        recordRecentPlay(state, force)
        // App-wide scope: onDestroy() cancels serviceScope right after the final save.
        app.applicationScope.launch {
            app.preferencesRepository.saveLastSession(state)
        }
    }

    private var lastRecentId = ""
    private var lastRecentPositionMs = -1L

    /**
     * "Ostatnio odtwarzane": the same moments as the last session, as a list across sources.
     * Written when the item changes, on pause/stop, and otherwise every ~15 s of playback.
     */
    private fun recordRecentPlay(state: LastSessionState, force: Boolean) {
        val snap = PlaybackEngineBridge.snapshot.value
        val now = System.currentTimeMillis()
        val entry = when (state.source) {
            PlaybackSource.RADIO -> {
                val st = radio.current ?: snap.currentStation ?: return
                RecentPlay(
                    kind = RecentKind.RADIO,
                    title = st.name,
                    subtitle = "Radio",
                    artwork = st.faviconUrl,
                    playedAtMs = now,
                    stationId = st.id
                )
            }
            PlaybackSource.OFFLINE -> {
                val track = currentOfflineQueue.getOrNull(localPlayer.currentMediaItemIndex) ?: snap.currentTrack ?: return
                val duration = episodes.currentMediaDurationMs(track)
                if (PodcastCodec.isPodcastTrack(track)) {
                    RecentPlay(
                        kind = RecentKind.PODCAST,
                        title = track.title,
                        subtitle = track.artist,
                        artwork = track.artworkPath,
                        positionMs = state.positionMs,
                        durationMs = duration,
                        playedAtMs = now,
                        trackUri = track.uriString,
                        feedUrl = PodcastCodec.feedUrlOf(track).orEmpty()
                    )
                } else {
                    RecentPlay(
                        kind = RecentKind.MUSIC,
                        title = state.queueTitle.ifBlank { track.album.ifBlank { track.title } },
                        subtitle = listOf(track.title, track.artist).filter { it.isNotBlank() }.joinToString(" · "),
                        artwork = track.artworkPath,
                        positionMs = state.positionMs,
                        durationMs = duration,
                        playedAtMs = now,
                        trackUri = track.uriString,
                        queueTitle = state.queueTitle
                    )
                }
            }
            PlaybackSource.AUDIOBOOK -> {
                val book = currentAudiobook ?: snap.currentAudiobook ?: return
                val chapter = book.chapters.getOrNull(state.chapterIndex)
                RecentPlay(
                    kind = RecentKind.AUDIOBOOK,
                    title = book.title,
                    subtitle = listOfNotNull(book.author.takeIf { it.isNotBlank() }, chapter?.title).joinToString(" · "),
                    artwork = book.artworkPath,
                    positionMs = state.positionMs,
                    durationMs = localPlayer.duration.takeIf { it > 0L } ?: 0L,
                    playedAtMs = now,
                    audiobookId = book.id,
                    chapterIndex = state.chapterIndex
                )
            }
        }
        val moved = abs(entry.positionMs - lastRecentPositionMs) >= 15_000L
        if (!force && entry.id == lastRecentId && !moved) return
        lastRecentId = entry.id
        lastRecentPositionMs = entry.positionMs
        app.applicationScope.launch { app.preferencesRepository.upsertRecentPlay(entry) }
    }

    private var autoEqRaw: String? = null
    private var autoEqDecoded: ParametricEq? = null

    private fun autoEqFor(raw: String?): ParametricEq? {
        if (raw != autoEqRaw) {
            autoEqRaw = raw
            autoEqDecoded = AutoEq.decode(raw)
        }
        return autoEqDecoded
    }

    private fun applyEffectiveDspForActiveSource() {
        val pureDirect = currentSettings.bitPerfectDirect
        // Headphone correction for the current output (none in Bit-Perfect Direct).
        val autoEq = if (pureDirect) null else autoEqFor(currentExtras.autoEqByDevice[activeDeviceKey])
        val radioProfile = AudioDspController.resolveEffectiveProfile(
            source = PlaybackSource.RADIO,
            isTalkHeavyStation = radio.current?.isTalkHeavy == true,
            settings = currentSettings
        )
        val radioSubBassShelfDb = if (pureDirect || !radioProfile.eqEnabled) {
            0.0
        } else {
            (radioProfile.bassBoostStrength / 1000.0) * 5.0
        }
        val activeSrc = PlaybackEngineBridge.snapshot.value.activeSource
        val localSource = if (activeSrc == PlaybackSource.AUDIOBOOK) PlaybackSource.AUDIOBOOK else PlaybackSource.OFFLINE
        val localProfile = AudioDspController.resolveEffectiveProfile(
            source = localSource,
            isTalkHeavyStation = false,
            settings = currentSettings
        )

        // Feed our custom 64-bit Float Audiophile DSP processor directly on BOTH localPlayer AND radioPlayer!
        val isAudiobook = localSource == PlaybackSource.AUDIOBOOK
        val subBassShelfDb = if (pureDirect || !localProfile.eqEnabled || isAudiobook) {
            0.0
        } else {
            (localProfile.bassBoostStrength / 1000.0) * 5.0
        }
        val effectiveSpeedKmh = if (currentSettings.roadNoiseDspEnabled && !pureDirect) {
            maxOf(roadSpeed.kmh, currentSettings.simulatedSpeedKmh.toDouble())
        } else 0.0
        val roadComp = if (currentSettings.roadNoiseDspEnabled && !pureDirect) {
            RoadNoiseAcousticEngine.computeCompensation(
                speedKmh = effectiveSpeedKmh,
                profile = currentSettings.carCabinProfile,
                isSpeechSource = isAudiobook || (activeSrc == PlaybackSource.RADIO && radio.current?.isTalkHeavy == true)
            )
        } else RoadNoiseCompensation()

        // Salon mode: masking compensation while the dryer runs (never in Bit-Perfect Direct).
        val salon = currentExtras.salon
        val salonProfile = if (salon.enabled && !pureDirect) salon.profileFor(activeDeviceKey) else null
        val salonOn = salonProfile != null && (salon.manualActive || (salon.autoDetect && SalonRuntime.dryerDetected.value))
        val radioSpeech = salonOn && salon.speechClarity && radio.current?.isTalkHeavy == true
        val localSpeech = salonOn && salon.speechClarity && (isAudiobook ||
            (activeSrc == PlaybackSource.OFFLINE && PodcastCodec.isPodcastTrack(currentOfflineQueue.getOrNull(localPlayer.currentMediaItemIndex))))
        val radioSalon = if (salonOn) SalonMode.dspTarget(salonProfile, salon.strengthPercent, radioSpeech) else null
        val localSalon = if (salonOn) SalonMode.dspTarget(salonProfile, salon.strengthPercent, localSpeech) else null
        salonWatch.active = salonOn
        // Hearing correction for these headphones (never in Bit-Perfect Direct).
        val hearing = currentExtras.hearing
        val hearingTarget = if (hearing.enabled && !pureDirect) {
            hearing.profileFor(activeDeviceKey)?.let { HearingCorrection.dspTarget(it, hearing.strengthPercent) }
        } else null

        PlaybackEngineBridge.updateSnapshot { snap ->
            snap.copy(
                salonAvailable = salonProfile != null,
                salonActive = salonOn,
                activeVehicleSpeedKmh = roadComp.speedKmh,
                roadSubBassBoostDb = roadComp.subBassBoostDb.toFloat(),
                roadVocalBoostDb = roadComp.vocalPresenceBoostDb.toFloat()
            )
        }

        lastSystemVolumeFraction = readSystemMusicVolumeFraction(audioManager)
        radioAudiophileProcessor.updateConfig(
            AudiophileDspConfig(
                bitPerfectDirect = pureDirect,
                eqEnabled = !pureDirect && radioProfile.eqEnabled,
                tenBandGainsDb = SonoraAudiophileDspCore.expandFiveBandsToTen(radioProfile.bandGainsDb),
                subBassShelfDb = radioSubBassShelfDb,
                autoHeadroomEnabled = currentSettings.autoHeadroomEnabled,
                stereoWidth = currentSettings.stereoWidthPercent / 100.0,
                crossfeedEnabled = currentSettings.crossfeedEnabled,
                tubeWarmth = currentSettings.tubeWarmthPercent / 100.0,
                psychoacousticContourEnabled = currentSettings.psychoacousticContourEnabled,
                systemVolumeFraction = lastSystemVolumeFraction,
                roadSubBassBoostDb = roadComp.subBassBoostDb,
                roadVocalPresenceBoostDb = roadComp.vocalPresenceBoostDb,
                roadAirDetailBoostDb = roadComp.airDetailBoostDb,
                truePeakLimiterEnabled = currentSettings.limiterEnabled,
                parametricEq = autoEq,
                salonFilterGainsDb = radioSalon?.filterGainsDb,
                salonTrimDb = radioSalon?.trimDb ?: 0.0,
                salonSpeech = radioSpeech,
                hearing = hearingTarget
            )
        )
        radioDsp.updateEqualizer(enabled = false, gainsDb = listOf(0f, 0f, 0f, 0f, 0f), bassBoostStrength = 0)
        radioDsp.updateDynamics(
            carCompressor = !pureDirect && currentSettings.carCompressorEnabled,
            antiClipLimiter = false
        )

        audiophileProcessor.updateConfig(
            AudiophileDspConfig(
                bitPerfectDirect = pureDirect,
                eqEnabled = !pureDirect && localProfile.eqEnabled,
                tenBandGainsDb = SonoraAudiophileDspCore.expandFiveBandsToTen(localProfile.bandGainsDb),
                subBassShelfDb = subBassShelfDb,
                autoHeadroomEnabled = currentSettings.autoHeadroomEnabled,
                stereoWidth = if (isAudiobook) 1.0 else currentSettings.stereoWidthPercent / 100.0,
                crossfeedEnabled = !isAudiobook && currentSettings.crossfeedEnabled,
                tubeWarmth = if (isAudiobook) 0.0 else currentSettings.tubeWarmthPercent / 100.0,
                psychoacousticContourEnabled = !isAudiobook && currentSettings.psychoacousticContourEnabled,
                systemVolumeFraction = lastSystemVolumeFraction,
                roadSubBassBoostDb = roadComp.subBassBoostDb,
                roadVocalPresenceBoostDb = roadComp.vocalPresenceBoostDb,
                roadAirDetailBoostDb = roadComp.airDetailBoostDb,
                truePeakLimiterEnabled = currentSettings.limiterEnabled,
                replayGainDb = if (isAudiobook) 0.0 else currentReplayGainDb(),
                parametricEq = autoEq,
                salonFilterGainsDb = localSalon?.filterGainsDb,
                salonTrimDb = localSalon?.trimDb ?: 0.0,
                salonSpeech = localSpeech,
                hearing = hearingTarget,
                voiceLevel = !pureDirect && currentExtras.podcastLeveling && !isAudiobook &&
                    PodcastCodec.isEpisode(currentOfflineQueue.getOrNull(localPlayer.currentMediaItemIndex))
            )
        )

        // Disable Android's 16-bit OEM Equalizer/BassBoost on localPlayer so our 64-bit Float engine
        // stays 100% pure with zero double-EQ coloration! Keep only optional Car Cabin Compressor + Audiobook Gain.
        localDsp.updateEqualizer(enabled = false, gainsDb = listOf(0f, 0f, 0f, 0f, 0f), bassBoostStrength = 0)
        localDsp.updateDynamics(
            carCompressor = !pureDirect && currentSettings.carCompressorEnabled,
            antiClipLimiter = false // Handled with superior 64-bit tanh true-peak precision inside SonoraAudiophileProcessor
        )
    }

    private fun startProgressTicker() {
        progressJob?.cancel()
        progressJob = serviceScope.launch {
            var tickCount = 0
            while (isActive) {
                val src = PlaybackEngineBridge.snapshot.value.activeSource
                val audible = if (src == PlaybackSource.RADIO) radioPlayer.isPlaying else localPlayer.isPlaying
                if (audible) {
                    listening.tick(src, radio.current, currentAudiobook)
                }
                if (tickCount % 120 == 0) listening.flush() // every ~30 s
                if (tickCount % 4 == 0) salonWatch.tick(currentExtras.salon, audible)
                if (tickCount % 4 == 0) places.tick(placeNow(), audible, byHand = !alarm.isFading)
                if (src == PlaybackSource.RADIO && tickCount % 4 == 0) radio.updateTimeshiftStatus()
                if (src == PlaybackSource.OFFLINE || src == PlaybackSource.AUDIOBOOK) {
                    val rawPos = localPlayer.currentPosition.coerceAtLeast(0L)
                    val rawDur = localPlayer.duration.takeIf { it > 0L } ?: 0L
                    val chIdx = localPlayer.currentMediaItemIndex.coerceAtLeast(0)
                    val curTrack = if (src == PlaybackSource.OFFLINE) currentOfflineQueue.getOrNull(chIdx) else null
                    // For YouTube, hide the WAV ad-headroom slack from the UI seek bar so 0..100% maps to the video.
                    val dur = episodes.shownDurationMs(curTrack) ?: rawDur
                    // Adverts lengthen the stream, not the video: show the video's time (at the played speed).
                    val pos = episodes.shownPositionMs(curTrack) ?: rawPos

                    // A-B Repeat Loop check (auto-loops smoothly between A and B)
                    val loopStart = abLoopStartMs
                    val loopEnd = abLoopEndMs
                    if (loopStart != null && loopEnd != null && localPlayer.isPlaying && pos >= loopEnd) {
                        places.movedByApp()
                        if (episodes.isYouTubeTrack(curTrack)) episodes.seekToMediaMs(curTrack, (loopStart * episodes.mediaTimeFactor(curTrack)).toLong())
                        else localPlayer.seekTo(loopStart)
                    }

                    // ISO-226 Psychoacoustic Contour live volume tracking
                    if (currentSettings.psychoacousticContourEnabled && !currentSettings.bitPerfectDirect) {
                        val volFrac = readSystemMusicVolumeFraction(audioManager)
                        if (abs(volFrac - lastSystemVolumeFraction) > 0.02) {
                            applyEffectiveDspForActiveSource()
                        }
                    }

                    PlaybackEngineBridge.updateSnapshot {
                        it.copy(
                            positionMs = pos,
                            durationMs = if (dur > 0L) dur else it.durationMs,
                            currentChapterIndex = if (src == PlaybackSource.AUDIOBOOK) chIdx else it.currentChapterIndex
                        )
                    }
                    // Smooth Crossfade envelope for Offline Music (disabled during Bit-Perfect Direct or active Sleep Fade!)
                    val inSleepFade = PlaybackEngineBridge.snapshot.value.sleepTimerRemainingSec in 1..30 || alarm.isFading
                    // True crossfade (two players) replaces the volume envelope below when switched on.
                    val trueXfadeOn = currentExtras.trueCrossfade && currentSettings.crossfadeSeconds > 0
                    if (trueXfadeOn && !inSleepFade && !currentSettings.bitPerfectDirect && src == PlaybackSource.OFFLINE) {
                        val thisTrack = currentOfflineQueue.getOrNull(localPlayer.currentMediaItemIndex)
                        val nextTrack = currentOfflineQueue.getOrNull(localPlayer.nextMediaItemIndex)
                        val eligible = localPlayer.repeatMode != Player.REPEAT_MODE_ONE &&
                            !GaplessPolicy.isContinuous(thisTrack, nextTrack) &&
                            !PodcastCodec.isPodcastTrack(thisTrack)
                        trueCrossfade.tick(currentSettings.crossfadeSeconds * 1000L, eligible)
                    } else if (trueCrossfade.isFading) {
                        trueCrossfade.cancel()
                    }
                    if (!trueXfadeOn && !inSleepFade && !currentSettings.bitPerfectDirect && src == PlaybackSource.OFFLINE &&
                        currentSettings.crossfadeSeconds > 0 && dur > 15_000L && localPlayer.isPlaying
                    ) {
                        val fadeMs = currentSettings.crossfadeSeconds * 1000L
                        val remainingMs = (dur - pos).coerceAtLeast(0L)
                        // Keep native gapless playback between consecutive tracks of the same album.
                        val thisTrack = currentOfflineQueue.getOrNull(localPlayer.currentMediaItemIndex)
                        val gaplessOut = GaplessPolicy.isContinuous(thisTrack, currentOfflineQueue.getOrNull(localPlayer.nextMediaItemIndex))
                        val gaplessIn = GaplessPolicy.isContinuous(currentOfflineQueue.getOrNull(localPlayer.previousMediaItemIndex), thisTrack)
                        val targetVol = when {
                            remainingMs in 1L..fadeMs && !gaplessOut -> (remainingMs.toFloat() / fadeMs.toFloat()).coerceIn(0.12f, 1f)
                            pos < 1_500L && !gaplessIn -> (0.25f + 0.75f * (pos.toFloat() / 1_500f)).coerceIn(0.25f, 1f)
                            else -> 1f
                        }
                        if (abs(localPlayer.volume - targetVol) > 0.03f) {
                            localPlayer.volume = targetVol
                        }
                    } else if (!inSleepFade && src == PlaybackSource.OFFLINE && localPlayer.volume < 0.99f && !trueCrossfade.isFading) {
                        localPlayer.volume = 1f
                    }
                    if (src == PlaybackSource.AUDIOBOOK && tickCount % 6 == 0) {
                        persistCurrentAudiobookProgress(force = false)
                    }
                    if (tickCount % 10 == 0 && localPlayer.isPlaying) {
                        persistLastSessionSnapshot(force = false)
                    }
                    if (src == PlaybackSource.OFFLINE) episodes.goOnAfterYouTubeEpisode()
                    if (src == PlaybackSource.OFFLINE && tickCount % 2 == 0) {
                        episodes.skipSponsorSegmentIfNeeded()
                        episodes.skipOutroIfNeeded()
                    }
                    if (tickCount % 2 == 0) episodes.sleepAtChapterEndIfNeeded()
                }
                if (audible || isAnythingPlaying() || isAnythingStarting() || trueCrossfade.isFading || alarm.isFading) {
                    tickCount++
                    delay(250L)
                } else {
                    // Nothing plays: once a second is enough, unless something is moved by hand.
                    tickCount = (tickCount / 4 + 1) * 4
                    withTimeoutOrNull(1_000L) { progressWake.receive() }
                }
            }
        }
    }

    private fun observeWidgetState() {
        serviceScope.launch {
            PlaybackEngineBridge.snapshot
                .map { snap ->
                    val isRadio = snap.activeSource == PlaybackSource.RADIO
                    PlayerWidgetProvider.WidgetState(
                        title = snap.liveTitle.ifBlank { snap.currentStation?.name.orEmpty() },
                        subtitle = snap.liveSubtitle,
                        isPlaying = snap.isPlaying,
                        serviceAlive = true,
                        artworkPath = snap.liveArtworkPath.ifBlank { if (isRadio) snap.currentStation?.faviconUrl.orEmpty() else "" },
                        progressPermille = if (isRadio) -1 else PlayerWidgetProvider.progressPermille(snap.positionMs, snap.durationMs),
                        isRadio = isRadio,
                        salonShown = snap.salonAvailable,
                        salonOn = snap.salonActive
                    )
                }
                .distinctUntilChanged()
                .collect { state ->
                    // Artwork is decoded (or downloaded) only when a 2x2 widget is on the home screen.
                    val art = if (PlayerWidgetProvider.hasLargeWidget(applicationContext)) {
                        withContext(Dispatchers.IO) { WidgetArtwork.load(applicationContext, state.artworkPath) }
                    } else null
                    PlayerWidgetProvider.update(applicationContext, state, art)
                    PlaybackTileService.requestRefresh(applicationContext)
                    ListenNextTileService.requestRefresh(applicationContext)
                    SalonTileService.requestRefresh(applicationContext)
                }
        }
    }

    /** User playlists mirrored from DataStore for the Android Auto browse tree. */
    @Volatile
    private var cachedPlaylists: List<UserPlaylist> = emptyList()

    @Volatile
    private var cachedPodcasts: List<PodcastSubscription> = emptyList()

    @Volatile
    private var cachedPodcastProgress: Map<String, Long> = emptyMap()

    @Volatile
    private var currentExtras: ExtrasSettings = ExtrasSettings()

    private fun observePodcastsAndExtras() {
        serviceScope.launch { app.preferencesRepository.podcastsFlow.collect { cachedPodcasts = it } }
        serviceScope.launch { app.preferencesRepository.podcastProgressFlow.collect { cachedPodcastProgress = it } }
        serviceScope.launch { app.preferencesRepository.episodeBookmarksFlow.collect { cachedEpisodeBookmarks = it } }
        serviceScope.launch { app.preferencesRepository.recentPlaysFlow.collect { cachedRecentPlays = it } }
        serviceScope.launch {
            app.preferencesRepository.extrasFlow.collect { extras ->
                val before = currentExtras
                currentExtras = extras
                if (before.podcastQueue != extras.podcastQueue) mainHandler.post { followListenQueue(before.podcastQueue) }
                if (before.podcastPrefs != extras.podcastPrefs) mainHandler.post { episodes.applyPodcastSpeedIfNeeded() }
                if (before.autoEqByDevice != extras.autoEqByDevice || before.salon != extras.salon || before.hearing != extras.hearing ||
                    before.podcastLeveling != extras.podcastLeveling
                ) {
                    mainHandler.post { applyEffectiveDspForActiveSource() }
                }
            }
        }
        serviceScope.launch {
            SalonRuntime.dryerDetected.collect { mainHandler.post { applyEffectiveDspForActiveSource() } }
        }
    }

    private var cachedEpisodeBookmarks: List<EpisodeBookmark> = emptyList()

    private var cachedRecentPlays: List<RecentPlay> = emptyList()

    private fun lastPlayedEpisodes(): Map<String, Long> = PodcastResume.lastPlayed(cachedRecentPlays)

    /** Where a started episode goes on, further back after a longer break. */
    private fun episodeStartMs(feedUrl: String, ep: PodcastEpisode): Long =
        PodcastResume.startMs(
            cachedPodcastProgress[ep.audioUrl] ?: 0L, lastPlayedEpisodes()[ep.audioUrl], System.currentTimeMillis(),
            currentExtras.prefsFor(feedUrl).skipIntroSec, ep.durationMs
        )

    /** Right after a cold start (play pressed in the car) the lists may not have been read yet. */
    private suspend fun loadPodcastState() {
        val prefs = app.preferencesRepository
        cachedPodcasts = prefs.podcastsFlow.first()
        cachedPodcastProgress = prefs.podcastProgressFlow.first()
        cachedRecentPlays = prefs.recentPlaysFlow.first()
        currentExtras = prefs.extrasFlow.first()
    }

    /** Cover bars: frames measured in bursts are shown at the pace of the sound. */
    private val spectrumPacer by lazy {
        SpectrumPacer({ r, delay -> mainHandler.postDelayed(r, delay) }, { PlaybackEngineBridge.updateLiveSpectrum(it) })
    }

    private fun clearSpectrum() {
        spectrumPacer.clear()
        PlaybackEngineBridge.clearLiveSpectrum()
    }

    /** [localPlayer] for the media session. */
    private val sessionLocalPlayer: Player by lazy {
        EpisodeTimePlayer(localPlayer, object : EpisodeTime {
            private val track: OfflineTrack?
                get() = if (PlaybackEngineBridge.snapshot.value.activeSource != PlaybackSource.OFFLINE) null
                else currentOfflineQueue.getOrNull(localPlayer.currentMediaItemIndex)
            override fun positionMs(): Long? = episodes.shownPositionMs(track)
            override fun durationMs(): Long? = episodes.shownDurationMs(track)
            override fun seekTo(positionMs: Long) = this@RadioMediaService.seekTo(positionMs)
        })
    }

    /** Episode playback: speed, skipping and the episode's own time. */
    private val episodes by lazy {
        EpisodePlayback(object : EpisodePlayback.Host {
            override val app get() = this@RadioMediaService.app
            override val player get() = localPlayer
            override val queue get() = currentOfflineQueue
            override val extras get() = currentExtras
            override val progress get() = cachedPodcastProgress
            override val lastPlayed get() = lastPlayedEpisodes()
            override val handler get() = mainHandler
            override val scope get() = serviceScope
            override var sleepAtEnd by sleepTimer::atEndOfItem
            override val places get() = this@RadioMediaService.places
        })
    }

    /** What Android Auto browses and finds. */
    private val library by lazy {
        LibraryBrowser(this, mediaItems, object : LibraryBrowser.Host {
            override val stations get() = radio.stations
            override val station get() = radio.current
            override val playlists get() = cachedPlaylists
            override val podcasts get() = cachedPodcasts
            override val progress get() = cachedPodcastProgress
            override val bookmarks get() = cachedEpisodeBookmarks
            override val recent get() = cachedRecentPlays
            override val extras get() = currentExtras
        })
    }

    private var currentSessionButtons: List<CommandButton> =
        SessionButtons.build(SessionButtons.State(PlaybackSource.RADIO))

    override fun addEpisodeBookmark(note: String) {
        val track = currentOfflineQueue.getOrNull(localPlayer.currentMediaItemIndex) ?: return
        val feedUrl = PodcastCodec.feedUrlOf(track) ?: return
        val bookmark = EpisodeBookmark(
            audioUrl = track.uriString,
            feedUrl = feedUrl,
            podcast = track.artist,
            title = track.title,
            image = track.artworkPath,
            positionMs = episodes.currentMediaPositionMs(track),
            note = note.trim(),
            createdAtMs = System.currentTimeMillis()
        )
        app.applicationScope.launch {
            app.preferencesRepository.updateEpisodeBookmarks { EpisodeBookmarks.add(it, bookmark) }
        }
        PlaybackEngineBridge.postUserMessage("Zapisano zakładkę: ${TimeFormatters.formatTimestamp(bookmark.positionMs)}")
    }

    /** Keeps the notification / Android Auto custom buttons in step with the source and favorites. */
    private fun observeSessionButtons() {
        serviceScope.launch {
            combine(
                PlaybackEngineBridge.snapshot,
                app.preferencesRepository.settingsFlow
            ) { snap, settings ->
                SessionButtons.State(
                    source = snap.activeSource,
                    favorite = when (snap.activeSource) {
                        PlaybackSource.RADIO -> snap.currentStation?.id?.let { it in settings.favoriteStationIds } ?: false
                        PlaybackSource.OFFLINE -> snap.currentTrack?.uriString?.let { it in settings.favoriteTrackUris } ?: false
                        PlaybackSource.AUDIOBOOK -> false
                    },
                    shuffle = settings.shuffleOffline,
                    podcast = snap.activeSource == PlaybackSource.OFFLINE && PodcastCodec.isEpisode(snap.currentTrack),
                    speed = if (snap.activeSource == PlaybackSource.RADIO) 1.0f else snap.playbackSpeed,
                    adOverrideActive = snap.adGuard.isSkippingAd,
                    timeshift = snap.activeSource == PlaybackSource.RADIO && snap.radioBehindLiveMs >= 0L,
                    // Rounded to whole seconds so the buttons do not rebuild on every tick.
                    behindLive = snap.radioBehindLiveMs >= 1_000L,
                    salonAvailable = snap.salonAvailable,
                    salonActive = snap.salonActive
                )
            }.distinctUntilChanged().collect { state ->
                runCatching {
                    currentSessionButtons = SessionButtons.build(state)
                    mediaLibrarySession?.setMediaButtonPreferences(currentSessionButtons)
                }.onFailure { Log.w(TAG, "Session buttons update failed", it) }
            }
        }
    }

    private fun handleSessionButton(action: String) {
        val snap = PlaybackEngineBridge.snapshot.value
        when (action) {
            SessionButtons.BACK_30 -> seekByDelta(-30_000L)
            SessionButtons.FWD_30 -> seekByDelta(30_000L)
            SessionButtons.SPEED -> if (snap.activeSource == PlaybackSource.OFFLINE) episodes.cyclePodcastSpeed()
            else setAudiobookPlaybackSpeed(SessionButtons.nextSpeed(currentAudiobookSpeed))
            SessionButtons.BOOKMARK -> if (snap.activeSource == PlaybackSource.OFFLINE) addEpisodeBookmark("")
            else addBookmarkAtCurrentPosition("Zakładka z przycisku")
            SessionButtons.SKIP_AD -> triggerManualAdSkip()
            SessionButtons.FAV_TRACK -> snap.currentTrack?.uriString?.let { uri ->
                app.applicationScope.launch { app.preferencesRepository.toggleFavoriteTrack(uri) }
            }
            SessionButtons.FAV_STATION -> (snap.currentStation ?: radio.current)?.id?.let { id ->
                app.applicationScope.launch { app.preferencesRepository.toggleFavoriteStation(id) }
            }
            SessionButtons.GO_LIVE -> radioGoLive()
            SessionButtons.SAVE_SONG -> radioSaveSong()
            SessionButtons.SALON -> app.applicationScope.launch {
                app.preferencesRepository.updateExtras { it.copy(salon = it.salon.copy(manualActive = !snap.salonActive)) }
            }
            SessionButtons.SHUFFLE -> {
                val enabled = !currentSettings.shuffleOffline
                setShuffle(enabled)
                app.applicationScope.launch { app.preferencesRepository.setShuffleOffline(enabled) }
            }
        }
    }

    private fun observePlaylists() {
        serviceScope.launch {
            combine(
                app.preferencesRepository.playlistsFlow,
                PlaybackEngineBridge.cachedFolders,
                app.preferencesRepository.listeningTopsFlow,
                app.preferencesRepository.settingsFlow.map { it.favoriteTrackUris }.distinctUntilChanged()
            ) { user, folders, tops, favs ->
                // Smart playlists first, so Android Auto shows "Najczęściej grane", "Mix dnia"… on top.
                withContext(Dispatchers.Default) {
                    SmartPlaylists.build(OfflineLibraryOrganizer.allTracks(folders), tops, favs.toSet())
                } + user
            }.collect { cachedPlaylists = it }
        }
    }

    /** ReplayGain / R128 tags of the currently playing local track. */
    private var currentReplayGainInfo = ReplayGainInfo()

    private fun currentReplayGainDb(): Double = ReplayGain.computeGainDb(
        info = currentReplayGainInfo,
        mode = currentSettings.replayGainMode,
        preampDb = currentSettings.replayGainPreampDb.toDouble()
    )

    private fun persistCurrentAudiobookProgress(force: Boolean) {
        val book = currentAudiobook ?: return
        val chapterIdx = localPlayer.currentMediaItemIndex.coerceIn(0, book.chapters.lastIndex.coerceAtLeast(0))
        val posMs = localPlayer.currentPosition.coerceAtLeast(0L)
        if (!force && chapterIdx == lastPersistedBookChapter && abs(posMs - lastPersistedBookPosMs) < 1500L) {
            return
        }
        lastPersistedBookChapter = chapterIdx
        lastPersistedBookPosMs = posMs

        val now = System.currentTimeMillis()
        val updatedBook = book.copy(
            currentChapterIndex = chapterIdx,
            currentPositionMs = posMs,
            playbackSpeed = currentAudiobookSpeed,
            skipSilence = currentSkipSilence,
            loudnessGainDb = currentLoudnessGainDb,
            lastPlayedAtMs = now
        )
        currentAudiobook = updatedBook

        val list = PlaybackEngineBridge.cachedAudiobooks.value.map {
            if (it.id == updatedBook.id) updatedBook else it
        }
        PlaybackEngineBridge.updateCachedAudiobooks(list)
        PlaybackEngineBridge.updateSnapshot { it.copy(currentAudiobook = updatedBook) }

        app.applicationScope.launch {
            app.libraryDatabase.updateAudiobookProgress(
                audiobookId = updatedBook.id,
                chapterIndex = chapterIdx,
                positionMs = posMs,
                playbackSpeed = currentAudiobookSpeed,
                lastPlayedAtMs = now
            )
        }
    }

    private val localPlayerListener = object : Player.Listener {
        override fun onEvents(player: Player, events: Player.Events) {
            if (!events.containsAny(
                    Player.EVENT_TIMELINE_CHANGED, Player.EVENT_MEDIA_ITEM_TRANSITION,
                    Player.EVENT_SHUFFLE_MODE_ENABLED_CHANGED, Player.EVENT_REPEAT_MODE_CHANGED
                )
            ) return
            // the same places [skipNext] and [skipPrevious] go to, round the ends of the queue too
            val count = player.mediaItemCount
            val next = player.nextMediaItemIndex.takeIf { it != C.INDEX_UNSET } ?: 0
            val previous = player.previousMediaItemIndex.takeIf { it != C.INDEX_UNSET } ?: (count - 1)
            PlaybackEngineBridge.updateSnapshot {
                it.copy(nextQueueIndex = if (count > 1) next else -1, previousQueueIndex = if (count > 1) previous else -1)
            }
        }

        override fun onPlayWhenReadyChanged(playWhenReady: Boolean, reason: Int) {
            if (reason == Player.PLAY_WHEN_READY_CHANGE_REASON_USER_REQUEST) places.playPressed()
            if (PlaybackEngineBridge.snapshot.value.activeSource != PlaybackSource.RADIO) {
                PlaybackEngineBridge.updateSnapshot { it.copy(isBuffering = isLocalStarting()) }
            }
            // A page that plays the sound itself follows the user's play/pause, not buffering:
            // pausing it while ExoPlayer waits for data would leave both waiting for good.
            if (PlaybackEngineBridge.snapshot.value.activeSource != PlaybackSource.OFFLINE) return
            if (episodes.isYouTubeTrack(currentOfflineQueue.getOrNull(localPlayer.currentMediaItemIndex))) {
                YouTubeAudioEngine.setPlayerPlaying(playWhenReady)
            }
            episodes.onPlayWhenReadyChanged(playWhenReady)
        }

        override fun onPositionDiscontinuity(oldPosition: Player.PositionInfo, newPosition: Player.PositionInfo, reason: Int) {
            progressWake.trySend(Unit)
            // moved by hand while paused: play from exactly there
            if (reason == Player.DISCONTINUITY_REASON_SEEK && !localPlayer.playWhenReady) episodes.forgetPause()
        }

        override fun onIsPlayingChanged(isPlaying: Boolean) {
            val src = PlaybackEngineBridge.snapshot.value.activeSource
            if (src != PlaybackSource.OFFLINE && src != PlaybackSource.AUDIOBOOK) return
            val activeTrack = currentOfflineQueue.getOrNull(localPlayer.currentMediaItemIndex)
            val isNetworkLocal = src == PlaybackSource.OFFLINE && activeTrack != null &&
                (episodes.isYouTubeTrack(activeTrack) || activeTrack.uriString.startsWith("http://") || activeTrack.uriString.startsWith("https://"))
            updateWifiLock(isPlaying && isNetworkLocal)
            if (isPlaying) {
                if (src == PlaybackSource.OFFLINE) episodes.onPlaying()
                restoredEpisodeWaits = false
                progressWake.trySend(Unit)
                // Played again (also from the notification or a headset): no longer a finished book.
                val again = currentAudiobook?.takeIf { src == PlaybackSource.AUDIOBOOK && it.isCompleted }
                if (again != null) {
                    currentAudiobook = again.copy(isCompleted = false)
                    persistCurrentAudiobookProgress(force = true)
                    app.applicationScope.launch { app.libraryDatabase.updateAudiobookCompletedFlag(again.id, false) }
                }
            }
            if (!isPlaying) {
                if (src == PlaybackSource.OFFLINE) episodes.savePodcastProgressIfDue(force = true)
                clearSpectrum()
                if (src == PlaybackSource.AUDIOBOOK) persistCurrentAudiobookProgress(force = true)
                persistLastSessionSnapshot(force = true)
            }
            PlaybackEngineBridge.updateSnapshot {
                it.copy(isPlaying = isPlaying, errorMessage = if (isPlaying) null else it.errorMessage)
            }
        }

        override fun onPlaybackStateChanged(playbackState: Int) {
            val src = PlaybackEngineBridge.snapshot.value.activeSource
            if (src != PlaybackSource.OFFLINE && src != PlaybackSource.AUDIOBOOK) return
            PlaybackEngineBridge.updateSnapshot { it.copy(isBuffering = playbackState == Player.STATE_BUFFERING && localPlayer.playWhenReady) }
            episodes.noteYouTubeStall(playbackState)
            if (playbackState == Player.STATE_READY) {
                localDsp.attachToSession(localPlayer.audioSessionId)
                if (src == PlaybackSource.AUDIOBOOK) {
                    applyLoudnessGain(currentLoudnessGainDb)
                }
            }
            if (playbackState == Player.STATE_ENDED && PlaybackEngineBridge.snapshot.value.sleepTimerRemainingSec < 0) {
                // The end the sleep timer waited for: it must not stop whatever is played next.
                setSleepTimerMinutes(0)
            }
            if (src == PlaybackSource.AUDIOBOOK && playbackState == Player.STATE_ENDED) {
                val book = currentAudiobook ?: return
                persistCurrentAudiobookProgress(force = true)
                // Reflect completion in UI caches immediately (previously only SQLite was updated,
                // so the book kept showing as "in progress" until the next full library reload).
                val completed = (currentAudiobook ?: book).copy(isCompleted = true)
                currentAudiobook = completed
                PlaybackEngineBridge.updateCachedAudiobooks(
                    PlaybackEngineBridge.cachedAudiobooks.value.map { if (it.id == completed.id) completed else it }
                )
                PlaybackEngineBridge.updateSnapshot { it.copy(currentAudiobook = completed) }
                app.applicationScope.launch {
                    app.libraryDatabase.setAudiobookCompleted(book.id, true)
                }
            }
        }

        override fun onTracksChanged(tracks: Tracks) {
            val src = PlaybackEngineBridge.snapshot.value.activeSource
            if (src != PlaybackSource.OFFLINE && src != PlaybackSource.AUDIOBOOK) return
            val rg = if (src == PlaybackSource.OFFLINE) TrackInspection.replayGain(tracks) else ReplayGainInfo()
            if (rg != currentReplayGainInfo) {
                currentReplayGainInfo = rg
                applyEffectiveDspForActiveSource()
            }
            val badge = TrackInspection.formatBadge(tracks)
            val currentTrack = currentOfflineQueue.getOrNull(localPlayer.currentMediaItemIndex)
            audiophileProcessor.dspCore.currentStreamIsLosslessCodec =
                badge.isLossless || (src == PlaybackSource.OFFLINE && isLosslessTrackFilename(currentTrack))
            if (badge.codec.isNotBlank()) {
                PlaybackEngineBridge.updateSnapshot { it.copy(audioFormat = badge) }
            }
        }

        override fun onMediaItemTransition(mediaItem: MediaItem?, reason: Int) {
            // on to the next chapter, whose place is only as good as the lengths written in the file
            if (reason == Player.MEDIA_ITEM_TRANSITION_REASON_AUTO) places.movedByApp()
            clearAbLoop()
            listening.itemChanged()
            audiophileProcessor.dspCore.resetMasteringTelemetry()
            PlaybackEngineBridge.clearMasteringTelemetry()
            val src = PlaybackEngineBridge.snapshot.value.activeSource
            // a chapter also ends with its episode
            val sleepNow = sleepTimer.atEndOfItem || PlaybackEngineBridge.snapshot.value.sleepTimerRemainingSec == SleepTimer.END_OF_EPISODE_CHAPTER
            if (src == PlaybackSource.OFFLINE && sleepNow &&
                (reason == Player.MEDIA_ITEM_TRANSITION_REASON_AUTO || reason == Player.MEDIA_ITEM_TRANSITION_REASON_REPEAT)
            ) {
                // "End of track" sleep timer for music: stop as soon as the current track finishes.
                sleepTimer.atEndOfItem = false
                episodes.cancelSleepAtChapterEnd()
                places.stoppedByApp()
                localPlayer.pause()
                PlaybackEngineBridge.updateSnapshot { it.copy(sleepTimerRemainingSec = 0) }
            }
            if (src == PlaybackSource.OFFLINE) {
                val idx = localPlayer.currentMediaItemIndex
                val track = currentOfflineQueue.getOrNull(idx)
                episodes.applyPodcastSpeedIfNeeded()
                // also after "next": an episode left in the middle goes on from there
                if (reason == Player.MEDIA_ITEM_TRANSITION_REASON_AUTO || reason == Player.MEDIA_ITEM_TRANSITION_REASON_SEEK) episodes.skipPodcastIntroIfNeeded()
                episodes.deleteFinishedPodcastDownloads()
                // Salon speech clarity follows the item: podcasts on, music off.
                if ((salonWatch.active && currentExtras.salon.speechClarity) || currentExtras.podcastLeveling) applyEffectiveDspForActiveSource()
                audiophileProcessor.dspCore.currentStreamIsLosslessCodec = isLosslessTrackFilename(track)
                PlaybackEngineBridge.updateSnapshot {
                    it.copy(
                        currentTrack = track,
                        currentQueueIndex = idx.coerceAtLeast(0),
                        liveTitle = track?.title ?: currentQueueTitle,
                        liveSubtitle = LibraryMediaItems.trackSubtitle(track, currentQueueTitle),
                        liveArtworkPath = track?.artworkPath ?: "",
                        positionMs = 0L,
                        durationMs = localPlayer.duration.takeIf { d -> d > 0L } ?: (track?.durationMs ?: 0L)
                    )
                }
            } else if (src == PlaybackSource.AUDIOBOOK) {
                val book = currentAudiobook ?: return
                val idx = localPlayer.currentMediaItemIndex.coerceIn(0, book.chapters.lastIndex.coerceAtLeast(0))
                val ch = book.chapters.getOrNull(idx)
                if (sleepTimer.atEndOfItem && reason == Player.MEDIA_ITEM_TRANSITION_REASON_AUTO) {
                    sleepTimer.atEndOfItem = false
                    localPlayer.pause()
                    PlaybackEngineBridge.updateSnapshot { it.copy(sleepTimerRemainingSec = 0) }
                }
                persistCurrentAudiobookProgress(force = true)
                PlaybackEngineBridge.updateSnapshot {
                    it.copy(
                        currentChapterIndex = idx,
                        liveTitle = book.title,
                        liveSubtitle = ch?.title ?: "Rozdział ${idx + 1}",
                        liveArtworkPath = book.artworkPath,
                        positionMs = localPlayer.currentPosition.coerceAtLeast(0L),
                        durationMs = localPlayer.duration.takeIf { d -> d > 0L } ?: (ch?.durationMs ?: 0L)
                    )
                }
            }
        }

        override fun onPlayerError(error: PlaybackException) {
            val src = PlaybackEngineBridge.snapshot.value.activeSource
            if (src != PlaybackSource.OFFLINE && src != PlaybackSource.AUDIOBOOK) return
            val failing = currentOfflineQueue.getOrNull(localPlayer.currentMediaItemIndex)
            AppLog.e(
                "Player",
                "$src „${failing?.title.orEmpty()}” (${failing?.uriString?.substringBefore('?')?.take(120).orEmpty()}): ${error.errorCodeName}",
                error.cause ?: error
            )

            // Safe 1-shot recovery for audiobook AudioTrack/FX issues (e.g. skipSilence or unusual speed)
            val isAudioSinkError = error.errorCode == PlaybackException.ERROR_CODE_AUDIO_TRACK_INIT_FAILED ||
                error.errorCode == PlaybackException.ERROR_CODE_AUDIO_TRACK_WRITE_FAILED
            if (src == PlaybackSource.AUDIOBOOK && isAudioSinkError && (currentSkipSilence || currentAudiobookSpeed != 1.0f)) {
                currentSkipSilence = false
                currentAudiobookSpeed = 1.0f
                localPlayer.skipSilenceEnabled = false
                localPlayer.playbackParameters = PlaybackParameters(1.0f)
                PlaybackEngineBridge.updateSnapshot {
                    it.copy(skipSilence = false, playbackSpeed = 1.0f, errorMessage = null)
                }
                localPlayer.prepare()
                localPlayer.play()
                return
            }

            val online = isOnline()
            if (src == PlaybackSource.OFFLINE && episodes.onEpisodeError(error.errorCode, online)) return
            PlaybackEngineBridge.updateSnapshot {
                it.copy(
                    isBuffering = false,
                    errorMessage = if (PodcastCodec.isPodcastTrack(failing)) EpisodeTrouble.message(failing?.title.orEmpty(), online)
                    else "Nie udało się odtworzyć pliku audio (${error.errorCodeName})."
                )
            }
        }
    }

    override fun playStation(station: RadioStation) {
        hasUserInitiatedPlayback = true
        trueCrossfade.cancel()
        clearAbLoop()
        clearSpectrum()
        radio.play(station)
        applyEffectiveDspForActiveSource()
        persistLastSessionSnapshot(force = true)
    }

    private val radioHost = object : RadioPlayback.Host {
        override val app get() = this@RadioMediaService.app
        override val scope get() = serviceScope
        override val handler get() = mainHandler
        override val settings get() = currentSettings
        override val extras get() = currentExtras
        override fun playStation(station: RadioStation) = this@RadioMediaService.playStation(station)
        override fun applyDsp() = applyEffectiveDspForActiveSource()
        override fun attachEffects(audioSessionId: Int) = radioDsp.attachToSession(audioSessionId)
        override fun holdWifi(hold: Boolean) = updateWifiLock(hold)
        override val startVolume get() = this@RadioMediaService.startVolume

        override fun onStationStarting() {
            if (PlaybackEngineBridge.snapshot.value.activeSource == PlaybackSource.AUDIOBOOK) {
                persistCurrentAudiobookProgress(force = true)
            }
            localPlayer.stop()
            applyLoudnessGain(0)
            mediaLibrarySession?.player = radioPlayer
        }
    }

    override fun radioSaveSong() = radio.saveSong()

    override fun radioGoLive() = radio.goLive()

    override fun triggerManualAdSkip() = radio.toggleAdSkip()

    override fun cancelAdSkipAndReturn() = radio.cancelAdSkipAndReturn()

    override fun playOfflineFolder(folder: OfflineFolder, startTrackIndex: Int) {
        currentFolder = folder
        playOfflineQueue(folder.displayName, folder.tracks, startTrackIndex)
    }

    override fun playOfflineQueue(queueTitle: String, tracks: List<OfflineTrack>, startTrackIndex: Int, startPositionMs: Long) {
        // an episode with nothing after it (from the history, a bookmark, a shared link) goes on to "Do posłuchania"
        if (currentExtras.podcastContinueQueue && startTrackIndex >= tracks.lastIndex && PodcastCodec.isEpisode(tracks.lastOrNull())) {
            val rest = EpisodeOrder.upcoming(tracks, emptyList(), listenQueueTracks(), emptySet())
            if (rest.isNotEmpty()) return startOfflineQueue(queueTitle, tracks + rest, startTrackIndex, startPositionMs)
        }
        startOfflineQueue(queueTitle, tracks, startTrackIndex, startPositionMs)
    }

    private fun startOfflineQueue(queueTitle: String, tracks: List<OfflineTrack>, startTrackIndex: Int, startPositionMs: Long) {
        hasUserInitiatedPlayback = true
        restoredEpisodeWaits = false
        trueCrossfade.cancel()
        clearAbLoop()
        if (tracks.isEmpty()) {
            PlaybackEngineBridge.updateSnapshot {
                it.copy(errorMessage = "Lista „$queueTitle” nie zawiera plików audio.")
            }
            return
        }
        if (PlaybackEngineBridge.snapshot.value.activeSource == PlaybackSource.AUDIOBOOK) {
            persistCurrentAudiobookProgress(force = true)
        }

        radio.stop()
        mediaLibrarySession?.player = sessionLocalPlayer

        currentQueueTitle = queueTitle
        currentOfflineQueue = tracks
        localPlayer.volume = startVolume
        localPlayer.skipSilenceEnabled = false
        applyLoudnessGain(0)
        localPlayer.playbackParameters = PlaybackParameters(1.0f)
        applyPlayOrder(currentSettings)

        val safeIndex = startTrackIndex.coerceIn(0, tracks.lastIndex)
        val selected = tracks[safeIndex]
        audiophileProcessor.dspCore.resetMasteringTelemetry()
        audiophileProcessor.dspCore.currentStreamIsLosslessCodec = isLosslessTrackFilename(selected)
        PlaybackEngineBridge.clearMasteringTelemetry()
        PlaybackEngineBridge.updateSnapshot { snap ->
            snap.copy(
                activeSource = PlaybackSource.OFFLINE,
                currentQueueTitle = queueTitle,
                currentQueueTracks = tracks,
                currentQueueIndex = safeIndex,
                currentFolder = PlaybackEngineBridge.cachedFolders.value
                    .firstOrNull { it.uriString == selected.folderUriString } ?: currentFolder,
                currentTrack = selected,
                liveTitle = selected.title,
                liveSubtitle = LibraryMediaItems.trackSubtitle(selected, queueTitle),
                liveArtworkPath = selected.artworkPath,
                playbackSpeed = 1.0f,
                skipSilence = false,
                loudnessGainDb = 0,
                positionMs = 0L,
                durationMs = selected.durationMs,
                errorMessage = null,
                adGuard = snap.adGuard.copy(
                    isStrippingPreRoll = false,
                    isSkippingAd = false,
                    reason = null,
                    secondsRemaining = 0,
                    returnStationName = null
                )
            )
        }
        applyEffectiveDspForActiveSource()

        val items = tracks.map { track -> mediaItems.track(track) }

        // A YouTube episode's speed is set before its stream opens; start positions are in the video's time.
        var startMs = startPositionMs.coerceAtLeast(0L)
        if (episodes.isYouTubeTrack(selected)) {
            val speed = currentExtras.prefsFor(selected.folderUriString.removePrefix(PodcastCodec.FOLDER_PREFIX)).speed
            YouTubeAudioEngine.setSpeed(speed)
            startMs = (startMs / speed).toLong()
        }
        episodes.forgetPause()
        episodes.onEpisodeChosen(selected.uriString)
        localPlayer.setMediaItems(items, safeIndex, startMs)
        episodes.applyPodcastSpeedIfNeeded()
        localPlayer.prepare()
        localPlayer.play()
        persistLastSessionSnapshot(force = true)
    }

    override fun jumpToQueueIndex(index: Int, play: Boolean) {
        if (PlaybackEngineBridge.snapshot.value.activeSource == PlaybackSource.OFFLINE &&
            index in currentOfflineQueue.indices
        ) {
            episodes.onEpisodeChosen(currentOfflineQueue[index].uriString)
            localPlayer.seekTo(index, 0L)
            if (play) localPlayer.play()
        }
    }

    override fun enqueueTracks(tracks: List<OfflineTrack>, playNext: Boolean) {
        if (tracks.isEmpty()) return
        val src = PlaybackEngineBridge.snapshot.value.activeSource
        if (src != PlaybackSource.OFFLINE || localPlayer.mediaItemCount == 0 || currentOfflineQueue.isEmpty()) {
            // Nothing playing from the library yet: start a fresh queue with these tracks
            playOfflineQueue(if (tracks.size == 1) tracks.first().title else "Kolejka", tracks, 0)
            return
        }
        val insertAt = if (playNext) {
            (localPlayer.currentMediaItemIndex + 1).coerceIn(0, localPlayer.mediaItemCount)
        } else {
            localPlayer.mediaItemCount
        }
        localPlayer.addMediaItems(insertAt, tracks.map { mediaItems.track(it) })
        // currentOfflineQueue mirrors the player's playlist indices (also with shuffle on)
        currentOfflineQueue = currentOfflineQueue.toMutableList().apply {
            addAll(insertAt.coerceAtMost(size), tracks)
        }
        val curIdx = localPlayer.currentMediaItemIndex.coerceAtLeast(0)
        PlaybackEngineBridge.updateSnapshot {
            it.copy(currentQueueTracks = currentOfflineQueue, currentQueueIndex = curIdx)
        }
        persistLastSessionSnapshot(force = true)
    }

    private fun isOnline(): Boolean = runCatching {
        val cm = getSystemService(ConnectivityManager::class.java)
        cm.getNetworkCapabilities(cm.activeNetwork)?.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED) == true
    }.getOrDefault(true)

    /** "Losowo" and "Powtarzanie" are for music: with an episode their buttons are not even shown. */
    private fun applyPlayOrder(settings: AppSettings) {
        val episode = currentOfflineQueue.isNotEmpty() && currentOfflineQueue.all { PodcastCodec.isPodcastTrack(it) }
        localPlayer.shuffleModeEnabled = settings.shuffleOffline && !episode
        localPlayer.repeatMode = if (episode) Player.REPEAT_MODE_OFF else mapRepeatMode(settings.repeatMode)
    }

    private fun listenQueueTracks(): List<OfflineTrack> =
        library.listenQueue().map { PodcastCodec.toTrack(it.subscription, it.episode) }

    /** "Do posłuchania" changed while an episode plays: what follows it changes too. */
    private fun followListenQueue(before: List<QueuedEpisode>) {
        if (!currentExtras.podcastContinueQueue || PlaybackEngineBridge.snapshot.value.activeSource != PlaybackSource.OFFLINE) return
        if (EpisodeList.isQueueTitle(currentQueueTitle)) return
        val index = localPlayer.currentMediaItemIndex
        val played = currentOfflineQueue.take(index + 1)
        if (!PodcastCodec.isPodcastTrack(played.lastOrNull()) || localPlayer.mediaItemCount != currentOfflineQueue.size) return
        val now = currentOfflineQueue.drop(index + 1)
        val next = EpisodeOrder.upcoming(played, now, listenQueueTracks(), before.map { it.audioUrl }.toSet())
        // the next one may be loading already: what stays in place is not touched
        val same = now.zip(next).takeWhile { (a, b) -> a.uriString == b.uriString }.size
        if (same == now.size && same == next.size) return
        val from = index + 1 + same
        localPlayer.replaceMediaItems(from, localPlayer.mediaItemCount, next.drop(same).map { mediaItems.track(it) })
        currentOfflineQueue = played + next
        PlaybackEngineBridge.updateSnapshot { it.copy(currentQueueTracks = currentOfflineQueue, currentQueueIndex = index) }
    }

    override fun setRepeatMode(mode: RepeatModeOption) {
        if (PlaybackEngineBridge.snapshot.value.activeSource == PlaybackSource.OFFLINE) {
            applyPlayOrder(currentSettings.copy(repeatMode = mode))
        }
    }

    private fun mapRepeatMode(mode: RepeatModeOption): Int = when (mode) {
        RepeatModeOption.OFF -> Player.REPEAT_MODE_OFF
        RepeatModeOption.ALL -> Player.REPEAT_MODE_ALL
        RepeatModeOption.ONE -> Player.REPEAT_MODE_ONE
    }

    override fun playAudiobook(
        audiobook: Audiobook,
        chapterIndex: Int,
        positionMs: Long,
        applyAutoRewind: Boolean
    ) {
        hasUserInitiatedPlayback = true
        trueCrossfade.cancel()
        clearAbLoop()
        if (audiobook.chapters.isEmpty()) {
            PlaybackEngineBridge.updateSnapshot {
                it.copy(errorMessage = "Audiobook „${audiobook.title}” nie ma rozdziałów audio.")
            }
            return
        }
        if (PlaybackEngineBridge.snapshot.value.activeSource == PlaybackSource.AUDIOBOOK &&
            currentAudiobook?.id != audiobook.id
        ) {
            persistCurrentAudiobookProgress(force = true)
        }

        radio.stop()
        mediaLibrarySession?.player = sessionLocalPlayer

        var safeIdx = chapterIndex.coerceIn(0, audiobook.chapters.lastIndex)
        val rewindMs = if (applyAutoRewind && positionMs > 3000L) {
            currentSettings.audiobookAutoRewindSec * 1000L
        } else 0L
        var startPos = (positionMs - rewindMs).coerceAtLeast(0L)

        // If book was completed or parked at the very end of the final chapter, cleanly restart from 0:00
        val lastChapterDur = audiobook.chapters[safeIdx].durationMs
        val isAtEndOfBook = audiobook.isCompleted ||
            (safeIdx == audiobook.chapters.lastIndex && lastChapterDur > 2_000L && startPos >= lastChapterDur - 2_000L)
        val effectiveBook = if (isAtEndOfBook) {
            safeIdx = 0
            startPos = 0L
            serviceScope.launch(Dispatchers.IO) {
                app.libraryDatabase.setAudiobookCompleted(audiobook.id, false)
            }
            audiobook.copy(isCompleted = false, currentChapterIndex = 0, currentPositionMs = 0L)
        } else {
            audiobook
        }

        currentAudiobook = effectiveBook
        currentAudiobookSpeed = effectiveBook.playbackSpeed.coerceIn(0.6f, 2.5f)
        currentSkipSilence = effectiveBook.skipSilence
        currentLoudnessGainDb = effectiveBook.loudnessGainDb
        lastPersistedBookChapter = -1
        lastPersistedBookPosMs = -1L

        val activeChapter = effectiveBook.chapters[safeIdx]
        // Publish activeSource = AUDIOBOOK BEFORE prepare()/play() so localPlayerListener never ignores early callbacks!
        PlaybackEngineBridge.updateSnapshot { snap ->
            snap.copy(
                activeSource = PlaybackSource.AUDIOBOOK,
                currentAudiobook = effectiveBook,
                currentChapterIndex = safeIdx,
                playbackSpeed = currentAudiobookSpeed,
                skipSilence = currentSkipSilence,
                loudnessGainDb = currentLoudnessGainDb,
                liveTitle = effectiveBook.title,
                liveSubtitle = "${effectiveBook.author} · ${activeChapter.title}",
                liveArtworkPath = effectiveBook.artworkPath,
                positionMs = startPos,
                durationMs = activeChapter.durationMs,
                errorMessage = null,
                adGuard = snap.adGuard.copy(
                    isStrippingPreRoll = false,
                    isSkippingAd = false,
                    reason = null,
                    secondsRemaining = 0,
                    returnStationName = null
                )
            )
        }
        applyEffectiveDspForActiveSource()

        localPlayer.volume = startVolume
        localPlayer.shuffleModeEnabled = false
        localPlayer.repeatMode = Player.REPEAT_MODE_OFF
        localPlayer.skipSilenceEnabled = currentSkipSilence
        localPlayer.playbackParameters = PlaybackParameters(currentAudiobookSpeed)

        val items = effectiveBook.chapters.map { ch -> mediaItems.chapter(effectiveBook, ch) }

        localPlayer.setMediaItems(items, safeIdx, startPos)
        localPlayer.prepare()
        localPlayer.play()
        applyLoudnessGain(currentLoudnessGainDb)
        persistCurrentAudiobookProgress(force = true)
        persistLastSessionSnapshot(force = true)
    }

    override fun reloadAudiobookChapters(updated: Audiobook) {
        val old = currentAudiobook?.takeIf { it.id == updated.id } ?: return
        if (updated.chapters.isEmpty()) return
        val loaded = PlaybackEngineBridge.snapshot.value.activeSource == PlaybackSource.AUDIOBOOK && localPlayer.mediaItemCount > 0
        val at = if (loaded) {
            BookPosition.whole(old.chapters, localPlayer.currentMediaItemIndex, localPlayer.currentPosition)
        } else {
            BookPosition.whole(old.chapters, old.currentChapterIndex, old.currentPositionMs)
        }
        val (chapter, position) = BookPosition.locate(updated.chapters, at)
        val book = old.copy(chapters = updated.chapters, bookmarks = updated.bookmarks, currentChapterIndex = chapter, currentPositionMs = position)
        currentAudiobook = book
        lastPersistedBookChapter = -1
        if (!loaded) return
        clearAbLoop()
        // play / pause stays as it was
        localPlayer.setMediaItems(book.chapters.map { mediaItems.chapter(book, it) }, chapter, position)
        PlaybackEngineBridge.updateSnapshot {
            it.copy(
                currentAudiobook = book,
                currentChapterIndex = chapter,
                liveSubtitle = "${book.author} · ${book.chapters[chapter].title}",
                positionMs = position,
                durationMs = book.chapters[chapter].durationMs
            )
        }
        persistCurrentAudiobookProgress(force = true)
        persistLastSessionSnapshot(force = true)
    }

    override fun setAudiobookPlaybackSpeed(speed: Float) {
        val clamped = speed.coerceIn(0.6f, 2.5f)
        currentAudiobookSpeed = clamped
        if (PlaybackEngineBridge.snapshot.value.activeSource == PlaybackSource.AUDIOBOOK) {
            localPlayer.playbackParameters = PlaybackParameters(clamped)
            PlaybackEngineBridge.updateSnapshot { it.copy(playbackSpeed = clamped) }
            persistCurrentAudiobookProgress(force = true)
        }
    }

    override fun setAudiobookAudioFx(skipSilence: Boolean, loudnessGainDb: Int) {
        currentSkipSilence = skipSilence
        currentLoudnessGainDb = loudnessGainDb.coerceIn(0, 9)
        if (PlaybackEngineBridge.snapshot.value.activeSource == PlaybackSource.AUDIOBOOK) {
            localPlayer.skipSilenceEnabled = skipSilence
            applyLoudnessGain(currentLoudnessGainDb)
            PlaybackEngineBridge.updateSnapshot {
                it.copy(skipSilence = skipSilence, loudnessGainDb = currentLoudnessGainDb)
            }
            val book = currentAudiobook
            if (book != null) {
                serviceScope.launch(Dispatchers.IO) {
                    app.libraryDatabase.updateAudiobookAudioFx(book.id, skipSilence, currentLoudnessGainDb)
                }
            }
        }
    }

    override fun setSleepAtEpisodeChapterEnd(trackUri: String, chapterStartsMs: List<Long>) {
        setSleepTimerMinutes(0) // ends a running countdown
        episodes.sleepAtChapterEnd(trackUri, chapterStartsMs)
        PlaybackEngineBridge.updateSnapshot { it.copy(sleepTimerRemainingSec = SleepTimer.END_OF_EPISODE_CHAPTER) }
    }

    override fun setSleepTimerMinutes(minutes: Int) = sleepTimer.set(minutes)

    override fun seekByDelta(deltaMs: Long) {
        PlaybackEngineBridge.touched()
        val src = PlaybackEngineBridge.snapshot.value.activeSource
        if (src == PlaybackSource.OFFLINE || src == PlaybackSource.AUDIOBOOK) {
            // In the episode's own time: 30 s are 30 s of the episode at any speed, and adverts do not count.
            val track = if (src == PlaybackSource.OFFLINE) currentOfflineQueue.getOrNull(localPlayer.currentMediaItemIndex) else null
            val dur = (if (episodes.isYouTubeTrack(track)) episodes.currentMediaDurationMs(track) else localPlayer.duration).takeIf { it > 0L } ?: Long.MAX_VALUE
            val from = if (episodes.isYouTubeTrack(track)) episodes.currentMediaPositionMs(track) else localPlayer.currentPosition
            val target = (from + deltaMs).coerceIn(0L, dur)
            // an audiobook's position is saved right below, so it seeks at once
            if (src == PlaybackSource.OFFLINE && localPlayer.isPlaying) episodes.softSeek { episodes.seekToMediaMs(track, target) } else episodes.seekToMediaMs(track, target)
            if (src == PlaybackSource.AUDIOBOOK) persistCurrentAudiobookProgress(force = true)
        } else if (src == PlaybackSource.RADIO) {
            radio.seekBy(deltaMs)
        }
    }

    /** Starts playback of a browse-tree media id (radio:/audiobook:/offline:) on the main thread. */
    private fun startPlaybackForMediaId(mediaId: String) {
        when {
            mediaId.startsWith("podcastplay:") -> {
                val body = mediaId.removePrefix("podcastplay:")
                val idx = body.substringBefore(':').toIntOrNull() ?: return
                val feed = library.podcastFeedFor(body.substringAfter(':')) ?: return
                val ep = feed.episodes.getOrNull(idx) ?: return
                if (ep.isUpcoming(System.currentTimeMillis())) return // announced, not started yet
                // the episodes around this one (a feed can hold up to 1000)
                val from = (idx - 20).coerceAtLeast(0)
                val tracks = feed.episodes.subList(from, (idx + 100).coerceAtMost(feed.episodes.size))
                    .map { PodcastCodec.toTrack(feed.subscription, it) }
                val start = episodeStartMs(feed.subscription.feedUrl, ep)
                // the same as in the app: "Do posłuchania" follows when there is something on it
                val chosen = tracks[idx - from]
                val listFollows = currentExtras.podcastContinueQueue && listenQueueTracks().any { it.uriString != chosen.uriString }
                mainHandler.post {
                    if (listFollows) playOfflineQueue(feed.subscription.title, listOf(chosen), 0, start)
                    else playOfflineQueue(feed.subscription.title, tracks, idx - from, start)
                }
            }
            mediaId.startsWith("podgroupplay:") -> {
                val group = mediaId.removePrefix("podgroupplay:")
                val eps = library.newEpisodesOf(PodcastGroups.inGroup(cachedPodcasts, group, currentExtras))
                val first = eps.firstOrNull() ?: return
                val tracks = eps.map { PodcastCodec.toTrack(it.subscription, it.episode) }
                val start = episodeStartMs(first.subscription.feedUrl, first.episode)
                mainHandler.post { playOfflineQueue(group, tracks, 0, start) }
            }
            mediaId == LibraryBrowser.LISTEN_NEXT_ID -> {
                val next = library.listenNext()
                mainHandler.post { playEpisodes(next) }
            }
            mediaId.startsWith("epbookmark:") -> {
                val b = cachedEpisodeBookmarks.firstOrNull { it.createdAtMs == mediaId.removePrefix("epbookmark:").toLongOrNull() } ?: return
                val feed = b.toFeed()
                val track = PodcastCodec.toTrack(feed.subscription, feed.episodes[0])
                mainHandler.post { playOfflineQueue(b.podcast, listOf(track), 0, b.positionMs) }
            }
            mediaId.startsWith("podlistplay:") -> {
                val (list, items, idx) = library.resolveEpisodeListMediaId(mediaId) ?: return
                val item = items.getOrNull(idx) ?: return
                val tracks = items.map { PodcastCodec.toTrack(it.subscription, it.episode) }
                val start = episodeStartMs(item.subscription.feedUrl, item.episode)
                mainHandler.post { playOfflineQueue(list.queueTitle, tracks, idx, start) }
            }
            mediaId.startsWith("podqueue:") -> {
                val queue = library.listenQueue()
                val idx = mediaId.removePrefix("podqueue:").toIntOrNull() ?: return
                val item = queue.getOrNull(idx) ?: return
                val tracks = queue.map { PodcastCodec.toTrack(it.subscription, it.episode) }
                val start = episodeStartMs(item.subscription.feedUrl, item.episode)
                mainHandler.post { playOfflineQueue("Do posłuchania", tracks, idx, start) }
            }
            mediaId.startsWith("playlistplay:") -> {
                val (playlist, tracks, idx) = library.resolvePlaylistMediaId(mediaId) ?: return
                mainHandler.post { playOfflineQueue(playlist.name, tracks, idx) }
            }
            mediaId.startsWith("radio:") -> {
                val stId = mediaId.removePrefix("radio:")
                radio.stations.firstOrNull { it.id == stId }?.let { st ->
                    mainHandler.post { playStation(st) }
                }
            }
            mediaId.startsWith("bookmark:") -> {
                val (bookId, ch, pos) = BookmarkExport.parseMediaId(mediaId) ?: return
                PlaybackEngineBridge.cachedAudiobooks.value.firstOrNull { it.id == bookId }?.let { book ->
                    mainHandler.post { playAudiobook(book, ch, pos, applyAutoRewind = false) }
                }
            }
            mediaId.startsWith("audiobook:") -> {
                val bookId = mediaId.removePrefix("audiobook:")
                PlaybackEngineBridge.cachedAudiobooks.value.firstOrNull { it.id == bookId }?.let { book ->
                    mainHandler.post { playAudiobook(book) }
                }
            }
            mediaId.startsWith("offline:") -> {
                val uriStr = mediaId.removePrefix("offline:")
                val folders = PlaybackEngineBridge.cachedFolders.value
                val allTracks = OfflineLibraryOrganizer.allTracks(folders)
                val target = allTracks.firstOrNull { it.uriString == uriStr } ?: return
                // Queue the track's own folder (album context) instead of the whole library
                val folderTracks = folders.firstOrNull { it.uriString == target.folderUriString }?.tracks.orEmpty()
                val queue = folderTracks.ifEmpty { allTracks }
                val idx = queue.indexOfFirst { it.uriString == uriStr }.coerceAtLeast(0)
                val title = target.album.ifBlank { target.folderName.ifBlank { "Biblioteka" } }
                mainHandler.post { playOfflineQueue(title, queue, idx) }
            }
        }
    }

    override fun playFromSearch(query: String) {
        val best = library.searchLibraryItems(query).firstOrNull { it.mediaMetadata.isPlayable == true }
        if (best == null) {
            resumeIfSilent()
            return
        }
        startPlaybackForMediaId(best.mediaId)
    }

    override fun resumePlayback() {
        serviceScope.launch { resumeLastSession() }
    }

    private suspend fun resumeLastSession() {
        if (isAnythingPlaying() || isAnythingStarting()) return
        val snap = PlaybackEngineBridge.snapshot.value
        val hasLoadedState = when (snap.activeSource) {
            PlaybackSource.RADIO -> radioPlayer.mediaItemCount > 0 || radio.current != null
            else -> localPlayer.mediaItemCount > 0
        }
        if (hasRestoredLastSession || hasLoadedState) {
            togglePlayPause()
            return
        }
        val session = app.preferencesRepository.lastSessionFlow.first()
        when (session?.source) {
            PlaybackSource.OFFLINE -> {
                if (PodcastCodec.isEpisodeUrl(session.trackUri)) {
                    // a podcast is not in the music library: go on with it and with what follows it
                    if (playEpisodes(episodesAfterRestart(session))) return
                }
                val folders = withTimeoutOrNull(5_000L) {
                    PlaybackEngineBridge.cachedFolders.first { it.isNotEmpty() }
                }.orEmpty()
                val allTracks = OfflineLibraryOrganizer.allTracks(folders)
                val target = allTracks.firstOrNull { it.uriString == session.trackUri }
                if (target == null) {
                    playLastStation()
                    return
                }
                val folderTracks = folders.firstOrNull { it.uriString == target.folderUriString }?.tracks.orEmpty()
                val queue = folderTracks.ifEmpty { listOf(target) }
                val idx = queue.indexOfFirst { it.uriString == target.uriString }.coerceAtLeast(0)
                val title = session.queueTitle.ifBlank { target.album.ifBlank { target.folderName } }
                playOfflineQueue(title, queue, idx)
                if (session.positionMs > 0L) localPlayer.seekTo(idx, session.positionMs)
            }
            PlaybackSource.AUDIOBOOK -> {
                val books = withTimeoutOrNull(5_000L) {
                    PlaybackEngineBridge.cachedAudiobooks.first { it.isNotEmpty() }
                }.orEmpty()
                val book = books.firstOrNull { it.id == session.audiobookId && it.chapters.isNotEmpty() }
                if (book != null) playAudiobook(book) else resumeLatestAudiobook()
            }
            else -> playLastStation()
        }
    }

    /** The queue "Słuchaj dalej", from where its first episode was left. False when it is empty. */
    private fun playEpisodes(items: List<QueuedEpisode>): Boolean {
        val first = items.firstOrNull() ?: return false
        val tracks = items.map { PodcastCodec.toTrack(it.subscription, it.episode) }
        playOfflineQueue(ListenNext.TITLE, tracks, 0, episodeStartMs(first.subscription.feedUrl, first.episode))
        return true
    }

    override fun toggleListenNext() = listenNext(pauseIfPlaying = true)

    override fun playListenNext() = listenNext(pauseIfPlaying = false)

    /** [onEmpty]: there was nothing to play. */
    private fun listenNext(pauseIfPlaying: Boolean, onEmpty: () -> Unit = {}) {
        val snap = PlaybackEngineBridge.snapshot.value
        val episodeLoaded = snap.activeSource == PlaybackSource.OFFLINE && localPlayer.mediaItemCount > 0 &&
            localPlayer.playbackState != Player.STATE_ENDED &&
            PodcastCodec.isEpisode(currentOfflineQueue.getOrNull(localPlayer.currentMediaItemIndex))
        if (episodeLoaded) {
            if (pauseIfPlaying || !localPlayer.playWhenReady) togglePlayPause()
            return
        }
        serviceScope.launch {
            loadPodcastState()
            if (!playEpisodes(withContext(Dispatchers.IO) { library.listenNext() })) {
                Toast.makeText(this@RadioMediaService, R.string.listen_next_empty, Toast.LENGTH_LONG).show()
                onEmpty()
            }
        }
    }

    /**
     * The widget's "Słuchaj dalej" with the app closed: Android wants a notification within seconds
     * of such a start. It has the id of the player's own one, which takes its place.
     */
    private fun startListenNextForeground() {
        quietly {
            val channelId = DefaultMediaNotificationProvider.DEFAULT_CHANNEL_ID
            getSystemService(android.app.NotificationManager::class.java)?.createNotificationChannel(
                NotificationChannel(
                    channelId,
                    getString(DefaultMediaNotificationProvider.DEFAULT_CHANNEL_NAME_RESOURCE_ID),
                    android.app.NotificationManager.IMPORTANCE_LOW
                )
            )
            ServiceCompat.startForeground(
                this,
                DefaultMediaNotificationProvider.DEFAULT_NOTIFICATION_ID,
                NotificationCompat.Builder(this, channelId)
                    .setSmallIcon(R.drawable.ic_widget_play)
                    .setContentTitle(getString(R.string.listen_next_title))
                    .setContentText(getString(R.string.listen_next_starting))
                    .setSilent(true)
                    .build(),
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PLAYBACK else 0
            )
        }
    }

    override fun playLastStation() {
        serviceScope.launch { lastStation()?.let(::playStation) }
    }

    private suspend fun lastStation(): RadioStation? {
        val lastId = app.preferencesRepository.lastSessionFlow.first()?.stationId.orEmpty()
        return radio.current
            ?: radio.stations.firstOrNull { it.id == lastId }
            ?: radio.stations.firstOrNull { it.id == currentSettings.defaultStationId }
            ?: radio.stations.firstOrNull()
    }

    /** The wake-up alarm: what it plays, its notification and the fade-in. */
    private val alarm by lazy {
        AlarmPlayback(
            service = this,
            app = app,
            scope = serviceScope,
            player = this,
            stations = { radio.stations },
            lastStation = ::lastStation,
            resume = ::resumeLastSession,
            isAnythingPlaying = ::isAnythingPlaying,
            isWanted = {
                if (PlaybackEngineBridge.snapshot.value.activeSource == PlaybackSource.RADIO) radioPlayer.playWhenReady else localPlayer.playWhenReady
            },
            setVolume = ::setAllPlayersVolume
        )
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            AlarmScheduler.ACTION_ALARM_PLAY -> {
                alarm.start(intent.getStringExtra(AlarmScheduler.EXTRA_CONFIG)?.let(pl.radiodrive.app.alarm.AlarmConfig::decode))
                return START_NOT_STICKY
            }
            AlarmScheduler.ACTION_ALARM_STOP -> {
                alarm.stop()
                return START_NOT_STICKY
            }
            AlarmScheduler.ACTION_ALARM_SNOOZE -> {
                alarm.snooze()
                return START_NOT_STICKY
            }
            ACTION_LISTEN_NEXT -> {
                startListenNextForeground()
                listenNext(pauseIfPlaying = true, onEmpty = {
                    ServiceCompat.stopForeground(this, ServiceCompat.STOP_FOREGROUND_REMOVE)
                    if (!radioPlayer.playWhenReady && !localPlayer.playWhenReady) stopSelf(startId)
                })
                return START_NOT_STICKY
            }
        }
        return super.onStartCommand(intent, flags, startId)
    }

    private fun setAllPlayersVolume(volume: Float) {
        localPlayer.volume = volume
        radio.setVolume(volume)
    }

    /** The next volume of the series a finished book belongs to. */
    private fun nextVolumeAfter(book: Audiobook, books: List<Audiobook>): Audiobook? =
        AudiobookSeries.next(book.id, AudiobookSeries.all(books, currentExtras.bookSeries))?.book

    private fun isAnythingPlaying() = radio.isPlaying || localPlayer.isPlaying

    /** Wants to play, but the sound is still loading. */
    private fun isLocalStarting() = localPlayer.playWhenReady && localPlayer.playbackState == Player.STATE_BUFFERING

    private fun isAnythingStarting() = radio.isStarting || isLocalStarting()

    /** For everything that means "play" (Bluetooth, voice): never pauses what is only connecting. */
    private fun resumeIfSilent() {
        if (!isAnythingPlaying() && !isAnythingStarting()) togglePlayPause()
    }

    override fun pausePlayback() {
        radio.pause()
        if (localPlayer.playWhenReady) {
            localPlayer.pause()
            if (PlaybackEngineBridge.snapshot.value.activeSource == PlaybackSource.AUDIOBOOK) persistCurrentAudiobookProgress(force = true)
        }
        if (PlaybackEngineBridge.snapshot.value.activeSource != PlaybackSource.RADIO) {
            PlaybackEngineBridge.updateSnapshot { it.copy(isBuffering = false) }
        }
    }

    override fun stopAlarm() = alarm.stop()

    override fun snoozeAlarm() = alarm.snooze()

    /** Of whatever starts now: quiet while the alarm fades in. */
    private val startVolume: Float get() = if (alarm.isFading) AlarmPlayback.FADE_FROM else 1f

    override fun resumeLatestAudiobook() {
        serviceScope.launch {
            val current = currentAudiobook
            if (current?.isCompleted == true) {
                val next = nextVolumeAfter(current, PlaybackEngineBridge.cachedAudiobooks.value)
                if (next != null) {
                    playAudiobook(next)
                    return@launch
                }
            }
            if (current != null && current.chapters.isNotEmpty()) {
                if (PlaybackEngineBridge.snapshot.value.activeSource == PlaybackSource.AUDIOBOOK) {
                    resumeIfSilent()
                } else {
                    playAudiobook(current)
                }
                return@launch
            }
            val books = withTimeoutOrNull(5_000L) {
                PlaybackEngineBridge.cachedAudiobooks.first { it.isNotEmpty() }
            }.orEmpty()
            val last = books.filter { it.lastPlayedAtMs > 0L }.maxByOrNull { it.lastPlayedAtMs }
            val book = last?.takeIf { it.isCompleted }?.let { nextVolumeAfter(it, books) } ?: books
                .filter { it.chapters.isNotEmpty() && !it.isCompleted && it.lastPlayedAtMs > 0L }
                .maxByOrNull { it.lastPlayedAtMs }
                ?: return@launch
            playAudiobook(book)
        }
    }

    override fun togglePlayPause() {
        val src = PlaybackEngineBridge.snapshot.value.activeSource
        if (src == PlaybackSource.OFFLINE || src == PlaybackSource.AUDIOBOOK) {
            if (localPlayer.isPlaying || isLocalStarting()) {
                pausePlayback()
            } else {
                val finishedBook = currentAudiobook?.takeIf { src == PlaybackSource.AUDIOBOOK && localPlayer.playbackState == Player.STATE_ENDED }
                if (finishedBook != null) {
                    playAudiobook(finishedBook, 0, 0L)
                    return
                }
                if (localPlayer.playbackState == Player.STATE_ENDED) {
                    localPlayer.seekTo(0, 0L)
                } else if (src == PlaybackSource.AUDIOBOOK && currentSettings.audiobookAutoRewindSec > 0) {
                    val back = (localPlayer.currentPosition - currentSettings.audiobookAutoRewindSec * 1000L)
                        .coerceAtLeast(0L)
                    localPlayer.seekTo(back)
                }
                if (localPlayer.playbackState == Player.STATE_IDLE) localPlayer.prepare()
                localPlayer.play()
                if (isLocalStarting()) PlaybackEngineBridge.updateSnapshot { it.copy(isBuffering = true) }
            }
        } else {
            radio.togglePlayPause()
        }
    }

    override fun skipNext() {
        PlaybackEngineBridge.touched()
        val src = PlaybackEngineBridge.snapshot.value.activeSource
        if (src == PlaybackSource.OFFLINE || src == PlaybackSource.AUDIOBOOK) {
            if (localPlayer.hasNextMediaItem()) localPlayer.seekToNextMediaItem()
            else if (src == PlaybackSource.OFFLINE && localPlayer.mediaItemCount > 0) localPlayer.seekTo(0, 0L)
        } else {
            radio.neighbour(1)?.let { playStation(it) }
        }
    }

    override fun skipPrevious() {
        PlaybackEngineBridge.touched()
        val src = PlaybackEngineBridge.snapshot.value.activeSource
        if (src == PlaybackSource.OFFLINE || src == PlaybackSource.AUDIOBOOK) {
            if (localPlayer.currentPosition > 4000L) localPlayer.seekTo(0L)
            else if (localPlayer.hasPreviousMediaItem()) localPlayer.seekToPreviousMediaItem()
            else if (src == PlaybackSource.OFFLINE && localPlayer.mediaItemCount > 0) {
                localPlayer.seekTo(localPlayer.mediaItemCount - 1, 0L)
            }
        } else {
            radio.neighbour(-1)?.let { playStation(it) }
        }
    }

    /** The present place of the book or episode in the player. */
    private fun placeNow(): Place? {
        val index = localPlayer.currentMediaItemIndex
        return when (PlaybackEngineBridge.snapshot.value.activeSource) {
            PlaybackSource.AUDIOBOOK -> currentAudiobook?.takeIf { localPlayer.mediaItemCount == it.chapters.size }
                ?.let { PlaceNow.of(it, index, localPlayer.currentPosition.coerceAtLeast(0L)) }
            PlaybackSource.OFFLINE -> currentOfflineQueue.getOrNull(index)?.takeIf { PodcastCodec.isPodcastTrack(it) }
                ?.let { PlaceNow.of(it, episodes.currentMediaPositionMs(it), episodes.currentMediaDurationMs(it)) }
            PlaybackSource.RADIO -> null
        }
    }

    override fun goToPlace(place: Place) {
        if (placeNow()?.id != place.id) return
        PlaybackEngineBridge.touched()
        if (place.isBook) {
            val (chapter, positionMs) = place.inBook(currentAudiobook?.chapters.orEmpty())
            localPlayer.seekTo(chapter, positionMs)
            persistCurrentAudiobookProgress(force = true)
        } else {
            episodes.seekToMediaMs(currentOfflineQueue.getOrNull(localPlayer.currentMediaItemIndex), place.positionMs)
        }
        progressWake.trySend(Unit)
    }

    override fun seekTo(positionMs: Long) {
        PlaybackEngineBridge.touched()
        val src = PlaybackEngineBridge.snapshot.value.activeSource
        if (src == PlaybackSource.OFFLINE || src == PlaybackSource.AUDIOBOOK) {
            // The seek bar shows the episode's time at the played speed (see the ticker).
            val track = if (src == PlaybackSource.OFFLINE) currentOfflineQueue.getOrNull(localPlayer.currentMediaItemIndex) else null
            if (episodes.isYouTubeTrack(track)) episodes.seekToMediaMs(track, (positionMs.coerceAtLeast(0L) * episodes.mediaTimeFactor(track)).toLong())
            else localPlayer.seekTo(positionMs.coerceAtLeast(0L))
            if (src == PlaybackSource.AUDIOBOOK) persistCurrentAudiobookProgress(force = true)
        }
    }

    override fun setShuffle(enabled: Boolean) {
        if (PlaybackEngineBridge.snapshot.value.activeSource == PlaybackSource.OFFLINE) {
            applyPlayOrder(currentSettings.copy(shuffleOffline = enabled))
        }
    }

    override fun cycleAbLoop() {
        val src = PlaybackEngineBridge.snapshot.value.activeSource
        if (src != PlaybackSource.OFFLINE && src != PlaybackSource.AUDIOBOOK) return
        val pos = localPlayer.currentPosition.coerceAtLeast(0L)
        val curA = abLoopStartMs
        val curB = abLoopEndMs
        when {
            curA == null -> {
                abLoopStartMs = pos
                abLoopEndMs = null
            }
            curB == null -> {
                if (pos > curA + 1000L) {
                    abLoopEndMs = pos
                    localPlayer.seekTo(curA)
                } else {
                    // Too close to A: shift A forward or clear
                    abLoopStartMs = null
                    abLoopEndMs = null
                }
            }
            else -> {
                abLoopStartMs = null
                abLoopEndMs = null
            }
        }
        PlaybackEngineBridge.updateSnapshot {
            it.copy(abLoopStartMs = abLoopStartMs, abLoopEndMs = abLoopEndMs)
        }
    }

    override fun clearAbLoop() {
        if (abLoopStartMs == null && abLoopEndMs == null) return
        abLoopStartMs = null
        abLoopEndMs = null
        PlaybackEngineBridge.updateSnapshot {
            it.copy(abLoopStartMs = null, abLoopEndMs = null)
        }
    }

    // ==================== ANDROID AUTO / MEDIA BROWSER TREE ====================

    override fun onGetSession(controllerInfo: MediaSession.ControllerInfo): MediaLibrarySession? {
        return mediaLibrarySession
    }

    override fun onTaskRemoved(rootIntent: Intent?) {
        if (PlaybackEngineBridge.snapshot.value.activeSource == PlaybackSource.AUDIOBOOK) {
            persistCurrentAudiobookProgress(force = true)
        }
        persistLastSessionSnapshot(force = true)
        if (!radioPlayer.playWhenReady && !localPlayer.playWhenReady) {
            stopSelf()
        }
    }

    private fun isLosslessTrackFilename(track: OfflineTrack?): Boolean {
        val name = (track?.fileName?.ifBlank { track.uriString } ?: "").lowercase(Locale.US)
        return name.endsWith(".flac") || name.endsWith(".wav") || name.endsWith(".alac") ||
            name.endsWith(".aiff") || name.endsWith(".aif") || name.endsWith(".wv") || name.endsWith(".ape")
    }

    override fun onDestroy() {
        YouTubeAudioEngine.shutdown()
        if (PlaybackEngineBridge.snapshot.value.activeSource == PlaybackSource.AUDIOBOOK) {
            persistCurrentAudiobookProgress(force = true)
        }
        persistLastSessionSnapshot(force = true)
        listening.flush()
        episodes.deleteFinishedPodcastDownloads(keepCurrent = false)
        audiophileProcessor.dspCore.onSpectrumFrame = null
        audiophileProcessor.dspCore.onMasteringTelemetry = null
        radioAudiophileProcessor.dspCore.onSpectrumFrame = null
        radioAudiophileProcessor.dspCore.onMasteringTelemetry = null
        clearSpectrum()
        PlaybackEngineBridge.clearMasteringTelemetry()
        roadSpeed.stop()
        quietly { audioManager?.unregisterAudioDeviceCallback(audioDeviceCallback) }
        PlaybackEngineBridge.commandReceiver = null
        val lastSnap = PlaybackEngineBridge.snapshot.value
        PlayerWidgetProvider.update(
            applicationContext,
            PlayerWidgetProvider.WidgetState(
                title = lastSnap.liveTitle.ifBlank { lastSnap.currentStation?.name.orEmpty() },
                serviceAlive = false
            )
        )
        updateWifiLock(false)
        quietly { unregisterReceiver(bluetoothReceiver) }
        quietly { unregisterReceiver(unlockReceiver) }
        radioDsp.release()
        localDsp.release()
        sleepTimer.release()
        alarm.release()
        progressJob?.cancel()
        serviceScope.cancel()
        mediaLibrarySession?.release()
        mediaLibrarySession = null
        localPlayer.removeListener(localPlayerListener)
        radio.release()
        trueCrossfade.release()
        localPlayer.release()
        super.onDestroy()
    }

    companion object {
        private const val TAG = "RadioMediaService"
        /** "Słuchaj dalej" from a widget, also with the app closed. */
        const val ACTION_LISTEN_NEXT = "pl.radiodrive.app.action.SERVICE_LISTEN_NEXT"
    }
}
