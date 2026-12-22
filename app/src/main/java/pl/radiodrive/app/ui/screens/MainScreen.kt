package pl.radiodrive.app.ui.screens

import pl.radiodrive.app.util.plural
import androidx.compose.material.icons.automirrored.rounded.PlaylistAdd
import android.content.res.Configuration
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.displayCutoutPadding
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.MenuBook
import androidx.compose.material.icons.automirrored.rounded.PlaylistPlay
import androidx.compose.material.icons.automirrored.rounded.QueueMusic
import androidx.compose.material.icons.automirrored.rounded.Sort
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.Folder
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.LibraryMusic
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Podcasts
import androidx.compose.material.icons.rounded.Radio
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Shield
import androidx.compose.material.icons.rounded.Shuffle
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.dp
import dev.chrisbanes.haze.HazeState
import dev.chrisbanes.haze.hazeSource
import pl.radiodrive.app.ui.components.appGlass
import pl.radiodrive.app.ui.components.step
import pl.radiodrive.app.util.stableKeys
import androidx.compose.ui.platform.LocalHapticFeedback
import pl.radiodrive.app.ui.components.CoverTheme
import androidx.compose.material.icons.rounded.Close
import kotlinx.coroutines.launch
import pl.radiodrive.app.data.AudiobookLibraryOrganizer
import pl.radiodrive.app.data.OfflineLibraryOrganizer
import pl.radiodrive.app.data.SmartLibraryEngine
import pl.radiodrive.app.model.Audiobook
import pl.radiodrive.app.model.AudiobookFilter
import pl.radiodrive.app.model.AudiobookSortOrder
import pl.radiodrive.app.model.MainTab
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
import pl.radiodrive.app.model.StartupTabChoice
import pl.radiodrive.app.ui.RemoteSearchUiState
import pl.radiodrive.app.ui.components.MediaCoverTileCard
import pl.radiodrive.app.ui.components.UniversalHeroPlayerCard
import pl.radiodrive.app.util.TimeFormatters
import pl.radiodrive.app.ui.theme.AppShapes

@Composable
fun MainScreen(
    state: PlayerUiState,
    remoteSearch: RemoteSearchUiState,
    feedbackMessage: String?,
    onConsumeFeedback: () -> Unit,
    onExpandUnifiedPlayer: () -> Unit,
    onOpenEqualizer: () -> Unit,
    onOpenLyrics: () -> Unit,
    onOpenAlbumDetail: (OfflineGroup) -> Unit,
    onOpenCurrentAlbum: (() -> Unit)?,
    onQuickBookmark: () -> Unit,
    onOpenCurrentPodcast: (() -> Unit)? = null,
    onClearRadioHistory: () -> Unit,
    onOpenGlobalSearch: () -> Unit = {},
    podcastCount: Int = 0,
    onSaveHistoryEntryToRadar: (RadioHistoryEntry) -> Unit,
    onRemoveSavedRadioTrack: (String) -> Unit,
    onOpenLyricsForRawTitle: (String) -> Unit,
    onToggleFavoriteStation: (String) -> Unit,
    onToggleFavoriteTrack: (String) -> Unit,
    onPlayStation: (RadioStation) -> Unit,
    onPlayFolder: (OfflineFolder, Int) -> Unit,
    onPlayQueue: (String, List<OfflineTrack>, Int) -> Unit,
    onPlayRadioLibraryMatch: (OfflineTrack) -> Unit = {},
    onOpenAudiobookDetail: (Audiobook) -> Unit,
    onPlayAudiobookQuick: (Audiobook) -> Unit,
    onOpenAudiobookOptions: (Audiobook) -> Unit,
    onRequestDeleteTrack: (OfflineTrack) -> Unit = {},
    onRequestDeleteGroup: (OfflineGroup) -> Unit = {},
    onPlayTracksNext: (List<OfflineTrack>) -> Unit = {},
    onAddTracksToQueue: (List<OfflineTrack>) -> Unit = {},
    onTogglePlayPause: () -> Unit,
    onSkipNext: () -> Unit,
    onSkipPrevious: () -> Unit,
    onSeekTo: (Long) -> Unit,
    onSeekDelta: (Long) -> Unit,
    onTriggerManualAdSkip: () -> Unit,
    onCancelAdSkip: () -> Unit,
    onAddFolderClick: () -> Unit,
    onRemoveFolder: (String) -> Unit,
    onRefreshMusicLibrary: () -> Unit,
    onAddAudiobookFolderClick: () -> Unit,
    onRemoveAudiobookFolder: (String) -> Unit,
    onRefreshAudiobooksLibrary: () -> Unit,
    onSearchRemoteStations: (String, String?, String?) -> Unit,
    onAddRemoteStation: (RemoteStationResult) -> Unit,
    onAddCustomStation: (name: String, code: String, url: String, isAdFree: Boolean) -> Unit,
    onRemoveStation: (RadioStation) -> Unit,
    onToggleShuffle: () -> Unit,
    onOpenSettings: () -> Unit,
    onEnterCarMode: () -> Unit,
    podcastTab: PodcastTabModel? = null,
    /** Series of audiobooks, volumes in order. */
    bookSeries: List<pl.radiodrive.app.data.BookSeries> = emptyList(),
    /** Incremented from outside (shared link, global search) to bring the Podcasts tab forward. */
    podcastTabRequest: Int = 0,
    /** "Ostatnio odtwarzane" on the Start tab. */
    recentPlays: List<pl.radiodrive.app.data.RecentPlay> = emptyList(),
    onResumeRecent: (pl.radiodrive.app.data.RecentPlay) -> Unit = {},
    onRemoveRecent: (String) -> Unit = {},
    onClearRecent: () -> Unit = {},
    /** An action that "Cofnij" can take back (shown in the snackbar). */
    undoLabel: String? = null,
    onUndo: () -> Unit = {},
    bookSortOrder: AudiobookSortOrder = AudiobookSortOrder.RECENT,
    onBookSortOrderChange: (AudiobookSortOrder) -> Unit = {},
    /** The wake-up alarm plays now. */
    alarmRinging: Boolean = false,
    onSnoozeAlarm: () -> Unit = {},
    onStopAlarm: () -> Unit = {},
    /** False once the battery warning was closed on this phone. */
    showBatteryHint: Boolean = true,
    onHideBatteryHint: () -> Unit = {},
    onOpenBatteryHelp: () -> Unit = {},
    /** An audiobook being divided into parts. */
    bookSplit: pl.radiodrive.app.ui.BookSplitState? = null,
    onCancelBookSplit: () -> Unit = {},
    onPlayMix: () -> Unit = {},
    /** The phone is on its charger: say that there is "Na biurko". */
    showDeskHint: Boolean = false,
    onOpenDesk: () -> Unit = {},
    onHideDeskHint: () -> Unit = {}
) {
    val tabOrder = state.settings.tabOrder.ifEmpty { MainTab.defaultOrder }
    val resolvedStartupTab = remember(state.settings.startupTab, tabOrder) {
        when (state.settings.startupTab) {
            StartupTabChoice.FIRST_IN_ORDER -> tabOrder.firstOrNull() ?: MainTab.HOME
            StartupTabChoice.HOME -> MainTab.HOME
            StartupTabChoice.RADIO -> MainTab.RADIO
            StartupTabChoice.MUSIC -> MainTab.MUSIC
            StartupTabChoice.AUDIOBOOKS -> MainTab.AUDIOBOOKS
            StartupTabChoice.PODCASTS -> MainTab.PODCASTS
        }
    }

    // rememberSaveable: tab, filters and queries survive process death / activity recreation
    var selectedTab by rememberSaveable { mutableStateOf(resolvedStartupTab) }
    var userManuallySwitchedTab by rememberSaveable { mutableStateOf(false) }
    var offlineCategory by rememberSaveable { mutableStateOf(state.settings.defaultMusicCategory) }
    var sortOrder by rememberSaveable { mutableStateOf(OfflineSortOrder.NAME_ASC) }
    var searchQuery by rememberSaveable { mutableStateOf("") }
    var bookSearchQuery by rememberSaveable { mutableStateOf("") }
    var bookFilter by rememberSaveable { mutableStateOf(state.settings.defaultAudiobookFilter) }
    var radioFilterMode by rememberSaveable { mutableIntStateOf(0) } // 0=Wszystkie, 1=Ulubione, 2=Bez reklam
    var selectedCommuteMin by remember { mutableStateOf<Int?>(null) }
    var expandedFolderUri by remember { mutableStateOf<String?>(null) }
    var showSortMenu by remember { mutableStateOf(false) }
    var showBookSortMenu by remember { mutableStateOf(false) }
    var showAddStationSheet by remember { mutableStateOf(false) }
    var showRadioHistorySheet by remember { mutableStateOf(false) }
    var pendingRemoveFolder by remember { mutableStateOf<Triple<String, String, Boolean>?>(null) }
    var pendingRemoveStation by remember { mutableStateOf<RadioStation?>(null) }
    val snackbarHostState = remember { SnackbarHostState() }
    // One scroll state per tab: switching tabs no longer throws the user back to the top.
    val tabListStates = MainTab.entries.associateWith { rememberLazyListState() }
    val userPlaylists = LocalPlaylists.current
    val smartPlaylists = LocalSmartPlaylists.current
    val playlistActions = LocalPlaylistActions.current
    var openPlaylistId by rememberSaveable { mutableStateOf<String?>(null) }
    var showCreatePlaylist by rememberSaveable { mutableStateOf(false) }
    val listState = tabListStates.getValue(selectedTab)
    val hazeState = remember { HazeState() }
    val scope = rememberCoroutineScope()
    // The glass top bar overlays the list: its real height (status bar, cut-out, font scale) sets the
    // list's top padding, so the first card's buttons never hide under it.
    val density = androidx.compose.ui.platform.LocalDensity.current
    var topBarHeightPx by remember { mutableIntStateOf(0) }
    val statusBarTop = WindowInsets.statusBars.asPaddingValues().calculateTopPadding()
    val listTopPadding = if (topBarHeightPx > 0) with(density) { topBarHeightPx.toDp() } + 10.dp else statusBarTop + 84.dp

    LaunchedEffect(resolvedStartupTab) {
        if (!userManuallySwitchedTab) {
            selectedTab = resolvedStartupTab
        }
    }
    LaunchedEffect(podcastTabRequest) {
        if (podcastTabRequest > 0) {
            userManuallySwitchedTab = true
            selectedTab = MainTab.PODCASTS
        }
    }
    // Episode lists load from the phone's cache at start (so the tab's counter is right at once)
    // and again when the tab is shown; stale ones are refreshed from the network.
    LaunchedEffect(selectedTab == MainTab.PODCASTS, podcastTab?.subscriptions?.size) {
        if (selectedTab == MainTab.PODCASTS || podcastTab?.subscriptions?.isNotEmpty() == true) podcastTab?.actions?.loadLibrary?.invoke()
    }
    // Opening a podcast or the directory starts at the top of the page.
    LaunchedEffect(podcastTab?.browse?.feed?.subscription?.feedUrl, podcastTab?.browse?.directoryIndex, podcastTab?.browse?.inboxOpen) {
        if (selectedTab == MainTab.PODCASTS) tabListStates.getValue(MainTab.PODCASTS).scrollToItem(0)
    }
    androidx.activity.compose.BackHandler(enabled = selectedTab == MainTab.PODCASTS && podcastTab?.hasSubPage == true) {
        val pt = podcastTab ?: return@BackHandler
        when {
            pt.browse.feed != null || pt.browse.loadingFeed -> pt.actions.closeFeed()
            pt.browse.directoryIndex >= 0 -> pt.actions.closeDirectory()
            // a podcast's filter on the "Nowe odcinki" page first, then the page itself
            pt.browse.inboxFilter != null -> pt.actions.setInboxFilter(null)
            else -> pt.actions.closeInbox()
        }
    }
    LaunchedEffect(state.settings.defaultMusicCategory) {
        offlineCategory = state.settings.defaultMusicCategory
    }
    LaunchedEffect(state.settings.defaultAudiobookFilter) {
        bookFilter = state.settings.defaultAudiobookFilter
    }
    val haptics = LocalHapticFeedback.current
    val selectTab: (MainTab) -> Unit = { tab ->
        if (tab != selectedTab) haptics.step()
        userManuallySwitchedTab = true
        if (tab == MainTab.PODCASTS && tab == selectedTab && podcastTab?.hasSubPage == true) {
            // Re-tapping Podcasts inside a podcast or the directory goes back to the overview.
            podcastTab.actions.closeFeed()
            podcastTab.actions.closeDirectory()
            podcastTab.actions.closeInbox()
        } else if (tab == selectedTab) {
            // Re-tapping the active tab scrolls it back to the top (Spotify / YouTube convention)
            scope.launch { tabListStates.getValue(tab).animateScrollToItem(0) }
        } else {
            selectedTab = tab
        }
    }

    // Car Mode renders its own feedback banner on top; don't also queue a hidden snackbar underneath.
    LaunchedEffect(feedbackMessage, state.isCarMode) {
        if (!feedbackMessage.isNullOrBlank() && !state.isCarMode) {
            snackbarHostState.showSnackbar(feedbackMessage)
            onConsumeFeedback()
        }
    }
    // Podcast inbox actions ("Wysłuchane: 3 odcinki") can be taken back from the snackbar.
    LaunchedEffect(undoLabel, state.isCarMode) {
        val label = undoLabel
        if (!label.isNullOrBlank() && !state.isCarMode) {
            val result = snackbarHostState.showSnackbar(label, actionLabel = "Cofnij", duration = androidx.compose.material3.SnackbarDuration.Short)
            if (result == androidx.compose.material3.SnackbarResult.ActionPerformed) onUndo()
        }
    }
    val tabBadges = remember(podcastTab?.newTotal) {
        val n = podcastTab?.newTotal ?: 0
        if (n > 0) mapOf(MainTab.PODCASTS to n) else emptyMap()
    }

    val allOfflineTracks = remember(state.offlineFolders) {
        OfflineLibraryOrganizer.allTracks(state.offlineFolders)
    }
    val filteredTracks = remember(allOfflineTracks, searchQuery) {
        OfflineLibraryOrganizer.filterTracks(allOfflineTracks, searchQuery)
    }
    val sortedFolders = remember(state.offlineFolders, sortOrder, searchQuery) {
        OfflineLibraryOrganizer.sortFolders(state.offlineFolders, sortOrder, searchQuery)
    }
    val artistGroups = remember(filteredTracks, sortOrder) {
        OfflineLibraryOrganizer.groupByArtists(filteredTracks, sortOrder)
    }
    val albumGroups = remember(filteredTracks, sortOrder) {
        OfflineLibraryOrganizer.groupByAlbums(filteredTracks, sortOrder)
    }
    val favoriteTracks = remember(filteredTracks, state.settings.favoriteTrackUris, sortOrder) {
        val favSet = state.settings.favoriteTrackUris
        OfflineLibraryOrganizer.sortTracks(filteredTracks.filter { it.uriString in favSet }, sortOrder)
    }
    val singleTracks = remember(filteredTracks, sortOrder) {
        OfflineLibraryOrganizer.extractSingles(filteredTracks, sortOrder)
    }
    val sortedAllTracks = remember(filteredTracks, sortOrder) {
        OfflineLibraryOrganizer.sortTracks(filteredTracks, sortOrder)
    }
    val orderedStations = remember(state.stations, state.settings.favoriteStationIds) {
        val favs = state.settings.favoriteStationIds
        state.stations.sortedByDescending { it.id in favs }
    }
    val displayedStations = remember(orderedStations, radioFilterMode, state.settings.favoriteStationIds) {
        when (radioFilterMode) {
            1 -> orderedStations.filter { it.id in state.settings.favoriteStationIds }
            2 -> orderedStations.filter { it.isAdFree }
            else -> orderedStations
        }
    }
    val radioLibraryMatch = remember(state.activeSource, state.liveSubtitle, allOfflineTracks) {
        if (state.activeSource == PlaybackSource.RADIO && state.liveSubtitle.isNotBlank()) {
            SmartLibraryEngine.findOfflineMatchForRadioTrack(state.liveSubtitle, allOfflineTracks)
        } else null
    }
    val commutePlan = remember(selectedCommuteMin, state.audiobooks, albumGroups) {
        selectedCommuteMin?.let { mins ->
            SmartLibraryEngine.matchForDriveMinutes(mins, state.audiobooks, albumGroups)
        }
    }
    // Podcasts for the trip: "Do posłuchania" first, then started ones, then new ones.
    val podcastCommutePlan = remember(selectedCommuteMin, podcastTab?.inbox, podcastTab?.progress, podcastTab?.extras) {
        val pt = podcastTab
        val mins = selectedCommuteMin
        if (pt == null || mins == null) null else {
            val queued = pt.extras.podcastQueue.map { q -> pl.radiodrive.app.data.FeedEpisode(pl.radiodrive.app.data.PodcastFeed(q.subscription, listOf(q.episode)), 0) }
            pl.radiodrive.app.data.PodcastCommute.plan(
                mins,
                queued + pt.inProgress + pt.inbox,
                pt.progress,
                { url -> pt.extras.prefsFor(url).speed },
                System.currentTimeMillis()
            )
        }
    }
    val featured = remember(state.audiobooks, state.currentAudiobook, bookSeries) {
        pl.radiodrive.app.data.AudiobookSeries.featured(state.audiobooks, state.currentAudiobook, bookSeries)
    }
    val featuredAudiobook = featured?.first
    val featuredBookNote = featured?.second?.let { v -> listOf("Następny tom cyklu", v.label).filter { it.isNotBlank() }.joinToString(" · ") }.orEmpty()
    val volumeLabels = remember(bookSeries) {
        bookSeries.flatMap { it.volumes }.filter { it.number != null }.associate { it.book.id to it.label }
    }
    val filteredAudiobooks = remember(state.audiobooks, bookSearchQuery, bookFilter, bookSortOrder) {
        AudiobookLibraryOrganizer.filterAndSort(
            books = state.audiobooks,
            query = bookSearchQuery,
            filter = bookFilter,
            sortOrder = bookSortOrder
        )
    }
    // sections of the shelf: authors, or series
    val bookSections = remember(filteredAudiobooks, bookSortOrder, bookSeries) {
        when (bookSortOrder) {
            AudiobookSortOrder.AUTHOR_ASC -> AudiobookLibraryOrganizer.groupByAuthor(filteredAudiobooks)
                .map { it.copy(books = pl.radiodrive.app.data.AudiobookSeries.together(it.books, bookSeries)) }
            AudiobookSortOrder.SERIES -> AudiobookLibraryOrganizer.groupBySeries(filteredAudiobooks, bookSeries)
            else -> emptyList()
        }
    }

    val favoriteTracksKeys = remember(favoriteTracks) { favoriteTracks.stableKeys("fav_") { it.uriString } }
    val singleTracksKeys = remember(singleTracks) { singleTracks.stableKeys("single_") { it.uriString } }
    val sortedAllTracksKeys = remember(sortedAllTracks) { sortedAllTracks.stableKeys("track_") { it.uriString } }

    val isLandscape = androidx.compose.ui.platform.LocalConfiguration.current.orientation == Configuration.ORIENTATION_LANDSCAPE
    // Landscape gets one extra column on top of the user's setting instead of ignoring it.
    val gridCols = state.settings.gridColumns.coerceIn(2, 3) + if (isLandscape) 1 else 0
    val compactTiles = gridCols >= 3

    // On Start tab, the big Universal Hero Card is at item 0, so mini-player glides in only when scrolled down.
    // On Radio / Muzyka / Książki tabs, mini-player stays cleanly docked above Bottom Nav (Spotify / Audioteka UX).
    val showFloatingMiniPlayer by remember(selectedTab) {
        derivedStateOf {
            selectedTab != MainTab.HOME || listState.firstVisibleItemIndex > 0
        }
    }

    val topSubtitle = when (selectedTab) {
        MainTab.HOME -> "3DAC Player · 3-w-1"
        MainTab.RADIO -> "${plural(state.stations.size, "stacja", "stacje", "stacji")}"
        MainTab.MUSIC -> "${plural(allOfflineTracks.size, "utwór", "utwory", "utworów")} · ${plural(albumGroups.size, "płyta", "płyty", "płyt")}"
        MainTab.AUDIOBOOKS -> "${plural(state.audiobooks.size, "audiobook", "audiobooki", "audiobooków")}"
        MainTab.PODCASTS -> podcastTab?.let { pt ->
            val newTotal = pt.newTotal
            "${plural(pt.subscriptions.size, "subskrypcja", "subskrypcje", "subskrypcji")}" + if (newTotal > 0) " · ${plural(newTotal, "nowy", "nowe", "nowych")}" else ""
        } ?: "Podcasty"
    }

    val miniPlayer: @Composable () -> Unit = {
        val isBook = state.activeSource == PlaybackSource.AUDIOBOOK
        MiniPlayer(
            state = state,
            onExpand = onExpandUnifiedPlayer,
            onTogglePlayPause = onTogglePlayPause,
            onSwipeNext = { if (isBook) onSeekDelta(30_000L) else onSkipNext() },
            onSwipePrevious = { if (isBook) onSeekDelta(-15_000L) else onSkipPrevious() },
            onSecondaryAction = {
                when (state.activeSource) {
                    PlaybackSource.RADIO -> if (state.adGuard.isSkippingAd) onCancelAdSkip() else onTriggerManualAdSkip()
                    PlaybackSource.AUDIOBOOK -> onSeekDelta(30_000L)
                    PlaybackSource.OFFLINE -> onSkipNext()
                }
            }
        )
    }

    // How much of the bottom the floating bar covers (measured: it grows with the font size).
    var miniPlayerPx by remember { mutableIntStateOf(0) }
    var tabsPx by remember { mutableIntStateOf(0) }
    val bottomBarHeight = with(LocalDensity.current) {
        val mini = if (miniPlayerPx > 0) miniPlayerPx.toDp() else 67.dp
        val tabs = if (tabsPx > 0) tabsPx.toDp() else 66.dp
        val systemBar = WindowInsets.navigationBars.getBottom(this).toDp()
        systemBar + 8.dp + if (isLandscape) mini else if (showFloatingMiniPlayer) mini + tabs else tabs
    }

    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        // Insets are handled by the content itself (edge-to-edge glass UI); with no Scaffold bars
        // the inner padding is therefore zero, but it is still applied for correctness.
        contentWindowInsets = WindowInsets(0, 0, 0, 0),
        snackbarHost = {
            // Lift snackbars above the custom floating mini-player / bottom nav, which are drawn
            // inside the content (not as Scaffold bars) and would otherwise be covered.
            val snackbarLift = when {
                isLandscape && !showFloatingMiniPlayer -> 0.dp
                else -> bottomBarHeight
            }
            SnackbarHost(hostState = snackbarHostState, modifier = Modifier.padding(bottom = snackbarLift))
        }
    ) { scaffoldPadding ->
        val mainContentBody: @Composable (Modifier) -> Unit = { containerModifier ->
            Box(modifier = containerModifier) {
                if (isLandscape && selectedTab == MainTab.HOME) {
                    // ==================== LANDSCAPE 2-PANE HOME DASHBOARD (NO CRAMPED TOP/BOTTOM BARS!) ====================
                    Row(
                        modifier = Modifier
                            .fillMaxSize()
                            .hazeSource(state = hazeState)
                            .statusBarsPadding()
                            .navigationBarsPadding()
                            .displayCutoutPadding()
                            .padding(start = 14.dp, end = 10.dp, top = 8.dp, bottom = 8.dp),
                        horizontalArrangement = Arrangement.spacedBy(14.dp)
                    ) {
                        Column(
                            modifier = Modifier
                                .weight(0.46f)
                                .fillMaxHeight()
                                .verticalScroll(rememberScrollState()),
                            verticalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            if (alarmRinging) AlarmRingingCard(onSnoozeAlarm, onStopAlarm)
                            if (!state.errorMessage.isNullOrBlank()) {
                                Surface(
                                    shape = AppShapes.medium,
                                    color = MaterialTheme.colorScheme.error.copy(alpha = 0.14f),
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    Text(
                                        text = state.errorMessage,
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.error,
                                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp)
                                    )
                                }
                            }
                            CoverTheme(state) { UniversalHeroPlayerCard(
                                state = state,
                                onExpandPlayer = onExpandUnifiedPlayer,
                                onTogglePlayPause = onTogglePlayPause,
                                onSkipPrevious = onSkipPrevious,
                                onSkipNext = onSkipNext,
                                onSeekTo = onSeekTo,
                                onSeekDelta = onSeekDelta,
                                onTriggerManualAdSkip = onTriggerManualAdSkip,
                                onCancelAdSkip = onCancelAdSkip,
                                onOpenEqualizer = onOpenEqualizer,
                                onOpenLyrics = onOpenLyrics,
                                onOpenCurrentAlbum = onOpenCurrentAlbum,
                                onOpenRadioHistory = { showRadioHistorySheet = true },
                                onQuickBookmark = onQuickBookmark,
                                onOpenCurrentPodcast = onOpenCurrentPodcast
                            ) }
                            if (radioLibraryMatch != null) {
                                RadioToHiFiBridgeBanner(
                                    match = radioLibraryMatch,
                                    onPlayHiFi = { onPlayRadioLibraryMatch(radioLibraryMatch.track) }
                                )
                            }
                            if (showBatteryHint && !state.isBatteryUnrestricted) {
                                BatteryHintBar(onClick = onOpenBatteryHelp, onHide = onHideBatteryHint)
                            }
                            if (showDeskHint) DeskHintBar(onOpen = onOpenDesk, onHide = onHideDeskHint)
                            if (allOfflineTracks.isNotEmpty()) MixCard(onPlay = onPlayMix)
                        }

                        LazyColumn(
                            state = listState,
                            modifier = Modifier
                                .weight(0.54f)
                                .fillMaxHeight(),
                            contentPadding = PaddingValues(bottom = 12.dp),
                            verticalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            if (featuredAudiobook != null) {
                                item(key = "ls_home_continue_book") {
                                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                        HomeSectionHeader(
                                            title = "Kontynuuj audiobooka",
                                            actionLabel = "Wszystkie",
                                            onAction = {
                                                userManuallySwitchedTab = true
                                                selectedTab = MainTab.AUDIOBOOKS
                                            }
                                        )
                                        FeaturedAudiobookResumeCard(
                                            book = featuredAudiobook,
                                            isCurrentlyPlaying = state.activeSource == PlaybackSource.AUDIOBOOK &&
                                                state.currentAudiobook?.id == featuredAudiobook.id && state.isPlaying,
                                            onCardClick = { onOpenAudiobookDetail(featuredAudiobook) },
                                            onPlayClick = { onPlayAudiobookQuick(featuredAudiobook) },
                                note = featuredBookNote
                                        )
                                    }
                                }
                            }

                            item(key = "ls_home_stations_rail") {
                                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                    HomeSectionHeader(
                                        title = "Twoje stacje radiowe",
                                        actionLabel = "Wszystkie (${state.stations.size})",
                                        onAction = {
                                            userManuallySwitchedTab = true
                                            selectedTab = MainTab.RADIO
                                        }
                                    )
                                    LazyRow(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                                        items(orderedStations.take(10), key = { "ls_rail_${it.id}" }) { station ->
                                            val isCurrent = state.activeSource == PlaybackSource.RADIO &&
                                                state.currentStation?.id == station.id
                                            HomeStationSquareCard(
                                                station = station,
                                                isActive = isCurrent,
                                                isPlaying = isCurrent && state.isPlaying,
                                                isFavorite = station.id in state.settings.favoriteStationIds,
                                                onClick = { onPlayStation(station) }
                                            )
                                        }
                                    }
                                }
                            }

                            if (albumGroups.isNotEmpty()) {
                                item(key = "ls_home_albums_rail") {
                                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                        HomeSectionHeader(
                                            title = "Twoje płyty (FLAC / MP3)",
                                            actionLabel = "Biblioteka",
                                            onAction = {
                                                userManuallySwitchedTab = true
                                                selectedTab = MainTab.MUSIC
                                            }
                                        )
                                        LazyRow(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                                            items(albumGroups.take(12), key = { "ls_home_alb_${it.id}" }) { group ->
                                                val totalDur = group.tracks.sumOf { it.durationMs.coerceAtLeast(0L) }
                                                val isGroupActive = state.activeSource == PlaybackSource.OFFLINE &&
                                                    (state.currentTrack?.uriString?.let { cur -> group.tracks.any { it.uriString == cur } } == true ||
                                                        state.currentQueueTitle == group.title)
                                                Box(modifier = Modifier.width(136.dp)) {
                                                    MediaCoverTileCard(
                                                        title = group.title,
                                                        subtitle = group.subtitle,
                                                        artworkPath = group.artworkPath,
                                                        isActive = isGroupActive,
                                                        isPlaying = state.isPlaying,
                                                        compact = true,
                                                        badgeText = if (totalDur > 0L) TimeFormatters.formatCompactRemaining(totalDur) else null,
                                                        onCardClick = { onOpenAlbumDetail(group) },
                                                        heroKey = "album:${group.id}",
                                                        onPlayClick = { onPlayQueue(group.title, group.tracks, 0) }
                                                    )
                                                }
                                            }
                                        }
                                    }
                                }
                            }

                            if (state.audiobooks.isNotEmpty() || albumGroups.isNotEmpty() || podcastTab?.subscriptions?.isNotEmpty() == true) {
                                item(key = "ls_home_smart_commute") {
                                    SmartCommuteCard(
                                        selectedMinutes = selectedCommuteMin,
                                        plan = commutePlan,
                                        onSelectMinutes = { mins ->
                                            selectedCommuteMin = if (selectedCommuteMin == mins) null else mins
                                        },
                                        onPlayBook = onPlayAudiobookQuick,
                                        onPlayAlbum = { group -> onPlayQueue(group.title, group.tracks, 0) },
                                        podcastPlan = podcastCommutePlan,
                                        onPlayPodcasts = { items, title -> podcastTab?.actions?.playSet?.invoke(items, title) }
                                    )
                                }
                            }

                            podcastTab?.let { pt -> listenNextItem(pt, state) }
                            item(key = "ls_home_podcasts") {
                                HomePodcastsCard(
                                    podcastCount = podcastCount,
                                    onClick = { selectTab(MainTab.PODCASTS) }
                                )
                            }

                            if (state.radioHistory.isNotEmpty()) {
                                item(key = "ls_home_radio_history") {
                                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                        HomeSectionHeader(
                                            title = "Ostatnio grane w radiu",
                                            actionLabel = "Historia (${state.radioHistory.size})",
                                            onAction = { showRadioHistorySheet = true }
                                        )
                                        Surface(
                                            shape = AppShapes.medium,
                                            color = MaterialTheme.colorScheme.surfaceContainer,
                                            modifier = Modifier.fillMaxWidth()
                                        ) {
                                            Column(modifier = Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                                state.radioHistory.take(3).forEachIndexed { idx, entry ->
                                                    if (idx > 0) HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f))
                                                    Row(
                                                        modifier = Modifier
                                                            .fillMaxWidth()
                                                            .clickable { showRadioHistorySheet = true },
                                                        verticalAlignment = Alignment.CenterVertically,
                                                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                                                    ) {
                                                        Icon(Icons.Rounded.MusicNote, contentDescription = null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(16.dp))
                                                        Column(modifier = Modifier.weight(1f)) {
                                                            Text(entry.trackTitle, style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                                            Text(entry.stationName, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1)
                                                        }
                                                    }
                                                }
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }
                } else {
                    // Content draws edge-to-edge behind real GPU Haze-blurred glass bars!
                    LazyColumn(
                        state = listState,
                        modifier = Modifier
                            .fillMaxSize()
                            .hazeSource(state = hazeState)
                            .then(
                                if (isLandscape) Modifier
                                    .statusBarsPadding()
                                    .displayCutoutPadding()
                                    .padding(start = 14.dp, end = 10.dp)
                                else Modifier.padding(horizontal = 16.dp)
                            ),
                        contentPadding = PaddingValues(
                            top = if (isLandscape) 8.dp else listTopPadding,
                            bottom = when {
                                isLandscape && !showFloatingMiniPlayer -> 16.dp
                                else -> bottomBarHeight + 16.dp
                            }
                        ),
                        verticalArrangement = Arrangement.spacedBy(if (isLandscape) 10.dp else 14.dp)
                    ) {
                        if (isLandscape) {
                            item(key = "landscape_inline_header") {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(horizontal = 2.dp, vertical = 2.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.SpaceBetween
                                ) {
                                    Text(
                                        text = selectedTab.labelPl,
                                        style = MaterialTheme.typography.titleLarge,
                                        fontWeight = FontWeight.Bold
                                    )
                                    Row(verticalAlignment = Alignment.CenterVertically) {
                                        Text(
                                            text = topSubtitle,
                                            style = MaterialTheme.typography.labelMedium,
                                            color = MaterialTheme.colorScheme.primary
                                        )
                                        IconButton(onClick = onOpenGlobalSearch) {
                                            Icon(Icons.Rounded.Search, contentDescription = "Szukaj wszędzie")
                                        }
                                    }
                                }
                            }
                        }
            if (alarmRinging) {
                item(key = "alarm_banner") { AlarmRingingCard(onSnoozeAlarm, onStopAlarm) }
            }
            if (!state.errorMessage.isNullOrBlank()) {
                item(key = "error_banner") {
                    Surface(
                        shape = AppShapes.medium,
                        color = MaterialTheme.colorScheme.error.copy(alpha = 0.14f),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(
                            text = state.errorMessage,
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.error,
                            modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp)
                        )
                    }
                }
            }

            when (selectedTab) {
                // ==================== TAB: START (SPOTIFY / AUDIOTEKA HUB) ====================
                MainTab.HOME -> {
                    item(key = "universal_hero_player") {
                        CoverTheme(state) { UniversalHeroPlayerCard(
                            state = state,
                            onExpandPlayer = onExpandUnifiedPlayer,
                            onTogglePlayPause = onTogglePlayPause,
                            onSkipPrevious = onSkipPrevious,
                            onSkipNext = onSkipNext,
                            onSeekTo = onSeekTo,
                            onSeekDelta = onSeekDelta,
                            onTriggerManualAdSkip = onTriggerManualAdSkip,
                            onCancelAdSkip = onCancelAdSkip,
                            onOpenEqualizer = onOpenEqualizer,
                            onOpenLyrics = onOpenLyrics,
                            onOpenCurrentAlbum = onOpenCurrentAlbum,
                            onOpenRadioHistory = { showRadioHistorySheet = true },
                            onQuickBookmark = onQuickBookmark,
                            onOpenCurrentPodcast = onOpenCurrentPodcast
                        ) }
                    }

                    if (showBatteryHint && !state.isBatteryUnrestricted) {
                        item(key = "battery_banner") {
                            BatteryHintBar(onClick = onOpenBatteryHelp, onHide = onHideBatteryHint)
                        }
                    }

                    if (showDeskHint) {
                        item(key = "desk_hint") { DeskHintBar(onOpen = onOpenDesk, onHide = onHideDeskHint) }
                    }

                    // Everything listened to lately, to go back to a podcast, a book or an album in one tap.
                    // What is playing right now is already in the player card above.
                    val playingId = when {
                        !state.isPlaying -> null
                        state.activeSource == PlaybackSource.RADIO -> state.currentStation?.id?.let { "radio:$it" }
                        state.activeSource == PlaybackSource.AUDIOBOOK -> state.currentAudiobook?.id?.let { "book:$it" }
                        pl.radiodrive.app.data.PodcastCodec.isPodcastTrack(state.currentTrack) -> state.currentTrack?.uriString?.let { "podcast:$it" }
                        else -> "music:" + state.currentQueueTitle.ifBlank { state.currentTrack?.uriString.orEmpty() }
                    }
                    podcastTab?.let { pt -> listenNextItem(pt, state) }
                    recentPlaysItems(
                        entries = recentPlays.filterNot { it.id == playingId },
                        onResume = onResumeRecent,
                        onRemove = onRemoveRecent,
                        onClear = onClearRecent
                    )
                    if (allOfflineTracks.isNotEmpty()) {
                        item(key = "home_mix") { MixCard(onPlay = onPlayMix) }
                    }

                    // Radar -> Offline Library Hi-Fi Bridge (1-tap jump from radio stream to your local FLAC/MP3!)
                    if (radioLibraryMatch != null) {
                        item(key = "home_radio_hifi_match") {
                            RadioToHiFiBridgeBanner(
                                match = radioLibraryMatch,
                                onPlayHiFi = { onPlayRadioLibraryMatch(radioLibraryMatch.track) }
                            )
                        }
                    }

                    // 1. Audioteka-style "Kontynuuj słuchanie" Audiobook Card
                    if (featuredAudiobook != null) {
                        item(key = "home_continue_book") {
                            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                HomeSectionHeader(
                                    title = "Kontynuuj audiobooka",
                                    actionLabel = "Wszystkie",
                                    onAction = {
                                        userManuallySwitchedTab = true
                                        selectedTab = MainTab.AUDIOBOOKS
                                    }
                                )
                                FeaturedAudiobookResumeCard(
                                    book = featuredAudiobook,
                                    isCurrentlyPlaying = state.activeSource == PlaybackSource.AUDIOBOOK &&
                                        state.currentAudiobook?.id == featuredAudiobook.id && state.isPlaying,
                                    onCardClick = { onOpenAudiobookDetail(featuredAudiobook) },
                                    onPlayClick = { onPlayAudiobookQuick(featuredAudiobook) },
                                note = featuredBookNote
                                )
                            }
                        }
                    }

                    // 1A. Podcasts Hub Entry Card (always visible on Start in both portrait & landscape!)
                    item(key = "home_podcasts_card") {
                        HomePodcastsCard(
                            podcastCount = podcastCount,
                            onClick = { selectTab(MainTab.PODCASTS) }
                        )
                    }

                    // 1B. Smart Commute "Dojazd" Matcher (pick drive time -> matching chapters & full albums)
                    if (state.audiobooks.isNotEmpty() || albumGroups.isNotEmpty() || podcastTab?.subscriptions?.isNotEmpty() == true) {
                        item(key = "home_smart_commute") {
                            SmartCommuteCard(
                                selectedMinutes = selectedCommuteMin,
                                plan = commutePlan,
                                onSelectMinutes = { mins ->
                                    selectedCommuteMin = if (selectedCommuteMin == mins) null else mins
                                },
                                onPlayBook = onPlayAudiobookQuick,
                                onPlayAlbum = { group -> onPlayQueue(group.title, group.tracks, 0) },
                                podcastPlan = podcastCommutePlan,
                                onPlayPodcasts = { items, title -> podcastTab?.actions?.playSet?.invoke(items, title) }
                            )
                        }
                    }

                    // 2. Quick-Launch Polish Radio Stations Carousel
                    item(key = "home_stations_rail") {
                        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            HomeSectionHeader(
                                title = "Twoje stacje radiowe",
                                actionLabel = "Wszystkie (${state.stations.size})",
                                onAction = {
                                    userManuallySwitchedTab = true
                                    selectedTab = MainTab.RADIO
                                }
                            )
                            LazyRow(
                                horizontalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                items(orderedStations.take(10), key = { "rail_${it.id}" }) { station ->
                                    val isCurrent = state.activeSource == PlaybackSource.RADIO &&
                                        state.currentStation?.id == station.id
                                    HomeStationSquareCard(
                                        station = station,
                                        isActive = isCurrent,
                                        isPlaying = isCurrent && state.isPlaying,
                                        isFavorite = station.id in state.settings.favoriteStationIds,
                                        onClick = { onPlayStation(station) }
                                    )
                                }
                            }
                        }
                    }

                    // 3. Spotify-style Albums Rail (tap enters full-screen AlbumDetailScreen)
                    if (albumGroups.isNotEmpty()) {
                        item(key = "home_albums_rail") {
                            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                HomeSectionHeader(
                                    title = "Twoje płyty (FLAC / MP3)",
                                    actionLabel = "Biblioteka",
                                    onAction = {
                                        userManuallySwitchedTab = true
                                        selectedTab = MainTab.MUSIC
                                    }
                                )
                                LazyRow(
                                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                                ) {
                                    items(albumGroups.take(12), key = { "home_alb_${it.id}" }) { group ->
                                        val totalDur = group.tracks.sumOf { it.durationMs.coerceAtLeast(0L) }
                                        Box(modifier = Modifier.width(148.dp)) {
                                            MediaCoverTileCard(
                                                title = group.title,
                                                subtitle = group.subtitle,
                                                artworkPath = group.artworkPath,
                                                isActive = state.activeSource == PlaybackSource.OFFLINE &&
                                                    state.currentQueueTitle == group.title,
                                                compact = true,
                                                badgeText = if (totalDur > 0L) TimeFormatters.formatCompactRemaining(totalDur) else null,
                                                onCardClick = { onOpenAlbumDetail(group) },
                                                heroKey = "album:${group.id}",
                                                onPlayClick = { onPlayQueue(group.title, group.tracks, 0) }
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    } else if (state.offlineFolders.isEmpty()) {
                        item(key = "home_setup_libraries") {
                            Surface(
                                shape = AppShapes.large,
                                color = MaterialTheme.colorScheme.surfaceContainer,
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Column(
                                    modifier = Modifier.padding(16.dp),
                                    verticalArrangement = Arrangement.spacedBy(10.dp)
                                ) {
                                    Text("Podepnij swoją muzykę i książki", style = MaterialTheme.typography.titleMedium)
                                    Text(
                                        text = "Wskaż foldery FLAC/MP3 oraz katalog z audiobookami, aby korzystać z pełnego 3-w-1.",
                                        style = MaterialTheme.typography.bodyMedium,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                        FilledTonalButton(
                                            onClick = onAddFolderClick,
                                            shape = AppShapes.medium,
                                            modifier = Modifier.weight(1f)
                                        ) {
                                            Icon(Icons.Rounded.LibraryMusic, contentDescription = null, modifier = Modifier.size(16.dp))
                                            Spacer(modifier = Modifier.width(6.dp))
                                            Text("Muzyka", maxLines = 1)
                                        }
                                        FilledTonalButton(
                                            onClick = onAddAudiobookFolderClick,
                                            shape = AppShapes.medium,
                                            modifier = Modifier.weight(1f)
                                        ) {
                                            Icon(Icons.AutoMirrored.Rounded.MenuBook, contentDescription = null, modifier = Modifier.size(16.dp))
                                            Spacer(modifier = Modifier.width(6.dp))
                                            Text("Książki", maxLines = 1)
                                        }
                                    }
                                }
                            }
                        }
                    }

                    // 4. Recent Radio History Peek
                    if (state.radioHistory.isNotEmpty()) {
                        item(key = "home_radio_history_peek") {
                            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                HomeSectionHeader(
                                    title = "Ostatnio grane w radiu",
                                    actionLabel = "Historia (${state.radioHistory.size})",
                                    onAction = { showRadioHistorySheet = true }
                                )
                                Surface(
                                    shape = AppShapes.large,
                                    color = MaterialTheme.colorScheme.surfaceContainer,
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                        state.radioHistory.take(3).forEachIndexed { idx, entry ->
                                            if (idx > 0) HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f))
                                            Row(
                                                modifier = Modifier
                                                    .fillMaxWidth()
                                                    .clickable { showRadioHistorySheet = true },
                                                verticalAlignment = Alignment.CenterVertically,
                                                horizontalArrangement = Arrangement.spacedBy(10.dp)
                                            ) {
                                                Icon(
                                                    Icons.Rounded.MusicNote,
                                                    contentDescription = null,
                                                    tint = MaterialTheme.colorScheme.primary,
                                                    modifier = Modifier.size(18.dp)
                                                )
                                                Column(modifier = Modifier.weight(1f)) {
                                                    Text(entry.trackTitle, style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                                    Text(entry.stationName, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1)
                                                }
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }
                }

                // ==================== TAB: RADIO PL ====================
                MainTab.RADIO -> {
                    item(key = "radio_toolbar") {
                        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                FilledTonalButton(
                                    onClick = { showRadioHistorySheet = true },
                                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp),
                                    shape = AppShapes.medium,
                                    modifier = Modifier.weight(1f)
                                ) {
                                    Icon(Icons.Rounded.History, contentDescription = null, modifier = Modifier.size(16.dp))
                                    Spacer(modifier = Modifier.width(6.dp))
                                    Text(
                                        text = if (state.savedRadioTracks.isEmpty()) "Historia & Radar"
                                        else "Radar (${state.savedRadioTracks.size})",
                                        style = MaterialTheme.typography.labelLarge,
                                        maxLines = 1
                                    )
                                }
                                Button(
                                    onClick = { showAddStationSheet = true },
                                    contentPadding = PaddingValues(horizontal = 14.dp, vertical = 8.dp),
                                    shape = AppShapes.medium,
                                    modifier = Modifier.weight(1f)
                                ) {
                                    Icon(Icons.Rounded.Add, contentDescription = null, modifier = Modifier.size(16.dp))
                                    Spacer(modifier = Modifier.width(6.dp))
                                    Text("Dodaj stację", style = MaterialTheme.typography.labelLarge, maxLines = 1)
                                }
                            }

                            LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                item {
                                    FilterChip(
                                        selected = radioFilterMode == 0,
                                        onClick = { radioFilterMode = 0 },
                                        label = { Text("Wszystkie (${orderedStations.size})") }
                                    )
                                }
                                item {
                                    val favCount = orderedStations.count { it.id in state.settings.favoriteStationIds }
                                    FilterChip(
                                        selected = radioFilterMode == 1,
                                        onClick = { radioFilterMode = 1 },
                                        label = { Text("Ulubione ($favCount)") }
                                    )
                                }
                                item {
                                    val adFreeCount = orderedStations.count { it.isAdFree }
                                    FilterChip(
                                        selected = radioFilterMode == 2,
                                        onClick = { radioFilterMode = 2 },
                                        label = { Text("Bez reklam ($adFreeCount)") }
                                    )
                                }
                            }
                        }
                    }

                    if (displayedStations.isEmpty()) {
                        item(key = "empty_radio_filter") {
                            EmptyFilterNotice("Brak stacji spełniających ten filtr. Kliknij serce przy ulubionych stacjach lub zmień filtr.")
                        }
                    } else if (isLandscape) {
                        val stationRows = displayedStations.chunked(2)
                        itemsIndexed(stationRows, key = { idx, _ -> "radio_ls_row_$idx" }) { _, rowStations ->
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                for (station in rowStations) {
                                    val isSelected = state.activeSource == PlaybackSource.RADIO &&
                                        state.currentStation?.id == station.id
                                    StationRowCard(
                                        station = station,
                                        isSelected = isSelected,
                                        isPlaying = isSelected && state.isPlaying,
                                        isFavorite = station.id in state.settings.favoriteStationIds,
                                        onClick = { onPlayStation(station) },
                                        onToggleFavorite = { onToggleFavoriteStation(station.id) },
                                        onDelete = { pendingRemoveStation = station },
                                        modifier = Modifier.weight(1f)
                                    )
                                }
                                if (rowStations.size == 1) Spacer(modifier = Modifier.weight(1f))
                            }
                        }
                    } else {
                        items(displayedStations, key = { it.id }) { station ->
                            val isSelected = state.activeSource == PlaybackSource.RADIO &&
                                state.currentStation?.id == station.id
                            StationRowCard(
                                station = station,
                                isSelected = isSelected,
                                isPlaying = isSelected && state.isPlaying,
                                isFavorite = station.id in state.settings.favoriteStationIds,
                                onClick = { onPlayStation(station) },
                                onToggleFavorite = { onToggleFavoriteStation(station.id) },
                                onDelete = { pendingRemoveStation = station },
                                modifier = Modifier.animateItem()
                            )
                        }
                    }
                }

                // ==================== TAB: MUZYKA OFFLINE ====================
                MainTab.MUSIC -> {
                    item(key = "offline_toolbar") {
                        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Row(verticalAlignment = Alignment.CenterVertically) {
                                        Text(
                                            text = if (state.musicSync.isSyncing) "Indeksowanie..." else "${state.offlineFolders.size} katalogi",
                                            style = MaterialTheme.typography.labelLarge,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                        if (state.musicSync.isSyncing) {
                                            Spacer(modifier = Modifier.width(8.dp))
                                            CircularProgressIndicator(modifier = Modifier.size(14.dp), strokeWidth = 2.dp)
                                        }
                                    }
                                    if (state.musicSync.lastMessage.isNotBlank()) {
                                        Text(
                                            text = state.musicSync.lastMessage,
                                            style = MaterialTheme.typography.bodyMedium,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.8f),
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    }
                                }
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    IconButton(onClick = onRefreshMusicLibrary, modifier = Modifier.size(48.dp)) {
                                        Icon(Icons.Rounded.Refresh, contentDescription = "Odśwież przyrostowo", modifier = Modifier.size(20.dp))
                                    }
                                    IconButton(onClick = onToggleShuffle, modifier = Modifier.size(48.dp)) {
                                        Icon(
                                            imageVector = Icons.Rounded.Shuffle,
                                            contentDescription = "Losowo",
                                            tint = if (state.settings.shuffleOffline) MaterialTheme.colorScheme.primary
                                            else MaterialTheme.colorScheme.onSurfaceVariant,
                                            modifier = Modifier.size(20.dp)
                                        )
                                    }
                                    Box {
                                        IconButton(onClick = { showSortMenu = true }, modifier = Modifier.size(48.dp)) {
                                            Icon(Icons.AutoMirrored.Rounded.Sort, contentDescription = "Sortuj", tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(20.dp))
                                        }
                                        DropdownMenu(expanded = showSortMenu, onDismissRequest = { showSortMenu = false }) {
                                            OfflineSortOrder.entries.forEach { option ->
                                                DropdownMenuItem(
                                                    text = {
                                                        Text(
                                                            text = if (option == sortOrder) "✓ ${option.labelPl}" else option.labelPl,
                                                            fontWeight = if (option == sortOrder) FontWeight.Bold else FontWeight.Normal
                                                        )
                                                    },
                                                    onClick = {
                                                        sortOrder = option
                                                        showSortMenu = false
                                                    }
                                                )
                                            }
                                        }
                                    }
                                    FilledTonalButton(
                                        onClick = onAddFolderClick,
                                        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp),
                                        shape = AppShapes.medium
                                    ) {
                                        Icon(Icons.Rounded.Add, contentDescription = null, modifier = Modifier.size(16.dp))
                                        Spacer(modifier = Modifier.width(3.dp))
                                        Text("Folder", style = MaterialTheme.typography.labelMedium)
                                    }
                                }
                            }

                            if (state.offlineFolders.isNotEmpty()) {
                                SonoraPillSearchBar(
                                    query = searchQuery,
                                    onQueryChange = { searchQuery = it },
                                    placeholder = "Szukaj artysty, płyty, utworu..."
                                )

                                LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    items(OfflineCategory.entries) { cat ->
                                        val count = when (cat) {
                                            OfflineCategory.ALBUMS -> albumGroups.size
                                            OfflineCategory.ARTISTS -> artistGroups.size
                                            OfflineCategory.FOLDERS -> sortedFolders.size
                                            OfflineCategory.FAVORITES -> favoriteTracks.size
                                            OfflineCategory.PLAYLISTS -> userPlaylists.size + smartPlaylists.size
                                            OfflineCategory.SINGLES -> singleTracks.size
                                            OfflineCategory.TRACKS -> sortedAllTracks.size
                                        }
                                        FilterChip(
                                            selected = offlineCategory == cat,
                                            onClick = { offlineCategory = cat },
                                            label = { Text("${cat.labelPl} ($count)") }
                                        )
                                    }
                                }
                            }
                        }
                    }

                    if (state.offlineFolders.isEmpty() && !state.musicSync.isSyncing) {
                        item(key = "empty_folders") {
                            EmptyLibraryCard(
                                icon = Icons.Rounded.LibraryMusic,
                                title = "Brak dodanych katalogów z muzyką",
                                description = "Wskaż foldery FLAC / MP3. Biblioteka zapisze się w SQLite (przyrostowe skanowanie) z okładkami, czasami płyt i tekstami piosenek.",
                                buttonLabel = "Dodaj folder z muzyką",
                                onClick = onAddFolderClick
                            )
                        }
                    } else {
                        if (allOfflineTracks.isNotEmpty() && searchQuery.isBlank()) {
                            item(key = "music_mix") { MixCard(onPlay = onPlayMix) }
                        }
                        when (offlineCategory) {
                            OfflineCategory.PLAYLISTS -> {
                                item(key = "playlists_toolbar") {
                                    PlaylistsToolbar(
                                        onCreate = { showCreatePlaylist = true },
                                        onImport = { playlistActions?.importM3u?.invoke() },
                                        onImportYouTube = { playlistActions?.importYouTube?.invoke() }
                                    )
                                }
                                if (smartPlaylists.isNotEmpty()) {
                                    item(key = "smart_header") { PlaylistSectionHeader("Tworzone automatycznie") }
                                    itemsIndexed(smartPlaylists, key = { _, p -> "smartpl_${p.id}" }) { _, p ->
                                        PlaylistRowCard(
                                            playlist = p,
                                            isActive = state.activeSource == PlaybackSource.OFFLINE && state.currentQueueTitle == p.name,
                                            onOpen = { openPlaylistId = p.id },
                                            onPlay = { playlistActions?.play?.invoke(p, false, 0) },
                                            smart = true
                                        )
                                    }
                                    item(key = "user_header") { PlaylistSectionHeader("Twoje playlisty") }
                                }
                                if (userPlaylists.isEmpty()) {
                                    item(key = "empty_playlists") {
                                        EmptyFilterNotice("Brak playlist. Utwórz nową albo dodawaj utwory z menu ⋮ → „Dodaj do playlisty”.")
                                    }
                                } else {
                                    itemsIndexed(userPlaylists, key = { _, p -> "playlist_${p.id}" }) { _, p ->
                                        PlaylistRowCard(
                                            playlist = p,
                                            isActive = state.activeSource == PlaybackSource.OFFLINE && state.currentQueueTitle == p.name,
                                            onOpen = { openPlaylistId = p.id },
                                            onPlay = { playlistActions?.play?.invoke(p, false, 0) }
                                        )
                                    }
                                }
                            }
                            OfflineCategory.ALBUMS -> {
                                if (albumGroups.isEmpty()) {
                                    item(key = "empty_albums") { EmptyFilterNotice("Brak pełnych albumów. Sprawdź zakładkę „Single” lub „Foldery”.") }
                                } else {
                                    val rows = albumGroups.chunked(gridCols)
                                    itemsIndexed(rows, key = { idx, _ -> "alb_row_${gridCols}_$idx" }) { _, rowItems ->
                                        Row(
                                            modifier = Modifier.fillMaxWidth(),
                                            horizontalArrangement = Arrangement.spacedBy(if (compactTiles) 8.dp else 12.dp)
                                        ) {
                                            for (group in rowItems) {
                                                val totalDurMs = group.tracks.sumOf { it.durationMs.coerceAtLeast(0L) }
                                                val badge = when {
                                                    group.isCollection -> "${plural(group.subGroups.size, "płyta", "płyty", "płyt")}"
                                                    totalDurMs > 0L -> "${group.trackCount} · ${TimeFormatters.formatCompactRemaining(totalDurMs)}"
                                                    else -> "${group.trackCount} utw."
                                                }
                                                val isGroupActive = state.activeSource == PlaybackSource.OFFLINE &&
                                                    (state.currentTrack?.uriString?.let { cur -> group.tracks.any { it.uriString == cur } } == true ||
                                                        state.currentQueueTitle == group.title)
                                                MediaCoverTileCard(
                                                    title = group.title,
                                                    subtitle = group.subtitle,
                                                    artworkPath = group.artworkPath,
                                                    isActive = isGroupActive,
                                                    isPlaying = state.isPlaying,
                                                    compact = compactTiles,
                                                    badgeText = badge,
                                                    onCardClick = { onOpenAlbumDetail(group) },
                                                    heroKey = "album:${group.id}",
                                                    onLongClick = { onRequestDeleteGroup(group) },
                                                    onPlayClick = { onPlayQueue(group.title, group.tracks, 0) },
                                                    modifier = Modifier.weight(1f)
                                                )
                                            }
                                            repeat(gridCols - rowItems.size) { Spacer(modifier = Modifier.weight(1f)) }
                                        }
                                    }
                                }
                            }

                            OfflineCategory.ARTISTS -> {
                                if (artistGroups.isEmpty()) {
                                    item(key = "empty_artists") { EmptyFilterNotice("Brak artystów.") }
                                } else {
                                    val rows = artistGroups.chunked(gridCols)
                                    itemsIndexed(rows, key = { idx, _ -> "art_row_${gridCols}_$idx" }) { _, rowItems ->
                                        Row(
                                            modifier = Modifier.fillMaxWidth(),
                                            horizontalArrangement = Arrangement.spacedBy(if (compactTiles) 8.dp else 12.dp)
                                        ) {
                                            for (group in rowItems) {
                                                val totalDurMs = group.tracks.sumOf { it.durationMs.coerceAtLeast(0L) }
                                                val isGroupActive = state.activeSource == PlaybackSource.OFFLINE &&
                                                    (state.currentTrack?.uriString?.let { cur -> group.tracks.any { it.uriString == cur } } == true ||
                                                        state.currentQueueTitle == group.title)
                                                MediaCoverTileCard(
                                                    title = group.title,
                                                    subtitle = group.subtitle,
                                                    artworkPath = group.artworkPath,
                                                    isActive = isGroupActive,
                                                    isPlaying = state.isPlaying,
                                                    compact = compactTiles,
                                                    badgeText = if (totalDurMs > 0L) TimeFormatters.formatCompactRemaining(totalDurMs) else null,
                                                    onCardClick = { onOpenAlbumDetail(group) },
                                                    heroKey = "album:${group.id}",
                                                    onLongClick = { onRequestDeleteGroup(group) },
                                                    onPlayClick = { onPlayQueue(group.title, group.tracks, 0) },
                                                    modifier = Modifier.weight(1f)
                                                )
                                            }
                                            repeat(gridCols - rowItems.size) { Spacer(modifier = Modifier.weight(1f)) }
                                        }
                                    }
                                }
                            }

                            OfflineCategory.FOLDERS -> {
                                items(sortedFolders, key = { "folder:${it.uriString}" }) { folder ->
                                    val isActive = state.activeSource == PlaybackSource.OFFLINE && state.currentFolder?.uriString == folder.uriString
                                    val isExpanded = expandedFolderUri == folder.uriString
                                    FolderRowCard(
                                        folder = folder,
                                        isActive = isActive,
                                        isExpanded = isExpanded,
                                        currentTrackUri = state.currentTrack?.uriString,
                                        favoriteTrackUris = state.settings.favoriteTrackUris,
                                        onPlayFolder = { onPlayFolder(folder, 0) },
                                        onToggleExpand = { expandedFolderUri = if (isExpanded) null else folder.uriString },
                                        onPlayTrack = { idx -> onPlayFolder(folder, idx) },
                                        onToggleFavoriteTrack = onToggleFavoriteTrack,
                                        onDeleteTrack = onRequestDeleteTrack,
                                        onPlayNext = { onPlayTracksNext(listOf(it)) },
                                        onAddToQueue = { onAddTracksToQueue(listOf(it)) },
                                        onRemoveFolder = { pendingRemoveFolder = Triple(folder.uriString, folder.displayName, false) }
                                    )
                                }
                            }

                            OfflineCategory.FAVORITES -> {
                                if (favoriteTracks.isEmpty()) {
                                    item(key = "empty_favs") { EmptyFilterNotice("Brak ulubionych utworów. Kliknij serce przy dowolnym utworze, aby dodać go tutaj.") }
                                } else {
                                    item(key = "play_all_favs") {
                                        Button(
                                            onClick = { onPlayQueue("Ulubione utwory", favoriteTracks, 0) },
                                            shape = AppShapes.medium,
                                            modifier = Modifier.fillMaxWidth()
                                        ) {
                                            Icon(Icons.Rounded.PlayArrow, contentDescription = null)
                                            Spacer(modifier = Modifier.width(6.dp))
                                            Text("Odtwórz ulubione (${favoriteTracks.size})")
                                        }
                                    }
                                    itemsIndexed(favoriteTracks, key = { idx, _ -> favoriteTracksKeys[idx] }) { idx, track ->
                                        TrackListItemCard(
                                            modifier = Modifier.animateItem(),
                                            track = track,
                                            isActive = state.activeSource == PlaybackSource.OFFLINE && state.currentTrack?.uriString == track.uriString,
                                            isPlaying = state.isPlaying,
                                            isFavorite = true,
                                            onToggleFavorite = { onToggleFavoriteTrack(track.uriString) },
                                            onDelete = { onRequestDeleteTrack(track) },
                                            onPlayNext = { onPlayTracksNext(listOf(track)) },
                                            onAddToQueue = { onAddTracksToQueue(listOf(track)) },
                                            onClick = { onPlayQueue("Ulubione utwory", favoriteTracks, idx) }
                                        )
                                    }
                                }
                            }

                            OfflineCategory.SINGLES -> {
                                if (singleTracks.isEmpty()) {
                                    item(key = "empty_singles") { EmptyFilterNotice("Brak singli.") }
                                } else {
                                    item(key = "play_all_singles") {
                                        FilledTonalButton(
                                            onClick = { onPlayQueue("Single", singleTracks, 0) },
                                            shape = AppShapes.medium,
                                            modifier = Modifier.fillMaxWidth()
                                        ) {
                                            Icon(Icons.Rounded.PlayArrow, contentDescription = null)
                                            Spacer(modifier = Modifier.width(6.dp))
                                            Text("Odtwórz wszystkie single (${singleTracks.size})")
                                        }
                                    }
                                    itemsIndexed(singleTracks, key = { idx, _ -> singleTracksKeys[idx] }) { idx, track ->
                                        TrackListItemCard(
                                            modifier = Modifier.animateItem(),
                                            track = track,
                                            isActive = state.activeSource == PlaybackSource.OFFLINE && state.currentTrack?.uriString == track.uriString,
                                            isPlaying = state.isPlaying,
                                            isFavorite = track.uriString in state.settings.favoriteTrackUris,
                                            onToggleFavorite = { onToggleFavoriteTrack(track.uriString) },
                                            onDelete = { onRequestDeleteTrack(track) },
                                            onPlayNext = { onPlayTracksNext(listOf(track)) },
                                            onAddToQueue = { onAddTracksToQueue(listOf(track)) },
                                            onClick = { onPlayQueue("Single", singleTracks, idx) }
                                        )
                                    }
                                }
                            }

                            OfflineCategory.TRACKS -> {
                                if (sortedAllTracks.isEmpty()) {
                                    item(key = "empty_tracks") { EmptyFilterNotice("Brak utworów.") }
                                } else {
                                    item(key = "play_all_tracks") {
                                        FilledTonalButton(
                                            onClick = { onPlayQueue("Wszystkie utwory", sortedAllTracks, 0) },
                                            shape = AppShapes.medium,
                                            modifier = Modifier.fillMaxWidth()
                                        ) {
                                            Icon(Icons.Rounded.PlayArrow, contentDescription = null)
                                            Spacer(modifier = Modifier.width(6.dp))
                                            Text("Odtwórz wszystko (${sortedAllTracks.size})")
                                        }
                                    }
                                    itemsIndexed(sortedAllTracks, key = { idx, _ -> sortedAllTracksKeys[idx] }) { idx, track ->
                                        TrackListItemCard(
                                            modifier = Modifier.animateItem(),
                                            track = track,
                                            isActive = state.activeSource == PlaybackSource.OFFLINE && state.currentTrack?.uriString == track.uriString,
                                            isPlaying = state.isPlaying,
                                            isFavorite = track.uriString in state.settings.favoriteTrackUris,
                                            onToggleFavorite = { onToggleFavoriteTrack(track.uriString) },
                                            onDelete = { onRequestDeleteTrack(track) },
                                            onPlayNext = { onPlayTracksNext(listOf(track)) },
                                            onAddToQueue = { onAddTracksToQueue(listOf(track)) },
                                            onClick = { onPlayQueue("Wszystkie utwory", sortedAllTracks, idx) }
                                        )
                                    }
                                }
                            }
                        }
                    }
                }

                // ==================== TAB: PODCASTY ====================
                MainTab.PODCASTS -> {
                    if (podcastTab != null) podcastsTabItems(podcastTab, state.settings.gridColumns)
                }

                // ==================== TAB: AUDIOBOOKI (AUDIOTEKA / VOICE) ====================
                MainTab.AUDIOBOOKS -> {
                    if (bookSplit != null) {
                        item(key = "book_split") { BookSplitCard(bookSplit, onCancelBookSplit) }
                    }
                    if (featuredAudiobook != null && bookSearchQuery.isBlank() && bookFilter == AudiobookFilter.ALL) {
                        item(key = "book_featured_resume") {
                            FeaturedAudiobookResumeCard(
                                book = featuredAudiobook,
                                isCurrentlyPlaying = state.activeSource == PlaybackSource.AUDIOBOOK &&
                                    state.currentAudiobook?.id == featuredAudiobook.id && state.isPlaying,
                                onCardClick = { onOpenAudiobookDetail(featuredAudiobook) },
                                onPlayClick = { onPlayAudiobookQuick(featuredAudiobook) },
                                note = featuredBookNote
                            )
                        }
                    }

                    item(key = "audiobooks_toolbar") {
                        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Row(verticalAlignment = Alignment.CenterVertically) {
                                        Text(
                                            text = if (state.audiobookSync.isSyncing) "Skanuję książki..." else "Twoja półka (${state.audiobooks.size})",
                                            style = MaterialTheme.typography.labelLarge,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                        if (state.audiobookSync.isSyncing) {
                                            Spacer(modifier = Modifier.width(8.dp))
                                            CircularProgressIndicator(modifier = Modifier.size(14.dp), strokeWidth = 2.dp)
                                        }
                                    }
                                    Text(
                                        text = if (state.audiobookSync.lastMessage.isNotBlank()) state.audiobookSync.lastMessage
                                        else "Sortowanie: ${bookSortOrder.labelPl}",
                                        style = MaterialTheme.typography.bodyMedium,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.8f),
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    IconButton(onClick = onRefreshAudiobooksLibrary) {
                                        Icon(Icons.Rounded.Refresh, contentDescription = "Odśwież przyrostowo")
                                    }
                                    Box {
                                        IconButton(onClick = { showBookSortMenu = true }) {
                                            Icon(
                                                Icons.AutoMirrored.Rounded.Sort,
                                                contentDescription = "Sortuj książki",
                                                tint = MaterialTheme.colorScheme.primary
                                            )
                                        }
                                        DropdownMenu(
                                            expanded = showBookSortMenu,
                                            onDismissRequest = { showBookSortMenu = false }
                                        ) {
                                            AudiobookSortOrder.entries.forEach { option ->
                                                DropdownMenuItem(
                                                    text = {
                                                        Text(
                                                            text = if (option == bookSortOrder) "✓ ${option.labelPl}" else option.labelPl,
                                                            fontWeight = if (option == bookSortOrder) FontWeight.Bold else FontWeight.Normal
                                                        )
                                                    },
                                                    onClick = {
                                                        onBookSortOrderChange(option)
                                                        showBookSortMenu = false
                                                    }
                                                )
                                            }
                                        }
                                    }
                                    FilledTonalButton(
                                        onClick = onAddAudiobookFolderClick,
                                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                                        shape = AppShapes.medium
                                    ) {
                                        Icon(Icons.Rounded.Add, contentDescription = null, modifier = Modifier.size(16.dp))
                                        Spacer(modifier = Modifier.width(4.dp))
                                        Text("Folder", style = MaterialTheme.typography.labelMedium)
                                    }
                                }
                            }

                            if (state.audiobooks.isNotEmpty()) {
                                SonoraPillSearchBar(
                                    query = bookSearchQuery,
                                    onQueryChange = { bookSearchQuery = it },
                                    placeholder = "Szukaj tytułu lub autora..."
                                )

                                LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    items(AudiobookFilter.entries) { f ->
                                        val cnt = when (f) {
                                            AudiobookFilter.ALL -> state.audiobooks.size
                                            AudiobookFilter.CURRENT -> state.audiobooks.count { it.isStarted }
                                            AudiobookFilter.NOT_STARTED -> state.audiobooks.count { !it.isStarted && !it.isCompleted }
                                            AudiobookFilter.COMPLETED -> state.audiobooks.count { it.isCompleted }
                                        }
                                        FilterChip(
                                            selected = bookFilter == f,
                                            onClick = { bookFilter = f },
                                            label = { Text("${f.labelPl} ($cnt)") }
                                        )
                                    }
                                }
                            }
                        }
                    }

                    if (state.audiobooks.isEmpty() && !state.audiobookSync.isSyncing) {
                        item(key = "empty_audiobooks") {
                            EmptyLibraryCard(
                                icon = Icons.AutoMirrored.Rounded.MenuBook,
                                title = "Dodaj katalog z audiobookami",
                                description = "Każdy podfolder lub plik .m4b stanie się książką z okładką, opisem, zapamiętywaniem pozycji, rozdziałami i znacznikami czasu.",
                                buttonLabel = "Wybierz folder z audiobookami",
                                onClick = onAddAudiobookFolderClick
                            )
                        }
                    } else if (bookSections.isNotEmpty()) {
                        bookSections.forEachIndexed { sectionIdx, section ->
                            item(key = "author_hdr_${sectionIdx}_${section.author}") {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(top = 6.dp, start = 4.dp, end = 4.dp),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Text(
                                        text = section.author,
                                        style = MaterialTheme.typography.titleMedium,
                                        fontWeight = FontWeight.Bold,
                                        color = MaterialTheme.colorScheme.primary,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                        modifier = Modifier.weight(1f)
                                    )
                                    Text(
                                        text = "${section.books.size} poz.",
                                        style = MaterialTheme.typography.labelMedium,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                            }
                            val sectionRows = section.books.chunked(gridCols)
                            itemsIndexed(sectionRows, key = { idx, _ -> "auth_${sectionIdx}_${section.author}_${gridCols}_$idx" }) { _, rowItems ->
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.spacedBy(if (compactTiles) 8.dp else 12.dp)
                                ) {
                                    for (book in rowItems) {
                                        val pct = (book.progressFraction * 100).toInt()
                                        val isCurrent = state.activeSource == PlaybackSource.AUDIOBOOK &&
                                            state.currentAudiobook?.id == book.id
                                        MediaCoverTileCard(
                                            title = book.title,
                                            subtitle = listOfNotNull(
                                                volumeLabels[book.id],
                                                if (book.isCompleted) "Przeczytana"
                                                else "-${TimeFormatters.formatCompactRemaining(book.remainingMs, book.playbackSpeed)}"
                                            ).joinToString(" · "),
                                            artworkPath = book.artworkPath,
                                            isActive = isCurrent,
                                            isPlaying = state.isPlaying,
                                            isBook = true,
                                            compact = compactTiles,
                                            progressFraction = book.progressFraction,
                                            badgeText = when {
                                                book.isCompleted -> "✓ 100%"
                                                pct > 0 -> "$pct%"
                                                else -> "${book.chapters.size} rozdz."
                                            },
                                            onCardClick = { onOpenAudiobookDetail(book) },
                                            heroKey = "book:${book.id}",
                                            onLongClick = { onOpenAudiobookOptions(book) },
                                            onPlayClick = { onPlayAudiobookQuick(book) },
                                            modifier = Modifier.weight(1f)
                                        )
                                    }
                                    repeat(gridCols - rowItems.size) { Spacer(modifier = Modifier.weight(1f)) }
                                }
                            }
                        }
                    } else {
                        if (bookSortOrder == AudiobookSortOrder.SERIES && filteredAudiobooks.isNotEmpty()) {
                            item(key = "no_series_hint") {
                                Text(
                                    "Nie ma tu cykli. Aplikacja szuka ich w tytułach i nazwach folderów (np. „Wiedźmin, tom 3”). Możesz też przytrzymać książkę i wybrać „Cykl i numer tomu”.",
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.padding(horizontal = 4.dp)
                                )
                            }
                        }
                        val bookRows = filteredAudiobooks.chunked(gridCols)
                        itemsIndexed(bookRows, key = { idx, _ -> "book_row_${gridCols}_$idx" }) { _, rowItems ->
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(if (compactTiles) 8.dp else 12.dp)
                            ) {
                                for (book in rowItems) {
                                    val pct = (book.progressFraction * 100).toInt()
                                    val isCurrent = state.activeSource == PlaybackSource.AUDIOBOOK &&
                                        state.currentAudiobook?.id == book.id
                                    MediaCoverTileCard(
                                        title = book.title,
                                        subtitle = if (book.isCompleted) "${book.author} · Przeczytana"
                                        else "${book.author} · -${TimeFormatters.formatCompactRemaining(book.remainingMs, book.playbackSpeed)}",
                                        artworkPath = book.artworkPath,
                                        isActive = isCurrent,
                                        isPlaying = state.isPlaying,
                                        isBook = true,
                                        compact = compactTiles,
                                        progressFraction = book.progressFraction,
                                        badgeText = when {
                                            book.isCompleted -> "✓ 100%"
                                            pct > 0 -> "$pct%"
                                            else -> "${book.chapters.size} rozdz."
                                        },
                                        onCardClick = { onOpenAudiobookDetail(book) },
                                        heroKey = "book:${book.id}",
                                        onLongClick = { onOpenAudiobookOptions(book) },
                                        onPlayClick = { onPlayAudiobookQuick(book) },
                                        modifier = Modifier.weight(1f)
                                    )
                                }
                                repeat(gridCols - rowItems.size) { Spacer(modifier = Modifier.weight(1f)) }
                            }
                        }
                    }
                }
            }
            }
            }

            if (isLandscape) {
                // In Landscape: compact floating Mini-Player docked neatly at bottom-center of content area
                // (never overlapping the Right Side Nav Rail, and hidden on HOME where Hero Card is always visible!)
                AnimatedVisibility(
                    visible = showFloatingMiniPlayer && selectedTab != MainTab.HOME,
                    enter = slideInVertically { it / 2 } + fadeIn(),
                    exit = slideOutVertically { it / 2 } + fadeOut(),
                    modifier = Modifier
                        .align(Alignment.BottomCenter)
                        .navigationBarsPadding()
                        .widthIn(max = 560.dp)
                ) {
                    Box(Modifier.padding(horizontal = 10.dp, vertical = 6.dp).appGlass(hazeState, AppShapes.large)) { miniPlayer() }
                }
            } else {
                // Live GPU Haze-blurred Top Header Bar (Portrait)
                CleanAppTopBar(
                    title = selectedTab.labelPl,
                    subtitle = topSubtitle,
                    isBatteryUnrestricted = state.isBatteryUnrestricted,
                    hazeState = hazeState,
                    onEnterCarMode = onEnterCarMode,
                    onOpenSettings = onOpenSettings,
                    onOpenSearch = onOpenGlobalSearch,
                    modifier = Modifier
                        .align(Alignment.TopCenter)
                        .onSizeChanged { topBarHeightPx = it.height }
                )

                FloatingBottomBar(
                    tabOrder = tabOrder,
                    selectedTab = selectedTab,
                    hazeState = hazeState,
                    onSelectTab = selectTab,
                    showMiniPlayer = showFloatingMiniPlayer,
                    onHeights = { mini, tabs ->
                        if (mini != null && mini > 0) miniPlayerPx = mini
                        if (tabs != null) tabsPx = tabs
                    },
                    badges = tabBadges,
                    modifier = Modifier.align(Alignment.BottomCenter),
                    miniPlayer = miniPlayer
                )
            }
        }
        }

        if (isLandscape) {
            Row(modifier = Modifier.fillMaxSize().padding(scaffoldPadding)) {
                mainContentBody(
                    Modifier
                        .weight(1f)
                        .fillMaxHeight()
                )
                RightSideNavRail(
                    tabOrder = tabOrder,
                    selectedTab = selectedTab,
                    isBatteryUnrestricted = state.isBatteryUnrestricted,
                    onSelectTab = selectTab,
                    onEnterCarMode = onEnterCarMode,
                    onOpenSettings = onOpenSettings,
                    badges = tabBadges
                )
            }
        } else {
            mainContentBody(Modifier.fillMaxSize().padding(scaffoldPadding))
        }
    }

    val openPlaylist = (userPlaylists + smartPlaylists).firstOrNull { it.id == openPlaylistId }
    if (openPlaylist != null && playlistActions != null) {
        PlaylistDetailSheet(
            playlist = openPlaylist,
            actions = playlistActions,
            currentTrackUri = state.currentTrack?.uriString,
            onDismiss = { openPlaylistId = null }
        )
    }
    if (showCreatePlaylist && playlistActions != null) {
        PlaylistNameDialog(
            title = "Nowa playlista",
            initial = "",
            confirmLabel = "Utwórz",
            onConfirm = { name -> playlistActions.create(name, emptyList()); showCreatePlaylist = false },
            onDismiss = { showCreatePlaylist = false }
        )
    }

    if (showAddStationSheet) {
        AddStationSheet(
            existingStations = state.stations,
            remoteSearch = remoteSearch,
            onDismiss = { showAddStationSheet = false },
            onSearchRemote = onSearchRemoteStations,
            onAddRemoteStation = onAddRemoteStation,
            onAddManualStation = onAddCustomStation
        )
    }

    if (showRadioHistorySheet) {
        RadioHistorySheet(
            entries = state.radioHistory,
            savedTracks = state.savedRadioTracks,
            onDismiss = { showRadioHistorySheet = false },
            onClearHistory = onClearRadioHistory,
            onSaveEntryToRadar = onSaveHistoryEntryToRadar,
            onRemoveSavedTrack = onRemoveSavedRadioTrack,
            onOpenLyrics = { rawTitle ->
                showRadioHistorySheet = false
                onOpenLyricsForRawTitle(rawTitle)
            },
            onCopied = { copiedText ->
                scope.launch {
                    snackbarHostState.showSnackbar("Skopiowano: $copiedText")
                }
            }
        )
    }

    pendingRemoveStation?.let { station ->
        AlertDialog(
            onDismissRequest = { pendingRemoveStation = null },
            title = { Text("Usunąć stację z listy?") },
            text = {
                Text(
                    if (station.isCustom) "Stacja „${station.name}” zostanie usunięta z Twojej listy i ulubionych."
                    else "Domyślna stacja „${station.name}” zostanie usunięta z listy i ulubionych. W każdej chwili możesz ją przywrócić w Ustawienia → Radio."
                )
            },
            confirmButton = {
                Button(onClick = {
                    onRemoveStation(station)
                    pendingRemoveStation = null
                }) { Text("Usuń") }
            },
            dismissButton = {
                OutlinedButton(onClick = { pendingRemoveStation = null }) { Text("Anuluj") }
            }
        )
    }

    pendingRemoveFolder?.let { (uri, label, isAudiobook) ->
        AlertDialog(
            onDismissRequest = { pendingRemoveFolder = null },
            title = { Text("Usunąć folder z biblioteki?") },
            text = { Text("Folder „$label” zostanie odpięty z aplikacji i usunięty z cache. Pliki audio w pamięci telefonu pozostaną nietknięte.") },
            confirmButton = {
                Button(onClick = {
                    if (isAudiobook) onRemoveAudiobookFolder(uri) else onRemoveFolder(uri)
                    pendingRemoveFolder = null
                }) { Text("Usuń z listy") }
            },
            dismissButton = {
                OutlinedButton(onClick = { pendingRemoveFolder = null }) { Text("Anuluj") }
            }
        )
    }
}

// ==================== START HUB CARDS ====================

@Composable
private fun HomeSectionHeader(
    title: String,
    actionLabel: String,
    onAction: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 2.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(text = title, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
        Text(
            text = actionLabel,
            style = MaterialTheme.typography.labelLarge,
            color = MaterialTheme.colorScheme.primary,
            modifier = Modifier
                .clip(AppShapes.small)
                .clickable(onClick = onAction)
                .padding(horizontal = 6.dp, vertical = 2.dp)
        )
    }
}

/** One line, and closed for good with the cross; the dot on the settings button stays. */
@Composable
internal fun BatteryHintBar(onClick: () -> Unit, onHide: () -> Unit) {
    Surface(
        onClick = onClick,
        shape = AppShapes.medium,
        color = MaterialTheme.colorScheme.tertiaryContainer.copy(alpha = 0.7f),
        contentColor = MaterialTheme.colorScheme.onTertiaryContainer,
        modifier = Modifier.fillMaxWidth()
    ) {
        Row(
            modifier = Modifier.padding(start = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Icon(Icons.Rounded.Shield, contentDescription = null, modifier = Modifier.size(18.dp))
            Text(
                text = "Telefon może przerywać granie w tle",
                style = MaterialTheme.typography.labelMedium,
                modifier = Modifier.weight(1f)
            )
            Text("Ustaw", style = MaterialTheme.typography.labelLarge)
            IconButton(onClick = onHide) {
                Icon(Icons.Rounded.Close, contentDescription = "Ukryj ostrzeżenie o baterii", modifier = Modifier.size(18.dp))
            }
        }
    }
}

// ==================== LIBRARY ROWS & CARDS ====================

@Composable
private fun EmptyLibraryCard(
    icon: ImageVector,
    title: String,
    description: String,
    buttonLabel: String,
    onClick: () -> Unit
) {
    Surface(shape = AppShapes.large, color = MaterialTheme.colorScheme.surfaceContainer, modifier = Modifier.fillMaxWidth()) {
        Column(
            modifier = Modifier.padding(24.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Icon(imageVector = icon, contentDescription = null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(38.dp))
            Text(text = title, style = MaterialTheme.typography.titleMedium)
            Text(text = description, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Spacer(modifier = Modifier.height(4.dp))
            Button(onClick = onClick, shape = AppShapes.medium) { Text(buttonLabel) }
        }
    }
}

@Composable
private fun EmptyFilterNotice(message: String) {
    Surface(shape = AppShapes.large, color = MaterialTheme.colorScheme.surfaceContainer, modifier = Modifier.fillMaxWidth()) {
        Text(text = message, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(18.dp))
    }
}

/** Shared per-track overflow menu: play next / add to queue / delete. */
@Composable
internal fun TrackActionsMenu(
    expanded: Boolean,
    onDismiss: () -> Unit,
    onPlayNext: (() -> Unit)?,
    onAddToQueue: (() -> Unit)?,
    onDelete: (() -> Unit)?,
    tracksForPlaylist: List<OfflineTrack> = emptyList()
) {
    val playlistPicker = LocalPlaylistPicker.current
    val tagEditor = LocalTagEditor.current
    val mixFromTrack = LocalMixFromTrack.current
    DropdownMenu(expanded = expanded, onDismissRequest = onDismiss) {
        if (playlistPicker != null && tracksForPlaylist.isNotEmpty()) {
            DropdownMenuItem(
                text = { Text("Dodaj do playlisty…") },
                leadingIcon = { Icon(Icons.AutoMirrored.Rounded.PlaylistAdd, contentDescription = null) },
                onClick = { onDismiss(); playlistPicker(tracksForPlaylist) }
            )
        }
        if (onPlayNext != null) {
            DropdownMenuItem(
                text = { Text("Zagraj następne") },
                leadingIcon = { Icon(Icons.AutoMirrored.Rounded.PlaylistPlay, contentDescription = null) },
                onClick = { onDismiss(); onPlayNext() }
            )
        }
        if (onAddToQueue != null) {
            DropdownMenuItem(
                text = { Text("Dodaj do kolejki") },
                leadingIcon = { Icon(Icons.AutoMirrored.Rounded.QueueMusic, contentDescription = null) },
                onClick = { onDismiss(); onAddToQueue() }
            )
        }
        val single = tracksForPlaylist.singleOrNull()
        if (mixFromTrack != null && single != null) {
            DropdownMenuItem(
                text = { Text("Miks z tego utworu") },
                leadingIcon = { Icon(Icons.Rounded.AutoAwesome, contentDescription = null) },
                onClick = { onDismiss(); mixFromTrack(single) }
            )
        }
        if (tagEditor != null && single != null && pl.radiodrive.app.data.TagEditor.isSupported(single.fileName)) {
            DropdownMenuItem(
                text = { Text("Edytuj tagi…") },
                leadingIcon = { Icon(Icons.Rounded.Edit, contentDescription = null) },
                onClick = { onDismiss(); tagEditor(single) }
            )
        }
        if (onDelete != null) {
            DropdownMenuItem(
                text = { Text("Usuń…") },
                leadingIcon = { Icon(Icons.Rounded.DeleteOutline, contentDescription = null) },
                onClick = { onDismiss(); onDelete() }
            )
        }
    }
}

@Composable
private fun HomePodcastsCard(
    podcastCount: Int,
    onClick: () -> Unit
) {
    Surface(
        onClick = onClick,
        shape = AppShapes.large,
        color = MaterialTheme.colorScheme.surfaceContainer,
        modifier = Modifier.fillMaxWidth()
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Surface(
                shape = AppShapes.medium,
                color = MaterialTheme.colorScheme.primaryContainer,
                modifier = Modifier.size(44.dp)
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(
                        imageVector = Icons.Rounded.Podcasts,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onPrimaryContainer,
                        modifier = Modifier.size(24.dp)
                    )
                }
            }
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = if (podcastCount > 0) "Podcasty ($podcastCount)" else "Podcasty",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = if (podcastCount > 0) "Katalog, subskrypcje, RSS i linki YouTube"
                    else "Szukaj w katalogu, wklej RSS lub link YouTube",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            Surface(
                shape = AppShapes.small,
                color = MaterialTheme.colorScheme.primary.copy(alpha = 0.14f)
            ) {
                Text(
                    text = if (podcastCount > 0) "Otwórz" else "Dodaj",
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp)
                )
            }
        }
    }
}

internal fun formatMs(ms: Long): String = TimeFormatters.formatTimestamp(ms)

internal fun formatSeconds(seconds: Int): String = TimeFormatters.formatSeconds(seconds)
