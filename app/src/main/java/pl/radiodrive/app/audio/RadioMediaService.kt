package pl.radiodrive.app.audio

import androidx.core.net.toUri
import android.Manifest
import android.annotation.SuppressLint
import android.app.PendingIntent
import android.bluetooth.BluetoothA2dp
import android.bluetooth.BluetoothProfile
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.location.Location
import android.location.LocationListener
import android.location.LocationManager
import android.media.AudioDeviceCallback
import android.media.AudioDeviceInfo
import android.media.AudioManager
import android.net.wifi.WifiManager
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import androidx.annotation.OptIn
import androidx.core.content.ContextCompat
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.Metadata
import androidx.media3.common.PlaybackException
import androidx.media3.common.PlaybackParameters
import androidx.media3.common.Player
import androidx.media3.common.Tracks
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.DefaultHttpDataSource
import androidx.media3.exoplayer.DefaultLoadControl
import androidx.media3.exoplayer.DefaultRenderersFactory
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.audio.AudioSink
import androidx.media3.exoplayer.audio.DefaultAudioSink
import androidx.media3.exoplayer.hls.HlsMediaSource
import androidx.media3.exoplayer.source.MediaSource
import androidx.media3.exoplayer.source.ProgressiveMediaSource
import androidx.media3.extractor.metadata.icy.IcyInfo
import androidx.media3.session.CommandButton
import androidx.media3.session.LibraryResult
import androidx.media3.session.SessionCommand
import androidx.media3.session.SessionError
import androidx.media3.session.SessionResult
import androidx.media3.session.MediaLibraryService
import androidx.media3.session.MediaConstants
import androidx.media3.session.MediaSession
import com.google.common.collect.ImmutableList
import com.google.common.util.concurrent.Futures
import com.google.common.util.concurrent.ListenableFuture
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import pl.radiodrive.app.MainActivity
import pl.radiodrive.app.RadioDriveApp
import pl.radiodrive.app.data.DefaultStations
import pl.radiodrive.app.data.OfflineLibraryOrganizer
import pl.radiodrive.app.data.SmartLibraryEngine
import pl.radiodrive.app.model.AdGuardStatus
import pl.radiodrive.app.model.AdSkipAction
import pl.radiodrive.app.model.AppSettings
import pl.radiodrive.app.model.Audiobook
import pl.radiodrive.app.model.DeviceAudioProfile
import pl.radiodrive.app.model.LastSessionState
import pl.radiodrive.app.model.OfflineFolder
import pl.radiodrive.app.model.OfflineSortOrder
import pl.radiodrive.app.model.OfflineTrack
import pl.radiodrive.app.model.PlaybackSource
import pl.radiodrive.app.model.RadioStation
import pl.radiodrive.app.model.RepeatModeOption
import pl.radiodrive.app.util.quietly

@OptIn(UnstableApi::class)
class RadioMediaService : MediaLibraryService(), ServiceCommandReceiver {

    private val mainHandler = Handler(Looper.getMainLooper())
    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

    private lateinit var app: RadioDriveApp
    private lateinit var radioPlayer: ExoPlayer
    private lateinit var localPlayer: ExoPlayer
    private lateinit var adFallbackPlayer: ExoPlayer
    private lateinit var acousticAnalyzer: AcousticAdAnalyzerProcessor

    private lateinit var icyDataSourceFactory: AdStrippingIcyDataSource.Factory
    private lateinit var fallbackIcyDataSourceFactory: AdStrippingIcyDataSource.Factory
    private lateinit var hlsHttpFactory: DefaultHttpDataSource.Factory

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
    private lateinit var timeshift: RadioTimeshiftController
    private val radioAudiophileProcessor = SonoraAudiophileProcessor()

    private val bluetoothReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            if (intent?.action == BluetoothA2dp.ACTION_CONNECTION_STATE_CHANGED) {
                val state = intent.getIntExtra(BluetoothProfile.EXTRA_STATE, BluetoothProfile.STATE_DISCONNECTED)
                if (state == BluetoothProfile.STATE_CONNECTED) {
                    if (currentSettings.bluetoothAutoPlay && !radioPlayer.isPlaying && !localPlayer.isPlaying) {
                        togglePlayPause()
                    }
                } else if (state == BluetoothProfile.STATE_DISCONNECTED) {
                    saveAutoParkingSnapshotIfAudiobook()
                }
            }
        }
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

    private val adDetector = AdDetector()

    private var currentSettings: AppSettings = AppSettings()
    private var resolvedStations: List<RadioStation> = DefaultStations.list
    private var currentStation: RadioStation? = DefaultStations.list.first()
    private var usingBackupUrl = false
    /**
     * Stations whose custom ICY/ad-stripping source delivered nothing: they are then played
     * through Media3's own HTTP + ICY stack (no pre-roll stripping, but they start).
     */
    private val plainHttpStationIds = mutableSetOf<String>()
    private var radioStartWatchdog: Job? = null
    /** How long a station may stay "connecting" before the next fallback kicks in. */
    @androidx.annotation.VisibleForTesting
    internal var radioStartTimeoutMs = 20_000L
    private var currentFolder: OfflineFolder? = null
    private var currentOfflineQueue: List<OfflineTrack> = emptyList()
    private var currentQueueTitle: String = ""
    private var currentAudiobook: Audiobook? = null
    private var currentAudiobookSpeed: Float = 1.0f
    private var currentSkipSilence: Boolean = false
    private var currentLoudnessGainDb: Int = 0

    private var adCountdownJob: Job? = null
    private var sleepTimerJob: Job? = null
    private var reconnectJob: Job? = null
    private var progressJob: Job? = null
    private var reconnectAttempt = 0
    private var offlineFallbackCursor = 0
    private var isAdOverrideActive = false
    private var isManualAdOverride = false
    private var sleepAtEndOfChapter = false
    @Volatile private var sleepExtendRequested = false
    private val sleepShakeListener by lazy {
        pl.radiodrive.app.system.ShakeListener(this) { sleepExtendRequested = true }
    }
    private var lastPersistedBookPosMs = -1L
    private var lastPersistedBookChapter = -1
    private var lastPersistedSessionKey: String = ""
    private var hasUserInitiatedPlayback = false
    private var hasRestoredLastSession = false

    private var abLoopStartMs: Long? = null
    private var abLoopEndMs: Long? = null

    private var activeDeviceKey: String = "SPEAKER"
    private var activeDeviceLabel: String = "Głośnik telefonu"
    private var savedDeviceProfiles: Map<String, DeviceAudioProfile> = emptyMap()
    private var isApplyingDeviceProfile = false
    private var lastSystemVolumeFraction: Double = 1.0
    private var audioManager: AudioManager? = null
    private var locationManager: LocationManager? = null
    private var isGpsListening: Boolean = false
    private var smoothedGpsSpeedKmh: Double = 0.0

    private val gpsSpeedListener = object : LocationListener {
        override fun onLocationChanged(location: Location) {
            val rawKmh = if (location.hasSpeed()) location.speed * 3.6 else 0.0
            smoothedGpsSpeedKmh = RoadNoiseAcousticEngine.smoothSpeedKmh(smoothedGpsSpeedKmh, rawKmh)
            applyEffectiveDspForActiveSource()
        }

        @Deprecated("Deprecated in API 29")
        override fun onStatusChanged(provider: String?, status: Int, extras: Bundle?) {}
        override fun onProviderEnabled(provider: String) {}
        override fun onProviderDisabled(provider: String) {
            smoothedGpsSpeedKmh = 0.0
            applyEffectiveDspForActiveSource()
        }
    }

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
        pl.radiodrive.app.audio.youtube.YouTubeAudioEngine.init(this)

        val audioAttributes = AudioAttributes.Builder()
            .setUsage(C.USAGE_MEDIA)
            .setContentType(C.AUDIO_CONTENT_TYPE_MUSIC)
            .build()

        // Layer 3: Real-time PCM acoustic ad classifier (active on commercial music stations)
        acousticAnalyzer = AcousticAdAnalyzerProcessor(
            isAnalysisEnabled = {
                val st = currentStation
                PlaybackEngineBridge.snapshot.value.activeSource == PlaybackSource.RADIO &&
                    currentSettings.adSkipEnabled &&
                    currentSettings.acousticAdDetectionEnabled &&
                    st != null &&
                    !st.isAdFree &&
                    !st.isTalkHeavy
            },
            onAcousticSignal = { signal ->
                mainHandler.post { handleAcousticSignal(signal) }
            }
        )

        icyDataSourceFactory = AdStrippingIcyDataSource.Factory(
            stripPreRoll = { currentSettings.adSkipEnabled },
            listener = object : IcyStreamEventListener {
                override fun onPreRollSkipState(
                    isSkipping: Boolean,
                    reason: String?,
                    estimatedDurationMs: Long?
                ) {
                    mainHandler.post {
                        PlaybackEngineBridge.updateSnapshot { snap ->
                            snap.copy(
                                isBuffering = isSkipping || snap.isBuffering,
                                adGuard = snap.adGuard.copy(
                                    isStrippingPreRoll = isSkipping,
                                    reason = if (isSkipping) reason else snap.adGuard.reason
                                )
                            )
                        }
                    }
                }

                override fun onIcyMetadataReceived(rawMetadata: String, streamTitle: String?) {
                    mainHandler.post {
                        handleIncomingRadioMetadata(
                            rawTitle = streamTitle,
                            rawArtist = null,
                            rawIcyMetadata = rawMetadata
                        )
                    }
                }
            }
        )

        fallbackIcyDataSourceFactory = AdStrippingIcyDataSource.Factory(
            stripPreRoll = { true },
            listener = object : IcyStreamEventListener {
                override fun onPreRollSkipState(isSkipping: Boolean, reason: String?, estimatedDurationMs: Long?) {}
                override fun onIcyMetadataReceived(rawMetadata: String, streamTitle: String?) {}
            }
        )

        hlsHttpFactory = DefaultHttpDataSource.Factory()
            .setUserAgent(pl.radiodrive.app.util.AppHttp.STREAM_USER_AGENT)
            .setAllowCrossProtocolRedirects(true)
            .setConnectTimeoutMs(10_000)
            .setReadTimeoutMs(12_000)

        val radioRenderersFactory = object : DefaultRenderersFactory(this) {
            override fun buildAudioSink(
                context: Context,
                enableFloatOutput: Boolean,
                enableAudioTrackPlaybackParams: Boolean
            ): AudioSink {
                val delegate = DefaultAudioSink.Builder(context)
                    .setEnableFloatOutput(true)
                    .setEnableAudioOutputPlaybackParameters(false)
                    // Not setAudioProcessors(): Media3 would append silence skipping + Sonic AFTER the
                    // DSP, and they reject its float output ("Unhandled input format", no radio).
                    .setAudioProcessorChain(
                        AudiophileAudioProcessorChain(radioAudiophileProcessor, listOf(acousticAnalyzer))
                    )
                    .build()
                return AudiophileHiResAudioSink(delegate, radioAudiophileProcessor)
            }
        }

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
                    .setAudioProcessorChain(AudiophileAudioProcessorChain(audiophileProcessor))
                    .build()
                return AudiophileHiResAudioSink(delegate, audiophileProcessor)
            }
        }.setExtensionRendererMode(DefaultRenderersFactory.EXTENSION_RENDERER_MODE_PREFER)

        // Files start at once; YouTube episodes get their own start / after-stall thresholds.
        val hiResLocalLoadControl = pl.radiodrive.app.audio.youtube.YouTubeAwareLoadControl(
            DefaultLoadControl.Builder()
                .setBufferDurationsMs(20_000, 60_000, 1_000, 2_500)
                .setPrioritizeTimeOverSizeThresholds(false)
                .build(),
            youTubeActive = { youTubeBuffering }
        )

        val radioLoadControl = DefaultLoadControl.Builder()
            .setBufferDurationsMs(15_000, 45_000, 1_500, 3_500)
            .build()

        radioPlayer = ExoPlayer.Builder(this, radioRenderersFactory)
            .setLoadControl(radioLoadControl)
            .setAudioAttributes(audioAttributes, true)
            .setHandleAudioBecomingNoisy(true)
            .setWakeMode(C.WAKE_MODE_NETWORK)
            .build()
        radioPlayer.addListener(radioPlayerListener)

        // ytaudio:// (YouTube channels) is the PCM of YouTube's own player, piped in as WAV;
        // everything else goes through the usual file / content / http sources.
        val localSourceFactory = androidx.media3.exoplayer.source.DefaultMediaSourceFactory(
            pl.radiodrive.app.audio.youtube.SchemeRoutingDataSource.Factory(androidx.media3.datasource.DefaultDataSource.Factory(this))
        )
        localPlayer = ExoPlayer.Builder(this, localAudiophileRenderersFactory)
            .setMediaSourceFactory(localSourceFactory)
            .setLoadControl(hiResLocalLoadControl)
            .setAudioAttributes(audioAttributes, true)
            .setHandleAudioBecomingNoisy(true)
            .setWakeMode(C.WAKE_MODE_LOCAL)
            .build()
        localPlayer.addListener(localPlayerListener)
        localPlayer.addAnalyticsListener(object : androidx.media3.exoplayer.analytics.AnalyticsListener {
            private var lastLogMs = 0L
            private var count = 0

            override fun onAudioUnderrun(
                eventTime: androidx.media3.exoplayer.analytics.AnalyticsListener.EventTime,
                bufferSize: Int,
                bufferSizeMs: Long,
                elapsedSinceLastFeedMs: Long
            ) {
                // The sound card ran dry (heard as a crackle): note it for "Zgłoś problem".
                count++
                val now = android.os.SystemClock.elapsedRealtime()
                if (now - lastLogMs < 10_000L) return
                lastLogMs = now
                val track = currentOfflineQueue.getOrNull(localPlayer.currentMediaItemIndex)
                val what = if (isYouTubeTrack(track)) "YouTube" else "lokalne"
                pl.radiodrive.app.util.AppLog.w("Player", "przerwa w wyjściu audio ($what): $count×, bufor $bufferSizeMs ms, ${elapsedSinceLastFeedMs} ms bez danych")
                count = 0
            }
        })

        adFallbackPlayer = ExoPlayer.Builder(this)
            .setAudioAttributes(audioAttributes, false)
            .setHandleAudioBecomingNoisy(false)
            .build()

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
        timeshift = RadioTimeshiftController(
            context = this,
            player = radioPlayer,
            mainHandler = mainHandler,
            stripPreRoll = { currentSettings.adSkipEnabled },
            onPreRollState = { isSkipping, reason ->
                PlaybackEngineBridge.updateSnapshot { snap ->
                    snap.copy(
                        isBuffering = isSkipping || snap.isBuffering,
                        adGuard = snap.adGuard.copy(
                            isStrippingPreRoll = isSkipping,
                            reason = if (isSkipping) reason else snap.adGuard.reason
                        )
                    )
                }
            },
            onTitle = { raw, title -> handleIncomingRadioMetadata(rawTitle = title, rawArtist = null, rawIcyMetadata = raw) },
            onTitleMarked = { savePendingRadioSong() }
        )
        trueCrossfade = TrueCrossfadeController(localPlayer, crossfadeTailPlayer, mainHandler, audiophileProcessor, crossfadeTailProcessor)

        initWifiLock()

        val launchIntent = Intent(this, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
        }
        val sessionActivity = PendingIntent.getActivity(
            this,
            0,
            launchIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        mediaLibrarySession = MediaLibrarySession.Builder(this, radioPlayer, libraryCallback)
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
        locationManager = getSystemService(Context.LOCATION_SERVICE) as? LocationManager
        val (initKey, initLabel) = detectActiveAudioDeviceIdentity()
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
                resolvedStations = stations
                if (PlaybackEngineBridge.snapshot.value.activeSource == PlaybackSource.OFFLINE) {
                    localPlayer.shuffleModeEnabled = settings.shuffleOffline
                    localPlayer.repeatMode = mapRepeatMode(settings.repeatMode)
                }

                if (currentStation == null) {
                    currentStation = stations.firstOrNull { it.id == settings.defaultStationId }
                        ?: stations.firstOrNull()
                } else {
                    val refreshed = stations.firstOrNull { it.id == currentStation?.id }
                    if (refreshed != null) {
                        currentStation = refreshed
                    } else if (!radioPlayer.isPlaying) {
                        currentStation = stations.firstOrNull()
                    }
                }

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
                        currentStation = currentStation,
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

    private fun hasDspSettingsChanged(a: AppSettings, b: AppSettings): Boolean =
        a.bitPerfectDirect != b.bitPerfectDirect ||
            a.eqEnabled != b.eqEnabled ||
            a.eqPreset != b.eqPreset ||
            a.eqBandGainsDb != b.eqBandGainsDb ||
            a.bassBoostStrength != b.bassBoostStrength ||
            a.stereoWidthPercent != b.stereoWidthPercent ||
            a.crossfeedEnabled != b.crossfeedEnabled ||
            a.tubeWarmthPercent != b.tubeWarmthPercent ||
            a.carCompressorEnabled != b.carCompressorEnabled ||
            a.limiterEnabled != b.limiterEnabled ||
            a.psychoacousticContourEnabled != b.psychoacousticContourEnabled ||
            a.replayGainMode != b.replayGainMode ||
            a.replayGainPreampDb != b.replayGainPreampDb

    private fun buildDeviceProfileFromSettings(key: String, label: String, s: AppSettings) =
        DeviceAudioProfile(
            deviceKey = key,
            deviceLabel = label,
            bitPerfectDirect = s.bitPerfectDirect,
            eqEnabled = s.eqEnabled,
            eqPreset = s.eqPreset,
            eqBandGainsDb = s.eqBandGainsDb,
            bassBoostStrength = s.bassBoostStrength,
            stereoWidthPercent = s.stereoWidthPercent,
            crossfeedEnabled = s.crossfeedEnabled,
            tubeWarmthPercent = s.tubeWarmthPercent,
            carCompressorEnabled = s.carCompressorEnabled,
            limiterEnabled = s.limiterEnabled,
            psychoacousticContourEnabled = s.psychoacousticContourEnabled
        )

    private fun detectActiveAudioDeviceIdentity(): Pair<String, String> {
        val am = audioManager ?: return "SPEAKER" to "Głośnik telefonu"
        val outputs = am.getDevices(AudioManager.GET_DEVICES_OUTPUTS)
        val preferred = outputs.firstOrNull {
            it.type == AudioDeviceInfo.TYPE_USB_DEVICE ||
                it.type == AudioDeviceInfo.TYPE_USB_HEADSET ||
                it.type == AudioDeviceInfo.TYPE_USB_ACCESSORY
        } ?: outputs.firstOrNull {
            it.type == AudioDeviceInfo.TYPE_BLUETOOTH_A2DP ||
                (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S && it.type == AudioDeviceInfo.TYPE_BLE_HEADSET)
        } ?: outputs.firstOrNull {
            it.type == AudioDeviceInfo.TYPE_WIRED_HEADPHONES ||
                it.type == AudioDeviceInfo.TYPE_WIRED_HEADSET
        } ?: outputs.firstOrNull {
            it.type == AudioDeviceInfo.TYPE_BUILTIN_SPEAKER
        }
        if (preferred == null) return "SPEAKER" to "Głośnik telefonu"
        val name = preferred.productName?.toString()?.trim().orEmpty()
        return when (preferred.type) {
            AudioDeviceInfo.TYPE_USB_DEVICE,
            AudioDeviceInfo.TYPE_USB_HEADSET,
            AudioDeviceInfo.TYPE_USB_ACCESSORY -> {
                val lbl = name.ifBlank { "USB DAC" }
                "USB:$lbl" to lbl
            }
            AudioDeviceInfo.TYPE_BLUETOOTH_A2DP -> {
                val lbl = name.ifBlank { "Bluetooth Audio" }
                "BT:$lbl" to lbl
            }
            AudioDeviceInfo.TYPE_WIRED_HEADPHONES,
            AudioDeviceInfo.TYPE_WIRED_HEADSET -> "WIRED" to "Słuchawki przewodowe"
            else -> if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S &&
                preferred.type == AudioDeviceInfo.TYPE_BLE_HEADSET
            ) {
                val lbl = name.ifBlank { "Bluetooth LE" }
                "BT:$lbl" to lbl
            } else {
                "SPEAKER" to "Głośnik telefonu"
            }
        }
    }

    private fun handleAudioOutputDeviceChanged() {
        val (newKey, newLabel) = detectActiveAudioDeviceIdentity()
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

    private fun readSystemMusicVolumeFraction(): Double {
        val am = audioManager ?: return 1.0
        val maxVol = am.getStreamMaxVolume(AudioManager.STREAM_MUSIC).coerceAtLeast(1)
        val curVol = am.getStreamVolume(AudioManager.STREAM_MUSIC).coerceIn(0, maxVol)
        return curVol.toDouble() / maxVol.toDouble()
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

    @SuppressLint("MissingPermission")
    private fun updateGpsRoadNoiseTracker() {
        val lm = locationManager ?: return
        val shouldListen = currentSettings.roadNoiseDspEnabled && !currentSettings.bitPerfectDirect
        val hasPerm = ContextCompat.checkSelfPermission(this, Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED ||
            ContextCompat.checkSelfPermission(this, Manifest.permission.ACCESS_COARSE_LOCATION) == PackageManager.PERMISSION_GRANTED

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
            if (!shouldListen && smoothedGpsSpeedKmh > 0.0) {
                smoothedGpsSpeedKmh = 0.0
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
                        val st = resolvedStations.firstOrNull { it.id == session.stationId }
                            ?: resolvedStations.firstOrNull() ?: return@collect
                        hasRestoredLastSession = true
                        currentStation = st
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
                        localPlayer.shuffleModeEnabled = settings.shuffleOffline
                        localPlayer.repeatMode = mapRepeatMode(settings.repeatMode)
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

    private fun persistLastSessionSnapshot(force: Boolean = false) {
        val snap = PlaybackEngineBridge.snapshot.value
        val state = when (snap.activeSource) {
            PlaybackSource.RADIO -> {
                val stId = currentStation?.id ?: snap.currentStation?.id ?: return
                LastSessionState(source = PlaybackSource.RADIO, stationId = stId)
            }
            PlaybackSource.OFFLINE -> {
                val track = currentOfflineQueue.getOrNull(localPlayer.currentMediaItemIndex) ?: snap.currentTrack ?: return
                // the episode's own time (unaffected by YouTube ads and scaled speed)
                val pos = currentMediaPositionMs(track)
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
                val st = currentStation ?: snap.currentStation ?: return
                pl.radiodrive.app.data.RecentPlay(
                    kind = pl.radiodrive.app.data.RecentKind.RADIO,
                    title = st.name,
                    subtitle = "Radio",
                    artwork = st.faviconUrl,
                    playedAtMs = now,
                    stationId = st.id
                )
            }
            PlaybackSource.OFFLINE -> {
                val track = currentOfflineQueue.getOrNull(localPlayer.currentMediaItemIndex) ?: snap.currentTrack ?: return
                val duration = currentMediaDurationMs(track)
                if (pl.radiodrive.app.data.PodcastCodec.isPodcastTrack(track)) {
                    pl.radiodrive.app.data.RecentPlay(
                        kind = pl.radiodrive.app.data.RecentKind.PODCAST,
                        title = track.title,
                        subtitle = track.artist,
                        artwork = track.artworkPath,
                        positionMs = state.positionMs,
                        durationMs = duration,
                        playedAtMs = now,
                        trackUri = track.uriString,
                        feedUrl = pl.radiodrive.app.data.PodcastCodec.feedUrlOf(track).orEmpty()
                    )
                } else {
                    pl.radiodrive.app.data.RecentPlay(
                        kind = pl.radiodrive.app.data.RecentKind.MUSIC,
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
                pl.radiodrive.app.data.RecentPlay(
                    kind = pl.radiodrive.app.data.RecentKind.AUDIOBOOK,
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
        val moved = kotlin.math.abs(entry.positionMs - lastRecentPositionMs) >= 15_000L
        if (!force && entry.id == lastRecentId && !moved) return
        lastRecentId = entry.id
        lastRecentPositionMs = entry.positionMs
        app.applicationScope.launch { app.preferencesRepository.upsertRecentPlay(entry) }
    }

    private var autoEqRaw: String? = null
    private var autoEqDecoded: pl.radiodrive.app.data.ParametricEq? = null

    private fun autoEqFor(raw: String?): pl.radiodrive.app.data.ParametricEq? {
        if (raw != autoEqRaw) {
            autoEqRaw = raw
            autoEqDecoded = pl.radiodrive.app.data.AutoEq.decode(raw)
        }
        return autoEqDecoded
    }

    private fun applyEffectiveDspForActiveSource() {
        val pureDirect = currentSettings.bitPerfectDirect
        // Headphone correction for the current output (none in Bit-Perfect Direct).
        val autoEq = if (pureDirect) null else autoEqFor(currentExtras.autoEqByDevice[activeDeviceKey])
        val radioProfile = AudioDspController.resolveEffectiveProfile(
            source = PlaybackSource.RADIO,
            isTalkHeavyStation = currentStation?.isTalkHeavy == true,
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
            maxOf(smoothedGpsSpeedKmh, currentSettings.simulatedSpeedKmh.toDouble())
        } else 0.0
        val roadComp = if (currentSettings.roadNoiseDspEnabled && !pureDirect) {
            RoadNoiseAcousticEngine.computeCompensation(
                speedKmh = effectiveSpeedKmh,
                profile = currentSettings.carCabinProfile,
                isSpeechSource = isAudiobook || (activeSrc == PlaybackSource.RADIO && currentStation?.isTalkHeavy == true)
            )
        } else RoadNoiseCompensation()

        // Salon mode: masking compensation while the dryer runs (never in Bit-Perfect Direct).
        val salon = currentExtras.salon
        val salonProfile = if (salon.enabled && !pureDirect) salon.profileFor(activeDeviceKey) else null
        val salonOn = salonProfile != null && (salon.manualActive || (salon.autoDetect && SalonRuntime.dryerDetected.value))
        val radioSpeech = salonOn && salon.speechClarity && currentStation?.isTalkHeavy == true
        val localSpeech = salonOn && salon.speechClarity && (isAudiobook ||
            (activeSrc == PlaybackSource.OFFLINE && pl.radiodrive.app.data.PodcastCodec.isPodcastTrack(currentOfflineQueue.getOrNull(localPlayer.currentMediaItemIndex))))
        val radioSalon = if (salonOn) pl.radiodrive.app.data.SalonMode.dspTarget(salonProfile, salon.strengthPercent, radioSpeech) else null
        val localSalon = if (salonOn) pl.radiodrive.app.data.SalonMode.dspTarget(salonProfile, salon.strengthPercent, localSpeech) else null
        salonActiveNow = salonOn
        // Hearing correction for these headphones (never in Bit-Perfect Direct).
        val hearing = currentExtras.hearing
        val hearingTarget = if (hearing.enabled && !pureDirect) {
            hearing.profileFor(activeDeviceKey)?.let { pl.radiodrive.app.data.HearingCorrection.dspTarget(it, hearing.strengthPercent) }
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

        lastSystemVolumeFraction = readSystemMusicVolumeFraction()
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
                    pl.radiodrive.app.data.PodcastCodec.isEpisode(currentOfflineQueue.getOrNull(localPlayer.currentMediaItemIndex))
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

    /** Correction applied right now (set in [applyEffectiveDspForActiveSource]). */
    private var salonActiveNow = false
    private var salonBreak: pl.radiodrive.app.data.BreakTracker? = null
    private var salonBreakLimit = 0

    /** Once a second: Salon mode volume cap and break reminder. */
    private fun salonTick(audible: Boolean) {
        val salon = currentExtras.salon
        if (salonActiveNow && salon.volumeCapPercent > 0) {
            val am = audioManager
            if (am != null) {
                quietly {
                    val max = am.getStreamMaxVolume(AudioManager.STREAM_MUSIC)
                    val cap = pl.radiodrive.app.data.SalonMode.volumeCapIndex(salon.volumeCapPercent, max)
                    if (am.getStreamVolume(AudioManager.STREAM_MUSIC) > cap) am.setStreamVolume(AudioManager.STREAM_MUSIC, cap, 0)
                }
            }
        }
        val limit = if (salon.enabled) salon.breakReminderMin else 0
        if (limit != salonBreakLimit) {
            salonBreakLimit = limit
            salonBreak = if (limit > 0) pl.radiodrive.app.data.BreakTracker(limit) else null
        }
        if (salonBreak?.tick(1_000L, audible && salonActiveNow) == true) {
            pl.radiodrive.app.work.MaintenanceWorker.notify(
                this, SALON_BREAK_NOTIFICATION_ID,
                getString(pl.radiodrive.app.R.string.salon_break_title),
                getString(pl.radiodrive.app.R.string.salon_break_text, limit),
                channelId = "salon_break", channelName = "Tryb Salon: przerwy"
            )
        }
    }

    private fun startProgressTicker() {
        progressJob?.cancel()
        progressJob = serviceScope.launch {
            var tickCount = 0
            while (isActive) {
                val src = PlaybackEngineBridge.snapshot.value.activeSource
                val audible = if (src == PlaybackSource.RADIO) radioPlayer.isPlaying else localPlayer.isPlaying
                if (audible) {
                    val heard = if (src == PlaybackSource.OFFLINE) currentOfflineQueue.getOrNull(localPlayer.currentMediaItemIndex) else null
                    val episode = pl.radiodrive.app.data.PodcastCodec.isEpisode(heard)
                    val k = pl.radiodrive.app.data.ListeningStats.sourceKey(src, episode)
                    if (episode && heard != null) {
                        val url = pl.radiodrive.app.data.PodcastCodec.feedUrlOf(heard).orEmpty()
                        pendingPodcastMs[url] = heard.artist to ((pendingPodcastMs[url]?.second ?: 0L) + 250L)
                    }
                    pendingListeningMs[k] = (pendingListeningMs[k] ?: 0L) + 250L
                    if (src == PlaybackSource.OFFLINE) countTrackPlayIfDue()
                }
                if (tickCount % 120 == 0) flushListeningStats() // every ~30 s
                if (tickCount % 4 == 0) salonTick(audible)
                if (src == PlaybackSource.RADIO && tickCount % 4 == 0) updateTimeshiftSnapshot()
                if (src == PlaybackSource.OFFLINE || src == PlaybackSource.AUDIOBOOK) {
                    val rawPos = localPlayer.currentPosition.coerceAtLeast(0L)
                    val rawDur = localPlayer.duration.takeIf { it > 0L } ?: 0L
                    val chIdx = localPlayer.currentMediaItemIndex.coerceAtLeast(0)
                    val curTrack = if (src == PlaybackSource.OFFLINE) currentOfflineQueue.getOrNull(chIdx) else null
                    // For YouTube, hide the WAV ad-headroom slack from the UI seek bar so 0..100% maps to the video.
                    val dur = shownDurationMs(curTrack) ?: rawDur
                    // Adverts lengthen the stream, not the video: show the video's time (at the played speed).
                    val pos = shownPositionMs(curTrack) ?: rawPos

                    // A-B Repeat Loop check (auto-loops smoothly between A and B)
                    val loopStart = abLoopStartMs
                    val loopEnd = abLoopEndMs
                    if (loopStart != null && loopEnd != null && localPlayer.isPlaying && pos >= loopEnd) {
                        if (isYouTubeTrack(curTrack)) seekToMediaMs(curTrack, (loopStart * mediaTimeFactor(curTrack)).toLong())
                        else localPlayer.seekTo(loopStart)
                    }

                    // ISO-226 Psychoacoustic Contour live volume tracking
                    if (currentSettings.psychoacousticContourEnabled && !currentSettings.bitPerfectDirect) {
                        val volFrac = readSystemMusicVolumeFraction()
                        if (kotlin.math.abs(volFrac - lastSystemVolumeFraction) > 0.02) {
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
                    val inSleepFade = PlaybackEngineBridge.snapshot.value.sleepTimerRemainingSec in 1..30 || alarmFadeActive
                    // True crossfade (two players) replaces the volume envelope below when switched on.
                    val trueXfadeOn = currentExtras.trueCrossfade && currentSettings.crossfadeSeconds > 0
                    if (trueXfadeOn && !inSleepFade && !currentSettings.bitPerfectDirect && src == PlaybackSource.OFFLINE) {
                        val thisTrack = currentOfflineQueue.getOrNull(localPlayer.currentMediaItemIndex)
                        val nextTrack = currentOfflineQueue.getOrNull(localPlayer.nextMediaItemIndex)
                        val eligible = localPlayer.repeatMode != Player.REPEAT_MODE_ONE &&
                            !GaplessPolicy.isContinuous(thisTrack, nextTrack) &&
                            !pl.radiodrive.app.data.PodcastCodec.isPodcastTrack(thisTrack)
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
                        if (kotlin.math.abs(localPlayer.volume - targetVol) > 0.03f) {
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
                    if (src == PlaybackSource.OFFLINE && tickCount % 2 == 0) {
                        skipSponsorSegmentIfNeeded()
                        skipOutroIfNeeded()
                    }
                }
                tickCount++
                delay(250L)
            }
        }
    }

    private fun observeWidgetState() {
        serviceScope.launch {
            PlaybackEngineBridge.snapshot
                .map { snap ->
                    val isRadio = snap.activeSource == PlaybackSource.RADIO
                    pl.radiodrive.app.widget.PlayerWidgetProvider.WidgetState(
                        title = snap.liveTitle.ifBlank { snap.currentStation?.name.orEmpty() },
                        subtitle = snap.liveSubtitle,
                        isPlaying = snap.isPlaying,
                        serviceAlive = true,
                        artworkPath = snap.liveArtworkPath.ifBlank { if (isRadio) snap.currentStation?.faviconUrl.orEmpty() else "" },
                        progressPermille = if (isRadio) -1 else pl.radiodrive.app.widget.PlayerWidgetProvider.progressPermille(snap.positionMs, snap.durationMs),
                        isRadio = isRadio,
                        salonShown = snap.salonAvailable,
                        salonOn = snap.salonActive
                    )
                }
                .distinctUntilChanged()
                .collect { state ->
                    // Artwork is decoded (or downloaded) only when a 2x2 widget is on the home screen.
                    val art = if (pl.radiodrive.app.widget.PlayerWidgetProvider.hasLargeWidget(applicationContext)) {
                        withContext(Dispatchers.IO) { pl.radiodrive.app.widget.WidgetArtwork.load(applicationContext, state.artworkPath) }
                    } else null
                    pl.radiodrive.app.widget.PlayerWidgetProvider.update(applicationContext, state, art)
                    pl.radiodrive.app.widget.PlaybackTileService.requestRefresh(applicationContext)
                    pl.radiodrive.app.widget.SalonTileService.requestRefresh(applicationContext)
                }
        }
    }

    /** User playlists mirrored from DataStore for the Android Auto browse tree. */
    @Volatile
    private var cachedPlaylists: List<pl.radiodrive.app.data.UserPlaylist> = emptyList()

    @Volatile
    private var cachedPodcasts: List<pl.radiodrive.app.data.PodcastSubscription> = emptyList()

    @Volatile
    private var cachedPodcastProgress: Map<String, Long> = emptyMap()

    @Volatile
    private var currentExtras: pl.radiodrive.app.data.ExtrasSettings = pl.radiodrive.app.data.ExtrasSettings()

    private fun observePodcastsAndExtras() {
        serviceScope.launch { app.preferencesRepository.podcastsFlow.collect { cachedPodcasts = it } }
        serviceScope.launch { app.preferencesRepository.podcastProgressFlow.collect { cachedPodcastProgress = it } }
        serviceScope.launch { app.preferencesRepository.episodeBookmarksFlow.collect { cachedEpisodeBookmarks = it } }
        serviceScope.launch {
            app.preferencesRepository.extrasFlow.collect { extras ->
                val before = currentExtras
                currentExtras = extras
                if (before.podcastPrefs != extras.podcastPrefs) mainHandler.post { applyPodcastSpeedIfNeeded() }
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

    private var cachedEpisodeBookmarks: List<pl.radiodrive.app.data.EpisodeBookmark> = emptyList()

    private var outroTrackUri: String? = null
    private var outroLastMs = 0L

    /**
     * "Pomijaj końcówkę": ends the episode the chosen time before its end and goes on to the next.
     * Only when playing runs into that part; moving there on purpose plays it.
     */
    private fun skipOutroIfNeeded() {
        val track = currentOfflineQueue.getOrNull(localPlayer.currentMediaItemIndex)
        val feedUrl = pl.radiodrive.app.data.PodcastCodec.feedUrlOf(track)
        if (track == null || feedUrl == null || !localPlayer.isPlaying) { outroTrackUri = null; return }
        val outroMs = currentExtras.prefsFor(feedUrl).skipOutroSec * 1000L
        val pos = currentMediaPositionMs(track)
        val before = if (outroTrackUri == track.uriString) outroLastMs else pos
        outroTrackUri = track.uriString
        outroLastMs = pos
        if (!pl.radiodrive.app.data.PodcastAutomation.entersOutro(before, pos, currentMediaDurationMs(track), outroMs)) return
        pl.radiodrive.app.util.AppLog.i("Podcasty", "końcówka pominięta (${outroMs / 1000} s): ${track.title}")
        PlaybackEngineBridge.postUserMessage("Pominięto końcówkę odcinka")
        finishedPodcastDownloads += track.uriString
        app.applicationScope.launch { app.preferencesRepository.finishPodcastEpisode(track.uriString) }
        if (sleepAtEndOfChapter || !localPlayer.hasNextMediaItem()) {
            sleepAtEndOfChapter = false
            localPlayer.pause()
            PlaybackEngineBridge.updateSnapshot { it.copy(sleepTimerRemainingSec = 0) }
        } else {
            localPlayer.seekToNextMediaItem()
            applyPodcastSpeedIfNeeded()
            skipPodcastIntroIfNeeded()
        }
    }

    /** Per-podcast speed for the episode now playing (music keeps 1.0x). */
    private fun applyPodcastSpeedIfNeeded() {
        if (PlaybackEngineBridge.snapshot.value.activeSource != PlaybackSource.OFFLINE) return
        val track = currentOfflineQueue.getOrNull(localPlayer.currentMediaItemIndex)
        val podcastSpeed = if (pl.radiodrive.app.data.PodcastCodec.isPodcastTrack(track) && track != null) {
            currentExtras.prefsFor(track.folderUriString.removePrefix(pl.radiodrive.app.data.PodcastCodec.FOLDER_PREFIX)).speed
        } else 1.0f
        val youTube = isYouTubeTrack(track)
        // YouTube's own player speeds up (keeping the voice's pitch); ExoPlayer stays at 1x then.
        val playerSpeed = if (youTube) 1.0f else podcastSpeed
        if (localPlayer.playbackParameters.speed != playerSpeed) {
            localPlayer.playbackParameters = PlaybackParameters(playerSpeed)
        }
        if (youTube && kotlin.math.abs(pl.radiodrive.app.audio.youtube.YouTubeAudioEngine.speed - podcastSpeed) > 0.01f) {
            // The stream's timeline depends on the speed: open it again at the same moment of the video.
            val mediaMs = currentMediaPositionMs(track)
            pl.radiodrive.app.audio.youtube.YouTubeAudioEngine.setSpeed(podcastSpeed)
            if (localPlayer.mediaItemCount > 0 && localPlayer.playbackState != Player.STATE_IDLE) {
                val items = (0 until localPlayer.mediaItemCount).map { localPlayer.getMediaItemAt(it) }
                val index = localPlayer.currentMediaItemIndex
                val playing = localPlayer.playWhenReady
                val streamMs = (mediaMs / podcastSpeed).toLong()
                // until the page has caught up, the clock still describes the stream at the old speed
                pl.radiodrive.app.data.YouTubeChannels.videoIdOf(track?.uriString.orEmpty())?.let { id ->
                    pendingSeek = PendingSeek(id, streamMs, mediaMs, pl.radiodrive.app.audio.youtube.YouTubeAudioEngine.streamOpens, android.os.SystemClock.elapsedRealtime())
                }
                localPlayer.setMediaItems(items, index, streamMs)
                localPlayer.prepare()
                localPlayer.playWhenReady = playing
            }
        }
        if (PlaybackEngineBridge.snapshot.value.playbackSpeed != podcastSpeed) {
            PlaybackEngineBridge.updateSnapshot { it.copy(playbackSpeed = podcastSpeed) }
        }
    }

    /** Cover bars: frames measured in bursts are shown at the pace of the sound. */
    private val spectrumPacer by lazy {
        SpectrumPacer({ r, delay -> mainHandler.postDelayed(r, delay) }, { PlaybackEngineBridge.updateLiveSpectrum(it) })
    }

    private fun clearSpectrum() {
        spectrumPacer.clear()
        PlaybackEngineBridge.clearLiveSpectrum()
    }

    // ---------- SponsorBlock: skipping marked sponsor reads etc. in YouTube episodes ----------

    private var sponsorVideoId: String? = null
    private var sponsorCategoriesKey: Set<String> = emptySet()
    private var sponsorSegments: List<pl.radiodrive.app.data.SponsorBlock.Segment> = emptyList()
    private val sponsorSkipped = mutableSetOf<Pair<Long, Long>>()

    private fun skipSponsorSegmentIfNeeded() {
        val track = currentOfflineQueue.getOrNull(localPlayer.currentMediaItemIndex)
        if (!isYouTubeTrack(track) || track == null || !currentExtras.sponsorBlock) return
        val videoId = pl.radiodrive.app.data.YouTubeChannels.videoIdOf(track.uriString) ?: return
        val categories = currentExtras.sponsorBlockCategories.toSet()
        if (videoId != sponsorVideoId || categories != sponsorCategoriesKey) {
            sponsorVideoId = videoId
            sponsorCategoriesKey = categories
            sponsorSegments = emptyList()
            sponsorSkipped.clear()
            serviceScope.launch(kotlinx.coroutines.Dispatchers.IO) {
                val found = pl.radiodrive.app.data.SponsorBlock.fetch(videoId, categories)
                pl.radiodrive.app.util.AppLog.i(
                    "SponsorBlock",
                    "$videoId: " + when {
                        found == null -> "brak odpowiedzi"
                        found.isEmpty() -> "brak zaznaczonych fragmentów"
                        else -> found.joinToString { "${it.category} ${it.startMs / 1000}–${it.endMs / 1000} s" }
                    }
                )
                mainHandler.post {
                    if (sponsorVideoId == videoId && sponsorCategoriesKey == categories) {
                        sponsorSegments = found.orEmpty()
                    }
                }
            }
            return
        }
        if (sponsorSegments.isEmpty() || !localPlayer.isPlaying) return
        val mediaMs = currentMediaPositionMs(track)
        val segment = pl.radiodrive.app.data.SponsorBlock.segmentAt(sponsorSegments, mediaMs) ?: return
        // once per fragment: going back into it on purpose plays it
        if (!sponsorSkipped.add(segment.startMs to segment.endMs)) return
        softSeek { seekToMediaMs(track, segment.endMs) }
        val seconds = (segment.endMs - maxOf(segment.startMs, mediaMs)) / 1000
        val what = pl.radiodrive.app.data.SponsorBlock.label(segment)
        PlaybackEngineBridge.postUserMessage("Pominięto: $what ($seconds s)")
        // with the time, so a click someone heard can be matched to a jump
        pl.radiodrive.app.util.AppLog.i("SponsorBlock", "$videoId: pominięto $what, ${mediaMs / 1000}→${segment.endMs / 1000} s")
    }

    /**
     * A jump without a click: the sound is turned down over ~60 ms, then [seek] runs (the DSP
     * fades the new spot in). Skipped when the user moved to another item meanwhile.
     */
    private fun softSeek(seek: () -> Unit) {
        val index = localPlayer.currentMediaItemIndex
        val volume = localPlayer.volume
        val steps = 4
        for (i in 1..steps) {
            mainHandler.postDelayed({
                if (localPlayer.currentMediaItemIndex == index) localPlayer.volume = volume * (1f - i.toFloat() / steps)
            }, i * SOFT_SEEK_STEP_MS)
        }
        mainHandler.postDelayed({
            if (localPlayer.currentMediaItemIndex == index) seek()
            localPlayer.volume = volume
        }, steps * SOFT_SEEK_STEP_MS + 5L)
    }

    /** A YouTube seek the page has not caught up with yet: the clock still describes the old spot. */
    private class PendingSeek(val videoId: String, val streamMs: Long, val mediaMs: Long, val opens: Int, val atMs: Long)

    private var pendingSeek: PendingSeek? = null

    /**
     * Seeks to [mediaMs] of the episode's own time. A YouTube stream opened again at x starts at
     * x × speed of the video, while audio already buffered may be shifted by adverts: the target is
     * looked up in the buffer first, and otherwise the stream is opened at the right moment.
     */
    private fun seekToMediaMs(track: OfflineTrack?, mediaMs: Long) {
        val id = track?.takeIf { isYouTubeTrack(it) }?.let { pl.radiodrive.app.data.YouTubeChannels.videoIdOf(it.uriString) }
        if (id == null) {
            localPlayer.seekTo(mediaMs.coerceAtLeast(0L))
            return
        }
        val engine = pl.radiodrive.app.audio.youtube.YouTubeAudioEngine
        val target = mediaMs.coerceAtLeast(0L)
        val now = localPlayer.currentPosition
        val buffered = localPlayer.bufferedPosition
        val inBuffer = if (pendingSeek == null) engine.bufferedPositionFor(id, target, now, buffered - 500L) else null
        if (inBuffer != null) {
            localPlayer.seekTo(inBuffer)
            return
        }
        val streamMs = (target / mediaTimeFactor(track)).toLong()
        pendingSeek = PendingSeek(id, streamMs, target, engine.streamOpens, android.os.SystemClock.elapsedRealtime())
        if (streamMs in now..buffered && localPlayer.mediaItemCount > 0) {
            // That position is buffered but holds another moment of the video (adverts): drop the buffer.
            val items = (0 until localPlayer.mediaItemCount).map { localPlayer.getMediaItemAt(it) }
            val playing = localPlayer.playWhenReady
            localPlayer.setMediaItems(items, localPlayer.currentMediaItemIndex, streamMs)
            localPlayer.prepare()
            localPlayer.playWhenReady = playing
        } else {
            localPlayer.seekTo(streamMs)
        }
    }

    /** Read by the load control on the playback thread: the current item is a YouTube stream. */
    @Volatile
    private var youTubeBuffering = false

    private var stallStartedMs = 0L
    private var wasReady = false

    /**
     * "Zgłoś problem": when a YouTube episode stops to buffer while playing, notes where, what the
     * page was doing and how long it took, so stalls can be told apart (advert, network, page).
     */
    private fun noteYouTubeStall(state: Int) {
        val track = currentOfflineQueue.getOrNull(localPlayer.currentMediaItemIndex)
        youTubeBuffering = isYouTubeTrack(track)
        if (!youTubeBuffering || track == null) { wasReady = false; return }
        val id = pl.radiodrive.app.data.YouTubeChannels.videoIdOf(track.uriString) ?: return
        val now = android.os.SystemClock.elapsedRealtime()
        when (state) {
            Player.STATE_BUFFERING -> if (wasReady && localPlayer.playWhenReady) {
                stallStartedMs = now
                val at = pl.radiodrive.app.util.TimeFormatters.formatTimestamp(currentMediaPositionMs(track))
                pl.radiodrive.app.util.AppLog.w("YouTubeAudio", "$id: buforowanie w $at (${pl.radiodrive.app.audio.youtube.YouTubeAudioEngine.describeState()})")
            }
            Player.STATE_READY -> {
                if (stallStartedMs > 0L) {
                    pl.radiodrive.app.util.AppLog.i("YouTubeAudio", "$id: gra dalej po ${(now - stallStartedMs) / 100 / 10.0} s")
                    stallStartedMs = 0L
                }
            }
        }
        wasReady = state == Player.STATE_READY
    }

    private fun isYouTubeTrack(track: OfflineTrack?): Boolean =
        track != null && pl.radiodrive.app.data.YouTubeChannels.isYouTubeAudio(track.uriString)

    /**
     * Player time to the episode's own time: a sped-up YouTube stream is shorter than the video
     * (1 h at 1.5x plays for 40 min), so positions are scaled for saving, resuming and skipping.
     */
    private fun mediaTimeFactor(track: OfflineTrack? = currentOfflineQueue.getOrNull(localPlayer.currentMediaItemIndex)): Float =
        if (isYouTubeTrack(track)) pl.radiodrive.app.audio.youtube.YouTubeAudioEngine.speed else 1f

    /** Real episode position in media ms (for YouTube uses the video's own clock, immune to ads). */
    private fun currentMediaPositionMs(track: OfflineTrack?): Long {
        if (track != null && isYouTubeTrack(track)) {
            val id = pl.radiodrive.app.data.YouTubeChannels.videoIdOf(track.uriString)
            if (id != null) {
                pendingSeek?.let { p ->
                    val waiting = p.videoId == id && p.opens == pl.radiodrive.app.audio.youtube.YouTubeAudioEngine.streamOpens &&
                        android.os.SystemClock.elapsedRealtime() - p.atMs < 10_000L
                    if (waiting) return p.mediaMs + ((localPlayer.currentPosition - p.streamMs).coerceAtLeast(0L) * mediaTimeFactor(track)).toLong()
                    pendingSeek = null
                }
                // what is heard now, not where the page already is (it runs ahead by the buffer)
                pl.radiodrive.app.audio.youtube.YouTubeAudioEngine.mediaTimeMsAt(id, localPlayer.currentPosition)?.let { return it }
            }
        }
        return (localPlayer.currentPosition.coerceAtLeast(0L) * mediaTimeFactor(track)).toLong()
    }

    /**
     * What the seek bars show for a YouTube episode (app, notification, Android Auto): the video's
     * time at the speed it plays. Null for anything else, where the player's own time is right.
     */
    private fun shownPositionMs(track: OfflineTrack?): Long? {
        if (!isYouTubeTrack(track)) return null
        val pos = (currentMediaPositionMs(track) / mediaTimeFactor(track)).toLong()
        return shownDurationMs(track)?.let { pos.coerceAtMost(it) } ?: pos
    }

    private fun shownDurationMs(track: OfflineTrack?): Long? =
        if (!isYouTubeTrack(track)) null
        else (currentMediaDurationMs(track) / mediaTimeFactor(track)).toLong().takeIf { it > 0L }

    /** [localPlayer] for the media session. */
    private val sessionLocalPlayer: Player by lazy {
        EpisodeTimePlayer(localPlayer, object : EpisodeTime {
            private val track: OfflineTrack?
                get() = if (PlaybackEngineBridge.snapshot.value.activeSource != PlaybackSource.OFFLINE) null
                else currentOfflineQueue.getOrNull(localPlayer.currentMediaItemIndex)
            override fun positionMs(): Long? = shownPositionMs(track)
            override fun durationMs(): Long? = shownDurationMs(track)
            override fun seekTo(positionMs: Long) = this@RadioMediaService.seekTo(positionMs)
        })
    }

    /** Real episode duration in media ms (for YouTube excludes the WAV container's ad headroom). */
    private fun currentMediaDurationMs(track: OfflineTrack?): Long {
        if (track != null && isYouTubeTrack(track)) {
            val id = pl.radiodrive.app.data.YouTubeChannels.videoIdOf(track.uriString)
            if (id != null) {
                pl.radiodrive.app.audio.youtube.YouTubeAudioEngine.loadedDurationMs(id)?.let { return it }
            }
            val f = mediaTimeFactor(track).toDouble()
            return localPlayer.duration.takeIf { it > 0L }
                ?.let { (pl.radiodrive.app.audio.youtube.YouTubeAudioDataSource.videoSecondsFor(it / 1000.0, f) * 1000.0).toLong() }
                ?.takeIf { it > 0L } ?: track.durationMs
        }
        return localPlayer.duration.takeIf { it > 0L } ?: (track?.durationMs ?: 0L)
    }

    /** After an automatic move to the next episode, jumps over its intro. */
    private fun skipPodcastIntroIfNeeded() {
        val track = currentOfflineQueue.getOrNull(localPlayer.currentMediaItemIndex) ?: return
        if (!pl.radiodrive.app.data.PodcastCodec.isPodcastTrack(track)) return
        val skip = currentExtras.prefsFor(track.folderUriString.removePrefix(pl.radiodrive.app.data.PodcastCodec.FOLDER_PREFIX)).skipIntroSec
        val stored = cachedPodcastProgress[track.uriString]?.takeIf { it > 0L } ?: 0L
        val target = pl.radiodrive.app.data.PodcastAutomation.startPositionMs(stored, skip, track.durationMs)
        val f = mediaTimeFactor(track)
        if (target > localPlayer.currentPosition * f + 1_000L) localPlayer.seekTo((target / f).toLong())
    }

    private var currentSessionButtons: List<CommandButton> =
        SessionButtons.build(SessionButtons.State(PlaybackSource.RADIO))

    override fun addEpisodeBookmark(note: String) {
        val track = currentOfflineQueue.getOrNull(localPlayer.currentMediaItemIndex) ?: return
        val feedUrl = pl.radiodrive.app.data.PodcastCodec.feedUrlOf(track) ?: return
        val bookmark = pl.radiodrive.app.data.EpisodeBookmark(
            audioUrl = track.uriString,
            feedUrl = feedUrl,
            podcast = track.artist,
            title = track.title,
            image = track.artworkPath,
            positionMs = currentMediaPositionMs(track),
            note = note.trim(),
            createdAtMs = System.currentTimeMillis()
        )
        app.applicationScope.launch {
            app.preferencesRepository.updateEpisodeBookmarks { pl.radiodrive.app.data.EpisodeBookmarks.add(it, bookmark) }
        }
        PlaybackEngineBridge.postUserMessage("Zapisano zakładkę: ${pl.radiodrive.app.util.TimeFormatters.formatTimestamp(bookmark.positionMs)}")
    }

    /** Speed button while an episode plays: the next step, kept for that podcast. */
    private fun cyclePodcastSpeed() {
        val feedUrl = pl.radiodrive.app.data.PodcastCodec.feedUrlOf(currentOfflineQueue.getOrNull(localPlayer.currentMediaItemIndex)) ?: return
        val next = SessionButtons.nextSpeed(currentExtras.prefsFor(feedUrl).speed)
        app.applicationScope.launch {
            app.preferencesRepository.updateExtras { it.copy(podcastPrefs = it.podcastPrefs + (feedUrl to it.prefsFor(feedUrl).copy(speed = next))) }
        }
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
                    podcast = snap.activeSource == PlaybackSource.OFFLINE && pl.radiodrive.app.data.PodcastCodec.isEpisode(snap.currentTrack),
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
                }.onFailure { android.util.Log.w(TAG, "Session buttons update failed", it) }
            }
        }
    }

    private fun handleSessionButton(action: String) {
        val snap = PlaybackEngineBridge.snapshot.value
        when (action) {
            SessionButtons.BACK_30 -> seekByDelta(-30_000L)
            SessionButtons.FWD_30 -> seekByDelta(30_000L)
            SessionButtons.SPEED -> if (snap.activeSource == PlaybackSource.OFFLINE) cyclePodcastSpeed()
            else setAudiobookPlaybackSpeed(SessionButtons.nextSpeed(currentAudiobookSpeed))
            SessionButtons.BOOKMARK -> if (snap.activeSource == PlaybackSource.OFFLINE) addEpisodeBookmark("")
            else addBookmarkAtCurrentPosition("Zakładka z przycisku")
            SessionButtons.SKIP_AD -> triggerManualAdSkip()
            SessionButtons.FAV_TRACK -> snap.currentTrack?.uriString?.let { uri ->
                app.applicationScope.launch { app.preferencesRepository.toggleFavoriteTrack(uri) }
            }
            SessionButtons.FAV_STATION -> (snap.currentStation ?: currentStation)?.id?.let { id ->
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
                    pl.radiodrive.app.data.SmartPlaylists.build(OfflineLibraryOrganizer.allTracks(folders), tops, favs.toSet())
                } + user
            }.collect { cachedPlaylists = it }
        }
    }

    /** "playlistplay:<id>:<index>" -> (playlist, resolved tracks, index). */
    private fun resolvePlaylistMediaId(mediaId: String): Triple<pl.radiodrive.app.data.UserPlaylist, List<OfflineTrack>, Int>? {
        val body = mediaId.removePrefix("playlistplay:")
        val id = body.substringBeforeLast(':')
        val idx = body.substringAfterLast(':').toIntOrNull() ?: 0
        val playlist = cachedPlaylists.firstOrNull { it.id == id } ?: return null
        val tracks = pl.radiodrive.app.data.PlaylistCodec.resolve(
            playlist.entries,
            OfflineLibraryOrganizer.allTracks(PlaybackEngineBridge.cachedFolders.value)
        )
        if (tracks.isEmpty()) return null
        return Triple(playlist, tracks, idx.coerceIn(0, tracks.lastIndex))
    }

    /** ReplayGain / R128 tags of the currently playing local track. */
    private var currentReplayGainInfo = ReplayGainInfo()

    private fun currentReplayGainDb(): Double = ReplayGain.computeGainDb(
        info = currentReplayGainInfo,
        mode = currentSettings.replayGainMode,
        preampDb = currentSettings.replayGainPreampDb.toDouble()
    )

    /** Listening time accumulated since the last flush, keyed by ListeningStats.sourceKey(). */
    private val pendingListeningMs = mutableMapOf<String, Long>()
    /** The same per podcast: feed url -> title and ms. */
    private val pendingPodcastMs = mutableMapOf<String, Pair<String, Long>>()

    /** Media id of the local track being timed for the play counter, and audible ms so far. */
    private var playCountMediaId: String? = null
    private var playCountAudibleMs = 0L
    private var playCountRecorded = false

    /** Counts a play once a track has been audible for 30 s (or half of a shorter track). */
    private var scrobbleStartedAtSec = 0L
    private var scrobbleSent = false

    private var podcastProgressTick = 0

    /** Podcast episodes remember where you stopped (every ~5 s) and are marked finished near the end. */
    private fun savePodcastProgressIfDue(force: Boolean = false) {
        val track = currentOfflineQueue.getOrNull(localPlayer.currentMediaItemIndex)
        if (!pl.radiodrive.app.data.PodcastCodec.isPodcastTrack(track) || track == null) return
        if (!force && ++podcastProgressTick % 20 != 0) return
        val pos = currentMediaPositionMs(track)
        val dur = currentMediaDurationMs(track)
        // within the last half a minute, or in the ending this podcast skips
        val outroMs = currentExtras.prefsFor(pl.radiodrive.app.data.PodcastCodec.feedUrlOf(track).orEmpty()).skipOutroSec * 1000L
        val ending = if (dur >= outroMs * 3) maxOf(30_000L, outroMs + 1_000L) else 30_000L
        val value = if (dur > 0L && dur - pos < ending) pl.radiodrive.app.data.PodcastCodec.FINISHED else pos
        if (value == pl.radiodrive.app.data.PodcastCodec.FINISHED) {
            if (cachedPodcastProgress[track.uriString] == value) return
            finishedPodcastDownloads += track.uriString
            app.applicationScope.launch { app.preferencesRepository.finishPodcastEpisode(track.uriString) }
        } else {
            app.applicationScope.launch { app.preferencesRepository.setPodcastProgress(track.uriString, value) }
        }
    }

    /** Downloaded copies of finished episodes, deleted once they stop playing. */
    private val finishedPodcastDownloads = mutableSetOf<String>()

    private fun deleteFinishedPodcastDownloads(keepCurrent: Boolean = true) {
        if (finishedPodcastDownloads.isEmpty()) return
        val current = if (keepCurrent) currentOfflineQueue.getOrNull(localPlayer.currentMediaItemIndex)?.uriString else null
        val toDelete = finishedPodcastDownloads.filter { it != current }
        if (toDelete.isEmpty()) return
        finishedPodcastDownloads.removeAll(toDelete.toSet())
        val ctx = applicationContext
        app.applicationScope.launch(kotlinx.coroutines.Dispatchers.IO) {
            toDelete.forEach { url -> pl.radiodrive.app.data.PodcastStore.deleteDownload(ctx, url) }
        }
    }

    private fun countTrackPlayIfDue() {
        val mediaId = localPlayer.currentMediaItem?.mediaId ?: return
        val track = currentOfflineQueue.getOrNull(localPlayer.currentMediaItemIndex)
        if (pl.radiodrive.app.data.PodcastCodec.isPodcastTrack(track)) {
            savePodcastProgressIfDue()
            return
        }
        if (mediaId != playCountMediaId) {
            playCountMediaId = mediaId
            playCountAudibleMs = 0L
            playCountRecorded = false
            scrobbleSent = false
            scrobbleStartedAtSec = System.currentTimeMillis() / 1000L
            track?.let { app.listenBrainz.nowPlaying(it.toListen(scrobbleStartedAtSec)) }
        }
        if (playCountRecorded && scrobbleSent) return
        playCountAudibleMs += 250L
        track ?: return
        if (!scrobbleSent && pl.radiodrive.app.data.ListenBrainzPayload.isScrobbleDue(playCountAudibleMs, track.durationMs)) {
            scrobbleSent = true
            app.listenBrainz.scrobble(track.toListen(scrobbleStartedAtSec))
        }
        if (playCountRecorded) return
        val threshold = if (track.durationMs in 1..59_999) track.durationMs / 2 else 30_000L
        if (playCountAudibleMs < threshold) return
        playCountRecorded = true
        app.applicationScope.launch {
            app.preferencesRepository.recordTrackPlay(track.artist, track.album, track.title)
        }
    }

    private fun OfflineTrack.toListen(startedAtSec: Long) = pl.radiodrive.app.data.LbListen(
        artist = artist,
        track = title,
        release = album,
        durationMs = durationMs,
        listenedAtSec = startedAtSec
    )

    private fun flushListeningStats() {
        if (pendingListeningMs.isEmpty()) return
        val deltas = pendingListeningMs.toMap()
        pendingListeningMs.clear()
        val podcasts = pendingPodcastMs.toMap()
        pendingPodcastMs.clear()
        app.applicationScope.launch {
            app.preferencesRepository.addListeningTime(java.time.LocalDate.now(), deltas)
            podcasts.forEach { (url, t) -> app.preferencesRepository.addPodcastTime(url, t.first, t.second) }
        }
    }

    private fun persistCurrentAudiobookProgress(force: Boolean) {
        val book = currentAudiobook ?: return
        val chapterIdx = localPlayer.currentMediaItemIndex.coerceIn(0, book.chapters.lastIndex.coerceAtLeast(0))
        val posMs = localPlayer.currentPosition.coerceAtLeast(0L)
        if (!force && chapterIdx == lastPersistedBookChapter && kotlin.math.abs(posMs - lastPersistedBookPosMs) < 1500L) {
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

    private fun handleAcousticSignal(signal: AdSignal) {
        if (PlaybackEngineBridge.snapshot.value.activeSource != PlaybackSource.RADIO) return
        if (!currentSettings.adSkipEnabled || !currentSettings.acousticAdDetectionEnabled) return

        when (signal) {
            AdSignal.AD_START -> {
                if (!isAdOverrideActive) {
                    startMidRollAdOverride(
                        reason = "Analiza akustyczna: wykryto blok spotów reklamowych",
                        durationSeconds = currentSettings.adManualSkipSeconds,
                        manual = false
                    )
                }
            }
            AdSignal.AD_END -> {
                if (isAdOverrideActive && !isManualAdOverride) {
                    cancelAdSkipAndReturn()
                }
            }
            AdSignal.NEUTRAL -> {}
        }
    }

    private val radioPlayerListener = object : Player.Listener {
        override fun onIsPlayingChanged(isPlaying: Boolean) {
            if (PlaybackEngineBridge.snapshot.value.activeSource != PlaybackSource.RADIO) return
            updateWifiLock(isPlaying)

            if (isAdOverrideActive && adFallbackPlayer.mediaItemCount > 0) {
                if (isPlaying && !adFallbackPlayer.isPlaying) adFallbackPlayer.play()
                else if (!isPlaying && adFallbackPlayer.isPlaying) adFallbackPlayer.pause()
            }

            PlaybackEngineBridge.updateSnapshot {
                it.copy(
                    isPlaying = isPlaying,
                    // Audible radio is never "buffering", whatever order the pre-roll events arrived in.
                    isBuffering = if (isPlaying) false else it.isBuffering,
                    errorMessage = if (isPlaying) null else it.errorMessage
                )
            }
            if (isPlaying) {
                reconnectAttempt = 0
                reconnectJob?.cancel()
                radioStartWatchdog?.cancel()
            }
        }

        override fun onPlaybackStateChanged(playbackState: Int) {
            if (PlaybackEngineBridge.snapshot.value.activeSource != PlaybackSource.RADIO) return
            val buffering = playbackState == Player.STATE_BUFFERING
            if (playbackState == Player.STATE_READY) {
                radioStartWatchdog?.cancel()
                quietly { radioDsp.attachToSession(radioPlayer.audioSessionId) }
            }
            PlaybackEngineBridge.updateSnapshot {
                it.copy(isBuffering = buffering || it.adGuard.isStrippingPreRoll)
            }
        }

        override fun onTracksChanged(tracks: Tracks) {
            if (PlaybackEngineBridge.snapshot.value.activeSource != PlaybackSource.RADIO) return
            val badge = TrackInspection.formatBadge(tracks)
            if (badge.codec.isNotBlank()) {
                radioAudiophileProcessor.dspCore.currentStreamIsLosslessCodec = badge.isLossless
                PlaybackEngineBridge.updateSnapshot { it.copy(audioFormat = badge) }
            }
        }

        override fun onMetadata(metadata: Metadata) {
            if (PlaybackEngineBridge.snapshot.value.activeSource != PlaybackSource.RADIO) return
            for (i in 0 until metadata.length()) {
                val entry = metadata[i]
                if (entry is IcyInfo) {
                    val raw = runCatching { String(entry.rawMetadata, Charsets.UTF_8) }.getOrNull()
                    handleIncomingRadioMetadata(entry.title, null, raw)
                }
            }
        }

        override fun onMediaMetadataChanged(mediaMetadata: MediaMetadata) {
            if (PlaybackEngineBridge.snapshot.value.activeSource != PlaybackSource.RADIO) return
            val title = mediaMetadata.title?.toString()
            val artist = mediaMetadata.artist?.toString()
            if (!title.isNullOrBlank() || !artist.isNullOrBlank()) {
                handleIncomingRadioMetadata(title, artist, null)
            }
        }

        override fun onPlayerError(error: PlaybackException) {
            if (PlaybackEngineBridge.snapshot.value.activeSource != PlaybackSource.RADIO) return
            val st = currentStation
            // Instant automatic failover to backup stream URL (e.g. RedCDN -> Revma)
            pl.radiodrive.app.util.AppLog.w("Radio", "${st?.name}: ${error.errorCodeName}" + if (usingBackupUrl) " (zapasowy strumień)" else "", error)
            if (st != null && !usingBackupUrl && st.backupStreamUrl.isNotBlank()) {
                usingBackupUrl = true
                playStationUrl(st, st.backupStreamUrl)
                return
            }
            if (st != null && plainHttpStationIds.add(st.id)) {
                usingBackupUrl = false
                playStationUrl(st, st.streamUrl)
                return
            }
            val cause = generateSequence(error as Throwable) { it.cause }.last()
            val detail = cause.message?.take(80)?.let { ": $it" }.orEmpty()
            PlaybackEngineBridge.updateSnapshot {
                it.copy(
                    isBuffering = false,
                    adGuard = it.adGuard.copy(isStrippingPreRoll = false),
                    errorMessage = "Nie mogę połączyć ze stacją (${error.errorCodeName}$detail). Ponawiam połączenie..."
                )
            }
            scheduleReconnect()
        }
    }

    private val localPlayerListener = object : Player.Listener {
        override fun onPlayWhenReadyChanged(playWhenReady: Boolean, reason: Int) {
            // A page that plays the sound itself follows the user's play/pause, not buffering:
            // pausing it while ExoPlayer waits for data would leave both waiting for good.
            if (PlaybackEngineBridge.snapshot.value.activeSource != PlaybackSource.OFFLINE) return
            if (isYouTubeTrack(currentOfflineQueue.getOrNull(localPlayer.currentMediaItemIndex))) {
                pl.radiodrive.app.audio.youtube.YouTubeAudioEngine.setPlayerPlaying(playWhenReady)
            }
        }

        override fun onIsPlayingChanged(isPlaying: Boolean) {
            val src = PlaybackEngineBridge.snapshot.value.activeSource
            if (src != PlaybackSource.OFFLINE && src != PlaybackSource.AUDIOBOOK) return
            val activeTrack = currentOfflineQueue.getOrNull(localPlayer.currentMediaItemIndex)
            val isNetworkLocal = src == PlaybackSource.OFFLINE && activeTrack != null &&
                (isYouTubeTrack(activeTrack) || activeTrack.uriString.startsWith("http://") || activeTrack.uriString.startsWith("https://"))
            updateWifiLock(isPlaying && isNetworkLocal)
            if (!isPlaying) {
                if (src == PlaybackSource.OFFLINE) savePodcastProgressIfDue(force = true)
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
            PlaybackEngineBridge.updateSnapshot { it.copy(isBuffering = playbackState == Player.STATE_BUFFERING) }
            noteYouTubeStall(playbackState)
            if (playbackState == Player.STATE_READY) {
                localDsp.attachToSession(localPlayer.audioSessionId)
                if (src == PlaybackSource.AUDIOBOOK) {
                    applyLoudnessGain(currentLoudnessGainDb)
                }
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
            clearAbLoop()
            // Repeat-one replays the same media id: count it as a new play.
            playCountMediaId = null
            audiophileProcessor.dspCore.resetMasteringTelemetry()
            PlaybackEngineBridge.clearMasteringTelemetry()
            val src = PlaybackEngineBridge.snapshot.value.activeSource
            if (src == PlaybackSource.OFFLINE && sleepAtEndOfChapter &&
                (reason == Player.MEDIA_ITEM_TRANSITION_REASON_AUTO || reason == Player.MEDIA_ITEM_TRANSITION_REASON_REPEAT)
            ) {
                // "End of track" sleep timer for music: stop as soon as the current track finishes.
                sleepAtEndOfChapter = false
                localPlayer.pause()
                PlaybackEngineBridge.updateSnapshot { it.copy(sleepTimerRemainingSec = 0) }
            }
            if (src == PlaybackSource.OFFLINE) {
                val idx = localPlayer.currentMediaItemIndex
                val track = currentOfflineQueue.getOrNull(idx)
                applyPodcastSpeedIfNeeded()
                if (reason == Player.MEDIA_ITEM_TRANSITION_REASON_AUTO) skipPodcastIntroIfNeeded()
                deleteFinishedPodcastDownloads()
                // Salon speech clarity follows the item: podcasts on, music off.
                if ((salonActiveNow && currentExtras.salon.speechClarity) || currentExtras.podcastLeveling) applyEffectiveDspForActiveSource()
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
                if (sleepAtEndOfChapter && reason == Player.MEDIA_ITEM_TRANSITION_REASON_AUTO) {
                    sleepAtEndOfChapter = false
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
            pl.radiodrive.app.util.AppLog.e(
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

            PlaybackEngineBridge.updateSnapshot {
                it.copy(
                    isBuffering = false,
                    errorMessage = "Nie udało się odtworzyć pliku audio (${error.errorCodeName})."
                )
            }
        }
    }

    private fun handleIncomingRadioMetadata(
        rawTitle: String?,
        rawArtist: String?,
        rawIcyMetadata: String?
    ) {
        if (PlaybackEngineBridge.snapshot.value.activeSource != PlaybackSource.RADIO) return
        val station = currentStation ?: return

        val verdict = adDetector.evaluate(
            stationName = station.name,
            isStationAdFree = station.isAdFree,
            rawTitle = rawTitle,
            rawArtist = rawArtist,
            keywordsCsv = currentSettings.adKeywords,
            rawIcyMetadata = rawIcyMetadata
        )

        val displayLine = listOfNotNull(rawArtist, rawTitle)
            .map { it.trim() }
            .filter { it.isNotEmpty() }
            .joinToString(" · ")

        // Hide internal technical markers like STOP_AD_BREAK / START_AD_BREAK from UI subtitle
        if (displayLine.isNotBlank() && !verdict.isExplicitMarker && !verdict.isAd) {
            PlaybackEngineBridge.recordRadioHistory(station.name, displayLine)
            PlaybackEngineBridge.updateSnapshot {
                it.copy(liveTitle = station.name, liveSubtitle = displayLine)
            }
        }

        if (!currentSettings.adSkipEnabled) return

        when (verdict.signal) {
            AdSignal.AD_START -> {
                if (!isAdOverrideActive) {
                    val sec = verdict.durationMs
                        ?.let { ((it + 999L) / 1000L).toInt().coerceIn(10, 300) }
                        ?: currentSettings.adManualSkipSeconds
                    startMidRollAdOverride(
                        reason = verdict.reason ?: "Wykryto reklamę w strumieniu",
                        durationSeconds = sec,
                        manual = false
                    )
                }
            }
            AdSignal.AD_END -> {
                if (isAdOverrideActive && !isManualAdOverride) {
                    cancelAdSkipAndReturn()
                }
            }
            AdSignal.NEUTRAL -> {}
        }
    }

    private fun scheduleReconnect() {
        reconnectJob?.cancel()
        if (reconnectAttempt >= 6) {
            PlaybackEngineBridge.updateSnapshot {
                it.copy(errorMessage = "Brak sieci. Przełącz na Muzykę lub Audiobooki offline.")
            }
            return
        }
        val delayMs = (2000L * (1 shl reconnectAttempt.coerceAtMost(3))).coerceAtMost(16_000L)
        reconnectAttempt++
        reconnectJob = serviceScope.launch {
            delay(delayMs)
            val station = currentStation ?: return@launch
            if (PlaybackEngineBridge.snapshot.value.activeSource == PlaybackSource.RADIO) {
                playStation(station)
            }
        }
    }

    override fun playStation(station: RadioStation) {
        hasUserInitiatedPlayback = true
        trueCrossfade.cancel()
        clearAbLoop()
        clearSpectrum()
        usingBackupUrl = false
        playStationUrl(station, station.streamUrl)
        applyEffectiveDspForActiveSource()
        persistLastSessionSnapshot(force = true)
    }

    private fun playStationUrl(station: RadioStation, url: String) {
        if (PlaybackEngineBridge.snapshot.value.activeSource == PlaybackSource.AUDIOBOOK) {
            persistCurrentAudiobookProgress(force = true)
        }
        reconnectJob?.cancel()
        stopAdOverrideInternal()
        localPlayer.stop()
        applyLoudnessGain(0)
        mediaLibrarySession?.player = radioPlayer

        currentStation = station
        adDetector.reset()
        acousticAnalyzer.resetAnalyzer()
        radioAudiophileProcessor.dspCore.resetMasteringTelemetry()
        radioAudiophileProcessor.dspCore.currentStreamIsLosslessCodec = false
        PlaybackEngineBridge.clearMasteringTelemetry()
        radioPlayer.volume = 1f

        val mediaItem = MediaItem.Builder()
            .setMediaId("radio:${station.id}")
            .setUri(url)
            .setMediaMetadata(
                MediaMetadata.Builder()
                    .setTitle(station.name)
                    .setArtist(station.subtitle)
                    .setIsPlayable(true)
                    .setIsBrowsable(false)
                    .build()
            )
            .build()

        val retiredTimeshift = timeshift.detach()
        pendingRadioSongStart = null
        val isHls = url.contains(".m3u8", ignoreCase = true)
        val timeshiftSource = if (!isHls && station.id !in plainHttpStationIds && currentExtras.radioTimeshift) {
            runCatching { timeshift.start(url, mediaItem) }
                .onFailure { android.util.Log.w(TAG, "Timeshift unavailable, playing live", it) }
                .getOrNull()
        } else null
        val mediaSource = when {
            isHls -> HlsMediaSource.Factory(hlsHttpFactory).createMediaSource(mediaItem)
            // Media3's own HTTP stack also parses ICY titles (delivered via onMetadata).
            station.id in plainHttpStationIds -> ProgressiveMediaSource.Factory(hlsHttpFactory).createMediaSource(mediaItem)
            timeshiftSource != null -> timeshiftSource
            else -> ProgressiveMediaSource.Factory(icyDataSourceFactory).createMediaSource(mediaItem)
        }

        radioPlayer.setMediaSource(mediaSource)
        radioPlayer.prepare()
        retiredTimeshift.release()
        PlaybackEngineBridge.updateSnapshot {
            if (timeshift.isActive) it.copy(radioBehindLiveMs = 0L, radioTimeshiftMaxMs = 0L)
            else it.copy(radioBehindLiveMs = -1L, radioTimeshiftMaxMs = 0L)
        }
        radioPlayer.play()
        armRadioStartWatchdog(station)

        PlaybackEngineBridge.updateSnapshot { snap ->
            snap.copy(
                activeSource = PlaybackSource.RADIO,
                currentStation = station,
                liveTitle = station.name,
                liveSubtitle = station.subtitle,
                liveArtworkPath = station.faviconUrl,
                isBuffering = true,
                positionMs = 0L,
                durationMs = 0L,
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
    }

    private fun stopTimeshift() {
        timeshift.stop()
        pendingRadioSongStart = null
        PlaybackEngineBridge.updateSnapshot { it.copy(radioBehindLiveMs = -1L, radioTimeshiftMaxMs = 0L) }
    }

    private fun updateTimeshiftSnapshot() {
        val (behind, max) = timeshift.status() ?: return
        PlaybackEngineBridge.updateSnapshot { it.copy(radioBehindLiveMs = behind, radioTimeshiftMaxMs = max) }
    }

    /** Song waiting to finish before it is saved (start position in the current ring). */
    private var pendingRadioSongStart: Long? = null

    override fun radioSaveSong() {
        if (PlaybackEngineBridge.snapshot.value.activeSource != PlaybackSource.RADIO) return
        if (!timeshift.isActive) {
            PlaybackEngineBridge.postUserMessage("Zapis utworu działa przy włączonym cofaniu radia (Ustawienia → Radio).")
            return
        }
        val song = timeshift.audibleSong()
        when {
            song == null -> PlaybackEngineBridge.postUserMessage("Stacja nie podała jeszcze tytułu tego utworu, więc nie wiem, gdzie się zaczyna.")
            !song.startsInBuffer -> PlaybackEngineBridge.postUserMessage("Początek „${song.title}” nie mieści się już w buforze.")
            !song.finished -> {
                pendingRadioSongStart = song.start
                PlaybackEngineBridge.postUserMessage("Zapiszę „${song.title}”, gdy utwór się skończy.")
            }
            else -> saveRadioSong(song)
        }
    }

    private fun savePendingRadioSong() {
        val start = pendingRadioSongStart ?: return
        val song = timeshift.currentRing?.songAt(start) ?: return
        if (!song.finished) return
        pendingRadioSongStart = null
        saveRadioSong(song)
    }

    private fun saveRadioSong(song: TimeshiftSong) {
        val ring = timeshift.currentRing ?: return
        val station = currentStation?.name
        app.applicationScope.launch {
            val result = runCatching {
                val range = RadioSongClip.range(song, ring.bytesPerMs(), ring.oldestPos, ring.writePos)
                val ext = RadioRecorder.extensionFor(ring.contentType)
                val (artist, title) = RadioSongClip.splitTitle(song.title)
                app.radioRecorder.saveFile(RadioSongClip.fileName(song.title, ext), RadioRecorder.mimeFor(ext)) { out ->
                    if (ext == "mp3" || ext == "aac") out.write(RadioSongClip.id3v2(title, artist, station))
                    if (ring.copyRange(range.first, range.last + 1, out) <= 0L) throw IllegalStateException("bufor jest pusty")
                }
            }
            PlaybackEngineBridge.postUserMessage(
                result.fold(
                    { "Zapisano utwór: $it (Muzyka/3DAC Player)" },
                    { "Nie udało się zapisać utworu: ${it.message ?: "błąd zapisu"}" }
                )
            )
        }
    }

    override fun radioGoLive() {
        if (PlaybackEngineBridge.snapshot.value.activeSource != PlaybackSource.RADIO) return
        if (!timeshift.goLive()) return
        PlaybackEngineBridge.updateSnapshot { it.copy(radioBehindLiveMs = 0L) }
        if (!radioPlayer.playWhenReady) radioPlayer.play()
    }

    /**
     * A station that is still "connecting" after [radioStartTimeoutMs] never fails on its own
     * (the stream just sends nothing usable), which left an endless spinner. Walk the fallbacks:
     * backup URL, then Media3's plain HTTP stack, then a visible error instead of the spinner.
     */
    private fun armRadioStartWatchdog(station: RadioStation) {
        radioStartWatchdog?.cancel()
        radioStartWatchdog = serviceScope.launch {
            delay(radioStartTimeoutMs)
            val snap = PlaybackEngineBridge.snapshot.value
            if (snap.activeSource != PlaybackSource.RADIO || currentStation?.id != station.id) return@launch
            if (radioPlayer.isPlaying || radioPlayer.playbackState == Player.STATE_READY) return@launch
            if (!radioPlayer.playWhenReady || isAdOverrideActive) return@launch
            android.util.Log.w(TAG, "Radio start timeout on ${station.name} (backup=$usingBackupUrl, plain=${station.id in plainHttpStationIds})")
            when {
                !usingBackupUrl && station.backupStreamUrl.isNotBlank() -> {
                    usingBackupUrl = true
                    playStationUrl(station, station.backupStreamUrl)
                }
                plainHttpStationIds.add(station.id) -> {
                    usingBackupUrl = false
                    playStationUrl(station, station.streamUrl)
                }
                else -> {
                    radioPlayer.stop()
                    stopTimeshift()
                    PlaybackEngineBridge.updateSnapshot {
                        it.copy(
                            isBuffering = false,
                            isPlaying = false,
                            adGuard = it.adGuard.copy(isStrippingPreRoll = false),
                            errorMessage = "${station.name} nie przesyła dźwięku. Sprawdź internet " +
                                "(i czy 3DAC Player ma dostęp do danych w ustawieniach systemu) albo wybierz inną stację."
                        )
                    }
                }
            }
        }
    }

    override fun playOfflineFolder(folder: OfflineFolder, startTrackIndex: Int) {
        currentFolder = folder
        playOfflineQueue(folder.displayName, folder.tracks, startTrackIndex)
    }

    override fun playOfflineQueue(queueTitle: String, tracks: List<OfflineTrack>, startTrackIndex: Int, startPositionMs: Long) {
        hasUserInitiatedPlayback = true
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

        reconnectJob?.cancel()
        stopAdOverrideInternal()
        radioPlayer.stop()
        stopTimeshift()
        updateWifiLock(false)
        mediaLibrarySession?.player = sessionLocalPlayer

        currentQueueTitle = queueTitle
        currentOfflineQueue = tracks
        localPlayer.volume = 1f
        localPlayer.skipSilenceEnabled = false
        applyLoudnessGain(0)
        localPlayer.playbackParameters = PlaybackParameters(1.0f)
        localPlayer.shuffleModeEnabled = currentSettings.shuffleOffline
        localPlayer.repeatMode = mapRepeatMode(currentSettings.repeatMode)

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
        if (isYouTubeTrack(selected)) {
            val speed = currentExtras.prefsFor(selected.folderUriString.removePrefix(pl.radiodrive.app.data.PodcastCodec.FOLDER_PREFIX)).speed
            pl.radiodrive.app.audio.youtube.YouTubeAudioEngine.setSpeed(speed)
            startMs = (startMs / speed).toLong()
        }
        localPlayer.setMediaItems(items, safeIndex, startMs)
        applyPodcastSpeedIfNeeded()
        localPlayer.prepare()
        localPlayer.play()
        persistLastSessionSnapshot(force = true)
    }

    override fun jumpToQueueIndex(index: Int) {
        if (PlaybackEngineBridge.snapshot.value.activeSource == PlaybackSource.OFFLINE &&
            index in currentOfflineQueue.indices
        ) {
            localPlayer.seekTo(index, 0L)
            localPlayer.play()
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

    override fun setRepeatMode(mode: RepeatModeOption) {
        if (PlaybackEngineBridge.snapshot.value.activeSource == PlaybackSource.OFFLINE) {
            localPlayer.repeatMode = mapRepeatMode(mode)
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

        reconnectJob?.cancel()
        stopAdOverrideInternal()
        radioPlayer.stop()
        stopTimeshift()
        updateWifiLock(false)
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

        localPlayer.volume = 1f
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

    override fun setSleepTimerMinutes(minutes: Int) {
        sleepTimerJob?.cancel()
        sleepShakeListener.unregister()
        sleepExtendRequested = false
        sleepAtEndOfChapter = false
        // Always restore full volume if cancelling/changing an active fade-out
        localPlayer.volume = 1f
        if (!isAdOverrideActive) radioPlayer.volume = 1f

        if (minutes == -1) {
            // "End of chapter" (audiobooks) / "end of track" (music) sleep timer, -1 in UI state
            sleepAtEndOfChapter = true
            PlaybackEngineBridge.updateSnapshot { it.copy(sleepTimerRemainingSec = -1) }
            return
        }
        if (minutes <= 0) {
            PlaybackEngineBridge.updateSnapshot { it.copy(sleepTimerRemainingSec = 0) }
            return
        }
        sleepTimerJob = serviceScope.launch {
            var remaining = minutes * 60
            val fadeWindowSec = 30
            while (remaining > 0 && isActive) {
                // Last minute: a shake adds 10 minutes and cancels the fade-out.
                if (remaining <= 60 && currentSettings.sleepShakeExtend) sleepShakeListener.register()
                if (sleepExtendRequested) {
                    sleepExtendRequested = false
                    sleepShakeListener.unregister()
                    remaining += 10 * 60
                    localPlayer.volume = 1f
                    if (!isAdOverrideActive) radioPlayer.volume = 1f else adFallbackPlayer.volume = 1f
                }
                PlaybackEngineBridge.updateSnapshot { it.copy(sleepTimerRemainingSec = remaining) }
                if (remaining <= fadeWindowSec) {
                    val vol = SmartLibraryEngine.computeSleepFadeVolume(remaining, fadeWindowSec)
                    val src = PlaybackEngineBridge.snapshot.value.activeSource
                    if (src == PlaybackSource.RADIO) {
                        if (!isAdOverrideActive) radioPlayer.volume = vol else adFallbackPlayer.volume = vol
                    } else {
                        localPlayer.volume = vol
                    }
                }
                delay(1000L)
                remaining--
            }
            sleepShakeListener.unregister()
            if (isActive) {
                PlaybackEngineBridge.updateSnapshot { it.copy(sleepTimerRemainingSec = 0) }
                val src = PlaybackEngineBridge.snapshot.value.activeSource
                if (src == PlaybackSource.AUDIOBOOK) {
                    // Gently rewind 15s so the listener resumes right before drifting off
                    val rewound = (localPlayer.currentPosition - 15_000L).coerceAtLeast(0L)
                    localPlayer.seekTo(rewound)
                    persistCurrentAudiobookProgress(force = true)
                    localPlayer.pause()
                    localPlayer.volume = 1f
                } else if (src == PlaybackSource.OFFLINE) {
                    localPlayer.pause()
                    localPlayer.volume = 1f
                } else {
                    radioPlayer.pause()
                    if (!isAdOverrideActive) radioPlayer.volume = 1f else adFallbackPlayer.volume = 1f
                }
            }
        }
    }

    override fun seekByDelta(deltaMs: Long) {
        val src = PlaybackEngineBridge.snapshot.value.activeSource
        if (src == PlaybackSource.OFFLINE || src == PlaybackSource.AUDIOBOOK) {
            // In the episode's own time: 30 s are 30 s of the episode at any speed, and adverts do not count.
            val track = if (src == PlaybackSource.OFFLINE) currentOfflineQueue.getOrNull(localPlayer.currentMediaItemIndex) else null
            val dur = (if (isYouTubeTrack(track)) currentMediaDurationMs(track) else localPlayer.duration).takeIf { it > 0L } ?: Long.MAX_VALUE
            val from = if (isYouTubeTrack(track)) currentMediaPositionMs(track) else localPlayer.currentPosition
            val target = (from + deltaMs).coerceIn(0L, dur)
            // an audiobook's position is saved right below, so it seeks at once
            if (src == PlaybackSource.OFFLINE && localPlayer.isPlaying) softSeek { seekToMediaMs(track, target) } else seekToMediaMs(track, target)
            if (src == PlaybackSource.AUDIOBOOK) persistCurrentAudiobookProgress(force = true)
        } else if (src == PlaybackSource.RADIO) {
            val behind = timeshift.seekBy(deltaMs) ?: return
            PlaybackEngineBridge.updateSnapshot { it.copy(radioBehindLiveMs = behind) }
        }
    }

    /** Starts playback of a browse-tree media id (radio:/audiobook:/offline:) on the main thread. */
    /** "Do posłuchania" without finished episodes (same list as in the app). */
    private fun listenQueue(): List<pl.radiodrive.app.data.QueuedEpisode> =
        pl.radiodrive.app.data.PodcastQueue.withoutFinished(currentExtras.podcastQueue, cachedPodcastProgress)

    private fun podcastFeedFor(feedUrl: String): pl.radiodrive.app.data.PodcastFeed? {
        val sub = cachedPodcasts.firstOrNull { it.feedUrl == feedUrl } ?: return null
        val cached = pl.radiodrive.app.data.PodcastStore.loadFeed(this, feedUrl) ?: return null
        // The subscription keeps the directory artwork/title when the feed has none.
        return cached.copy(subscription = sub.copy(imageUrl = sub.imageUrl.ifBlank { cached.subscription.imageUrl }))
    }

    /** The "Nowe" inbox of these podcasts, newest first. */
    private fun newEpisodesOf(subs: List<pl.radiodrive.app.data.PodcastSubscription>): List<pl.radiodrive.app.data.FeedEpisode> {
        val feeds = subs.mapNotNull { sub -> podcastFeedFor(sub.feedUrl)?.let { sub.feedUrl to it } }.toMap()
        return pl.radiodrive.app.data.PodcastInbox.episodes(subs, feeds, currentExtras, cachedPodcastProgress, System.currentTimeMillis()).take(50)
    }

    private fun startPlaybackForMediaId(mediaId: String) {
        when {
            mediaId.startsWith("podcastplay:") -> {
                val body = mediaId.removePrefix("podcastplay:")
                val idx = body.substringBefore(':').toIntOrNull() ?: return
                val feed = podcastFeedFor(body.substringAfter(':')) ?: return
                val ep = feed.episodes.getOrNull(idx) ?: return
                if (ep.isUpcoming(System.currentTimeMillis())) return // announced, not started yet
                // the episodes around this one (a feed can hold up to 1000)
                val from = (idx - 20).coerceAtLeast(0)
                val tracks = feed.episodes.subList(from, (idx + 100).coerceAtMost(feed.episodes.size))
                    .map { pl.radiodrive.app.data.PodcastCodec.toTrack(feed.subscription, it) }
                val stored = cachedPodcastProgress[ep.audioUrl]?.takeIf { it > 0L } ?: 0L
                val resume = if (stored > 0L) (stored - 5_000L).coerceAtLeast(0L) else 0L
                val start = pl.radiodrive.app.data.PodcastAutomation.startPositionMs(
                    resume, currentExtras.prefsFor(feed.subscription.feedUrl).skipIntroSec, ep.durationMs
                )
                mainHandler.post { playOfflineQueue(feed.subscription.title, tracks, idx - from, start) }
            }
            mediaId.startsWith("podgroupplay:") -> {
                val group = mediaId.removePrefix("podgroupplay:")
                val eps = newEpisodesOf(pl.radiodrive.app.data.PodcastGroups.inGroup(cachedPodcasts, group, currentExtras))
                val first = eps.firstOrNull() ?: return
                val tracks = eps.map { pl.radiodrive.app.data.PodcastCodec.toTrack(it.subscription, it.episode) }
                val start = pl.radiodrive.app.data.PodcastAutomation.startPositionMs(
                    0L, currentExtras.prefsFor(first.subscription.feedUrl).skipIntroSec, first.episode.durationMs
                )
                mainHandler.post { playOfflineQueue(group, tracks, 0, start) }
            }
            mediaId.startsWith("epbookmark:") -> {
                val b = cachedEpisodeBookmarks.firstOrNull { it.createdAtMs == mediaId.removePrefix("epbookmark:").toLongOrNull() } ?: return
                val feed = b.toFeed()
                val track = pl.radiodrive.app.data.PodcastCodec.toTrack(feed.subscription, feed.episodes[0])
                mainHandler.post { playOfflineQueue(b.podcast, listOf(track), 0, b.positionMs) }
            }
            mediaId.startsWith("podqueue:") -> {
                val queue = listenQueue()
                val idx = mediaId.removePrefix("podqueue:").toIntOrNull() ?: return
                val item = queue.getOrNull(idx) ?: return
                val tracks = queue.map { pl.radiodrive.app.data.PodcastCodec.toTrack(it.subscription, it.episode) }
                val stored = cachedPodcastProgress[item.audioUrl]?.takeIf { it > 0L } ?: 0L
                val resume = if (stored > 0L) (stored - 5_000L).coerceAtLeast(0L) else 0L
                val start = pl.radiodrive.app.data.PodcastAutomation.startPositionMs(
                    resume, currentExtras.prefsFor(item.subscription.feedUrl).skipIntroSec, item.episode.durationMs
                )
                mainHandler.post { playOfflineQueue("Do posłuchania", tracks, idx, start) }
            }
            mediaId.startsWith("playlistplay:") -> {
                val (playlist, tracks, idx) = resolvePlaylistMediaId(mediaId) ?: return
                mainHandler.post { playOfflineQueue(playlist.name, tracks, idx) }
            }
            mediaId.startsWith("radio:") -> {
                val stId = mediaId.removePrefix("radio:")
                resolvedStations.firstOrNull { it.id == stId }?.let { st ->
                    mainHandler.post { playStation(st) }
                }
            }
            mediaId.startsWith("bookmark:") -> {
                val (bookId, ch, pos) = pl.radiodrive.app.data.BookmarkExport.parseMediaId(mediaId) ?: return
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
        val best = searchLibraryItems(query).firstOrNull { it.mediaMetadata.isPlayable == true }
        if (best == null) {
            if (!radioPlayer.isPlaying && !localPlayer.isPlaying) togglePlayPause()
            return
        }
        startPlaybackForMediaId(best.mediaId)
    }

    override fun resumePlayback() {
        if (radioPlayer.isPlaying || localPlayer.isPlaying) return
        val snap = PlaybackEngineBridge.snapshot.value
        val hasLoadedState = when (snap.activeSource) {
            PlaybackSource.RADIO -> radioPlayer.mediaItemCount > 0 || currentStation != null
            else -> localPlayer.mediaItemCount > 0
        }
        if (hasRestoredLastSession || hasLoadedState) {
            togglePlayPause()
            return
        }
        serviceScope.launch {
            val session = app.preferencesRepository.lastSessionFlow.first()
            when (session?.source) {
                PlaybackSource.OFFLINE -> {
                    val folders = withTimeoutOrNull(5_000L) {
                        PlaybackEngineBridge.cachedFolders.first { it.isNotEmpty() }
                    }.orEmpty()
                    val allTracks = OfflineLibraryOrganizer.allTracks(folders)
                    val target = allTracks.firstOrNull { it.uriString == session.trackUri }
                    if (target == null) {
                        playLastStation()
                        return@launch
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
    }

    override fun playLastStation() {
        serviceScope.launch {
            val lastId = app.preferencesRepository.lastSessionFlow.first()?.stationId.orEmpty()
            val station = currentStation
                ?: resolvedStations.firstOrNull { it.id == lastId }
                ?: resolvedStations.firstOrNull { it.id == currentSettings.defaultStationId }
                ?: resolvedStations.firstOrNull()
                ?: return@launch
            playStation(station)
        }
    }

    // ==================== WAKE-UP ALARM (Budzik) ====================

    private var alarmJob: Job? = null
    @Volatile private var alarmFadeActive = false
    private var alarmRingtone: android.media.Ringtone? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            pl.radiodrive.app.alarm.AlarmScheduler.ACTION_ALARM_PLAY -> {
                startAlarmForeground()
                startAlarmPlayback()
                return START_NOT_STICKY
            }
            pl.radiodrive.app.alarm.AlarmScheduler.ACTION_ALARM_STOP -> {
                stopAlarm(pausePlayback = true)
                return START_NOT_STICKY
            }
        }
        return super.onStartCommand(intent, flags, startId)
    }

    private fun alarmNotification(text: String): android.app.Notification {
        val nm = getSystemService(android.app.NotificationManager::class.java)
        nm?.createNotificationChannel(
            android.app.NotificationChannel(ALARM_CHANNEL_ID, "Budzik", android.app.NotificationManager.IMPORTANCE_HIGH)
        )
        val stop = PendingIntent.getService(
            this,
            43,
            Intent(this, RadioMediaService::class.java).setAction(pl.radiodrive.app.alarm.AlarmScheduler.ACTION_ALARM_STOP),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val open = PendingIntent.getActivity(
            this,
            44,
            Intent(this, pl.radiodrive.app.MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        return androidx.core.app.NotificationCompat.Builder(this, ALARM_CHANNEL_ID)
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

    private fun startAlarmForeground() {
        quietly {
            androidx.core.app.ServiceCompat.startForeground(
                this,
                ALARM_NOTIFICATION_ID,
                alarmNotification("Dzień dobry! Włączam muzykę…"),
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                    android.content.pm.ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PLAYBACK
                } else 0
            )
        }
    }

    private fun setAllPlayersVolume(volume: Float) {
        localPlayer.volume = volume
        if (!isAdOverrideActive) radioPlayer.volume = volume else adFallbackPlayer.volume = volume
    }

    private fun isAnythingPlaying() = radioPlayer.isPlaying || localPlayer.isPlaying || adFallbackPlayer.isPlaying

    /**
     * Starts the configured alarm source with a gradual fade-in. If nothing is audible after 25 s
     * (no network, station down) it falls back to the offline library, and finally to the system alarm sound.
     */
    private fun startAlarmPlayback() {
        alarmJob?.cancel()
        alarmJob = serviceScope.launch {
            val config = app.preferencesRepository.alarmFlow.first()
            withTimeoutOrNull(5_000L) { while (resolvedStations.isEmpty()) delay(100L) }
            val fadeSec = config.fadeInSec
            alarmFadeActive = fadeSec > 0
            setAllPlayersVolume(if (fadeSec > 0) 0.05f else 1f)
            when (config.source) {
                pl.radiodrive.app.alarm.AlarmSource.LAST_STATION -> playLastStation()
                pl.radiodrive.app.alarm.AlarmSource.STATION ->
                    resolvedStations.firstOrNull { it.id == config.stationId }?.let { playStation(it) } ?: playLastStation()
                pl.radiodrive.app.alarm.AlarmSource.PLAYLIST -> {
                    val playlist = app.preferencesRepository.playlistsFlow.first().firstOrNull { it.id == config.playlistId }
                    val folders = ensureMusicLibraryLoaded()
                    val tracks = playlist?.let {
                        pl.radiodrive.app.data.PlaylistCodec.resolve(it.entries, OfflineLibraryOrganizer.allTracks(folders))
                    }.orEmpty()
                    if (tracks.isNotEmpty()) playOfflineQueue(playlist?.name ?: "Budzik", tracks, 0) else playLastStation()
                }
                pl.radiodrive.app.alarm.AlarmSource.RESUME -> resumePlayback()
            }
            val started = withTimeoutOrNull(25_000L) {
                while (!isAnythingPlaying()) delay(500L)
                true
            } ?: false
            if (!started) {
                val folders = ensureMusicLibraryLoaded()
                val all = OfflineLibraryOrganizer.allTracks(folders)
                if (all.isNotEmpty()) {
                    playOfflineQueue("Budzik (offline)", all.shuffled().take(50), 0)
                    withTimeoutOrNull(10_000L) { while (!isAnythingPlaying()) delay(500L) }
                }
                if (!isAnythingPlaying()) {
                    playSystemAlarmSound()
                    alarmFadeActive = false
                    return@launch
                }
            }
            // Media3 now shows the playback notification; drop the temporary alarm one.
            androidx.core.app.NotificationManagerCompat.from(this@RadioMediaService).cancel(ALARM_NOTIFICATION_ID)
            if (fadeSec > 0) {
                val steps = fadeSec * 4
                for (i in 1..steps) {
                    if (!alarmFadeActive) break
                    setAllPlayersVolume(0.05f + 0.95f * i / steps)
                    delay(250L)
                }
            }
            alarmFadeActive = false
            setAllPlayersVolume(1f)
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
        val uri = android.media.RingtoneManager.getActualDefaultRingtoneUri(this, android.media.RingtoneManager.TYPE_ALARM)
            ?: android.media.RingtoneManager.getDefaultUri(android.media.RingtoneManager.TYPE_NOTIFICATION)
            ?: return
        alarmRingtone?.stop()
        alarmRingtone = android.media.RingtoneManager.getRingtone(this, uri)?.apply {
            audioAttributes = android.media.AudioAttributes.Builder()
                .setUsage(android.media.AudioAttributes.USAGE_ALARM)
                .setContentType(android.media.AudioAttributes.CONTENT_TYPE_SONIFICATION)
                .build()
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) isLooping = true
            play()
        }
        getSystemService(android.app.NotificationManager::class.java)
            ?.notify(ALARM_NOTIFICATION_ID, alarmNotification("Brak sieci i muzyki offline – dzwonek systemowy."))
        serviceScope.launch {
            delay(5 * 60_000L)
            alarmRingtone?.stop()
            alarmRingtone = null
        }
    }

    private fun stopAlarm(pausePlayback: Boolean) {
        alarmJob?.cancel()
        alarmFadeActive = false
        alarmRingtone?.stop()
        alarmRingtone = null
        setAllPlayersVolume(1f)
        if (pausePlayback && isAnythingPlaying()) togglePlayPause()
        androidx.core.app.NotificationManagerCompat.from(this).cancel(ALARM_NOTIFICATION_ID)
        if (!isAnythingPlaying()) {
            androidx.core.app.ServiceCompat.stopForeground(this, androidx.core.app.ServiceCompat.STOP_FOREGROUND_REMOVE)
        }
    }

    override fun resumeLatestAudiobook() {
        serviceScope.launch {
            val current = currentAudiobook
            if (current != null && current.chapters.isNotEmpty()) {
                if (PlaybackEngineBridge.snapshot.value.activeSource == PlaybackSource.AUDIOBOOK) {
                    if (!localPlayer.isPlaying) togglePlayPause()
                } else {
                    playAudiobook(current)
                }
                return@launch
            }
            val books = withTimeoutOrNull(5_000L) {
                PlaybackEngineBridge.cachedAudiobooks.first { it.isNotEmpty() }
            }.orEmpty()
            val book = books
                .filter { it.chapters.isNotEmpty() && !it.isCompleted && it.lastPlayedAtMs > 0L }
                .maxByOrNull { it.lastPlayedAtMs }
                ?: return@launch
            playAudiobook(book)
        }
    }

    override fun togglePlayPause() {
        val src = PlaybackEngineBridge.snapshot.value.activeSource
        if (src == PlaybackSource.OFFLINE || src == PlaybackSource.AUDIOBOOK) {
            if (localPlayer.isPlaying) {
                localPlayer.pause()
                if (src == PlaybackSource.AUDIOBOOK) persistCurrentAudiobookProgress(force = true)
            } else {
                if (localPlayer.playbackState == Player.STATE_ENDED) {
                    localPlayer.seekTo(0, 0L)
                } else if (src == PlaybackSource.AUDIOBOOK && currentSettings.audiobookAutoRewindSec > 0) {
                    val back = (localPlayer.currentPosition - currentSettings.audiobookAutoRewindSec * 1000L)
                        .coerceAtLeast(0L)
                    localPlayer.seekTo(back)
                }
                if (localPlayer.playbackState == Player.STATE_IDLE) localPlayer.prepare()
                localPlayer.play()
            }
        } else {
            if (radioPlayer.isPlaying) {
                radioPlayer.pause()
                if (isAdOverrideActive) adFallbackPlayer.pause()
            } else {
                if (radioPlayer.mediaItemCount == 0) {
                    val defaultStation = currentStation
                        ?: resolvedStations.firstOrNull { it.id == currentSettings.defaultStationId }
                        ?: resolvedStations.firstOrNull()
                    if (defaultStation != null) playStation(defaultStation)
                } else {
                    if (radioPlayer.playbackState == Player.STATE_IDLE) radioPlayer.prepare()
                    radioPlayer.play()
                    if (isAdOverrideActive && adFallbackPlayer.mediaItemCount > 0) {
                        adFallbackPlayer.play()
                    }
                }
            }
        }
    }

    override fun skipNext() {
        val src = PlaybackEngineBridge.snapshot.value.activeSource
        if (src == PlaybackSource.OFFLINE || src == PlaybackSource.AUDIOBOOK) {
            if (localPlayer.hasNextMediaItem()) localPlayer.seekToNextMediaItem()
            else if (src == PlaybackSource.OFFLINE && localPlayer.mediaItemCount > 0) localPlayer.seekTo(0, 0L)
        } else if (resolvedStations.isNotEmpty()) {
            val idx = resolvedStations.indexOfFirst { it.id == currentStation?.id }.coerceAtLeast(0)
            playStation(resolvedStations[(idx + 1) % resolvedStations.size])
        }
    }

    override fun skipPrevious() {
        val src = PlaybackEngineBridge.snapshot.value.activeSource
        if (src == PlaybackSource.OFFLINE || src == PlaybackSource.AUDIOBOOK) {
            if (localPlayer.currentPosition > 4000L) localPlayer.seekTo(0L)
            else if (localPlayer.hasPreviousMediaItem()) localPlayer.seekToPreviousMediaItem()
            else if (src == PlaybackSource.OFFLINE && localPlayer.mediaItemCount > 0) {
                localPlayer.seekTo(localPlayer.mediaItemCount - 1, 0L)
            }
        } else if (resolvedStations.isNotEmpty()) {
            val idx = resolvedStations.indexOfFirst { it.id == currentStation?.id }.coerceAtLeast(0)
            playStation(resolvedStations[(idx - 1 + resolvedStations.size) % resolvedStations.size])
        }
    }

    override fun seekTo(positionMs: Long) {
        val src = PlaybackEngineBridge.snapshot.value.activeSource
        if (src == PlaybackSource.OFFLINE || src == PlaybackSource.AUDIOBOOK) {
            // The seek bar shows the episode's time at the played speed (see the ticker).
            val track = if (src == PlaybackSource.OFFLINE) currentOfflineQueue.getOrNull(localPlayer.currentMediaItemIndex) else null
            if (isYouTubeTrack(track)) seekToMediaMs(track, (positionMs.coerceAtLeast(0L) * mediaTimeFactor(track)).toLong())
            else localPlayer.seekTo(positionMs.coerceAtLeast(0L))
            if (src == PlaybackSource.AUDIOBOOK) persistCurrentAudiobookProgress(force = true)
        }
    }

    override fun triggerManualAdSkip() {
        if (isAdOverrideActive) {
            cancelAdSkipAndReturn()
            return
        }
        startMidRollAdOverride(
            reason = "Ręczne pominięcie reklamy",
            durationSeconds = currentSettings.adManualSkipSeconds,
            manual = true
        )
    }

    private fun startMidRollAdOverride(reason: String, durationSeconds: Int, manual: Boolean) {
        val originStation = currentStation ?: resolvedStations.firstOrNull() ?: return
        isAdOverrideActive = true
        isManualAdOverride = manual
        radioPlayer.volume = 0f

        val action = currentSettings.adSkipAction
        val folders = PlaybackEngineBridge.cachedFolders.value
        val fallbackFolder = folders.firstOrNull {
            it.uriString == currentSettings.fallbackFolderUri && it.tracks.isNotEmpty()
        } ?: folders.firstOrNull { it.tracks.isNotEmpty() }

        var fallbackSubtitle: String? = null

        when (action) {
            AdSkipAction.SWITCH_TO_OFFLINE -> {
                if (fallbackFolder != null) {
                    val idx = offlineFallbackCursor % fallbackFolder.tracks.size
                    offlineFallbackCursor++
                    val track = fallbackFolder.tracks[idx]
                    val items = fallbackFolder.tracks.map { MediaItem.fromUri(it.uriString.toUri()) }
                    adFallbackPlayer.setMediaItems(items, idx, 0L)
                    adFallbackPlayer.volume = 1f
                    adFallbackPlayer.prepare()
                    adFallbackPlayer.play()
                    fallbackSubtitle = "Reklama pominięta · Offline: ${track.title}"
                } else {
                    fallbackSubtitle = startRadio357FallbackOrMute(originStation)
                }
            }
            AdSkipAction.SWITCH_TO_RADIO_357 -> {
                fallbackSubtitle = startRadio357FallbackOrMute(originStation)
            }
            AdSkipAction.MUTE -> {
                adFallbackPlayer.stop()
                fallbackSubtitle = "Reklama wyciszona · czekam na powrót muzyki"
            }
        }

        adCountdownJob?.cancel()
        adCountdownJob = serviceScope.launch {
            var remaining = durationSeconds
            while (remaining > 0 && isActive) {
                PlaybackEngineBridge.updateSnapshot { snap ->
                    snap.copy(
                        liveSubtitle = fallbackSubtitle,
                        adGuard = AdGuardStatus(
                            enabled = currentSettings.adSkipEnabled,
                            action = action,
                            isStrippingPreRoll = false,
                            isSkippingAd = true,
                            reason = reason,
                            secondsRemaining = remaining,
                            returnStationName = originStation.name
                        )
                    )
                }
                delay(1000L)
                remaining--
            }
            if (isActive) cancelAdSkipAndReturn()
        }
    }

    private fun startRadio357FallbackOrMute(originStation: RadioStation): String {
        val r357 = resolvedStations.firstOrNull { it.id == DefaultStations.RADIO_357_ID }
        return if (r357 != null && originStation.id != r357.id) {
            val item = MediaItem.fromUri(r357.streamUrl)
            val src = ProgressiveMediaSource.Factory(fallbackIcyDataSourceFactory).createMediaSource(item)
            adFallbackPlayer.setMediaSource(src)
            adFallbackPlayer.volume = 1f
            adFallbackPlayer.prepare()
            adFallbackPlayer.play()
            "Reklama pominięta · gra chwilowo Radio 357"
        } else {
            adFallbackPlayer.stop()
            "Reklama wyciszona · czekam na powrót audycji"
        }
    }

    override fun cancelAdSkipAndReturn() {
        stopAdOverrideInternal()
        radioPlayer.volume = 1f
        val station = currentStation
        if (station != null) {
            PlaybackEngineBridge.updateSnapshot { snap ->
                snap.copy(liveTitle = station.name, liveSubtitle = station.subtitle)
            }
        }
    }

    private fun stopAdOverrideInternal() {
        adCountdownJob?.cancel()
        adCountdownJob = null
        isAdOverrideActive = false
        isManualAdOverride = false
        adFallbackPlayer.stop()
        adFallbackPlayer.clearMediaItems()
        radioPlayer.volume = 1f
        PlaybackEngineBridge.updateSnapshot { snap ->
            snap.copy(
                adGuard = snap.adGuard.copy(
                    isSkippingAd = false,
                    reason = null,
                    secondsRemaining = 0,
                    returnStationName = null
                )
            )
        }
    }

    override fun setShuffle(enabled: Boolean) {
        if (PlaybackEngineBridge.snapshot.value.activeSource == PlaybackSource.OFFLINE) {
            localPlayer.shuffleModeEnabled = enabled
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

    private val libraryCallback = object : MediaLibrarySession.Callback {
        override fun onConnect(
            session: MediaSession,
            controller: MediaSession.ControllerInfo
        ): MediaSession.ConnectionResult =
            MediaSession.ConnectionResult.AcceptedResultBuilder()
                .setAvailablePlayerCommands(MediaSession.ConnectionResult.DEFAULT_PLAYER_COMMANDS)
                .setAvailableSessionCommands(
                    SessionButtons.withCustomCommands(MediaSession.ConnectionResult.DEFAULT_SESSION_AND_LIBRARY_COMMANDS)
                )
                .setMediaButtonPreferences(currentSessionButtons)
                .build()

        override fun onCustomCommand(
            session: MediaSession,
            controller: MediaSession.ControllerInfo,
            customCommand: SessionCommand,
            args: Bundle
        ): ListenableFuture<SessionResult> {
            if (customCommand.customAction !in SessionButtons.ALL_ACTIONS) {
                return Futures.immediateFuture(SessionResult(SessionError.ERROR_NOT_SUPPORTED))
            }
            handleSessionButton(customCommand.customAction)
            return Futures.immediateFuture(SessionResult(SessionResult.RESULT_SUCCESS))
        }

        override fun onGetLibraryRoot(
            session: MediaLibrarySession,
            browser: MediaSession.ControllerInfo,
            params: LibraryParams?
        ): ListenableFuture<LibraryResult<MediaItem>> {
            // Root hints for Android Auto / Automotive: lists for categories, grid tiles for albums,
            // plus "search supported" so the car shows the search button and accepts voice queries.
            val rootExtras = Bundle().apply {
                putBoolean(EXTRA_SEARCH_SUPPORTED, true)
                putInt(MediaConstants.EXTRAS_KEY_CONTENT_STYLE_BROWSABLE, MediaConstants.EXTRAS_VALUE_CONTENT_STYLE_LIST_ITEM)
                putInt(MediaConstants.EXTRAS_KEY_CONTENT_STYLE_PLAYABLE, MediaConstants.EXTRAS_VALUE_CONTENT_STYLE_LIST_ITEM)
            }
            val rootParams = LibraryParams.Builder()
                .setExtras(rootExtras)
                .setOffline(params?.isOffline ?: false)
                .setRecent(params?.isRecent ?: false)
                .build()
            return Futures.immediateFuture(LibraryResult.ofItem(mediaItems.node(NODE_ROOT, "3DAC Player"), rootParams))
        }

        override fun onSearch(
            session: MediaLibrarySession,
            browser: MediaSession.ControllerInfo,
            query: String,
            params: LibraryParams?
        ): ListenableFuture<LibraryResult<Void>> {
            val count = searchLibraryItems(query).size
            session.notifySearchResultChanged(browser, query, count, params)
            return Futures.immediateFuture(LibraryResult.ofVoid())
        }

        override fun onGetSearchResult(
            session: MediaLibrarySession,
            browser: MediaSession.ControllerInfo,
            query: String,
            page: Int,
            pageSize: Int,
            params: LibraryParams?
        ): ListenableFuture<LibraryResult<ImmutableList<MediaItem>>> {
            val all = searchLibraryItems(query)
            val size = pageSize.takeIf { it > 0 } ?: all.size.coerceAtLeast(1)
            val paged = all.drop((page.coerceAtLeast(0)) * size).take(size)
            return Futures.immediateFuture(LibraryResult.ofItemList(ImmutableList.copyOf(paged), params))
        }

        override fun onGetChildren(
            session: MediaLibrarySession,
            browser: MediaSession.ControllerInfo,
            parentId: String,
            page: Int,
            pageSize: Int,
            params: LibraryParams?
        ): ListenableFuture<LibraryResult<ImmutableList<MediaItem>>> {
            val folders = PlaybackEngineBridge.cachedFolders.value
            val allTracks = OfflineLibraryOrganizer.allTracks(folders)
            val books = PlaybackEngineBridge.cachedAudiobooks.value

            val items: List<MediaItem> = when {
                parentId == NODE_ROOT -> listOf(
                    mediaItems.node(NODE_RESUME, "Wznów"),
                    mediaItems.node(NODE_RADIO, "Polskie Radio (357)"),
                    mediaItems.node(NODE_AUDIOBOOKS, "Audiobooki (${books.size})"),
                    mediaItems.node(NODE_BOOKMARKS, "Zakładki"),
                    mediaItems.node(NODE_ALBUMS, "Albumy", gridChildren = true),
                    mediaItems.node(NODE_PLAYLISTS, "Playlisty (${cachedPlaylists.size})"),
                    mediaItems.node(NODE_PODCASTS, "Podcasty (${cachedPodcasts.size})", gridChildren = true),
                    mediaItems.node(NODE_NEW_EPISODES, "Nowe odcinki"),
                    mediaItems.node(NODE_LISTEN_QUEUE, "Do posłuchania (${listenQueue().size})"),
                    mediaItems.node(NODE_ARTISTS, "Artyści"),
                    mediaItems.node(NODE_FOLDERS, "Foldery"),
                    mediaItems.node(NODE_SINGLES, "Single")
                )
                parentId == NODE_RESUME -> buildResumeItems(books)
                parentId == NODE_RADIO -> resolvedStations.map { station ->
                    MediaItem.Builder()
                        .setMediaId("radio:${station.id}")
                        .setUri(station.streamUrl)
                        .setMediaMetadata(
                            MediaMetadata.Builder()
                                .setTitle(station.name)
                                .setSubtitle(station.subtitle)
                                .setIsBrowsable(false)
                                .setIsPlayable(true)
                                .build()
                        )
                        .build()
                }
                parentId == NODE_AUDIOBOOKS -> books.map { book ->
                    MediaItem.Builder()
                        .setMediaId("audiobook:${book.id}")
                        .setMediaMetadata(
                            MediaMetadata.Builder()
                                .setTitle(book.title)
                                .setSubtitle("${book.author} · ${(book.progressFraction * 100).toInt()}%")
                                .setArtworkUri(mediaItems.artworkUri(book.artworkPath))
                                .setIsBrowsable(false)
                                .setIsPlayable(true)
                                .build()
                        )
                        .build()
                }
                parentId == NODE_FOLDERS -> folders.map { folder ->
                    mediaItems.node("folder:${folder.uriString}", "${folder.displayName} (${folder.trackCount})")
                }
                parentId == NODE_ARTISTS -> OfflineLibraryOrganizer.groupByArtists(allTracks, OfflineSortOrder.NAME_ASC)
                    .map { g -> mediaItems.node(g.id, "${g.title} (${g.trackCount})", artwork = g.artworkPath) }
                parentId == NODE_ALBUMS -> OfflineLibraryOrganizer.groupByAlbums(allTracks, OfflineSortOrder.NAME_ASC)
                    .map { g -> mediaItems.node(g.id, "${g.title} (${g.trackCount})", artwork = g.artworkPath) }
                parentId == NODE_SINGLES -> OfflineLibraryOrganizer.extractSingles(allTracks, OfflineSortOrder.NAME_ASC)
                    .map { mediaItems.track(it) }
                parentId == NODE_BOOKMARKS -> books
                    .flatMap { book -> book.bookmarks.map { book to it } }
                    .sortedByDescending { it.second.createdAtMs }
                    .take(60)
                    .let { fromBooks ->
                        // podcast moments first: they are the ones saved with one tap in the car
                        cachedEpisodeBookmarks.take(40).map { b ->
                            MediaItem.Builder()
                                .setMediaId("epbookmark:${b.createdAtMs}")
                                .setMediaMetadata(
                                    MediaMetadata.Builder()
                                        .setTitle(b.note.ifBlank { b.title })
                                        .setSubtitle("${b.podcast} · ${pl.radiodrive.app.util.TimeFormatters.formatTimestamp(b.positionMs)}")
                                        .setArtworkUri(mediaItems.artworkUri(b.image))
                                        .setIsBrowsable(false)
                                        .setIsPlayable(true)
                                        .build()
                                )
                                .build()
                        } + fromBooks.map { (book, bm) ->
                        MediaItem.Builder()
                            .setMediaId(pl.radiodrive.app.data.BookmarkExport.mediaId(bm))
                            .setMediaMetadata(
                                MediaMetadata.Builder()
                                    .setTitle(bm.note.ifBlank { bm.chapterTitle })
                                    .setSubtitle("${book.title} · ${bm.chapterTitle} · ${pl.radiodrive.app.util.TimeFormatters.formatTimestamp(bm.positionMs)}")
                                    .setArtworkUri(mediaItems.artworkUri(book.artworkPath))
                                    .setIsBrowsable(false)
                                    .setIsPlayable(true)
                                    .build()
                            )
                            .build()
                        }
                    }
                parentId == NODE_LISTEN_QUEUE -> listenQueue().mapIndexed { idx, q ->
                    mediaItems.podcastEpisode(pl.radiodrive.app.data.PodcastFeed(q.subscription, listOf(q.episode)), 0, q.episode, cachedPodcastProgress[q.audioUrl])
                        .buildUpon().setMediaId("podqueue:$idx").build()
                }
                // The same "Nowe" inbox as in the app, newest first.
                parentId == NODE_NEW_EPISODES -> {
                    newEpisodesOf(cachedPodcasts).map { fe -> mediaItems.podcastEpisode(fe.feed, fe.index, fe.episode, cachedPodcastProgress[fe.episode.audioUrl]) }
                }
                // User's groups first, each a folder with its new episodes and podcasts.
                parentId == NODE_PODCASTS -> pl.radiodrive.app.data.PodcastGroups.names(cachedPodcasts, currentExtras).map { g ->
                    val inGroup = pl.radiodrive.app.data.PodcastGroups.inGroup(cachedPodcasts, g, currentExtras)
                    mediaItems.node("podgroup:$g", "$g (${inGroup.size})", artwork = inGroup.firstOrNull()?.imageUrl.orEmpty())
                } + cachedPodcasts.map { sub ->
                    mediaItems.node("podcast:${sub.feedUrl}", sub.title, artwork = sub.imageUrl)
                }
                parentId.startsWith("podgroup:") -> {
                    val group = parentId.removePrefix("podgroup:")
                    val inGroup = pl.radiodrive.app.data.PodcastGroups.inGroup(cachedPodcasts, group, currentExtras)
                    val new = newEpisodesOf(inGroup)
                    val playAll = if (new.isEmpty()) emptyList() else listOf(
                        MediaItem.Builder()
                            .setMediaId("podgroupplay:$group")
                            .setMediaMetadata(
                                MediaMetadata.Builder().setTitle("Graj nowe (${new.size})").setSubtitle(group)
                                    .setIsBrowsable(false).setIsPlayable(true).build()
                            )
                            .build()
                    )
                    playAll + new.map { fe -> mediaItems.podcastEpisode(fe.feed, fe.index, fe.episode, null) } +
                        inGroup.map { sub -> mediaItems.node("podcast:${sub.feedUrl}", sub.title, artwork = sub.imageUrl) }
                }
                parentId.startsWith("podcast:") -> {
                    val feed = podcastFeedFor(parentId.removePrefix("podcast:"))
                    feed?.episodes?.take(40)?.mapIndexed { idx, ep -> mediaItems.podcastEpisode(feed, idx, ep, cachedPodcastProgress[ep.audioUrl]) }.orEmpty()
                }
                parentId == NODE_PLAYLISTS -> cachedPlaylists.map { p ->
                    mediaItems.node("playlist:${p.id}", "${p.name} (${p.entries.size})")
                }
                parentId.startsWith("playlist:") -> {
                    val playlist = cachedPlaylists.firstOrNull { it.id == parentId.removePrefix("playlist:") }
                    if (playlist == null) emptyList() else {
                        val tracks = pl.radiodrive.app.data.PlaylistCodec.resolve(playlist.entries, allTracks)
                        tracks.mapIndexed { idx, t ->
                            mediaItems.track(t).buildUpon().setMediaId("playlistplay:${playlist.id}:$idx").build()
                        }
                    }
                }
                parentId.startsWith("folder:") -> {
                    val uri = parentId.removePrefix("folder:")
                    folders.firstOrNull { it.uriString == uri }?.tracks?.map { mediaItems.track(it) } ?: emptyList()
                }
                parentId.startsWith("artist:") -> {
                    OfflineLibraryOrganizer.groupByArtists(allTracks, OfflineSortOrder.NAME_ASC)
                        .firstOrNull { it.id == parentId }?.tracks?.map { mediaItems.track(it) } ?: emptyList()
                }
                parentId.startsWith("album:") -> {
                    OfflineLibraryOrganizer.groupByAlbums(allTracks, OfflineSortOrder.NAME_ASC)
                        .firstOrNull { it.id == parentId }?.tracks?.map { mediaItems.track(it) } ?: emptyList()
                }
                else -> emptyList()
            }
            return Futures.immediateFuture(LibraryResult.ofItemList(ImmutableList.copyOf(items), params))
        }

        override fun onPlaybackResumption(
            mediaSession: MediaSession,
            controller: MediaSession.ControllerInfo,
            isForPlayback: Boolean
        ): ListenableFuture<MediaSession.MediaItemsWithStartPosition> {
            // "Play" pressed on a car head unit / headset / system media controls while nothing is
            // loaded (e.g. after the app was killed). Our own engine restores the full session
            // (queue, audiobook state, DSP, the right player). We deliberately do not hand items to
            // Media3: it would set them on whichever player the session currently wraps and race
            // with that restore. Media3 then only calls play() on the still-empty player (no-op).
            // A metadata-only request (isForPlayback = false, e.g. System UI preparing its card) must not start audio.
            if (isForPlayback) mainHandler.post { resumePlayback() }
            return Futures.immediateFailedFuture(
                UnsupportedOperationException("Playback resumption is handled by RadioMediaService")
            )
        }

        override fun onAddMediaItems(
            mediaSession: MediaSession,
            controller: MediaSession.ControllerInfo,
            mediaItems: MutableList<MediaItem>
        ): ListenableFuture<MutableList<MediaItem>> {
            val first = mediaItems.firstOrNull()
            val voiceQuery = first?.requestMetadata?.searchQuery
            if (first != null && first.mediaId.isBlank() && voiceQuery != null) {
                // "Hey Google, zagraj <X> w 3DAC Player": play the best match, or resume on an empty query
                val best = searchLibraryItems(voiceQuery).firstOrNull { it.mediaMetadata.isPlayable == true }
                if (best == null) {
                    mainHandler.post { if (!radioPlayer.isPlaying && !localPlayer.isPlaying) togglePlayPause() }
                    return Futures.immediateFuture(mutableListOf())
                }
                return onAddMediaItems(mediaSession, controller, mutableListOf(best))
            }
            if (first != null) startPlaybackForMediaId(first.mediaId)
            // Media3 strips MediaItem.localConfiguration from items sent by controllers (Android Auto,
            // Bluetooth/Assistant). Returning them unresolved hands URI-less items to ExoPlayer, which
            // throws. Playback itself is driven by the posted commands above, so here we only return
            // items that carry a playable URI and drop anything we cannot resolve.
            val resolved = mediaItems.mapNotNull { resolvePlayableMediaItem(it) }
            return Futures.immediateFuture(resolved.toMutableList())
        }
    }

    /** "Wznów": the current/most recent audiobooks first, then the last radio station. */
    private fun buildResumeItems(books: List<Audiobook>): List<MediaItem> {
        val recentBooks = books
            .filter { it.isStarted && !it.isCompleted }
            .sortedByDescending { it.lastPlayedAtMs }
            .take(5)
            .map { mediaItems.audiobook(it) }
        val station = currentStation?.let { listOf(mediaItems.station(it)) }.orEmpty()
        return recentBooks + station
    }

    /** Simple case/diacritics-insensitive search across stations, audiobooks, albums and tracks. */
    private fun searchLibraryItems(rawQuery: String): List<MediaItem> {
        val query = LibrarySearch.normalize(rawQuery)
        if (query.isBlank()) return emptyList()
        val folders = PlaybackEngineBridge.cachedFolders.value
        val allTracks = OfflineLibraryOrganizer.allTracks(folders)
        val books = PlaybackEngineBridge.cachedAudiobooks.value

        // Every result gets a relevance score; the kind only breaks ties (stations, books, albums, ...).
        val scored = mutableListOf<Triple<Int, Int, MediaItem>>()
        resolvedStations.forEach { st ->
            val sc = LibrarySearch.score(query, st.name, st.code)
            if (sc > 0) scored += Triple(sc, 6, mediaItems.station(st))
        }
        books.forEach { b ->
            val sc = LibrarySearch.score(query, b.title, b.author)
            if (sc > 0) scored += Triple(sc, 5, mediaItems.audiobook(b))
        }
        OfflineLibraryOrganizer.groupByAlbums(allTracks, OfflineSortOrder.NAME_ASC).forEach { g ->
            val sc = LibrarySearch.score(query, g.title, g.subtitle)
            if (sc > 0) scored += Triple(sc, 4, mediaItems.node(g.id, "${g.title} (${g.trackCount})", artwork = g.artworkPath))
        }
        cachedPlaylists.forEach { p ->
            val sc = LibrarySearch.score(query, p.name)
            if (sc > 0) scored += Triple(sc, 3, mediaItems.node("playlist:${p.id}", "${p.name} (${p.entries.size})"))
        }
        cachedPodcasts.forEach { sub ->
            val sc = LibrarySearch.score(query, sub.title, sub.author)
            if (sc > 0) scored += Triple(sc, 3, mediaItems.node("podcast:${sub.feedUrl}", sub.title, artwork = sub.imageUrl))
            podcastFeedFor(sub.feedUrl)?.let { feed ->
                feed.episodes.take(60).forEachIndexed { idx, ep ->
                    val esc = LibrarySearch.score(query, ep.title, sub.title)
                    if (esc > 0) scored += Triple(esc - 5, 1, mediaItems.podcastEpisode(feed, idx, ep, cachedPodcastProgress[ep.audioUrl]))
                }
            }
        }
        allTracks.forEach { t ->
            val sc = LibrarySearch.score(query, t.title, t.artist, t.album)
            if (sc > 0) scored += Triple(sc, 2, mediaItems.track(t))
        }
        return scored
            .sortedWith(compareByDescending<Triple<Int, Int, MediaItem>> { it.first }.thenByDescending { it.second })
            .take(60)
            .map { it.third }
    }

    private fun resolvePlayableMediaItem(item: MediaItem): MediaItem? {
        if (item.localConfiguration != null) return item
        val id = item.mediaId
        val uri: String? = when {
            id.startsWith("radio:") -> resolvedStations.firstOrNull { it.id == id.removePrefix("radio:") }?.streamUrl
            id.startsWith("offline:") -> id.removePrefix("offline:")
            id.startsWith("playlistplay:") -> resolvePlaylistMediaId(id)?.let { (_, tracks, idx) -> tracks.getOrNull(idx)?.uriString }
            id.startsWith("podgroupplay:") -> newEpisodesOf(
                pl.radiodrive.app.data.PodcastGroups.inGroup(cachedPodcasts, id.removePrefix("podgroupplay:"), currentExtras)
            ).firstOrNull()?.episode?.audioUrl
            id.startsWith("epbookmark:") -> cachedEpisodeBookmarks
                .firstOrNull { it.createdAtMs == id.removePrefix("epbookmark:").toLongOrNull() }?.audioUrl
            id.startsWith("podqueue:") -> listenQueue().getOrNull(id.removePrefix("podqueue:").toIntOrNull() ?: -1)?.audioUrl
            id.startsWith("podcastplay:") -> id.removePrefix("podcastplay:").let { body ->
                podcastFeedFor(body.substringAfter(':'))?.episodes?.getOrNull(body.substringBefore(':').toIntOrNull() ?: -1)?.audioUrl
            }
            id.startsWith("bookmark:") -> pl.radiodrive.app.data.BookmarkExport.parseMediaId(id)?.let { (bookId, ch, _) ->
                val book = PlaybackEngineBridge.cachedAudiobooks.value.firstOrNull { it.id == bookId } ?: return null
                return book.chapters.getOrNull(ch)?.let { mediaItems.chapter(book, it).buildUpon().setMediaId(id).build() }
            }
            id.startsWith("audiobook:") -> PlaybackEngineBridge.cachedAudiobooks.value
                .firstOrNull { it.id == id.removePrefix("audiobook:") }
                ?.let { book ->
                    val ch = book.chapters.getOrNull(book.currentChapterIndex) ?: book.chapters.firstOrNull()
                    return ch?.let { mediaItems.chapter(book, it).buildUpon().setMediaId(id).build() }
                }
            else -> null
        }
        return uri?.takeIf { it.isNotBlank() }?.let { item.buildUpon().setUri(it).build() }
    }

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
        val name = (track?.fileName?.ifBlank { track.uriString } ?: "").lowercase(java.util.Locale.US)
        return name.endsWith(".flac") || name.endsWith(".wav") || name.endsWith(".alac") ||
            name.endsWith(".aiff") || name.endsWith(".aif") || name.endsWith(".wv") || name.endsWith(".ape")
    }

    override fun onDestroy() {
        pl.radiodrive.app.audio.youtube.YouTubeAudioEngine.shutdown()
        if (PlaybackEngineBridge.snapshot.value.activeSource == PlaybackSource.AUDIOBOOK) {
            persistCurrentAudiobookProgress(force = true)
        }
        persistLastSessionSnapshot(force = true)
        flushListeningStats()
        deleteFinishedPodcastDownloads(keepCurrent = false)
        audiophileProcessor.dspCore.onSpectrumFrame = null
        audiophileProcessor.dspCore.onMasteringTelemetry = null
        radioAudiophileProcessor.dspCore.onSpectrumFrame = null
        radioAudiophileProcessor.dspCore.onMasteringTelemetry = null
        clearSpectrum()
        PlaybackEngineBridge.clearMasteringTelemetry()
        if (isGpsListening) {
            quietly { locationManager?.removeUpdates(gpsSpeedListener) }
            isGpsListening = false
        }
        quietly { audioManager?.unregisterAudioDeviceCallback(audioDeviceCallback) }
        PlaybackEngineBridge.commandReceiver = null
        val lastSnap = PlaybackEngineBridge.snapshot.value
        pl.radiodrive.app.widget.PlayerWidgetProvider.update(
            applicationContext,
            pl.radiodrive.app.widget.PlayerWidgetProvider.WidgetState(
                title = lastSnap.liveTitle.ifBlank { lastSnap.currentStation?.name.orEmpty() },
                serviceAlive = false
            )
        )
        updateWifiLock(false)
        quietly { unregisterReceiver(bluetoothReceiver) }
        radioDsp.release()
        localDsp.release()
        adCountdownJob?.cancel()
        sleepTimerJob?.cancel()
        sleepShakeListener.unregister()
        alarmJob?.cancel()
        alarmRingtone?.stop()
        reconnectJob?.cancel()
        progressJob?.cancel()
        serviceScope.cancel()
        mediaLibrarySession?.release()
        mediaLibrarySession = null
        radioPlayer.removeListener(radioPlayerListener)
        localPlayer.removeListener(localPlayerListener)
        radioPlayer.release()
        stopTimeshift()
        trueCrossfade.release()
        localPlayer.release()
        adFallbackPlayer.release()
        super.onDestroy()
    }

    companion object {
        private const val TAG = "RadioMediaService"
        private const val SOFT_SEEK_STEP_MS = 15L
        private const val NODE_ROOT = "radiodrive_root"
        private const val NODE_RESUME = "radiodrive_resume"
        /** Legacy MediaBrowserCompat root hint read by Android Auto to show the search button. */
        private const val EXTRA_SEARCH_SUPPORTED = "android.media.browse.SEARCH_SUPPORTED"
        private const val NODE_RADIO = "radiodrive_radio"
        private const val NODE_AUDIOBOOKS = "radiodrive_audiobooks"
        private const val NODE_FOLDERS = "radiodrive_folders"
        private const val NODE_ARTISTS = "radiodrive_artists"
        private const val NODE_ALBUMS = "radiodrive_albums"
        private const val NODE_SINGLES = "radiodrive_singles"
        private const val NODE_PLAYLISTS = "radiodrive_playlists"
        private const val NODE_PODCASTS = "radiodrive_podcasts"
        private const val NODE_LISTEN_QUEUE = "radiodrive_listen_queue"
        private const val NODE_NEW_EPISODES = "radiodrive_new_episodes"
        private const val NODE_BOOKMARKS = "radiodrive_bookmarks"
        private const val ALARM_CHANNEL_ID = "alarm"
        private const val ALARM_NOTIFICATION_ID = 4107
        private const val SALON_BREAK_NOTIFICATION_ID = 3602
    }
}
