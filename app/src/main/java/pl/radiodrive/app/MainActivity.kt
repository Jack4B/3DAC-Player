package pl.radiodrive.app

import android.Manifest
import android.app.SearchManager
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import android.provider.MediaStore
import android.provider.Settings
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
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
import androidx.compose.runtime.Composable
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
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import pl.radiodrive.app.audio.LocalRadioRecording
import pl.radiodrive.app.audio.PlaybackEngineBridge
import pl.radiodrive.app.audio.RadioRecordingUi
import pl.radiodrive.app.audio.SalonListenerService
import pl.radiodrive.app.data.EpisodeBookmark
import pl.radiodrive.app.data.ExtrasSettings
import pl.radiodrive.app.data.LibraryDeleteTarget
import pl.radiodrive.app.data.PodcastCodec
import pl.radiodrive.app.data.YouTubeLinkResolver
import pl.radiodrive.app.data.YouTubeTrackImport
import pl.radiodrive.app.model.Audiobook
import pl.radiodrive.app.model.MainTab
import pl.radiodrive.app.model.OfflineGroup
import pl.radiodrive.app.model.OfflineTrack
import pl.radiodrive.app.model.PlaybackSource
import pl.radiodrive.app.model.PlayerUiState
import pl.radiodrive.app.ui.RadioDriveViewModel
import pl.radiodrive.app.ui.components.AppHaptics
import pl.radiodrive.app.ui.components.CoverTheme
import pl.radiodrive.app.ui.components.FadeLayer
import pl.radiodrive.app.ui.components.HeroScreen
import pl.radiodrive.app.ui.components.HeroState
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
import pl.radiodrive.app.ui.host.AlarmWindow
import pl.radiodrive.app.ui.host.AlbumPage
import pl.radiodrive.app.ui.host.BookPage
import pl.radiodrive.app.ui.host.EqualizerWindow
import pl.radiodrive.app.ui.host.LastTouch
import pl.radiodrive.app.ui.host.LibraryWindows
import pl.radiodrive.app.ui.host.LibraryWindowsState
import pl.radiodrive.app.ui.host.OpenPages
import pl.radiodrive.app.ui.host.PlayerLinks
import pl.radiodrive.app.ui.host.PlayerPage
import pl.radiodrive.app.ui.host.PlayerTouch
import pl.radiodrive.app.ui.host.PodcastWindows
import pl.radiodrive.app.ui.host.PodcastWindowsState
import pl.radiodrive.app.ui.host.RecordingsWindow
import pl.radiodrive.app.ui.host.SearchWindow
import pl.radiodrive.app.ui.host.SettingsPage
import pl.radiodrive.app.ui.host.YouTubeImportWindow
import pl.radiodrive.app.ui.host.podcastActions
import pl.radiodrive.app.ui.host.rememberDeskState
import pl.radiodrive.app.ui.host.rememberFolderPicker
import pl.radiodrive.app.ui.host.rememberLibraryWindows
import pl.radiodrive.app.ui.host.rememberOpenPages
import pl.radiodrive.app.ui.host.rememberPlaylistActions
import pl.radiodrive.app.ui.host.rememberPodcastTabModel
import pl.radiodrive.app.ui.host.rememberPodcastWindows
import pl.radiodrive.app.ui.isTwoPaneWindow
import pl.radiodrive.app.ui.playerPaneWidth
import pl.radiodrive.app.ui.rememberPowerState
import pl.radiodrive.app.ui.screens.AddToPlaylistDialog
import pl.radiodrive.app.ui.screens.AlarmRingingCard
import pl.radiodrive.app.ui.screens.AsleepDialog
import pl.radiodrive.app.ui.screens.CarModeScreen
import pl.radiodrive.app.ui.screens.DeskModeScreen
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
import pl.radiodrive.app.ui.screens.SettingsSection
import pl.radiodrive.app.ui.screens.StatsSheet
import pl.radiodrive.app.ui.screens.YearSummaryScreen
import pl.radiodrive.app.ui.screens.nextAlarmTime
import pl.radiodrive.app.ui.theme.RadioDriveTheme

class MainActivity : ComponentActivity() {

    private val viewModel: RadioDriveViewModel by viewModels()

    /** Set by the Salon quick tile: open Settings → Salon mode. */
    private val settingsRequest = mutableStateOf<SettingsSection?>(null)
    /** Set when a YouTube or RSS link is shared to 3DAC Player via Android's Share sheet. */
    private val sharedPodcastUrlRequest = mutableStateOf<String?>(null)
    /** What a notification or a widget was tapped for; shown on top of whatever was open. */
    private val pageRequest = mutableStateOf<PageRequest?>(null)

    /** [action]: one of the OPEN_* of [LaunchActions]. A new object each time, so the same page can be asked for again. */
    private class PageRequest(val action: String, val feedUrl: String = "")
    private val lastTouch = LastTouch()
    override fun onUserInteraction() {
        super.onUserInteraction()
        lastTouch.now()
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
            LaunchActions.SALON_SETTINGS -> settingsRequest.value = SettingsSection.SALON
            LaunchActions.OPEN_UPDATES -> settingsRequest.value = SettingsSection.UPDATES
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
            RadioDriveTheme(
                themeMode = state.settings.themeMode,
                palette = state.settings.colorPalette,
                amoledPureBlack = state.settings.amoledPureBlack
            ) {
                val extras by viewModel.extras.collectAsStateWithLifecycle()
                AppHaptics(extras.haptics) { App(state, extras) }
            }
        }
    }

    /** Everything on the screen: the tabs at the base, pages and windows over them. */
    @Composable
    private fun App(state: PlayerUiState, extras: ExtrasSettings) {
        val haptics = LocalHapticFeedback.current
        val podcasts = viewModel.podcastCenter
        // States, read only by what draws them: they change many times a second
        val liveSpectrum = viewModel.liveSpectrum.collectAsStateWithLifecycle()
        val playbackPosition = viewModel.playbackPositionMs.collectAsStateWithLifecycle()
        val userPlaylists by viewModel.playlists.playlists.collectAsStateWithLifecycle()
        val smartPlaylists by viewModel.playlists.smartPlaylists.collectAsStateWithLifecycle()
        val radioRecording by viewModel.schedule.recording.collectAsStateWithLifecycle()
        val yearSummaries by viewModel.stats.years.collectAsStateWithLifecycle()
        val alarmRinging by viewModel.schedule.alarmRinging.collectAsStateWithLifecycle()

        // ---- what is open ----
        val pages = rememberOpenPages()
        val podcastWindows = rememberPodcastWindows()
        val libraryWindows = rememberLibraryWindows()
        val desk = rememberDeskState()
        val power by rememberPowerState()
        var introCompleted by rememberSaveable { mutableStateOf(false) }
        var forceReplayIntro by remember { mutableStateOf(false) }
        var playlistPickerTracks by remember { mutableStateOf<List<OfflineTrack>?>(null) }
        var youTubeImportText by rememberSaveable { mutableStateOf("") }
        var podcastTabRequest by rememberSaveable { mutableIntStateOf(0) }
        var searchOpenedFrom by rememberSaveable { mutableStateOf(MainTab.HOME) }
        var libraryFilter by remember { mutableStateOf<LibraryFilter?>(null) }
        val openedBook = pages.bookId?.let { id -> state.audiobooks.firstOrNull { it.id == id } }

        val openSettings: () -> Unit = {
            viewModel.refreshBatteryStatus()
            viewModel.refreshCacheSize()
            viewModel.system.refreshShizukuStatus()
            pages.openSettings()
        }
        val openAlbum: (OfflineGroup) -> Unit = { group ->
            pages.openAlbum(group)
            viewModel.loadAlbumRichInfo(group)
        }
        val closeAlbum: () -> Unit = { pages.closeAlbum()?.let(viewModel::loadAlbumRichInfo) }
        val openBook: (Audiobook) -> Unit = { book ->
            pages.openBook(book)
            viewModel.loadBookRichInfo(book)
        }
        val closeDesk = { desk.close(charging = power.charging) }

        LaunchRequests(state, pages, podcastWindows, closeDesk = { if (desk.shown) closeDesk() }, onShowPodcasts = { podcastTabRequest++ }) { url ->
            // A shared YouTube Music playlist: match its songs to the library, not a podcast.
            youTubeImportText = url
            pages.youTubeImport = true
            viewModel.youTubeImport.importYouTubeText(url)
        }
        desk.Watch(
            enabled = extras.deskOnCharger, charging = power.charging, playing = state.isPlaying,
            busy = pages.fullLyrics || state.isCarMode, touch = lastTouch
        )
        KeepScreenOn((state.isCarMode && state.settings.carModeKeepScreenOn) || desk.keepsScreenOn || (pages.fullLyrics && state.isPlaying))

        val addMusicFolder = rememberFolderPicker(viewModel::addFolderUri)
        val addAudiobookFolder = rememberFolderPicker(viewModel::addAudiobookFolderUri)
        val playlistActions = rememberPlaylistActions(viewModel, onImportYouTube = { pages.youTubeImport = true })

        val touch = PlayerTouch(
            togglePlayPause = { haptics.toggled(!state.isPlaying); viewModel.togglePlayPause() },
            skipNext = { haptics.step(); viewModel.skipNext() },
            skipPrevious = { haptics.step(); viewModel.skipPrevious() },
            seekByDelta = { haptics.step(); viewModel.seekByDelta(it) },
            toggleFavourite = when (state.activeSource) {
                PlaybackSource.RADIO -> state.currentStation?.id?.let { id -> { haptics.step(); viewModel.toggleFavoriteStation(id) } }
                PlaybackSource.OFFLINE -> state.currentTrack?.uriString?.let { uri -> { haptics.step(); viewModel.toggleFavoriteTrack(uri) } }
                PlaybackSource.AUDIOBOOK -> null
            }
        )
        val offlineTrack = state.currentTrack.takeIf { state.activeSource == PlaybackSource.OFFLINE }
        val links = PlayerLinks(
            podcast = if (PodcastCodec.isEpisode(offlineTrack)) {
                {
                    podcasts.podcastEpisodeFor(offlineTrack)?.let { (sub, _) ->
                        pages.player = false
                        podcastTabRequest++
                        podcasts.openPodcast(sub)
                    }
                }
            } else null,
            // podcasts have their own page instead of an album
            album = if (offlineTrack != null && !PodcastCodec.isPodcastTrack(offlineTrack)) {
                {
                    viewModel.findCurrentAlbumGroup()?.let { group ->
                        pages.player = false
                        openAlbum(group)
                    }
                }
            } else null,
            book = state.currentAudiobook?.takeIf { state.activeSource == PlaybackSource.AUDIOBOOK }?.let { book ->
                {
                    pages.player = false
                    openBook(book)
                }
            },
            equalizer = { pages.equalizer = true },
            fullLyrics = { pages.fullLyrics = true },
            bookOptions = { libraryWindows.bookOptions = it.id },
            settings = openSettings
        )

        val heroState = remember { HeroState() }
        val musicPulse = rememberMusicPulse(
            active = extras.musicBackground && state.isPlaying && (pages.player || pages.fullLyrics || desk.shown),
            spectrum = { liveSpectrum.value }
        )
        CompositionLocalProvider(
            LocalMusicPulse provides musicPulse.takeIf { extras.musicBackground },
            LocalMixFromTrack provides viewModel::playMix,
            LocalPlaybackPositionMs provides playbackPosition,
            LocalHeroState provides heroState,
            LocalGlassEffects provides extras.glassEffects,
            LocalPlaylists provides userPlaylists,
            LocalSmartPlaylists provides smartPlaylists,
            LocalPlaylistActions provides playlistActions,
            LocalPlaylistPicker provides { tracks: List<OfflineTrack> -> playlistPickerTracks = tracks },
            LocalTagEditor provides viewModel.tags::edit,
            LocalRadioRecording provides RadioRecordingUi(radioRecording, viewModel.schedule::toggleRecording)
        ) {
            if (pages.search) {
                SearchWindow(
                    viewModel, state, searchOpenedFrom,
                    onOpenGroup = openAlbum,
                    onOpenAudiobook = openBook,
                    onOpenPodcast = { sub -> podcasts.openPodcast(sub); pages.search = false; podcastTabRequest++ },
                    onShowInTab = { libraryFilter = it },
                    onDismiss = { pages.search = false }
                )
            }
            if (!alarmRinging) AsleepQuestion()
            if (pages.alarm) AlarmWindow(viewModel, state, userPlaylists, onDismiss = { pages.alarm = false })
            if (pages.youTubeImport) {
                YouTubeImportWindow(viewModel, youTubeImportText, onTextChange = { youTubeImportText = it }, onDismiss = { pages.youTubeImport = false })
            }
            if (pages.recordings) RecordingsWindow(viewModel, state, extras, onDismiss = { pages.recordings = false })
            if (pages.stats) {
                val statsDetails by viewModel.stats.details.collectAsStateWithLifecycle()
                val podcastRemoval by podcasts.manage.podcastRemoval.collectAsStateWithLifecycle()
                StatsSheet(
                    details = statsDetails,
                    onDismiss = { pages.stats = false },
                    onSetGoal = viewModel.settings::setDailyGoal,
                    onSetWeeklySummary = viewModel.settings::setWeeklySummary,
                    onUnsubscribePodcast = podcasts.manage::unsubscribePodcast,
                    removal = podcastRemoval,
                    onUndoRemoval = podcasts.manage::undoPodcastRemoval,
                    onOpenYearSummary = { pages.stats = false; pages.yearSummary = true }.takeIf { yearSummaries.isNotEmpty() }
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
            PodcastWindows(podcasts, podcastWindows, extras, podcastTabRequest, onShowTab = { podcastTabRequest++ })

            // MainScreen stays at the base, so the tab, the scroll position, the search and the filters
            // are kept while an album, the player or Settings is over it.
            BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
                // Tablets / foldables: the player opens as a side pane next to the library instead of covering it.
                val twoPane = isTwoPaneWindow(maxWidth, maxHeight)
                // sideways the pages of albums and books keep the cover in a narrow column: nothing to grow into
                val isLandscape = maxWidth > maxHeight
                val playerPaneWidth = playerPaneWidth(maxWidth)
                val sidePlayer = twoPane && pages.player
                Box(
                    modifier = if (sidePlayer) Modifier.fillMaxHeight().width(maxWidth - playerPaneWidth)
                    else Modifier.fillMaxSize()
                ) {
                    MainPage(
                        state, extras, pages, podcastWindows, libraryWindows, touch, links,
                        podcastTabRequest = podcastTabRequest,
                        libraryFilter = libraryFilter,
                        onLibraryFilterShown = { libraryFilter = null },
                        onOpenSearch = { tab ->
                            viewModel.search.prepare()
                            searchOpenedFrom = tab
                            pages.search = true
                        },
                        onOpenAlbum = openAlbum,
                        onOpenBook = openBook,
                        onAddMusicFolder = addMusicFolder,
                        onAddAudiobookFolder = addAudiobookFolder,
                        showDeskHint = power.charging && state.isPlaying && !extras.deskOnCharger && !extras.deskHintHidden,
                        onOpenDesk = desk::open
                    )

                    HeroScreen(
                        visible = pages.albums.isNotEmpty(),
                        heroKey = rememberLast(pages.albums.firstOrNull())?.let { "album:${it.id}" }.takeUnless { isLandscape },
                        onBack = closeAlbum
                    ) {
                        rememberLast(pages.albums.lastOrNull())?.let { opened ->
                            AlbumPage(
                                viewModel, state, opened, libraryWindows,
                                onOpenSubGroup = { sub -> pages.pushAlbum(sub); viewModel.loadAlbumRichInfo(sub) },
                                onExpandPlayer = { pages.player = true },
                                onBack = closeAlbum
                            )
                        }
                    }

                    HeroScreen(
                        visible = openedBook != null,
                        heroKey = rememberLast(openedBook)?.let { "book:${it.id}" }.takeUnless { isLandscape },
                        onBack = { pages.bookId = null }
                    ) {
                        rememberLast(openedBook)?.let { book ->
                            BookPage(viewModel, state, book, libraryWindows, onOpenBook = openBook, onExpandPlayer = { pages.player = true }, onBack = { pages.bookId = null })
                        }
                    }
                } // end of the library column

                // The player: slides up over everything, a side pane on tablets
                HeroScreen(
                    visible = pages.player,
                    heroKey = "player".takeUnless { twoPane },
                    onBack = { pages.player = false },
                    modifier = if (twoPane) Modifier.align(Alignment.TopEnd).fillMaxHeight().width(playerPaneWidth)
                    else Modifier.fillMaxSize(),
                    edge = if (twoPane) ScreenEdge.FAR_SIDE else ScreenEdge.BOTTOM
                ) {
                    PlayerPage(viewModel, state, extras, touch, links, liveSpectrum = { liveSpectrum.value }, onCollapse = { pages.player = false })
                }

                AnimatedVisibility(
                    visible = pages.settings,
                    enter = slideInHorizontally(tween(240)) { it / 3 } + fadeIn(tween(220)),
                    exit = slideOutHorizontally(tween(200)) { it / 3 } + fadeOut(tween(180))
                ) {
                    SettingsPage(
                        viewModel, state, extras, pages.settingsSection, pages.settingsTarget,
                        onAddMusicFolder = addMusicFolder,
                        onAddAudiobookFolder = addAudiobookFolder,
                        onOpenEqualizer = { pages.equalizer = true },
                        onReplayIntro = {
                            pages.settings = false
                            forceReplayIntro = true
                        },
                        onOpenDesk = desk::open,
                        onOpenStats = { pages.stats = true },
                        onOpenAlarm = { pages.alarm = true },
                        onOpenRecordings = { pages.recordings = true },
                        onClose = { pages.settings = false }
                    )
                }

                FadeLayer(visible = pages.yearSummary && yearSummaries.isNotEmpty(), onBack = { pages.yearSummary = false }) {
                    YearSummaryScreen(
                        years = yearSummaries,
                        onClose = { pages.yearSummary = false },
                        onError = viewModel::showFeedback
                    )
                }

                FadeLayer(visible = pages.fullLyrics, onBack = { pages.fullLyrics = false }) { FullLyrics(state, touch, onClose = { pages.fullLyrics = false }) }

                FadeLayer(visible = desk.shown, onBack = closeDesk) {
                    val alarmConfig by viewModel.schedule.alarm.collectAsStateWithLifecycle()
                    CoverTheme(state) {
                        DeskModeScreen(
                            state = state,
                            power = power,
                            alarmTime = nextAlarmTime(alarmConfig),
                            onClose = closeDesk,
                            onTogglePlayPause = touch.togglePlayPause,
                            onSkipPrevious = touch.skipPrevious,
                            onSkipNext = touch.skipNext,
                            onSeekDelta = touch.seekByDelta,
                            banner = { if (alarmRinging) AlarmRingingCard(viewModel.schedule::snoozeAlarm, viewModel.schedule::stopAlarm) }
                        )
                    }
                }

                // Car Mode is over everything else
                FadeLayer(visible = state.isCarMode, onBack = { viewModel.setCarMode(false) }) { CarMode(state, touch) }

                if (forceReplayIntro || (!introCompleted && state.settings.showStartupIntro)) {
                    NeonIntroOverlay(
                        onFinished = {
                            introCompleted = true
                            forceReplayIntro = false
                        }
                    )
                }
            }

            // Windows both MainScreen and the player open
            LibraryWindows(viewModel, libraryWindows, state, extras, onDeleted = { target ->
                if (target is LibraryDeleteTarget.AlbumOrGroup && pages.albums.lastOrNull()?.id == target.group.id) closeAlbum()
                if (target is LibraryDeleteTarget.AudiobookItem && pages.bookId == target.book.id) pages.bookId = null
            })
            if (pages.equalizer) EqualizerWindow(viewModel, state, extras, onDismiss = { pages.equalizer = false })
            LyricsWindow(onFullScreen = { pages.fullLyrics = true })
        }
    }

    /** The tabs. */
    @Composable
    private fun MainPage(
        state: PlayerUiState,
        extras: ExtrasSettings,
        pages: OpenPages,
        podcastWindows: PodcastWindowsState,
        libraryWindows: LibraryWindowsState,
        touch: PlayerTouch,
        links: PlayerLinks,
        podcastTabRequest: Int,
        libraryFilter: LibraryFilter?,
        onLibraryFilterShown: () -> Unit,
        onOpenSearch: (MainTab) -> Unit,
        onOpenAlbum: (OfflineGroup) -> Unit,
        onOpenBook: (Audiobook) -> Unit,
        onAddMusicFolder: () -> Unit,
        onAddAudiobookFolder: () -> Unit,
        showDeskHint: Boolean,
        onOpenDesk: () -> Unit
    ) {
        val haptics = LocalHapticFeedback.current
        val podcasts = viewModel.podcastCenter
        val remoteSearch by viewModel.remoteSearch.collectAsStateWithLifecycle()
        val userFeedback by viewModel.userFeedback.collectAsStateWithLifecycle()
        val bookSeries by viewModel.bookSeries.collectAsStateWithLifecycle()
        val bookSplit by viewModel.bookSplitter.state.collectAsStateWithLifecycle()
        val alarmRinging by viewModel.schedule.alarmRinging.collectAsStateWithLifecycle()
        val recentPlays by viewModel.recentPlays.collectAsStateWithLifecycle()
        val podcastUndo by podcasts.podcastUndo.collectAsStateWithLifecycle()
        val podcastActions = remember(viewModel) { podcastActions(podcasts, podcastWindows, onOpenSettings = { target -> pages.openSettings(SettingsSection.PODCASTS, target) }) }
        val podcastTab = rememberPodcastTabModel(podcasts, extras, recentPlays, podcastActions)
        MainScreen(
            state = state,
            podcastTab = podcastTab,
            bookSeries = bookSeries,
            podcastTabRequest = podcastTabRequest,
            onOpenStats = { pages.stats = true },
            recentPlays = recentPlays,
            onResumeRecent = viewModel::resumeRecent,
            onRemoveRecent = viewModel::removeRecent,
            onClearRecent = viewModel::clearRecent,
            undoLabel = podcastUndo,
            onUndo = podcasts::undoPodcastAction,
            remoteSearch = remoteSearch,
            feedbackMessage = userFeedback,
            onConsumeFeedback = viewModel::consumeUserFeedback,
            onExpandUnifiedPlayer = { pages.player = true },
            onOpenEqualizer = { pages.equalizer = true },
            onOpenLyrics = viewModel.lyrics::openLyricsForCurrent,
            onOpenAlbumDetail = onOpenAlbum,
            onOpenCurrentAlbum = links.album,
            onQuickBookmark = {
                haptics.step()
                if (links.podcast != null) podcasts.addEpisodeBookmark()
                else viewModel.addBookmarkAtCurrentPosition("Szybka zakładka")
            },
            onOpenCurrentPodcast = links.podcast,
            onClearRadioHistory = viewModel::clearRadioHistory,
            onOpenGlobalSearch = onOpenSearch,
            libraryFilter = libraryFilter,
            onLibraryFilterShown = onLibraryFilterShown,
            podcastCount = podcastTab.subscriptions.size,
            onSaveHistoryEntryToRadar = viewModel::saveRadioHistoryEntryToRadar,
            onRemoveSavedRadioTrack = viewModel::removeSavedRadioTrack,
            onOpenLyricsForRawTitle = viewModel.lyrics::openLyricsForRawTitle,
            onToggleFavoriteStation = { haptics.step(); viewModel.toggleFavoriteStation(it) },
            onToggleFavoriteTrack = { haptics.step(); viewModel.toggleFavoriteTrack(it) },
            onPlayStation = viewModel::playStation,
            onPlayFolder = viewModel::playOfflineFolder,
            onPlayQueue = viewModel::playOfflineQueue,
            onPlayRadioLibraryMatch = viewModel::playOfflineTrackFromRadioMatch,
            onOpenAudiobookDetail = onOpenBook,
            onPlayAudiobookQuick = { book ->
                viewModel.playAudiobook(book, book.currentChapterIndex, book.currentPositionMs, true)
            },
            onOpenAudiobookOptions = links.bookOptions,
            onRequestDeleteTrack = { track -> libraryWindows.delete = LibraryDeleteTarget.SingleTrack(track) },
            onRequestDeleteGroup = { group -> libraryWindows.albumOptions = group },
            onPlayTracksNext = viewModel::playTracksNext,
            onAddTracksToQueue = viewModel::addTracksToQueue,
            onTogglePlayPause = touch.togglePlayPause,
            onSkipNext = touch.skipNext,
            onSkipPrevious = touch.skipPrevious,
            onSeekTo = viewModel::seekTo,
            onSeekDelta = touch.seekByDelta,
            onTriggerManualAdSkip = viewModel::triggerManualAdSkip,
            onCancelAdSkip = viewModel::cancelAdSkipAndReturn,
            onAddFolderClick = onAddMusicFolder,
            onRemoveFolder = viewModel::removeFolderUri,
            onRefreshMusicLibrary = viewModel::refreshMusicLibrary,
            onAddAudiobookFolderClick = onAddAudiobookFolder,
            onRemoveAudiobookFolder = viewModel::removeAudiobookFolderUri,
            onRefreshAudiobooksLibrary = viewModel::refreshAudiobooksLibrary,
            onSearchRemoteStations = viewModel::searchRemoteStations,
            onAddRemoteStation = viewModel::addRemoteStation,
            onAddCustomStation = viewModel::addCustomStation,
            onRemoveStation = viewModel::removeStation,
            onToggleShuffle = { viewModel.setShuffleOffline(!state.settings.shuffleOffline) },
            onOpenSettings = links.settings,
            onEnterCarMode = { viewModel.setCarMode(true) },
            onPlayMix = { haptics.step(); viewModel.playMix() },
            showDeskHint = showDeskHint,
            onOpenDesk = onOpenDesk,
            onHideDeskHint = viewModel.settings::hideDeskHint,
            homeLayout = extras.home,
            onHomeLayoutChange = viewModel.settings::setHomeLayout,
            newVersion = extras.updates.toOffer(BuildConfig.VERSION_NAME),
            onOpenUpdates = { pages.openSettings(SettingsSection.UPDATES) },
            onHideNewVersion = viewModel.system::hideNewVersion,
            showBatteryHint = extras.batteryHintHiddenOn != Build.MODEL,
            onHideBatteryHint = viewModel.settings::hideBatteryHint,
            onOpenBatteryHelp = {
                links.settings()
                pages.settingsSection = SettingsSection.CAR_BATTERY
            },
            bookSortOrder = extras.audiobookSort,
            onBookSortOrderChange = viewModel.settings::setAudiobookSort,
            alarmRinging = alarmRinging,
            onSnoozeAlarm = viewModel.schedule::snoozeAlarm,
            onStopAlarm = viewModel.schedule::stopAlarm,
            bookSplit = bookSplit,
            onCancelBookSplit = viewModel.bookSplitter::cancel
        )
    }

    /** A notification, a widget, a tile or a shared link: straight to its page, whatever is open. */
    @Composable
    private fun LaunchRequests(
        state: PlayerUiState,
        pages: OpenPages,
        podcastWindows: PodcastWindowsState,
        closeDesk: () -> Unit,
        onShowPodcasts: () -> Unit,
        onImportPlaylist: (String) -> Unit
    ) {
        val podcasts = viewModel.podcastCenter
        val settingsAsked by settingsRequest
        LaunchedEffect(settingsAsked) {
            settingsAsked?.let {
                pages.openSettings(it)
                settingsRequest.value = null
            }
        }
        val sharedUrl by sharedPodcastUrlRequest
        LaunchedEffect(sharedUrl) {
            val url = sharedUrl
            if (!url.isNullOrBlank()) {
                if (YouTubeTrackImport.isPlaylistShare(url)) onImportPlaylist(url)
                // A channel or video from the YouTube app: one-tap "Dodać kanał?".
                else if (YouTubeLinkResolver.isYouTubeUrl(url)) podcasts.youTube.prepareSharedYouTube(url)
                else {
                    onShowPodcasts()
                    podcasts.addPodcastByUrl(url)
                }
                sharedPodcastUrlRequest.value = null
            }
        }
        val pageAsked by pageRequest
        LaunchedEffect(pageAsked) {
            val asked = pageAsked ?: return@LaunchedEffect
            pageRequest.value = null
            val openPlayer = asked.action == LaunchActions.OPEN_PLAYER
            // the player's notification in the car: Car Mode is the player there
            if (openPlayer && state.isCarMode) return@LaunchedEffect
            if (state.isCarMode) viewModel.setCarMode(false)
            closeDesk()
            viewModel.lyrics.closeLyrics()
            podcastWindows.closeAll()
            pages.closeWindows()
            pages.stats = asked.action == LaunchActions.OPEN_STATS
            pages.player = openPlayer
            if (openPlayer || asked.action == LaunchActions.OPEN_STATS) return@LaunchedEffect
            pages.closeDetails()
            onShowPodcasts()
            if (asked.action == LaunchActions.OPEN_PODCAST) podcasts.openSavedPodcast(asked.feedUrl)
            else {
                podcasts.closePodcastFeed()
                podcasts.closePodcastDirectory()
                podcasts.openNewEpisodes()
            }
        }
    }

    @Composable
    private fun KeepScreenOn(keepOn: Boolean) {
        DisposableEffect(keepOn) {
            if (keepOn) window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
            else window.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
            onDispose { window.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON) }
        }
    }

    /** "Odtwarzanie szło dalej, gdy…": back to the place before sleep, or stay. */
    @Composable
    private fun AsleepQuestion() {
        val question by viewModel.asleepQuestion.collectAsStateWithLifecycle()
        question?.let { found ->
            AsleepDialog(
                found,
                onGoBack = { viewModel.answerAsleep(goBack = true) },
                onStay = { viewModel.answerAsleep(goBack = false) }
            )
        }
    }

    /** The words of the song on the whole screen. */
    @Composable
    private fun FullLyrics(state: PlayerUiState, touch: PlayerTouch, onClose: () -> Unit) {
        val lines by viewModel.lyrics.inlineSyncedLyrics.collectAsStateWithLifecycle()
        val offsetMs by viewModel.lyrics.inlineOffsetMs.collectAsStateWithLifecycle()
        CoverTheme(state) {
            LyricsFullScreen(
                state = state,
                lines = lines,
                onClose = onClose,
                onSeekTo = viewModel::seekTo,
                onTogglePlayPause = touch.togglePlayPause,
                onSkipPrevious = touch.skipPrevious,
                onSkipNext = touch.skipNext,
                offsetMs = offsetMs,
                onMove = viewModel.lyrics::moveLyrics
            )
        }
    }

    /** The words of the song in a sheet. */
    @Composable
    private fun LyricsWindow(onFullScreen: () -> Unit) {
        val lyrics by viewModel.lyrics.lyricsState.collectAsStateWithLifecycle()
        val lines by viewModel.lyrics.inlineSyncedLyrics.collectAsStateWithLifecycle()
        if (!lyrics.isOpen) return
        LyricsSheet(
            lyricsState = lyrics,
            onDismiss = viewModel.lyrics::closeLyrics,
            onRetrySearch = viewModel.lyrics::retryLyricsSearch,
            onFullScreen = { viewModel.lyrics.closeLyrics(); onFullScreen() }.takeIf { lines.isNotEmpty() },
            onSeekToMs = viewModel::seekTo,
            onMove = viewModel.lyrics::moveLyrics,
            onCopiedNotice = viewModel::showFeedback
        )
    }

    @Composable
    private fun CarMode(state: PlayerUiState, touch: PlayerTouch) {
        val userFeedback by viewModel.userFeedback.collectAsStateWithLifecycle()
        CoverTheme(state) {
            CarModeScreen(
                state = state,
                feedbackMessage = userFeedback,
                onConsumeFeedback = viewModel::consumeUserFeedback,
                onExitCarMode = { viewModel.setCarMode(false) },
                onToggleNightDimmer = viewModel.settings::setCarNightDimmer,
                onSaveCarTiles = viewModel.settings::setCarTiles,
                onTogglePlayPause = touch.togglePlayPause,
                onSkipNext = touch.skipNext,
                onSkipPrevious = touch.skipPrevious,
                onSeekDelta = touch.seekByDelta,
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
    override fun onResume() {
        super.onResume()
        viewModel.refreshBatteryStatus()
        viewModel.system.refreshShizukuStatus()
        PlaybackEngineBridge.touched()
        viewModel.checkAsleep()
    }

    override fun onStart() {
        super.onStart()
        viewModel.system.appShown(true)
        viewModel.backup.syncProgressNow(silent = true)
    }

    override fun onStop() {
        viewModel.system.appShown(false)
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
