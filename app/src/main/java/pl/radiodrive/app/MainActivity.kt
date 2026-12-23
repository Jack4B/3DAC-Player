package pl.radiodrive.app

import android.Manifest
import android.app.SearchManager
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import android.os.SystemClock
import android.provider.MediaStore
import android.provider.OpenableColumns
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.IntentSenderRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import androidx.core.net.toUri
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import com.google.android.gms.auth.api.identity.AuthorizationRequest
import com.google.android.gms.auth.api.identity.Identity
import com.google.android.gms.common.api.Scope
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import pl.radiodrive.app.alarm.AlarmScheduler
import pl.radiodrive.app.audio.LocalRadioRecording
import pl.radiodrive.app.audio.PlaybackEngineBridge
import pl.radiodrive.app.audio.RadioRecordingUi
import pl.radiodrive.app.audio.SalonListenerService
import pl.radiodrive.app.data.AudiobookSeries
import pl.radiodrive.app.data.EpisodeBookmark
import pl.radiodrive.app.data.EpisodeBookmarks
import pl.radiodrive.app.data.LibraryDeleteTarget
import pl.radiodrive.app.data.OfflineLibraryOrganizer
import pl.radiodrive.app.data.PlaceHistory
import pl.radiodrive.app.data.PlaylistCodec
import pl.radiodrive.app.data.PodcastCodec
import pl.radiodrive.app.data.ProgressSync
import pl.radiodrive.app.data.SmartLibraryEngine
import pl.radiodrive.app.data.YouTubeApi
import pl.radiodrive.app.data.YouTubeChannels
import pl.radiodrive.app.data.YouTubeLinkResolver
import pl.radiodrive.app.data.YouTubeTrackImport
import pl.radiodrive.app.model.MainTab
import pl.radiodrive.app.model.OfflineGroup
import pl.radiodrive.app.model.OfflineSortOrder
import pl.radiodrive.app.model.OfflineTrack
import pl.radiodrive.app.model.PlaybackSource
import pl.radiodrive.app.ui.DeskMode
import pl.radiodrive.app.ui.RadioDriveViewModel
import pl.radiodrive.app.ui.components.AppHaptics
import pl.radiodrive.app.ui.components.CoverTheme
import pl.radiodrive.app.ui.components.FadeLayer
import pl.radiodrive.app.ui.components.HeroScreen
import pl.radiodrive.app.ui.components.HeroState
import pl.radiodrive.app.ui.components.LibraryDeleteConfirmDialog
import pl.radiodrive.app.ui.components.LocalGlassEffects
import pl.radiodrive.app.ui.components.LocalHeroState
import pl.radiodrive.app.ui.components.LocalMusicPulse
import pl.radiodrive.app.ui.components.LocalPlaybackPositionMs
import pl.radiodrive.app.ui.components.NeonIntroOverlay
import pl.radiodrive.app.ui.components.ScreenEdge
import pl.radiodrive.app.ui.components.rememberLast
import pl.radiodrive.app.ui.components.rememberMusicPulse
import pl.radiodrive.app.ui.components.step
import pl.radiodrive.app.ui.components.toggled
import pl.radiodrive.app.ui.isTwoPaneWindow
import pl.radiodrive.app.ui.playerPaneWidth
import pl.radiodrive.app.ui.rememberPowerState
import pl.radiodrive.app.ui.screens.AddToPlaylistDialog
import pl.radiodrive.app.ui.screens.AlarmRingingCard
import pl.radiodrive.app.ui.screens.AlarmSheet
import pl.radiodrive.app.ui.screens.AlbumDetailScreen
import pl.radiodrive.app.ui.screens.AlbumOptionsSheet
import pl.radiodrive.app.ui.screens.AsleepDialog
import pl.radiodrive.app.ui.screens.AudiobookDetailScreen
import pl.radiodrive.app.ui.screens.AudiobookOptionsSheet
import pl.radiodrive.app.ui.screens.CarModeScreen
import pl.radiodrive.app.ui.screens.CoverSearchAndCropDialog
import pl.radiodrive.app.ui.screens.DeskModeScreen
import pl.radiodrive.app.ui.screens.EpisodeAboutSheet
import pl.radiodrive.app.ui.screens.EpisodeBookmarksSheet
import pl.radiodrive.app.ui.screens.EpisodeListActions
import pl.radiodrive.app.ui.screens.EpisodeListPicker
import pl.radiodrive.app.ui.screens.EpisodeSelectionActions
import pl.radiodrive.app.ui.screens.EqualizerSheet
import pl.radiodrive.app.ui.screens.GlobalSearchActions
import pl.radiodrive.app.ui.screens.GlobalSearchSheet
import pl.radiodrive.app.ui.screens.HearingActions
import pl.radiodrive.app.ui.screens.LibraryAuditSheet
import pl.radiodrive.app.ui.screens.LibraryFilter
import pl.radiodrive.app.ui.screens.LocalMixFromTrack
import pl.radiodrive.app.ui.screens.LocalPlaylistActions
import pl.radiodrive.app.ui.screens.LocalPlaylistPicker
import pl.radiodrive.app.ui.screens.LocalPlaylists
import pl.radiodrive.app.ui.screens.LocalSmartPlaylists
import pl.radiodrive.app.ui.screens.LocalTagEditor
import pl.radiodrive.app.ui.screens.LyricsFullScreen
import pl.radiodrive.app.ui.screens.LyricsSheet
import pl.radiodrive.app.ui.screens.MainScreen
import pl.radiodrive.app.ui.screens.PlayerPodcastInfo
import pl.radiodrive.app.ui.screens.PlaylistActions
import pl.radiodrive.app.ui.screens.PlaylistNameDialog
import pl.radiodrive.app.ui.screens.PodcastActions
import pl.radiodrive.app.ui.screens.PodcastManageActions
import pl.radiodrive.app.ui.screens.PodcastManageSheet
import pl.radiodrive.app.ui.screens.PodcastTabModel
import pl.radiodrive.app.ui.screens.ProgressSyncActions
import pl.radiodrive.app.ui.screens.RecordingScheduleSheet
import pl.radiodrive.app.ui.screens.SalonActions
import pl.radiodrive.app.ui.screens.SettingsScreen
import pl.radiodrive.app.ui.screens.SettingsSection
import pl.radiodrive.app.ui.screens.SharedYouTubeDialog
import pl.radiodrive.app.ui.screens.StatsSheet
import pl.radiodrive.app.ui.screens.TagEditorSheet
import pl.radiodrive.app.ui.screens.UnifiedPlayerScreen
import pl.radiodrive.app.ui.screens.YearSummaryScreen
import pl.radiodrive.app.ui.screens.YouTubeImportSheet
import pl.radiodrive.app.ui.screens.YouTubeSubscriptionsSheet
import pl.radiodrive.app.ui.screens.alarmSummary
import pl.radiodrive.app.ui.screens.nextAlarmTime
import pl.radiodrive.app.ui.theme.RadioDriveTheme
import pl.radiodrive.app.util.quietly

class MainActivity : ComponentActivity() {

    private val viewModel: RadioDriveViewModel by viewModels()

    /** Set by the Salon quick tile: open Settings → Salon mode. */
    private val salonSettingsRequest = mutableStateOf(false)
    /** Set when a YouTube or RSS link is shared to 3DAC Player via Android's Share sheet. */
    private val sharedPodcastUrlRequest = mutableStateOf<String?>(null)
    /** What a notification or a widget was tapped for; shown on top of whatever was open. */
    private val pageRequest = mutableStateOf<PageRequest?>(null)

    /** [action]: one of the OPEN_* of [LaunchActions]. A new object each time, so the same page can be asked for again. */
    private class PageRequest(val action: String, val feedUrl: String = "")

    /** The last touch, for "Na biurko" that opens when the phone is left alone. */
    private var lastTouchMs = 0L

    override fun onUserInteraction() {
        super.onUserInteraction()
        lastTouchMs = SystemClock.elapsedRealtime()
        PlaybackEngineBridge.touched()
        if (viewModel.extras.value.asleep != null) viewModel.checkAsleep()
    }

    private val notificationPermissionLauncher = registerForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        handleLaunchIntent(intent)
    }

    /** Voice search, launcher shortcuts and the Quick Settings tile all arrive here. */
    private fun handleLaunchIntent(intent: Intent?) {
        when (intent?.action) {
            MediaStore.INTENT_ACTION_MEDIA_PLAY_FROM_SEARCH ->
                viewModel.playFromSearch(intent.getStringExtra(SearchManager.QUERY).orEmpty())
            LaunchActions.RESUME -> viewModel.resumePlayback()
            LaunchActions.LISTEN_NEXT -> viewModel.playListenNext()
            LaunchActions.PLAY_RADIO -> viewModel.playLastStation()
            LaunchActions.RESUME_AUDIOBOOK -> viewModel.resumeLatestAudiobook()
            LaunchActions.CAR_MODE -> viewModel.setCarMode(true)
            LaunchActions.SALON_SETTINGS -> salonSettingsRequest.value = true
            LaunchActions.OPEN_NEW_EPISODES, LaunchActions.OPEN_PLAYER, LaunchActions.OPEN_STATS ->
                pageRequest.value = PageRequest(intent.action.orEmpty())
            LaunchActions.OPEN_PODCAST -> pageRequest.value = PageRequest(LaunchActions.OPEN_PODCAST, intent.getStringExtra(LaunchActions.EXTRA_FEED_URL).orEmpty())
            LaunchActions.PLAY_NEW_EPISODE -> {
                val feedUrl = intent.getStringExtra(LaunchActions.EXTRA_FEED_URL).orEmpty()
                val audioUrl = intent.getStringExtra(LaunchActions.EXTRA_AUDIO_URL).orEmpty()
                val known = intent.getStringExtra(LaunchActions.EXTRA_TITLE)?.let { title ->
                    EpisodeBookmark(
                        audioUrl, feedUrl, intent.getStringExtra(LaunchActions.EXTRA_PODCAST).orEmpty(), title,
                        intent.getStringExtra(LaunchActions.EXTRA_IMAGE).orEmpty(), positionMs = 0L, createdAtMs = 0L
                    )
                }
                intent.getIntExtra(LaunchActions.EXTRA_NOTIFICATION_ID, 0).takeIf { it != 0 }?.let { NotificationManagerCompat.from(this).cancel(it) }
                if (feedUrl.isNotBlank() && audioUrl.isNotBlank()) {
                    viewModel.podcastCenter.play.playNewEpisode(feedUrl, audioUrl, known) { pageRequest.value = PageRequest(LaunchActions.OPEN_PLAYER) }
                }
            }
            Intent.ACTION_SEND -> {
                val shared = intent.getStringExtra(Intent.EXTRA_TEXT).orEmpty()
                val url = YouTubeLinkResolver.extractFirstUrl(shared)
                if (url != null) {
                    sharedPodcastUrlRequest.value = url
                } else return
            }
            else -> return
        }
        // Consume the action so a configuration change / process restore does not replay it.
        intent.action = Intent.ACTION_MAIN
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        requestNotificationPermissionIfNeeded()
        if (savedInstanceState == null) handleLaunchIntent(intent)
        startSalonListenerWhenVisible()

        setContent {
            val state by viewModel.uiState.collectAsStateWithLifecycle()
            val remoteSearch by viewModel.remoteSearch.collectAsStateWithLifecycle()
            val coverSearch by viewModel.covers.coverSearch.collectAsStateWithLifecycle()
            val userFeedback by viewModel.userFeedback.collectAsStateWithLifecycle()
            val lyricsState by viewModel.lyrics.lyricsState.collectAsStateWithLifecycle()
            val inlineSyncedLyrics by viewModel.lyrics.inlineSyncedLyrics.collectAsStateWithLifecycle()
            val lyricsOffsetMs by viewModel.lyrics.inlineOffsetMs.collectAsStateWithLifecycle()
            val albumDetailState by viewModel.albumDetailInfo.collectAsStateWithLifecycle()
            val bookDetailState by viewModel.bookDetailInfo.collectAsStateWithLifecycle()
            val cachedSizeBytes by viewModel.cacheSizeBytes.collectAsStateWithLifecycle()
            val hiddenLibraryCount by viewModel.hiddenLibraryCount.collectAsStateWithLifecycle()
            val listeningStatsLabel by viewModel.listeningStatsLabel.collectAsStateWithLifecycle()
            val shizukuStatus by viewModel.shizukuStatus.collectAsStateWithLifecycle()
            val appUpdateState by viewModel.appUpdateState.collectAsStateWithLifecycle()
            // a State, read only while drawing: it changes about forty times a second
            val liveSpectrum = viewModel.liveSpectrum.collectAsStateWithLifecycle()
            val masteringTelemetry by viewModel.masteringTelemetry.collectAsStateWithLifecycle()
            // Collected as a State object (not `by`) so this scope never reads it; only leaf
            // composables reading LocalPlaybackPositionMs.current.value recompose on each tick.
            val playbackPositionState = viewModel.playbackPositionMs.collectAsStateWithLifecycle()

            val activeRadioLibraryMatch = remember(state.activeSource, state.liveSubtitle, state.offlineFolders) {
                if (state.activeSource == PlaybackSource.RADIO && state.liveSubtitle.isNotBlank()) {
                    SmartLibraryEngine.findOfflineMatchForRadioTrack(
                        state.liveSubtitle,
                        OfflineLibraryOrganizer.allTracks(state.offlineFolders)
                    )
                } else null
            }

            var isPlayerExpanded by rememberSaveable { mutableStateOf(false) }
            var albumDetailStack by remember { mutableStateOf<List<OfflineGroup>>(emptyList()) }
            val selectedAlbumDetail = albumDetailStack.lastOrNull()
            var selectedAudiobookDetailId by rememberSaveable { mutableStateOf<String?>(null) }
            var showSettingsScreen by rememberSaveable { mutableStateOf(false) }
            var settingsInitialSection by remember { mutableStateOf<SettingsSection?>(null) }
            val salonRequested by salonSettingsRequest
            LaunchedEffect(salonRequested) {
                if (salonRequested) {
                    settingsInitialSection = SettingsSection.SALON
                    showSettingsScreen = true
                    salonSettingsRequest.value = false
                }
            }
            val salonActions = remember {
                SalonActions(
                    update = viewModel::updateSalon,
                    openCalibration = viewModel::openSalonCalibration,
                    calibration = viewModel.salonCalibration,
                    saveCalibration = viewModel::saveSalonCalibration,
                    deleteProfile = viewModel::deleteSalonProfile,
                    startListening = { SalonListenerService.start(this@MainActivity) }
                )
            }
            val hearingActions = remember {
                HearingActions(
                    update = viewModel::updateHearing,
                    openTest = viewModel::openHearingTest,
                    test = viewModel.hearingTest,
                    saveTest = viewModel::saveHearingTest,
                    deleteProfile = viewModel::deleteHearingProfile
                )
            }
            var showEqualizerSheet by rememberSaveable { mutableStateOf(false) }
            var optionsAudiobookId by rememberSaveable { mutableStateOf<String?>(null) }
            var coverEditAudiobookId by rememberSaveable { mutableStateOf<String?>(null) }
            var optionsAlbumGroup by remember { mutableStateOf<OfflineGroup?>(null) }
            var coverEditAlbumGroup by remember { mutableStateOf<OfflineGroup?>(null) }
            var introCompleted by rememberSaveable { mutableStateOf(false) }
            var forceReplayIntro by remember { mutableStateOf(false) }
            var pendingDeleteTarget by remember { mutableStateOf<LibraryDeleteTarget?>(null) }

            val selectedAudiobookDetail = selectedAudiobookDetailId?.let { id ->
                state.audiobooks.firstOrNull { it.id == id }
            }

            val openSettings: () -> Unit = {
                viewModel.refreshBatteryStatus()
                viewModel.refreshCacheSize()
                viewModel.refreshShizukuStatus()
                settingsInitialSection = null
                showSettingsScreen = true
            }
            val openPodcastSettings: () -> Unit = {
                settingsInitialSection = SettingsSection.PODCASTS
                showSettingsScreen = true
            }
            val settingsPodcastActions = remember(viewModel) {
                PodcastActions(
                    search = {}, addByUrl = {}, open = {}, closeFeed = {}, subscribe = {}, unsubscribe = {},
                    play = { _, _ -> }, markPlayed = { _, _ -> },
                    setNotify = viewModel.podcastCenter.settings::setPodcastNotify,
                    setAutoDownload = viewModel.podcastCenter.settings::setPodcastAutoDownload,
                    setDownloadLimit = viewModel.podcastCenter.settings::setPodcastDownloadLimit,
                    setPrefetchNext = viewModel.podcastCenter.settings::setPodcastPrefetchNext,
                    downloadsUsed = viewModel.podcastCenter.manage::podcastDownloadsUsed,
                    clearDownloads = viewModel.podcastCenter.manage::clearPodcastDownloads,
                    setAutoHideDays = viewModel.podcastCenter.settings::setPodcastAutoHideDays,
                    setDigest = viewModel.podcastCenter.settings::setPodcastDigest,
                    setPremiereToQueue = viewModel.podcastCenter.settings::setPremiereToQueue,
                    setSponsorBlock = viewModel.podcastCenter.settings::setSponsorBlock,
                    setContinueQueue = viewModel.podcastCenter.settings::setPodcastContinueQueue,
                    setYouTubeApiKey = viewModel.podcastCenter.settings::setYouTubeApiKey,
                    setLeveling = viewModel.podcastCenter.settings::setPodcastLeveling,
                    setForYou = viewModel.podcastCenter.settings::setPodcastForYou
                )
            }
            val openAlbumDetail: (OfflineGroup) -> Unit = { group ->
                selectedAudiobookDetailId = null
                albumDetailStack = listOf(group)
                viewModel.loadAlbumRichInfo(group)
            }
            val pushAlbumSubGroup: (OfflineGroup) -> Unit = { sub ->
                albumDetailStack = albumDetailStack + sub
                viewModel.loadAlbumRichInfo(sub)
            }
            val popAlbumDetail: () -> Unit = {
                val popped = albumDetailStack.dropLast(1)
                albumDetailStack = popped
                popped.lastOrNull()?.let { viewModel.loadAlbumRichInfo(it) }
            }
            val openAudiobookDetail: (pl.radiodrive.app.model.Audiobook) -> Unit = { book ->
                albumDetailStack = emptyList()
                selectedAudiobookDetailId = book.id
                viewModel.loadBookRichInfo(book)
            }
            var podcastTabRequest by rememberSaveable { mutableIntStateOf(0) }
            val offlineTrack = state.currentTrack.takeIf { state.activeSource == PlaybackSource.OFFLINE }
            val openCurrentPodcastAction: (() -> Unit)? = if (PodcastCodec.isEpisode(offlineTrack)) {
                {
                    viewModel.podcastCenter.podcastEpisodeFor(offlineTrack)?.let { (sub, _) ->
                        isPlayerExpanded = false
                        podcastTabRequest++
                        viewModel.podcastCenter.openPodcast(sub)
                    }
                }
            } else null
            // podcasts have their own page instead of an album
            val openCurrentAlbumAction: (() -> Unit)? = if (offlineTrack != null && !PodcastCodec.isPodcastTrack(offlineTrack)) {
                {
                    viewModel.findCurrentAlbumGroup()?.let { group ->
                        isPlayerExpanded = false
                        openAlbumDetail(group)
                    }
                }
            } else null
            val openCurrentBookDetailAction: (() -> Unit)? = if (state.activeSource == PlaybackSource.AUDIOBOOK && state.currentAudiobook != null) {
                {
                    state.currentAudiobook?.let { book ->
                        isPlayerExpanded = false
                        openAudiobookDetail(book)
                    }
                }
            } else null
            val toggleCurrentFavoriteAction: (() -> Unit)? = when (state.activeSource) {
                PlaybackSource.RADIO -> state.currentStation?.id?.let { id -> { viewModel.toggleFavoriteStation(id) } }
                PlaybackSource.OFFLINE -> state.currentTrack?.uriString?.let { uri -> { viewModel.toggleFavoriteTrack(uri) } }
                PlaybackSource.AUDIOBOOK -> null
            }

            val musicFolderPicker = rememberLauncherForActivityResult(
                contract = ActivityResultContracts.OpenDocumentTree()
            ) { uri ->
                if (uri != null) {
                    val persistedRw = runCatching {
                        contentResolver.takePersistableUriPermission(
                            uri,
                            Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION
                        )
                    }.isSuccess
                    if (!persistedRw) {
                        quietly {
                            contentResolver.takePersistableUriPermission(
                                uri,
                                Intent.FLAG_GRANT_READ_URI_PERMISSION
                            )
                        }
                    }
                    viewModel.addFolderUri(uri.toString())
                }
            }

            val audiobookFolderPicker = rememberLauncherForActivityResult(
                contract = ActivityResultContracts.OpenDocumentTree()
            ) { uri ->
                if (uri != null) {
                    val persistedRw = runCatching {
                        contentResolver.takePersistableUriPermission(
                            uri,
                            Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION
                        )
                    }.isSuccess
                    if (!persistedRw) {
                        quietly {
                            contentResolver.takePersistableUriPermission(
                                uri,
                                Intent.FLAG_GRANT_READ_URI_PERMISSION
                            )
                        }
                    }
                    viewModel.addAudiobookFolderUri(uri.toString())
                }
            }

            val galleryCoverPicker = rememberLauncherForActivityResult(
                contract = ActivityResultContracts.GetContent()
            ) { uri ->
                if (uri != null) {
                    viewModel.covers.loadGalleryCoverForCrop(uri)
                }
            }

            val backupExportLauncher = rememberLauncherForActivityResult(
                contract = ActivityResultContracts.CreateDocument("application/json")
            ) { uri -> if (uri != null) viewModel.backup.exportBackup(uri) }
            val backupImportLauncher = rememberLauncherForActivityResult(
                contract = ActivityResultContracts.OpenDocument()
            ) { uri -> if (uri != null) viewModel.backup.importBackup(uri) }
            val autoBackupFolderLauncher = rememberLauncherForActivityResult(
                contract = ActivityResultContracts.OpenDocumentTree()
            ) { uri -> if (uri != null) viewModel.backup.setAutoBackupFolder(uri) }
            val syncCreateLauncher = rememberLauncherForActivityResult(
                contract = ActivityResultContracts.CreateDocument("application/json")
            ) { uri -> if (uri != null) viewModel.backup.setSyncFile(uri) }
            val syncPickLauncher = rememberLauncherForActivityResult(
                contract = ActivityResultContracts.OpenDocument()
            ) { uri -> if (uri != null) viewModel.backup.setSyncFile(uri) }
            val syncActions = remember(viewModel) {
                ProgressSyncActions(
                    createFile = { syncCreateLauncher.launch(ProgressSync.FILE_NAME) },
                    pickFile = { syncPickLauncher.launch(arrayOf("application/json", "text/plain", "application/octet-stream")) },
                    syncNow = { viewModel.backup.syncProgressNow() },
                    setAuto = viewModel.backup::setSyncAuto,
                    disconnect = viewModel.backup::disconnectSync
                )
            }
            val extrasState by viewModel.extras.collectAsStateWithLifecycle()

            var showFullLyrics by rememberSaveable { mutableStateOf(false) }

            // ---- "Na biurko": by hand, or on its own on the charger ----
            val power by rememberPowerState()
            var showDesk by rememberSaveable { mutableStateOf(false) }
            var deskOpenedByItself by rememberSaveable { mutableStateOf(false) }
            var deskClosedHere by rememberSaveable { mutableStateOf(false) }
            val deskWaits = DeskMode.isWaiting(
                enabled = extrasState.deskOnCharger, charging = power.charging, playing = state.isPlaying,
                // a dialog or a sheet is a window of its own: this one has no focus then
                busy = showDesk || showFullLyrics || state.isCarMode || !LocalWindowInfo.current.isWindowFocused,
                closed = deskClosedHere
            )
            LaunchedEffect(deskWaits) {
                if (!deskWaits) return@LaunchedEffect
                lastTouchMs = SystemClock.elapsedRealtime()
                while (true) {
                    val left = lastTouchMs + DeskMode.IDLE_MS - SystemClock.elapsedRealtime()
                    if (left <= 0L) break
                    delay(left)
                }
                deskOpenedByItself = true
                showDesk = true
            }
            LaunchedEffect(power.charging) {
                if (!power.charging) {
                    // off the charger: what opened by itself goes by itself
                    if (deskOpenedByItself) showDesk = false
                    deskClosedHere = false
                }
            }
            val closeDesk = {
                showDesk = false
                deskOpenedByItself = false
                deskClosedHere = power.charging
            }
            // paused for ten minutes, the desk lets the screen go off
            var deskScreenOn by remember { mutableStateOf(true) }
            LaunchedEffect(showDesk, state.isPlaying) {
                deskScreenOn = true
                if (!state.isPlaying) {
                    delay(DeskMode.SCREEN_ON_AFTER_PAUSE_MS)
                    deskScreenOn = false
                }
            }

            val keepScreenOn = (state.isCarMode && state.settings.carModeKeepScreenOn) ||
                (showDesk && deskScreenOn) || deskWaits || (showFullLyrics && state.isPlaying)
            DisposableEffect(keepScreenOn) {
                val keepOn = keepScreenOn
                if (keepOn) {
                    window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
                } else {
                    window.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
                }
                onDispose {
                    window.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
                }
            }

            val bookSeries by viewModel.bookSeries.collectAsStateWithLifecycle()
            val bookSplit by viewModel.bookSplitter.state.collectAsStateWithLifecycle()
            val alarmRinging by viewModel.alarmRinging.collectAsStateWithLifecycle()
            // The device is captured when the picker opens, so switching headphones meanwhile changes nothing.
            var pendingAutoEqDevice by rememberSaveable { mutableStateOf("") }
            val autoEqLauncher = rememberLauncherForActivityResult(
                contract = ActivityResultContracts.OpenDocument()
            ) { uri -> if (uri != null && pendingAutoEqDevice.isNotBlank()) viewModel.settings.importAutoEq(uri, pendingAutoEqDevice) }

            // ---- User playlists (export / import M3U, "add to playlist" picker) ----
            val userPlaylists by viewModel.playlists.playlists.collectAsStateWithLifecycle()
            val smartPlaylists by viewModel.playlists.smartPlaylists.collectAsStateWithLifecycle()
            var pendingPlaylistExportId by rememberSaveable { mutableStateOf<String?>(null) }
            var playlistPickerTracks by remember { mutableStateOf<List<OfflineTrack>?>(null) }
            var showListeningStats by rememberSaveable { mutableStateOf(false) }
            val yearSummaries by viewModel.yearSummaries.collectAsStateWithLifecycle()
            var showYearSummary by rememberSaveable { mutableStateOf(false) }
            var showAlarm by rememberSaveable { mutableStateOf(false) }
            var showRecordings by rememberSaveable { mutableStateOf(false) }
            // ---- Podcasts: "Zarządzaj", OPML, YouTube subscriptions from Takeout ----
            var showPodcastManage by rememberSaveable { mutableStateOf(false) }
            var showEpisodeBookmarks by rememberSaveable { mutableStateOf(false) }
            val episodeBookmarks by viewModel.podcastCenter.episodeBookmarks.collectAsStateWithLifecycle()
            if (showEpisodeBookmarks) {
                EpisodeBookmarksSheet(
                    bookmarks = episodeBookmarks,
                    onPlay = { showEpisodeBookmarks = false; viewModel.podcastCenter.play.playEpisodeBookmark(it) },
                    onDelete = viewModel.podcastCenter::deleteEpisodeBookmark,
                    onDismiss = { showEpisodeBookmarks = false }
                )
            }
            val podcastLibraryForPlayer by viewModel.podcastCenter.podcastLibrary.collectAsStateWithLifecycle()
            val youTubeCatalog by viewModel.podcastCenter.youTube.youTubeCatalog.collectAsStateWithLifecycle()
            val recentPlays by viewModel.recentPlays.collectAsStateWithLifecycle()
            val podcastUndo by viewModel.podcastCenter.podcastUndo.collectAsStateWithLifecycle()
            var showYouTubeSubs by rememberSaveable { mutableStateOf(false) }
            val podcastRemoval by viewModel.podcastCenter.manage.podcastRemoval.collectAsStateWithLifecycle()
            val youTubeSubsState by viewModel.podcastCenter.youTube.youTubeSubs.collectAsStateWithLifecycle()
            val opmlExportLauncher = rememberLauncherForActivityResult(
                contract = ActivityResultContracts.CreateDocument("text/x-opml")
            ) { uri -> if (uri != null) viewModel.podcastCenter.manage.exportOpml(uri) }
            val opmlImportLauncher = rememberLauncherForActivityResult(
                contract = ActivityResultContracts.OpenDocument()
            ) { uri -> if (uri != null) viewModel.podcastCenter.manage.importOpml(uri) }
            // ---- Google sign-in for the YouTube subscriptions list (read-only) ----
            val youTubeAuthLauncher = rememberLauncherForActivityResult(
                contract = ActivityResultContracts.StartIntentSenderForResult()
            ) { result ->
                val token = runCatching {
                    Identity.getAuthorizationClient(this@MainActivity)
                        .getAuthorizationResultFromIntent(result.data).accessToken
                }.getOrNull()
                if (token != null) viewModel.podcastCenter.youTube.onYouTubeAccessToken(token, interactive = true)
                else viewModel.podcastCenter.youTube.onYouTubeLoginFailed(YOUTUBE_LOGIN_UNAVAILABLE)
            }
            /** [interactive]: may show Google's account and consent screens; otherwise only a silent refresh. */
            fun requestYouTubeAccess(interactive: Boolean) {
                if (interactive) viewModel.podcastCenter.youTube.onYouTubeLoginStarted()
                val request = AuthorizationRequest.builder()
                    .setRequestedScopes(listOf(Scope(YouTubeApi.SCOPE)))
                    .build()
                runCatching {
                    Identity.getAuthorizationClient(this@MainActivity)
                        .authorize(request)
                        .addOnSuccessListener { auth ->
                            val pending = auth.pendingIntent
                            when {
                                auth.hasResolution() && pending != null -> if (interactive) {
                                    youTubeAuthLauncher.launch(IntentSenderRequest.Builder(pending.intentSender).build())
                                }
                                auth.accessToken != null -> viewModel.podcastCenter.youTube.onYouTubeAccessToken(auth.accessToken!!, interactive)
                                interactive -> viewModel.podcastCenter.youTube.onYouTubeLoginFailed(YOUTUBE_LOGIN_UNAVAILABLE)
                            }
                        }
                        .addOnFailureListener { if (interactive) viewModel.podcastCenter.youTube.onYouTubeLoginFailed(YOUTUBE_LOGIN_UNAVAILABLE) }
                }.onFailure { if (interactive) viewModel.podcastCenter.youTube.onYouTubeLoginFailed(YOUTUBE_LOGIN_UNAVAILABLE) }
            }
            val ytNewChannels by viewModel.podcastCenter.youTube.ytNewChannels.collectAsStateWithLifecycle()
            val youTubeSubsLauncher = rememberLauncherForActivityResult(
                contract = ActivityResultContracts.OpenDocument()
            ) { uri -> if (uri != null) viewModel.podcastCenter.youTube.loadYouTubeSubscriptions(uri) }
            var showYouTubeImport by rememberSaveable { mutableStateOf(false) }
            var youTubeImportText by rememberSaveable { mutableStateOf("") }
            val youTubeImportState by viewModel.youTubeImport.youTubeImport.collectAsStateWithLifecycle()
            val youTubeCsvLauncher = rememberLauncherForActivityResult(
                contract = ActivityResultContracts.OpenDocument()
            ) { uri ->
                if (uri != null) {
                    val name = runCatching {
                        contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)
                            ?.use { c -> if (c.moveToFirst()) c.getString(0) else null }
                    }.getOrNull().orEmpty()
                    viewModel.youTubeImport.importYouTubeCsv(uri, name)
                }
            }
            val sharedPodcastUrl by sharedPodcastUrlRequest
            LaunchedEffect(sharedPodcastUrl) {
                val url = sharedPodcastUrl
                if (!url.isNullOrBlank()) {
                    if (YouTubeTrackImport.isPlaylistShare(url)) {
                        // A shared YouTube Music playlist: match its songs to the library, not a podcast.
                        youTubeImportText = url
                        showYouTubeImport = true
                        viewModel.youTubeImport.importYouTubeText(url)
                    } else if (YouTubeLinkResolver.isYouTubeUrl(url)) {
                        // A channel or video from the YouTube app: one-tap "Dodać kanał?".
                        viewModel.podcastCenter.youTube.prepareSharedYouTube(url)
                    } else {
                        podcastTabRequest++
                        viewModel.podcastCenter.addPodcastByUrl(url)
                    }
                    sharedPodcastUrlRequest.value = null
                }
            }
            var showGlobalSearch by rememberSaveable { mutableStateOf(false) }
            var searchOpenedFrom by rememberSaveable { mutableStateOf(MainTab.HOME) }
            var libraryFilter by remember { mutableStateOf<LibraryFilter?>(null) }
            // ---- a notification or a widget: straight to its page, whatever is open ----
            val pageAsked by pageRequest
            LaunchedEffect(pageAsked) {
                val asked = pageAsked ?: return@LaunchedEffect
                pageRequest.value = null
                val openPlayer = asked.action == LaunchActions.OPEN_PLAYER
                // the player's notification in the car: Car Mode is the player there
                if (openPlayer && state.isCarMode) return@LaunchedEffect
                if (state.isCarMode) viewModel.setCarMode(false)
                if (showDesk) closeDesk()
                viewModel.lyrics.closeLyrics()
                showFullLyrics = false
                showSettingsScreen = false
                showEqualizerSheet = false
                showGlobalSearch = false
                showYearSummary = false
                showAlarm = false
                showRecordings = false
                showPodcastManage = false
                showEpisodeBookmarks = false
                showYouTubeSubs = false
                showYouTubeImport = false
                showListeningStats = asked.action == LaunchActions.OPEN_STATS
                isPlayerExpanded = openPlayer
                if (openPlayer || asked.action == LaunchActions.OPEN_STATS) return@LaunchedEffect
                albumDetailStack = emptyList()
                selectedAudiobookDetailId = null
                podcastTabRequest++
                if (asked.action == LaunchActions.OPEN_PODCAST) viewModel.podcastCenter.openSavedPodcast(asked.feedUrl)
                else {
                    viewModel.podcastCenter.closePodcastFeed()
                    viewModel.podcastCenter.closePodcastDirectory()
                    viewModel.podcastCenter.openNewEpisodes()
                }
            }
            val podcastSubs by viewModel.podcastCenter.podcasts.collectAsStateWithLifecycle()
            val sharedYouTube by viewModel.podcastCenter.youTube.sharedYouTube.collectAsStateWithLifecycle()
            sharedYouTube?.let { shared ->
                SharedYouTubeDialog(
                    state = shared,
                    onFollow = { channel ->
                        viewModel.podcastCenter.youTube.dismissSharedYouTube()
                        podcastTabRequest++
                        viewModel.podcastCenter.openPodcast(channel, subscribeOnSuccess = true)
                    },
                    onOpenChannel = { channel ->
                        viewModel.podcastCenter.youTube.dismissSharedYouTube()
                        podcastTabRequest++
                        viewModel.podcastCenter.openPodcast(channel)
                    },
                    onPlayVideo = { meta, id ->
                        viewModel.podcastCenter.youTube.dismissSharedYouTube()
                        viewModel.podcastCenter.play.playPodcastEpisode(YouTubeChannels.singleVideoFeed(meta, id), 0)
                    },
                    onDismiss = viewModel.podcastCenter.youTube::dismissSharedYouTube
                )
            }
            val radioRecording by viewModel.radioRecording.collectAsStateWithLifecycle()
            val alarmConfig by viewModel.alarm.collectAsStateWithLifecycle()
            val listenBrainzState by viewModel.listenBrainz.collectAsStateWithLifecycle()
            val playlistExportLauncher = rememberLauncherForActivityResult(
                contract = ActivityResultContracts.CreateDocument("audio/x-mpegurl")
            ) { uri ->
                val id = pendingPlaylistExportId
                pendingPlaylistExportId = null
                if (uri != null && id != null) viewModel.playlists.exportPlaylistM3u(id, uri)
            }
            val playlistImportLauncher = rememberLauncherForActivityResult(
                contract = ActivityResultContracts.OpenDocument()
            ) { uri ->
                if (uri != null) {
                    val name = runCatching {
                        contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)
                            ?.use { c -> if (c.moveToFirst()) c.getString(0) else null }
                    }.getOrNull().orEmpty()
                    viewModel.playlists.importPlaylistM3u(uri, name)
                }
            }
            val playlistActions = remember {
                PlaylistActions(
                    create = viewModel.playlists::createPlaylist,
                    addTracks = viewModel.playlists::addTracksToPlaylist,
                    play = viewModel.playlists::playPlaylist,
                    removeEntry = viewModel.playlists::removePlaylistEntry,
                    moveEntry = viewModel.playlists::movePlaylistEntry,
                    rename = viewModel.playlists::renamePlaylist,
                    delete = viewModel.playlists::deletePlaylist,
                    exportM3u = { id ->
                        val name = (viewModel.playlists.playlists.value + viewModel.playlists.smartPlaylists.value).firstOrNull { it.id == id }?.name ?: "playlista"
                        pendingPlaylistExportId = id
                        playlistExportLauncher.launch("${name.replace(Regex("[\\\\/:*?\"<>|]"), "_")}.m3u8")
                    },
                    importM3u = {
                        playlistImportLauncher.launch(arrayOf("audio/x-mpegurl", "audio/mpegurl", "application/vnd.apple.mpegurl", "text/plain", "application/octet-stream"))
                    },
                    resolveEach = { p -> PlaylistCodec.resolveEach(p.entries, viewModel.libraryTracksSnapshot()) },
                    importYouTube = { showYouTubeImport = true }
                )
            }

            val bluetoothPermissionLauncher = rememberLauncherForActivityResult(
                contract = ActivityResultContracts.RequestPermission()
            ) { }

            val locationPermissionLauncher = rememberLauncherForActivityResult(
                contract = ActivityResultContracts.RequestPermission()
            ) { granted ->
                if (granted) {
                    viewModel.refreshGpsRoadNoiseTracker()
                    viewModel.showFeedback("Dopasowanie do szumu jazdy włączone.")
                } else {
                    viewModel.showFeedback("Brak uprawnień GPS — dopasowanie do szumu jazdy wypróbujesz suwakiem prędkości w Korektorze.")
                }
            }

            val toggleRoadNoiseDspWithPermission: (Boolean) -> Unit = { enabled ->
                if (enabled) {
                    val hasFine = ContextCompat.checkSelfPermission(
                        this@MainActivity,
                        Manifest.permission.ACCESS_FINE_LOCATION
                    ) == PackageManager.PERMISSION_GRANTED
                    val hasCoarse = ContextCompat.checkSelfPermission(
                        this@MainActivity,
                        Manifest.permission.ACCESS_COARSE_LOCATION
                    ) == PackageManager.PERMISSION_GRANTED
                    if (!hasFine && !hasCoarse) {
                        locationPermissionLauncher.launch(Manifest.permission.ACCESS_FINE_LOCATION)
                    }
                }
                viewModel.setRoadNoiseDspEnabled(enabled)
            }

            val optionsAudiobook = optionsAudiobookId?.let { id ->
                state.audiobooks.firstOrNull { it.id == id }
            }
            val coverEditAudiobook = coverEditAudiobookId?.let { id ->
                state.audiobooks.firstOrNull { it.id == id }
            }

            RadioDriveTheme(
                themeMode = state.settings.themeMode,
                palette = state.settings.colorPalette,
                amoledPureBlack = state.settings.amoledPureBlack
            ) {
            val heroState = remember { HeroState() }
            AppHaptics(extrasState.haptics) {
            val haptics = LocalHapticFeedback.current
            // the same touch everywhere: start, player and car mode
            val togglePlayPause: () -> Unit = { haptics.toggled(!state.isPlaying); viewModel.togglePlayPause() }
            val skipNext: () -> Unit = { haptics.step(); viewModel.skipNext() }
            val skipPrevious: () -> Unit = { haptics.step(); viewModel.skipPrevious() }
            val toggleFavourite: (() -> Unit)? = toggleCurrentFavoriteAction?.let { toggle -> { haptics.step(); toggle() } }
            val seekByDelta: (Long) -> Unit = { haptics.step(); viewModel.seekByDelta(it) }
            val musicPulse = rememberMusicPulse(
                active = extrasState.musicBackground && state.isPlaying && (isPlayerExpanded || showFullLyrics || showDesk),
                spectrum = { liveSpectrum.value }
            )
            CompositionLocalProvider(
                LocalMusicPulse provides musicPulse.takeIf { extrasState.musicBackground },
                LocalMixFromTrack provides viewModel::playMix,
                LocalPlaybackPositionMs provides playbackPositionState,
                LocalHeroState provides heroState,
                LocalGlassEffects provides extrasState.glassEffects,
                LocalPlaylists provides userPlaylists,
                LocalSmartPlaylists provides smartPlaylists,
                LocalPlaylistActions provides playlistActions,
                LocalPlaylistPicker provides { tracks: List<OfflineTrack> -> playlistPickerTracks = tracks },
                LocalTagEditor provides viewModel::openTagEditor,
                LocalRadioRecording provides RadioRecordingUi(radioRecording, viewModel::toggleRadioRecording)
            ) {
            if (showGlobalSearch) {
                val globalQuery by viewModel.globalQuery.collectAsStateWithLifecycle()
                val globalResults by viewModel.globalResults.collectAsStateWithLifecycle()
                val searchActions = GlobalSearchActions(
                    playStation = viewModel::playStation,
                    openGroup = openAlbumDetail,
                    playTrack = { track ->
                        val folderTracks = state.offlineFolders.firstOrNull { it.uriString == track.folderUriString }?.tracks.orEmpty()
                        val queue = folderTracks.ifEmpty { listOf(track) }
                        val idx = queue.indexOfFirst { it.uriString == track.uriString }.coerceAtLeast(0)
                        viewModel.playOfflineQueue(track.album.ifBlank { track.folderName }, queue, idx)
                    },
                    openAudiobook = openAudiobookDetail,
                    playBookmark = viewModel::playBookmark,
                    playPlaylist = { viewModel.playlists.playPlaylist(it) },
                    openPodcast = { sub -> viewModel.podcastCenter.openPodcast(sub); showGlobalSearch = false; podcastTabRequest++ },
                    playEpisode = viewModel.podcastCenter.play::playPodcastEpisode,
                    showInTab = { libraryFilter = it }
                )
                GlobalSearchSheet(
                    query = globalQuery,
                    results = globalResults,
                    onQueryChange = viewModel::setGlobalQuery,
                    actions = searchActions,
                    onDismiss = { showGlobalSearch = false },
                    openedFrom = searchOpenedFrom
                )
            }
            val asleepQuestion by viewModel.asleepQuestion.collectAsStateWithLifecycle()
            asleepQuestion?.takeIf { !alarmRinging }?.let { found ->
                AsleepDialog(
                    found,
                    onGoBack = { viewModel.answerAsleep(goBack = true) },
                    onStay = { viewModel.answerAsleep(goBack = false) }
                )
            }
            if (showAlarm) {
                AlarmSheet(
                    config = alarmConfig,
                    stations = state.stations,
                    playlists = userPlaylists,
                    exactAlarmsAllowed = AlarmScheduler.canScheduleExact(this@MainActivity),
                    onSave = viewModel::saveAlarm,
                    onTestNow = viewModel::testAlarm,
                    mediaMuted = remember {
                        getSystemService(android.media.AudioManager::class.java)
                            ?.getStreamVolume(android.media.AudioManager.STREAM_MUSIC) == 0
                    },
                    onOpenExactAlarmSettings = {
                        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                            quietly {
                                startActivity(
                                    Intent(android.provider.Settings.ACTION_REQUEST_SCHEDULE_EXACT_ALARM)
                                        .setData("package:$packageName".toUri())
                                )
                            }
                        }
                    },
                    onDismiss = { showAlarm = false }
                )
            }
            val tagEdit by viewModel.tagEdit.collectAsStateWithLifecycle()
            tagEdit?.let { st ->
                TagEditorSheet(
                    track = st.track,
                    tags = st.tags,
                    busy = st.busy,
                    error = st.error,
                    onSave = viewModel::saveTags,
                    onDismiss = viewModel::closeTagEditor
                )
            }
            val auditReport by viewModel.libraryAudit.collectAsStateWithLifecycle()
            val auditOpen by viewModel.libraryAuditOpen.collectAsStateWithLifecycle()
            if (auditOpen) {
                LibraryAuditSheet(
                    report = auditReport,
                    onEditTags = viewModel::openTagEditor,
                    onDeleteTrack = { pendingDeleteTarget = LibraryDeleteTarget.SingleTrack(it) },
                    onFixArtwork = { album ->
                        val all = OfflineLibraryOrganizer.allTracks(state.offlineFolders)
                        val first = album.tracks.first().uriString
                        val group = OfflineLibraryOrganizer.groupByAlbums(all, OfflineSortOrder.NAME_ASC)
                            .flatMap { g -> listOf(g) + g.subGroups }
                            .firstOrNull { g -> g.tracks.any { it.uriString == first } }
                        if (group != null) optionsAlbumGroup = group
                        else viewModel.showFeedback("Ten album nie ma tagu albumu: najpierw uzupełnij tagi.")
                    },
                    onDismiss = viewModel::closeLibraryAudit
                )
            }
            if (showYouTubeImport) {
                YouTubeImportSheet(
                    state = youTubeImportState,
                    initialText = youTubeImportText,
                    onMatchText = { text ->
                        youTubeImportText = text
                        viewModel.youTubeImport.importYouTubeText(text)
                    },
                    onPickCsv = {
                        youTubeCsvLauncher.launch(arrayOf("text/csv", "text/comma-separated-values", "text/plain", "application/vnd.ms-excel", "application/octet-stream"))
                    },
                    onSave = { name, skipped ->
                        viewModel.youTubeImport.saveYouTubeImport(name, skipped)
                        youTubeImportText = ""
                        showYouTubeImport = false
                    },
                    onReset = viewModel.youTubeImport::clearYouTubeImport,
                    onDismiss = { showYouTubeImport = false }
                )
            }
            if (showRecordings) {
                RecordingScheduleSheet(
                    schedules = extrasState.recordings,
                    stations = state.stations,
                    initialStationId = state.currentStation?.id,
                    exactAlarmsAllowed = AlarmScheduler.canScheduleExact(this@MainActivity),
                    onSave = viewModel::saveRecordingSchedule,
                    onDelete = viewModel::deleteRecordingSchedule,
                    onOpenExactAlarmSettings = {
                        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                            quietly {
                                startActivity(
                                    Intent(android.provider.Settings.ACTION_REQUEST_SCHEDULE_EXACT_ALARM)
                                        .setData("package:$packageName".toUri())
                                )
                            }
                        }
                    },
                    onDismiss = { showRecordings = false }
                )
            }
            if (showListeningStats) {
                val statsDetails by viewModel.listeningStatsDetails.collectAsStateWithLifecycle()
                StatsSheet(
                    details = statsDetails,
                    onDismiss = { showListeningStats = false },
                    onSetGoal = viewModel.settings::setDailyGoal,
                    onSetWeeklySummary = viewModel.settings::setWeeklySummary,
                    onUnsubscribePodcast = viewModel.podcastCenter.manage::unsubscribePodcast,
                    removal = podcastRemoval,
                    onUndoRemoval = viewModel.podcastCenter.manage::undoPodcastRemoval,
                    onOpenYearSummary = { showListeningStats = false; showYearSummary = true }.takeIf { yearSummaries.isNotEmpty() }
                )
            }
            playlistPickerTracks?.let { pickTracks ->
                AddToPlaylistDialog(
                    tracks = pickTracks,
                    playlists = userPlaylists,
                    onPick = { p -> viewModel.playlists.addTracksToPlaylist(p.id, pickTracks); playlistPickerTracks = null },
                    onCreate = { name -> viewModel.playlists.createPlaylist(name, pickTracks); playlistPickerTracks = null },
                    onDismiss = { playlistPickerTracks = null }
                )
            }
                // Keep MainScreen persistently mounted at the base so active tab, scroll position,
                // search query, and filters are 100% preserved across Album / Player / Settings overlays!
                BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
                    // Tablets / foldables: the player opens as a side pane next to the library instead of covering it.
                    val twoPane = isTwoPaneWindow(maxWidth, maxHeight)
                    // sideways the pages of albums and books keep the cover in a narrow column: nothing to grow into
                    val isLandscape = maxWidth > maxHeight
                    val playerPaneWidth = playerPaneWidth(maxWidth)
                    val sidePlayer = twoPane && isPlayerExpanded
                    Box(
                        modifier = if (sidePlayer) Modifier.fillMaxHeight().width(maxWidth - playerPaneWidth)
                        else Modifier.fillMaxSize()
                    ) {
                    val podcastProgress by viewModel.podcastCenter.podcastProgress.collectAsStateWithLifecycle()
                    val podcastBrowse by viewModel.podcastCenter.podcastBrowse.collectAsStateWithLifecycle()
                    val podcastLibrary by viewModel.podcastCenter.podcastLibrary.collectAsStateWithLifecycle()
                    val podcastListened by viewModel.podcastCenter.podcastListened.collectAsStateWithLifecycle()
                    val silenceSaved by viewModel.podcastCenter.silenceSaved.collectAsStateWithLifecycle()
                    val podcastActions = remember(viewModel) {
                        PodcastActions(
                            search = viewModel.podcastCenter.search::searchPodcasts,
                            addByUrl = viewModel.podcastCenter::addPodcastByUrl,
                            open = { viewModel.podcastCenter.openPodcast(it) },
                            closeFeed = viewModel.podcastCenter::closePodcastFeed,
                            subscribe = viewModel.podcastCenter::subscribePodcast,
                            unsubscribe = viewModel.podcastCenter.manage::unsubscribePodcast,
                            play = viewModel.podcastCenter.play::playPodcastEpisode,
                            markPlayed = viewModel.podcastCenter.episodes::markPodcastEpisodePlayed,
                            setPrefs = viewModel.podcastCenter::setPodcastPrefs,
                            setNotify = viewModel.podcastCenter.settings::setPodcastNotify,
                            setAutoDownload = viewModel.podcastCenter.settings::setPodcastAutoDownload,
                            loadChapters = viewModel.podcastCenter.details::loadPodcastChapters,
                            playAt = viewModel.podcastCenter.play::playPodcastEpisodeAt,
                            browseCategory = viewModel.podcastCenter::browsePodcastCategory,
                            closeDirectory = viewModel.podcastCenter::closePodcastDirectory,
                            toggleQueue = viewModel.podcastCenter.episodes::togglePodcastQueue,
                            placeInQueue = viewModel.podcastCenter.episodes::placeInPodcastQueue,
                            toggleReminder = viewModel.podcastCenter.episodes::togglePremiereReminder,
                            removeFromQueue = viewModel.podcastCenter.episodes::removeFromPodcastQueue,
                            playQueue = viewModel.podcastCenter.play::playPodcastQueue,
                            clearSearch = viewModel.podcastCenter.search::clearPodcastSearch,
                            loadLibrary = viewModel.podcastCenter::loadPodcastLibrary,
                            refreshLibrary = viewModel.podcastCenter::refreshPodcastLibrary,
                            followYouTubeChannel = viewModel.podcastCenter::followYouTubeChannel,
                            openManage = { showPodcastManage = true },
                            undoRemoval = viewModel.podcastCenter.manage::undoPodcastRemoval,
                            reviewNewYouTube = {
                                viewModel.podcastCenter.youTube.reviewNewYouTubeChannels()
                                showYouTubeSubs = true
                            },
                            dismissNewYouTube = viewModel.podcastCenter.youTube::dismissNewYouTubeChannels,
                            openPage = viewModel.podcastCenter::openPage,
                            setInboxView = viewModel.podcastCenter::setPodcastInboxView,
                            setInboxFilter = viewModel.podcastCenter::setPodcastInboxFilter,
                            markPlayedMany = viewModel.podcastCenter.episodes::markPodcastEpisodesPlayed,
                            dismissMany = viewModel.podcastCenter.episodes::dismissPodcastEpisodes,
                            queueMany = viewModel.podcastCenter.episodes::queuePodcastEpisodes,
                            download = viewModel.podcastCenter.episodes::downloadPodcastEpisode,
                            setAutoHideDays = viewModel.podcastCenter.settings::setPodcastAutoHideDays,
                            setDigest = viewModel.podcastCenter.settings::setPodcastDigest,
                            setSponsorBlock = viewModel.podcastCenter.settings::setSponsorBlock,
                            playSet = viewModel.podcastCenter.play::playPodcastSet,
                            openSettings = openPodcastSettings,
                            searchYouTube = viewModel.podcastCenter.search::searchYouTube,
                            searchEpisodes = viewModel.podcastCenter.search::searchMyEpisodes,
                            filterFeed = viewModel.podcastCenter.search::filterOpenPodcast,
                            playListenNext = viewModel.podcastCenter.play::playListenNext,
                            setGroup = viewModel.podcastCenter::setPodcastGroupFilter,
                            assignGroup = viewModel.podcastCenter.manage::setPodcastGroup,
                            clearSearches = viewModel.podcastCenter.search::clearPodcastSearches,
                            openBookmarks = { showEpisodeBookmarks = true },
                            showInfo = viewModel.podcastCenter.details::openEpisodeInfo,
                            pickLists = viewModel.podcastCenter.lists::pickEpisodeLists,
                            lists = EpisodeListActions(
                                open = viewModel.podcastCenter.lists::openEpisodeList,
                                close = viewModel.podcastCenter.lists::closeEpisodeList,
                                play = viewModel.podcastCenter.lists::playEpisodeList,
                                rename = viewModel.podcastCenter.lists::askEpisodeListName,
                                delete = viewModel.podcastCenter.lists::deleteEpisodeList,
                                place = viewModel.podcastCenter.lists::placeOnEpisodeList,
                                remove = viewModel.podcastCenter.lists::removeFromEpisodeList,
                                dropFinished = viewModel.podcastCenter.lists::dropFinishedFromEpisodeList,
                                queueAll = viewModel.podcastCenter.lists::queueEpisodeList,
                                showOnStart = viewModel.podcastCenter.lists::showListOnStart
                            ),
                            select = viewModel.podcastCenter::select,
                            selection = EpisodeSelectionActions(
                                clear = viewModel.podcastCenter::clearSelection,
                                queue = viewModel.podcastCenter.episodes::queueSelected,
                                pickLists = viewModel.podcastCenter.lists::pickListsForSelected,
                                markPlayed = viewModel.podcastCenter.episodes::markSelectedPlayed
                            )
                        )
                    }
                    val podcastTabModel = PodcastTabModel(
                        subscriptions = podcastSubs,
                        progress = podcastProgress,
                        browse = podcastBrowse,
                        library = podcastLibrary,
                        extras = extrasState,
                        actions = podcastActions,
                        removal = podcastRemoval,
                        catalog = youTubeCatalog,
                        ytNewChannels = ytNewChannels,
                        listenedMs = podcastListened,
                        silenceSavedMs = silenceSaved,
                        bookmarkCount = episodeBookmarks.size,
                        recentPlays = recentPlays
                    )
                    val episodeInfo by viewModel.podcastCenter.details.episodeInfo.collectAsStateWithLifecycle()
                    episodeInfo?.let { info ->
                        EpisodeAboutSheet(
                            info = info,
                            stored = podcastProgress[info.episode.audioUrl],
                            onPlay = { at -> viewModel.podcastCenter.details.closeEpisodeInfo(); viewModel.podcastCenter.play.playEpisodeOf(info.subscription, info.episode, at) },
                            onPickLists = { viewModel.podcastCenter.lists.pickEpisodeLists(info.subscription, info.episode) },
                            onOpenPodcast = {
                                viewModel.podcastCenter.details.closeEpisodeInfo()
                                viewModel.podcastCenter.openPodcast(info.subscription)
                            },
                            onDismiss = viewModel.podcastCenter.details::closeEpisodeInfo
                        )
                    }
                    val listPick by viewModel.podcastCenter.lists.listPick.collectAsStateWithLifecycle()
                    if (listPick.isNotEmpty()) {
                        EpisodeListPicker(
                            items = listPick,
                            queue = extrasState.podcastQueue,
                            lists = extrasState.podcastLists,
                            onToggleQueue = { viewModel.podcastCenter.episodes.toggleQueue(listPick) },
                            onToggle = { id -> viewModel.podcastCenter.lists.toggleOnEpisodeList(id, listPick) },
                            onCreate = { name -> viewModel.podcastCenter.lists.createEpisodeList(name, listPick) },
                            onDismiss = viewModel.podcastCenter.lists::closeListPick
                        )
                    }
                    val listRenamed by viewModel.podcastCenter.lists.listRenamed.collectAsStateWithLifecycle()
                    extrasState.podcastLists.firstOrNull { it.id == listRenamed }?.let { list ->
                        PlaylistNameDialog(
                            title = "Zmień nazwę",
                            initial = list.name,
                            confirmLabel = "Zapisz",
                            onConfirm = { name ->
                                viewModel.podcastCenter.lists.renameEpisodeList(list.id, name)
                                viewModel.podcastCenter.lists.askEpisodeListName(null)
                            },
                            onDismiss = { viewModel.podcastCenter.lists.askEpisodeListName(null) },
                            label = "Nazwa listy"
                        )
                    }
                    if (showPodcastManage) {
                        val manageActions = remember(viewModel) {
                            PodcastManageActions(
                                open = { sub ->
                                    showPodcastManage = false
                                    podcastTabRequest++
                                    viewModel.podcastCenter.openPodcast(sub)
                                },
                                setSort = viewModel.podcastCenter.manage::setPodcastSort,
                                assignGroup = viewModel.podcastCenter.manage::setPodcastGroup,
                                move = viewModel.podcastCenter.manage::movePodcast,
                                unsubscribe = viewModel.podcastCenter.manage::unsubscribePodcasts,
                                undo = viewModel.podcastCenter.manage::undoPodcastRemoval,
                                markAllPlayed = viewModel.podcastCenter.episodes::markPodcastPlayed,
                                deleteDownloads = viewModel.podcastCenter.manage::deletePodcastDownloads,
                                refresh = viewModel.podcastCenter::refreshPodcast,
                                exportOpml = { opmlExportLauncher.launch("3DAC-podcasty.opml") },
                                importOpml = { opmlImportLauncher.launch(arrayOf("text/x-opml", "text/xml", "application/xml", "application/octet-stream", "*/*")) },
                                importYouTube = {
                                    showPodcastManage = false
                                    showYouTubeSubs = true
                                },
                                downloadSizes = viewModel.podcastCenter.manage::podcastDownloadSizes
                            )
                        }
                        PodcastManageSheet(
                            subscriptions = podcastSubs,
                            library = podcastLibrary,
                            progress = podcastProgress,
                            extras = extrasState,
                            sortMode = extrasState.podcastSort,
                            removal = podcastRemoval,
                            actions = manageActions,
                            onDismiss = { showPodcastManage = false }
                        )
                    }
                    // Weekly, while the Podcasts tab is in use: new YouTube subscriptions (signed-in users only).
                    LaunchedEffect(podcastTabRequest, podcastSubs.size, extrasState.ytConnected) {
                        if (viewModel.podcastCenter.youTube.youTubeCheckDue()) requestYouTubeAccess(interactive = false)
                    }
                    if (showYouTubeSubs) {
                        YouTubeSubscriptionsSheet(
                            state = youTubeSubsState,
                            subscribed = podcastSubs,
                            loginOpen = youTubeCatalog.youtubeLogin,
                            connected = extrasState.ytConnected,
                            onSignIn = { requestYouTubeAccess(interactive = true) },
                            onDisconnect = viewModel.podcastCenter.youTube::disconnectYouTube,
                            onPickCsv = { youTubeSubsLauncher.launch(arrayOf("text/csv", "text/comma-separated-values", "text/plain", "application/octet-stream")) },
                            onCheckRss = viewModel.podcastCenter.youTube::checkYouTubeSubscriptionsRss,
                            onAdd = { selected, preferRss ->
                                viewModel.podcastCenter.youTube.addYouTubeChannels(selected, preferRss)
                                showYouTubeSubs = false
                            },
                            onReset = viewModel.podcastCenter.youTube::clearYouTubeSubscriptions,
                            onDismiss = { showYouTubeSubs = false }
                        )
                    }
                    MainScreen(
                        state = state,
                        podcastTab = podcastTabModel,
                        bookSeries = bookSeries,
                        podcastTabRequest = podcastTabRequest,
                        onOpenStats = { showListeningStats = true },
                        recentPlays = recentPlays,
                        onResumeRecent = viewModel::resumeRecent,
                        onRemoveRecent = viewModel::removeRecent,
                        onClearRecent = viewModel::clearRecent,
                        undoLabel = podcastUndo,
                        onUndo = viewModel.podcastCenter::undoPodcastAction,
                        remoteSearch = remoteSearch,
                        feedbackMessage = userFeedback,
                        onConsumeFeedback = viewModel::consumeUserFeedback,
                        onExpandUnifiedPlayer = { isPlayerExpanded = true },
                        onOpenEqualizer = { showEqualizerSheet = true },
                        onOpenLyrics = viewModel.lyrics::openLyricsForCurrent,
                        onOpenAlbumDetail = openAlbumDetail,
                        onOpenCurrentAlbum = openCurrentAlbumAction,
                        onQuickBookmark = {
                            haptics.step()
                            if (openCurrentPodcastAction != null) viewModel.podcastCenter.addEpisodeBookmark()
                            else viewModel.addBookmarkAtCurrentPosition("Szybka zakładka")
                        },
                        onOpenCurrentPodcast = openCurrentPodcastAction,
                        onClearRadioHistory = viewModel::clearRadioHistory,
                        onOpenGlobalSearch = { tab ->
                            viewModel.prepareGlobalSearch()
                            searchOpenedFrom = tab
                            showGlobalSearch = true
                        },
                        libraryFilter = libraryFilter,
                        onLibraryFilterShown = { libraryFilter = null },
                        podcastCount = podcastSubs.size,
                        onSaveHistoryEntryToRadar = viewModel::saveRadioHistoryEntryToRadar,
                        onRemoveSavedRadioTrack = viewModel::removeSavedRadioTrack,
                        onOpenLyricsForRawTitle = viewModel.lyrics::openLyricsForRawTitle,
                        onToggleFavoriteStation = { haptics.step(); viewModel.toggleFavoriteStation(it) },
                        onToggleFavoriteTrack = { haptics.step(); viewModel.toggleFavoriteTrack(it) },
                        onPlayStation = viewModel::playStation,
                        onPlayFolder = viewModel::playOfflineFolder,
                        onPlayQueue = viewModel::playOfflineQueue,
                        onPlayRadioLibraryMatch = viewModel::playOfflineTrackFromRadioMatch,
                        onOpenAudiobookDetail = openAudiobookDetail,
                        onPlayAudiobookQuick = { book ->
                            viewModel.playAudiobook(book, book.currentChapterIndex, book.currentPositionMs, true)
                        },
                        onOpenAudiobookOptions = { book -> optionsAudiobookId = book.id },
                        onRequestDeleteTrack = { track -> pendingDeleteTarget = LibraryDeleteTarget.SingleTrack(track) },
                        onRequestDeleteGroup = { group -> optionsAlbumGroup = group },
                        onPlayTracksNext = viewModel::playTracksNext,
                        onAddTracksToQueue = viewModel::addTracksToQueue,
                        onTogglePlayPause = togglePlayPause,
                        onSkipNext = skipNext,
                        onSkipPrevious = skipPrevious,
                        onSeekTo = viewModel::seekTo,
                        onSeekDelta = seekByDelta,
                        onTriggerManualAdSkip = viewModel::triggerManualAdSkip,
                        onCancelAdSkip = viewModel::cancelAdSkipAndReturn,
                        onAddFolderClick = { musicFolderPicker.launch(null) },
                        onRemoveFolder = viewModel::removeFolderUri,
                        onRefreshMusicLibrary = viewModel::refreshMusicLibrary,
                        onAddAudiobookFolderClick = { audiobookFolderPicker.launch(null) },
                        onRemoveAudiobookFolder = viewModel::removeAudiobookFolderUri,
                        onRefreshAudiobooksLibrary = viewModel::refreshAudiobooksLibrary,
                        onSearchRemoteStations = viewModel::searchRemoteStations,
                        onAddRemoteStation = viewModel::addRemoteStation,
                        onAddCustomStation = viewModel::addCustomStation,
                        onRemoveStation = viewModel::removeStation,
                        onToggleShuffle = { viewModel.setShuffleOffline(!state.settings.shuffleOffline) },
                        onOpenSettings = openSettings,
                        onEnterCarMode = { viewModel.setCarMode(true) },
                        onPlayMix = { haptics.step(); viewModel.playMix() },
                        showDeskHint = power.charging && state.isPlaying && !extrasState.deskOnCharger && !extrasState.deskHintHidden,
                        onOpenDesk = { showDesk = true },
                        onHideDeskHint = viewModel.settings::hideDeskHint,
                        homeLayout = extrasState.home,
                        onHomeLayoutChange = viewModel.settings::setHomeLayout,
                        showBatteryHint = extrasState.batteryHintHiddenOn != Build.MODEL,
                        onHideBatteryHint = viewModel.settings::hideBatteryHint,
                        onOpenBatteryHelp = {
                            openSettings()
                            settingsInitialSection = SettingsSection.CAR_BATTERY
                        },
                        bookSortOrder = extrasState.audiobookSort,
                        onBookSortOrderChange = viewModel.settings::setAudiobookSort,
                        alarmRinging = alarmRinging,
                        onSnoozeAlarm = viewModel::snoozeAlarm,
                        onStopAlarm = viewModel::stopAlarm,
                        bookSplit = bookSplit,
                        onCancelBookSplit = viewModel.bookSplitter::cancel
                    )

                    // Layer 2: Full-Screen Album / Artist Detail (slides horizontally)
                    HeroScreen(
                        visible = selectedAlbumDetail != null,
                        heroKey = rememberLast(albumDetailStack.firstOrNull())?.let { "album:${it.id}" }.takeUnless { isLandscape },
                        onBack = popAlbumDetail
                    ) {
                        rememberLast(selectedAlbumDetail)?.let { openedGroup ->
                            val allLiveTracksByUri = remember(state.offlineFolders) {
                                OfflineLibraryOrganizer.allTracks(state.offlineFolders).associateBy { it.uriString }
                            }
                            val liveTracks = remember(openedGroup.tracks, allLiveTracksByUri) {
                                openedGroup.tracks.mapNotNull { allLiveTracksByUri[it.uriString] }
                            }
                            val liveSubGroups = remember(openedGroup.subGroups, allLiveTracksByUri) {
                                openedGroup.subGroups.mapNotNull { sub ->
                                    val subLiveTracks = sub.tracks.mapNotNull { allLiveTracksByUri[it.uriString] }
                                    if (subLiveTracks.isEmpty()) null
                                    else sub.copy(
                                        tracks = subLiveTracks,
                                        artworkPath = subLiveTracks.firstOrNull { it.artworkPath.isNotBlank() }?.artworkPath ?: ""
                                    )
                                }
                            }
                            val liveArtwork = remember(liveTracks, liveSubGroups) {
                                liveTracks.firstOrNull { it.artworkPath.isNotBlank() }?.artworkPath
                                    ?: liveSubGroups.firstOrNull { it.artworkPath.isNotBlank() }?.artworkPath
                                    ?: ""
                            }
                            val liveGroup = remember(openedGroup, liveTracks, liveSubGroups, liveArtwork) {
                                openedGroup.copy(
                                    tracks = liveTracks,
                                    artworkPath = liveArtwork,
                                    subGroups = liveSubGroups
                                )
                            }
                            AlbumDetailScreen(
                                group = liveGroup,
                                albumInfo = albumDetailState.second,
                                isLoadingInfo = albumDetailState.first,
                                state = state,
                                onBack = popAlbumDetail,
                                onPlayTrack = { idx ->
                                    if (liveGroup.tracks.isNotEmpty()) {
                                        viewModel.playOfflineQueue(liveGroup.title, liveGroup.tracks, idx.coerceIn(0, liveGroup.tracks.lastIndex))
                                    }
                                },
                                onShufflePlay = {
                                    if (liveGroup.tracks.isNotEmpty()) {
                                        viewModel.setShuffleOffline(true)
                                        viewModel.playOfflineQueue(liveGroup.title, liveGroup.tracks.shuffled(), 0)
                                    }
                                },
                                onToggleFavoriteTrack = { haptics.step(); viewModel.toggleFavoriteTrack(it) },
                                onOpenTrackLyrics = { track -> viewModel.lyrics.openLyricsForTrack(track) },
                                onOpenSubGroup = pushAlbumSubGroup,
                                onPlaySubGroup = { sub ->
                                    if (sub.tracks.isNotEmpty()) {
                                        viewModel.playOfflineQueue("${liveGroup.title} · ${sub.title}", sub.tracks, 0)
                                    }
                                },
                                onOpenAlbumOptions = { grp -> optionsAlbumGroup = grp },
                                onDeleteTrack = { track -> pendingDeleteTarget = LibraryDeleteTarget.SingleTrack(track) },
                                onPlayTracksNext = viewModel::playTracksNext,
                                onAddTracksToQueue = viewModel::addTracksToQueue,
                                onDeleteGroup = { grp -> pendingDeleteTarget = LibraryDeleteTarget.AlbumOrGroup(grp) },
                                onExpandPlayer = { isPlayerExpanded = true }
                            )
                        }
                    }

                    // Layer 2B: Full-Screen Audiobook Detail (description, chapters, bookmarks)
                    HeroScreen(
                        visible = selectedAudiobookDetail != null,
                        heroKey = rememberLast(selectedAudiobookDetail)?.let { "book:${it.id}" }.takeUnless { isLandscape },
                        onBack = { selectedAudiobookDetailId = null }
                    ) {
                        rememberLast(selectedAudiobookDetail)?.let { book ->
                            AudiobookDetailScreen(
                                book = book,
                                bookInfo = bookDetailState.second,
                                isLoadingInfo = bookDetailState.first,
                                state = state,
                                onBack = { selectedAudiobookDetailId = null },
                                onPlayOrResume = {
                                    val isCurrent = state.activeSource == PlaybackSource.AUDIOBOOK &&
                                        state.currentAudiobook?.id == book.id
                                    if (isCurrent) {
                                        viewModel.togglePlayPause()
                                    } else if (book.isCompleted) {
                                        viewModel.playAudiobook(book, 0, 0L, applyAutoRewind = false)
                                    } else {
                                        viewModel.playAudiobook(book, book.currentChapterIndex, book.currentPositionMs, true)
                                    }
                                },
                                onPlayChapter = { chIdx, posMs ->
                                    viewModel.playAudiobook(book, chIdx, posMs, applyAutoRewind = false)
                                },
                                onSaveBookmarkNote = viewModel::updateBookmarkNote,
                                onDeleteBookmark = viewModel::deleteAudiobookBookmark,
                                onOpenFullPlayer = {
                                    if (state.activeSource != PlaybackSource.AUDIOBOOK || state.currentAudiobook?.id != book.id) {
                                        viewModel.playAudiobook(book, book.currentChapterIndex, book.currentPositionMs, true)
                                    }
                                    isPlayerExpanded = true
                                },
                                onOpenBookOptions = { optionsAudiobookId = book.id },
                                series = AudiobookSeries.seriesOf(book.id, bookSeries),
                                onOpenBook = openAudiobookDetail
                            )
                        }
                    }

                    } // end of the library column

                    // Layer 3: Unified Full-Screen Player (slides up like Spotify / Apple Music; side pane on tablets)
                    HeroScreen(
                        visible = isPlayerExpanded,
                        heroKey = "player".takeUnless { twoPane },
                        onBack = { isPlayerExpanded = false },
                        modifier = if (twoPane) Modifier.align(Alignment.TopEnd).fillMaxHeight().width(playerPaneWidth)
                        else Modifier.fillMaxSize(),
                        edge = if (twoPane) ScreenEdge.FAR_SIDE else ScreenEdge.BOTTOM
                    ) {
                        // A podcast episode gets "Opis" and "Podcast" instead of album, lyrics and shuffle.
                        val playingTrack = state.currentTrack.takeIf { state.activeSource == PlaybackSource.OFFLINE }
                        val playingEpisode = remember(playingTrack?.uriString, podcastLibraryForPlayer.feeds) {
                            viewModel.podcastCenter.podcastEpisodeFor(playingTrack)
                        }
                        val episodeDetails by viewModel.podcastCenter.details.episodeDetails.collectAsStateWithLifecycle()
                        val episodeTranscript by viewModel.podcastCenter.details.transcript.collectAsStateWithLifecycle()
                        val playingDetails = playingTrack?.let { episodeDetails[it.uriString] }
                        LaunchedEffect(playingTrack?.uriString, playingEpisode != null) {
                            if (playingTrack != null && playingEpisode != null) {
                                viewModel.podcastCenter.details.loadEpisodeDetails(playingTrack.uriString, playingEpisode.second, playingTrack.durationMs)
                            }
                        }
                        CoverTheme(state) {
                        UnifiedPlayerScreen(
                            state = state,
                            podcastInfo = playingEpisode?.let { (sub, ep) ->
                                PlayerPodcastInfo(
                                    podcastTitle = sub.title,
                                    description = playingDetails?.description?.takeIf { it.isNotBlank() } ?: ep?.description.orEmpty(),
                                    pubDateMs = ep?.pubDateMs ?: playingTrack?.lastModified ?: 0L,
                                    isSingleVideo = PodcastCodec.isSingleYouTubeVideo(playingTrack),
                                    isYouTube = playingTrack != null && YouTubeChannels.isYouTubeAudio(playingTrack.uriString),
                                    speed = extrasState.prefsFor(sub.feedUrl).speed,
                                    skipSilence = extrasState.prefsFor(sub.feedUrl).skipSilence,
                                    chapters = ep?.chapters?.takeIf { it.isNotEmpty() } ?: playingDetails?.chapters.orEmpty(),
                                    hasTranscript = !ep?.transcriptUrl.isNullOrBlank()
                                )
                            },
                            nextVolume = remember(state.currentAudiobook, bookSeries) {
                                state.currentAudiobook?.takeIf { it.isCompleted }?.let { AudiobookSeries.next(it.id, bookSeries) }
                            },
                            transcript = episodeTranscript?.takeIf { it.audioUrl == playingTrack?.uriString && !it.loading }?.lines,
                            onReadDescription = { playingTrack?.let { viewModel.podcastCenter.details.loadWholeDescription(it.uriString) } },
                            onLoadTranscript = {
                                val url = playingEpisode?.second?.transcriptUrl.orEmpty()
                                if (playingTrack != null && url.isNotBlank()) viewModel.podcastCenter.details.loadTranscript(playingTrack.uriString, url)
                            },
                            episodeBookmarks = playingTrack?.let { EpisodeBookmarks.ofEpisode(episodeBookmarks, it.uriString) }.orEmpty(),
                            onAddEpisodeBookmark = viewModel.podcastCenter::addEpisodeBookmark,
                            onDeleteEpisodeBookmark = viewModel.podcastCenter::deleteEpisodeBookmark,
                            places = remember(extrasState.places, state.activeSource, playingTrack?.uriString, state.currentAudiobook?.id) {
                                PlaceHistory.of(extrasState.places, playingTrack?.uriString ?: state.currentAudiobook?.id.takeIf { state.activeSource == PlaybackSource.AUDIOBOOK })
                            },
                            onGoToPlace = { haptics.step(); viewModel.goToPlace(it) },
                            voiceLeveling = extrasState.podcastLeveling,
                            onSetVoiceLeveling = viewModel.podcastCenter.settings::setPodcastLeveling,
                            onSetPodcastSpeed = { sp ->
                                playingEpisode?.first?.feedUrl?.let { url -> viewModel.podcastCenter.setPodcastPrefs(url, extrasState.prefsFor(url).copy(speed = sp)) }
                            },
                            onSetPodcastSkipSilence = { on ->
                                playingEpisode?.first?.feedUrl?.let { url -> viewModel.podcastCenter.setPodcastPrefs(url, extrasState.prefsFor(url).copy(skipSilence = on)) }
                            },
                            // a single shared video has no podcast page to open
                            onOpenPodcast = openCurrentPodcastAction.takeIf { playingEpisode != null },
                            inlineSyncedLyrics = inlineSyncedLyrics,
                            liveSpectrum = { liveSpectrum.value },
                            onOpenFullLyrics = { showFullLyrics = true },
                            radioLibraryMatch = activeRadioLibraryMatch,
                            onPlayRadioLibraryMatch = viewModel::playOfflineTrackFromRadioMatch,
                            onCycleAbLoop = viewModel::cycleAbLoop,
                            onCollapse = { isPlayerExpanded = false },
                            onEnterCarMode = { viewModel.setCarMode(true) },
                            onTogglePlayPause = togglePlayPause,
                            onSkipNext = skipNext,
                            onSkipPrevious = skipPrevious,
                            onSeekTo = viewModel::seekTo,
                            onSeekDelta = seekByDelta,
                            onToggleShuffle = { viewModel.setShuffleOffline(!state.settings.shuffleOffline) },
                            onCycleRepeatMode = viewModel::cycleRepeatMode,
                            onJumpToQueueIndex = { index, play -> haptics.step(); viewModel.jumpToQueueIndex(index, play) },
                            onOpenEqualizer = { showEqualizerSheet = true },
                            onOpenLyrics = viewModel.lyrics::openLyricsForCurrent,
                            onOpenCurrentAlbum = openCurrentAlbumAction,
                            onOpenCurrentBookDetail = openCurrentBookDetailAction,
                            onToggleCurrentFavorite = toggleFavourite,
                            onTriggerManualAdSkip = viewModel::triggerManualAdSkip,
                            onCancelAdSkip = viewModel::cancelAdSkipAndReturn,
                            onPlayAudiobookChapter = { book, chIdx, posMs ->
                                viewModel.playAudiobook(book, chIdx, posMs, applyAutoRewind = false)
                            },
                            onSetAudiobookSpeed = viewModel::setAudiobookPlaybackSpeed,
                            onSetAudiobookAudioFx = viewModel::setAudiobookAudioFx,
                            onSetSleepTimerMinutes = viewModel::setSleepTimerMinutes,
                            onSleepAtEpisodeChapterEnd = { starts -> playingTrack?.let { viewModel.setSleepAtEpisodeChapterEnd(it.uriString, starts) } },
                            onAddBookmark = viewModel::addBookmarkAtCurrentPosition,
                            onDeleteBookmark = viewModel::deleteAudiobookBookmark,
                            onOpenBookOptions = { book -> optionsAudiobookId = book.id },
                            onOpenSettings = openSettings,
                            onRadioGoLive = viewModel::radioGoLive,
                            onRadioSaveSong = viewModel::radioSaveSong,
                            onClearRadioHistory = viewModel::clearRadioHistory,
                            onSaveHistoryEntryToRadar = viewModel::saveRadioHistoryEntryToRadar,
                            onRemoveSavedRadioTrack = viewModel::removeSavedRadioTrack,
                            onOpenLyricsForRawTitle = viewModel.lyrics::openLyricsForRawTitle
                        )
                        }
                    }

                    // Layer 4: Full-Screen Categorized Settings (slides horizontally)
                    AnimatedVisibility(
                        visible = showSettingsScreen,
                        enter = slideInHorizontally(tween(240)) { it / 3 } + fadeIn(tween(220)),
                        exit = slideOutHorizontally(tween(200)) { it / 3 } + fadeOut(tween(180))
                    ) {
                        SettingsScreen(
                            state = state,
                            cacheSizeBytes = cachedSizeBytes,
                            hiddenLibraryCount = hiddenLibraryCount,
                            shizukuStatus = shizukuStatus,
                            appUpdateState = appUpdateState,
                            onClose = { showSettingsScreen = false },
                            onOpenEqualizer = { showEqualizerSheet = true },
                            onShowStartupIntroChange = viewModel.settings::setShowStartupIntro,
                            onReplayIntroNow = {
                                showSettingsScreen = false
                                forceReplayIntro = true
                            },
                            onRoadNoiseDspChange = toggleRoadNoiseDspWithPermission,
                            onCarCabinProfileChange = viewModel.settings::setCarCabinProfile,
                            onCheckForUpdates = viewModel::checkForAppUpdates,
                            onDownloadUpdate = viewModel::downloadAppUpdate,
                            onInstallUpdate = viewModel::installDownloadedUpdate,
                            onOpenGitHubReleases = viewModel::openGitHubReleasesPage,
                            onAutoSourceEqChange = viewModel.settings::setAutoSourceEqEnabled,
                            onBitPerfectDirectChange = viewModel.settings::setBitPerfectDirect,
                            onPsychoacousticContourChange = viewModel.settings::setPsychoacousticContourEnabled,
                            onPerDeviceAudioProfilesChange = viewModel.settings::setPerDeviceAudioProfilesEnabled,
                            onResumeLastSessionChange = viewModel.settings::setResumeLastSessionOnStart,
                            onAutoPlayOnStartupChange = viewModel.settings::setAutoPlayOnStartup,
                            onCarCompressorChange = viewModel.settings::setCarCompressorEnabled,
                            onLimiterChange = viewModel.settings::setLimiterEnabled,
                            onAutoParkingBookmarkChange = viewModel.settings::setAutoParkingBookmarkEnabled,
                            onSleepShakeExtendChange = viewModel.settings::setSleepShakeExtend,
                            onAskAfterSleepChange = viewModel.settings::setAskAfterSleep,
                            onCrossfadeSecondsChange = viewModel.settings::setCrossfadeSeconds,
                            onTrueCrossfadeChange = viewModel.settings::setTrueCrossfade,
                            onRadioTimeshiftChange = viewModel.settings::setRadioTimeshift,
                            onSelectEqPreset = viewModel.settings::applyEqPreset,
                            onCycleRepeatMode = viewModel::cycleRepeatMode,
                            onToggleShuffle = { viewModel.setShuffleOffline(!state.settings.shuffleOffline) },
                            onThemeModeChange = viewModel.settings::setThemeMode,
                            onColorPaletteChange = viewModel.settings::setColorPalette,
                            onAmoledPureBlackChange = viewModel.settings::setAmoledPureBlack,
                            onGlassEffectsChange = viewModel.settings::setGlassEffects,
                            onHapticsChange = viewModel.settings::setHaptics,
                            onMusicBackgroundChange = viewModel.settings::setMusicBackground,
                            onDeskOnChargerChange = viewModel.settings::setDeskOnCharger,
                            onHomeLayoutChange = viewModel.settings::setHomeLayout,
                            onOpenDesk = { showDesk = true },
                            onTabOrderChange = viewModel.settings::setTabOrder,
                            onStartupTabChange = viewModel.settings::setStartupTab,
                            onDefaultMusicCategoryChange = viewModel.settings::setDefaultMusicCategory,
                            onDefaultAudiobookFilterChange = viewModel.settings::setDefaultAudiobookFilter,
                            onGridColumnsChange = viewModel.settings::setGridColumns,
                            onAdSkipEnabledChange = viewModel.settings::setAdSkipEnabled,
                            onAcousticAdDetectionChange = viewModel.settings::setAcousticAdDetectionEnabled,
                            onAdSkipActionChange = viewModel.settings::setAdSkipAction,
                            onAdSkipSecondsChange = viewModel.settings::setAdManualSkipSeconds,
                            onAdKeywordsChange = viewModel.settings::setAdKeywords,
                            onPatronUrlChange = viewModel.settings::setPatron357Url,
                            onFallbackFolderChange = viewModel.settings::setFallbackFolderUri,
                            onCarKeepScreenOnChange = viewModel.settings::setCarModeKeepScreenOn,
                            onBluetoothAutoPlayChange = { enabled ->
                                if (enabled && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                                    val granted = ContextCompat.checkSelfPermission(
                                        this@MainActivity,
                                        Manifest.permission.BLUETOOTH_CONNECT
                                    ) == PackageManager.PERMISSION_GRANTED
                                    if (!granted) {
                                        bluetoothPermissionLauncher.launch(Manifest.permission.BLUETOOTH_CONNECT)
                                    }
                                }
                                viewModel.settings.setBluetoothAutoPlay(enabled)
                            },
                            onFetchCoversOnlineChange = viewModel.settings::setFetchCoversOnline,
                            onAudiobookAutoRewindChange = viewModel.settings::setAudiobookAutoRewindSec,
                            onAddMusicFolder = { musicFolderPicker.launch(null) },
                            onRemoveMusicFolder = viewModel::removeFolderUri,
                            onAddAudiobookFolder = { audiobookFolderPicker.launch(null) },
                            onRemoveAudiobookFolder = viewModel::removeAudiobookFolderUri,
                            onRestoreDefaultStations = viewModel::restoreDefaultStations,
                            onRefreshAllLibraries = {
                                viewModel.refreshMusicLibrary()
                                viewModel.refreshAudiobooksLibrary()
                            },
                            onRestoreHiddenLibraryItems = viewModel::restoreHiddenLibraryItems,
                            onResetMusicCoversAndRescan = viewModel.covers::resetAllMusicCoversAndRescan,
                            onClearMetadataCache = viewModel::clearOnlineMetadataCaches,
                            onExportBackup = {
                                val stamp = SimpleDateFormat("yyyy-MM-dd", Locale.US).format(Date())
                                backupExportLauncher.launch("3DAC-Player-kopia-$stamp.json")
                            },
                            listeningStatsLabel = listeningStatsLabel,
                            onOpenListeningStats = { showListeningStats = true },
                            alarmLabel = alarmSummary(alarmConfig),
                            onOpenAlarm = { showAlarm = true },
                            onOpenRecordings = { showRecordings = true },
                            onOpenLibraryAudit = viewModel::runLibraryAudit,
                            listenBrainz = listenBrainzState,
                            onConnectListenBrainz = viewModel::connectListenBrainz,
                            onDisconnectListenBrainz = viewModel::disconnectListenBrainz,
                            onListenBrainzEnabledChange = viewModel::setListenBrainzEnabled,
                            onFlushListenBrainz = viewModel::flushListenBrainz,
                            onImportBackup = { backupImportLauncher.launch(arrayOf("application/json", "text/plain", "application/octet-stream")) },
                            extras = extrasState,
                            onPickAutoBackupFolder = { autoBackupFolderLauncher.launch(null) },
                            onAutoBackupEnabledChange = viewModel.settings::setAutoBackupEnabled,
                            onAutoBackupNow = viewModel.backup::runAutoBackupNow,
                            syncActions = syncActions,
                            onRefreshBatteryStatus = viewModel::refreshBatteryStatus,
                            onRefreshShizuku = viewModel::refreshShizukuStatus,
                            onRequestShizukuPermission = viewModel::requestShizukuPermission,
                            onApplyShizukuOemGuard = viewModel::applyOemGuardWithShizuku,
                            onInspectShizukuAudio = viewModel::inspectAudioOutputWithShizuku,
                            salonActions = salonActions,
                            hearingActions = hearingActions,
                            podcastActions = settingsPodcastActions,
                            initialSection = settingsInitialSection
                        )
                    }

                    // Layer 4a: "Podsumowanie roku"
                    FadeLayer(visible = showYearSummary && yearSummaries.isNotEmpty(), onBack = { showYearSummary = false }) {
                        YearSummaryScreen(
                            years = yearSummaries,
                            onClose = { showYearSummary = false },
                            onError = viewModel::showFeedback
                        )
                    }

                    // Layer 4b: the words of the song on the whole screen
                    FadeLayer(visible = showFullLyrics, onBack = { showFullLyrics = false }) {
                        CoverTheme(state) {
                            LyricsFullScreen(
                                state = state,
                                lines = inlineSyncedLyrics,
                                onClose = { showFullLyrics = false },
                                onSeekTo = viewModel::seekTo,
                                onTogglePlayPause = togglePlayPause,
                                onSkipPrevious = skipPrevious,
                                onSkipNext = skipNext,
                                offsetMs = lyricsOffsetMs,
                                onMove = viewModel.lyrics::moveLyrics
                            )
                        }
                    }

                    // Layer 4c: "Na biurko"
                    FadeLayer(visible = showDesk, onBack = closeDesk) {
                        CoverTheme(state) {
                            DeskModeScreen(
                                state = state,
                                power = power,
                                alarmTime = nextAlarmTime(alarmConfig),
                                onClose = closeDesk,
                                onTogglePlayPause = togglePlayPause,
                                onSkipPrevious = skipPrevious,
                                onSkipNext = skipNext,
                                onSeekDelta = seekByDelta,
                                banner = { if (alarmRinging) AlarmRingingCard(viewModel::snoozeAlarm, viewModel::stopAlarm) }
                            )
                        }
                    }

                    // Layer 5: Car Mode Cockpit (highest priority overlay)
                    FadeLayer(visible = state.isCarMode, onBack = { viewModel.setCarMode(false) }) {
                        CoverTheme(state) {
                        CarModeScreen(
                            state = state,
                            feedbackMessage = userFeedback,
                            onConsumeFeedback = viewModel::consumeUserFeedback,
                            onExitCarMode = { viewModel.setCarMode(false) },
                            onToggleNightDimmer = viewModel.settings::setCarNightDimmer,
                            onSaveCarTiles = viewModel.settings::setCarTiles,
                            onTogglePlayPause = togglePlayPause,
                            onSkipNext = skipNext,
                            onSkipPrevious = skipPrevious,
                            onSeekDelta = seekByDelta,
                            onPlayStation = viewModel::playStation,
                            onPlayFolder = { folder -> viewModel.playOfflineFolder(folder, 0) },
                            onPlayAlbum = { album -> viewModel.playOfflineQueue(album.title, album.tracks, 0) },
                            onPlayFavoritesMusic = viewModel::playFavoriteTracks,
                            onPlayAudiobook = { book ->
                                viewModel.playAudiobook(book, book.currentChapterIndex, book.currentPositionMs, true)
                            },
                            onQuickBookmark = { viewModel.addBookmarkAtCurrentPosition("Zapisano w Trybie Auta") },
                            onSaveRadioTrackRadar = viewModel::saveCurrentRadioTrackToRadar,
                            onTriggerManualAdSkip = viewModel::triggerManualAdSkip,
                            onCancelAdSkip = viewModel::cancelAdSkipAndReturn
                        )
                        }
                    }

                    // Layer 6: Flagship 3-Segment Neon Play Intro Animation (non-blocking, tappable to skip)
                    if (forceReplayIntro || (!introCompleted && state.settings.showStartupIntro)) {
                        NeonIntroOverlay(
                            onFinished = {
                                introCompleted = true
                                forceReplayIntro = false
                            }
                        )
                    }
                }

                // Shared modal sheets available from both MainScreen and UnifiedPlayerScreen
                optionsAudiobook?.let { book ->
                    AudiobookOptionsSheet(
                        book = book,
                        onDismiss = { optionsAudiobookId = null },
                        onSearchCoverOnline = {
                            viewModel.covers.resetCoverSearchState()
                            coverEditAudiobookId = book.id
                        },
                        onPickCoverGallery = {
                            viewModel.covers.resetCoverSearchState()
                            coverEditAudiobookId = book.id
                            galleryCoverPicker.launch("image/*")
                        },
                        onToggleCompleted = { viewModel.setAudiobookCompleted(book.id, !book.isCompleted) },
                        onRenameBook = { t, a -> viewModel.renameAudiobook(book.id, t, a) },
                        onResetProgress = { viewModel.resetAudiobookProgress(book.id) },
                        onClearCover = { viewModel.covers.clearAudiobookCover(book.id) },
                        onDeleteBook = { pendingDeleteTarget = LibraryDeleteTarget.AudiobookItem(book) },
                        seriesChoice = extrasState.bookSeries[book.id],
                        onSetSeries = { viewModel.settings.setBookSeries(book.id, it) },
                        onSplitBySilence = { viewModel.bookSplitter.split(book) },
                        onJoinParts = { viewModel.bookSplitter.join(book) }
                    )
                }

                pendingDeleteTarget?.let { target ->
                    LibraryDeleteConfirmDialog(
                        target = target,
                        onConfirm = { scope ->
                            viewModel.deleteLibraryTarget(target, scope)
                            if (target is LibraryDeleteTarget.AlbumOrGroup && selectedAlbumDetail?.id == target.group.id) {
                                popAlbumDetail()
                            }
                            if (target is LibraryDeleteTarget.AudiobookItem && selectedAudiobookDetailId == target.book.id) {
                                selectedAudiobookDetailId = null
                            }
                            pendingDeleteTarget = null
                        },
                        onDismiss = { pendingDeleteTarget = null }
                    )
                }

                coverEditAudiobook?.let { book ->
                    CoverSearchAndCropDialog(
                        book = book,
                        searchState = coverSearch,
                        pendingCropBitmap = coverSearch.pendingCropBitmap,
                        isLoadingBitmap = coverSearch.isLoadingBitmap,
                        onSearch = viewModel.covers::searchBookCovers,
                        onPickGallery = { galleryCoverPicker.launch("image/*") },
                        onSelectCandidate = viewModel.covers::downloadCoverForCrop,
                        onSelectRawImageUrl = viewModel.covers::downloadRawImageUrlForCrop,
                        onBackToSearch = viewModel.covers::clearPendingCropBitmap,
                        onSaveCropped = { bmp, l, t, w, h ->
                            viewModel.covers.saveCroppedBookCover(book.id, bmp, l, t, w, h)
                            coverEditAudiobookId = null
                        },
                        onDismiss = {
                            viewModel.covers.resetCoverSearchState()
                            coverEditAudiobookId = null
                        }
                    )
                }

                optionsAlbumGroup?.let { group ->
                    AlbumOptionsSheet(
                        group = group,
                        onDismiss = { optionsAlbumGroup = null },
                        onSearchCoverOnline = {
                            viewModel.covers.resetCoverSearchState()
                            coverEditAudiobookId = null
                            coverEditAlbumGroup = group
                        },
                        onPickCoverGallery = {
                            viewModel.covers.resetCoverSearchState()
                            coverEditAudiobookId = null
                            coverEditAlbumGroup = group
                            galleryCoverPicker.launch("image/*")
                        },
                        onClearCover = { viewModel.covers.clearAlbumCover(group) },
                        onDeleteGroup = { pendingDeleteTarget = LibraryDeleteTarget.AlbumOrGroup(group) },
                        onPlayNext = { viewModel.playTracksNext(group.tracks) },
                        onAddToQueue = { viewModel.addTracksToQueue(group.tracks) }
                    )
                }

                coverEditAlbumGroup?.let { group ->
                    val albumInitialQuery = remember(group.id) {
                        val distinctArtists = group.tracks
                            .map { it.artist.trim() }
                            .filter { it.isNotBlank() && !it.equals("Nieznany wykonawca", ignoreCase = true) }
                            .distinctBy { it.lowercase() }
                        val singleArtist = if (distinctArtists.size in 1..2) distinctArtists.first() else ""
                        listOf(singleArtist, group.title)
                            .filter { it.isNotBlank() }
                            .joinToString(" ")
                    }
                    CoverSearchAndCropDialog(
                        targetKey = "album:${group.id}",
                        initialQuery = albumInitialQuery,
                        searchPlaceholder = "Nazwa płyty / wykonawca...",
                        searchState = coverSearch,
                        pendingCropBitmap = coverSearch.pendingCropBitmap,
                        isLoadingBitmap = coverSearch.isLoadingBitmap,
                        onSearch = viewModel.covers::searchAlbumCovers,
                        onPickGallery = { galleryCoverPicker.launch("image/*") },
                        onSelectCandidate = viewModel.covers::downloadCoverForCrop,
                        onSelectRawImageUrl = viewModel.covers::downloadRawImageUrlForCrop,
                        onBackToSearch = viewModel.covers::clearPendingCropBitmap,
                        onSaveCropped = { bmp, l, t, w, h ->
                            viewModel.covers.saveCroppedAlbumCover(group, bmp, l, t, w, h)
                            coverEditAlbumGroup = null
                        },
                        onDismiss = {
                            viewModel.covers.resetCoverSearchState()
                            coverEditAlbumGroup = null
                        }
                    )
                }

                if (showEqualizerSheet) {
                    EqualizerSheet(
                        settings = state.settings,
                        audioFormat = state.audioFormat,
                        masteringTelemetry = masteringTelemetry,
                        activeVehicleSpeedKmh = state.activeVehicleSpeedKmh,
                        roadSubBassBoostDb = state.roadSubBassBoostDb,
                        roadVocalBoostDb = state.roadVocalBoostDb,
                        outputRoute = shizukuStatus.outputRoute,
                        activeDeviceProfileLabel = state.activeDeviceProfileLabel,
                        activeDeviceKey = state.activeDeviceKey,
                        autoEqProfiles = extrasState.autoEqByDevice,
                        onImportAutoEq = {
                            pendingAutoEqDevice = state.activeDeviceKey
                            quietly { autoEqLauncher.launch(arrayOf("text/plain", "text/*", "application/octet-stream")) }
                        },
                        onRemoveAutoEq = viewModel.settings::removeAutoEq,
                        onDismiss = { showEqualizerSheet = false },
                        onToggleBitPerfect = viewModel.settings::setBitPerfectDirect,
                        onToggleEq = viewModel.settings::setEqEnabled,
                        onSelectPreset = viewModel.settings::applyEqPreset,
                        onChangeBands = viewModel.settings::setEqCustomBands,
                        onChangeBassBoost = viewModel.settings::setBassBoostStrength,
                        onToggleAutoHeadroom = viewModel.settings::setAutoHeadroomEnabled,
                        onTogglePsychoacousticContour = viewModel.settings::setPsychoacousticContourEnabled,
                        onToggleRoadNoiseDsp = toggleRoadNoiseDspWithPermission,
                        onSelectCarCabinProfile = viewModel.settings::setCarCabinProfile,
                        onChangeSimulatedSpeedKmh = viewModel.settings::setSimulatedSpeedKmh,
                        onChangeStereoWidth = viewModel.settings::setStereoWidthPercent,
                        onToggleCrossfeed = viewModel.settings::setCrossfeedEnabled,
                        onSelectReplayGainMode = viewModel.settings::setReplayGainMode,
                        onChangeReplayGainPreamp = viewModel.settings::setReplayGainPreampDb,
                        onChangeTubeWarmth = viewModel.settings::setTubeWarmthPercent,
                        onToggleCarCompressor = viewModel.settings::setCarCompressorEnabled,
                        onToggleLimiter = viewModel.settings::setLimiterEnabled,
                        onRefreshOutputRoute = viewModel::inspectAudioOutputWithShizuku
                    )
                }

                if (lyricsState.isOpen) {
                    LyricsSheet(
                        lyricsState = lyricsState,
                        onDismiss = viewModel.lyrics::closeLyrics,
                        onRetrySearch = viewModel.lyrics::retryLyricsSearch,
                        onFullScreen = { viewModel.lyrics.closeLyrics(); showFullLyrics = true }.takeIf { inlineSyncedLyrics.isNotEmpty() },
                        onSeekToMs = viewModel::seekTo,
                        onMove = viewModel.lyrics::moveLyrics,
                        onCopiedNotice = viewModel::showFeedback
                    )
                }
            }
            }
            }
        }
    }

    override fun onResume() {
        super.onResume()
        viewModel.refreshBatteryStatus()
        viewModel.refreshShizukuStatus()
        PlaybackEngineBridge.touched()
        viewModel.checkAsleep()
    }

    override fun onStart() {
        super.onStart()
        viewModel.backup.syncProgressNow(silent = true)
    }

    override fun onStop() {
        // Leaving the app hands the latest positions to the other devices.
        if (!isChangingConfigurations) viewModel.backup.syncProgressNow(silent = true)
        super.onStop()
    }

    /**
     * Salon mode, automatic detection: the microphone service may only start while the app is
     * visible, so it is (re)started whenever the app comes to the foreground with it switched on.
     */
    private fun startSalonListenerWhenVisible() {
        lifecycleScope.launch {
            repeatOnLifecycle(Lifecycle.State.STARTED) {
                viewModel.extras
                    .map { it.salon.enabled && it.salon.autoDetect }
                    .distinctUntilChanged()
                    .collect { on -> if (on) SalonListenerService.start(this@MainActivity) }
            }
        }
    }

    private fun requestNotificationPermissionIfNeeded() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            val granted = ContextCompat.checkSelfPermission(
                this,
                Manifest.permission.POST_NOTIFICATIONS
            ) == PackageManager.PERMISSION_GRANTED
            if (!granted) {
                notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
            }
        }
    }
}

private const val YOUTUBE_LOGIN_UNAVAILABLE =
    "Logowanie przez Google się nie udało albo zostało anulowane. Jeśli Google pokazał „Dostęp zablokowany” " +
        "(aplikacja czeka na zatwierdzenie), to konto musi być dopisane jako tester. Możesz też wczytać plik subscriptions.csv z Google Takeout."
