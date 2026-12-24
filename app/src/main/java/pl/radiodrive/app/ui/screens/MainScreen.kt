package pl.radiodrive.app.ui.screens

import android.content.res.Configuration
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.displayCutoutPadding
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Folder
import androidx.compose.material.icons.rounded.Podcasts
import androidx.compose.material.icons.rounded.Radio
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import dev.chrisbanes.haze.HazeState
import dev.chrisbanes.haze.hazeSource
import kotlinx.coroutines.launch
import pl.radiodrive.app.data.AudiobookLibraryOrganizer
import pl.radiodrive.app.data.AudiobookSeries
import pl.radiodrive.app.data.BookSeries
import pl.radiodrive.app.data.FeedEpisode
import pl.radiodrive.app.data.HomeContinue
import pl.radiodrive.app.data.HomeLayout
import pl.radiodrive.app.data.HomeSection
import pl.radiodrive.app.data.OfflineLibraryOrganizer
import pl.radiodrive.app.data.PodcastCommute
import pl.radiodrive.app.data.PodcastFeed
import pl.radiodrive.app.data.PodcastPage
import pl.radiodrive.app.data.RecentPlay
import pl.radiodrive.app.data.RecentPlays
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
import pl.radiodrive.app.ui.BookSplitState
import pl.radiodrive.app.ui.RemoteSearchUiState
import pl.radiodrive.app.ui.components.appGlass
import pl.radiodrive.app.ui.components.step
import pl.radiodrive.app.ui.theme.AppShapes
import pl.radiodrive.app.util.TimeFormatters
import pl.radiodrive.app.util.plural
import pl.radiodrive.app.util.stableKeys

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
    onOpenGlobalSearch: (MainTab) -> Unit = {},
    /** What the search asked to show in "Muzyka" or "Książki". */
    libraryFilter: LibraryFilter? = null,
    onLibraryFilterShown: () -> Unit = {},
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
    bookSeries: List<BookSeries> = emptyList(),
    /** Incremented from outside (shared link, global search) to bring the Podcasts tab forward. */
    podcastTabRequest: Int = 0,
    onOpenStats: (() -> Unit)? = null,
    /** "Ostatnio odtwarzane" on the Start tab. */
    recentPlays: List<RecentPlay> = emptyList(),
    onResumeRecent: (RecentPlay) -> Unit = {},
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
    /** A version to install, until its bar on the Start screen is closed. */
    newVersion: String? = null,
    onOpenUpdates: () -> Unit = {},
    onHideNewVersion: () -> Unit = {},
    /** False once the battery warning was closed on this phone. */
    showBatteryHint: Boolean = true,
    onHideBatteryHint: () -> Unit = {},
    onOpenBatteryHelp: () -> Unit = {},
    /** An audiobook being divided into parts. */
    bookSplit: BookSplitState? = null,
    onCancelBookSplit: () -> Unit = {},
    onPlayMix: () -> Unit = {},
    /** The phone is on its charger: say that there is "Na biurko". */
    showDeskHint: Boolean = false,
    onOpenDesk: () -> Unit = {},
    onHideDeskHint: () -> Unit = {},
    /** The parts of the Start screen. */
    homeLayout: HomeLayout = HomeLayout(),
    onHomeLayoutChange: (HomeLayout) -> Unit = {}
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
    val offlineCategoryState = rememberSaveable { mutableStateOf(state.settings.defaultMusicCategory) }
    var offlineCategory by offlineCategoryState
    val sortOrderState = rememberSaveable { mutableStateOf(OfflineSortOrder.NAME_ASC) }
    var sortOrder by sortOrderState
    val searchQueryState = rememberSaveable { mutableStateOf("") }
    var searchQuery by searchQueryState
    val wholeQueueState = rememberSaveable { mutableStateOf(false) }
    val bookSearchQueryState = rememberSaveable { mutableStateOf("") }
    var bookSearchQuery by bookSearchQueryState
    val bookFilterState = rememberSaveable { mutableStateOf(state.settings.defaultAudiobookFilter) }
    var bookFilter by bookFilterState
    val radioFilterModeState = rememberSaveable { mutableIntStateOf(0) } // 0=Wszystkie, 1=Ulubione, 2=Bez reklam
    var radioFilterMode by radioFilterModeState
    var showHomeEditor by rememberSaveable { mutableStateOf(false) }
    val selectedCommuteMinState = remember { mutableStateOf<Int?>(null) }
    var selectedCommuteMin by selectedCommuteMinState
    val expandedFolderUriState = remember { mutableStateOf<String?>(null) }
    var expandedFolderUri by expandedFolderUriState
    val showAddStationSheetState = remember { mutableStateOf(false) }
    var showAddStationSheet by showAddStationSheetState
    val showRadioHistorySheetState = remember { mutableStateOf(false) }
    var showRadioHistorySheet by showRadioHistorySheetState
    val pendingRemoveFolderState = remember { mutableStateOf<Triple<String, String, Boolean>?>(null) }
    var pendingRemoveFolder by pendingRemoveFolderState
    val pendingRemoveStationState = remember { mutableStateOf<RadioStation?>(null) }
    var pendingRemoveStation by pendingRemoveStationState
    val snackbarHostState = remember { SnackbarHostState() }
    // One scroll state per tab: switching tabs no longer throws the user back to the top.
    val tabListStates = MainTab.entries.associateWith { rememberLazyListState() }
    val queueDrag = rememberQueueDrag(tabListStates.getValue(MainTab.PODCASTS))
    val userPlaylists = LocalPlaylists.current
    val smartPlaylists = LocalSmartPlaylists.current
    val playlistActions = LocalPlaylistActions.current
    val openPlaylistIdState = rememberSaveable { mutableStateOf<String?>(null) }
    var openPlaylistId by openPlaylistIdState
    val showCreatePlaylistState = rememberSaveable { mutableStateOf(false) }
    var showCreatePlaylist by showCreatePlaylistState
    // a day of "Nowe" scrolls on its own, so the list behind it is where it was left
    val dayListState = rememberLazyListState()
    val openDay = podcastTab?.openDay?.takeIf { selectedTab == MainTab.PODCASTS }
    val listState = if (openDay != null) dayListState else tabListStates.getValue(selectedTab)
    val hazeState = remember { HazeState() }
    val scope = rememberCoroutineScope()
    // The glass top bar overlays the list: its real height (status bar, cut-out, font scale) sets the
    // list's top padding, so the first card's buttons never hide under it.
    val density = LocalDensity.current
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
    LaunchedEffect(podcastTab?.browse?.feed?.subscription?.feedUrl, podcastTab?.browse?.directoryIndex, podcastTab?.page, podcastTab?.browse?.listOpen) {
        if (selectedTab == MainTab.PODCASTS) tabListStates.getValue(MainTab.PODCASTS).scrollToItem(0)
    }
    LaunchedEffect(podcastTab?.browse?.inboxDay, podcastTab?.browse?.inboxDayPicked) { dayListState.scrollToItem(0) }
    // Coming to the tab on its "Nowe" page is a visit too: what came since the last one gets its dot.
    LaunchedEffect(selectedTab == MainTab.PODCASTS) {
        if (selectedTab == MainTab.PODCASTS && podcastTab?.page == PodcastPage.NEW) podcastTab.actions.openPage(PodcastPage.NEW)
        else if (selectedTab != MainTab.PODCASTS && podcastTab?.browse?.selected?.isNotEmpty() == true) podcastTab.actions.selection.clear()
    }
    val selecting = podcastTab?.takeIf { selectedTab == MainTab.PODCASTS && it.browse.selected.isNotEmpty() }
    androidx.activity.compose.BackHandler(
        enabled = selectedTab == MainTab.PODCASTS && podcastTab != null && (selecting != null || podcastTab.hasSubPage || podcastTab.browse.inboxFilter != null)
    ) {
        val pt = podcastTab ?: return@BackHandler
        when {
            selecting != null -> pt.actions.selection.clear()
            pt.browse.feed != null || pt.browse.loadingFeed -> pt.actions.closeFeed()
            pt.browse.directoryIndex >= 0 -> pt.actions.closeDirectory()
            pt.openList != null -> pt.actions.lists.close()
            pt.browse.inboxDay != null -> pt.actions.day.close()
            else -> pt.actions.setInboxFilter(null)
        }
    }
    LaunchedEffect(state.settings.defaultMusicCategory) {
        offlineCategory = state.settings.defaultMusicCategory
    }
    LaunchedEffect(state.settings.defaultAudiobookFilter) {
        bookFilter = state.settings.defaultAudiobookFilter
    }
    // "Pokaż wszystkie" in the search: the tab opens on the matches only
    LaunchedEffect(libraryFilter) {
        val wanted = libraryFilter ?: return@LaunchedEffect
        if (wanted.tab == MainTab.AUDIOBOOKS) {
            bookSearchQuery = wanted.query
            bookFilter = AudiobookFilter.ALL
        } else {
            searchQuery = wanted.query
            offlineCategory = OfflineCategory.TRACKS
        }
        userManuallySwitchedTab = true
        selectedTab = wanted.tab
        tabListStates.getValue(wanted.tab).scrollToItem(0)
        onLibraryFilterShown()
    }
    val haptics = LocalHapticFeedback.current
    val openTab: (MainTab) -> Unit = { tab ->
        userManuallySwitchedTab = true
        selectedTab = tab
    }
    val selectTab: (MainTab) -> Unit = { tab ->
        if (tab != selectedTab) haptics.step()
        userManuallySwitchedTab = true
        if (tab == MainTab.PODCASTS && tab == selectedTab && podcastTab?.hasSubPage == true) {
            // Re-tapping Podcasts inside a podcast or the directory goes back to the overview.
            podcastTab.actions.closeFeed()
            podcastTab.actions.closeDirectory()
            podcastTab.actions.lists.close()
            podcastTab.actions.day.close()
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
            val result = snackbarHostState.showSnackbar(label, actionLabel = "Cofnij", duration = SnackbarDuration.Short)
            if (result == SnackbarResult.ActionPerformed) onUndo()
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
    // Start and the trip are about the whole library, not what is being looked for in "Muzyka"
    val libraryAlbums = remember(albumGroups, allOfflineTracks, searchQuery.isBlank()) {
        if (searchQuery.isBlank()) albumGroups else OfflineLibraryOrganizer.groupByAlbums(allOfflineTracks, sortOrder)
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
    val commutePlan = remember(selectedCommuteMin, state.audiobooks, libraryAlbums) {
        selectedCommuteMin?.let { mins ->
            SmartLibraryEngine.matchForDriveMinutes(mins, state.audiobooks, libraryAlbums)
        }
    }
    // Podcasts for the trip: "Do posłuchania" first, then started ones, then new ones.
    val podcastCommutePlan = remember(selectedCommuteMin, podcastTab?.inbox, podcastTab?.progress, podcastTab?.extras) {
        val pt = podcastTab
        val mins = selectedCommuteMin
        if (pt == null || mins == null) null else {
            val queued = pt.extras.podcastQueue.map { q -> FeedEpisode(PodcastFeed(q.subscription, listOf(q.episode)), 0) }
            PodcastCommute.plan(
                mins,
                queued + pt.inProgress + pt.inbox,
                pt.progress,
                { url -> pt.extras.prefsFor(url).speed },
                System.currentTimeMillis()
            )
        }
    }
    val featured = remember(state.audiobooks, state.currentAudiobook, bookSeries) {
        AudiobookSeries.featured(state.audiobooks, state.currentAudiobook, bookSeries)
    }
    val featuredAudiobook = featured?.first
    val featuredBookNote = featured?.second?.let { v -> listOf("Następny tom cyklu", v.label).filter { it.isNotBlank() }.joinToString(" · ") }.orEmpty()
    // "Kontynuuj": everything started, once; what the player card and the next episode show is left out
    val nextEpisode = podcastTab
        ?.takeIf { selectedTab == MainTab.HOME && HomeSection.LISTEN_NEXT !in homeLayout.hidden }
        ?.let { listenNextOffer(it, state).firstOrNull()?.audioUrl }
    val inPlayer = RecentPlays.idOf(state)
    val continueWith = remember(recentPlays, inPlayer, nextEpisode, state.audiobooks, featured) {
        HomeContinue.entries(
            recents = recentPlays,
            shownElsewhere = setOfNotNull(inPlayer, nextEpisode?.let { "podcast:$it" }),
            finishedBooks = state.audiobooks.filter { it.isCompleted }.map { it.id }.toSet(),
            book = featuredAudiobook?.let { RecentPlays.of(it) },
            bookNote = featuredBookNote
        )
    }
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
                .map { it.copy(books = AudiobookSeries.together(it.books, bookSeries)) }
            AudiobookSortOrder.SERIES -> AudiobookLibraryOrganizer.groupBySeries(filteredAudiobooks, bookSeries)
            else -> emptyList()
        }
    }

    val favoriteTracksKeys = remember(favoriteTracks) { favoriteTracks.stableKeys("fav_") { it.uriString } }
    val singleTracksKeys = remember(singleTracks) { singleTracks.stableKeys("single_") { it.uriString } }
    val sortedAllTracksKeys = remember(sortedAllTracks) { sortedAllTracks.stableKeys("track_") { it.uriString } }

    val isLandscape = LocalConfiguration.current.orientation == Configuration.ORIENTATION_LANDSCAPE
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
        MainTab.MUSIC -> "${plural(allOfflineTracks.size, "utwór", "utwory", "utworów")} · ${plural(libraryAlbums.size, "płyta", "płyty", "płyt")}"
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
                    PlaybackSource.RADIO -> when {
                        state.adGuard.isSkippingAd -> onCancelAdSkip()
                        state.offersAdSkip -> onTriggerManualAdSkip()
                        else -> onSkipNext()
                    }
                    PlaybackSource.AUDIOBOOK -> onSeekDelta(30_000L)
                    PlaybackSource.OFFLINE -> onSkipNext()
                }
            }
        )
    }

    val homeSections: LazyListScope.(Boolean) -> Unit = { compact ->
        homeSectionItems(
            layout = homeLayout,
            compact = compact,
            state = state,
            continueWith = continueWith,
            onResumeRecent = onResumeRecent,
            onRemoveRecent = onRemoveRecent,
            onClearRecent = onClearRecent,
            onOpenAudiobookDetail = onOpenAudiobookDetail,
            onPlayAudiobookQuick = onPlayAudiobookQuick,
            podcastTab = podcastTab,
            podcastCount = podcastCount,
            onPlayMix = onPlayMix,
            selectedCommuteMin = selectedCommuteMin,
            onSelectCommuteMin = { selectedCommuteMin = it },
            commutePlan = commutePlan,
            podcastCommutePlan = podcastCommutePlan,
            orderedStations = orderedStations,
            onPlayStation = onPlayStation,
            albumGroups = libraryAlbums,
            onOpenAlbumDetail = onOpenAlbumDetail,
            onPlayQueue = onPlayQueue,
            onAddFolderClick = onAddFolderClick,
            onAddAudiobookFolderClick = onAddAudiobookFolderClick,
            onOpenRadioHistory = { showRadioHistorySheet = true },
            onOpenTab = openTab,
            onEditSections = { showHomeEditor = true },
            onOpenStats = onOpenStats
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
                    HomeLandscape(
                        state = state,
                        onExpandUnifiedPlayer = onExpandUnifiedPlayer,
                        onOpenEqualizer = onOpenEqualizer,
                        onOpenLyrics = onOpenLyrics,
                        onOpenCurrentAlbum = onOpenCurrentAlbum,
                        onQuickBookmark = onQuickBookmark,
                        onOpenCurrentPodcast = onOpenCurrentPodcast,
                        onPlayRadioLibraryMatch = onPlayRadioLibraryMatch,
                        onTogglePlayPause = onTogglePlayPause,
                        onSkipNext = onSkipNext,
                        onSkipPrevious = onSkipPrevious,
                        onSeekTo = onSeekTo,
                        onSeekDelta = onSeekDelta,
                        onTriggerManualAdSkip = onTriggerManualAdSkip,
                        onCancelAdSkip = onCancelAdSkip,
                        alarmRinging = alarmRinging,
                        onSnoozeAlarm = onSnoozeAlarm,
                        onStopAlarm = onStopAlarm,
                        newVersion = newVersion,
                        onOpenUpdates = onOpenUpdates,
                        onHideNewVersion = onHideNewVersion,
                        showBatteryHint = showBatteryHint,
                        onHideBatteryHint = onHideBatteryHint,
                        onOpenBatteryHelp = onOpenBatteryHelp,
                        showDeskHint = showDeskHint,
                        onOpenDesk = onOpenDesk,
                        onHideDeskHint = onHideDeskHint,
                        radioLibraryMatch = radioLibraryMatch,
                        hazeState = hazeState,
                        listState = listState,
                        showRadioHistorySheetState = showRadioHistorySheetState,
                        sections = { homeSections(true) }
                    )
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
                                        IconButton(onClick = { onOpenGlobalSearch(selectedTab) }) {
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
                MainTab.HOME -> {
                    homeTabItems(
                        state = state,
                        onExpandUnifiedPlayer = onExpandUnifiedPlayer,
                        onOpenEqualizer = onOpenEqualizer,
                        onOpenLyrics = onOpenLyrics,
                        onOpenCurrentAlbum = onOpenCurrentAlbum,
                        onQuickBookmark = onQuickBookmark,
                        onOpenCurrentPodcast = onOpenCurrentPodcast,
                        onPlayRadioLibraryMatch = onPlayRadioLibraryMatch,
                        onTogglePlayPause = onTogglePlayPause,
                        onSkipNext = onSkipNext,
                        onSkipPrevious = onSkipPrevious,
                        onSeekTo = onSeekTo,
                        onSeekDelta = onSeekDelta,
                        onTriggerManualAdSkip = onTriggerManualAdSkip,
                        onCancelAdSkip = onCancelAdSkip,
                        newVersion = newVersion,
                        onOpenUpdates = onOpenUpdates,
                        onHideNewVersion = onHideNewVersion,
                        showBatteryHint = showBatteryHint,
                        onHideBatteryHint = onHideBatteryHint,
                        onOpenBatteryHelp = onOpenBatteryHelp,
                        showDeskHint = showDeskHint,
                        onOpenDesk = onOpenDesk,
                        onHideDeskHint = onHideDeskHint,
                        radioLibraryMatch = radioLibraryMatch,
                        showRadioHistorySheetState = showRadioHistorySheetState,
                        sections = { homeSections(false) }
                    )
                }

                MainTab.RADIO -> {
                    radioTabItems(
                        state = state,
                        onToggleFavoriteStation = onToggleFavoriteStation,
                        onPlayStation = onPlayStation,
                        orderedStations = orderedStations,
                        displayedStations = displayedStations,
                        isLandscape = isLandscape,
                        radioFilterModeState = radioFilterModeState,
                        showAddStationSheetState = showAddStationSheetState,
                        showRadioHistorySheetState = showRadioHistorySheetState,
                        pendingRemoveStationState = pendingRemoveStationState
                    )
                }

                MainTab.MUSIC -> {
                    musicTabItems(
                        state = state,
                        onOpenAlbumDetail = onOpenAlbumDetail,
                        onToggleFavoriteTrack = onToggleFavoriteTrack,
                        onPlayFolder = onPlayFolder,
                        onPlayQueue = onPlayQueue,
                        onRequestDeleteTrack = onRequestDeleteTrack,
                        onRequestDeleteGroup = onRequestDeleteGroup,
                        onPlayTracksNext = onPlayTracksNext,
                        onAddTracksToQueue = onAddTracksToQueue,
                        onAddFolderClick = onAddFolderClick,
                        onRefreshMusicLibrary = onRefreshMusicLibrary,
                        onToggleShuffle = onToggleShuffle,
                        onPlayMix = onPlayMix,
                        allOfflineTracks = allOfflineTracks,
                        sortedFolders = sortedFolders,
                        artistGroups = artistGroups,
                        albumGroups = albumGroups,
                        favoriteTracks = favoriteTracks,
                        singleTracks = singleTracks,
                        sortedAllTracks = sortedAllTracks,
                        favoriteTracksKeys = favoriteTracksKeys,
                        singleTracksKeys = singleTracksKeys,
                        sortedAllTracksKeys = sortedAllTracksKeys,
                        gridCols = gridCols,
                        compactTiles = compactTiles,
                        userPlaylists = userPlaylists,
                        smartPlaylists = smartPlaylists,
                        playlistActions = playlistActions,
                        offlineCategoryState = offlineCategoryState,
                        sortOrderState = sortOrderState,
                        searchQueryState = searchQueryState,
                        expandedFolderUriState = expandedFolderUriState,
                        pendingRemoveFolderState = pendingRemoveFolderState,
                        openPlaylistIdState = openPlaylistIdState,
                        showCreatePlaylistState = showCreatePlaylistState
                    )
                }

                MainTab.PODCASTS -> {
                    if (podcastTab != null) podcastsTabItems(podcastTab, state.settings.gridColumns, wholeQueueState, queueDrag)
                }

                MainTab.AUDIOBOOKS -> {
                    audiobooksTabItems(
                        state = state,
                        onOpenAudiobookDetail = onOpenAudiobookDetail,
                        onPlayAudiobookQuick = onPlayAudiobookQuick,
                        onOpenAudiobookOptions = onOpenAudiobookOptions,
                        onAddAudiobookFolderClick = onAddAudiobookFolderClick,
                        onRefreshAudiobooksLibrary = onRefreshAudiobooksLibrary,
                        bookSortOrder = bookSortOrder,
                        onBookSortOrderChange = onBookSortOrderChange,
                        bookSplit = bookSplit,
                        onCancelBookSplit = onCancelBookSplit,
                        featuredAudiobook = featuredAudiobook,
                        featuredBookNote = featuredBookNote,
                        volumeLabels = volumeLabels,
                        filteredAudiobooks = filteredAudiobooks,
                        bookSections = bookSections,
                        gridCols = gridCols,
                        compactTiles = compactTiles,
                        bookSearchQueryState = bookSearchQueryState,
                        bookFilterState = bookFilterState
                    )
                }
            }
            }
            }

            if (isLandscape) {
                // In Landscape: compact floating Mini-Player docked neatly at bottom-center of content area
                // (never overlapping the Right Side Nav Rail, and hidden on HOME where Hero Card is always visible!)
                AnimatedVisibility(
                    visible = (showFloatingMiniPlayer && selectedTab != MainTab.HOME) || selecting != null,
                    enter = slideInVertically { it / 2 } + fadeIn(),
                    exit = slideOutVertically { it / 2 } + fadeOut(),
                    modifier = Modifier
                        .align(Alignment.BottomCenter)
                        .navigationBarsPadding()
                        .widthIn(max = 560.dp)
                ) {
                    Box(Modifier.padding(horizontal = 10.dp, vertical = 6.dp).appGlass(hazeState, AppShapes.large)) {
                        if (selecting != null) EpisodeSelectionBar(selecting.browse.selected.size, selecting.actions.selection) else miniPlayer()
                    }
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
                    onOpenSearch = { onOpenGlobalSearch(selectedTab) },
                    modifier = Modifier
                        .align(Alignment.TopCenter)
                        .onSizeChanged { topBarHeightPx = it.height }
                )

                if (selecting != null) Box(
                    Modifier.align(Alignment.BottomCenter).navigationBarsPadding().padding(horizontal = 10.dp, vertical = 6.dp).appGlass(hazeState, AppShapes.large)
                ) { EpisodeSelectionBar(selecting.browse.selected.size, selecting.actions.selection) }
                else FloatingBottomBar(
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

    if (showHomeEditor) {
        HomeSectionsSheet(homeLayout, onHomeLayoutChange, onDismiss = { showHomeEditor = false })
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
            text = { Text("Folder „$label” zostanie odpięty z aplikacji. Pliki w telefonie zostaną nietknięte.") },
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

internal fun formatMs(ms: Long): String = TimeFormatters.formatTimestamp(ms)

internal fun formatSeconds(seconds: Int): String = TimeFormatters.formatSeconds(seconds)
