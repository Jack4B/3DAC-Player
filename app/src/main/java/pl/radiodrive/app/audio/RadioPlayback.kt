package pl.radiodrive.app.audio

import android.content.Context
import android.os.Handler
import android.util.Log
import androidx.annotation.OptIn
import androidx.core.net.toUri
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.Metadata
import androidx.media3.common.PlaybackException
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
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import pl.radiodrive.app.RadioDriveApp
import pl.radiodrive.app.data.DefaultStations
import pl.radiodrive.app.data.ExtrasSettings
import pl.radiodrive.app.model.AdGuardStatus
import pl.radiodrive.app.model.AdSkipAction
import pl.radiodrive.app.model.AppSettings
import pl.radiodrive.app.model.PlaybackSource
import pl.radiodrive.app.model.RadioStation
import pl.radiodrive.app.util.AppHttp
import pl.radiodrive.app.util.AppLog
import pl.radiodrive.app.util.TimeFormatters
import pl.radiodrive.app.util.quietly

/**
 * Live radio: the player with its fallbacks (backup stream, plain HTTP, reconnecting), pausing and
 * rewinding live, saving a song, and what plays instead of an advert. Runs on the main thread.
 */
@OptIn(UnstableApi::class)
internal class RadioPlayback(
    private val context: Context,
    audioAttributes: AudioAttributes,
    private val processor: SonoraAudiophileProcessor,
    private val host: Host
) {
    /** What the radio needs from the service. */
    interface Host {
        val app: RadioDriveApp
        val scope: CoroutineScope
        val handler: Handler
        val settings: AppSettings
        val extras: ExtrasSettings
        fun playStation(station: RadioStation)
        /** The radio takes over from whatever was playing. */
        fun onStationStarting()
        fun applyDsp()
        fun attachEffects(audioSessionId: Int)
        fun holdWifi(hold: Boolean)
        /** A new station starts at this volume (quietly while the alarm fades in). */
        val startVolume: Float
    }

    var stations: List<RadioStation> = DefaultStations.list
        private set

    /** The station playing now, or the one that would play. */
    var current: RadioStation? = DefaultStations.list.first()

    /** The advert replacement is on: the station itself is muted. */
    var isSkippingAd = false
        private set
    private var isManualSkip = false
    private var adCountdownJob: Job? = null
    private var offlineFallbackCursor = 0

    private var reconnectJob: Job? = null
    private var reconnecting = false
    private val retry = RadioRetry()
    private val network = NetworkReturn(context, host.handler)
    /** Nothing to connect through: it goes on by itself once there is. */
    private var waitsForNetwork = false
    private var startWatchdog: Job? = null

    private val adDetector = AdDetector()

    // Layer 3: Real-time PCM acoustic ad classifier (active on commercial music stations)
    private val acousticAnalyzer = AcousticAdAnalyzerProcessor(
        isAnalysisEnabled = {
            val st = current
            PlaybackEngineBridge.snapshot.value.activeSource == PlaybackSource.RADIO &&
                host.settings.adSkipEnabled &&
                host.settings.acousticAdDetectionEnabled &&
                st != null &&
                !st.isAdFree &&
                !st.isTalkHeavy
        },
        onAcousticSignal = { signal ->
            host.handler.post { handleAcousticSignal(signal) }
        }
    )

    private val icyDataSourceFactory = AdStrippingIcyDataSource.Factory(
        stripPreRoll = { host.settings.adSkipEnabled },
        listener = object : IcyStreamEventListener {
            override fun onPreRollSkipState(
                isSkipping: Boolean,
                reason: String?,
                estimatedDurationMs: Long?
            ) {
                host.handler.post {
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
                host.handler.post {
                    onStationMetadata(
                        rawTitle = streamTitle,
                        rawArtist = null,
                        rawIcyMetadata = rawMetadata
                    )
                }
            }
        }
    )

    private val fallbackIcyDataSourceFactory = AdStrippingIcyDataSource.Factory(
        stripPreRoll = { true },
        listener = object : IcyStreamEventListener {
            override fun onPreRollSkipState(isSkipping: Boolean, reason: String?, estimatedDurationMs: Long?) {}
            override fun onIcyMetadataReceived(rawMetadata: String, streamTitle: String?) {}
        }
    )

    private val hlsHttpFactory = DefaultHttpDataSource.Factory()
        .setUserAgent(AppHttp.STREAM_USER_AGENT)
        .setAllowCrossProtocolRedirects(true)
        .setConnectTimeoutMs(10_000)
        .setReadTimeoutMs(12_000)

    private val renderersFactory = object : DefaultRenderersFactory(context) {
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
                    AudiophileAudioProcessorChain(processor, listOf(acousticAnalyzer))
                )
                .build()
            return AudiophileHiResAudioSink(delegate, processor)
        }
    }

    private val loadControl = DefaultLoadControl.Builder()
        .setBufferDurationsMs(15_000, 45_000, 1_500, 3_500)
        .build()

    val player: ExoPlayer = ExoPlayer.Builder(context, renderersFactory)
        .setLoadControl(loadControl)
        .setAudioAttributes(audioAttributes, true)
        .setHandleAudioBecomingNoisy(true)
        .setWakeMode(C.WAKE_MODE_NETWORK)
        .build()

    private val adPlayer = ExoPlayer.Builder(context)
        .setAudioAttributes(audioAttributes, false)
        .setHandleAudioBecomingNoisy(false)
        .build()

    private val timeshift = RadioTimeshiftController(
        context = context,
        player = player,
        mainHandler = host.handler,
        stripPreRoll = { host.settings.adSkipEnabled },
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
        skipAds = { host.settings.adSkipEnabled },
        onTitle = { raw, title, verdict -> onStationMetadata(rawTitle = title, rawArtist = null, rawIcyMetadata = raw, known = verdict) },
        onAdsSkipped = { ms ->
            val length = TimeFormatters.formatTimestamp(ms)
            AppLog.i("Radio", "${current?.name}: przeskoczono reklamy, $length")
            PlaybackEngineBridge.postUserMessage("Przeskoczono reklamy ($length)")
        },
        onTitleMarked = { savePendingSong() }
    )

    val isPlaying: Boolean get() = player.isPlaying || adPlayer.isPlaying

    /** Wants to play but is not heard yet: connecting or filling the buffer. */
    val isStarting: Boolean get() = player.playWhenReady && (player.playbackState == Player.STATE_BUFFERING || waitsForNetwork)

    fun updateStations(list: List<RadioStation>, defaultId: String) {
        stations = list
        val now = current
        if (now == null) {
            current = list.firstOrNull { it.id == defaultId } ?: list.firstOrNull()
        } else {
            val refreshed = list.firstOrNull { it.id == now.id }
            if (refreshed != null) current = refreshed
            else if (!player.isPlaying) current = list.firstOrNull()
        }
    }

    /** The one [step] places further on the list, going round. */
    fun neighbour(step: Int): RadioStation? {
        if (stations.isEmpty()) return null
        val index = stations.indexOfFirst { it.id == current?.id }.coerceAtLeast(0)
        return stations[(index + step).mod(stations.size)]
    }

    /** Of what is heard now: the station, or what replaces an advert. */
    fun setVolume(volume: Float) {
        if (isSkippingAd) adPlayer.volume = volume else player.volume = volume
    }

    fun play(station: RadioStation) {
        retry.starting(byHand = !reconnecting)
        playUrl(station, station.streamUrl)
    }

    fun togglePlayPause() {
        if (player.isPlaying || isStarting) {
            pause()
        } else if (player.playbackState == Player.STATE_IDLE || player.playbackState == Player.STATE_ENDED) {
            (current ?: stations.firstOrNull { it.id == host.settings.defaultStationId } ?: stations.firstOrNull())
                ?.let { host.playStation(it) }
        } else {
            player.play()
            if (isStarting) {
                PlaybackEngineBridge.updateSnapshot { it.copy(isBuffering = true) }
                current?.let(::armStartWatchdog)
            }
            if (isSkippingAd && adPlayer.mediaItemCount > 0) adPlayer.play()
        }
    }

    /** Also while connecting, or waiting to connect again. */
    fun pause() {
        cancelReconnect()
        startWatchdog?.cancel()
        player.pause()
        if (isSkippingAd) adPlayer.pause()
        if (PlaybackEngineBridge.snapshot.value.activeSource == PlaybackSource.RADIO) {
            PlaybackEngineBridge.updateSnapshot {
                it.copy(isBuffering = false, adGuard = it.adGuard.copy(isStrippingPreRoll = false))
            }
        }
    }

    /** Something else is about to play. */
    fun stop() {
        cancelReconnect()
        stopAdOverride()
        player.stop()
        stopTimeshift()
        host.holdWifi(false)
    }

    fun release() {
        adCountdownJob?.cancel()
        cancelReconnect()
        startWatchdog?.cancel()
        player.removeListener(listener)
        player.release()
        stopTimeshift()
        adPlayer.release()
    }

    /** Moves within the recorded part of the live stream. */
    fun seekBy(deltaMs: Long) {
        val behind = timeshift.seekBy(deltaMs) ?: return
        // what is played now is decided again by where it went
        if (isSkippingAd) cancelAdSkipAndReturn()
        PlaybackEngineBridge.updateSnapshot { it.copy(radioBehindLiveMs = behind) }
    }

    private fun handleAcousticSignal(signal: AdSignal) {
        if (PlaybackEngineBridge.snapshot.value.activeSource != PlaybackSource.RADIO) return
        if (!host.settings.adSkipEnabled || !host.settings.acousticAdDetectionEnabled) return

        when (signal) {
            AdSignal.AD_START -> {
                if (!isSkippingAd && !timeshift.playsAdsOnPurpose) {
                    startAdOverride(
                        reason = "Analiza akustyczna: wykryto blok spotów reklamowych",
                        durationSeconds = host.settings.adManualSkipSeconds,
                        manual = false
                    )
                }
            }
            AdSignal.AD_END -> {
                if (isSkippingAd && !isManualSkip) {
                    cancelAdSkipAndReturn()
                }
            }
            AdSignal.NEUTRAL -> {}
        }
    }

    private val listener = object : Player.Listener {
        override fun onIsPlayingChanged(isPlaying: Boolean) {
            if (PlaybackEngineBridge.snapshot.value.activeSource != PlaybackSource.RADIO) return
            host.holdWifi(isPlaying)

            if (isSkippingAd && adPlayer.mediaItemCount > 0) {
                if (isPlaying && !adPlayer.isPlaying) adPlayer.play()
                else if (!isPlaying && adPlayer.isPlaying) adPlayer.pause()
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
                retry.playing(current)
                cancelReconnect()
                startWatchdog?.cancel()
            }
        }

        override fun onPlaybackStateChanged(playbackState: Int) {
            if (PlaybackEngineBridge.snapshot.value.activeSource != PlaybackSource.RADIO) return
            val station = current
            if (playbackState == Player.STATE_ENDED && player.playWhenReady && station != null) {
                // live radio has no end: the server hung up
                AppLog.w("Radio", "${station.name}: strumień się urwał")
                goOn(
                    station, retry.next(station, network.isOnline),
                    trouble = "Stacja przerwała połączenie. Łączę ponownie...",
                    givenUp = "${station.name} nie odpowiada. Spróbuj za chwilę albo wybierz inną stację."
                )
                return
            }
            // paused while connecting: no spinner
            val buffering = isStarting
            if (playbackState == Player.STATE_READY) {
                startWatchdog?.cancel()
                quietly { host.attachEffects(player.audioSessionId) }
            }
            PlaybackEngineBridge.updateSnapshot {
                it.copy(isBuffering = buffering || it.adGuard.isStrippingPreRoll)
            }
        }

        override fun onPlayWhenReadyChanged(playWhenReady: Boolean, reason: Int) {
            if (PlaybackEngineBridge.snapshot.value.activeSource != PlaybackSource.RADIO) return
            // paused from the notification or a headset while connecting: no spinner, and no starting again by itself
            if (!playWhenReady) cancelReconnect()
            PlaybackEngineBridge.updateSnapshot { it.copy(isBuffering = isStarting) }
        }

        override fun onTracksChanged(tracks: Tracks) {
            if (PlaybackEngineBridge.snapshot.value.activeSource != PlaybackSource.RADIO) return
            val badge = TrackInspection.formatBadge(tracks)
            if (badge.codec.isNotBlank()) {
                processor.dspCore.currentStreamIsLosslessCodec = badge.isLossless
                PlaybackEngineBridge.updateSnapshot { it.copy(audioFormat = badge) }
            }
        }

        override fun onMetadata(metadata: Metadata) {
            if (PlaybackEngineBridge.snapshot.value.activeSource != PlaybackSource.RADIO) return
            for (i in 0 until metadata.length()) {
                val entry = metadata[i]
                if (entry is IcyInfo) {
                    val raw = runCatching { String(entry.rawMetadata, Charsets.UTF_8) }.getOrNull()
                    onStationMetadata(entry.title, null, raw)
                }
            }
        }

        override fun onMediaMetadataChanged(mediaMetadata: MediaMetadata) {
            if (PlaybackEngineBridge.snapshot.value.activeSource != PlaybackSource.RADIO) return
            val title = mediaMetadata.title?.toString()
            val artist = mediaMetadata.artist?.toString()
            if (!title.isNullOrBlank() || !artist.isNullOrBlank()) {
                onStationMetadata(title, artist, null)
            }
        }

        override fun onPlayerError(error: PlaybackException) {
            if (PlaybackEngineBridge.snapshot.value.activeSource != PlaybackSource.RADIO) return
            val st = current
            AppLog.w("Radio", "${st?.name}: ${error.errorCodeName}" + if (retry.onSpareStream) " (zapasowy strumień)" else "", error)
            if (!player.playWhenReady) {
                // The stream ended while paused: it connects again on "play", not by itself.
                PlaybackEngineBridge.updateSnapshot {
                    it.copy(isBuffering = false, adGuard = it.adGuard.copy(isStrippingPreRoll = false))
                }
                return
            }
            if (st == null) return
            val cause = generateSequence(error as Throwable) { it.cause }.last()
            val detail = cause.message?.take(80)?.let { ": $it" }.orEmpty()
            goOn(
                st, retry.next(st, network.isOnline),
                trouble = "Nie mogę połączyć ze stacją (${error.errorCodeName}$detail). Ponawiam połączenie...",
                givenUp = "${st.name} nie odpowiada. Spróbuj za chwilę albo wybierz inną stację."
            )
        }
    }

    private fun onStationMetadata(
        rawTitle: String?,
        rawArtist: String?,
        rawIcyMetadata: String?,
        /** Judged already while it was recorded. */
        known: AdDetectionResult? = null
    ) {
        if (PlaybackEngineBridge.snapshot.value.activeSource != PlaybackSource.RADIO) return
        val station = current ?: return

        val verdict = known ?: adDetector.evaluate(
            stationName = station.name,
            isStationAdFree = station.isAdFree,
            rawTitle = rawTitle,
            rawArtist = rawArtist,
            keywordsCsv = host.settings.adKeywords,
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

        if (!host.settings.adSkipEnabled) return

        when (verdict.signal) {
            AdSignal.AD_START -> {
                if (!isSkippingAd) {
                    val sec = verdict.durationMs
                        ?.let { ((it + 999L) / 1000L).toInt().coerceIn(10, 300) }
                        ?: host.settings.adManualSkipSeconds
                    startAdOverride(
                        reason = verdict.reason ?: "Wykryto reklamę w strumieniu",
                        durationSeconds = sec,
                        manual = false
                    )
                }
            }
            AdSignal.AD_END -> {
                if (isSkippingAd && !isManualSkip) {
                    cancelAdSkipAndReturn()
                }
            }
            AdSignal.NEUTRAL -> {}
        }
    }

    /** The next thing to try with a station that does not play; see [RadioRetry]. */
    private fun goOn(station: RadioStation, step: RadioRetry.Step, trouble: String, givenUp: String) {
        when (step) {
            // at once, e.g. RedCDN -> Revma
            RadioRetry.Step.SPARE_STREAM -> playUrl(station, station.backupStreamUrl)
            RadioRetry.Step.PLAIN_CONNECTION -> playUrl(station, station.streamUrl)
            RadioRetry.Step.AGAIN -> {
                showTrouble(trouble)
                cancelReconnect()
                val delayMs = retry.delayMs
                reconnectJob = host.scope.launch {
                    delay(delayMs)
                    reconnect()
                }
            }
            RadioRetry.Step.WHEN_ONLINE -> awaitNetwork(offline = true, "Brak sieci. Radio włączy się samo, gdy wróci. Muzyka i książki z telefonu grają dalej.")
            RadioRetry.Step.GIVE_UP -> awaitNetwork(offline = false, givenUp)
        }
    }

    private fun showTrouble(message: String) = PlaybackEngineBridge.updateSnapshot {
        it.copy(isPlaying = false, isBuffering = isStarting, adGuard = it.adGuard.copy(isStrippingPreRoll = false), errorMessage = message)
    }

    /** Connects again once there is a network, or another one; not after so long that it would only startle. */
    private fun awaitNetwork(offline: Boolean, message: String) {
        cancelReconnect()
        waitsForNetwork = offline
        showTrouble(message)
        val onTimeout = {
            waitsForNetwork = false
            if (offline && PlaybackEngineBridge.snapshot.value.activeSource == PlaybackSource.RADIO) {
                showTrouble("Brak sieci. Muzyka i książki z telefonu grają dalej.")
            }
        }
        network.await(NETWORK_WAIT_MS, onTimeout) {
            waitsForNetwork = false
            retry.starting(byHand = true)
            reconnect()
        }
    }

    private fun reconnect() {
        val station = current ?: return
        if (PlaybackEngineBridge.snapshot.value.activeSource != PlaybackSource.RADIO || !player.playWhenReady) return
        reconnecting = true
        try {
            host.playStation(station)
        } finally {
            reconnecting = false
        }
    }

    private fun cancelReconnect() {
        reconnectJob?.cancel()
        network.cancel()
        waitsForNetwork = false
    }

    private fun playUrl(station: RadioStation, url: String) {
        cancelReconnect()
        stopAdOverride()
        host.onStationStarting()

        current = station
        adDetector.reset()
        acousticAnalyzer.resetAnalyzer()
        processor.dspCore.resetMasteringTelemetry()
        processor.dspCore.currentStreamIsLosslessCodec = false
        PlaybackEngineBridge.clearMasteringTelemetry()
        player.volume = host.startVolume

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
        pendingSongStart = null
        val isHls = url.contains(".m3u8", ignoreCase = true)
        val timeshiftSource = if (!isHls && !retry.usesPlainConnection(station) && host.extras.radioTimeshift) {
            runCatching { startTimeshift(station, url, mediaItem) }
                .onFailure { Log.w(TAG, "Timeshift unavailable, playing live", it) }
                .getOrNull()
        } else null
        val mediaSource = when {
            isHls -> HlsMediaSource.Factory(hlsHttpFactory).createMediaSource(mediaItem)
            // Media3's own HTTP stack also parses ICY titles (delivered via onMetadata).
            retry.usesPlainConnection(station) -> ProgressiveMediaSource.Factory(hlsHttpFactory).createMediaSource(mediaItem)
            timeshiftSource != null -> timeshiftSource
            else -> ProgressiveMediaSource.Factory(icyDataSourceFactory).createMediaSource(mediaItem)
        }

        player.setMediaSource(mediaSource)
        player.prepare()
        retiredTimeshift.release()
        PlaybackEngineBridge.updateSnapshot {
            if (timeshift.isActive) it.copy(radioBehindLiveMs = 0L, radioTimeshiftMaxMs = 0L)
            else it.copy(radioBehindLiveMs = -1L, radioTimeshiftMaxMs = 0L)
        }
        player.play()
        armStartWatchdog(station)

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
        host.applyDsp()
    }

    private fun startTimeshift(station: RadioStation, url: String, item: MediaItem): MediaSource {
        // its own: what is recorded is ahead of what is heard
        val detector = AdDetector()
        return timeshift.start(
            url, item,
            judge = { raw, title ->
                detector.evaluate(station.name, station.isAdFree, title, rawArtist = null, host.settings.adKeywords, raw)
            },
            adLimitMs = { verdict ->
                verdict.durationMs?.coerceIn(10_000L, 300_000L)
                    ?: if (verdict.isExplicitMarker) MARKED_ADS_LIMIT_MS else host.settings.adManualSkipSeconds * 1_000L
            }
        )
    }

    /** The radio is being recorded for rewinding: what is heard may lag behind what was read. */
    val isRewindable: Boolean get() = timeshift.isActive

    /** What was read ahead of the listener takes effect when it is heard. */
    fun tickTimeshift() = timeshift.tick()

    private fun stopTimeshift() {
        timeshift.stop()
        pendingSongStart = null
        PlaybackEngineBridge.updateSnapshot { it.copy(radioBehindLiveMs = -1L, radioTimeshiftMaxMs = 0L) }
    }

    fun updateTimeshiftStatus() {
        val (exactly, reach) = timeshift.status() ?: return
        // only as fine as the screen shows it: every change draws the whole player again
        val behind = exactly / 1_000L * 1_000L
        val max = maxOf(reach / 10_000L * 10_000L, behind)
        PlaybackEngineBridge.updateSnapshot { it.copy(radioBehindLiveMs = behind, radioTimeshiftMaxMs = max) }
    }

    /** Song waiting to finish before it is saved (start position in the current ring). */
    private var pendingSongStart: Long? = null

    fun saveSong() {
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
                pendingSongStart = song.start
                PlaybackEngineBridge.postUserMessage("Zapiszę „${song.title}”, gdy utwór się skończy.")
            }
            else -> writeSong(song)
        }
    }

    private fun savePendingSong() {
        val start = pendingSongStart ?: return
        val song = timeshift.currentRing?.songAt(start) ?: return
        if (!song.finished) return
        pendingSongStart = null
        writeSong(song)
    }

    private fun writeSong(song: TimeshiftSong) {
        val ring = timeshift.currentRing ?: return
        val station = current?.name
        host.app.applicationScope.launch {
            val result = runCatching {
                val range = RadioSongClip.range(song, ring.bytesPerMs(), ring.oldestPos, ring.writePos)
                val ext = RadioRecorder.extensionFor(ring.contentType)
                val (artist, title) = RadioSongClip.splitTitle(song.title)
                host.app.radioRecorder.saveFile(RadioSongClip.fileName(song.title, ext), RadioRecorder.mimeFor(ext)) { out ->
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

    fun goLive() {
        if (PlaybackEngineBridge.snapshot.value.activeSource != PlaybackSource.RADIO) return
        if (!timeshift.goLive()) return
        if (isSkippingAd) cancelAdSkipAndReturn()
        PlaybackEngineBridge.updateSnapshot { it.copy(radioBehindLiveMs = 0L) }
        if (!player.playWhenReady) player.play()
    }

    /**
     * A station that is still "connecting" after [START_TIMEOUT_MS] never fails on its own
     * (the stream just sends nothing usable), which left an endless spinner. Walk the fallbacks:
     * backup URL, then Media3's plain HTTP stack, then a visible error instead of the spinner.
     */
    private fun armStartWatchdog(station: RadioStation) {
        startWatchdog?.cancel()
        startWatchdog = host.scope.launch {
            delay(START_TIMEOUT_MS)
            val snap = PlaybackEngineBridge.snapshot.value
            if (snap.activeSource != PlaybackSource.RADIO || current?.id != station.id) return@launch
            if (player.isPlaying || player.playbackState == Player.STATE_READY) return@launch
            if (!player.playWhenReady || isSkippingAd) return@launch
            Log.w(TAG, "Radio start timeout on ${station.name} (backup=${retry.onSpareStream}, plain=${retry.usesPlainConnection(station)})")
            val step = retry.next(station, network.isOnline, silent = true)
            if (step != RadioRetry.Step.SPARE_STREAM && step != RadioRetry.Step.PLAIN_CONNECTION) {
                player.stop()
                stopTimeshift()
            }
            goOn(
                station, step,
                trouble = "${station.name} nie przesyła dźwięku. Ponawiam połączenie...",
                givenUp = "${station.name} nie przesyła dźwięku. Sprawdź internet " +
                    "(i czy 3DAC Player ma dostęp do danych w ustawieniach systemu) albo wybierz inną stację."
            )
        }
    }

    /** "Pomiń reklamę": starts the replacement by hand, or ends it. */
    fun toggleAdSkip() {
        if (isSkippingAd) {
            cancelAdSkipAndReturn()
            return
        }
        startAdOverride(
            reason = "Ręczne pominięcie reklamy",
            durationSeconds = host.settings.adManualSkipSeconds,
            manual = true
        )
    }

    private fun startAdOverride(reason: String, durationSeconds: Int, manual: Boolean) {
        val originStation = current ?: stations.firstOrNull() ?: return
        isSkippingAd = true
        isManualSkip = manual
        player.volume = 0f

        val action = host.settings.adSkipAction
        val folders = PlaybackEngineBridge.cachedFolders.value
        val fallbackFolder = folders.firstOrNull {
            it.uriString == host.settings.fallbackFolderUri && it.tracks.isNotEmpty()
        } ?: folders.firstOrNull { it.tracks.isNotEmpty() }

        var fallbackSubtitle: String? = null

        when (action) {
            AdSkipAction.SWITCH_TO_OFFLINE -> {
                if (fallbackFolder != null) {
                    val idx = offlineFallbackCursor % fallbackFolder.tracks.size
                    offlineFallbackCursor++
                    val track = fallbackFolder.tracks[idx]
                    val items = fallbackFolder.tracks.map { MediaItem.fromUri(it.uriString.toUri()) }
                    adPlayer.setMediaItems(items, idx, 0L)
                    adPlayer.volume = 1f
                    adPlayer.prepare()
                    adPlayer.play()
                    fallbackSubtitle = "Reklama pominięta · Gra: ${track.title}"
                } else {
                    fallbackSubtitle = startRadio357FallbackOrMute(originStation)
                }
            }
            AdSkipAction.SWITCH_TO_RADIO_357 -> {
                fallbackSubtitle = startRadio357FallbackOrMute(originStation)
            }
            AdSkipAction.MUTE -> {
                adPlayer.stop()
                fallbackSubtitle = "Reklama wyciszona · czekam na powrót muzyki"
            }
        }

        adCountdownJob?.cancel()
        adCountdownJob = host.scope.launch {
            var remaining = durationSeconds
            while (remaining > 0 && isActive) {
                PlaybackEngineBridge.updateSnapshot { snap ->
                    snap.copy(
                        liveSubtitle = fallbackSubtitle,
                        adGuard = AdGuardStatus(
                            enabled = host.settings.adSkipEnabled,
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
        val r357 = stations.firstOrNull { it.id == DefaultStations.RADIO_357_ID }
        return if (r357 != null && originStation.id != r357.id) {
            val item = MediaItem.fromUri(r357.streamUrl)
            val src = ProgressiveMediaSource.Factory(fallbackIcyDataSourceFactory).createMediaSource(item)
            adPlayer.setMediaSource(src)
            adPlayer.volume = 1f
            adPlayer.prepare()
            adPlayer.play()
            "Reklama pominięta · gra chwilowo Radio 357"
        } else {
            adPlayer.stop()
            "Reklama wyciszona · czekam na powrót audycji"
        }
    }

    fun cancelAdSkipAndReturn() {
        stopAdOverride()
        player.volume = 1f
        val station = current
        if (station != null) {
            PlaybackEngineBridge.updateSnapshot { snap ->
                snap.copy(liveTitle = station.name, liveSubtitle = station.subtitle)
            }
        }
    }

    private fun stopAdOverride() {
        adCountdownJob?.cancel()
        adCountdownJob = null
        isSkippingAd = false
        isManualSkip = false
        adPlayer.stop()
        adPlayer.clearMediaItems()
        player.volume = 1f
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

    init {
        player.addListener(listener)
    }

    private companion object {
        const val TAG = "RadioPlayback"
        /** How long a station may stay "connecting" before the next fallback kicks in. */
        const val START_TIMEOUT_MS = 20_000L
        /** Between a station's own "adverts start" and "adverts end", should the latter never come. */
        const val MARKED_ADS_LIMIT_MS = 8 * 60_000L
        const val NETWORK_WAIT_MS = 10 * 60_000L
    }
}
