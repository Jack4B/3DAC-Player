package pl.radiodrive.app.audio

import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.update
import pl.radiodrive.app.data.Place
import pl.radiodrive.app.data.RadioHistoryStore
import pl.radiodrive.app.model.AdGuardStatus
import pl.radiodrive.app.model.AudioFormatBadge
import pl.radiodrive.app.model.Audiobook
import pl.radiodrive.app.model.MasteringTelemetrySnapshot
import pl.radiodrive.app.model.OfflineFolder
import pl.radiodrive.app.model.OfflineTrack
import pl.radiodrive.app.model.PlaybackSource
import pl.radiodrive.app.model.RadioHistoryEntry
import pl.radiodrive.app.model.RadioStation
import pl.radiodrive.app.model.RepeatModeOption

data class ServicePlaybackSnapshot(
    val activeSource: PlaybackSource = PlaybackSource.RADIO,
    val currentStation: RadioStation? = null,
    val currentQueueTitle: String = "",
    val currentQueueTracks: List<OfflineTrack> = emptyList(),
    val currentQueueIndex: Int = 0,
    /** What "next" and "previous" lead to in the queue (they depend on the shuffled order); -1 = nothing. */
    val nextQueueIndex: Int = -1,
    val previousQueueIndex: Int = -1,
    /** Shuffled: places of the tracks in the order they play; empty = the order of the queue itself. */
    val queuePlayOrder: List<Int> = emptyList(),
    val currentFolder: OfflineFolder? = null,
    val currentTrack: OfflineTrack? = null,
    val currentAudiobook: Audiobook? = null,
    val currentChapterIndex: Int = 0,
    val playbackSpeed: Float = 1.0f,
    val skipSilence: Boolean = false,
    val loudnessGainDb: Int = 0,
    val audioFormat: AudioFormatBadge = AudioFormatBadge(),
    val liveTitle: String = "",
    val liveSubtitle: String = "",
    val liveArtworkPath: String = "",
    val isPlaying: Boolean = false,
    val isBuffering: Boolean = false,
    val positionMs: Long = 0L,
    val durationMs: Long = 0L,
    val abLoopStartMs: Long? = null,
    val abLoopEndMs: Long? = null,
    val activeDeviceProfileLabel: String = "",
    /** Output device key ("BT:<name>", "USB:<name>", "WIRED", "SPEAKER"), used for per-device AutoEQ. */
    val activeDeviceKey: String = "SPEAKER",
    /** Radio timeshift: how far behind live playback is (-1 when timeshift is off) and how far back it can go. */
    val radioBehindLiveMs: Long = -1L,
    val radioTimeshiftMaxMs: Long = 0L,
    /** Salon mode: usable now (on, headphones calibrated, not Bit-Perfect) and correction applied. */
    val salonAvailable: Boolean = false,
    val salonActive: Boolean = false,
    val activeVehicleSpeedKmh: Float = 0f,
    val roadSubBassBoostDb: Float = 0f,
    val roadVocalBoostDb: Float = 0f,
    val sleepTimerRemainingSec: Int = 0,
    /** The wake-up alarm started what plays now, and nobody has stopped or put it off yet. */
    val alarmRinging: Boolean = false,
    /** After a long jump in a book or an episode, for a while: the place it started from. */
    val jumpBack: Place? = null,
    val errorMessage: String? = null,
    val adGuard: AdGuardStatus = AdGuardStatus()
)

/** Values of [ServicePlaybackSnapshot.sleepTimerRemainingSec] that are not a time. */
object SleepTimer {
    /** The end of the audiobook chapter, episode or song playing now. */
    const val END_OF_ITEM = -1
    /** The end of the episode's current chapter. */
    const val END_OF_EPISODE_CHAPTER = -2
}

interface ServiceCommandReceiver {
    fun playStation(station: RadioStation)
    fun playOfflineFolder(folder: OfflineFolder, startTrackIndex: Int = 0)
    fun playOfflineQueue(queueTitle: String, tracks: List<OfflineTrack>, startTrackIndex: Int = 0, startPositionMs: Long = 0L)
    /** [play] false: a paused queue stays paused. */
    fun jumpToQueueIndex(index: Int, play: Boolean = true)
    /** Inserts tracks right after the current one ([playNext]) or at the end of the offline queue. */
    fun enqueueTracks(tracks: List<OfflineTrack>, playNext: Boolean)
    /** Takes [uri] at [index] out of the queue, unless it plays. */
    fun removeFromQueue(index: Int, uri: String)
    /** Moves [uri] within the order the queue plays in. */
    fun moveInQueue(from: Int, to: Int, uri: String)
    /** Undoes [removeFromQueue]: [track] at [index] again, playing as the [position]th. */
    fun putBackInQueue(track: OfflineTrack, index: Int, position: Int)
    fun playAudiobook(
        audiobook: Audiobook,
        chapterIndex: Int = audiobook.currentChapterIndex,
        positionMs: Long = audiobook.currentPositionMs,
        applyAutoRewind: Boolean = true
    )
    fun setAudiobookPlaybackSpeed(speed: Float)
    fun setAudiobookAudioFx(skipSilence: Boolean, loudnessGainDb: Int)
    fun setRepeatMode(mode: RepeatModeOption)
    fun setSleepTimerMinutes(minutes: Int)
    /** Stops when the current chapter of the episode [trackUri] ends; chapter starts in its own time. */
    fun setSleepAtEpisodeChapterEnd(trackUri: String, chapterStartsMs: List<Long>) {}
    fun seekByDelta(deltaMs: Long)
    /** Radio timeshift: jump back to the live edge. */
    fun radioGoLive() {}
    /** Radio timeshift: saves the song now audible as a file (when it has finished, if still on air). */
    fun radioSaveSong() {}
    /** Marks the current moment of the podcast episode playing now. */
    fun addEpisodeBookmark(note: String) {}
    /** Pauses what plays or is still connecting, otherwise plays. */
    fun togglePlayPause()
    /** Pauses whatever plays, or is about to. */
    fun pausePlayback()
    /** The chapters of [updated] changed: when it is in the player, it goes on from the same moment. */
    fun reloadAudiobookChapters(updated: Audiobook) {}
    /** The wake-up alarm is playing: silences it, or puts it off for the time set in it. */
    fun stopAlarm() {}
    fun snoozeAlarm() {}
    /** Voice/Assistant search ("play X"): plays the best library match, or resumes on no match. */
    fun playFromSearch(query: String)
    /** Resumes the last session (restored state, or the persisted one if nothing is loaded yet). */
    fun resumePlayback()
    /** "Słuchaj dalej": starts the podcasts, or pauses / resumes an episode already in the player. */
    fun toggleListenNext() {}
    /** The same, but an episode that already plays goes on. */
    fun playListenNext() {}
    /** Plays the current / last / default radio station. */
    fun playLastStation()
    /** Resumes the current or most recently played unfinished audiobook. */
    fun resumeLatestAudiobook()
    fun skipNext()
    fun skipPrevious()
    fun seekTo(positionMs: Long)
    /** Back to [place] of the book or episode in the player. */
    fun goToPlace(place: Place) {}
    fun triggerManualAdSkip()
    fun cancelAdSkipAndReturn()
    fun setShuffle(enabled: Boolean)
    fun cycleAbLoop()
    fun clearAbLoop()
    fun refreshGpsRoadNoiseTracker()
    fun stopIfDeleted(deletedTrackUris: Set<String>, deletedAudiobookId: String?)
}

object PlaybackEngineBridge {
    private val _snapshot = MutableStateFlow(ServicePlaybackSnapshot())
    val snapshot: StateFlow<ServicePlaybackSnapshot> = _snapshot.asStateFlow()

    private val _cachedFolders = MutableStateFlow<List<OfflineFolder>>(emptyList())
    val cachedFolders: StateFlow<List<OfflineFolder>> = _cachedFolders.asStateFlow()

    private val _cachedAudiobooks = MutableStateFlow<List<Audiobook>>(emptyList())
    val cachedAudiobooks: StateFlow<List<Audiobook>> = _cachedAudiobooks.asStateFlow()

    private val _radioHistory = MutableStateFlow<List<RadioHistoryEntry>>(emptyList())
    val radioHistory: StateFlow<List<RadioHistoryEntry>> = _radioHistory.asStateFlow()

    private val _liveSpectrum = MutableStateFlow(FloatArray(16))
    val liveSpectrum: StateFlow<FloatArray> = _liveSpectrum.asStateFlow()

    private val _masteringTelemetry = MutableStateFlow(MasteringTelemetrySnapshot())
    val masteringTelemetry: StateFlow<MasteringTelemetrySnapshot> = _masteringTelemetry.asStateFlow()

    /** Whether anybody looks at them now; with the screen off nobody does. */
    val spectrumWatched: Flow<Boolean> = _liveSpectrum.subscriptionCount.map { it > 0 }.distinctUntilChanged()
    val telemetryWatched: Flow<Boolean> = _masteringTelemetry.subscriptionCount.map { it > 0 }.distinctUntilChanged()

    @Volatile
    var commandReceiver: ServiceCommandReceiver? = null

    /** When somebody last touched the phone or its buttons (wall clock); no touch for hours at night is sleep. */
    @Volatile
    var lastTouchAtMs = 0L
        private set

    fun touched(atMs: Long = System.currentTimeMillis()) {
        if (atMs > lastTouchAtMs) lastTouchAtMs = atMs
    }

    private val _userMessages = MutableSharedFlow<String>(extraBufferCapacity = 8)
    /** Short messages from the service for the user (shown as a snackbar by the UI). */
    val userMessages: SharedFlow<String> = _userMessages

    fun postUserMessage(message: String) {
        _userMessages.tryEmit(message)
    }

    fun updateLiveSpectrum(bands: FloatArray) {
        _liveSpectrum.value = bands.copyOf()
    }

    fun clearLiveSpectrum() {
        _liveSpectrum.value = FloatArray(16)
    }

    fun updateMasteringTelemetry(snapshot: MasteringTelemetrySnapshot) {
        _masteringTelemetry.value = snapshot
    }

    fun clearMasteringTelemetry() {
        _masteringTelemetry.value = MasteringTelemetrySnapshot()
    }

    /**
     * Atomic read-modify-write: the snapshot is updated from the main thread, IO coroutines
     * (artwork/bookmark saves) and audio callbacks, so a plain `value = transform(value)`
     * could silently drop concurrent updates.
     */
    fun updateSnapshot(transform: (ServicePlaybackSnapshot) -> ServicePlaybackSnapshot) {
        _snapshot.update(transform)
    }

    fun updateCachedFolders(folders: List<OfflineFolder>) {
        _cachedFolders.value = folders
    }

    fun updateCachedAudiobooks(books: List<Audiobook>) {
        _cachedAudiobooks.value = books
    }

    fun recordRadioHistory(stationName: String, trackTitle: String) {
        val clean = trackTitle.trim()
        if (clean.length < 5 || clean.equals(stationName, ignoreCase = true)) return
        _radioHistory.update { current ->
            if (current.firstOrNull()?.trackTitle.equals(clean, ignoreCase = true)) {
                current
            } else {
                val entry = RadioHistoryEntry(stationName = stationName, trackTitle = clean, timestampMs = System.currentTimeMillis())
                (listOf(entry) + current).take(RadioHistoryStore.MAX_ENTRIES)
            }
        }
    }

    /** Restores persisted history at app start; entries recorded meanwhile stay on top. */
    fun restoreRadioHistory(saved: List<RadioHistoryEntry>) {
        _radioHistory.update { current ->
            (current + saved).distinctBy { it.timestampMs to it.trackTitle }
                .sortedByDescending { it.timestampMs }
                .take(RadioHistoryStore.MAX_ENTRIES)
        }
    }

    fun clearRadioHistory() {
        _radioHistory.value = emptyList()
    }
}
