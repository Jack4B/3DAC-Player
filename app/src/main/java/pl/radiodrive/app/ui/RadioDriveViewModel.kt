package pl.radiodrive.app.ui

import android.app.Application
import android.content.ComponentName
import android.graphics.Bitmap
import android.net.Uri
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import androidx.media3.session.MediaController
import androidx.media3.session.SessionToken
import com.google.common.util.concurrent.ListenableFuture
import com.google.common.util.concurrent.MoreExecutors
import androidx.core.net.toUri
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import pl.radiodrive.app.RadioDriveApp
import pl.radiodrive.app.audio.PlaybackEngineBridge
import pl.radiodrive.app.audio.RadioMediaService
import pl.radiodrive.app.data.AlbumInfoRepository
import pl.radiodrive.app.data.AlbumRichInfo
import pl.radiodrive.app.data.BookInfoRepository
import pl.radiodrive.app.data.BookRichInfo
import pl.radiodrive.app.data.DefaultStations
import pl.radiodrive.app.data.LibraryDeleteScope
import pl.radiodrive.app.data.LibraryDeleteTarget
import pl.radiodrive.app.data.LibraryDeletionManager
import pl.radiodrive.app.data.LrcParser
import pl.radiodrive.app.data.LyricLine
import pl.radiodrive.app.data.LyricsRepository
import pl.radiodrive.app.data.OfflineLibraryOrganizer
import pl.radiodrive.app.model.AdSkipAction
import pl.radiodrive.app.model.AppColorPalette
import pl.radiodrive.app.model.AppThemeMode
import pl.radiodrive.app.model.Audiobook
import pl.radiodrive.app.model.AudiobookFilter
import pl.radiodrive.app.model.CarCabinProfile
import pl.radiodrive.app.model.CarTileItem
import pl.radiodrive.app.model.CoverImageCandidate
import pl.radiodrive.app.model.EqPreset
import pl.radiodrive.app.model.LibrarySyncSummary
import pl.radiodrive.app.model.MainTab
import pl.radiodrive.app.model.MasteringTelemetrySnapshot
import pl.radiodrive.app.model.OfflineCategory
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
import pl.radiodrive.app.model.StartupTabChoice
import pl.radiodrive.app.system.AppUpdateManager
import pl.radiodrive.app.system.AppUpdateUiState
import pl.radiodrive.app.system.BatteryGuardHelper
import pl.radiodrive.app.system.GitHubReleaseInfo
import pl.radiodrive.app.system.ShizukuBridgeManager
import pl.radiodrive.app.system.ShizukuStatusSnapshot
import pl.radiodrive.app.ui.screens.LyricsUiState
import pl.radiodrive.app.util.TimeFormatters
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
    private val lyricsRepository = LyricsRepository(application)
    private val albumInfoRepository = AlbumInfoRepository(application)
    private val bookInfoRepository = BookInfoRepository(application)
    private val shizukuBridge = ShizukuBridgeManager(application)
    private val appUpdateManager = AppUpdateManager(application)
    private val deletionManager = LibraryDeletionManager(application, db, artworkCache)
    private val backupManager = pl.radiodrive.app.data.BackupManager(application, prefs, db)

    val shizukuStatus: StateFlow<ShizukuStatusSnapshot> = shizukuBridge.snapshot
    val appUpdateState: StateFlow<AppUpdateUiState> = appUpdateManager.state
    val liveSpectrum: StateFlow<FloatArray> = PlaybackEngineBridge.liveSpectrum
    val masteringTelemetry: StateFlow<MasteringTelemetrySnapshot> = PlaybackEngineBridge.masteringTelemetry

    // lazy: declared above _audiobooks, which it reads
    val listeningStatsDetails: StateFlow<pl.radiodrive.app.ui.screens.ListeningStatsDetails> by lazy { combine(
        prefs.listeningStatsFlow,
        prefs.listeningTopsFlow,
        _audiobooks,
        prefs.extrasFlow
    ) { daily, tops, books, extras ->
        val today = java.time.LocalDate.now()
        pl.radiodrive.app.ui.screens.ListeningStatsDetails(
            goalMin = extras.dailyGoalMin,
            goalDaysThisWeek = pl.radiodrive.app.data.ListeningStats.goalDaysThisWeek(daily, today, extras.dailyGoalMin),
            weeklySummary = extras.weeklySummary,
            year = today.year,
            months = pl.radiodrive.app.data.ListeningStats.monthlySeries(daily, today.year),
            days = pl.radiodrive.app.data.ListeningStats.dailySeries(daily, today, 30),
            streakDays = pl.radiodrive.app.data.ListeningStats.streakDays(daily, today),
            topArtists = pl.radiodrive.app.data.ListeningStats.top(tops, "a"),
            topAlbums = pl.radiodrive.app.data.ListeningStats.top(tops, "l"),
            topTracks = pl.radiodrive.app.data.ListeningStats.top(tops, "t"),
            topPodcasts = pl.radiodrive.app.data.ListeningStats.podcastTimes(tops).filter { it.ms >= 60_000L }.take(5),
            completedBooks = books.count { it.isCompleted },
            booksInProgress = books.count { it.isStarted && !it.isCompleted }
        )
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), pl.radiodrive.app.ui.screens.ListeningStatsDetails()) }

    val extras: StateFlow<pl.radiodrive.app.data.ExtrasSettings> = prefs.extrasFlow
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), pl.radiodrive.app.data.ExtrasSettings())

    /** Folder picked for weekly automatic backups: keep the permission and make the first copy now. */
    fun setAutoBackupFolder(uri: Uri) {
        quietly {
            app.contentResolver.takePersistableUriPermission(
                uri,
                android.content.Intent.FLAG_GRANT_READ_URI_PERMISSION or android.content.Intent.FLAG_GRANT_WRITE_URI_PERMISSION
            )
        }
        viewModelScope.launch {
            prefs.updateExtras { it.copy(autoBackupEnabled = true, autoBackupTreeUri = uri.toString()) }
            runAutoBackupNow()
        }
    }

    fun setAutoBackupEnabled(enabled: Boolean) {
        viewModelScope.launch { prefs.updateExtras { it.copy(autoBackupEnabled = enabled) } }
    }

    fun runAutoBackupNow() {
        val tree = extras.value.autoBackupTreeUri.ifBlank { null }
        viewModelScope.launch {
            val treeUri = tree ?: prefs.extrasFlow.first().autoBackupTreeUri.ifBlank { return@launch }
            val result = runCatching {
                kotlinx.coroutines.withContext(Dispatchers.IO) { pl.radiodrive.app.work.MaintenanceWorker.writeBackup(app, treeUri) }
            }
            prefs.updateExtras {
                it.copy(
                    lastAutoBackupMs = if (result.isSuccess) System.currentTimeMillis() else it.lastAutoBackupMs,
                    lastAutoBackupResult = result.fold({ n -> "OK: $n" }, { e -> "Błąd: ${e.localizedMessage ?: "brak dostępu"}" })
                )
            }
            _userFeedback.value = result.fold(
                { n -> "Zapisano kopię $n." },
                { e -> "Nie udało się zapisać kopii: ${e.localizedMessage ?: "błąd"}" }
            )
        }
    }

    /** Imports an AutoEQ ParametricEQ.txt and assigns it to [deviceKey] (the output playing now). */
    fun importAutoEq(uri: android.net.Uri, deviceKey: String) {
        viewModelScope.launch {
            val (text, fileName) = kotlinx.coroutines.withContext(Dispatchers.IO) {
                runCatching {
                    val name = app.contentResolver.query(uri, arrayOf(android.provider.OpenableColumns.DISPLAY_NAME), null, null, null)
                        ?.use { c -> if (c.moveToFirst()) c.getString(0) else null }
                    val body = app.contentResolver.openInputStream(uri)?.use { input ->
                        val bytes = input.readNBytesCompat(128 * 1024)
                        String(bytes, Charsets.UTF_8)
                    }
                    body to name
                }.getOrDefault(null to null)
            }
            if (text == null) {
                _userFeedback.value = "Nie udało się odczytać pliku."
                return@launch
            }
            when (val r = pl.radiodrive.app.data.AutoEq.parse(text, pl.radiodrive.app.data.AutoEq.nameFromFile(fileName))) {
                is pl.radiodrive.app.data.AutoEq.ParseResult.Error -> _userFeedback.value = r.message
                is pl.radiodrive.app.data.AutoEq.ParseResult.Ok -> {
                    prefs.updateExtras { it.copy(autoEqByDevice = it.autoEqByDevice + (deviceKey to pl.radiodrive.app.data.AutoEq.encode(r.eq))) }
                    _userFeedback.value = "AutoEQ „${r.eq.name}” dla ${pl.radiodrive.app.data.AutoEq.deviceLabel(deviceKey)}: " +
                        "${r.eq.filters.size} filtrów" + if (r.skipped > 0) " (pominięto ${r.skipped})." else "."
                }
            }
        }
    }

    fun removeAutoEq(deviceKey: String) {
        viewModelScope.launch { prefs.updateExtras { it.copy(autoEqByDevice = it.autoEqByDevice - deviceKey) } }
    }

    private fun java.io.InputStream.readNBytesCompat(limit: Int): ByteArray {
        val out = java.io.ByteArrayOutputStream()
        val buf = ByteArray(8 * 1024)
        while (out.size() < limit) {
            val n = read(buf, 0, minOf(buf.size, limit - out.size()))
            if (n < 0) break
            out.write(buf, 0, n)
        }
        return out.toByteArray()
    }

    fun setTrueCrossfade(enabled: Boolean) {
        viewModelScope.launch {
            prefs.updateExtras { it.copy(trueCrossfade = enabled) }
            if (enabled && uiState.value.settings.crossfadeSeconds == 0) prefs.setCrossfadeSeconds(6)
        }
    }

    fun setRadioTimeshift(enabled: Boolean) {
        viewModelScope.launch { prefs.updateExtras { it.copy(radioTimeshift = enabled) } }
    }

    // ---- Tag editor and library audit (3.0) ----

    data class TagEditState(
        val track: pl.radiodrive.app.model.OfflineTrack,
        val tags: pl.radiodrive.app.data.TrackTags? = null,
        val busy: Boolean = true,
        val error: String? = null
    )

    private val _tagEdit = MutableStateFlow<TagEditState?>(null)
    val tagEdit: StateFlow<TagEditState?> = _tagEdit.asStateFlow()

    fun openTagEditor(track: pl.radiodrive.app.model.OfflineTrack) {
        if (!pl.radiodrive.app.data.TagEditor.isSupported(track.fileName)) {
            showFeedback("Tego formatu nie da się edytować.")
            return
        }
        _tagEdit.value = TagEditState(track)
        viewModelScope.launch(Dispatchers.IO) {
            val result = runCatching { pl.radiodrive.app.data.TagEditor.read(getApplication(), track.uriString.toUri(), track.fileName) }
            _tagEdit.update { st ->
                if (st?.track != track) st
                else result.fold(
                    { st.copy(tags = it, busy = false) },
                    { st.copy(tags = pl.radiodrive.app.data.TrackTags(track.title, track.artist, track.album), busy = false, error = "Nie udało się odczytać tagów: ${it.message}") }
                )
            }
        }
    }

    fun saveTags(tags: pl.radiodrive.app.data.TrackTags) {
        val st = _tagEdit.value ?: return
        _tagEdit.value = st.copy(busy = true, error = null)
        viewModelScope.launch(Dispatchers.IO) {
            val result = runCatching { pl.radiodrive.app.data.TagEditor.write(getApplication(), st.track.uriString.toUri(), st.track.fileName, tags) }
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
    val libraryAudit: StateFlow<pl.radiodrive.app.data.LibraryAuditReport?> by lazy {
        combine(auditOpen, uiState.map { it.offlineFolders }.distinctUntilChanged()) { open, folders ->
            if (open) pl.radiodrive.app.data.LibraryAudit.run(pl.radiodrive.app.data.OfflineLibraryOrganizer.allTracks(folders)) else null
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

    fun updateSalon(transform: (pl.radiodrive.app.data.SalonSettings) -> pl.radiodrive.app.data.SalonSettings) {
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

    val hearingTest = pl.radiodrive.app.ui.HearingTestController(viewModelScope)

    fun updateHearing(transform: (pl.radiodrive.app.data.HearingSettings) -> pl.radiodrive.app.data.HearingSettings) {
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

    fun setDailyGoal(minutes: Int) {
        viewModelScope.launch { prefs.updateExtras { it.copy(dailyGoalMin = minutes.coerceIn(0, 600)) } }
    }

    fun setWeeklySummary(enabled: Boolean) {
        viewModelScope.launch { prefs.updateExtras { it.copy(weeklySummary = enabled) } }
    }

    val listeningStatsLabel: StateFlow<String> = prefs.listeningStatsFlow
        .map { pl.radiodrive.app.data.ListeningStats.summaryPl(it, java.time.LocalDate.now()) }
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

    private val _coverSearch = MutableStateFlow(CoverSearchUiState())
    val coverSearch: StateFlow<CoverSearchUiState> = _coverSearch.asStateFlow()

    private val _userFeedback = MutableStateFlow<String?>(null)
    val userFeedback: StateFlow<String?> = _userFeedback.asStateFlow()

    private val _lyricsState = MutableStateFlow(LyricsUiState())
    val lyricsState: StateFlow<LyricsUiState> = _lyricsState.asStateFlow()

    private val _inlineSyncedLyrics = MutableStateFlow<List<LyricLine>>(emptyList())
    val inlineSyncedLyrics: StateFlow<List<LyricLine>> = _inlineSyncedLyrics.asStateFlow()

    private var lastAutoLyricsTrackUri: String? = null

    // Only the latest request may publish its result: a slow response for a previously opened
    // song/album/book must never overwrite the one the user is looking at now.
    private var lyricsJob: Job? = null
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

    // ==================== LYRICS (SYNCED LRC + LIVE RADIO ICY) ====================

    fun openLyricsForCurrent() {
        val st = uiState.value
        when (st.activeSource) {
            PlaybackSource.OFFLINE -> {
                val track = st.currentTrack
                if (track != null) {
                    openLyricsForTrack(track, canSeek = true)
                } else {
                    _userFeedback.value = "Najpierw włącz utwór, aby pobrać jego tekst."
                }
            }
            PlaybackSource.RADIO -> {
                val rawTitle = st.liveTitle.trim()
                val stationName = st.currentStation?.name.orEmpty()
                if (rawTitle.isBlank() || rawTitle.equals(stationName, ignoreCase = true)) {
                    _lyricsState.value = LyricsUiState(
                        isOpen = true,
                        isLoading = false,
                        queryTitle = "",
                        queryArtist = "",
                        canSeekToLine = false,
                        error = "Stacja nie przesłała jeszcze tytułu granego utworu (ICY). Możesz wpisać go ręcznie poniżej."
                    )
                } else {
                    val (artist, title) = LrcParser.parseArtistAndTitle(rawTitle)
                    launchLyricsFetch(artist = artist, title = title, album = "", durationMs = 0L, canSeek = false)
                }
            }
            PlaybackSource.AUDIOBOOK -> {
                _userFeedback.value = "Teksty piosenek są dostępne dla radia i muzyki."
            }
        }
    }

    fun openLyricsForTrack(track: OfflineTrack, canSeek: Boolean = false) {
        val isCurrentlyPlayingTrack = uiState.value.activeSource == PlaybackSource.OFFLINE &&
            uiState.value.currentTrack?.uriString == track.uriString
        val video = if (pl.radiodrive.app.data.PodcastCodec.isSingleYouTubeVideo(track)) {
            pl.radiodrive.app.data.YouTubeTrackImport.fromVideo(track.title, track.artist)
        } else null
        val (artist, title) = if (video != null) video.artist to video.title else LrcParser.parseArtistAndTitle(track.title, track.artist)
        launchLyricsFetch(
            artist = artist,
            title = title,
            album = if (video != null) "" else track.album,
            durationMs = track.durationMs,
            canSeek = canSeek || isCurrentlyPlayingTrack,
            localTrackUri = track.uriString
        )
    }

    fun retryLyricsSearch(artist: String, title: String) {
        val canSeek = _lyricsState.value.canSeekToLine
        launchLyricsFetch(artist = artist, title = title, album = "", durationMs = 0L, canSeek = canSeek)
    }

    fun openLyricsForRawTitle(rawTitle: String) {
        val (artist, title) = LrcParser.parseArtistAndTitle(rawTitle)
        launchLyricsFetch(artist = artist, title = title, album = "", durationMs = 0L, canSeek = false)
    }

    fun closeLyrics() {
        _lyricsState.value = _lyricsState.value.copy(isOpen = false)
    }

    private fun launchLyricsFetch(
        artist: String,
        title: String,
        album: String,
        durationMs: Long,
        canSeek: Boolean,
        localTrackUri: String? = null
    ) {
        _lyricsState.value = LyricsUiState(
            isOpen = true,
            isLoading = true,
            queryTitle = title,
            queryArtist = artist,
            canSeekToLine = canSeek,
            result = null,
            error = null
        )
        lyricsJob?.cancel()
        lyricsJob = viewModelScope.launch {
            val res = lyricsRepository.fetchLyrics(
                rawTitle = title,
                rawArtist = artist,
                albumName = album,
                durationMs = durationMs,
                localTrackUri = localTrackUri
            )
            _lyricsState.value = _lyricsState.value.copy(
                isLoading = false,
                result = res,
                error = if (res == null) "Nie znaleziono tekstu dla „$title”. Spróbuj poprawić tytuł lub artystę." else null
            )
        }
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

    val recentPlays: StateFlow<List<pl.radiodrive.app.data.RecentPlay>> = prefs.recentPlaysFlow
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    /** Plays a history entry again where it was left. */
    fun resumeRecent(entry: pl.radiodrive.app.data.RecentPlay) {
        when (entry.kind) {
            pl.radiodrive.app.data.RecentKind.RADIO -> {
                val station = uiState.value.stations.firstOrNull { it.id == entry.stationId }
                if (station != null) playStation(station) else showFeedback("Tej stacji nie ma już na liście.")
            }
            pl.radiodrive.app.data.RecentKind.AUDIOBOOK -> {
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
            pl.radiodrive.app.data.RecentKind.MUSIC -> resumeRecentMusic(entry)
            pl.radiodrive.app.data.RecentKind.PODCAST -> resumeRecentPodcast(entry)
        }
    }

    private fun resumeRecentMusic(entry: pl.radiodrive.app.data.RecentPlay) {
        val library = libraryTracks()
        val track = library.firstOrNull { it.uriString == entry.trackUri }
        if (track == null) {
            showFeedback("Tego utworu nie ma już w bibliotece.")
            return
        }
        // The same queue as before: a playlist of that name, else the track's album, else the track alone.
        val playlist = (playlists.value + smartPlaylists.value).firstOrNull { it.name == entry.queueTitle }
        val queue = playlist?.let { resolvePlaylist(it) }?.takeIf { q -> q.any { it.uriString == track.uriString } }
            ?: track.album.takeIf { it.isNotBlank() }?.let { album ->
                OfflineLibraryOrganizer.groupByAlbums(library, OfflineSortOrder.NAME_ASC)
                    .firstOrNull { g -> g.title.equals(album.trim(), ignoreCase = true) && g.tracks.any { it.uriString == track.uriString } }
                    ?.tracks
            }
            ?: listOf(track)
        val index = queue.indexOfFirst { it.uriString == track.uriString }.coerceAtLeast(0)
        playOfflineQueue(entry.queueTitle.ifBlank { track.album.ifBlank { track.title } }, queue, index, entry.positionMs)
    }

    private fun resumeRecentPodcast(entry: pl.radiodrive.app.data.RecentPlay) {
        viewModelScope.launch {
            val feed = _podcastLibrary.value.feeds[entry.feedUrl]
                ?: kotlinx.coroutines.withContext(Dispatchers.IO) { pl.radiodrive.app.data.PodcastStore.loadFeed(app, entry.feedUrl) }
            val index = feed?.episodes?.indexOfFirst { it.audioUrl == entry.trackUri } ?: -1
            val stored = podcastProgress.value[entry.trackUri]
            // finished meanwhile: from the start; otherwise the newer of the two positions
            val position = when {
                stored == pl.radiodrive.app.data.PodcastCodec.FINISHED -> 0L
                stored != null && stored > entry.positionMs -> stored
                else -> entry.positionMs
            }
            if (feed != null && index >= 0) {
                playPodcastEpisodeAt(feed, index, position)
            } else {
                // Unsubscribed podcast or a single shared video: just this episode.
                val sub = pl.radiodrive.app.data.PodcastSubscription(entry.feedUrl, entry.subtitle.ifBlank { "Podcast" }, "", entry.artwork)
                val ep = pl.radiodrive.app.data.PodcastEpisode(
                    guid = entry.trackUri,
                    title = entry.title,
                    audioUrl = entry.trackUri,
                    durationMs = entry.durationMs,
                    imageUrl = entry.artwork
                )
                playPodcastEpisodeAt(pl.radiodrive.app.data.PodcastFeed(sub, listOf(ep)), 0, position)
            }
        }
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
                subtitle = "${st.currentQueueTracks.size} utworów",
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
        observeAutoInlineLyrics()
        observePodcastStartDates()
    }

    private fun observeAutoInlineLyrics() {
        var inlineFetchJob: Job? = null
        viewModelScope.launch {
            PlaybackEngineBridge.snapshot.collect { snap ->
                // Podcast episodes have no song lyrics; a single YouTube video (music video) may.
                val wantsLyrics = snap.currentTrack != null &&
                    (!pl.radiodrive.app.data.PodcastCodec.isPodcastTrack(snap.currentTrack) ||
                        pl.radiodrive.app.data.PodcastCodec.isSingleYouTubeVideo(snap.currentTrack))
                if (snap.activeSource == PlaybackSource.OFFLINE && snap.currentTrack != null && wantsLyrics) {
                    val track = snap.currentTrack
                    if (track.uriString != lastAutoLyricsTrackUri) {
                        lastAutoLyricsTrackUri = track.uriString
                        _inlineSyncedLyrics.value = emptyList()
                        inlineFetchJob?.cancel()
                        // "Artist - Song (Official Video)" -> artist and song, as LRCLIB knows them
                        val song = if (pl.radiodrive.app.data.PodcastCodec.isSingleYouTubeVideo(track)) {
                            pl.radiodrive.app.data.YouTubeTrackImport.fromVideo(track.title, track.artist)
                        } else null
                        inlineFetchJob = launch {
                            val res = lyricsRepository.fetchLyrics(
                                rawTitle = song?.title ?: track.title,
                                rawArtist = song?.artist ?: track.artist,
                                albumName = if (song != null) "" else track.album,
                                durationMs = track.durationMs,
                                localTrackUri = track.uriString
                            )
                            if (lastAutoLyricsTrackUri == track.uriString) {
                                _inlineSyncedLyrics.value = res?.syncedLines.orEmpty()
                            }
                        }
                    }
                } else if (lastAutoLyricsTrackUri != null || _inlineSyncedLyrics.value.isNotEmpty()) {
                    inlineFetchJob?.cancel()
                    lastAutoLyricsTrackUri = null
                    _inlineSyncedLyrics.value = emptyList()
                }
            }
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
                    _musicSync.value = LibrarySyncSummary(false, "Z pamięci cache ($totalTracks utworów)")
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
                    _audiobookSync.value = LibrarySyncSummary(false, "Z pamięci cache (${cached.size} książek)")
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
                "Cache aktualny (${outcome.unchanged} utworów bez zmian)"
            else ->
                "Zaktualizowano: +${outcome.addedOrUpdated} / -${outcome.removed} (z cache: ${outcome.unchanged})"
        }
        _musicSync.value = LibrarySyncSummary(false, msg)
    }

    private suspend fun runAudiobookIncrementalSync(uris: Set<String>) = audiobookSyncMutex.withLock {
        if (uris.isEmpty()) {
            _audiobookSync.value = LibrarySyncSummary(false, "")
            return@withLock
        }
        _audiobookSync.value = LibrarySyncSummary(true, "Indeksuję przyrostowo audiobooki...")
        val fetchOnline = prefs.settingsFlow.first().fetchCoversOnline
        val outcome = indexer.syncAudiobooksIncremental(uris, fetchOnlineCovers = fetchOnline)
        _audiobooks.value = outcome.audiobooks
        PlaybackEngineBridge.updateCachedAudiobooks(outcome.audiobooks)
        val msg = if (outcome.addedOrUpdatedBooks == 0 && outcome.removedBooks == 0) {
            "Cache aktualny (${outcome.audiobooks.size} książek)"
        } else {
            "Zmiany: +${outcome.addedOrUpdatedBooks} / -${outcome.removedBooks}"
        }
        _audiobookSync.value = LibrarySyncSummary(false, msg)
    }

    // ==================== COVER SEARCH & SQUARE CROPPER (VOICE-STYLE) ====================

    fun searchBookCovers(query: String) {
        viewModelScope.launch {
            _coverSearch.value = _coverSearch.value.copy(isLoading = true, pendingCropBitmap = null)
            val list = artworkCache.searchWebCoverImages(query)
            _coverSearch.value = _coverSearch.value.copy(isLoading = false, candidates = list)
        }
    }

    fun downloadCoverForCrop(candidate: CoverImageCandidate) {
        viewModelScope.launch {
            _coverSearch.value = _coverSearch.value.copy(isLoadingBitmap = true, errorMessage = null)
            val bmp = artworkCache.downloadBitmapForCrop(candidate.url)
                ?: artworkCache.downloadBitmapForCrop(candidate.thumbnailUrl)
            _coverSearch.value = _coverSearch.value.copy(
                isLoadingBitmap = false,
                pendingCropBitmap = bmp,
                errorMessage = if (bmp == null) "Nie udało się pobrać tego obrazu. Wybierz inny." else null
            )
        }
    }

    fun downloadRawImageUrlForCrop(urlOrDataUri: String) {
        viewModelScope.launch {
            _coverSearch.value = _coverSearch.value.copy(isLoadingBitmap = true, errorMessage = null)
            val bmp = artworkCache.downloadBitmapForCrop(urlOrDataUri)
            _coverSearch.value = _coverSearch.value.copy(
                isLoadingBitmap = false,
                pendingCropBitmap = bmp,
                errorMessage = if (bmp == null) "Nie udało się wczytać obrazu z Google Grafika. Spróbuj kliknąć inny." else null
            )
        }
    }

    fun loadGalleryCoverForCrop(uri: Uri) {
        viewModelScope.launch {
            _coverSearch.value = _coverSearch.value.copy(isLoadingBitmap = true, errorMessage = null)
            val bmp = artworkCache.decodeUriBitmapForCrop(uri)
            _coverSearch.value = _coverSearch.value.copy(
                isLoadingBitmap = false,
                pendingCropBitmap = bmp,
                errorMessage = if (bmp == null) "Nie udało się odczytać wybranego pliku obrazu." else null
            )
        }
    }

    fun clearPendingCropBitmap() {
        _coverSearch.value = _coverSearch.value.copy(pendingCropBitmap = null, isLoadingBitmap = false)
    }

    fun resetCoverSearchState() {
        _coverSearch.value = CoverSearchUiState()
    }

    fun saveCroppedBookCover(
        bookId: String,
        bitmap: Bitmap,
        leftNorm: Float,
        topNorm: Float,
        widthNorm: Float,
        heightNorm: Float
    ) {
        viewModelScope.launch(Dispatchers.IO) {
            val savedPath = artworkCache.saveCroppedCover(
                cacheKey = "custom_book_$bookId",
                source = bitmap,
                leftNorm = leftNorm,
                topNorm = topNorm,
                widthNorm = widthNorm,
                heightNorm = heightNorm
            )
            if (savedPath.isNotBlank()) {
                db.updateAudiobookArtwork(bookId, savedPath)
                reloadAudiobooksFromDb()
                if (PlaybackEngineBridge.snapshot.value.currentAudiobook?.id == bookId) {
                    PlaybackEngineBridge.updateSnapshot { it.copy(liveArtworkPath = savedPath) }
                }
                _userFeedback.value = "Zapisano nową okładkę książki."
            }
            _coverSearch.value = CoverSearchUiState()
        }
    }

    fun clearAudiobookCover(bookId: String) {
        viewModelScope.launch(Dispatchers.IO) {
            db.updateAudiobookArtwork(bookId, "")
            reloadAudiobooksFromDb()
            _userFeedback.value = "Usunięto przypisaną okładkę."
        }
    }

    // ==================== MUSIC ALBUM COVER PICKER & RESET ====================

    fun searchAlbumCovers(query: String) {
        val clean = query.trim()
        if (clean.isBlank()) return
        viewModelScope.launch {
            _coverSearch.value = _coverSearch.value.copy(isLoading = true, errorMessage = null)
            val candidates = artworkCache.searchWebAlbumCoverImages(clean)
            _coverSearch.value = _coverSearch.value.copy(
                isLoading = false,
                candidates = candidates,
                errorMessage = if (candidates.isEmpty()) "Brak bezpośrednich wyników — sprawdź zakładkę „Google Grafika”." else null
            )
        }
    }

    fun saveCroppedAlbumCover(
        group: OfflineGroup,
        bitmap: Bitmap,
        leftNorm: Float,
        topNorm: Float,
        widthNorm: Float,
        heightNorm: Float
    ) {
        viewModelScope.launch(Dispatchers.IO) {
            val savedPath = artworkCache.saveCroppedCover(
                cacheKey = "custom_album_${group.id}",
                source = bitmap,
                leftNorm = leftNorm,
                topNorm = topNorm,
                widthNorm = widthNorm,
                heightNorm = heightNorm
            )
            if (savedPath.isNotBlank()) {
                val trackUris = group.tracks.map { it.uriString }
                db.updateTracksArtworkByUris(trackUris, savedPath)
                reloadMusicFoldersFromDb()
                val curUri = PlaybackEngineBridge.snapshot.value.currentTrack?.uriString
                if (curUri != null && curUri in trackUris) {
                    PlaybackEngineBridge.updateSnapshot { it.copy(liveArtworkPath = savedPath) }
                }
                _userFeedback.value = "Zapisano nową okładkę płyty (${trackUris.size} utw.)."
            }
            _coverSearch.value = CoverSearchUiState()
        }
    }

    fun clearAlbumCover(group: OfflineGroup) {
        viewModelScope.launch(Dispatchers.IO) {
            val trackUris = group.tracks.map { it.uriString }
            db.updateTracksArtworkByUris(trackUris, "")
            artworkCache.pruneOrphanArtwork(db.getAllReferencedArtworkPaths())
            reloadMusicFoldersFromDb()
            val curUri = PlaybackEngineBridge.snapshot.value.currentTrack?.uriString
            if (curUri != null && curUri in trackUris) {
                PlaybackEngineBridge.updateSnapshot { it.copy(liveArtworkPath = "") }
            }
            _userFeedback.value = "Wyczyszczono okładkę dla „${group.title}”."
        }
    }

    fun resetAllMusicCoversAndRescan() {
        viewModelScope.launch(Dispatchers.IO) {
            db.clearAllMusicArtwork()
            artworkCache.clearNegativeLookupCache()
            artworkCache.pruneOrphanArtwork(db.getAllReferencedArtworkPaths())
            reloadMusicFoldersFromDb()
            _userFeedback.value = "Wyczyszczono stare okładki muzyki — skanuję ponownie..."
            launch { refreshMusicLibrary() }
        }
    }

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
    fun seekByDelta(deltaMs: Long) = ensureServiceCommand { it.seekByDelta(deltaMs) }

    fun radioGoLive() = ensureServiceCommand { it.radioGoLive() }

    fun radioSaveSong() = ensureServiceCommand { it.radioSaveSong() }

    fun addBookmarkAtCurrentPosition(note: String = "") {
        val snap = PlaybackEngineBridge.snapshot.value
        if (snap.activeSource == PlaybackSource.OFFLINE && pl.radiodrive.app.data.PodcastCodec.isPodcastTrack(snap.currentTrack)) {
            // "Zapisano w Trybie Auta" says nothing about the moment: podcasts keep only the user's own notes
            addEpisodeBookmark()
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

    fun setThemeMode(mode: AppThemeMode) { viewModelScope.launch { prefs.setThemeMode(mode) } }
    fun setColorPalette(palette: AppColorPalette) { viewModelScope.launch { prefs.setColorPalette(palette) } }
    fun setAmoledPureBlack(enabled: Boolean) { viewModelScope.launch { prefs.setAmoledPureBlack(enabled) } }
    fun setTabOrder(order: List<MainTab>) { viewModelScope.launch { prefs.setTabOrder(order) } }
    fun setStartupTab(choice: StartupTabChoice) { viewModelScope.launch { prefs.setStartupTab(choice) } }
    fun setDefaultMusicCategory(cat: OfflineCategory) { viewModelScope.launch { prefs.setDefaultMusicCategory(cat) } }
    fun setDefaultAudiobookFilter(filter: AudiobookFilter) { viewModelScope.launch { prefs.setDefaultAudiobookFilter(filter) } }
    fun setGridColumns(columns: Int) { viewModelScope.launch { prefs.setGridColumns(columns) } }

    fun setBitPerfectDirect(enabled: Boolean) { viewModelScope.launch { prefs.setBitPerfectDirect(enabled) } }
    fun setAutoHeadroomEnabled(enabled: Boolean) { viewModelScope.launch { prefs.setAutoHeadroomEnabled(enabled) } }
    fun setPsychoacousticContourEnabled(enabled: Boolean) { viewModelScope.launch { prefs.setPsychoacousticContourEnabled(enabled) } }
    fun setPerDeviceAudioProfilesEnabled(enabled: Boolean) { viewModelScope.launch { prefs.setPerDeviceAudioProfilesEnabled(enabled) } }
    fun setResumeLastSessionOnStart(enabled: Boolean) { viewModelScope.launch { prefs.setResumeLastSessionOnStart(enabled) } }
    fun setAutoPlayOnStartup(enabled: Boolean) { viewModelScope.launch { prefs.setAutoPlayOnStartup(enabled) } }
    fun setStereoWidthPercent(percent: Int) { viewModelScope.launch { prefs.setStereoWidthPercent(percent) } }
    fun setReplayGainMode(mode: pl.radiodrive.app.audio.ReplayGainMode) { viewModelScope.launch { prefs.setReplayGainMode(mode) } }
    fun setReplayGainPreampDb(db: Int) { viewModelScope.launch { prefs.setReplayGainPreampDb(db) } }
    fun setCrossfeedEnabled(enabled: Boolean) { viewModelScope.launch { prefs.setCrossfeedEnabled(enabled) } }
    fun setTubeWarmthPercent(percent: Int) { viewModelScope.launch { prefs.setTubeWarmthPercent(percent) } }
    fun cycleAbLoop() = ensureServiceCommand { it.cycleAbLoop() }
    fun setEqEnabled(enabled: Boolean) { viewModelScope.launch { prefs.setEqEnabled(enabled) } }
    fun setAutoSourceEqEnabled(enabled: Boolean) { viewModelScope.launch { prefs.setAutoSourceEqEnabled(enabled) } }
    fun setCarCompressorEnabled(enabled: Boolean) { viewModelScope.launch { prefs.setCarCompressorEnabled(enabled) } }
    fun setLimiterEnabled(enabled: Boolean) { viewModelScope.launch { prefs.setLimiterEnabled(enabled) } }
    fun setSleepShakeExtend(enabled: Boolean) { viewModelScope.launch { prefs.setSleepShakeExtend(enabled) } }
    fun setAutoParkingBookmarkEnabled(enabled: Boolean) { viewModelScope.launch { prefs.setAutoParkingBookmarkEnabled(enabled) } }
    fun setCrossfadeSeconds(seconds: Int) { viewModelScope.launch { prefs.setCrossfadeSeconds(seconds) } }
    fun applyEqPreset(preset: EqPreset) { viewModelScope.launch { prefs.applyEqPreset(preset) } }
    fun setEqCustomBands(bands: List<Float>) { viewModelScope.launch { prefs.setEqCustomBands(bands) } }
    fun setBassBoostStrength(strength: Int) { viewModelScope.launch { prefs.setBassBoostStrength(strength) } }
    fun setCarNightDimmer(enabled: Boolean) { viewModelScope.launch { prefs.setCarNightDimmer(enabled) } }
    fun setCarTiles(tiles: List<CarTileItem>) {
        viewModelScope.launch {
            prefs.setCarTiles(tiles)
            _userFeedback.value = if (tiles.isEmpty()) "Przywrócono domyślne kafle Trybu Auta." else "Zapisano układ kafli Trybu Auta."
        }
    }

    fun saveCurrentRadioTrackToRadar() {
        val st = uiState.value
        val stationName = st.currentStation?.name ?: "Radio"
        val title = st.liveTitle.trim()
        if (title.length < 4 || title.equals(stationName, ignoreCase = true)) {
            _userFeedback.value = "Stacja nie przesyła teraz tytułu utworu (ICY)."
            return
        }
        viewModelScope.launch {
            val added = prefs.saveRadioTrack(stationName, title)
            _userFeedback.value = if (added) "Zapamiętano z radia: $title" else "Ten utwór jest już na liście Radar."
        }
    }

    fun saveRadioHistoryEntryToRadar(entry: RadioHistoryEntry) {
        viewModelScope.launch {
            val added = prefs.saveRadioTrack(entry.stationName, entry.trackTitle)
            _userFeedback.value = if (added) "Dodano do Radaru: ${entry.trackTitle}" else "Utwór już jest w Radarze."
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

    fun jumpToQueueIndex(index: Int) = ensureServiceCommand { it.jumpToQueueIndex(index) }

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
    fun clearRadioHistory() { PlaybackEngineBridge.clearRadioHistory() }
    fun setBluetoothAutoPlay(enabled: Boolean) { viewModelScope.launch { prefs.setBluetoothAutoPlay(enabled) } }
    fun setAdSkipEnabled(enabled: Boolean) { viewModelScope.launch { prefs.setAdSkipEnabled(enabled) } }
    fun setAcousticAdDetectionEnabled(enabled: Boolean) { viewModelScope.launch { prefs.setAcousticAdDetectionEnabled(enabled) } }
    fun setAdSkipAction(action: AdSkipAction) { viewModelScope.launch { prefs.setAdSkipAction(action) } }
    fun setAdManualSkipSeconds(seconds: Int) { viewModelScope.launch { prefs.setAdManualSkipSeconds(seconds) } }
    fun setAdKeywords(keywords: String) { viewModelScope.launch { prefs.setAdKeywords(keywords) } }
    fun setPatron357Url(url: String) { viewModelScope.launch { prefs.setPatron357Url(url) } }
    fun setFallbackFolderUri(uri: String) { viewModelScope.launch { prefs.setFallbackFolderUri(uri) } }
    fun setCarModeKeepScreenOn(keepOn: Boolean) { viewModelScope.launch { prefs.setCarModeKeepScreenOn(keepOn) } }
    fun setFetchCoversOnline(enabled: Boolean) { viewModelScope.launch { prefs.setFetchCoversOnline(enabled) } }
    fun setAudiobookAutoRewindSec(sec: Int) { viewModelScope.launch { prefs.setAudiobookAutoRewindSec(sec) } }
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
            val plan = pl.radiodrive.app.data.LibraryDeletePlanner.buildPlan(target)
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

            _hiddenLibraryCount.value = kotlinx.coroutines.withContext(Dispatchers.IO) { db.getHiddenCount() }
            _userFeedback.value = result.toUserFeedbackPl()
        }
    }

    fun exportBackup(uri: Uri) {
        viewModelScope.launch {
            _userFeedback.value = runCatching {
                val books = backupManager.exportTo(uri, _audiobookRootUris.value)
                "Zapisano kopię zapasową (ustawienia + postęp $books książek)."
            }.getOrElse { "Nie udało się zapisać kopii: ${it.localizedMessage ?: "błąd"}" }
        }
    }

    fun importBackup(uri: Uri) {
        viewModelScope.launch {
            _userFeedback.value = runCatching {
                val summary = backupManager.importFrom(uri, _audiobookRootUris.value)
                kotlinx.coroutines.withContext(Dispatchers.IO) { reloadAudiobooksFromDb() }
                buildString {
                    append("Przywrócono ${summary.settingsCount} ustawień")
                    if (summary.restoredBooks > 0) append(", postęp ${summary.restoredBooks} książek")
                    if (summary.addedBookmarks > 0) append(", ${summary.addedBookmarks} zakładek")
                    append(". Wskaż ponownie foldery z muzyką, jeśli to nowy telefon.")
                }
            }.getOrElse { "Nie udało się wczytać kopii: ${it.localizedMessage ?: "błąd"}" }
        }
    }

    fun restoreHiddenLibraryItems() {
        viewModelScope.launch {
            val restored = kotlinx.coroutines.withContext(Dispatchers.IO) { db.clearAllHiddenItems() }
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
            java.io.File(app.cacheDir, "lyrics_cache"),
            java.io.File(app.cacheDir, "album_info_cache"),
            java.io.File(app.cacheDir, "book_info_cache"),
            java.io.File(app.filesDir, "artwork_cache")
        )
        return dirs.sumOf { dir ->
            dir.walkTopDown().filter { it.isFile }.sumOf { it.length() }
        }
    }

    fun clearOnlineMetadataCaches() {
        viewModelScope.launch(Dispatchers.IO) {
            quietly { java.io.File(app.cacheDir, "lyrics_cache").deleteRecursively() }
            quietly { java.io.File(app.cacheDir, "album_info_cache").deleteRecursively() }
            quietly { java.io.File(app.cacheDir, "book_info_cache").deleteRecursively() }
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
        _userFeedback.value = "Przełączono na lokalne Hi-Fi: ${track.title}"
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

    fun setShowStartupIntro(enabled: Boolean) {
        viewModelScope.launch { prefs.setShowStartupIntro(enabled) }
    }

    fun setRoadNoiseDspEnabled(enabled: Boolean) {
        viewModelScope.launch { prefs.setRoadNoiseDspEnabled(enabled) }
    }

    fun refreshGpsRoadNoiseTracker() {
        PlaybackEngineBridge.commandReceiver?.refreshGpsRoadNoiseTracker()
    }

    fun setCarCabinProfile(profile: CarCabinProfile) {
        viewModelScope.launch { prefs.setCarCabinProfile(profile) }
    }

    fun setSimulatedSpeedKmh(speedKmh: Int) {
        viewModelScope.launch { prefs.setSimulatedSpeedKmh(speedKmh) }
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

    fun installDownloadedUpdate(apkFile: java.io.File) {
        val msg = appUpdateManager.launchApkInstaller(apkFile)
        _userFeedback.value = msg
    }

    fun openGitHubReleasesPage() {
        appUpdateManager.openReleasesPageInBrowser()
    }

    /** Handles MEDIA_PLAY_FROM_SEARCH ("Ok Google, zagraj X w 3DAC Player") on the phone. */
    // ==================== USER PLAYLISTS ====================

    val listenBrainz: StateFlow<pl.radiodrive.app.data.ListenBrainzState> = prefs.listenBrainzFlow
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), pl.radiodrive.app.data.ListenBrainzState())

    fun connectListenBrainz(token: String) {
        val clean = token.trim()
        if (clean.isEmpty()) return
        viewModelScope.launch {
            val result = kotlinx.coroutines.withContext(Dispatchers.IO) {
                runCatching { pl.radiodrive.app.data.ListenBrainzClient(clean).validate() }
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

    val radioRecording: StateFlow<pl.radiodrive.app.audio.RadioRecordingState> = app.radioRecorder.state

    fun toggleRadioRecording() {
        val station = uiState.value.currentStation ?: PlaybackEngineBridge.snapshot.value.currentStation
        if (station == null && !radioRecording.value.active) {
            _userFeedback.value = "Najpierw włącz stację radiową."
            return
        }
        app.radioRecorder.toggle(station)
        if (radioRecording.value.active) _userFeedback.value = "Nagrywam ${station?.name.orEmpty()} do folderu Muzyka/3DAC Player."
    }

    private val radioRecordingMessages = viewModelScope.launch {
        app.radioRecorder.state.collect { st ->
            st.message?.let {
                _userFeedback.value = it
                app.radioRecorder.clearMessage()
            }
        }
    }

    // ==================== PODCASTS ====================

    val podcasts: StateFlow<List<pl.radiodrive.app.data.PodcastSubscription>> = prefs.podcastsFlow
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())
    val podcastProgress: StateFlow<Map<String, Long>> = prefs.podcastProgressFlow
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyMap())
    private val _podcastBrowse = MutableStateFlow(pl.radiodrive.app.ui.screens.PodcastBrowseState())
    val podcastBrowse: StateFlow<pl.radiodrive.app.ui.screens.PodcastBrowseState> = _podcastBrowse.asStateFlow()
    private var podcastJob: Job? = null

    fun searchPodcasts(term: String) {
        val extracted = pl.radiodrive.app.data.YouTubeLinkResolver.extractFirstUrl(term)
        if (extracted != null && pl.radiodrive.app.data.YouTubeLinkResolver.isYouTubeUrl(extracted)) {
            addPodcastByUrl(extracted)
            return
        }
        rememberPodcastSearch(term, youTube = false)
        podcastJob?.cancel()
        _podcastBrowse.update { it.copy(searching = true, message = null, youtubeMeta = null, youtubeMatchedEpisodeIndex = null) }
        podcastJob = viewModelScope.launch {
            // Apple's podcast directory and, in parallel, a YouTube channel of exactly this name.
            val (result, channels) = kotlinx.coroutines.withContext(Dispatchers.IO) {
                val yt = async { runCatching { pl.radiodrive.app.data.YouTubeChannels.findByName(term) }.getOrDefault(emptyList()) }
                val apple = runCatching { pl.radiodrive.app.data.PodcastClient.search(term) }
                apple to yt.await()
            }
            val merged = (channels + result.getOrDefault(emptyList())).distinctBy { it.feedUrl }
            _podcastBrowse.update {
                it.copy(
                    searching = false,
                    searchResults = merged,
                    message = when {
                        merged.isNotEmpty() -> null
                        result.isFailure -> "Brak połączenia z katalogiem podcastów."
                        else -> "Nic nie znaleziono."
                    }
                )
            }
        }
    }

    /** The episode now playing, with its podcast, when the current track is one (for the player). */
    fun podcastEpisodeFor(track: OfflineTrack?): Pair<pl.radiodrive.app.data.PodcastSubscription, pl.radiodrive.app.data.PodcastEpisode?>? {
        val feedUrl = pl.radiodrive.app.data.PodcastCodec.feedUrlOf(track) ?: return null
        val feed = _podcastLibrary.value.feeds[feedUrl] ?: _podcastBrowse.value.feed?.takeIf { it.subscription.feedUrl == feedUrl }
        val sub = podcasts.value.firstOrNull { it.feedUrl == feedUrl } ?: feed?.subscription
            ?: pl.radiodrive.app.data.PodcastSubscription(feedUrl, track?.artist.orEmpty())
        val ep = feed?.episodes?.firstOrNull { it.audioUrl == track?.uriString }
            ?: extras.value.podcastQueue.firstOrNull { it.audioUrl == track?.uriString }?.episode
        return sub to ep
    }

    /** What the player shows about an episode beyond the feed: chapters and the whole description. */
    data class EpisodeDetails(val chapters: List<pl.radiodrive.app.data.PodcastChapter> = emptyList(), val description: String = "")

    private val _episodeDetails = MutableStateFlow<Map<String, EpisodeDetails>>(emptyMap())
    val episodeDetails: StateFlow<Map<String, EpisodeDetails>> = _episodeDetails.asStateFlow()
    private val loadingEpisodeDetails = mutableSetOf<String>()

    /**
     * Chapters of the episode in the player: the feed's own, its chapters file, or for a YouTube video
     * the ones in its description, read from the video's page (the feed only describes the newest 15).
     */
    fun loadEpisodeDetails(audioUrl: String, ep: pl.radiodrive.app.data.PodcastEpisode?, durationMs: Long) {
        if (audioUrl in _episodeDetails.value || ep?.chapters?.isNotEmpty() == true) return
        val videoId = pl.radiodrive.app.data.YouTubeChannels.videoIdOf(audioUrl)
        val chaptersUrl = ep?.chaptersUrl.orEmpty()
        if ((videoId == null && chaptersUrl.isBlank()) || !loadingEpisodeDetails.add(audioUrl)) return
        viewModelScope.launch {
            val found = kotlinx.coroutines.withContext(Dispatchers.IO) {
                runCatching {
                    if (videoId == null) EpisodeDetails(pl.radiodrive.app.data.PodcastClient.fetchChapters(chaptersUrl))
                    else pl.radiodrive.app.data.YouTubeChannels.fetchDescription(videoId)?.let {
                        EpisodeDetails(pl.radiodrive.app.data.DescriptionChapters.parse(it, durationMs), it.trim())
                    }
                }.getOrNull()
            }
            loadingEpisodeDetails.remove(audioUrl)
            // null: no answer (offline, captcha); asked again next time the player opens it
            if (found != null) _episodeDetails.update { (it + (audioUrl to found)).entries.toList().takeLast(50).associate { e -> e.key to e.value } }
            if (videoId != null) pl.radiodrive.app.util.AppLog.i("Rozdziały", "$videoId: " + if (found == null) "strona filmu bez opisu" else "${found.chapters.size} z opisu filmu")
        }
    }

    fun openPodcast(sub: pl.radiodrive.app.data.PodcastSubscription, subscribeOnSuccess: Boolean = false) {
        podcastJob?.cancel()
        _podcastBrowse.update { it.copy(loadingFeed = true, message = null) }
        podcastJob = viewModelScope.launch {
            val feed = kotlinx.coroutines.withContext(Dispatchers.IO) {
                val previous = _podcastLibrary.value.feeds[sub.feedUrl] ?: pl.radiodrive.app.data.PodcastStore.loadFeed(app, sub.feedUrl)
                runCatching { pl.radiodrive.app.data.PodcastFeeds.fetch(sub, extras.value.prefsFor(sub.feedUrl), previous) }.getOrNull()
            }
            if (feed == null) {
                _podcastBrowse.update { it.copy(loadingFeed = false, message = "Nie udało się pobrać kanału RSS.") }
                return@launch
            }
            // Keep a directory artwork/title when the feed itself has none.
            val merged = feed.copy(
                subscription = feed.subscription.copy(
                    title = feed.subscription.title.ifBlank { sub.title },
                    imageUrl = feed.subscription.imageUrl.ifBlank { sub.imageUrl }
                )
            )
            val ytMeta = _podcastBrowse.value.youtubeMeta
            val matchedIdx = ytMeta?.let {
                pl.radiodrive.app.data.YouTubeLinkResolver.findMatchingEpisodeIndex(merged.episodes, it.title)
            }?.takeIf { it >= 0 }
            _podcastBrowse.update {
                it.copy(
                    loadingFeed = false,
                    feed = merged,
                    youtubeMatchedEpisodeIndex = matchedIdx
                )
            }
            if (subscribeOnSuccess) subscribePodcast(merged.subscription)
            if (subscribeOnSuccess || podcasts.value.any { it.feedUrl == merged.subscription.feedUrl }) {
                _podcastLibrary.update { it.copy(feeds = it.feeds + (merged.subscription.feedUrl to merged)) }
                kotlinx.coroutines.withContext(Dispatchers.IO) { pl.radiodrive.app.data.PodcastStore.saveFeed(app, merged) }
            }
        }
    }

    fun addPodcastByUrl(rawInput: String) {
        val url = pl.radiodrive.app.data.YouTubeLinkResolver.extractFirstUrl(rawInput) ?: rawInput.trim()
        if (pl.radiodrive.app.data.YouTubeLinkResolver.isYouTubeUrl(url)) {
            // A playlist link (one show of a channel) is followed as its own podcast.
            if (pl.radiodrive.app.data.YouTubeTrackImport.isPlaylistShare(url)) {
                pl.radiodrive.app.data.YouTubeChannels.playlistFeedFromLink(url)?.let { feedUrl ->
                    _podcastBrowse.update { it.copy(youtubeMeta = null, searchResults = emptyList()) }
                    openPodcast(pl.radiodrive.app.data.PodcastSubscription(feedUrl, "", "YouTube"))
                    return
                }
            }
            resolveYouTubeLink(url)
            return
        }
        openPodcast(pl.radiodrive.app.data.PodcastSubscription(url, url), subscribeOnSuccess = true)
    }

    private fun resolveYouTubeLink(url: String) {
        podcastJob?.cancel()
        _podcastBrowse.update {
            it.copy(
                searching = true,
                loadingFeed = false,
                feed = null,
                directoryIndex = -1,
                message = null,
                youtubeMeta = null,
                youtubeMatchedEpisodeIndex = null
            )
        }
        podcastJob = viewModelScope.launch {
            val (meta, matches) = kotlinx.coroutines.withContext(Dispatchers.IO) {
                val m = runCatching { pl.radiodrive.app.data.YouTubeLinkResolver.fetchMetadata(url) }.getOrNull()
                    ?: return@withContext (null to emptyList())
                val seen = linkedMapOf<String, pl.radiodrive.app.data.PodcastSubscription>()
                for (q in pl.radiodrive.app.data.YouTubeLinkResolver.buildPodcastSearchQueries(m)) {
                    val found = runCatching { pl.radiodrive.app.data.PodcastClient.search(q) }.getOrDefault(emptyList())
                    for (sub in found) seen.putIfAbsent(sub.feedUrl, sub)
                    if (seen.size >= 8) break
                }
                m to seen.values.toList()
            }
            if (meta == null) {
                _podcastBrowse.update {
                    it.copy(
                        searching = false,
                        message = "Nie udało się odczytać informacji o tym linku YouTube. Sprawdź adres lub połączenie."
                    )
                }
                return@launch
            }
            _podcastBrowse.update {
                it.copy(
                    searching = false,
                    youtubeMeta = meta,
                    searchResults = matches,
                    message = null
                )
            }
        }
    }

    // ---------- a YouTube link shared to the app ("Udostępnij" -> 3DAC) ----------

    private val _sharedYouTube = MutableStateFlow<pl.radiodrive.app.data.SharedYouTubeState?>(null)
    val sharedYouTube: StateFlow<pl.radiodrive.app.data.SharedYouTubeState?> = _sharedYouTube.asStateFlow()
    private var sharedYouTubeJob: Job? = null

    /** Looks up the channel (and video) of a shared link for the one-tap "Dodać kanał?" dialog. */
    fun prepareSharedYouTube(url: String) {
        sharedYouTubeJob?.cancel()
        _sharedYouTube.value = pl.radiodrive.app.data.SharedYouTubeState(loading = true)
        sharedYouTubeJob = viewModelScope.launch {
            val (meta, channel) = kotlinx.coroutines.withContext(Dispatchers.IO) {
                val m = runCatching { pl.radiodrive.app.data.YouTubeLinkResolver.fetchMetadata(url) }.getOrNull()
                val c = runCatching { pl.radiodrive.app.data.YouTubeChannels.resolveSubscription(url) }.getOrNull()
                m to c
            }
            _sharedYouTube.value = if (meta == null && channel == null) {
                pl.radiodrive.app.data.SharedYouTubeState(loading = false, error = "Nie udało się odczytać tego linku YouTube. Sprawdź internet.")
            } else {
                pl.radiodrive.app.data.SharedYouTubeState(
                    loading = false,
                    meta = meta,
                    channel = channel,
                    subscribed = channel != null && prefs.podcastsFlow.first().any { it.feedUrl == channel.feedUrl }
                )
            }
        }
    }

    fun dismissSharedYouTube() {
        sharedYouTubeJob?.cancel()
        _sharedYouTube.value = null
    }

    /** Follows a YouTube channel as an audio podcast: episodes from its public feed, sound via the 3DAC engine. */
    fun followYouTubeChannel(url: String) {
        podcastJob?.cancel()
        _podcastBrowse.update { it.copy(loadingFeed = true, message = null) }
        podcastJob = viewModelScope.launch {
            val sub = kotlinx.coroutines.withContext(Dispatchers.IO) {
                runCatching { pl.radiodrive.app.data.YouTubeChannels.resolveSubscription(url) }.getOrNull()
            }
            if (sub == null) {
                _podcastBrowse.update {
                    it.copy(loadingFeed = false, message = "Nie udało się odczytać kanału YouTube. Sprawdź link lub połączenie.")
                }
                return@launch
            }
            _podcastBrowse.update { it.copy(youtubeMeta = null, searchResults = emptyList()) }
            openPodcast(sub, subscribeOnSuccess = true)
        }
    }

    fun clearPodcastSearch() {
        youTubeSearchJob?.cancel()
        _podcastBrowse.update { it.copy(searchResults = emptyList(), message = null, youtubeMeta = null, searching = false, ytResults = null, ytSearching = false) }
    }

    fun closePodcastFeed() = _podcastBrowse.update { it.copy(feed = null, loadingFeed = false, youtubeMatchedEpisodeIndex = null) }

    // ---------- Podcasts tab: episodes of all subscriptions ----------

    private val _podcastLibrary = MutableStateFlow(pl.radiodrive.app.data.PodcastLibraryState())
    val podcastLibrary: StateFlow<pl.radiodrive.app.data.PodcastLibraryState> = _podcastLibrary.asStateFlow()
    private var podcastLibraryJob: Job? = null

    /** Shows cached episode lists at once; refreshes from the network when stale or incomplete. */
    private val _youTubeCatalog = MutableStateFlow(pl.radiodrive.app.data.YouTubeCatalog())
    val youTubeCatalog: StateFlow<pl.radiodrive.app.data.YouTubeCatalog> = _youTubeCatalog.asStateFlow()
    private var youTubeCatalogLoaded = false

    /** "Popularne kanały YouTube": the list in the app at once, a newer one from GitHub at most daily. */
    private fun loadYouTubeCatalog() {
        if (youTubeCatalogLoaded) return
        youTubeCatalogLoaded = true
        viewModelScope.launch(Dispatchers.IO) {
            _youTubeCatalog.value = pl.radiodrive.app.data.YouTubeCatalog.load(app)
            pl.radiodrive.app.data.YouTubeCatalog.refreshIfStale(app)?.let { fresh ->
                if (fresh.version >= _youTubeCatalog.value.version) _youTubeCatalog.value = fresh
            }
        }
    }

    fun loadPodcastLibrary() {
        loadYouTubeCatalog()
        viewModelScope.launch {
            val subs = prefs.podcastsFlow.first() // the stored list: just-added subscriptions included
            val cached = kotlinx.coroutines.withContext(Dispatchers.IO) {
                subs.mapNotNull { sub -> pl.radiodrive.app.data.PodcastStore.loadFeed(app, sub.feedUrl)?.let { sub.feedUrl to it } }.toMap()
            }
            _podcastLibrary.update { st -> st.copy(feeds = st.feeds.filterKeys { k -> subs.any { it.feedUrl == k } } + cached) }
            val stale = System.currentTimeMillis() - _podcastLibrary.value.lastRefreshMs > PODCAST_LIBRARY_STALE_MS
            if (subs.isNotEmpty() && (stale || subs.any { it.feedUrl !in cached })) refreshPodcastLibrary()
        }
    }

    /** Downloads every subscribed feed again (4 at a time), updates the cache and fills in missing covers. */
    fun refreshPodcastLibrary() {
        if (podcastLibraryJob?.isActive == true) return
        podcastLibraryJob = viewModelScope.launch {
            _podcastLibrary.update { it.copy(refreshing = true) }
            val subs = prefs.podcastsFlow.first()
            val fresh = kotlinx.coroutines.withContext(Dispatchers.IO) {
                val gate = kotlinx.coroutines.sync.Semaphore(4)
                kotlinx.coroutines.coroutineScope {
                    subs.map { sub ->
                        async {
                            gate.acquire()
                            try {
                                val previous = _podcastLibrary.value.feeds[sub.feedUrl]
                                runCatching { pl.radiodrive.app.data.PodcastFeeds.fetch(sub, extras.value.prefsFor(sub.feedUrl), previous) }.getOrNull()?.let { feed ->
                                    val merged = feed.copy(subscription = pl.radiodrive.app.data.PodcastLibrary.mergeSubscription(sub, feed.subscription))
                                    pl.radiodrive.app.data.PodcastStore.saveFeed(app, merged)
                                    sub.feedUrl to merged
                                }
                            } finally {
                                gate.release()
                            }
                        }
                    }.awaitAll().filterNotNull().toMap()
                }
            }
            _podcastLibrary.update {
                it.copy(
                    feeds = it.feeds.filterKeys { k -> subs.any { s -> s.feedUrl == k } } + fresh,
                    refreshing = false,
                    lastRefreshMs = System.currentTimeMillis(),
                    failed = subs.map { s -> s.feedUrl }.filterNot { u -> fresh.containsKey(u) }.toSet()
                )
            }
            // Subscriptions added by link may have no cover or author yet: take them from the feed.
            if (fresh.values.any { f -> subs.any { it.feedUrl == f.subscription.feedUrl && (it.imageUrl.isBlank() || it.author.isBlank()) } }) {
                prefs.updatePodcasts { list ->
                    list.map { s -> fresh[s.feedUrl]?.let { pl.radiodrive.app.data.PodcastLibrary.mergeSubscription(s, it.subscription) } ?: s }
                }
            }
            autoQueueFavourites()
            pl.radiodrive.app.widget.NewEpisodesWidgetProvider.refresh(app)
            val failedTitles = subs.filterNot { fresh.containsKey(it.feedUrl) }.map { it.title }
            if (failedTitles.isNotEmpty()) {
                pl.radiodrive.app.util.AppLog.w("Podcasty", "Nie odświeżono ${failedTitles.size}/${subs.size}: " + failedTitles.take(10).joinToString(", "))
            }
            if (fresh.isEmpty() && subs.isNotEmpty()) showFeedback("Nie udało się odświeżyć podcastów. Sprawdź internet.")
        }
    }

    /** Favourite podcasts: puts their new episodes on "Do posłuchania". */
    private suspend fun autoQueueFavourites() {
        val subs = prefs.podcastsFlow.first()
        val feeds = _podcastLibrary.value.feeds
        val progress = podcastProgress.value
        val now = System.currentTimeMillis()
        if (pl.radiodrive.app.data.PodcastAutoQueue.apply(extras.value, subs, feeds, progress, now) === extras.value) return
        prefs.updateExtras { pl.radiodrive.app.data.PodcastAutoQueue.apply(it, subs, feeds, progress, now) }
    }

    fun setPodcastGroup(feedUrls: Set<String>, name: String) {
        viewModelScope.launch { prefs.updateExtras { pl.radiodrive.app.data.PodcastGroups.assign(it, feedUrls, name) } }
    }

    /** Group shown in the tab and in "Nowe" (null = all podcasts). */
    fun setPodcastGroupFilter(group: String?) = _podcastBrowse.update { it.copy(group = group, inboxFilter = null) }

    fun setPodcastLeveling(on: Boolean) {
        viewModelScope.launch { prefs.updateExtras { it.copy(podcastLeveling = on) } }
    }

    fun setPodcastForYou(on: Boolean) {
        viewModelScope.launch { prefs.updateExtras { it.copy(podcastForYou = on) } }
    }

    private fun rememberPodcastSearch(query: String, youTube: Boolean) {
        viewModelScope.launch { prefs.updateExtras { it.copy(podcastSearches = pl.radiodrive.app.data.PodcastSearchHistory.add(it.podcastSearches, query, youTube)) } }
    }

    fun clearPodcastSearches() {
        viewModelScope.launch { prefs.updateExtras { it.copy(podcastSearches = emptyList()) } }
    }

    /** Listening time per followed podcast, for "Dla Ciebie". */
    val podcastListened: StateFlow<Map<String, Long>> = combine(prefs.listeningTopsFlow, prefs.recentPlaysFlow) { tops, recent ->
        val measured = pl.radiodrive.app.data.ListeningStats.podcastTimes(tops).associate { it.feedUrl to it.ms }
        pl.radiodrive.app.data.PodcastRecommendations.listened(measured, recent)
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyMap())

    // ---------- bookmarks in episodes ----------

    val episodeBookmarks: StateFlow<List<pl.radiodrive.app.data.EpisodeBookmark>> = prefs.episodeBookmarksFlow
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    fun addEpisodeBookmark(note: String = "") = ensureServiceCommand { it.addEpisodeBookmark(note) }

    fun deleteEpisodeBookmark(id: Long) {
        viewModelScope.launch { prefs.updateEpisodeBookmarks { pl.radiodrive.app.data.EpisodeBookmarks.remove(it, id) } }
    }

    /** From the feed when it is known (so the rest of the queue follows), else just that episode. */
    fun playEpisodeBookmark(b: pl.radiodrive.app.data.EpisodeBookmark) {
        val feed = _podcastLibrary.value.feeds[b.feedUrl]
        val index = feed?.episodes?.indexOfFirst { it.audioUrl == b.audioUrl } ?: -1
        if (feed != null && index >= 0) playPodcastEpisodeAt(feed, index, b.positionMs) else playPodcastEpisodeAt(b.toFeed(), 0, b.positionMs)
    }

    fun subscribePodcast(sub: pl.radiodrive.app.data.PodcastSubscription) {
        viewModelScope.launch {
            prefs.updatePodcasts { list -> list.filterNot { it.feedUrl == sub.feedUrl } + sub }
            // Episodes already out count as seen: only later ones trigger a notification.
            val open = _podcastBrowse.value.feed?.takeIf { it.subscription.feedUrl == sub.feedUrl }
            if (open != null) {
                _podcastLibrary.update { it.copy(feeds = it.feeds + (sub.feedUrl to open)) }
                kotlinx.coroutines.withContext(Dispatchers.IO) { pl.radiodrive.app.data.PodcastStore.saveFeed(app, open) }
                val newest = pl.radiodrive.app.data.PodcastAutomation.newestPubDate(open.episodes, System.currentTimeMillis())
                prefs.updateExtras { it.copy(podcastLastSeenMs = it.podcastLastSeenMs + (sub.feedUrl to newest)) }
            }
        }
    }

    /** One podcast, keeping downloads and positions (in case it comes back); can be undone. */
    fun unsubscribePodcast(feedUrl: String) = unsubscribePodcasts(setOf(feedUrl), removeData = false)

    fun setPodcastPrefs(feedUrl: String, prefsValue: pl.radiodrive.app.data.PodcastPrefs) {
        val before = extras.value.prefsFor(feedUrl)
        viewModelScope.launch {
            prefs.updateExtras {
                it.withPrefs(feedUrl, prefsValue)
            }
            // Filters decide which episodes the feed holds: fetch it again with the new ones.
            if (before.ytVideos != prefsValue.ytVideos || before.ytLive != prefsValue.ytLive || before.ytShorts != prefsValue.ytShorts ||
                before.include != prefsValue.include || before.exclude != prefsValue.exclude
            ) {
                refreshOnePodcast(feedUrl, prefsValue)
            }
        }
    }

    private suspend fun refreshOnePodcast(feedUrl: String, prefsValue: pl.radiodrive.app.data.PodcastPrefs = extras.value.prefsFor(feedUrl)) {
        val sub = podcasts.value.firstOrNull { it.feedUrl == feedUrl }
            ?: _podcastBrowse.value.feed?.subscription?.takeIf { it.feedUrl == feedUrl }
            ?: return
        val feed = kotlinx.coroutines.withContext(Dispatchers.IO) {
            runCatching { pl.radiodrive.app.data.PodcastFeeds.fetch(sub, prefsValue, _podcastLibrary.value.feeds[feedUrl]) }.getOrNull()
        }
        if (feed == null) {
            showFeedback("Nie udało się odświeżyć „${sub.title}”.")
            _podcastLibrary.update { it.copy(failed = it.failed + feedUrl) }
            return
        }
        val merged = feed.copy(subscription = pl.radiodrive.app.data.PodcastLibrary.mergeSubscription(sub, feed.subscription))
        if (podcasts.value.any { it.feedUrl == feedUrl }) {
            kotlinx.coroutines.withContext(Dispatchers.IO) { pl.radiodrive.app.data.PodcastStore.saveFeed(app, merged) }
            _podcastLibrary.update { it.copy(feeds = it.feeds + (feedUrl to merged), failed = it.failed - feedUrl) }
        }
        _podcastBrowse.update { b -> if (b.feed?.subscription?.feedUrl == feedUrl) b.copy(feed = merged) else b }
    }

    fun refreshPodcast(feedUrl: String) {
        viewModelScope.launch { refreshOnePodcast(feedUrl) }
    }

    // ---------- "Zarządzaj" ----------

    fun setPodcastSort(mode: String) {
        if (mode !in pl.radiodrive.app.data.PodcastLibrary.SORT_MODES) return
        viewModelScope.launch { prefs.updateExtras { it.copy(podcastSort = mode) } }
    }

    fun movePodcast(feedUrl: String, delta: Int) {
        viewModelScope.launch {
            prefs.updatePodcasts { pl.radiodrive.app.data.PodcastLibrary.move(it, feedUrl, delta) }
            if (extras.value.podcastSort != pl.radiodrive.app.data.PodcastLibrary.SORT_CUSTOM) {
                prefs.updateExtras { it.copy(podcastSort = pl.radiodrive.app.data.PodcastLibrary.SORT_CUSTOM) }
            }
        }
    }

    private val _podcastRemoval = MutableStateFlow<pl.radiodrive.app.data.PodcastRemoval?>(null)
    val podcastRemoval: StateFlow<pl.radiodrive.app.data.PodcastRemoval?> = _podcastRemoval.asStateFlow()
    private var removalJob: Job? = null
    private var removalSnapshot: List<pl.radiodrive.app.data.PodcastSubscription>? = null
    private var removalCleanup: (suspend () -> Unit)? = null

    /**
     * Unsubscribes now; the rest (cached episodes, settings and, with [removeData], downloads and
     * listening positions) is cleared after a few seconds unless "Cofnij" is tapped.
     */
    fun unsubscribePodcasts(feedUrls: Set<String>, removeData: Boolean) {
        if (feedUrls.isEmpty()) return
        commitPendingRemoval()
        val before = podcasts.value
        val removed = before.filter { it.feedUrl in feedUrls }
        if (removed.isEmpty()) return
        val feedsSnapshot = _podcastLibrary.value.feeds.filterKeys { it in feedUrls }
        removalSnapshot = before
        val cleanup: suspend () -> Unit = {
            prefs.updateExtras {
                it.copy(
                    podcastLastSeenMs = it.podcastLastSeenMs - feedUrls,
                    podcastPrefs = it.podcastPrefs - feedUrls,
                    podcastQueue = if (removeData) it.podcastQueue.filterNot { q -> q.subscription.feedUrl in feedUrls } else it.podcastQueue
                )
            }
            kotlinx.coroutines.withContext(Dispatchers.IO) {
                feedUrls.forEach { url ->
                    val feed = feedsSnapshot[url] ?: pl.radiodrive.app.data.PodcastStore.loadFeed(app, url)
                    if (removeData && feed != null) {
                        feed.episodes.forEach { ep -> pl.radiodrive.app.data.PodcastStore.deleteDownload(app, ep.audioUrl) }
                        prefs.removePodcastProgress(feed.episodes.map { it.audioUrl })
                    }
                    pl.radiodrive.app.data.PodcastStore.deleteFeed(app, url)
                }
            }
        }
        removalCleanup = cleanup
        _podcastRemoval.value = pl.radiodrive.app.data.PodcastRemoval(removed.map { it.title }, removeData)
        viewModelScope.launch {
            prefs.updatePodcasts { list -> list.filterNot { it.feedUrl in feedUrls } }
            _podcastLibrary.update { it.copy(feeds = it.feeds - feedUrls, failed = it.failed - feedUrls) }
        }
        // The app scope: the cleanup must finish even if the screen goes away meanwhile.
        removalJob = app.applicationScope.launch {
            kotlinx.coroutines.delay(UNDO_WINDOW_MS)
            commitPendingRemoval()
        }
    }

    fun undoPodcastRemoval() {
        val snapshot = removalSnapshot ?: return
        removalJob?.cancel()
        removalJob = null
        removalCleanup = null
        removalSnapshot = null
        _podcastRemoval.value = null
        viewModelScope.launch {
            // Back in their old places; anything subscribed meanwhile stays at the end.
            prefs.updatePodcasts { now -> snapshot + now.filterNot { n -> snapshot.any { it.feedUrl == n.feedUrl } } }
            loadPodcastLibrary()
        }
    }

    private fun commitPendingRemoval() {
        val cleanup = removalCleanup ?: return
        removalCleanup = null
        removalSnapshot = null
        removalJob?.cancel()
        removalJob = null
        _podcastRemoval.value = null
        app.applicationScope.launch { quietly { cleanup() } }
    }

    fun markPodcastPlayed(feedUrl: String) {
        val feed = _podcastLibrary.value.feeds[feedUrl] ?: return
        viewModelScope.launch {
            prefs.setPodcastProgressAll(feed.episodes.associate { it.audioUrl to pl.radiodrive.app.data.PodcastCodec.FINISHED })
            showFeedback("Oznaczono ${feed.episodes.size} odcinków jako wysłuchane.")
        }
    }

    fun deletePodcastDownloads(feedUrl: String) {
        val feed = _podcastLibrary.value.feeds[feedUrl] ?: return
        viewModelScope.launch {
            kotlinx.coroutines.withContext(Dispatchers.IO) {
                feed.episodes.forEach { pl.radiodrive.app.data.PodcastStore.deleteDownload(app, it.audioUrl) }
            }
            showFeedback("Usunięto pobrane odcinki „${feed.subscription.title}”.")
        }
    }

    /** Bytes of downloaded episodes per podcast, for the "Zarządzaj" list. */
    suspend fun podcastDownloadSizes(): Map<String, Long> = kotlinx.coroutines.withContext(Dispatchers.IO) {
        _podcastLibrary.value.feeds.mapValues { (_, feed) ->
            feed.episodes.sumOf { pl.radiodrive.app.data.PodcastStore.downloadedFile(app, it.audioUrl)?.length() ?: 0L }
        }
    }

    // ---------- YouTube subscriptions (Google Takeout) ----------

    private val _youTubeSubs = MutableStateFlow(pl.radiodrive.app.data.YouTubeSubsImportState())
    val youTubeSubs: StateFlow<pl.radiodrive.app.data.YouTubeSubsImportState> = _youTubeSubs.asStateFlow()
    private var youTubeSubsJob: Job? = null

    fun loadYouTubeSubscriptions(uri: Uri) {
        youTubeSubsJob?.cancel()
        _youTubeSubs.value = pl.radiodrive.app.data.YouTubeSubsImportState(loading = true)
        youTubeSubsJob = viewModelScope.launch {
            _youTubeSubs.value = runCatching {
                val text = kotlinx.coroutines.withContext(Dispatchers.IO) {
                    app.contentResolver.openInputStream(uri)?.use { input ->
                        val bytes = input.readBytes()
                        require(bytes.size <= 4 * 1024 * 1024) { "plik jest za duży" }
                        String(bytes, Charsets.UTF_8)
                    } ?: error("brak dostępu do pliku")
                }
                val rows = pl.radiodrive.app.data.YouTubeSubscriptionsImport.parseCsv(text)
                require(rows.isNotEmpty()) { "to nie jest plik subscriptions.csv z YouTube" }
                pl.radiodrive.app.data.YouTubeSubsImportState(rows = rows)
            }.getOrElse { pl.radiodrive.app.data.YouTubeSubsImportState(error = "Nie udało się wczytać: ${it.localizedMessage ?: "błąd"}") }
        }
    }

    /** For each channel, looks for the creator's audio podcast (same name) in Apple's directory. */
    fun checkYouTubeSubscriptionsRss() {
        val rows = _youTubeSubs.value.rows.take(MAX_RSS_CHECKS)
        if (rows.isEmpty() || _youTubeSubs.value.checking) return
        youTubeSubsJob?.cancel()
        _youTubeSubs.update { it.copy(checking = true, checked = 0) }
        youTubeSubsJob = viewModelScope.launch {
            for ((i, row) in rows.withIndex()) {
                val match = kotlinx.coroutines.withContext(Dispatchers.IO) {
                    val key = pl.radiodrive.app.data.YouTubeChannels.nameKey(row.title)
                    runCatching { pl.radiodrive.app.data.PodcastClient.search(row.title) }.getOrDefault(emptyList())
                        .firstOrNull { pl.radiodrive.app.data.YouTubeChannels.nameKey(it.title) == key || pl.radiodrive.app.data.YouTubeChannels.nameKey(it.author) == key }
                }
                _youTubeSubs.update { s -> s.copy(checked = i + 1, rss = if (match != null) s.rss + (row.channelId to match) else s.rss) }
                kotlinx.coroutines.delay(300) // Apple's directory refuses rapid-fire searches
            }
            _youTubeSubs.update { it.copy(checking = false) }
        }
    }

    /** Subscribes the chosen channels: the audio podcast (RSS) where [preferRss] has it, else YouTube. */
    fun addYouTubeChannels(selected: Set<String>, preferRss: Set<String>) {
        val state = _youTubeSubs.value
        val subs = state.rows.filter { it.channelId in selected }.map { row ->
            state.rss[row.channelId]?.takeIf { row.channelId in preferRss }
                ?: pl.radiodrive.app.data.PodcastSubscription(row.feedUrl, row.title, "YouTube", "")
        }
        if (subs.isEmpty()) return
        viewModelScope.launch {
            prefs.updatePodcasts { list -> list + subs.filterNot { s -> list.any { it.feedUrl == s.feedUrl } }.distinctBy { it.feedUrl } }
            _youTubeSubs.value = pl.radiodrive.app.data.YouTubeSubsImportState()
            showFeedback("Dodano ${subs.size} do Twoich podcastów. Pobieram odcinki…")
            refreshPodcastLibrary()
        }
    }

    // ---------- YouTube account (Google sign-in, read-only subscriptions) ----------

    /** New subscriptions found by the weekly check, offered in the Podcasts tab. */
    private val _ytNewChannels = MutableStateFlow<List<pl.radiodrive.app.data.YouTubeChannelRow>>(emptyList())
    val ytNewChannels: StateFlow<List<pl.radiodrive.app.data.YouTubeChannelRow>> = _ytNewChannels.asStateFlow()

    fun youTubeCheckDue(nowMs: Long = System.currentTimeMillis()): Boolean =
        extras.value.ytConnected && nowMs - extras.value.ytLastCheckMs > YT_CHECK_INTERVAL_MS

    fun onYouTubeLoginStarted() {
        _youTubeSubs.value = pl.radiodrive.app.data.YouTubeSubsImportState(loading = true, fromAccount = true)
    }

    /** Google sign-in did not give access (cancelled, no Play services, app not registered yet). */
    fun onYouTubeLoginFailed(message: String) {
        _youTubeSubs.value = pl.radiodrive.app.data.YouTubeSubsImportState(error = message)
    }

    /**
     * With a fresh access token: [interactive] shows the whole list to choose from; the weekly
     * silent check only remembers channels subscribed on YouTube since the last check.
     */
    fun onYouTubeAccessToken(token: String, interactive: Boolean) {
        viewModelScope.launch {
            val result = kotlinx.coroutines.withContext(Dispatchers.IO) {
                runCatching { pl.radiodrive.app.data.YouTubeApi.fetchSubscriptions(token) }
            }
            val rows = result.getOrElse { e ->
                if (interactive) {
                    _youTubeSubs.value = pl.radiodrive.app.data.YouTubeSubsImportState(
                        error = if (e is pl.radiodrive.app.data.YouTubeApi.NotAuthorized) "YouTube nie dał dostępu do listy subskrypcji. Spróbuj zalogować się ponownie."
                        else "Nie udało się pobrać subskrypcji: ${e.localizedMessage ?: "błąd"}"
                    )
                }
                return@launch
            }
            val known = extras.value.ytKnownChannels.toSet()
            val subscribed = prefs.podcastsFlow.first().map { it.feedUrl }.toSet()
            prefs.updateExtras {
                it.copy(ytConnected = true, ytKnownChannels = rows.map { r -> r.channelId }, ytLastCheckMs = System.currentTimeMillis())
            }
            if (interactive) {
                _youTubeSubs.value = pl.radiodrive.app.data.YouTubeSubsImportState(
                    rows = rows,
                    fromAccount = true,
                    error = if (rows.isEmpty()) "Na tym koncie YouTube nie ma subskrypcji." else ""
                )
            } else if (known.isNotEmpty()) {
                _ytNewChannels.value = rows.filter { it.channelId !in known && it.feedUrl !in subscribed }
            }
        }
    }

    /** "Nowe subskrypcje na YouTube": the channel picker with just the new ones, ticked. */
    fun reviewNewYouTubeChannels() {
        val rows = _ytNewChannels.value
        _ytNewChannels.value = emptyList()
        if (rows.isEmpty()) return
        _youTubeSubs.value = pl.radiodrive.app.data.YouTubeSubsImportState(rows = rows, fromAccount = true, preselected = rows.map { it.channelId }.toSet())
    }

    fun dismissNewYouTubeChannels() {
        _ytNewChannels.value = emptyList()
    }

    /** Forgets the connection in the app (access itself is removed in the Google account settings). */
    fun disconnectYouTube() {
        viewModelScope.launch {
            prefs.updateExtras { it.copy(ytConnected = false, ytKnownChannels = emptyList(), ytLastCheckMs = 0L) }
            _ytNewChannels.value = emptyList()
            showFeedback("Odłączono konto YouTube od aplikacji.")
        }
    }

    fun clearYouTubeSubscriptions() {
        youTubeSubsJob?.cancel()
        _youTubeSubs.value = pl.radiodrive.app.data.YouTubeSubsImportState()
    }

    fun exportOpml(uri: Uri) {
        viewModelScope.launch {
            _userFeedback.value = runCatching {
                val now = java.text.SimpleDateFormat("EEE, dd MMM yyyy HH:mm:ss Z", java.util.Locale.US).format(java.util.Date())
                val text = pl.radiodrive.app.data.Opml.export(podcasts.value, now)
                kotlinx.coroutines.withContext(Dispatchers.IO) {
                    app.contentResolver.openOutputStream(uri, "wt")?.use { it.write(text.toByteArray(Charsets.UTF_8)) }
                        ?: error("brak dostępu do pliku")
                }
                "Zapisano ${podcasts.value.size} podcastów do pliku OPML."
            }.getOrElse { "Nie udało się zapisać OPML: ${it.localizedMessage ?: "błąd"}" }
        }
    }

    fun importOpml(uri: Uri) {
        viewModelScope.launch {
            _userFeedback.value = runCatching {
                val bytes = kotlinx.coroutines.withContext(Dispatchers.IO) {
                    app.contentResolver.openInputStream(uri)?.use { input ->
                        input.readBytes().also { require(it.size <= 4 * 1024 * 1024) { "plik jest za duży" } }
                    } ?: error("brak dostępu do pliku")
                }
                val found = pl.radiodrive.app.data.Opml.parse(bytes)
                require(found.isNotEmpty()) { "w pliku nie ma adresów podcastów" }
                val existing = podcasts.value.map { it.feedUrl }.toSet()
                val added = found.filterNot { it.feedUrl in existing }
                prefs.updatePodcasts { list -> list + added.filterNot { a -> list.any { it.feedUrl == a.feedUrl } } }
                if (added.isNotEmpty()) refreshPodcastLibrary()
                if (added.isEmpty()) "Wszystkie podcasty z pliku już subskrybujesz."
                else "Dodano ${added.size} podcastów z pliku OPML."
            }.getOrElse { "Import OPML nieudany: ${it.localizedMessage ?: "błąd"}" }
        }
    }

    fun setPodcastNotify(enabled: Boolean) {
        viewModelScope.launch { prefs.updateExtras { it.copy(podcastNotify = enabled) } }
    }

    fun setPodcastAutoDownload(enabled: Boolean, count: Int) {
        viewModelScope.launch {
            prefs.updateExtras { it.copy(podcastAutoDownload = enabled, podcastAutoDownloadCount = count.coerceIn(1, 10)) }
            quietly { pl.radiodrive.app.work.PodcastWorker.runSoon(app) }
            _userFeedback.value = if (enabled) {
                "Nowe odcinki będą pobierane przez Wi‑Fi (do $count na podcast)."
            } else {
                "Automatyczne pobieranie wyłączone — pobrane pliki zostaną usunięte."
            }
        }
    }

    fun markPodcastEpisodePlayed(audioUrl: String, played: Boolean) {
        viewModelScope.launch {
            if (played) {
                prefs.finishPodcastEpisode(audioUrl)
                // A finished episode frees its space at once (unless it is the one playing).
                if (PlaybackEngineBridge.snapshot.value.currentTrack?.uriString != audioUrl) {
                    kotlinx.coroutines.withContext(Dispatchers.IO) { pl.radiodrive.app.data.PodcastStore.deleteDownload(app, audioUrl) }
                }
            } else {
                prefs.setPodcastProgress(audioUrl, 0L)
            }
        }
    }

    // ---------- chapters ----------

    fun loadPodcastChapters(ep: pl.radiodrive.app.data.PodcastEpisode) {
        val st = _podcastBrowse.value
        if (ep.audioUrl in st.chapters || ep.audioUrl in st.loadingChapters) return
        if (ep.chapters.isNotEmpty() || ep.chaptersUrl.isBlank()) {
            _podcastBrowse.update { it.copy(chapters = it.chapters + (ep.audioUrl to ep.chapters)) }
            return
        }
        _podcastBrowse.update { it.copy(loadingChapters = it.loadingChapters + ep.audioUrl) }
        viewModelScope.launch {
            val list = kotlinx.coroutines.withContext(Dispatchers.IO) {
                runCatching { pl.radiodrive.app.data.PodcastClient.fetchChapters(ep.chaptersUrl) }.getOrDefault(emptyList())
            }
            _podcastBrowse.update { it.copy(chapters = it.chapters + (ep.audioUrl to list), loadingChapters = it.loadingChapters - ep.audioUrl) }
        }
    }

    // ---------- directory ----------

    fun browsePodcastCategory(index: Int) {
        val cat = pl.radiodrive.app.data.PodcastDirectory.categories.getOrNull(index) ?: return
        podcastJob?.cancel()
        _podcastBrowse.update { it.copy(directoryIndex = index, directoryLoading = true, directory = emptyList(), message = null) }
        podcastJob = viewModelScope.launch {
            val result = kotlinx.coroutines.withContext(Dispatchers.IO) {
                runCatching { pl.radiodrive.app.data.PodcastClient.topChart(cat.genreId) }
            }
            _podcastBrowse.update {
                it.copy(
                    directoryLoading = false,
                    directory = result.getOrDefault(emptyList()),
                    message = when {
                        result.isFailure -> "Brak połączenia z katalogiem podcastów."
                        result.getOrNull().isNullOrEmpty() -> "Katalog nie zwrócił podcastów w tej kategorii."
                        else -> null
                    }
                )
            }
        }
    }

    fun closePodcastDirectory() = _podcastBrowse.update { it.copy(directoryIndex = -1, directory = emptyList(), directoryLoading = false) }

    // ---------- "Do posłuchania" ----------

    fun togglePodcastQueue(sub: pl.radiodrive.app.data.PodcastSubscription, ep: pl.radiodrive.app.data.PodcastEpisode) {
        viewModelScope.launch {
            val queued = pl.radiodrive.app.data.PodcastQueue.contains(extras.value.podcastQueue, ep.audioUrl)
            prefs.updateExtras { it.copy(podcastQueue = pl.radiodrive.app.data.PodcastQueue.toggle(it.podcastQueue, pl.radiodrive.app.data.QueuedEpisode(sub, ep))) }
            showFeedback(if (queued) "Usunięto z listy „Do posłuchania”." else "Dodano do listy „Do posłuchania”.")
            if (!queued && extras.value.podcastAutoDownload) quietly { pl.radiodrive.app.work.PodcastWorker.runSoon(app) }
        }
    }

    // ---------- "Nowe" inbox ----------

    /** Every subscription, however it was added (search, OPML, YouTube), gets the date its "new" starts from. */
    private fun observePodcastStartDates() {
        viewModelScope.launch {
            prefs.podcastsFlow.collect { subs ->
                val now = System.currentTimeMillis()
                val current = prefs.extrasFlow.first()
                if (pl.radiodrive.app.data.PodcastInbox.withStartDates(current, subs, now) !== current) {
                    prefs.updateExtras { pl.radiodrive.app.data.PodcastInbox.withStartDates(it, subs, now) }
                }
            }
        }
    }

    fun openPodcastInbox() {
        val lastVisit = extras.value.podcastLastVisitMs
        _podcastBrowse.update { it.copy(inboxOpen = true, inboxDividerMs = lastVisit) }
        viewModelScope.launch { prefs.updateExtras { it.copy(podcastLastVisitMs = System.currentTimeMillis()) } }
    }

    fun closePodcastInbox() = _podcastBrowse.update { it.copy(inboxOpen = false, inboxFilter = null) }

    fun setPodcastInboxView(inProgress: Boolean, byPodcast: Boolean) =
        _podcastBrowse.update { it.copy(inboxInProgress = inProgress, inboxByPodcast = byPodcast) }

    fun setPodcastInboxFilter(feedUrl: String?) = _podcastBrowse.update { it.copy(inboxFilter = feedUrl) }

    private val _podcastUndo = MutableStateFlow<String?>(null)
    /** Label of the inbox action that "Cofnij" can still take back. */
    val podcastUndo: StateFlow<String?> = _podcastUndo.asStateFlow()
    private var podcastUndoAction: (suspend () -> Unit)? = null
    private var podcastUndoJob: Job? = null

    private fun offerPodcastUndo(label: String, undo: suspend () -> Unit) {
        podcastUndoJob?.cancel()
        podcastUndoAction = undo
        _podcastUndo.value = label
        podcastUndoJob = viewModelScope.launch {
            kotlinx.coroutines.delay(UNDO_WINDOW_MS)
            _podcastUndo.value = null
            podcastUndoAction = null
        }
    }

    fun undoPodcastAction() {
        val action = podcastUndoAction ?: return
        podcastUndoJob?.cancel()
        podcastUndoAction = null
        _podcastUndo.value = null
        viewModelScope.launch { action() }
    }

    private fun countLabel(n: Int, one: String, few: String, many: String): String = when {
        n == 1 -> "1 $one"
        n % 10 in 2..4 && n % 100 !in 12..14 -> "$n $few"
        else -> "$n $many"
    }

    /** Marks episodes played (inbox swipe or "all"); "Cofnij" restores their old positions. */
    fun markPodcastEpisodesPlayed(audioUrls: List<String>) {
        if (audioUrls.isEmpty()) return
        val before = podcastProgress.value.filterKeys { it in audioUrls }
        viewModelScope.launch {
            prefs.setPodcastProgressAll(audioUrls.associateWith { pl.radiodrive.app.data.PodcastCodec.FINISHED })
            offerPodcastUndo("Wysłuchane: ${countLabel(audioUrls.size, "odcinek", "odcinki", "odcinków")}") {
                prefs.removePodcastProgress(audioUrls.filterNot { it in before })
                prefs.setPodcastProgressAll(before)
            }
        }
    }

    /** "Pomiń": out of the inbox without marking anything played. */
    fun dismissPodcastEpisodes(audioUrls: List<String>) {
        if (audioUrls.isEmpty()) return
        viewModelScope.launch {
            prefs.updateExtras { it.copy(podcastDismissed = pl.radiodrive.app.data.PodcastInbox.dismiss(it.podcastDismissed, audioUrls)) }
            offerPodcastUndo("Pominięte: ${countLabel(audioUrls.size, "odcinek", "odcinki", "odcinków")}") {
                prefs.updateExtras { it.copy(podcastDismissed = it.podcastDismissed.filterNot { u -> u in audioUrls }) }
            }
        }
    }

    /** Adds episodes to "Do posłuchania" (swipe or "all"); "Cofnij" takes them off again. */
    fun queuePodcastEpisodes(items: List<pl.radiodrive.app.data.FeedEpisode>) {
        if (items.isEmpty()) return
        val urls = items.map { it.episode.audioUrl }
        viewModelScope.launch {
            prefs.updateExtras { e ->
                e.copy(podcastQueue = items.fold(e.podcastQueue) { q, fe -> pl.radiodrive.app.data.PodcastQueue.add(q, pl.radiodrive.app.data.QueuedEpisode(fe.subscription, fe.episode)) })
            }
            offerPodcastUndo("Do posłuchania: ${countLabel(urls.size, "odcinek", "odcinki", "odcinków")}") {
                prefs.updateExtras { e -> e.copy(podcastQueue = e.podcastQueue.filterNot { it.audioUrl in urls }) }
            }
            if (extras.value.podcastAutoDownload) quietly { pl.radiodrive.app.work.PodcastWorker.runSoon(app) }
        }
    }

    fun downloadPodcastEpisode(audioUrl: String) {
        if (!pl.radiodrive.app.data.PodcastCodec.isHttpUrl(audioUrl)) {
            showFeedback("Odcinków z YouTube nie da się pobrać – grają tylko na żywo.")
            return
        }
        showFeedback("Pobieram odcinek…")
        app.applicationScope.launch {
            val ok = runCatching { pl.radiodrive.app.data.PodcastStore.download(app, audioUrl) }.getOrDefault(false)
            showFeedback(if (ok) "Odcinek pobrany – zagra bez internetu." else "Nie udało się pobrać odcinka.")
        }
    }

    fun setPodcastAutoHideDays(days: Int) {
        if (days !in pl.radiodrive.app.data.PodcastInbox.AUTO_HIDE_CHOICES) return
        viewModelScope.launch { prefs.updateExtras { it.copy(podcastAutoHideDays = days) } }
    }

    fun setPodcastContinueQueue(enabled: Boolean) {
        viewModelScope.launch { prefs.updateExtras { it.copy(podcastContinueQueue = enabled) } }
    }

    fun setYouTubeApiKey(key: String) {
        viewModelScope.launch { prefs.updateExtras { it.copy(youtubeApiKey = key.trim()) } }
    }

    // ---------- YouTube search (videos and channels) ----------

    private var youTubeSearchJob: kotlinx.coroutines.Job? = null

    fun searchYouTube(query: String) {
        val q = query.trim()
        if (q.length < 2) return
        rememberPodcastSearch(q, youTube = true)
        youTubeSearchJob?.cancel()
        _podcastBrowse.update { it.copy(ytSearching = true, message = null) }
        youTubeSearchJob = viewModelScope.launch {
            val key = extras.value.youtubeApiKey.ifBlank { pl.radiodrive.app.BuildConfig.YOUTUBE_API_KEY }
            val found = kotlinx.coroutines.withContext(Dispatchers.IO) {
                runCatching {
                    pl.radiodrive.app.data.YouTubeSearch.search(q, key) { pl.radiodrive.app.util.AppLog.w("YouTubeSearch", it) }
                }.getOrNull()
            }
            pl.radiodrive.app.util.AppLog.i(
                "YouTubeSearch",
                "„$q”: " + if (found == null) "błąd" else "${found.channels.size} kanałów, ${found.videos.size} filmów (${found.source})"
            )
            _podcastBrowse.update {
                it.copy(
                    ytSearching = false,
                    ytResults = found?.takeUnless { r -> r.isEmpty },
                    message = when {
                        found == null -> "Nie udało się połączyć z YouTube."
                        found.isEmpty -> "YouTube nic nie znalazł (albo poprosił o potwierdzenie, że nie jesteś robotem – spróbuj za chwilę)."
                        else -> null
                    }
                )
            }
        }
    }

    fun setSponsorBlock(enabled: Boolean, categories: List<String>) {
        viewModelScope.launch { prefs.updateExtras { it.copy(sponsorBlock = enabled, sponsorBlockCategories = categories) } }
    }

    fun setPodcastDigest(enabled: Boolean) {
        viewModelScope.launch { prefs.updateExtras { it.copy(podcastDigest = enabled) } }
    }

    fun movePodcastQueue(audioUrl: String, delta: Int) {
        viewModelScope.launch { prefs.updateExtras { it.copy(podcastQueue = pl.radiodrive.app.data.PodcastQueue.move(it.podcastQueue, audioUrl, delta)) } }
    }

    fun removeFromPodcastQueue(audioUrl: String) {
        viewModelScope.launch { prefs.updateExtras { it.copy(podcastQueue = pl.radiodrive.app.data.PodcastQueue.remove(it.podcastQueue, audioUrl)) } }
    }

    /** Plays the list from [index]; each episode resumes where it was left. */
    fun playPodcastQueue(index: Int) {
        val queue = pl.radiodrive.app.data.PodcastQueue.withoutFinished(extras.value.podcastQueue, podcastProgress.value)
        val item = queue.getOrNull(index) ?: return
        val tracks = queue.map { pl.radiodrive.app.data.PodcastCodec.toTrack(it.subscription, it.episode) }
        playOfflineQueue("Do posłuchania", tracks, index, podcastStartMs(item.subscription.feedUrl, item.episode, null))
    }

    // ---------- progress sync ----------

    private var lastSyncStartMs = 0L

    fun setSyncFile(uri: android.net.Uri) {
        quietly {
            app.contentResolver.takePersistableUriPermission(
                uri,
                android.content.Intent.FLAG_GRANT_READ_URI_PERMISSION or android.content.Intent.FLAG_GRANT_WRITE_URI_PERMISSION
            )
        }
        viewModelScope.launch {
            prefs.updateExtras { it.copy(syncUri = uri.toString(), lastSyncResult = "") }
            syncProgressNow()
        }
    }

    fun setSyncAuto(enabled: Boolean) {
        viewModelScope.launch { prefs.updateExtras { it.copy(syncAuto = enabled) } }
    }

    fun disconnectSync() {
        viewModelScope.launch {
            val old = extras.value.syncUri
            if (old.isNotBlank()) quietly {
                app.contentResolver.releasePersistableUriPermission(
                    old.toUri(),
                    android.content.Intent.FLAG_GRANT_READ_URI_PERMISSION or android.content.Intent.FLAG_GRANT_WRITE_URI_PERMISSION
                )
            }
            prefs.updateExtras { it.copy(syncUri = "", lastSyncMs = 0L, lastSyncResult = "") }
        }
    }

    /** Manual sync shows the result; the automatic one (app start / leaving the app) stays quiet unless it changed something. */
    fun syncProgressNow(silent: Boolean = false) {
        val now = System.currentTimeMillis()
        if (silent && now - lastSyncStartMs < 15_000L) return
        lastSyncStartMs = now
        app.applicationScope.launch {
            val ex = prefs.extrasFlow.first()
            if (ex.syncUri.isBlank() || (silent && !ex.syncAuto)) return@launch
            val result = runCatching {
                pl.radiodrive.app.data.ProgressSync.run(app, prefs, db, ex.syncUri.toUri())
            }
            val message = result.fold(
                onSuccess = { it.first },
                onFailure = { "Błąd synchronizacji: ${it.message ?: it.javaClass.simpleName}" }
            )
            prefs.updateExtras { it.copy(lastSyncMs = System.currentTimeMillis(), lastSyncResult = message) }
            val changes = result.getOrNull()?.second
            if (changes != null && changes.books.isNotEmpty()) {
                kotlinx.coroutines.withContext(Dispatchers.IO) { reloadAudiobooksFromDb() }
            }
            if (!silent || (changes != null && !changes.isEmpty)) PlaybackEngineBridge.postUserMessage(message)
        }
    }

    /** Queues the feed's episodes (newest first) and starts [index] where it was left off. */
    /** An announced premiere or live stream cannot be played yet: say when it starts. */
    private fun refuseUpcoming(ep: pl.radiodrive.app.data.PodcastEpisode): Boolean {
        val now = System.currentTimeMillis()
        if (!ep.isUpcoming(now)) return false
        showFeedback(pl.radiodrive.app.data.PodcastCodec.upcomingLabel(ep.scheduledMs, now).let { "„${ep.title}” – $it." })
        return true
    }

    fun playPodcastEpisode(feed: pl.radiodrive.app.data.PodcastFeed, index: Int) {
        val ep = feed.episodes.getOrNull(index) ?: return
        if (refuseUpcoming(ep)) return
        val (tracks, start) = podcastPlayOrder(feed, index)
        playOfflineQueue(feed.subscription.title, tracks, start, podcastStartMs(feed.subscription.feedUrl, ep, null))
    }

    /** Starts an episode at a chapter. */
    fun playPodcastEpisodeAt(feed: pl.radiodrive.app.data.PodcastFeed, index: Int, positionMs: Long) {
        val ep = feed.episodes.getOrNull(index) ?: return
        if (refuseUpcoming(ep)) return
        val (tracks, start) = podcastPlayOrder(feed, index)
        playOfflineQueue(feed.subscription.title, tracks, start, podcastStartMs(feed.subscription.feedUrl, ep, positionMs))
    }

    /**
     * What plays after the chosen episode: "Do posłuchania" when that setting is on and the list
     * has something else in it, otherwise the podcast's own episodes around it.
     */
    private fun podcastPlayOrder(feed: pl.radiodrive.app.data.PodcastFeed, index: Int): Pair<List<OfflineTrack>, Int> {
        val ep = feed.episodes[index]
        if (extras.value.podcastContinueQueue) {
            val rest = pl.radiodrive.app.data.PodcastQueue.withoutFinished(extras.value.podcastQueue, podcastProgress.value)
                .filterNot { it.audioUrl == ep.audioUrl }
            if (rest.isNotEmpty()) {
                val first = pl.radiodrive.app.data.PodcastCodec.toTrack(feed.subscription, ep)
                return (listOf(first) + rest.map { pl.radiodrive.app.data.PodcastCodec.toTrack(it.subscription, it.episode) }) to 0
            }
        }
        return podcastQueueWindow(feed, index)
    }

    /** A tap on the "Nowe odcinki" widget: plays that episode from the saved feed. */
    fun playNewEpisode(feedUrl: String, audioUrl: String) {
        viewModelScope.launch {
            val feed = _podcastLibrary.value.feeds[feedUrl]
                ?: kotlinx.coroutines.withContext(Dispatchers.IO) { pl.radiodrive.app.data.PodcastStore.loadFeed(app, feedUrl) }
            val sub = prefs.podcastsFlow.first().firstOrNull { it.feedUrl == feedUrl }
            if (feed == null) {
                showFeedback("Nie znaleziono odcinka – odśwież podcasty.")
                return@launch
            }
            val merged = if (sub != null) feed.copy(subscription = pl.radiodrive.app.data.PodcastLibrary.mergeSubscription(sub, feed.subscription)) else feed
            val index = merged.episodes.indexOfFirst { it.audioUrl == audioUrl }
            if (index < 0) showFeedback("Nie znaleziono odcinka – odśwież podcasty.") else playPodcastEpisode(merged, index)
        }
    }

    /** Episodes of different podcasts as one queue ("Dojazd" set); each resumes where it was left. */
    fun playPodcastSet(items: List<pl.radiodrive.app.data.FeedEpisode>, title: String) {
        val playable = items.filterNot { it.episode.isUpcoming(System.currentTimeMillis()) }
        val first = playable.firstOrNull() ?: return
        val tracks = playable.map { pl.radiodrive.app.data.PodcastCodec.toTrack(it.subscription, it.episode) }
        playOfflineQueue(title, tracks, 0, podcastStartMs(first.subscription.feedUrl, first.episode, null))
    }

    /** A feed can hold up to 1000 episodes: the player queue gets the ones around the chosen one. */
    private fun podcastQueueWindow(feed: pl.radiodrive.app.data.PodcastFeed, index: Int): Pair<List<OfflineTrack>, Int> {
        val from = (index - 20).coerceAtLeast(0)
        val to = (index + 100).coerceAtMost(feed.episodes.size)
        val tracks = feed.episodes.subList(from, to).map { pl.radiodrive.app.data.PodcastCodec.toTrack(feed.subscription, it) }
        return tracks to (index - from)
    }

    private fun podcastStartMs(feedUrl: String, ep: pl.radiodrive.app.data.PodcastEpisode, explicitMs: Long?): Long {
        if (explicitMs != null) return explicitMs.coerceAtLeast(0L)
        val stored = podcastProgress.value[ep.audioUrl] ?: 0L
        val resume = if (stored > 0L) (stored - 5_000L).coerceAtLeast(0L) else 0L
        val skipIntro = extras.value.prefsFor(feedUrl).skipIntroSec
        return pl.radiodrive.app.data.PodcastAutomation.startPositionMs(resume, skipIntro, ep.durationMs)
    }

    val alarm: StateFlow<pl.radiodrive.app.alarm.AlarmConfig> = prefs.alarmFlow
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), pl.radiodrive.app.alarm.AlarmConfig())

    fun saveRecordingSchedule(schedule: pl.radiodrive.app.alarm.RecordingSchedule) {
        viewModelScope.launch {
            prefs.updateExtras { ex ->
                val exists = ex.recordings.any { it.id == schedule.id }
                ex.copy(recordings = if (exists) ex.recordings.map { if (it.id == schedule.id) schedule else it } else ex.recordings + schedule)
            }
            val next = pl.radiodrive.app.alarm.RecordingScheduler.apply(getApplication(), prefs.extrasFlow.first().recordings)
            if (next != null && schedule.enabled) {
                val label = java.text.SimpleDateFormat("EEEE d MMM, HH:mm", java.util.Locale.forLanguageTag("pl-PL")).format(java.util.Date(next))
                showFeedback("Najbliższe nagranie: $label")
            }
        }
    }

    fun deleteRecordingSchedule(id: String) {
        viewModelScope.launch {
            prefs.updateExtras { ex -> ex.copy(recordings = ex.recordings.filterNot { it.id == id }) }
            pl.radiodrive.app.alarm.RecordingScheduler.apply(getApplication(), prefs.extrasFlow.first().recordings)
        }
    }

    fun saveAlarm(config: pl.radiodrive.app.alarm.AlarmConfig) {
        viewModelScope.launch {
            prefs.setAlarm(config)
            pl.radiodrive.app.alarm.AlarmScheduler.apply(app, config)
            _userFeedback.value = if (config.enabled) {
                "Budzik: " + pl.radiodrive.app.ui.screens.alarmSummary(config)
            } else {
                "Budzik wyłączony."
            }
        }
    }

    /** Plays the alarm source right away (with fade-in) so the user can check volume and station. */
    fun testAlarm() {
        quietly {
            androidx.core.content.ContextCompat.startForegroundService(
                app,
                android.content.Intent(app, pl.radiodrive.app.audio.RadioMediaService::class.java)
                    .setAction(pl.radiodrive.app.alarm.AlarmScheduler.ACTION_ALARM_PLAY)
            )
        }
    }

    val playlists: StateFlow<List<pl.radiodrive.app.data.UserPlaylist>> = prefs.playlistsFlow
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    /** Read-only playlists computed from the library, play counts and favorites. */
    val smartPlaylists: StateFlow<List<pl.radiodrive.app.data.UserPlaylist>> = combine(
        _offlineFolders,
        prefs.listeningTopsFlow,
        prefs.settingsFlow.map { it.favoriteTrackUris }.distinctUntilChanged()
    ) { folders, tops, favs ->
        kotlinx.coroutines.withContext(Dispatchers.Default) {
            pl.radiodrive.app.data.SmartPlaylists.build(OfflineLibraryOrganizer.allTracks(folders), tops, favs.toSet())
        }
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    private fun findPlaylist(id: String) =
        playlists.value.firstOrNull { it.id == id } ?: smartPlaylists.value.firstOrNull { it.id == id }

    // ---------- global search ----------

    private val _globalQuery = MutableStateFlow("")
    val globalQuery: StateFlow<String> = _globalQuery.asStateFlow()
    private val _searchPodcastFeeds = MutableStateFlow<List<pl.radiodrive.app.data.PodcastFeed>>(emptyList())

    fun setGlobalQuery(query: String) {
        _globalQuery.value = query.take(120)
    }

    /** Loads cached podcast episodes from disk, so the search can match episode titles. */
    fun prepareGlobalSearch() {
        viewModelScope.launch {
            val subs = podcasts.value.ifEmpty { prefs.podcastsFlow.first() }
            _searchPodcastFeeds.value = kotlinx.coroutines.withContext(Dispatchers.IO) {
                subs.map { sub ->
                    pl.radiodrive.app.data.PodcastStore.loadFeed(app, sub.feedUrl)
                        ?.let { it.copy(subscription = sub) }
                        ?: pl.radiodrive.app.data.PodcastFeed(sub, emptyList())
                }
            }
        }
    }

    @OptIn(kotlinx.coroutines.FlowPreview::class)
    val globalResults: StateFlow<pl.radiodrive.app.data.GlobalSearchResults> = combine(
        _globalQuery.debounce(180),
        uiState.map { Triple(it.stations, it.audiobooks, it.offlineFolders) }.distinctUntilChanged(),
        combine(playlists, smartPlaylists) { u, sm -> sm + u },
        _searchPodcastFeeds
    ) { query, (stations, books, folders), allPlaylists, feeds ->
        kotlinx.coroutines.withContext(Dispatchers.Default) {
            pl.radiodrive.app.data.GlobalSearch.search(
                query,
                pl.radiodrive.app.data.GlobalSearchInput(
                    stations = stations,
                    tracks = OfflineLibraryOrganizer.allTracks(folders),
                    audiobooks = books,
                    playlists = allPlaylists,
                    podcasts = feeds
                )
            )
        }
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), pl.radiodrive.app.data.GlobalSearchResults())

    fun playBookmark(book: Audiobook, bookmark: pl.radiodrive.app.model.AudiobookBookmark) =
        playAudiobook(book, bookmark.chapterIndex, bookmark.positionMs, applyAutoRewind = false)

    private fun libraryTracks(): List<OfflineTrack> = OfflineLibraryOrganizer.allTracks(_offlineFolders.value)
    fun libraryTracksSnapshot(): List<OfflineTrack> = libraryTracks()

    /** Playlist entries resolved to playable library tracks (missing files are skipped). */
    fun resolvePlaylist(playlist: pl.radiodrive.app.data.UserPlaylist): List<OfflineTrack> =
        pl.radiodrive.app.data.PlaylistCodec.resolve(playlist.entries, libraryTracks())

    fun createPlaylist(name: String, initialTracks: List<OfflineTrack> = emptyList()) {
        val clean = name.trim().ifBlank { "Nowa playlista" }.take(80)
        val now = System.currentTimeMillis()
        viewModelScope.launch {
            prefs.updatePlaylists { list ->
                list + pl.radiodrive.app.data.UserPlaylist(
                    id = "pl_${now}_${(1000..9999).random()}",
                    name = clean,
                    entries = initialTracks.map { pl.radiodrive.app.data.PlaylistCodec.entryOf(it) },
                    createdAtMs = now,
                    updatedAtMs = now
                )
            }
            _userFeedback.value = if (initialTracks.isEmpty()) "Utworzono playlistę „$clean”."
            else "Utworzono „$clean” (${initialTracks.size} utw.)."
        }
    }

    fun addTracksToPlaylist(playlistId: String, tracks: List<OfflineTrack>) {
        if (tracks.isEmpty()) return
        viewModelScope.launch {
            var name = ""
            prefs.updatePlaylists { list ->
                list.map { p ->
                    if (p.id != playlistId) p else {
                        name = p.name
                        p.copy(
                            entries = (p.entries + tracks.map { pl.radiodrive.app.data.PlaylistCodec.entryOf(it) })
                                .take(pl.radiodrive.app.data.PlaylistCodec.MAX_ENTRIES),
                            updatedAtMs = System.currentTimeMillis()
                        )
                    }
                }
            }
            _userFeedback.value = if (tracks.size == 1) "Dodano do „$name”: ${tracks.first().title}" else "Dodano ${tracks.size} utw. do „$name”."
        }
    }

    fun removePlaylistEntry(playlistId: String, index: Int) = editPlaylist(playlistId) { p ->
        p.copy(entries = p.entries.filterIndexed { i, _ -> i != index })
    }

    fun movePlaylistEntry(playlistId: String, from: Int, to: Int) = editPlaylist(playlistId) { p ->
        if (from !in p.entries.indices || to !in p.entries.indices) p
        else p.copy(entries = p.entries.toMutableList().apply { add(to, removeAt(from)) })
    }

    fun renamePlaylist(playlistId: String, name: String) = editPlaylist(playlistId) { p ->
        p.copy(name = name.trim().ifBlank { p.name }.take(80))
    }

    fun deletePlaylist(playlistId: String) {
        viewModelScope.launch {
            prefs.updatePlaylists { list -> list.filterNot { it.id == playlistId } }
            _userFeedback.value = "Usunięto playlistę."
        }
    }

    private fun editPlaylist(playlistId: String, transform: (pl.radiodrive.app.data.UserPlaylist) -> pl.radiodrive.app.data.UserPlaylist) {
        viewModelScope.launch {
            prefs.updatePlaylists { list ->
                list.map { if (it.id == playlistId) transform(it).copy(updatedAtMs = System.currentTimeMillis()) else it }
            }
        }
    }

    fun playPlaylist(playlist: pl.radiodrive.app.data.UserPlaylist, shuffle: Boolean = false, startIndex: Int = 0) {
        val tracks = resolvePlaylist(playlist)
        if (tracks.isEmpty()) {
            _userFeedback.value = "Playlista „${playlist.name}” jest pusta lub jej pliki nie są w bibliotece."
            return
        }
        val queue = if (shuffle) tracks.shuffled() else tracks
        playOfflineQueue(playlist.name, queue, if (shuffle) 0 else startIndex.coerceIn(0, queue.lastIndex))
        val missing = playlist.entries.size - tracks.size
        if (missing > 0) _userFeedback.value = "Pominięto $missing brakujących utworów."
    }

    fun exportPlaylistM3u(playlistId: String, uri: Uri) {
        val playlist = findPlaylist(playlistId) ?: return
        viewModelScope.launch {
            _userFeedback.value = runCatching {
                val text = pl.radiodrive.app.data.PlaylistCodec.toM3u(playlist.name, resolvePlaylist(playlist))
                kotlinx.coroutines.withContext(Dispatchers.IO) {
                    app.contentResolver.openOutputStream(uri, "wt")?.use { it.write(text.toByteArray(Charsets.UTF_8)) }
                        ?: error("brak dostępu do pliku")
                }
                "Wyeksportowano „${playlist.name}” do M3U."
            }.getOrElse { "Nie udało się zapisać M3U: ${it.localizedMessage ?: "błąd"}" }
        }
    }

    fun importPlaylistM3u(uri: Uri, displayName: String) {
        viewModelScope.launch {
            _userFeedback.value = runCatching {
                val text = kotlinx.coroutines.withContext(Dispatchers.IO) {
                    app.contentResolver.openInputStream(uri)?.use { input ->
                        val bytes = input.readBytes()
                        require(bytes.size <= 4 * 1024 * 1024) { "plik jest za duży" }
                        String(bytes, Charsets.UTF_8)
                    } ?: error("brak dostępu do pliku")
                }
                val parsed = pl.radiodrive.app.data.PlaylistCodec.parseM3u(text, displayName.substringBeforeLast('.').ifBlank { "Import" })
                val resolved = pl.radiodrive.app.data.PlaylistCodec.resolve(parsed.entries, libraryTracks())
                require(resolved.isNotEmpty()) { "żaden utwór z listy nie pasuje do biblioteki" }
                val now = System.currentTimeMillis()
                prefs.updatePlaylists { list ->
                    list + pl.radiodrive.app.data.UserPlaylist(
                        id = "pl_${now}_${(1000..9999).random()}",
                        name = parsed.name.take(80),
                        entries = resolved.map { pl.radiodrive.app.data.PlaylistCodec.entryOf(it) },
                        createdAtMs = now,
                        updatedAtMs = now
                    )
                }
                "Zaimportowano „${parsed.name}”: ${resolved.size} z ${parsed.entries.size} utworów."
            }.getOrElse { "Import M3U nieudany: ${it.localizedMessage ?: "błąd"}" }
        }
    }

    // ------------------------------------------------------------------ YouTube playlist import
    // Only titles are read (Takeout CSV, pasted list, oEmbed, public playlist feed) and matched to the
    // user's own files. Nothing is downloaded from YouTube.

    private val _youTubeImport = MutableStateFlow(pl.radiodrive.app.data.YouTubeImportState())
    val youTubeImport: StateFlow<pl.radiodrive.app.data.YouTubeImportState> = _youTubeImport.asStateFlow()
    private var youTubeImportJob: Job? = null

    fun importYouTubeText(text: String) {
        val parsed = pl.radiodrive.app.data.YouTubeTrackImport.parseText(text)
        if (parsed.tracks.isEmpty() && parsed.playlistIds.isEmpty()) {
            _youTubeImport.value = pl.radiodrive.app.data.YouTubeImportState(
                error = "Nie znalazłem utworów. Wklej link do playlisty, linki do filmów albo listę „Wykonawca – Tytuł”, po jednej w wierszu."
            )
            return
        }
        runYouTubeImport { parsed }
    }

    fun importYouTubeCsv(uri: Uri, displayName: String) {
        runYouTubeImport {
            val text = kotlinx.coroutines.withContext(Dispatchers.IO) {
                app.contentResolver.openInputStream(uri)?.use { input ->
                    val bytes = input.readBytes()
                    require(bytes.size <= 8 * 1024 * 1024) { "plik jest za duży" }
                    String(bytes, Charsets.UTF_8)
                } ?: error("brak dostępu do pliku")
            }
            val name = displayName.substringBeforeLast('.').removeSuffix("-videos").ifBlank { "YouTube" }
            pl.radiodrive.app.data.YouTubeTrackImport.parseCsv(text, name).also {
                require(it.tracks.isNotEmpty()) { "w pliku nie ma kolumny Video ID ani tytułów utworów" }
            }
        }
    }

    private fun runYouTubeImport(source: suspend () -> pl.radiodrive.app.data.ParsedTrackList) {
        val yt = pl.radiodrive.app.data.YouTubeTrackImport
        youTubeImportJob?.cancel()
        _youTubeImport.value = pl.radiodrive.app.data.YouTubeImportState(working = true, stage = "Czytam listę…")
        youTubeImportJob = viewModelScope.launch {
            val result = runCatching {
                val parsed = source()
                var name = parsed.name
                val wanted = parsed.tracks.toMutableList()
                val notes = ArrayList<String>()
                for (id in parsed.playlistIds) {
                    _youTubeImport.update { it.copy(stage = "Pobieram playlistę z YouTube…") }
                    val list = kotlinx.coroutines.withContext(Dispatchers.IO) { yt.fetchPlaylist(id) }
                    if (list == null) {
                        notes += "Nie udało się odczytać playlisty – musi być publiczna lub niepubliczna (z linkiem), nie prywatna."
                        continue
                    }
                    if (name.isBlank()) name = list.name
                    wanted += list.tracks
                    if (list.tracks.size >= 15) {
                        notes += "YouTube udostępnia z linku tylko pierwsze ${list.tracks.size} pozycji. Całą playlistę zaimportujesz z pliku CSV z Google Takeout."
                    }
                }
                // Video ids without a title: ask oEmbed, 4 at a time.
                val ids = wanted.filter { it.title.isBlank() && it.videoId.isNotBlank() }.map { it.videoId }.distinct()
                val toLookup = ids.take(yt.MAX_LOOKUPS)
                val named = java.util.concurrent.ConcurrentHashMap<String, pl.radiodrive.app.data.WantedTrack>()
                if (toLookup.isNotEmpty()) {
                    val done = java.util.concurrent.atomic.AtomicInteger()
                    _youTubeImport.update { it.copy(stage = "Sprawdzam tytuły w YouTube…", progress = 0, total = toLookup.size) }
                    val gate = kotlinx.coroutines.sync.Semaphore(4)
                    kotlinx.coroutines.withContext(Dispatchers.IO) {
                        toLookup.map { id ->
                            async {
                                gate.acquire()
                                try {
                                    runCatching { yt.lookupVideo(id) }.getOrNull()?.let { named[id] = it }
                                } finally {
                                    gate.release()
                                }
                                val n = done.incrementAndGet()
                                _youTubeImport.update { it.copy(progress = n) }
                            }
                        }.awaitAll()
                    }
                    if (ids.size > toLookup.size) notes += "Sprawdzono pierwsze ${toLookup.size} z ${ids.size} filmów."
                }
                val resolved = wanted.mapNotNull { w ->
                    if (w.title.isNotBlank()) w else named[w.videoId]
                }
                val unnamed = wanted.size - resolved.size
                require(resolved.isNotEmpty()) {
                    if (wanted.isEmpty()) "lista jest pusta" else "YouTube nie podał tytułów tych filmów (prywatne, usunięte albo brak internetu)"
                }
                _youTubeImport.update { it.copy(stage = "Dopasowuję do biblioteki…", progress = 0, total = 0) }
                val library = libraryTracks()
                val matches = kotlinx.coroutines.withContext(Dispatchers.Default) { yt.match(resolved, library) }
                pl.radiodrive.app.data.YouTubeImportState(
                    name = name.ifBlank { "Z YouTube" }.take(80),
                    matches = matches,
                    unnamed = unnamed,
                    note = buildList {
                        addAll(notes)
                        if (library.isEmpty()) add("Biblioteka muzyki jest pusta – dodaj folder z muzyką, aby dopasować utwory.")
                    }.joinToString("\n")
                )
            }
            _youTubeImport.value = result.getOrElse { e ->
                if (e is kotlinx.coroutines.CancellationException) throw e
                pl.radiodrive.app.data.YouTubeImportState(error = "Import nieudany: ${e.localizedMessage ?: "błąd"}")
            }
        }
    }

    /** Saves the found songs (minus [skipped] positions in the match list) as a new playlist. */
    fun saveYouTubeImport(name: String, skipped: Set<Int>) {
        val state = _youTubeImport.value
        val tracks = state.matches.mapIndexedNotNull { i, m -> m.track?.takeIf { i !in skipped } }.distinctBy { it.uriString }
        if (tracks.isEmpty()) {
            _userFeedback.value = "Brak dopasowanych utworów do zapisania."
            return
        }
        val title = name.trim().ifBlank { state.name }.take(80)
        viewModelScope.launch {
            val now = System.currentTimeMillis()
            prefs.updatePlaylists { list ->
                list + pl.radiodrive.app.data.UserPlaylist(
                    id = "pl_${now}_${(1000..9999).random()}",
                    name = title,
                    entries = tracks.map { pl.radiodrive.app.data.PlaylistCodec.entryOf(it) },
                    createdAtMs = now,
                    updatedAtMs = now
                )
            }
            val missing = state.matches.size - state.foundCount
            _userFeedback.value = "Utworzono playlistę „$title”: ${tracks.size} utw." + if (missing > 0) " Brakuje $missing." else ""
            _youTubeImport.value = pl.radiodrive.app.data.YouTubeImportState()
        }
    }

    fun clearYouTubeImport() {
        youTubeImportJob?.cancel()
        _youTubeImport.value = pl.radiodrive.app.data.YouTubeImportState()
    }

    fun resumePlayback() = ensureServiceCommand { it.resumePlayback() }
    fun playLastStation() = ensureServiceCommand { it.playLastStation() }
    fun resumeLatestAudiobook() = ensureServiceCommand { it.resumeLatestAudiobook() }

    fun playFromSearch(query: String) {
        ensureServiceCommand { it.playFromSearch(query) }
    }

    private fun ensureServiceCommand(block: (pl.radiodrive.app.audio.ServiceCommandReceiver) -> Unit) {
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

/** The Podcasts tab re-downloads feeds when they are older than this (pull-to-refresh is always possible). */
private const val PODCAST_LIBRARY_STALE_MS = 3L * 60 * 60 * 1000

/** How long "Cofnij" is offered after removing podcasts. */
private const val UNDO_WINDOW_MS = 6_000L

/** Channels checked for an audio podcast in one go (each is one directory search). */
private const val MAX_RSS_CHECKS = 150

/** How often the YouTube subscriptions are checked for new channels (when signed in). */
private const val YT_CHECK_INTERVAL_MS = 7L * 24 * 60 * 60 * 1000
