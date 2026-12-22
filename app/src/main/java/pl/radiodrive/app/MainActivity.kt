package pl.radiodrive.app

import pl.radiodrive.app.model.OfflineTrack
import pl.radiodrive.app.ui.screens.AddToPlaylistDialog
import pl.radiodrive.app.ui.screens.LocalPlaylistPicker
import pl.radiodrive.app.ui.screens.LocalPlaylistActions
import pl.radiodrive.app.ui.screens.LocalPlaylists
import pl.radiodrive.app.ui.screens.LocalSmartPlaylists
import pl.radiodrive.app.ui.screens.PlaylistActions
import android.Manifest
import android.content.Intent
import androidx.core.net.toUri
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.ui.platform.LocalHapticFeedback
import pl.radiodrive.app.ui.components.AppHaptics
import pl.radiodrive.app.ui.components.HeroScreen
import pl.radiodrive.app.ui.components.HeroState
import pl.radiodrive.app.ui.components.LocalHeroState
import pl.radiodrive.app.ui.components.ScreenEdge
import pl.radiodrive.app.ui.components.FadeLayer
import pl.radiodrive.app.ui.components.LocalMusicPulse
import pl.radiodrive.app.ui.components.rememberMusicPulse
import pl.radiodrive.app.ui.components.rememberLast
import pl.radiodrive.app.ui.components.step
import pl.radiodrive.app.ui.components.toggled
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
import androidx.compose.ui.Alignment
import androidx.compose.ui.platform.LocalWindowInfo
import pl.radiodrive.app.ui.isTwoPaneWindow
import pl.radiodrive.app.ui.playerPaneWidth
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import pl.radiodrive.app.data.LibraryDeleteTarget
import pl.radiodrive.app.data.OfflineLibraryOrganizer
import pl.radiodrive.app.data.SmartLibraryEngine
import pl.radiodrive.app.model.OfflineGroup
import pl.radiodrive.app.model.PlaybackSource
import pl.radiodrive.app.ui.DeskMode
import pl.radiodrive.app.ui.RadioDriveViewModel
import pl.radiodrive.app.ui.rememberPowerState
import pl.radiodrive.app.ui.components.LibraryDeleteConfirmDialog
import pl.radiodrive.app.ui.components.LocalPlaybackPositionMs
import pl.radiodrive.app.ui.components.NeonIntroOverlay
import pl.radiodrive.app.ui.screens.AlbumDetailScreen
import pl.radiodrive.app.ui.screens.AlbumOptionsSheet
import pl.radiodrive.app.ui.screens.AudiobookDetailScreen
import pl.radiodrive.app.ui.screens.AudiobookOptionsSheet
import pl.radiodrive.app.ui.screens.CarModeScreen
import pl.radiodrive.app.ui.screens.CoverSearchAndCropDialog
import pl.radiodrive.app.ui.screens.EqualizerSheet
import pl.radiodrive.app.ui.screens.LyricsSheet
import pl.radiodrive.app.ui.screens.MainScreen
import pl.radiodrive.app.ui.screens.SettingsScreen
import pl.radiodrive.app.ui.screens.UnifiedPlayerScreen
import pl.radiodrive.app.ui.theme.RadioDriveTheme
import pl.radiodrive.app.util.quietly

class MainActivity : ComponentActivity() {

    private val viewModel: RadioDriveViewModel by viewModels()

    /** Set by the Salon quick tile: open Settings → Salon mode. */
    private val salonSettingsRequest = mutableStateOf(false)
    /** Set when a YouTube or RSS link is shared to 3DAC Player via Android's Share sheet. */
    private val sharedPodcastUrlRequest = mutableStateOf<String?>(null)
    /** Bumped by the "Nowe odcinki" widget header: open Podcasts → Nowe. */
    private val newEpisodesRequest = androidx.compose.runtime.mutableIntStateOf(0)

    /** The last touch, for "Na biurko" that opens when the phone is left alone. */
    private var lastTouchMs = 0L

    override fun onUserInteraction() {
        super.onUserInteraction()
        lastTouchMs = android.os.SystemClock.elapsedRealtime()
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
            android.provider.MediaStore.INTENT_ACTION_MEDIA_PLAY_FROM_SEARCH ->
                viewModel.playFromSearch(intent.getStringExtra(android.app.SearchManager.QUERY).orEmpty())
            LaunchActions.RESUME -> viewModel.resumePlayback()
            LaunchActions.LISTEN_NEXT -> viewModel.playListenNext()
            LaunchActions.PLAY_RADIO -> viewModel.playLastStation()
            LaunchActions.RESUME_AUDIOBOOK -> viewModel.resumeLatestAudiobook()
            LaunchActions.CAR_MODE -> viewModel.setCarMode(true)
            LaunchActions.SALON_SETTINGS -> salonSettingsRequest.value = true
            LaunchActions.OPEN_NEW_EPISODES -> newEpisodesRequest.intValue++
            LaunchActions.PLAY_NEW_EPISODE -> {
                val feedUrl = intent.getStringExtra(LaunchActions.EXTRA_FEED_URL).orEmpty()
                val audioUrl = intent.getStringExtra(LaunchActions.EXTRA_AUDIO_URL).orEmpty()
                if (feedUrl.isNotBlank() && audioUrl.isNotBlank()) viewModel.podcastCenter.playNewEpisode(feedUrl, audioUrl)
            }
            Intent.ACTION_SEND -> {
                val shared = intent.getStringExtra(Intent.EXTRA_TEXT).orEmpty()
                val url = pl.radiodrive.app.data.YouTubeLinkResolver.extractFirstUrl(shared)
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
            val coverSearch by viewModel.coverSearch.collectAsStateWithLifecycle()
            val userFeedback by viewModel.userFeedback.collectAsStateWithLifecycle()
            val lyricsState by viewModel.lyricsState.collectAsStateWithLifecycle()
            val inlineSyncedLyrics by viewModel.inlineSyncedLyrics.collectAsStateWithLifecycle()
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
            var settingsInitialSection by remember { mutableStateOf<pl.radiodrive.app.ui.screens.SettingsSection?>(null) }
            val salonRequested by salonSettingsRequest
            androidx.compose.runtime.LaunchedEffect(salonRequested) {
                if (salonRequested) {
                    settingsInitialSection = pl.radiodrive.app.ui.screens.SettingsSection.SALON
                    showSettingsScreen = true
                    salonSettingsRequest.value = false
                }
            }
            val salonActions = remember {
                pl.radiodrive.app.ui.screens.SalonActions(
                    update = viewModel::updateSalon,
                    openCalibration = viewModel::openSalonCalibration,
                    calibration = viewModel.salonCalibration,
                    saveCalibration = viewModel::saveSalonCalibration,
                    deleteProfile = viewModel::deleteSalonProfile,
                    startListening = { pl.radiodrive.app.audio.SalonListenerService.start(this@MainActivity) }
                )
            }
            val hearingActions = remember {
                pl.radiodrive.app.ui.screens.HearingActions(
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
                settingsInitialSection = pl.radiodrive.app.ui.screens.SettingsSection.PODCASTS
                showSettingsScreen = true
            }
            val settingsPodcastActions = remember(viewModel) {
                pl.radiodrive.app.ui.screens.PodcastActions(
                    search = {}, addByUrl = {}, open = {}, closeFeed = {}, subscribe = {}, unsubscribe = {},
                    play = { _, _ -> }, markPlayed = { _, _ -> },
                    setNotify = viewModel.podcastCenter::setPodcastNotify,
                    setAutoDownload = viewModel.podcastCenter::setPodcastAutoDownload,
                    setDownloadLimit = viewModel.podcastCenter::setPodcastDownloadLimit,
                    setPrefetchNext = viewModel.podcastCenter::setPodcastPrefetchNext,
                    downloadsUsed = viewModel.podcastCenter::podcastDownloadsUsed,
                    clearDownloads = viewModel.podcastCenter::clearPodcastDownloads,
                    setAutoHideDays = viewModel.podcastCenter::setPodcastAutoHideDays,
                    setDigest = viewModel.podcastCenter::setPodcastDigest,
                    setSponsorBlock = viewModel.podcastCenter::setSponsorBlock,
                    setContinueQueue = viewModel.podcastCenter::setPodcastContinueQueue,
                    setYouTubeApiKey = viewModel.podcastCenter::setYouTubeApiKey,
                    setLeveling = viewModel.podcastCenter::setPodcastLeveling,
                    setForYou = viewModel.podcastCenter::setPodcastForYou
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
            var podcastTabRequest by rememberSaveable { androidx.compose.runtime.mutableIntStateOf(0) }
            val offlineTrack = state.currentTrack.takeIf { state.activeSource == PlaybackSource.OFFLINE }
            val openCurrentPodcastAction: (() -> Unit)? = if (pl.radiodrive.app.data.PodcastCodec.isEpisode(offlineTrack)) {
                {
                    viewModel.podcastCenter.podcastEpisodeFor(offlineTrack)?.let { (sub, _) ->
                        isPlayerExpanded = false
                        podcastTabRequest++
                        viewModel.podcastCenter.openPodcast(sub)
                    }
                }
            } else null
            // podcasts have their own page instead of an album
            val openCurrentAlbumAction: (() -> Unit)? = if (offlineTrack != null && !pl.radiodrive.app.data.PodcastCodec.isPodcastTrack(offlineTrack)) {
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
                    viewModel.loadGalleryCoverForCrop(uri)
                }
            }

            val backupExportLauncher = rememberLauncherForActivityResult(
                contract = ActivityResultContracts.CreateDocument("application/json")
            ) { uri -> if (uri != null) viewModel.exportBackup(uri) }
            val backupImportLauncher = rememberLauncherForActivityResult(
                contract = ActivityResultContracts.OpenDocument()
            ) { uri -> if (uri != null) viewModel.importBackup(uri) }
            val autoBackupFolderLauncher = rememberLauncherForActivityResult(
                contract = ActivityResultContracts.OpenDocumentTree()
            ) { uri -> if (uri != null) viewModel.setAutoBackupFolder(uri) }
            val syncCreateLauncher = rememberLauncherForActivityResult(
                contract = ActivityResultContracts.CreateDocument("application/json")
            ) { uri -> if (uri != null) viewModel.setSyncFile(uri) }
            val syncPickLauncher = rememberLauncherForActivityResult(
                contract = ActivityResultContracts.OpenDocument()
            ) { uri -> if (uri != null) viewModel.setSyncFile(uri) }
            val syncActions = remember(viewModel) {
                pl.radiodrive.app.ui.screens.ProgressSyncActions(
                    createFile = { syncCreateLauncher.launch(pl.radiodrive.app.data.ProgressSync.FILE_NAME) },
                    pickFile = { syncPickLauncher.launch(arrayOf("application/json", "text/plain", "application/octet-stream")) },
                    syncNow = { viewModel.syncProgressNow() },
                    setAuto = viewModel::setSyncAuto,
                    disconnect = viewModel::disconnectSync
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
                lastTouchMs = android.os.SystemClock.elapsedRealtime()
                while (true) {
                    val left = lastTouchMs + DeskMode.IDLE_MS - android.os.SystemClock.elapsedRealtime()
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
            ) { uri -> if (uri != null && pendingAutoEqDevice.isNotBlank()) viewModel.importAutoEq(uri, pendingAutoEqDevice) }

            // ---- User playlists (export / import M3U, "add to playlist" picker) ----
            val userPlaylists by viewModel.playlists.collectAsStateWithLifecycle()
            val smartPlaylists by viewModel.smartPlaylists.collectAsStateWithLifecycle()
            var pendingPlaylistExportId by rememberSaveable { mutableStateOf<String?>(null) }
            var playlistPickerTracks by remember { mutableStateOf<List<OfflineTrack>?>(null) }
            var showListeningStats by rememberSaveable { mutableStateOf(false) }
            val yearSummaries by viewModel.yearSummaries.collectAsStateWithLifecycle()
            var showYearSummary by rememberSaveable { mutableStateOf(false) }
            var showAlarm by rememberSaveable { mutableStateOf(false) }
            var showRecordings by rememberSaveable { mutableStateOf(false) }
            val newEpisodesAsked by newEpisodesRequest
            androidx.compose.runtime.LaunchedEffect(newEpisodesAsked) {
                if (newEpisodesAsked > 0) {
                    viewModel.podcastCenter.openPodcastInbox()
                    podcastTabRequest++
                }
            }
            // ---- Podcasts: "Zarządzaj", OPML, YouTube subscriptions from Takeout ----
            var showPodcastManage by rememberSaveable { mutableStateOf(false) }
            var showEpisodeBookmarks by rememberSaveable { mutableStateOf(false) }
            val episodeBookmarks by viewModel.podcastCenter.episodeBookmarks.collectAsStateWithLifecycle()
            if (showEpisodeBookmarks) {
                pl.radiodrive.app.ui.screens.EpisodeBookmarksSheet(
                    bookmarks = episodeBookmarks,
                    onPlay = { showEpisodeBookmarks = false; viewModel.podcastCenter.playEpisodeBookmark(it) },
                    onDelete = viewModel.podcastCenter::deleteEpisodeBookmark,
                    onDismiss = { showEpisodeBookmarks = false }
                )
            }
            val podcastLibraryForPlayer by viewModel.podcastCenter.podcastLibrary.collectAsStateWithLifecycle()
            val youTubeCatalog by viewModel.podcastCenter.youTubeCatalog.collectAsStateWithLifecycle()
            val recentPlays by viewModel.recentPlays.collectAsStateWithLifecycle()
            val podcastUndo by viewModel.podcastCenter.podcastUndo.collectAsStateWithLifecycle()
            var showYouTubeSubs by rememberSaveable { mutableStateOf(false) }
            val podcastRemoval by viewModel.podcastCenter.podcastRemoval.collectAsStateWithLifecycle()
            val youTubeSubsState by viewModel.podcastCenter.youTubeSubs.collectAsStateWithLifecycle()
            val opmlExportLauncher = rememberLauncherForActivityResult(
                contract = ActivityResultContracts.CreateDocument("text/x-opml")
            ) { uri -> if (uri != null) viewModel.podcastCenter.exportOpml(uri) }
            val opmlImportLauncher = rememberLauncherForActivityResult(
                contract = ActivityResultContracts.OpenDocument()
            ) { uri -> if (uri != null) viewModel.podcastCenter.importOpml(uri) }
            // ---- Google sign-in for the YouTube subscriptions list (read-only) ----
            val youTubeAuthLauncher = rememberLauncherForActivityResult(
                contract = ActivityResultContracts.StartIntentSenderForResult()
            ) { result ->
                val token = runCatching {
                    com.google.android.gms.auth.api.identity.Identity.getAuthorizationClient(this@MainActivity)
                        .getAuthorizationResultFromIntent(result.data).accessToken
                }.getOrNull()
                if (token != null) viewModel.podcastCenter.onYouTubeAccessToken(token, interactive = true)
                else viewModel.podcastCenter.onYouTubeLoginFailed(YOUTUBE_LOGIN_UNAVAILABLE)
            }
            /** [interactive]: may show Google's account and consent screens; otherwise only a silent refresh. */
            fun requestYouTubeAccess(interactive: Boolean) {
                if (interactive) viewModel.podcastCenter.onYouTubeLoginStarted()
                val request = com.google.android.gms.auth.api.identity.AuthorizationRequest.builder()
                    .setRequestedScopes(listOf(com.google.android.gms.common.api.Scope(pl.radiodrive.app.data.YouTubeApi.SCOPE)))
                    .build()
                runCatching {
                    com.google.android.gms.auth.api.identity.Identity.getAuthorizationClient(this@MainActivity)
                        .authorize(request)
                        .addOnSuccessListener { auth ->
                            val pending = auth.pendingIntent
                            when {
                                auth.hasResolution() && pending != null -> if (interactive) {
                                    youTubeAuthLauncher.launch(androidx.activity.result.IntentSenderRequest.Builder(pending.intentSender).build())
                                }
                                auth.accessToken != null -> viewModel.podcastCenter.onYouTubeAccessToken(auth.accessToken!!, interactive)
                                interactive -> viewModel.podcastCenter.onYouTubeLoginFailed(YOUTUBE_LOGIN_UNAVAILABLE)
                            }
                        }
                        .addOnFailureListener { if (interactive) viewModel.podcastCenter.onYouTubeLoginFailed(YOUTUBE_LOGIN_UNAVAILABLE) }
                }.onFailure { if (interactive) viewModel.podcastCenter.onYouTubeLoginFailed(YOUTUBE_LOGIN_UNAVAILABLE) }
            }
            val ytNewChannels by viewModel.podcastCenter.ytNewChannels.collectAsStateWithLifecycle()
            val youTubeSubsLauncher = rememberLauncherForActivityResult(
                contract = ActivityResultContracts.OpenDocument()
            ) { uri -> if (uri != null) viewModel.podcastCenter.loadYouTubeSubscriptions(uri) }
            var showYouTubeImport by rememberSaveable { mutableStateOf(false) }
            var youTubeImportText by rememberSaveable { mutableStateOf("") }
            val youTubeImportState by viewModel.youTubeImport.collectAsStateWithLifecycle()
            val youTubeCsvLauncher = rememberLauncherForActivityResult(
                contract = ActivityResultContracts.OpenDocument()
            ) { uri ->
                if (uri != null) {
                    val name = runCatching {
                        contentResolver.query(uri, arrayOf(android.provider.OpenableColumns.DISPLAY_NAME), null, null, null)
                            ?.use { c -> if (c.moveToFirst()) c.getString(0) else null }
                    }.getOrNull().orEmpty()
                    viewModel.importYouTubeCsv(uri, name)
                }
            }
            val sharedPodcastUrl by sharedPodcastUrlRequest
            androidx.compose.runtime.LaunchedEffect(sharedPodcastUrl) {
                val url = sharedPodcastUrl
                if (!url.isNullOrBlank()) {
                    if (pl.radiodrive.app.data.YouTubeTrackImport.isPlaylistShare(url)) {
                        // A shared YouTube Music playlist: match its songs to the library, not a podcast.
                        youTubeImportText = url
                        showYouTubeImport = true
                        viewModel.importYouTubeText(url)
                    } else if (pl.radiodrive.app.data.YouTubeLinkResolver.isYouTubeUrl(url)) {
                        // A channel or video from the YouTube app: one-tap "Dodać kanał?".
                        viewModel.podcastCenter.prepareSharedYouTube(url)
                    } else {
                        podcastTabRequest++
                        viewModel.podcastCenter.addPodcastByUrl(url)
                    }
                    sharedPodcastUrlRequest.value = null
                }
            }
            var showGlobalSearch by rememberSaveable { mutableStateOf(false) }
            val podcastSubs by viewModel.podcastCenter.podcasts.collectAsStateWithLifecycle()
            val sharedYouTube by viewModel.podcastCenter.sharedYouTube.collectAsStateWithLifecycle()
            sharedYouTube?.let { shared ->
                pl.radiodrive.app.ui.screens.SharedYouTubeDialog(
                    state = shared,
                    onFollow = { channel ->
                        viewModel.podcastCenter.dismissSharedYouTube()
                        podcastTabRequest++
                        viewModel.podcastCenter.openPodcast(channel, subscribeOnSuccess = true)
                    },
                    onOpenChannel = { channel ->
                        viewModel.podcastCenter.dismissSharedYouTube()
                        podcastTabRequest++
                        viewModel.podcastCenter.openPodcast(channel)
                    },
                    onPlayVideo = { meta, id ->
                        viewModel.podcastCenter.dismissSharedYouTube()
                        viewModel.podcastCenter.playPodcastEpisode(pl.radiodrive.app.data.YouTubeChannels.singleVideoFeed(meta, id), 0)
                    },
                    onDismiss = viewModel.podcastCenter::dismissSharedYouTube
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
                if (uri != null && id != null) viewModel.exportPlaylistM3u(id, uri)
            }
            val playlistImportLauncher = rememberLauncherForActivityResult(
                contract = ActivityResultContracts.OpenDocument()
            ) { uri ->
                if (uri != null) {
                    val name = runCatching {
                        contentResolver.query(uri, arrayOf(android.provider.OpenableColumns.DISPLAY_NAME), null, null, null)
                            ?.use { c -> if (c.moveToFirst()) c.getString(0) else null }
                    }.getOrNull().orEmpty()
                    viewModel.importPlaylistM3u(uri, name)
                }
            }
            val playlistActions = remember {
                PlaylistActions(
                    create = viewModel::createPlaylist,
                    addTracks = viewModel::addTracksToPlaylist,
                    play = viewModel::playPlaylist,
                    removeEntry = viewModel::removePlaylistEntry,
                    moveEntry = viewModel::movePlaylistEntry,
                    rename = viewModel::renamePlaylist,
                    delete = viewModel::deletePlaylist,
                    exportM3u = { id ->
                        val name = (viewModel.playlists.value + viewModel.smartPlaylists.value).firstOrNull { it.id == id }?.name ?: "playlista"
                        pendingPlaylistExportId = id
                        playlistExportLauncher.launch("${name.replace(Regex("[\\\\/:*?\"<>|]"), "_")}.m3u8")
                    },
                    importM3u = {
                        playlistImportLauncher.launch(arrayOf("audio/x-mpegurl", "audio/mpegurl", "application/vnd.apple.mpegurl", "text/plain", "application/octet-stream"))
                    },
                    resolveEach = { p -> pl.radiodrive.app.data.PlaylistCodec.resolveEach(p.entries, viewModel.libraryTracksSnapshot()) },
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
                    viewModel.showFeedback("GPS Akustyka Jazdy aktywna — kompensacja szumu drogi działa w 64-bit DSP.")
                } else {
                    viewModel.showFeedback("Brak uprawnień GPS — możesz nadal testować Akustykę Jazdy suwakiem symulatora w Studio DSP.")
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
                pl.radiodrive.app.ui.screens.LocalMixFromTrack provides viewModel::playMix,
                LocalPlaybackPositionMs provides playbackPositionState,
                LocalHeroState provides heroState,
                pl.radiodrive.app.ui.components.LocalGlassEffects provides extrasState.glassEffects,
                LocalPlaylists provides userPlaylists,
                LocalSmartPlaylists provides smartPlaylists,
                LocalPlaylistActions provides playlistActions,
                LocalPlaylistPicker provides { tracks: List<OfflineTrack> -> playlistPickerTracks = tracks },
                pl.radiodrive.app.ui.screens.LocalTagEditor provides viewModel::openTagEditor,
                pl.radiodrive.app.audio.LocalRadioRecording provides pl.radiodrive.app.audio.RadioRecordingUi(radioRecording, viewModel::toggleRadioRecording)
            ) {
            if (showGlobalSearch) {
                val globalQuery by viewModel.globalQuery.collectAsStateWithLifecycle()
                val globalResults by viewModel.globalResults.collectAsStateWithLifecycle()
                val searchActions = pl.radiodrive.app.ui.screens.GlobalSearchActions(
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
                    playPlaylist = { viewModel.playPlaylist(it) },
                    openPodcast = { sub -> viewModel.podcastCenter.openPodcast(sub); showGlobalSearch = false; podcastTabRequest++ },
                    playEpisode = viewModel.podcastCenter::playPodcastEpisode
                )
                pl.radiodrive.app.ui.screens.GlobalSearchSheet(
                    query = globalQuery,
                    results = globalResults,
                    onQueryChange = viewModel::setGlobalQuery,
                    actions = searchActions,
                    onDismiss = { showGlobalSearch = false }
                )
            }
            if (showAlarm) {
                pl.radiodrive.app.ui.screens.AlarmSheet(
                    config = alarmConfig,
                    stations = state.stations,
                    playlists = userPlaylists,
                    exactAlarmsAllowed = pl.radiodrive.app.alarm.AlarmScheduler.canScheduleExact(this@MainActivity),
                    onSave = viewModel::saveAlarm,
                    onTestNow = viewModel::testAlarm,
                    mediaMuted = remember {
                        getSystemService(android.media.AudioManager::class.java)
                            ?.getStreamVolume(android.media.AudioManager.STREAM_MUSIC) == 0
                    },
                    onOpenExactAlarmSettings = {
                        if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.S) {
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
                pl.radiodrive.app.ui.screens.TagEditorSheet(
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
                pl.radiodrive.app.ui.screens.LibraryAuditSheet(
                    report = auditReport,
                    onEditTags = viewModel::openTagEditor,
                    onDeleteTrack = { pendingDeleteTarget = LibraryDeleteTarget.SingleTrack(it) },
                    onFixArtwork = { album ->
                        val all = OfflineLibraryOrganizer.allTracks(state.offlineFolders)
                        val first = album.tracks.first().uriString
                        val group = OfflineLibraryOrganizer.groupByAlbums(all, pl.radiodrive.app.model.OfflineSortOrder.NAME_ASC)
                            .flatMap { g -> listOf(g) + g.subGroups }
                            .firstOrNull { g -> g.tracks.any { it.uriString == first } }
                        if (group != null) optionsAlbumGroup = group
                        else viewModel.showFeedback("Ten album nie ma tagu albumu: najpierw uzupełnij tagi.")
                    },
                    onDismiss = viewModel::closeLibraryAudit
                )
            }
            if (showYouTubeImport) {
                pl.radiodrive.app.ui.screens.YouTubeImportSheet(
                    state = youTubeImportState,
                    initialText = youTubeImportText,
                    onMatchText = { text ->
                        youTubeImportText = text
                        viewModel.importYouTubeText(text)
                    },
                    onPickCsv = {
                        youTubeCsvLauncher.launch(arrayOf("text/csv", "text/comma-separated-values", "text/plain", "application/vnd.ms-excel", "application/octet-stream"))
                    },
                    onSave = { name, skipped ->
                        viewModel.saveYouTubeImport(name, skipped)
                        youTubeImportText = ""
                        showYouTubeImport = false
                    },
                    onReset = viewModel::clearYouTubeImport,
                    onDismiss = { showYouTubeImport = false }
                )
            }
            if (showRecordings) {
                pl.radiodrive.app.ui.screens.RecordingScheduleSheet(
                    schedules = extrasState.recordings,
                    stations = state.stations,
                    initialStationId = state.currentStation?.id,
                    exactAlarmsAllowed = pl.radiodrive.app.alarm.AlarmScheduler.canScheduleExact(this@MainActivity),
                    onSave = viewModel::saveRecordingSchedule,
                    onDelete = viewModel::deleteRecordingSchedule,
                    onOpenExactAlarmSettings = {
                        if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.S) {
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
                pl.radiodrive.app.ui.screens.StatsSheet(
                    details = statsDetails,
                    onDismiss = { showListeningStats = false },
                    onSetGoal = viewModel::setDailyGoal,
                    onSetWeeklySummary = viewModel::setWeeklySummary,
                    onUnsubscribePodcast = viewModel.podcastCenter::unsubscribePodcast,
                    removal = podcastRemoval,
                    onUndoRemoval = viewModel.podcastCenter::undoPodcastRemoval,
                    onOpenYearSummary = { showListeningStats = false; showYearSummary = true }.takeIf { yearSummaries.isNotEmpty() }
                )
            }
            playlistPickerTracks?.let { pickTracks ->
                AddToPlaylistDialog(
                    tracks = pickTracks,
                    playlists = userPlaylists,
                    onPick = { p -> viewModel.addTracksToPlaylist(p.id, pickTracks); playlistPickerTracks = null },
                    onCreate = { name -> viewModel.createPlaylist(name, pickTracks); playlistPickerTracks = null },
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
                        pl.radiodrive.app.ui.screens.PodcastActions(
                            search = viewModel.podcastCenter::searchPodcasts,
                            addByUrl = viewModel.podcastCenter::addPodcastByUrl,
                            open = { viewModel.podcastCenter.openPodcast(it) },
                            closeFeed = viewModel.podcastCenter::closePodcastFeed,
                            subscribe = viewModel.podcastCenter::subscribePodcast,
                            unsubscribe = viewModel.podcastCenter::unsubscribePodcast,
                            play = viewModel.podcastCenter::playPodcastEpisode,
                            markPlayed = viewModel.podcastCenter::markPodcastEpisodePlayed,
                            setPrefs = viewModel.podcastCenter::setPodcastPrefs,
                            setNotify = viewModel.podcastCenter::setPodcastNotify,
                            setAutoDownload = viewModel.podcastCenter::setPodcastAutoDownload,
                            loadChapters = viewModel.podcastCenter::loadPodcastChapters,
                            playAt = viewModel.podcastCenter::playPodcastEpisodeAt,
                            browseCategory = viewModel.podcastCenter::browsePodcastCategory,
                            closeDirectory = viewModel.podcastCenter::closePodcastDirectory,
                            toggleQueue = viewModel.podcastCenter::togglePodcastQueue,
                            moveQueue = viewModel.podcastCenter::movePodcastQueue,
                            removeFromQueue = viewModel.podcastCenter::removeFromPodcastQueue,
                            playQueue = viewModel.podcastCenter::playPodcastQueue,
                            clearSearch = viewModel.podcastCenter::clearPodcastSearch,
                            loadLibrary = viewModel.podcastCenter::loadPodcastLibrary,
                            refreshLibrary = viewModel.podcastCenter::refreshPodcastLibrary,
                            followYouTubeChannel = viewModel.podcastCenter::followYouTubeChannel,
                            openManage = { showPodcastManage = true },
                            undoRemoval = viewModel.podcastCenter::undoPodcastRemoval,
                            reviewNewYouTube = {
                                viewModel.podcastCenter.reviewNewYouTubeChannels()
                                showYouTubeSubs = true
                            },
                            dismissNewYouTube = viewModel.podcastCenter::dismissNewYouTubeChannels,
                            openInbox = viewModel.podcastCenter::openPodcastInbox,
                            closeInbox = viewModel.podcastCenter::closePodcastInbox,
                            setInboxView = viewModel.podcastCenter::setPodcastInboxView,
                            setInboxFilter = viewModel.podcastCenter::setPodcastInboxFilter,
                            markPlayedMany = viewModel.podcastCenter::markPodcastEpisodesPlayed,
                            dismissMany = viewModel.podcastCenter::dismissPodcastEpisodes,
                            queueMany = viewModel.podcastCenter::queuePodcastEpisodes,
                            download = viewModel.podcastCenter::downloadPodcastEpisode,
                            setAutoHideDays = viewModel.podcastCenter::setPodcastAutoHideDays,
                            setDigest = viewModel.podcastCenter::setPodcastDigest,
                            setSponsorBlock = viewModel.podcastCenter::setSponsorBlock,
                            playSet = viewModel.podcastCenter::playPodcastSet,
                            openSettings = openPodcastSettings,
                            searchYouTube = viewModel.podcastCenter::searchYouTube,
                            searchEpisodes = viewModel.podcastCenter::searchMyEpisodes,
                            filterFeed = viewModel.podcastCenter::filterOpenPodcast,
                            playListenNext = viewModel.podcastCenter::playListenNext,
                            setGroup = viewModel.podcastCenter::setPodcastGroupFilter,
                            assignGroup = viewModel.podcastCenter::setPodcastGroup,
                            clearSearches = viewModel.podcastCenter::clearPodcastSearches,
                            openBookmarks = { showEpisodeBookmarks = true }
                        )
                    }
                    val podcastTabModel = pl.radiodrive.app.ui.screens.PodcastTabModel(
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
                    if (showPodcastManage) {
                        val manageActions = remember(viewModel) {
                            pl.radiodrive.app.ui.screens.PodcastManageActions(
                                open = { sub ->
                                    showPodcastManage = false
                                    podcastTabRequest++
                                    viewModel.podcastCenter.openPodcast(sub)
                                },
                                setSort = viewModel.podcastCenter::setPodcastSort,
                                assignGroup = viewModel.podcastCenter::setPodcastGroup,
                                move = viewModel.podcastCenter::movePodcast,
                                unsubscribe = viewModel.podcastCenter::unsubscribePodcasts,
                                undo = viewModel.podcastCenter::undoPodcastRemoval,
                                markAllPlayed = viewModel.podcastCenter::markPodcastPlayed,
                                deleteDownloads = viewModel.podcastCenter::deletePodcastDownloads,
                                refresh = viewModel.podcastCenter::refreshPodcast,
                                exportOpml = { opmlExportLauncher.launch("3DAC-podcasty.opml") },
                                importOpml = { opmlImportLauncher.launch(arrayOf("text/x-opml", "text/xml", "application/xml", "application/octet-stream", "*/*")) },
                                importYouTube = {
                                    showPodcastManage = false
                                    showYouTubeSubs = true
                                },
                                downloadSizes = viewModel.podcastCenter::podcastDownloadSizes
                            )
                        }
                        pl.radiodrive.app.ui.screens.PodcastManageSheet(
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
                    androidx.compose.runtime.LaunchedEffect(podcastTabRequest, podcastSubs.size, extrasState.ytConnected) {
                        if (viewModel.podcastCenter.youTubeCheckDue()) requestYouTubeAccess(interactive = false)
                    }
                    if (showYouTubeSubs) {
                        pl.radiodrive.app.ui.screens.YouTubeSubscriptionsSheet(
                            state = youTubeSubsState,
                            subscribed = podcastSubs,
                            loginOpen = youTubeCatalog.youtubeLogin,
                            connected = extrasState.ytConnected,
                            onSignIn = { requestYouTubeAccess(interactive = true) },
                            onDisconnect = viewModel.podcastCenter::disconnectYouTube,
                            onPickCsv = { youTubeSubsLauncher.launch(arrayOf("text/csv", "text/comma-separated-values", "text/plain", "application/octet-stream")) },
                            onCheckRss = viewModel.podcastCenter::checkYouTubeSubscriptionsRss,
                            onAdd = { selected, preferRss ->
                                viewModel.podcastCenter.addYouTubeChannels(selected, preferRss)
                                showYouTubeSubs = false
                            },
                            onReset = viewModel.podcastCenter::clearYouTubeSubscriptions,
                            onDismiss = { showYouTubeSubs = false }
                        )
                    }
                    MainScreen(
                        state = state,
                        podcastTab = podcastTabModel,
                        bookSeries = bookSeries,
                        podcastTabRequest = podcastTabRequest,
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
                        onOpenLyrics = viewModel::openLyricsForCurrent,
                        onOpenAlbumDetail = openAlbumDetail,
                        onOpenCurrentAlbum = openCurrentAlbumAction,
                        onQuickBookmark = {
                            haptics.step()
                            if (openCurrentPodcastAction != null) viewModel.podcastCenter.addEpisodeBookmark()
                            else viewModel.addBookmarkAtCurrentPosition("Szybka zakładka")
                        },
                        onOpenCurrentPodcast = openCurrentPodcastAction,
                        onClearRadioHistory = viewModel::clearRadioHistory,
                        onOpenGlobalSearch = {
                            viewModel.prepareGlobalSearch()
                            showGlobalSearch = true
                        },
                        podcastCount = podcastSubs.size,
                        onSaveHistoryEntryToRadar = viewModel::saveRadioHistoryEntryToRadar,
                        onRemoveSavedRadioTrack = viewModel::removeSavedRadioTrack,
                        onOpenLyricsForRawTitle = viewModel::openLyricsForRawTitle,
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
                        onHideDeskHint = viewModel::hideDeskHint,
                        showBatteryHint = extrasState.batteryHintHiddenOn != android.os.Build.MODEL,
                        onHideBatteryHint = viewModel::hideBatteryHint,
                        onOpenBatteryHelp = {
                            openSettings()
                            settingsInitialSection = pl.radiodrive.app.ui.screens.SettingsSection.CAR_BATTERY
                        },
                        bookSortOrder = extrasState.audiobookSort,
                        onBookSortOrderChange = viewModel::setAudiobookSort,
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
                                onOpenTrackLyrics = { track -> viewModel.openLyricsForTrack(track) },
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
                                series = pl.radiodrive.app.data.AudiobookSeries.seriesOf(book.id, bookSeries),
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
                        val episodeDetails by viewModel.podcastCenter.episodeDetails.collectAsStateWithLifecycle()
                        val episodeTranscript by viewModel.podcastCenter.transcript.collectAsStateWithLifecycle()
                        val playingDetails = playingTrack?.let { episodeDetails[it.uriString] }
                        androidx.compose.runtime.LaunchedEffect(playingTrack?.uriString, playingEpisode != null) {
                            if (playingTrack != null && playingEpisode != null) {
                                viewModel.podcastCenter.loadEpisodeDetails(playingTrack.uriString, playingEpisode.second, playingTrack.durationMs)
                            }
                        }
                        pl.radiodrive.app.ui.components.CoverTheme(state) {
                        UnifiedPlayerScreen(
                            state = state,
                            podcastInfo = playingEpisode?.let { (sub, ep) ->
                                pl.radiodrive.app.ui.screens.PlayerPodcastInfo(
                                    podcastTitle = sub.title,
                                    description = playingDetails?.description?.takeIf { it.isNotBlank() } ?: ep?.description.orEmpty(),
                                    pubDateMs = ep?.pubDateMs ?: playingTrack?.lastModified ?: 0L,
                                    isSingleVideo = pl.radiodrive.app.data.PodcastCodec.isSingleYouTubeVideo(playingTrack),
                                    isYouTube = playingTrack != null && pl.radiodrive.app.data.YouTubeChannels.isYouTubeAudio(playingTrack.uriString),
                                    speed = extrasState.prefsFor(sub.feedUrl).speed,
                                    skipSilence = extrasState.prefsFor(sub.feedUrl).skipSilence,
                                    chapters = ep?.chapters?.takeIf { it.isNotEmpty() } ?: playingDetails?.chapters.orEmpty(),
                                    hasTranscript = !ep?.transcriptUrl.isNullOrBlank()
                                )
                            },
                            nextVolume = remember(state.currentAudiobook, bookSeries) {
                                state.currentAudiobook?.takeIf { it.isCompleted }?.let { pl.radiodrive.app.data.AudiobookSeries.next(it.id, bookSeries) }
                            },
                            transcript = episodeTranscript?.takeIf { it.audioUrl == playingTrack?.uriString && !it.loading }?.lines,
                            onLoadTranscript = {
                                val url = playingEpisode?.second?.transcriptUrl.orEmpty()
                                if (playingTrack != null && url.isNotBlank()) viewModel.podcastCenter.loadTranscript(playingTrack.uriString, url)
                            },
                            episodeBookmarks = playingTrack?.let { pl.radiodrive.app.data.EpisodeBookmarks.ofEpisode(episodeBookmarks, it.uriString) }.orEmpty(),
                            onAddEpisodeBookmark = viewModel.podcastCenter::addEpisodeBookmark,
                            onDeleteEpisodeBookmark = viewModel.podcastCenter::deleteEpisodeBookmark,
                            voiceLeveling = extrasState.podcastLeveling,
                            onSetVoiceLeveling = viewModel.podcastCenter::setPodcastLeveling,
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
                            onOpenLyrics = viewModel::openLyricsForCurrent,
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
                            onRadioSaveSong = viewModel::radioSaveSong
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
                            onShowStartupIntroChange = viewModel::setShowStartupIntro,
                            onReplayIntroNow = {
                                showSettingsScreen = false
                                forceReplayIntro = true
                            },
                            onRoadNoiseDspChange = toggleRoadNoiseDspWithPermission,
                            onCarCabinProfileChange = viewModel::setCarCabinProfile,
                            onCheckForUpdates = viewModel::checkForAppUpdates,
                            onDownloadUpdate = viewModel::downloadAppUpdate,
                            onInstallUpdate = viewModel::installDownloadedUpdate,
                            onOpenGitHubReleases = viewModel::openGitHubReleasesPage,
                            onAutoSourceEqChange = viewModel::setAutoSourceEqEnabled,
                            onBitPerfectDirectChange = viewModel::setBitPerfectDirect,
                            onPsychoacousticContourChange = viewModel::setPsychoacousticContourEnabled,
                            onPerDeviceAudioProfilesChange = viewModel::setPerDeviceAudioProfilesEnabled,
                            onResumeLastSessionChange = viewModel::setResumeLastSessionOnStart,
                            onAutoPlayOnStartupChange = viewModel::setAutoPlayOnStartup,
                            onCarCompressorChange = viewModel::setCarCompressorEnabled,
                            onLimiterChange = viewModel::setLimiterEnabled,
                            onAutoParkingBookmarkChange = viewModel::setAutoParkingBookmarkEnabled,
                            onSleepShakeExtendChange = viewModel::setSleepShakeExtend,
                            onCrossfadeSecondsChange = viewModel::setCrossfadeSeconds,
                            onTrueCrossfadeChange = viewModel::setTrueCrossfade,
                            onRadioTimeshiftChange = viewModel::setRadioTimeshift,
                            onSelectEqPreset = viewModel::applyEqPreset,
                            onCycleRepeatMode = viewModel::cycleRepeatMode,
                            onToggleShuffle = { viewModel.setShuffleOffline(!state.settings.shuffleOffline) },
                            onThemeModeChange = viewModel::setThemeMode,
                            onColorPaletteChange = viewModel::setColorPalette,
                            onAmoledPureBlackChange = viewModel::setAmoledPureBlack,
                            onGlassEffectsChange = viewModel::setGlassEffects,
                            onHapticsChange = viewModel::setHaptics,
                            onMusicBackgroundChange = viewModel::setMusicBackground,
                            onDeskOnChargerChange = viewModel::setDeskOnCharger,
                            onOpenDesk = { showDesk = true },
                            onOpenYearSummary = { showYearSummary = true }.takeIf { yearSummaries.isNotEmpty() },
                            onTabOrderChange = viewModel::setTabOrder,
                            onStartupTabChange = viewModel::setStartupTab,
                            onDefaultMusicCategoryChange = viewModel::setDefaultMusicCategory,
                            onDefaultAudiobookFilterChange = viewModel::setDefaultAudiobookFilter,
                            onGridColumnsChange = viewModel::setGridColumns,
                            onAdSkipEnabledChange = viewModel::setAdSkipEnabled,
                            onAcousticAdDetectionChange = viewModel::setAcousticAdDetectionEnabled,
                            onAdSkipActionChange = viewModel::setAdSkipAction,
                            onAdSkipSecondsChange = viewModel::setAdManualSkipSeconds,
                            onAdKeywordsChange = viewModel::setAdKeywords,
                            onPatronUrlChange = viewModel::setPatron357Url,
                            onFallbackFolderChange = viewModel::setFallbackFolderUri,
                            onCarKeepScreenOnChange = viewModel::setCarModeKeepScreenOn,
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
                                viewModel.setBluetoothAutoPlay(enabled)
                            },
                            onFetchCoversOnlineChange = viewModel::setFetchCoversOnline,
                            onAudiobookAutoRewindChange = viewModel::setAudiobookAutoRewindSec,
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
                            onResetMusicCoversAndRescan = viewModel::resetAllMusicCoversAndRescan,
                            onClearMetadataCache = viewModel::clearOnlineMetadataCaches,
                            onExportBackup = {
                                val stamp = java.text.SimpleDateFormat("yyyy-MM-dd", java.util.Locale.US).format(java.util.Date())
                                backupExportLauncher.launch("3DAC-Player-kopia-$stamp.json")
                            },
                            listeningStatsLabel = listeningStatsLabel,
                            onOpenListeningStats = { showListeningStats = true },
                            alarmLabel = pl.radiodrive.app.ui.screens.alarmSummary(alarmConfig),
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
                            onAutoBackupEnabledChange = viewModel::setAutoBackupEnabled,
                            onAutoBackupNow = viewModel::runAutoBackupNow,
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
                        pl.radiodrive.app.ui.screens.YearSummaryScreen(
                            years = yearSummaries,
                            onClose = { showYearSummary = false },
                            onError = viewModel::showFeedback
                        )
                    }

                    // Layer 4b: the words of the song on the whole screen
                    FadeLayer(visible = showFullLyrics, onBack = { showFullLyrics = false }) {
                        pl.radiodrive.app.ui.components.CoverTheme(state) {
                            pl.radiodrive.app.ui.screens.LyricsFullScreen(
                                state = state,
                                lines = inlineSyncedLyrics,
                                onClose = { showFullLyrics = false },
                                onSeekTo = viewModel::seekTo,
                                onTogglePlayPause = togglePlayPause,
                                onSkipPrevious = skipPrevious,
                                onSkipNext = skipNext
                            )
                        }
                    }

                    // Layer 4c: "Na biurko"
                    FadeLayer(visible = showDesk, onBack = closeDesk) {
                        pl.radiodrive.app.ui.components.CoverTheme(state) {
                            pl.radiodrive.app.ui.screens.DeskModeScreen(
                                state = state,
                                power = power,
                                alarmTime = pl.radiodrive.app.ui.screens.nextAlarmTime(alarmConfig),
                                onClose = closeDesk,
                                onTogglePlayPause = togglePlayPause,
                                onSkipPrevious = skipPrevious,
                                onSkipNext = skipNext,
                                onSeekDelta = seekByDelta,
                                banner = { if (alarmRinging) pl.radiodrive.app.ui.screens.AlarmRingingCard(viewModel::snoozeAlarm, viewModel::stopAlarm) }
                            )
                        }
                    }

                    // Layer 5: Car Mode Cockpit (highest priority overlay)
                    FadeLayer(visible = state.isCarMode, onBack = { viewModel.setCarMode(false) }) {
                        pl.radiodrive.app.ui.components.CoverTheme(state) {
                        CarModeScreen(
                            state = state,
                            feedbackMessage = userFeedback,
                            onConsumeFeedback = viewModel::consumeUserFeedback,
                            onExitCarMode = { viewModel.setCarMode(false) },
                            onToggleNightDimmer = viewModel::setCarNightDimmer,
                            onSaveCarTiles = viewModel::setCarTiles,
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
                            viewModel.resetCoverSearchState()
                            coverEditAudiobookId = book.id
                        },
                        onPickCoverGallery = {
                            viewModel.resetCoverSearchState()
                            coverEditAudiobookId = book.id
                            galleryCoverPicker.launch("image/*")
                        },
                        onToggleCompleted = { viewModel.setAudiobookCompleted(book.id, !book.isCompleted) },
                        onRenameBook = { t, a -> viewModel.renameAudiobook(book.id, t, a) },
                        onResetProgress = { viewModel.resetAudiobookProgress(book.id) },
                        onClearCover = { viewModel.clearAudiobookCover(book.id) },
                        onDeleteBook = { pendingDeleteTarget = LibraryDeleteTarget.AudiobookItem(book) },
                        seriesChoice = extrasState.bookSeries[book.id],
                        onSetSeries = { viewModel.setBookSeries(book.id, it) },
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
                        onSearch = viewModel::searchBookCovers,
                        onPickGallery = { galleryCoverPicker.launch("image/*") },
                        onSelectCandidate = viewModel::downloadCoverForCrop,
                        onSelectRawImageUrl = viewModel::downloadRawImageUrlForCrop,
                        onBackToSearch = viewModel::clearPendingCropBitmap,
                        onSaveCropped = { bmp, l, t, w, h ->
                            viewModel.saveCroppedBookCover(book.id, bmp, l, t, w, h)
                            coverEditAudiobookId = null
                        },
                        onDismiss = {
                            viewModel.resetCoverSearchState()
                            coverEditAudiobookId = null
                        }
                    )
                }

                optionsAlbumGroup?.let { group ->
                    AlbumOptionsSheet(
                        group = group,
                        onDismiss = { optionsAlbumGroup = null },
                        onSearchCoverOnline = {
                            viewModel.resetCoverSearchState()
                            coverEditAudiobookId = null
                            coverEditAlbumGroup = group
                        },
                        onPickCoverGallery = {
                            viewModel.resetCoverSearchState()
                            coverEditAudiobookId = null
                            coverEditAlbumGroup = group
                            galleryCoverPicker.launch("image/*")
                        },
                        onClearCover = { viewModel.clearAlbumCover(group) },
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
                        onSearch = viewModel::searchAlbumCovers,
                        onPickGallery = { galleryCoverPicker.launch("image/*") },
                        onSelectCandidate = viewModel::downloadCoverForCrop,
                        onSelectRawImageUrl = viewModel::downloadRawImageUrlForCrop,
                        onBackToSearch = viewModel::clearPendingCropBitmap,
                        onSaveCropped = { bmp, l, t, w, h ->
                            viewModel.saveCroppedAlbumCover(group, bmp, l, t, w, h)
                            coverEditAlbumGroup = null
                        },
                        onDismiss = {
                            viewModel.resetCoverSearchState()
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
                        onRemoveAutoEq = viewModel::removeAutoEq,
                        onDismiss = { showEqualizerSheet = false },
                        onToggleBitPerfect = viewModel::setBitPerfectDirect,
                        onToggleEq = viewModel::setEqEnabled,
                        onSelectPreset = viewModel::applyEqPreset,
                        onChangeBands = viewModel::setEqCustomBands,
                        onChangeBassBoost = viewModel::setBassBoostStrength,
                        onToggleAutoHeadroom = viewModel::setAutoHeadroomEnabled,
                        onTogglePsychoacousticContour = viewModel::setPsychoacousticContourEnabled,
                        onToggleRoadNoiseDsp = toggleRoadNoiseDspWithPermission,
                        onSelectCarCabinProfile = viewModel::setCarCabinProfile,
                        onChangeSimulatedSpeedKmh = viewModel::setSimulatedSpeedKmh,
                        onChangeStereoWidth = viewModel::setStereoWidthPercent,
                        onToggleCrossfeed = viewModel::setCrossfeedEnabled,
                        onSelectReplayGainMode = viewModel::setReplayGainMode,
                        onChangeReplayGainPreamp = viewModel::setReplayGainPreampDb,
                        onChangeTubeWarmth = viewModel::setTubeWarmthPercent,
                        onToggleCarCompressor = viewModel::setCarCompressorEnabled,
                        onToggleLimiter = viewModel::setLimiterEnabled,
                        onRefreshOutputRoute = viewModel::inspectAudioOutputWithShizuku
                    )
                }

                if (lyricsState.isOpen) {
                    LyricsSheet(
                        lyricsState = lyricsState,
                        onDismiss = viewModel::closeLyrics,
                        onRetrySearch = viewModel::retryLyricsSearch,
                        onFullScreen = { viewModel.closeLyrics(); showFullLyrics = true }.takeIf { inlineSyncedLyrics.isNotEmpty() },
                        onSeekToMs = viewModel::seekTo,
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
    }

    override fun onStart() {
        super.onStart()
        viewModel.syncProgressNow(silent = true)
    }

    override fun onStop() {
        // Leaving the app hands the latest positions to the other devices.
        if (!isChangingConfigurations) viewModel.syncProgressNow(silent = true)
        super.onStop()
    }

    /**
     * Salon mode, automatic detection: the microphone service may only start while the app is
     * visible, so it is (re)started whenever the app comes to the foreground with it switched on.
     */
    private fun startSalonListenerWhenVisible() {
        lifecycleScope.launch {
            repeatOnLifecycle(androidx.lifecycle.Lifecycle.State.STARTED) {
                viewModel.extras
                    .map { it.salon.enabled && it.salon.autoDetect }
                    .distinctUntilChanged()
                    .collect { on -> if (on) pl.radiodrive.app.audio.SalonListenerService.start(this@MainActivity) }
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
