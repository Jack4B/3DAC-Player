package pl.radiodrive.app.ui

import android.app.Application
import android.content.ComponentName
import android.content.Intent
import android.graphics.Bitmap
import android.os.Build
import androidx.core.content.ContextCompat
import androidx.core.net.toUri
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import androidx.media3.session.MediaController
import androidx.media3.session.SessionToken
import com.google.common.util.concurrent.ListenableFuture
import com.google.common.util.concurrent.MoreExecutors
import java.io.File
import java.text.SimpleDateFormat
import java.time.LocalDate
import java.util.Date
import java.util.Locale
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import pl.radiodrive.app.RadioDriveApp
import pl.radiodrive.app.alarm.AlarmConfig
import pl.radiodrive.app.alarm.AlarmScheduler
import pl.radiodrive.app.alarm.RecordingSchedule
import pl.radiodrive.app.alarm.RecordingScheduler
import pl.radiodrive.app.audio.PlaceNow
import pl.radiodrive.app.audio.PlaybackEngineBridge
import pl.radiodrive.app.audio.RadioMediaService
import pl.radiodrive.app.audio.RadioRecordingState
import pl.radiodrive.app.audio.ServiceCommandReceiver
import pl.radiodrive.app.data.AlbumInfoRepository
import pl.radiodrive.app.data.AlbumRichInfo
import pl.radiodrive.app.data.AsleepPlace
import pl.radiodrive.app.data.AudiobookSeries
import pl.radiodrive.app.data.BookInfoRepository
import pl.radiodrive.app.data.BookRichInfo
import pl.radiodrive.app.data.BookSeries
import pl.radiodrive.app.data.DefaultStations
import pl.radiodrive.app.data.ExtrasSettings
import pl.radiodrive.app.data.GlobalSearch
import pl.radiodrive.app.data.GlobalSearchInput
import pl.radiodrive.app.data.GlobalSearchResults
import pl.radiodrive.app.data.HearingSettings
import pl.radiodrive.app.data.LibraryAudit
import pl.radiodrive.app.data.LibraryAuditReport
import pl.radiodrive.app.data.LibraryDeletePlanner
import pl.radiodrive.app.data.LibraryDeleteScope
import pl.radiodrive.app.data.LibraryDeleteTarget
import pl.radiodrive.app.data.LibraryDeletionManager
import pl.radiodrive.app.data.ListenBrainzClient
import pl.radiodrive.app.data.ListenBrainzState
import pl.radiodrive.app.data.ListeningStats
import pl.radiodrive.app.data.MusicMix
import pl.radiodrive.app.data.OfflineLibraryOrganizer
import pl.radiodrive.app.data.Place
import pl.radiodrive.app.data.PodcastAdvice
import pl.radiodrive.app.data.PodcastCodec
import pl.radiodrive.app.data.PodcastFeed
import pl.radiodrive.app.data.PodcastStore
import pl.radiodrive.app.data.RecentKind
import pl.radiodrive.app.data.RecentPlay
import pl.radiodrive.app.data.SalonSettings
import pl.radiodrive.app.data.SleepWatch
import pl.radiodrive.app.data.TagEditor
import pl.radiodrive.app.data.TrackTags
import pl.radiodrive.app.data.YearStats
import pl.radiodrive.app.model.Audiobook
import pl.radiodrive.app.model.AudiobookBookmark
import pl.radiodrive.app.model.CoverImageCandidate
import pl.radiodrive.app.model.LibrarySyncSummary
import pl.radiodrive.app.model.MasteringTelemetrySnapshot
import pl.radiodrive.app.model.OfflineFolder
import pl.radiodrive.app.model.OfflineGroup
import pl.radiodrive.app.model.OfflineSortOrder
import pl.radiodrive.app.model.OfflineTrack
import pl.radiodrive.app.model.PlaybackSource
import pl.radiodrive.app.model.PlayerUiState
import pl.radiodrive.app.model.RadioHistoryEntry
import pl.radiodrive.app.model.RadioStation
import pl.radiodrive.app.model.RemoteStationResult
import pl.radiodrive.app.model.RepeatModeOption
import pl.radiodrive.app.model.SavedRadioTrack
import pl.radiodrive.app.system.AppUpdateManager
import pl.radiodrive.app.system.AppUpdateUiState
import pl.radiodrive.app.system.BatteryGuardHelper
import pl.radiodrive.app.system.GitHubReleaseInfo
import pl.radiodrive.app.system.ShizukuBridgeManager
import pl.radiodrive.app.system.ShizukuStatusSnapshot
import pl.radiodrive.app.ui.podcast.PodcastController
import pl.radiodrive.app.ui.screens.ListeningStatsDetails
import pl.radiodrive.app.ui.screens.alarmSummary
import pl.radiodrive.app.util.TimeFormatters
import pl.radiodrive.app.util.plural
import pl.radiodrive.app.util.quietly

data class RemoteSearchUiState(
    val isLoading: Boolean = false,
    val results: List<RemoteStationResult> = emptyList(),
    val error: String? = null
)

data class CoverSearchUiState(
    val isLoading: Boolean = false,
    val candidates: List<CoverImageCandidate> = emptyList(),
    val pendingCropBitmap: Bitmap? = null,
    val isLoadingBitmap: Boolean = false,
    val errorMessage: String? = null
)

class RadioDriveViewModel(application: Application) : AndroidViewModel(application) {

    private val app = application as RadioDriveApp
    private val prefs = app.preferencesRepository
    private val indexer = app.libraryIndexer
    private val db = app.libraryDatabase
    private val artworkCache = app.artworkCache
    private val radioBrowser = app.radioBrowserClient
    private val albumInfoRepository = AlbumInfoRepository(application)
    private val bookInfoRepository = BookInfoRepository(application)
    private val shizukuBridge = ShizukuBridgeManager(application)
    private val appUpdateManager = AppUpdateManager(application)
    private val deletionManager = LibraryDeletionManager(application, db, artworkCache)

    val shizukuStatus: StateFlow<ShizukuStatusSnapshot> = shizukuBridge.snapshot
    val appUpdateState: StateFlow<AppUpdateUiState> = appUpdateManager.state
    val liveSpectrum: StateFlow<FloatArray> = PlaybackEngineBridge.liveSpectrum
    val masteringTelemetry: StateFlow<MasteringTelemetrySnapshot> = PlaybackEngineBridge.masteringTelemetry

    // lazy: declared above _audiobooks, which it reads
    val listeningStatsDetails: StateFlow<ListeningStatsDetails> by lazy { combine(
        prefs.listeningStatsFlow,
        prefs.listeningTopsFlow,
        _audiobooks,
        prefs.extrasFlow,
        combine(prefs.podcastsFlow, prefs.recentPlaysFlow) { subs, recent -> subs to recent }
    ) { daily, tops, books, extras, (podcasts, recent) ->
        val today = LocalDate.now()
        val podcastTimes = ListeningStats.podcastTimes(tops)
        val episodesSince = ListeningStats.episodesSince(tops)
        ListeningStatsDetails(
            goalMin = extras.dailyGoalMin,
            goalDaysThisWeek = ListeningStats.goalDaysThisWeek(daily, today, extras.dailyGoalMin),
            weeklySummary = extras.weeklySummary,
            year = today.year,
            months = ListeningStats.monthlySeries(daily, today.year),
            days = ListeningStats.dailySeries(daily, today, 30),
            comparisons = listOf(7, 30).mapNotNull { d -> ListeningStats.comparisonPl(daily, today, d)?.let { d to it } }.toMap(),
            hours = listOf(7, 30).associateWith { ListeningStats.hours(daily, today, it) },
            streakDays = ListeningStats.streakDays(daily, today),
            topArtists = ListeningStats.top(tops, "a"),
            topAlbums = ListeningStats.top(tops, "l"),
            topTracks = ListeningStats.top(tops, "t"),
            topPodcasts = podcastTimes.filter { it.ms >= 60_000L }.take(5),
            podcastWeeks = ListeningStats.podcastWeeks(daily, today),
            episodesFinished = podcastTimes.sumOf { it.finished },
            episodesAbandoned = podcastTimes.sumOf { it.abandoned },
            silenceSavedMs = podcastTimes.sumOf { it.silenceSavedMs },
            podcastHints = PodcastAdvice.hints(podcasts, podcastTimes, extras, recent, episodesSince, today),
            completedBooks = books.count { it.isCompleted },
            booksInProgress = books.count { it.isStarted && !it.isCompleted }
        )
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), ListeningStatsDetails()) }

    val extras: StateFlow<ExtrasSettings> = prefs.extrasFlow
        // until they are read: no battery warning that would vanish a moment later
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), ExtrasSettings(batteryHintHiddenOn = Build.MODEL))

    /** Series of audiobooks: from titles and folders, corrected by hand. */
    val bookSeries: StateFlow<List<BookSeries>> by lazy {
        combine(_audiobooks, prefs.extrasFlow.map { it.bookSeries }.distinctUntilChanged()) { books, choices ->
            AudiobookSeries.all(books, choices)
        }.flowOn(Dispatchers.Default).stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())
    }

    /** Years with anything to show in "Podsumowanie roku", the latest first. */
    val yearSummaries: StateFlow<List<YearStats.Summary>> =
        combine(prefs.yearStatsFlow, prefs.listeningStatsFlow) { years, daily ->
            withContext(Dispatchers.Default) {
                YearStats.years(years, daily).map { YearStats.summary(years, daily, it) }
            }
        }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    /**
     * "Miks" from the whole library, or one that begins with [seed]; the song playing now goes on from
     * where it is.
     */
    fun playMix(seed: OfflineTrack? = null, positionMs: Long? = null) {
        val library = libraryTracks()
        if (library.isEmpty()) {
            showFeedback("Najpierw dodaj folder z muzyką.")
            return
        }
        viewModelScope.launch {
            val tops = prefs.listeningTopsFlow.first()
            val favorites = uiState.value.settings.favoriteTrackUris.toSet()
            val tracks = withContext(Dispatchers.Default) {
                MusicMix.build(library, tops, favorites, seed)
            }
            val playingSeed = seed != null && uiState.value.activeSource == PlaybackSource.OFFLINE && uiState.value.currentTrack?.uriString == seed.uriString
            playOfflineQueue(MusicMix.TITLE, tracks, 0, positionMs ?: if (playingSeed) playbackPositionMs.value else 0L)
            val artists = MusicMix.artistsLabel(tracks)
            showFeedback("Miks: ${plural(tracks.size, "utwór", "utwory", "utworów")}" + if (artists.isBlank()) "" else ", m.in. $artists")
        }
    }

    // ---- Tag editor and library audit (3.0) ----

    data class TagEditState(
        val track: OfflineTrack,
        val tags: TrackTags? = null,
        val busy: Boolean = true,
        val error: String? = null
    )

    private val _tagEdit = MutableStateFlow<TagEditState?>(null)
    val tagEdit: StateFlow<TagEditState?> = _tagEdit.asStateFlow()

    fun openTagEditor(track: OfflineTrack) {
        if (!TagEditor.isSupported(track.fileName)) {
            showFeedback("Tego formatu nie da się edytować.")
            return
        }
        _tagEdit.value = TagEditState(track)
        viewModelScope.launch(Dispatchers.IO) {
            val result = runCatching { TagEditor.read(getApplication(), track.uriString.toUri(), track.fileName) }
            _tagEdit.update { st ->
                if (st?.track != track) st
                else result.fold(
                    { st.copy(tags = it, busy = false) },
                    { st.copy(tags = TrackTags(track.title, track.artist, track.album), busy = false, error = "Nie udało się odczytać tagów: ${it.message}") }
                )
            }
        }
    }

    fun saveTags(tags: TrackTags) {
        val st = _tagEdit.value ?: return
        _tagEdit.value = st.copy(busy = true, error = null)
        viewModelScope.launch(Dispatchers.IO) {
            val result = runCatching { TagEditor.write(getApplication(), st.track.uriString.toUri(), st.track.fileName, tags) }
            result.fold(
                {
                    _tagEdit.value = null
                    showFeedback("Zapisano tagi: ${tags.title.ifBlank { st.track.fileName }}")
                    refreshMusicLibrary()
                },
                { e -> _tagEdit.update { it?.copy(busy = false, error = "Nie udało się zapisać: ${e.message}") } }
            )
        }
    }

    fun closeTagEditor() {
        _tagEdit.value = null
    }

    private val auditOpen = MutableStateFlow(false)
    val libraryAuditOpen: StateFlow<Boolean> = auditOpen.asStateFlow()

    /** The audit while its sheet is open; recomputed when the library changes (e.g. after a tag edit). */
    val libraryAudit: StateFlow<LibraryAuditReport?> by lazy {
        combine(auditOpen, uiState.map { it.offlineFolders }.distinctUntilChanged()) { open, folders ->
            if (open) LibraryAudit.run(OfflineLibraryOrganizer.allTracks(folders)) else null
        }.flowOn(Dispatchers.Default).stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)
    }

    fun runLibraryAudit() {
        auditOpen.value = true
    }

    fun closeLibraryAudit() {
        auditOpen.value = false
    }

    // ---- Salon mode (Tryb Salon) ----

    val salonCalibration = SalonCalibrationController(viewModelScope, application)

    fun updateSalon(transform: (SalonSettings) -> SalonSettings) {
        viewModelScope.launch { prefs.updateExtras { it.copy(salon = transform(it.salon)) } }
    }

    fun openSalonCalibration() {
        val snap = uiState.value
        salonCalibration.open(snap.activeDeviceKey, snap.activeDeviceProfileLabel.ifBlank { snap.activeDeviceKey })
    }

    /** Saves the finished calibration for the headphones it was made with. */
    fun saveSalonCalibration() {
        val st = salonCalibration.state.value ?: return
        val profile = st.profile(System.currentTimeMillis()) ?: return
        salonCalibration.close()
        hearingTest.close()
        updateSalon { it.copy(enabled = true, profiles = it.profiles + (st.deviceKey to profile)) }
        showFeedback("Tryb Salon: zapisano kalibrację dla ${st.deviceLabel}")
    }

    fun deleteSalonProfile(deviceKey: String) {
        updateSalon { it.copy(profiles = it.profiles - deviceKey) }
    }

    // ---- Hearing test & per-ear correction ----

    val hearingTest = HearingTestController(viewModelScope)

    fun updateHearing(transform: (HearingSettings) -> HearingSettings) {
        viewModelScope.launch { prefs.updateExtras { it.copy(hearing = transform(it.hearing)) } }
    }

    fun openHearingTest() {
        val snap = uiState.value
        hearingTest.open(snap.activeDeviceKey, snap.activeDeviceProfileLabel.ifBlank { snap.activeDeviceKey })
    }

    fun saveHearingTest() {
        val st = hearingTest.state.value ?: return
        val profile = st.profile(System.currentTimeMillis()) ?: return
        hearingTest.close()
        updateHearing { it.copy(enabled = true, profiles = it.profiles + (st.deviceKey to profile)) }
        showFeedback("Korekcja słuchu: zapisano test dla ${st.deviceLabel}")
    }

    fun deleteHearingProfile(deviceKey: String) {
        updateHearing { it.copy(profiles = it.profiles - deviceKey) }
    }

    val listeningStatsLabel: StateFlow<String> = prefs.listeningStatsFlow
        .map { ListeningStats.summaryPl(it, LocalDate.now()) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), "")

    private val _hiddenLibraryCount = MutableStateFlow(0)
    val hiddenLibraryCount: StateFlow<Int> = _hiddenLibraryCount.asStateFlow()

    private var controllerFuture: ListenableFuture<MediaController>? = null

    private val _isCarMode = MutableStateFlow(false)
    private val _musicSync = MutableStateFlow(LibrarySyncSummary())
    private val musicSyncMutex = Mutex()
    private val audiobookSyncMutex = Mutex()
    private val _audiobookSync = MutableStateFlow(LibrarySyncSummary())
    private val _isBatteryUnrestricted = MutableStateFlow(
        BatteryGuardHelper.isIgnoringBatteryOptimizations(application)
    )
    private val _offlineFolders = MutableStateFlow<List<OfflineFolder>>(emptyList())
    private val _audiobooks = MutableStateFlow<List<Audiobook>>(emptyList())
    private val _audiobookRootUris = MutableStateFlow<Set<String>>(emptySet())

    private val _remoteSearch = MutableStateFlow(RemoteSearchUiState())
    val remoteSearch: StateFlow<RemoteSearchUiState> = _remoteSearch.asStateFlow()

    private val _userFeedback = MutableStateFlow<String?>(null)
    val userFeedback: StateFlow<String?> = _userFeedback.asStateFlow()

    /** Parts of this model, by subject. */
    val settings = SettingsController(app, prefs, viewModelScope, _userFeedback)
    val lyrics = LyricsController(application, viewModelScope, _userFeedback, { uiState.value }, prefs.extrasFlow) { uri, byMs ->
        viewModelScope.launch {
            prefs.updateExtras { it.withLyricOffset(uri, if (byMs == 0) 0 else (it.lyricOffsets[uri] ?: 0) + byMs) }
        }
    }
    val covers = CoverController(app, viewModelScope, _userFeedback, ::reloadAudiobooksFromDb, ::reloadMusicFoldersFromDb, ::refreshMusicLibrary)
    val playlists = PlaylistController(app, prefs, viewModelScope, _userFeedback, _offlineFolders) { title, tracks, start -> playOfflineQueue(title, tracks, start) }
    val youTubeImport = YouTubeImportController(app, prefs, viewModelScope, _userFeedback, ::libraryTracks)
    val backup = BackupController(app, prefs, viewModelScope, _userFeedback, extras, { _audiobookRootUris.value }, ::reloadAudiobooksFromDb)

    private var albumInfoJob: Job? = null
    private var bookInfoJob: Job? = null
    private var remoteSearchJob: Job? = null

    private val _albumDetailInfo = MutableStateFlow<Pair<Boolean, AlbumRichInfo?>>(false to null)
    val albumDetailInfo: StateFlow<Pair<Boolean, AlbumRichInfo?>> = _albumDetailInfo.asStateFlow()

    private val _bookDetailInfo = MutableStateFlow<Pair<Boolean, BookRichInfo?>>(false to null)
    val bookDetailInfo: StateFlow<Pair<Boolean, BookRichInfo?>> = _bookDetailInfo.asStateFlow()

    private val _cacheSizeBytes = MutableStateFlow(0L)
    val cacheSizeBytes: StateFlow<Long> = _cacheSizeBytes.asStateFlow()

    fun consumeUserFeedback() {
        _userFeedback.value = null
    }

    fun showFeedback(message: String) {
        _userFeedback.value = message
    }

    // ==================== ALBUM DETAIL & RICH METADATA ====================

    fun loadAlbumRichInfo(group: OfflineGroup) {
        val immediateLocal = albumInfoRepository.buildLocalInfo(group)
        _albumDetailInfo.value = true to immediateLocal
        albumInfoJob?.cancel()
        albumInfoJob = viewModelScope.launch {
            val enriched = albumInfoRepository.fetchEnrichedInfo(group)
            _albumDetailInfo.value = false to enriched
        }
    }

    fun loadBookRichInfo(book: Audiobook) {
        val immediateLocal = bookInfoRepository.buildLocalInfo(book)
        _bookDetailInfo.value = true to immediateLocal
        bookInfoJob?.cancel()
        bookInfoJob = viewModelScope.launch {
            val enriched = bookInfoRepository.fetchEnrichedInfo(book)
            _bookDetailInfo.value = false to enriched
        }
    }

    // ---------- "Ostatnio odtwarzane" (Start) ----------

    val recentPlays: StateFlow<List<RecentPlay>> = prefs.recentPlaysFlow
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    /** Plays a history entry again where it was left. */
    fun resumeRecent(entry: RecentPlay) {
        when (entry.kind) {
            RecentKind.RADIO -> {
                val station = uiState.value.stations.firstOrNull { it.id == entry.stationId }
                if (station != null) playStation(station) else showFeedback("Tej stacji nie ma już na liście.")
            }
            RecentKind.AUDIOBOOK -> {
                val book = _audiobooks.value.firstOrNull { it.id == entry.audiobookId }
                if (book != null) {
                    // the book's own bookmark is newer when it was played elsewhere since
                    val useBook = book.lastPlayedAtMs > entry.playedAtMs
                    playAudiobook(
                        book,
                        if (useBook) book.currentChapterIndex else entry.chapterIndex.coerceIn(0, book.chapters.lastIndex.coerceAtLeast(0)),
                        if (useBook) book.currentPositionMs else entry.positionMs
                    )
                } else showFeedback("Tego audiobooka nie ma już w bibliotece.")
            }
            RecentKind.MUSIC -> resumeRecentMusic(entry)
            RecentKind.PODCAST -> podcastCenter.play.resumeRecentPodcast(entry)
        }
    }

    private fun resumeRecentMusic(entry: RecentPlay) {
        val library = libraryTracks()
        val track = library.firstOrNull { it.uriString == entry.trackUri }
        if (track == null) {
            showFeedback("Tego utworu nie ma już w bibliotece.")
            return
        }
        // a mix is not kept: a new one, from the song it stopped at
        if (entry.queueTitle == MusicMix.TITLE && playlists.playlists.value.none { it.name == entry.queueTitle }) {
            playMix(track, entry.positionMs)
            return
        }
        // The same queue as before: a playlist of that name, else the track's album, else the track alone.
        val playlist = (playlists.playlists.value + playlists.smartPlaylists.value).firstOrNull { it.name == entry.queueTitle }
        val queue = playlist?.let { playlists.resolvePlaylist(it) }?.takeIf { q -> q.any { it.uriString == track.uriString } }
            ?: track.album.takeIf { it.isNotBlank() }?.let { album ->
                OfflineLibraryOrganizer.groupByAlbums(library, OfflineSortOrder.NAME_ASC)
                    .firstOrNull { g -> g.title.equals(album.trim(), ignoreCase = true) && g.tracks.any { it.uriString == track.uriString } }
                    ?.tracks
            }
            ?: listOf(track)
        val index = queue.indexOfFirst { it.uriString == track.uriString }.coerceAtLeast(0)
        playOfflineQueue(entry.queueTitle.ifBlank { track.album.ifBlank { track.title } }, queue, index, entry.positionMs)
    }

    fun removeRecent(id: String) {
        viewModelScope.launch { prefs.removeRecentPlay(id) }
    }

    fun clearRecent() {
        viewModelScope.launch { prefs.clearRecentPlays() }
    }

    fun findCurrentAlbumGroup(): OfflineGroup? {
        val st = uiState.value
        val track = st.currentTrack ?: return null
        val allTracks = OfflineLibraryOrganizer.allTracks(st.offlineFolders)
        if (track.album.isNotBlank()) {
            val albumGroup = OfflineLibraryOrganizer.groupByAlbums(allTracks, OfflineSortOrder.NAME_ASC)
                .firstOrNull { it.title.equals(track.album.trim(), ignoreCase = true) }
            if (albumGroup != null) return albumGroup
        }
        val artistGroup = OfflineLibraryOrganizer.groupByArtists(allTracks, OfflineSortOrder.NAME_ASC)
            .firstOrNull { it.title.equals(track.artist.trim(), ignoreCase = true) }
        if (artistGroup != null) return artistGroup
        if (st.currentQueueTracks.isNotEmpty()) {
            return OfflineGroup(
                id = "queue:${st.currentQueueTitle}",
                title = st.currentQueueTitle.ifBlank { track.album.ifBlank { track.folderName } },
                subtitle = "${plural(st.currentQueueTracks.size, "utwór", "utwory", "utworów")}",
                tracks = st.currentQueueTracks,
                artworkPath = track.artworkPath
            )
        }
        return null
    }

    private val resolvedStationsFlow = combine(
        prefs.settingsFlow,
        prefs.customStationsFlow
    ) { settings, custom ->
        DefaultStations.resolveStations(settings.patron357Url, custom, settings.hiddenDefaultStationIds)
    }

    private data class LibraryBundle(
        val folders: List<OfflineFolder>,
        val audiobooks: List<Audiobook>,
        val audiobookUris: Set<String>,
        val musicSync: LibrarySyncSummary,
        val audiobookSync: LibrarySyncSummary
    )

    private val libraryBundleFlow = combine(
        _offlineFolders,
        _audiobooks,
        _audiobookRootUris,
        _musicSync,
        _audiobookSync
    ) { folders, books, bookUris, mSync, aSync ->
        LibraryBundle(folders, books, bookUris, mSync, aSync)
    }

    private data class UiMetaBundle(
        val isCarMode: Boolean,
        val isBatteryUnrestricted: Boolean,
        val radioHistory: List<RadioHistoryEntry>,
        val savedRadioTracks: List<SavedRadioTrack>
    )

    /** Live position, published separately so position ticks don't rebuild [uiState]. */
    val playbackPositionMs: StateFlow<Long> = PlaybackEngineBridge.snapshot
        .map { it.positionMs }
        .distinctUntilChanged()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), 0L)

    val uiState: StateFlow<PlayerUiState> = combine(
        resolvedStationsFlow,
        libraryBundleFlow,
        PlaybackEngineBridge.snapshot.map { it.copy(positionMs = 0L) }.distinctUntilChanged(),
        prefs.settingsFlow,
        combine(
            _isCarMode,
            _isBatteryUnrestricted,
            PlaybackEngineBridge.radioHistory,
            prefs.savedRadioTracksFlow
        ) { car, batt, hist, saved ->
            UiMetaBundle(car, batt, hist, saved)
        }
    ) { stations, lib, snap, settings, meta ->
        val defaultStation = snap.currentStation
            ?: stations.firstOrNull { it.id == settings.defaultStationId }
            ?: stations.firstOrNull()

        val activeBook = snap.currentAudiobook?.let { current ->
            lib.audiobooks.firstOrNull { it.id == current.id } ?: current
        }

        PlayerUiState(
            stations = stations,
            offlineFolders = lib.folders,
            audiobooks = lib.audiobooks,
            audiobookFolderUris = lib.audiobookUris,
            radioHistory = meta.radioHistory,
            savedRadioTracks = meta.savedRadioTracks,
            activeSource = snap.activeSource,
            currentStation = defaultStation,
            currentQueueTitle = snap.currentQueueTitle,
            currentQueueTracks = snap.currentQueueTracks,
            currentQueueIndex = snap.currentQueueIndex,
            nextQueueIndex = snap.nextQueueIndex,
            previousQueueIndex = snap.previousQueueIndex,
            queuePlayOrder = snap.queuePlayOrder,
            currentFolder = snap.currentFolder,
            currentTrack = snap.currentTrack,
            currentAudiobook = activeBook,
            currentChapterIndex = snap.currentChapterIndex,
            playbackSpeed = snap.playbackSpeed,
            skipSilence = snap.skipSilence,
            loudnessGainDb = snap.loudnessGainDb,
            audioFormat = snap.audioFormat,
            liveTitle = snap.liveTitle.ifBlank { defaultStation?.name ?: "Radio 357" },
            liveSubtitle = snap.liveSubtitle.ifBlank { defaultStation?.subtitle ?: "Gotowe do odtwarzania" },
            liveArtworkPath = snap.liveArtworkPath.ifBlank { defaultStation?.faviconUrl ?: "" },
            isPlaying = snap.isPlaying,
            isBuffering = snap.isBuffering,
            musicSync = lib.musicSync,
            audiobookSync = lib.audiobookSync,
            durationMs = snap.durationMs,
            abLoopStartMs = snap.abLoopStartMs,
            abLoopEndMs = snap.abLoopEndMs,
            activeDeviceProfileLabel = snap.activeDeviceProfileLabel,
            activeDeviceKey = snap.activeDeviceKey,
            radioBehindLiveMs = snap.radioBehindLiveMs,
            radioTimeshiftMaxMs = snap.radioTimeshiftMaxMs,
            salonAvailable = snap.salonAvailable,
            salonActive = snap.salonActive,
            activeVehicleSpeedKmh = snap.activeVehicleSpeedKmh,
            roadSubBassBoostDb = snap.roadSubBassBoostDb,
            roadVocalBoostDb = snap.roadVocalBoostDb,
            sleepTimerRemainingSec = snap.sleepTimerRemainingSec,
            jumpBack = snap.jumpBack,
            errorMessage = snap.errorMessage,
            adGuard = snap.adGuard.copy(
                enabled = settings.adSkipEnabled,
                action = settings.adSkipAction
            ),
            settings = settings,
            isCarMode = meta.isCarMode,
            isBatteryUnrestricted = meta.isBatteryUnrestricted
        )
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000),
        initialValue = PlayerUiState(
            stations = DefaultStations.list,
            currentStation = DefaultStations.list.first(),
            liveTitle = DefaultStations.list.first().name,
            liveSubtitle = DefaultStations.list.first().subtitle,
            liveArtworkPath = DefaultStations.list.first().faviconUrl,
            isBatteryUnrestricted = _isBatteryUnrestricted.value
        )
    )

    init {
        viewModelScope.launch { PlaybackEngineBridge.userMessages.collect { showFeedback(it) } }
        connectToService()
        observeMusicFolders()
        observeAudiobookFolders()
        observeBridgeAudiobooks()
        lyrics.observeAutoInlineLyrics()
        // still playing when somebody came back
        viewModelScope.launch {
            prefs.extrasFlow.map { it.asleep }.distinctUntilChanged().collect { if (it?.untilTouched == true) checkAsleep() }
        }
    }

    private fun connectToService() {
        // Reuse a pending/connected controller: each button press while the service was still
        // starting used to build (and leak) a brand-new MediaController.
        val existing = controllerFuture
        if (existing != null && (!existing.isDone || runCatching { existing.get().isConnected }.getOrDefault(false))) {
            return
        }
        existing?.let { MediaController.releaseFuture(it) }
        val token = SessionToken(app, ComponentName(app, RadioMediaService::class.java))
        controllerFuture = MediaController.Builder(app, token).buildAsync()
    }

    private fun observeBridgeAudiobooks() {
        viewModelScope.launch {
            PlaybackEngineBridge.cachedAudiobooks.collect { updated ->
                if (updated.isNotEmpty() && _audiobooks.value.isNotEmpty()) {
                    _audiobooks.value = updated
                }
            }
        }
    }

    private fun observeMusicFolders() {
        viewModelScope.launch {
            prefs.folderUrisFlow.collect { uris ->
                if (uris.isEmpty()) {
                    indexer.pruneRemovedMusicFolders(emptySet())
                    _offlineFolders.value = emptyList()
                    PlaybackEngineBridge.updateCachedFolders(emptyList())
                    _musicSync.value = LibrarySyncSummary(false, "")
                    return@collect
                }
                indexer.pruneRemovedMusicFolders(uris)
                val cached = indexer.loadCachedMusic(uris)
                _offlineFolders.value = cached
                PlaybackEngineBridge.updateCachedFolders(cached)

                val cachedFolderUris = indexer.getCachedMusicFolderUris()
                val unindexedUris = uris - cachedFolderUris
                if (unindexedUris.isNotEmpty()) {
                    runMusicIncrementalSync(uris)
                } else {
                    val totalTracks = cached.sumOf { it.tracks.size }
                    _musicSync.value = LibrarySyncSummary(false, "Z pamięci: ${plural(totalTracks, "utwór", "utwory", "utworów")}")
                }
            }
        }
    }

    private fun observeAudiobookFolders() {
        viewModelScope.launch {
            prefs.audiobookFolderUrisFlow.collect { uris ->
                _audiobookRootUris.value = uris
                if (uris.isEmpty()) {
                    indexer.pruneRemovedAudiobookRoots(emptySet())
                    _audiobooks.value = emptyList()
                    PlaybackEngineBridge.updateCachedAudiobooks(emptyList())
                    _audiobookSync.value = LibrarySyncSummary(false, "")
                    return@collect
                }
                indexer.pruneRemovedAudiobookRoots(uris)
                val cached = indexer.loadCachedAudiobooks(uris)
                _audiobooks.value = cached
                PlaybackEngineBridge.updateCachedAudiobooks(cached)

                val cachedRootUris = indexer.getCachedAudiobookRootUris()
                val unindexedRoots = uris - cachedRootUris
                if (unindexedRoots.isNotEmpty()) {
                    runAudiobookIncrementalSync(uris)
                } else {
                    _audiobookSync.value = LibrarySyncSummary(false, "Z pamięci: ${plural(cached.size, "książka", "książki", "książek")}")
                }
            }
        }
    }

    fun refreshMusicLibrary() {
        viewModelScope.launch { runMusicIncrementalSync(prefs.folderUrisFlow.first()) }
    }

    fun refreshAudiobooksLibrary() {
        viewModelScope.launch { runAudiobookIncrementalSync(prefs.audiobookFolderUrisFlow.first()) }
    }

    private suspend fun runMusicIncrementalSync(uris: Set<String>) = musicSyncMutex.withLock {
        if (uris.isEmpty()) {
            _musicSync.value = LibrarySyncSummary(false, "")
            return@withLock
        }
        _musicSync.value = LibrarySyncSummary(true, "Sprawdzam zmiany w folderach...")
        val fetchOnline = prefs.settingsFlow.first().fetchCoversOnline
        val outcome = indexer.syncMusicIncremental(uris, fetchOnlineCovers = fetchOnline)
        _offlineFolders.value = outcome.folders
        PlaybackEngineBridge.updateCachedFolders(outcome.folders)
        val msg = when {
            outcome.addedOrUpdated == 0 && outcome.removed == 0 ->
                "Bez zmian: ${plural(outcome.unchanged, "utwór", "utwory", "utworów")}"
            else ->
                "Zaktualizowano: +${outcome.addedOrUpdated} / -${outcome.removed} · bez zmian: ${outcome.unchanged}"
        }
        _musicSync.value = LibrarySyncSummary(false, msg)
    }

    private suspend fun runAudiobookIncrementalSync(uris: Set<String>) = audiobookSyncMutex.withLock {
        if (uris.isEmpty()) {
            _audiobookSync.value = LibrarySyncSummary(false, "")
            return@withLock
        }
        _audiobookSync.value = LibrarySyncSummary(true, "Szukam nowych książek…")
        val fetchOnline = prefs.settingsFlow.first().fetchCoversOnline
        val outcome = indexer.syncAudiobooksIncremental(uris, fetchOnlineCovers = fetchOnline)
        _audiobooks.value = outcome.audiobooks
        PlaybackEngineBridge.updateCachedAudiobooks(outcome.audiobooks)
        val msg = if (outcome.addedOrUpdatedBooks == 0 && outcome.removedBooks == 0) {
            "Bez zmian: ${plural(outcome.audiobooks.size, "książka", "książki", "książek")}"
        } else {
            "Zmiany: +${outcome.addedOrUpdatedBooks} / -${outcome.removedBooks}"
        }
        _audiobookSync.value = LibrarySyncSummary(false, msg)
    }

    // ==================== MUSIC ALBUM COVER PICKER & RESET ====================

    private suspend fun reloadMusicFoldersFromDb() {
        val uris = prefs.folderUrisFlow.first()
        val updated = indexer.loadCachedMusic(uris)
        _offlineFolders.value = updated
        PlaybackEngineBridge.updateCachedFolders(updated)
    }

    // ==================== VOICE-STYLE AUDIOBOOK ACTIONS ====================

    fun setAudiobookCompleted(bookId: String, completed: Boolean) {
        viewModelScope.launch(Dispatchers.IO) {
            db.setAudiobookCompleted(bookId, completed)
            reloadAudiobooksFromDb()
            _userFeedback.value = if (completed) "Oznaczono książkę jako przeczytaną." else "Przywrócono książkę do odsłuchu."
        }
    }

    val bookSplitter = BookSplitter(app, { _audiobookRootUris.value }, ::reloadAudiobooksFromDb) { _userFeedback.value = it }

    fun resetAudiobookProgress(bookId: String) {
        viewModelScope.launch(Dispatchers.IO) {
            db.resetAudiobookProgress(bookId)
            reloadAudiobooksFromDb()
            _userFeedback.value = "Wyzerowano postęp odtwarzania."
        }
    }

    fun renameAudiobook(bookId: String, newTitle: String, newAuthor: String) {
        if (newTitle.isBlank()) return
        viewModelScope.launch(Dispatchers.IO) {
            db.renameAudiobook(bookId, newTitle, newAuthor)
            reloadAudiobooksFromDb()
            _userFeedback.value = "Zapisano zmienione dane książki."
        }
    }

    fun setAudiobookAudioFx(bookId: String, skipSilence: Boolean, loudnessGainDb: Int) {
        viewModelScope.launch(Dispatchers.IO) {
            db.updateAudiobookAudioFx(bookId, skipSilence, loudnessGainDb)
            reloadAudiobooksFromDb()
        }
        if (PlaybackEngineBridge.snapshot.value.currentAudiobook?.id == bookId) {
            ensureServiceCommand { it.setAudiobookAudioFx(skipSilence, loudnessGainDb) }
        }
    }

    private fun reloadAudiobooksFromDb() {
        val refreshed = db.loadAudiobooks(_audiobookRootUris.value)
        _audiobooks.value = refreshed
        PlaybackEngineBridge.updateCachedAudiobooks(refreshed)
    }

    // ==================== RADIO BROWSER API ====================

    fun searchRemoteStations(query: String, countryCode: String? = "PL", tag: String? = null) {
        remoteSearchJob?.cancel()
        remoteSearchJob = viewModelScope.launch {
            _remoteSearch.value = _remoteSearch.value.copy(isLoading = true, error = null)
            val result = radioBrowser.searchStations(query = query, countryCode = countryCode, tag = tag)
            _remoteSearch.value = result.fold(
                onSuccess = { RemoteSearchUiState(isLoading = false, results = it, error = null) },
                onFailure = {
                    RemoteSearchUiState(
                        isLoading = false,
                        results = emptyList(),
                        error = it.message ?: "Błąd pobierania listy stacji."
                    )
                }
            )
        }
    }

    fun addRemoteStation(remote: RemoteStationResult) {
        val code = remote.name
            .replace(Regex("[^A-Za-z0-9ĄĆĘŁŃÓŚŹŻąćęłńóśźż]"), "")
            .take(4)
            .uppercase()
            .ifBlank { "RAD" }
        viewModelScope.launch {
            prefs.addCustomStation(
                name = remote.name,
                code = code,
                url = remote.streamUrl,
                isAdFree = false,
                faviconUrl = remote.faviconUrl
            )
            _userFeedback.value = "Dodano stację: ${remote.name}"
        }
    }

    // ==================== PLAYBACK & BOOKMARKS ====================

    fun playAudiobook(
        book: Audiobook,
        chapterIndex: Int = book.currentChapterIndex,
        positionMs: Long = book.currentPositionMs,
        applyAutoRewind: Boolean = true
    ) {
        ensureServiceCommand { it.playAudiobook(book, chapterIndex, positionMs, applyAutoRewind) }
    }

    fun setAudiobookPlaybackSpeed(speed: Float) = ensureServiceCommand { it.setAudiobookPlaybackSpeed(speed) }
    fun setSleepTimerMinutes(minutes: Int) = ensureServiceCommand { it.setSleepTimerMinutes(minutes) }
    fun setSleepAtEpisodeChapterEnd(trackUri: String, chapterStartsMs: List<Long>) =
        ensureServiceCommand { it.setSleepAtEpisodeChapterEnd(trackUri, chapterStartsMs) }
    fun playListenNext() = ensureServiceCommand { it.playListenNext() }
    fun seekByDelta(deltaMs: Long) = ensureServiceCommand { it.seekByDelta(deltaMs) }

    fun radioGoLive() = ensureServiceCommand { it.radioGoLive() }

    fun radioSaveSong() = ensureServiceCommand { it.radioSaveSong() }

    fun addBookmarkAtCurrentPosition(note: String = "") {
        val snap = PlaybackEngineBridge.snapshot.value
        if (snap.activeSource == PlaybackSource.OFFLINE && PodcastCodec.isPodcastTrack(snap.currentTrack)) {
            // "Zapisano w Trybie Auta" says nothing about the moment: podcasts keep only the user's own notes
            podcastCenter.addEpisodeBookmark()
            return
        }
        val book = snap.currentAudiobook ?: return
        val chIdx = snap.currentChapterIndex.coerceIn(0, book.chapters.lastIndex.coerceAtLeast(0))
        val chTitle = book.chapters.getOrNull(chIdx)?.title ?: "Rozdział ${chIdx + 1}"
        val posMs = snap.positionMs

        viewModelScope.launch(Dispatchers.IO) {
            db.addAudiobookBookmark(book.id, chIdx, chTitle, posMs, note)
            reloadAudiobooksFromDb()
            _userFeedback.value = "Zapisano znacznik: $chTitle · ${TimeFormatters.formatTimestamp(posMs)}"
        }
    }

    fun updateBookmarkNote(bookmarkId: Long, note: String) {
        viewModelScope.launch(Dispatchers.IO) {
            db.updateAudiobookBookmarkNote(bookmarkId, note)
            reloadAudiobooksFromDb()
        }
    }

    fun deleteAudiobookBookmark(bookmarkId: Long) {
        viewModelScope.launch(Dispatchers.IO) {
            db.deleteAudiobookBookmark(bookmarkId)
            reloadAudiobooksFromDb()
        }
    }

    fun refreshBatteryStatus() {
        _isBatteryUnrestricted.value = BatteryGuardHelper.isIgnoringBatteryOptimizations(app)
    }

    fun playStation(station: RadioStation) = ensureServiceCommand { it.playStation(station) }
    fun playOfflineFolder(folder: OfflineFolder, trackIndex: Int = 0) =
        ensureServiceCommand { it.playOfflineFolder(folder, trackIndex) }
    fun playOfflineQueue(queueTitle: String, tracks: List<OfflineTrack>, startTrackIndex: Int = 0, startPositionMs: Long = 0L) =
        ensureServiceCommand { it.playOfflineQueue(queueTitle, tracks, startTrackIndex, startPositionMs) }

    fun togglePlayPause() = ensureServiceCommand { it.togglePlayPause() }
    fun skipNext() = ensureServiceCommand { it.skipNext() }
    fun skipPrevious() = ensureServiceCommand { it.skipPrevious() }
    fun seekTo(positionMs: Long) = ensureServiceCommand { it.seekTo(positionMs) }
    /** To a place left behind, also of a book or an episode that is not in the player. */
    fun goToPlace(place: Place) {
        val snap = PlaybackEngineBridge.snapshot.value
        val here = when (snap.activeSource) {
            PlaybackSource.AUDIOBOOK -> snap.currentAudiobook?.id == place.id
            PlaybackSource.OFFLINE -> snap.currentTrack?.uriString == place.id
            PlaybackSource.RADIO -> false
        }
        when {
            here -> ensureServiceCommand { it.goToPlace(place) }
            place.isBook -> {
                val book = _audiobooks.value.firstOrNull { it.id == place.id }
                if (book == null) {
                    showFeedback("Tego audiobooka nie ma już w bibliotece.")
                } else {
                    val (chapter, positionMs) = place.inBook(book.chapters)
                    playAudiobook(book, chapter, positionMs, applyAutoRewind = false)
                }
            }
            else -> podcastCenter.play.playEpisodeBookmark(place.toBookmark())
        }
    }

    private val _asleepQuestion = MutableStateFlow<AsleepPlace?>(null)
    /** Where someone fell asleep, to be asked about now. */
    val asleepQuestion: StateFlow<AsleepPlace?> = _asleepQuestion.asStateFlow()

    private var asleepAnswered: AsleepPlace? = null

    /** Somebody is back at the phone: asks about the night, or forgets it when there is nothing to ask. */
    fun checkAsleep() {
        viewModelScope.launch {
            val ex = prefs.extrasFlow.first()
            val found = ex.asleep
            if (found == null || found == asleepAnswered || _asleepQuestion.value != null) return@launch
            val snap = PlaybackEngineBridge.snapshot.value
            val current = when (snap.activeSource) {
                PlaybackSource.AUDIOBOOK -> snap.currentAudiobook?.let { PlaceNow.of(it, snap.currentChapterIndex, snap.positionMs) }
                PlaybackSource.OFFLINE -> snap.currentTrack?.let { PlaceNow.of(it, snap.positionMs, snap.durationMs) }
                PlaybackSource.RADIO -> null
            }
            if (ex.askAfterSleep && SleepWatch.asks(found, System.currentTimeMillis(), current)) _asleepQuestion.value = found
            else prefs.updateExtras { it.copy(asleep = null) }
        }
    }

    fun answerAsleep(goBack: Boolean) {
        val found = _asleepQuestion.value ?: return
        asleepAnswered = found
        _asleepQuestion.value = null
        viewModelScope.launch { prefs.updateExtras { it.copy(asleep = null) } }
        if (goBack) goToPlace(found.place)
    }

    fun triggerManualAdSkip() = ensureServiceCommand { it.triggerManualAdSkip() }
    fun cancelAdSkipAndReturn() = ensureServiceCommand { it.cancelAdSkipAndReturn() }
    fun setCarMode(enabled: Boolean) { _isCarMode.value = enabled }

    fun addFolderUri(uriString: String) { viewModelScope.launch { prefs.addFolderUri(uriString) } }
    fun removeFolderUri(uriString: String) { viewModelScope.launch { prefs.removeFolderUri(uriString) } }
    fun addAudiobookFolderUri(uriString: String) { viewModelScope.launch { prefs.addAudiobookFolderUri(uriString) } }
    fun removeAudiobookFolderUri(uriString: String) { viewModelScope.launch { prefs.removeAudiobookFolderUri(uriString) } }

    fun addCustomStation(name: String, code: String, url: String, isAdFree: Boolean) {
        viewModelScope.launch { prefs.addCustomStation(name, code, url, isAdFree) }
    }

    fun removeCustomStation(stationId: String) {
        viewModelScope.launch { prefs.removeCustomStation(stationId) }
    }

    fun removeStation(station: RadioStation) {
        viewModelScope.launch {
            if (station.isCustom) {
                prefs.removeCustomStation(station.id)
                if (station.id in uiState.value.settings.favoriteStationIds) {
                    prefs.toggleFavoriteStation(station.id)
                }
            } else {
                prefs.hideDefaultStation(station.id)
            }
            _userFeedback.value = "Usunięto stację: ${station.name}"
        }
    }

    fun restoreDefaultStations() {
        viewModelScope.launch {
            prefs.restoreDefaultStations()
            _userFeedback.value = "Przywrócono wszystkie domyślne polskie stacje."
        }
    }

    fun cycleAbLoop() = ensureServiceCommand { it.cycleAbLoop() }

    fun saveCurrentRadioTrackToRadar() {
        val st = uiState.value
        val stationName = st.currentStation?.name ?: "Radio"
        val title = st.liveTitle.trim()
        if (title.length < 4 || title.equals(stationName, ignoreCase = true)) {
            _userFeedback.value = "Stacja nie przesyła teraz tytułu utworu."
            return
        }
        viewModelScope.launch {
            val added = prefs.saveRadioTrack(stationName, title)
            _userFeedback.value = if (added) "Zapamiętano z radia: $title" else "Ten utwór jest już zapisany."
        }
    }

    fun saveRadioHistoryEntryToRadar(entry: RadioHistoryEntry) {
        viewModelScope.launch {
            val added = prefs.saveRadioTrack(entry.stationName, entry.trackTitle)
            _userFeedback.value = if (added) "Zapisano: ${entry.trackTitle}" else "Ten utwór jest już zapisany."
        }
    }

    fun removeSavedRadioTrack(trackId: String) {
        viewModelScope.launch { prefs.removeSavedRadioTrack(trackId) }
    }

    fun playFavoriteTracks() {
        val st = uiState.value
        val favUris = st.settings.favoriteTrackUris
        val tracks = OfflineLibraryOrganizer.allTracks(st.offlineFolders).filter { it.uriString in favUris }
        if (tracks.isEmpty()) {
            _userFeedback.value = "Brak ulubionych utworów. Kliknij serce przy ulubionych piosenkach."
        } else {
            playOfflineQueue("Ulubione utwory", tracks, 0)
        }
    }

    fun cycleRepeatMode() {
        val current = uiState.value.settings.repeatMode
        val next = when (current) {
            RepeatModeOption.OFF -> RepeatModeOption.ALL
            RepeatModeOption.ALL -> RepeatModeOption.ONE
            RepeatModeOption.ONE -> RepeatModeOption.OFF
        }
        viewModelScope.launch {
            prefs.setRepeatMode(next)
            ensureServiceCommand { it.setRepeatMode(next) }
            _userFeedback.value = "Powtarzanie: ${next.labelPl}"
        }
    }

    fun jumpToQueueIndex(index: Int, play: Boolean = true) = ensureServiceCommand { it.jumpToQueueIndex(index, play) }

    fun playTracksNext(tracks: List<OfflineTrack>) {
        if (tracks.isEmpty()) return
        ensureServiceCommand { it.enqueueTracks(tracks, playNext = true) }
        _userFeedback.value = if (tracks.size == 1) "Zagra jako następny: ${tracks.first().title}" else "Zagra jako następne: ${tracks.size} utw."
    }

    fun addTracksToQueue(tracks: List<OfflineTrack>) {
        if (tracks.isEmpty()) return
        ensureServiceCommand { it.enqueueTracks(tracks, playNext = false) }
        _userFeedback.value = if (tracks.size == 1) "Dodano do kolejki: ${tracks.first().title}" else "Dodano do kolejki: ${tracks.size} utw."
    }

    fun removeFromQueue(index: Int, uri: String) = ensureServiceCommand { it.removeFromQueue(index, uri) }
    fun moveInQueue(from: Int, to: Int, uri: String) = ensureServiceCommand { it.moveInQueue(from, to, uri) }
    fun putBackInQueue(track: OfflineTrack, index: Int, position: Int) = ensureServiceCommand { it.putBackInQueue(track, index, position) }

    fun clearRadioHistory() { PlaybackEngineBridge.clearRadioHistory() }
    fun toggleFavoriteStation(stationId: String) { viewModelScope.launch { prefs.toggleFavoriteStation(stationId) } }
    fun toggleFavoriteTrack(trackUri: String) { viewModelScope.launch { prefs.toggleFavoriteTrack(trackUri) } }

    fun refreshCacheSize() {
        viewModelScope.launch(Dispatchers.IO) {
            _cacheSizeBytes.value = computeMetadataCacheSizeBytes()
            _hiddenLibraryCount.value = db.getHiddenCount()
        }
    }

    fun deleteLibraryTarget(target: LibraryDeleteTarget, scope: LibraryDeleteScope) {
        viewModelScope.launch {
            // Stop playback first if deleting the currently playing file so Android doesn't hold an open file descriptor
            val plan = LibraryDeletePlanner.buildPlan(target)
            PlaybackEngineBridge.commandReceiver?.stopIfDeleted(
                deletedTrackUris = plan.fileUris.toSet(),
                deletedAudiobookId = plan.audiobookId
            )

            val result = deletionManager.deleteTarget(target, scope)
            // Reload updated library immediately from SQLite
            val musicUris = prefs.folderUrisFlow.first()
            val updatedFolders = indexer.loadCachedMusic(musicUris)
            _offlineFolders.value = updatedFolders
            PlaybackEngineBridge.updateCachedFolders(updatedFolders)

            val bookUris = prefs.audiobookFolderUrisFlow.first()
            val updatedBooks = indexer.loadCachedAudiobooks(bookUris)
            _audiobooks.value = updatedBooks
            PlaybackEngineBridge.updateCachedAudiobooks(updatedBooks)

            _hiddenLibraryCount.value = withContext(Dispatchers.IO) { db.getHiddenCount() }
            _userFeedback.value = result.toUserFeedbackPl()
        }
    }

    fun restoreHiddenLibraryItems() {
        viewModelScope.launch {
            val restored = withContext(Dispatchers.IO) { db.clearAllHiddenItems() }
            _hiddenLibraryCount.value = 0
            if (restored > 0) {
                refreshMusicLibrary()
                refreshAudiobooksLibrary()
                _userFeedback.value = "Przywrócono ukryte pozycje ($restored) — skanuję bibliotekę..."
            } else {
                _userFeedback.value = "Brak ukrytych pozycji w bibliotece."
            }
        }
    }

    private fun computeMetadataCacheSizeBytes(): Long {
        val dirs = listOf(
            File(app.cacheDir, "lyrics_cache"),
            File(app.cacheDir, "album_info_cache"),
            File(app.cacheDir, "book_info_cache"),
            File(app.filesDir, "artwork_cache")
        )
        return dirs.sumOf { dir ->
            dir.walkTopDown().filter { it.isFile }.sumOf { it.length() }
        }
    }

    fun clearOnlineMetadataCaches() {
        viewModelScope.launch(Dispatchers.IO) {
            quietly { File(app.cacheDir, "lyrics_cache").deleteRecursively() }
            quietly { File(app.cacheDir, "album_info_cache").deleteRecursively() }
            quietly { File(app.cacheDir, "book_info_cache").deleteRecursively() }
            artworkCache.clearNegativeLookupCache()
            _cacheSizeBytes.value = computeMetadataCacheSizeBytes()
            _userFeedback.value = "Wyczyszczono pamięć podręczną tekstów i opisów."
        }
    }

    fun playOfflineTrackFromRadioMatch(track: OfflineTrack) {
        val folders = _offlineFolders.value
        val all = OfflineLibraryOrganizer.allTracks(folders)
        val sameAlbum = if (track.album.isNotBlank()) {
            all.filter { it.album.equals(track.album, ignoreCase = true) }
        } else emptyList()
        val queue = if (sameAlbum.size >= 2) sameAlbum else listOf(track)
        val idx = queue.indexOfFirst { it.uriString == track.uriString }.coerceAtLeast(0)
        val queueTitle = track.album.ifBlank { track.title }
        playOfflineQueue(queueTitle, queue, idx)
        _userFeedback.value = "Gra z telefonu: ${track.title}"
    }

    fun refreshShizukuStatus() {
        shizukuBridge.refreshStatus()
    }

    fun requestShizukuPermission() {
        val requested = shizukuBridge.requestPermission()
        if (!requested) {
            _userFeedback.value = shizukuBridge.snapshot.value.state.labelPl
        }
    }

    fun applyOemGuardWithShizuku() {
        viewModelScope.launch {
            val summary = shizukuBridge.applyOemGuardViaShizuku()
            refreshBatteryStatus()
            _userFeedback.value = summary
        }
    }

    fun inspectAudioOutputWithShizuku() {
        viewModelScope.launch {
            val route = shizukuBridge.inspectAudioRoute()
            _userFeedback.value = "Wyjście audio: ${route.toCompactBadge()}"
        }
    }

    fun setShuffleOffline(shuffle: Boolean) {
        viewModelScope.launch {
            prefs.setShuffleOffline(shuffle)
            ensureServiceCommand { it.setShuffle(shuffle) }
        }
    }

    fun setRoadNoiseDspEnabled(enabled: Boolean) {
        viewModelScope.launch { prefs.setRoadNoiseDspEnabled(enabled) }
    }

    fun refreshGpsRoadNoiseTracker() {
        PlaybackEngineBridge.commandReceiver?.refreshGpsRoadNoiseTracker()
    }

    fun checkForAppUpdates() {
        viewModelScope.launch {
            val res = appUpdateManager.checkForUpdates()
            when (res) {
                is AppUpdateUiState.UpToDate -> _userFeedback.value = "Masz najnowszą wersję 3DAC Player (${res.currentVersion})."
                is AppUpdateUiState.UpdateAvailable -> _userFeedback.value = "Dostępna nowa wersja ${res.release.tagName}!"
                is AppUpdateUiState.ReadyToInstall -> _userFeedback.value = "Aktualizacja ${res.release.tagName} jest gotowa do instalacji."
                is AppUpdateUiState.Error -> _userFeedback.value = res.message
                else -> {}
            }
        }
    }

    fun downloadAppUpdate(release: GitHubReleaseInfo) {
        viewModelScope.launch {
            val res = appUpdateManager.downloadUpdate(release)
            when (res) {
                is AppUpdateUiState.ReadyToInstall -> {
                    val msg = appUpdateManager.launchApkInstaller(res.apkFile)
                    _userFeedback.value = msg
                }
                is AppUpdateUiState.Error -> _userFeedback.value = res.message
                else -> {}
            }
        }
    }

    fun installDownloadedUpdate(apkFile: File) {
        val msg = appUpdateManager.launchApkInstaller(apkFile)
        _userFeedback.value = msg
    }

    fun openGitHubReleasesPage() {
        appUpdateManager.openReleasesPageInBrowser()
    }

    /** Handles MEDIA_PLAY_FROM_SEARCH ("Ok Google, zagraj X w 3DAC Player") on the phone. */
    // ==================== USER PLAYLISTS ====================

    val listenBrainz: StateFlow<ListenBrainzState> = prefs.listenBrainzFlow
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), ListenBrainzState())

    fun connectListenBrainz(token: String) {
        val clean = token.trim()
        if (clean.isEmpty()) return
        viewModelScope.launch {
            val result = withContext(Dispatchers.IO) {
                runCatching { ListenBrainzClient(clean).validate() }
            }
            _userFeedback.value = when {
                result.isFailure -> "ListenBrainz: brak połączenia z serwerem, spróbuj później."
                result.getOrNull() == null -> "ListenBrainz: nieprawidłowy token."
                else -> {
                    prefs.setListenBrainzAccount(clean, result.getOrNull().orEmpty())
                    app.listenBrainz.flush()
                    "ListenBrainz: połączono jako ${result.getOrNull()}."
                }
            }
        }
    }

    fun disconnectListenBrainz() {
        viewModelScope.launch { prefs.setListenBrainzAccount("", "") }
    }

    fun setListenBrainzEnabled(enabled: Boolean) {
        viewModelScope.launch { prefs.setListenBrainzEnabled(enabled) }
    }

    fun flushListenBrainz() = app.listenBrainz.flush()

    // ==================== RADIO RECORDING ====================

    val radioRecording: StateFlow<RadioRecordingState> = app.radioRecorder.state

    fun toggleRadioRecording() {
        val station = uiState.value.currentStation ?: PlaybackEngineBridge.snapshot.value.currentStation
        if (station == null && !radioRecording.value.active) {
            _userFeedback.value = "Najpierw włącz stację radiową."
            return
        }
        app.radioRecorder.toggle(station)
        if (radioRecording.value.active) _userFeedback.value = "Nagrywam ${station?.name.orEmpty()} do folderu Muzyka/3DAC Player."
    }

    init {
        viewModelScope.launch {
            app.radioRecorder.state.collect { st ->
                st.message?.let {
                    _userFeedback.value = it
                    app.radioRecorder.clearMessage()
                }
            }
        }
    }

    // ==================== PODCASTS ====================

    /** Subscriptions, the inbox, the queue, YouTube channels and playing episodes. */
    val podcastCenter: PodcastController = PodcastController(
        app = app,
        prefs = prefs,
        scope = viewModelScope,
        extras = extras,
        showFeedback = ::showFeedback,
        playQueue = { title, tracks, start, positionMs -> playOfflineQueue(title, tracks, start, positionMs) },
        command = ::ensureServiceCommand
    )

    // ---------- progress sync ----------

    val alarm: StateFlow<AlarmConfig> = prefs.alarmFlow
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), AlarmConfig())

    fun saveRecordingSchedule(schedule: RecordingSchedule) {
        viewModelScope.launch {
            prefs.updateExtras { ex ->
                val exists = ex.recordings.any { it.id == schedule.id }
                ex.copy(recordings = if (exists) ex.recordings.map { if (it.id == schedule.id) schedule else it } else ex.recordings + schedule)
            }
            val next = RecordingScheduler.apply(getApplication(), prefs.extrasFlow.first().recordings)
            if (next != null && schedule.enabled) {
                val label = SimpleDateFormat("EEEE d MMM, HH:mm", Locale.forLanguageTag("pl-PL")).format(Date(next))
                showFeedback("Najbliższe nagranie: $label")
            }
        }
    }

    fun deleteRecordingSchedule(id: String) {
        viewModelScope.launch {
            prefs.updateExtras { ex -> ex.copy(recordings = ex.recordings.filterNot { it.id == id }) }
            RecordingScheduler.apply(getApplication(), prefs.extrasFlow.first().recordings)
        }
    }

    fun saveAlarm(config: AlarmConfig) {
        viewModelScope.launch {
            prefs.setAlarm(config)
            AlarmScheduler.apply(app, config)
            _userFeedback.value = if (config.enabled) {
                "Budzik: " + alarmSummary(config)
            } else {
                "Budzik wyłączony."
            }
        }
    }

    val alarmRinging: StateFlow<Boolean> = PlaybackEngineBridge.snapshot.map { it.alarmRinging }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), false)

    // Only while it plays, so the service is there.
    fun snoozeAlarm() { PlaybackEngineBridge.commandReceiver?.snoozeAlarm() }

    fun stopAlarm() { PlaybackEngineBridge.commandReceiver?.stopAlarm() }

    /** Plays the alarm source right away (with fade-in) so the user can check volume and station. */
    fun testAlarm(config: AlarmConfig) {
        quietly {
            ContextCompat.startForegroundService(
                app,
                Intent(app, RadioMediaService::class.java)
                    .setAction(AlarmScheduler.ACTION_ALARM_PLAY)
                    .putExtra(AlarmScheduler.EXTRA_CONFIG, config.encode())
            )
        }
    }

    // ---------- global search ----------

    private val _globalQuery = MutableStateFlow("")
    val globalQuery: StateFlow<String> = _globalQuery.asStateFlow()
    private val _searchPodcastFeeds = MutableStateFlow<List<PodcastFeed>>(emptyList())

    fun setGlobalQuery(query: String) {
        _globalQuery.value = query.take(120)
    }

    /** Loads cached podcast episodes from disk, so the search can match episode titles. */
    fun prepareGlobalSearch() {
        viewModelScope.launch {
            val subs = podcastCenter.podcasts.value.ifEmpty { prefs.podcastsFlow.first() }
            _searchPodcastFeeds.value = withContext(Dispatchers.IO) {
                subs.map { sub ->
                    PodcastStore.loadFeed(app, sub.feedUrl)
                        ?.let { it.copy(subscription = sub) }
                        ?: PodcastFeed(sub, emptyList())
                }
            }
        }
    }

    @OptIn(kotlinx.coroutines.FlowPreview::class)
    val globalResults: StateFlow<GlobalSearchResults> = combine(
        _globalQuery.debounce(180),
        uiState.map { Triple(it.stations, it.audiobooks, it.offlineFolders) }.distinctUntilChanged(),
        combine(playlists.playlists, playlists.smartPlaylists) { u, sm -> sm + u },
        _searchPodcastFeeds
    ) { query, (stations, books, folders), allPlaylists, feeds ->
        withContext(Dispatchers.Default) {
            GlobalSearch.search(
                query,
                GlobalSearchInput(
                    stations = stations,
                    tracks = OfflineLibraryOrganizer.allTracks(folders),
                    audiobooks = books,
                    playlists = allPlaylists,
                    podcasts = feeds
                )
            )
        }
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), GlobalSearchResults())

    fun playBookmark(book: Audiobook, bookmark: AudiobookBookmark) =
        playAudiobook(book, bookmark.chapterIndex, bookmark.positionMs, applyAutoRewind = false)

    private fun libraryTracks(): List<OfflineTrack> = OfflineLibraryOrganizer.allTracks(_offlineFolders.value)
    fun libraryTracksSnapshot(): List<OfflineTrack> = libraryTracks()

    // ------------------------------------------------------------------ YouTube playlist import
    // Only titles are read (Takeout CSV, pasted list, oEmbed, public playlist feed) and matched to the
    // user's own files. Nothing is downloaded from YouTube.

    fun resumePlayback() = ensureServiceCommand { it.resumePlayback() }
    fun playLastStation() = ensureServiceCommand { it.playLastStation() }
    fun resumeLatestAudiobook() = ensureServiceCommand { it.resumeLatestAudiobook() }

    fun playFromSearch(query: String) {
        ensureServiceCommand { it.playFromSearch(query) }
    }

    private fun ensureServiceCommand(block: (ServiceCommandReceiver) -> Unit) {
        val receiver = PlaybackEngineBridge.commandReceiver
        if (receiver != null) {
            block(receiver)
        } else {
            connectToService()
            controllerFuture?.addListener({
                PlaybackEngineBridge.commandReceiver?.let(block)
            }, MoreExecutors.directExecutor())
        }
    }

    override fun onCleared() {
        salonCalibration.close()
        shizukuBridge.release()
        controllerFuture?.let { MediaController.releaseFuture(it) }
        controllerFuture = null
    }
}

