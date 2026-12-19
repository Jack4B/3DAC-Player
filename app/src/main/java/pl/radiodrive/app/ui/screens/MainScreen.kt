package pl.radiodrive.app.ui.screens

import androidx.compose.foundation.horizontalScroll
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material.icons.automirrored.rounded.PlaylistAdd
import pl.radiodrive.app.ui.components.LocalPlaybackPositionMs
import android.content.ClipData
import android.content.ClipboardManager
import android.content.res.Configuration
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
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
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.MenuBook
import androidx.compose.material.icons.automirrored.rounded.PlaylistPlay
import androidx.compose.material.icons.automirrored.rounded.QueueMusic
import androidx.compose.material.icons.automirrored.rounded.Sort
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Album
import androidx.compose.material.icons.rounded.BookmarkAdd
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.DirectionsCar
import androidx.compose.material.icons.rounded.ExpandLess
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material.icons.rounded.FastForward
import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.material.icons.rounded.FavoriteBorder
import androidx.compose.material.icons.rounded.Folder
import androidx.compose.material.icons.rounded.Forward30
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.Home
import androidx.compose.material.icons.rounded.LibraryMusic
import androidx.compose.material.icons.rounded.Lyrics
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Radio
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.Shield
import androidx.compose.material.icons.rounded.Shuffle
import androidx.compose.material.icons.rounded.SkipNext
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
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
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import dev.chrisbanes.haze.HazeState
import dev.chrisbanes.haze.hazeEffect
import dev.chrisbanes.haze.hazeSource
import dev.chrisbanes.haze.materials.ExperimentalHazeMaterialsApi
import dev.chrisbanes.haze.materials.HazeMaterials
import kotlinx.coroutines.launch
import androidx.compose.foundation.text.BasicTextField
import pl.radiodrive.app.data.AudiobookLibraryOrganizer
import pl.radiodrive.app.data.CommutePlanResult
import pl.radiodrive.app.data.OfflineLibraryOrganizer
import pl.radiodrive.app.data.RadioLibraryMatch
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
import pl.radiodrive.app.model.SavedRadioTrack
import pl.radiodrive.app.model.StartupTabChoice
import pl.radiodrive.app.ui.RemoteSearchUiState
import pl.radiodrive.app.ui.components.AnimatedAudioBars
import pl.radiodrive.app.ui.components.CoverArtworkBox
import pl.radiodrive.app.ui.components.MediaCoverTileCard
import pl.radiodrive.app.ui.components.MiniPlayerSwipeAction
import pl.radiodrive.app.ui.components.PlayerGestureMath
import pl.radiodrive.app.ui.components.UniversalHeroPlayerCard
import pl.radiodrive.app.util.TimeFormatters
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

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
    onClearRadioHistory: () -> Unit,
    onOpenPodcasts: () -> Unit = {},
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
    onEnterCarMode: () -> Unit
) {
    val tabOrder = state.settings.tabOrder.ifEmpty { MainTab.defaultOrder }
    val resolvedStartupTab = remember(state.settings.startupTab, tabOrder) {
        when (state.settings.startupTab) {
            StartupTabChoice.FIRST_IN_ORDER -> tabOrder.firstOrNull() ?: MainTab.HOME
            StartupTabChoice.HOME -> MainTab.HOME
            StartupTabChoice.RADIO -> MainTab.RADIO
            StartupTabChoice.MUSIC -> MainTab.MUSIC
            StartupTabChoice.AUDIOBOOKS -> MainTab.AUDIOBOOKS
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
    var bookSortOrder by rememberSaveable { mutableStateOf(AudiobookSortOrder.RECENT) }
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
    val playlistActions = LocalPlaylistActions.current
    var openPlaylistId by rememberSaveable { mutableStateOf<String?>(null) }
    var showCreatePlaylist by rememberSaveable { mutableStateOf(false) }
    val listState = tabListStates.getValue(selectedTab)
    val hazeState = remember { HazeState() }
    val scope = rememberCoroutineScope()

    LaunchedEffect(resolvedStartupTab) {
        if (!userManuallySwitchedTab) {
            selectedTab = resolvedStartupTab
        }
    }
    LaunchedEffect(state.settings.defaultMusicCategory) {
        offlineCategory = state.settings.defaultMusicCategory
    }
    LaunchedEffect(state.settings.defaultAudiobookFilter) {
        bookFilter = state.settings.defaultAudiobookFilter
    }
    val selectTab: (MainTab) -> Unit = { tab ->
        userManuallySwitchedTab = true
        if (tab == selectedTab) {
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
    val featuredAudiobook = remember(state.audiobooks, state.currentAudiobook) {
        state.currentAudiobook
            ?: state.audiobooks.filter { it.isStarted }.maxByOrNull { it.lastPlayedAtMs }
            ?: state.audiobooks.firstOrNull { !it.isCompleted }
    }
    val filteredAudiobooks = remember(state.audiobooks, bookSearchQuery, bookFilter, bookSortOrder) {
        AudiobookLibraryOrganizer.filterAndSort(
            books = state.audiobooks,
            query = bookSearchQuery,
            filter = bookFilter,
            sortOrder = bookSortOrder
        )
    }
    val groupedByAuthor = remember(filteredAudiobooks, bookSortOrder) {
        if (bookSortOrder == AudiobookSortOrder.AUTHOR_ASC) {
            AudiobookLibraryOrganizer.groupByAuthor(filteredAudiobooks)
        } else emptyList()
    }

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
        MainTab.RADIO -> "${state.stations.size} stacji · Ad-Guard"
        MainTab.MUSIC -> "${allOfflineTracks.size} utworów · ${albumGroups.size} płyt"
        MainTab.AUDIOBOOKS -> "${state.audiobooks.size} audiobooków"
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
                isLandscape && showFloatingMiniPlayer -> 72.dp
                isLandscape -> 0.dp
                showFloatingMiniPlayer -> 140.dp
                else -> 76.dp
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
                            if (!state.errorMessage.isNullOrBlank()) {
                                Surface(
                                    shape = RoundedCornerShape(14.dp),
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
                            UniversalHeroPlayerCard(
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
                                onQuickBookmark = onQuickBookmark
                            )
                            if (radioLibraryMatch != null) {
                                RadioToHiFiBridgeBanner(
                                    match = radioLibraryMatch,
                                    onPlayHiFi = { onPlayRadioLibraryMatch(radioLibraryMatch.track) }
                                )
                            }
                            if (!state.isBatteryUnrestricted) {
                                BatteryGuardCompactBanner(onClick = onOpenSettings)
                            }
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
                                            onPlayClick = { onPlayAudiobookQuick(featuredAudiobook) }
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
                                                        onPlayClick = { onPlayQueue(group.title, group.tracks, 0) }
                                                    )
                                                }
                                            }
                                        }
                                    }
                                }
                            }

                            if (state.audiobooks.isNotEmpty() || albumGroups.isNotEmpty()) {
                                item(key = "ls_home_smart_commute") {
                                    SmartCommuteCard(
                                        selectedMinutes = selectedCommuteMin,
                                        plan = commutePlan,
                                        onSelectMinutes = { mins ->
                                            selectedCommuteMin = if (selectedCommuteMin == mins) null else mins
                                        },
                                        onPlayBook = onPlayAudiobookQuick,
                                        onPlayAlbum = { group -> onPlayQueue(group.title, group.tracks, 0) }
                                    )
                                }
                            }

                            item(key = "ls_home_podcasts") {
                                HomeSectionHeader(
                                    title = if (podcastCount > 0) "Podcasty ($podcastCount)" else "Podcasty",
                                    actionLabel = if (podcastCount > 0) "Otwórz" else "Dodaj podcast",
                                    onAction = onOpenPodcasts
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
                                            shape = RoundedCornerShape(18.dp),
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
                            top = if (isLandscape) 8.dp else 98.dp,
                            bottom = when {
                                isLandscape && showFloatingMiniPlayer -> 82.dp
                                isLandscape -> 16.dp
                                showFloatingMiniPlayer -> 156.dp
                                else -> 94.dp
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
                                    Text(
                                        text = topSubtitle,
                                        style = MaterialTheme.typography.labelMedium,
                                        color = MaterialTheme.colorScheme.primary
                                    )
                                }
                            }
                        }
            if (!state.errorMessage.isNullOrBlank()) {
                item(key = "error_banner") {
                    Surface(
                        shape = RoundedCornerShape(16.dp),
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
                        UniversalHeroPlayerCard(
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
                            onQuickBookmark = onQuickBookmark
                        )
                    }

                    if (!state.isBatteryUnrestricted) {
                        item(key = "battery_banner") {
                            BatteryGuardCompactBanner(onClick = onOpenSettings)
                        }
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
                                    onPlayClick = { onPlayAudiobookQuick(featuredAudiobook) }
                                )
                            }
                        }
                    }

                    // 1B. Smart Commute "Dojazd" Matcher (pick drive time -> matching chapters & full albums)
                    if (state.audiobooks.isNotEmpty() || albumGroups.isNotEmpty()) {
                        item(key = "home_smart_commute") {
                            SmartCommuteCard(
                                selectedMinutes = selectedCommuteMin,
                                plan = commutePlan,
                                onSelectMinutes = { mins ->
                                    selectedCommuteMin = if (selectedCommuteMin == mins) null else mins
                                },
                                onPlayBook = onPlayAudiobookQuick,
                                onPlayAlbum = { group -> onPlayQueue(group.title, group.tracks, 0) }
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
                                shape = RoundedCornerShape(22.dp),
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
                                            shape = RoundedCornerShape(14.dp),
                                            modifier = Modifier.weight(1f)
                                        ) {
                                            Icon(Icons.Rounded.LibraryMusic, contentDescription = null, modifier = Modifier.size(16.dp))
                                            Spacer(modifier = Modifier.width(6.dp))
                                            Text("Muzyka", maxLines = 1)
                                        }
                                        FilledTonalButton(
                                            onClick = onAddAudiobookFolderClick,
                                            shape = RoundedCornerShape(14.dp),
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
                                    shape = RoundedCornerShape(20.dp),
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
                                    shape = RoundedCornerShape(14.dp),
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
                                    shape = RoundedCornerShape(14.dp),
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
                                onDelete = { pendingRemoveStation = station }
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
                                    IconButton(onClick = onRefreshMusicLibrary, modifier = Modifier.size(38.dp)) {
                                        Icon(Icons.Rounded.Refresh, contentDescription = "Odśwież przyrostowo", modifier = Modifier.size(20.dp))
                                    }
                                    IconButton(onClick = onToggleShuffle, modifier = Modifier.size(38.dp)) {
                                        Icon(
                                            imageVector = Icons.Rounded.Shuffle,
                                            contentDescription = "Losowo",
                                            tint = if (state.settings.shuffleOffline) MaterialTheme.colorScheme.primary
                                            else MaterialTheme.colorScheme.onSurfaceVariant,
                                            modifier = Modifier.size(20.dp)
                                        )
                                    }
                                    Box {
                                        IconButton(onClick = { showSortMenu = true }, modifier = Modifier.size(38.dp)) {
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
                                        shape = RoundedCornerShape(14.dp)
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
                                            OfflineCategory.PLAYLISTS -> userPlaylists.size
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
                        when (offlineCategory) {
                            OfflineCategory.PLAYLISTS -> {
                                item(key = "playlists_toolbar") {
                                    PlaylistsToolbar(
                                        onCreate = { showCreatePlaylist = true },
                                        onImport = { playlistActions?.importM3u?.invoke() }
                                    )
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
                                                    group.isCollection -> "${group.subGroups.size} płyt"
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
                                            shape = RoundedCornerShape(16.dp),
                                            modifier = Modifier.fillMaxWidth()
                                        ) {
                                            Icon(Icons.Rounded.PlayArrow, contentDescription = null)
                                            Spacer(modifier = Modifier.width(6.dp))
                                            Text("Odtwórz ulubione (${favoriteTracks.size})")
                                        }
                                    }
                                    itemsIndexed(favoriteTracks, key = { idx, t -> "fav_${idx}_${t.uriString}" }) { idx, track ->
                                        TrackListItemCard(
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
                                            shape = RoundedCornerShape(16.dp),
                                            modifier = Modifier.fillMaxWidth()
                                        ) {
                                            Icon(Icons.Rounded.PlayArrow, contentDescription = null)
                                            Spacer(modifier = Modifier.width(6.dp))
                                            Text("Odtwórz wszystkie single (${singleTracks.size})")
                                        }
                                    }
                                    itemsIndexed(singleTracks, key = { idx, t -> "single_${idx}_${t.uriString}" }) { idx, track ->
                                        TrackListItemCard(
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
                                            shape = RoundedCornerShape(16.dp),
                                            modifier = Modifier.fillMaxWidth()
                                        ) {
                                            Icon(Icons.Rounded.PlayArrow, contentDescription = null)
                                            Spacer(modifier = Modifier.width(6.dp))
                                            Text("Odtwórz wszystko (${sortedAllTracks.size})")
                                        }
                                    }
                                    itemsIndexed(sortedAllTracks, key = { idx, t -> "track_${idx}_${t.uriString}" }) { idx, track ->
                                        TrackListItemCard(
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

                // ==================== TAB: AUDIOBOOKI (AUDIOTEKA / VOICE) ====================
                MainTab.AUDIOBOOKS -> {
                    if (featuredAudiobook != null && bookSearchQuery.isBlank() && bookFilter == AudiobookFilter.ALL) {
                        item(key = "book_featured_resume") {
                            FeaturedAudiobookResumeCard(
                                book = featuredAudiobook,
                                isCurrentlyPlaying = state.activeSource == PlaybackSource.AUDIOBOOK &&
                                    state.currentAudiobook?.id == featuredAudiobook.id && state.isPlaying,
                                onCardClick = { onOpenAudiobookDetail(featuredAudiobook) },
                                onPlayClick = { onPlayAudiobookQuick(featuredAudiobook) }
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
                                                        bookSortOrder = option
                                                        showBookSortMenu = false
                                                    }
                                                )
                                            }
                                        }
                                    }
                                    FilledTonalButton(
                                        onClick = onAddAudiobookFolderClick,
                                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                                        shape = RoundedCornerShape(14.dp)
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
                    } else if (bookSortOrder == AudiobookSortOrder.AUTHOR_ASC && groupedByAuthor.isNotEmpty()) {
                        groupedByAuthor.forEach { section ->
                            item(key = "author_hdr_${section.author}") {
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
                            itemsIndexed(sectionRows, key = { idx, _ -> "auth_${section.author}_${gridCols}_$idx" }) { _, rowItems ->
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
                                            subtitle = if (book.isCompleted) "Przeczytana"
                                            else "-${TimeFormatters.formatCompactRemaining(book.remainingMs, book.playbackSpeed)}",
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
                    FloatingGlassMiniPlayer(
                        state = state,
                        hazeState = hazeState,
                        onExpand = onExpandUnifiedPlayer,
                        onTogglePlayPause = onTogglePlayPause,
                        onSwipeNext = {
                            if (state.activeSource == PlaybackSource.AUDIOBOOK) onSeekDelta(30_000L)
                            else onSkipNext()
                        },
                        onSwipePrevious = {
                            if (state.activeSource == PlaybackSource.AUDIOBOOK) onSeekDelta(-15_000L)
                            else onSkipPrevious()
                        },
                        onSecondaryAction = {
                            when (state.activeSource) {
                                PlaybackSource.RADIO -> {
                                    if (state.adGuard.isSkippingAd) onCancelAdSkip() else onTriggerManualAdSkip()
                                }
                                PlaybackSource.AUDIOBOOK -> onSeekDelta(30_000L)
                                PlaybackSource.OFFLINE -> onSkipNext()
                            }
                        }
                    )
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
                    modifier = Modifier.align(Alignment.TopCenter)
                )

                // Live GPU Haze-blurred Bottom Stack (Floating Glass Mini-Player + Bottom Nav — Portrait)
                Column(
                    modifier = Modifier
                        .align(Alignment.BottomCenter)
                        .fillMaxWidth()
                ) {
                    AnimatedVisibility(
                        visible = showFloatingMiniPlayer,
                        enter = slideInVertically { it / 2 } + fadeIn(),
                        exit = slideOutVertically { it / 2 } + fadeOut()
                    ) {
                        FloatingGlassMiniPlayer(
                            state = state,
                            hazeState = hazeState,
                            onExpand = onExpandUnifiedPlayer,
                            onTogglePlayPause = onTogglePlayPause,
                            onSwipeNext = {
                                if (state.activeSource == PlaybackSource.AUDIOBOOK) onSeekDelta(30_000L)
                                else onSkipNext()
                            },
                            onSwipePrevious = {
                                if (state.activeSource == PlaybackSource.AUDIOBOOK) onSeekDelta(-15_000L)
                                else onSkipPrevious()
                            },
                            onSecondaryAction = {
                                when (state.activeSource) {
                                    PlaybackSource.RADIO -> {
                                        if (state.adGuard.isSkippingAd) onCancelAdSkip() else onTriggerManualAdSkip()
                                    }
                                    PlaybackSource.AUDIOBOOK -> onSeekDelta(30_000L)
                                    PlaybackSource.OFFLINE -> onSkipNext()
                                }
                            }
                        )
                    }

                    RadioDriveBottomNavBar(
                        tabOrder = tabOrder,
                        selectedTab = selectedTab,
                        hazeState = hazeState,
                        onSelectTab = selectTab
                    )
                }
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
                    hazeState = hazeState,
                    onSelectTab = selectTab,
                    onEnterCarMode = onEnterCarMode,
                    onOpenSettings = onOpenSettings
                )
            }
        } else {
            mainContentBody(Modifier.fillMaxSize().padding(scaffoldPadding))
        }
    }

    val openPlaylist = userPlaylists.firstOrNull { it.id == openPlaylistId }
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

// ==================== CLEAN MODERN TOP BAR & 4-TAB BOTTOM NAV ====================

@OptIn(ExperimentalHazeMaterialsApi::class)
@Composable
private fun CleanAppTopBar(
    title: String,
    subtitle: String,
    isBatteryUnrestricted: Boolean,
    hazeState: HazeState,
    onEnterCarMode: () -> Unit,
    onOpenSettings: () -> Unit,
    modifier: Modifier = Modifier
) {
    val isDark = MaterialTheme.colorScheme.background.luminance() < 0.5f
    Row(
        modifier = modifier
            .fillMaxWidth()
            .hazeEffect(state = hazeState, style = HazeMaterials.ultraThin())
            .background(MaterialTheme.colorScheme.background.copy(alpha = if (isDark) 0.52f else 0.72f))
            .statusBarsPadding()
            .padding(horizontal = 16.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = subtitle,
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.primary
            )
            Text(
                text = title,
                style = MaterialTheme.typography.headlineMedium,
                fontWeight = FontWeight.Bold
            )
        }

        Row(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Surface(
                onClick = onEnterCarMode,
                shape = RoundedCornerShape(14.dp),
                color = if (isDark) Color.White.copy(alpha = 0.08f) else MaterialTheme.colorScheme.surfaceContainerHigh,
                border = BorderStroke(1.dp, Color.White.copy(alpha = if (isDark) 0.14f else 0.5f))
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(5.dp)
                ) {
                    Icon(Icons.Rounded.DirectionsCar, contentDescription = "Tryb Auta", modifier = Modifier.size(18.dp))
                    Text("Auto", style = MaterialTheme.typography.labelMedium)
                }
            }

            Box {
                Surface(
                    onClick = onOpenSettings,
                    shape = CircleShape,
                    color = if (isBatteryUnrestricted) {
                        if (isDark) Color.White.copy(alpha = 0.08f) else MaterialTheme.colorScheme.surfaceContainerHigh
                    } else MaterialTheme.colorScheme.tertiaryContainer,
                    border = BorderStroke(1.dp, Color.White.copy(alpha = if (isDark) 0.14f else 0.5f)),
                    modifier = Modifier.size(40.dp)
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            imageVector = Icons.Rounded.Settings,
                            contentDescription = "Ustawienia",
                            tint = if (isBatteryUnrestricted) MaterialTheme.colorScheme.onSurface
                            else MaterialTheme.colorScheme.onTertiaryContainer,
                            modifier = Modifier.size(20.dp)
                        )
                    }
                }
                if (!isBatteryUnrestricted) {
                    Box(
                        modifier = Modifier
                            .align(Alignment.TopEnd)
                            .size(9.dp)
                            .clip(CircleShape)
                            .background(MaterialTheme.colorScheme.tertiary)
                    )
                }
            }
        }
    }
}

/**
 * Right-edge Glass Navigation Rail for Landscape mode (thumb-friendly on wide 20:9 displays like Realme GT 7T).
 * Replaces both the bulky Top Bar and Bottom Nav Bar in landscape so content gets 2x more vertical height!
 */
@OptIn(ExperimentalHazeMaterialsApi::class)
@Composable
private fun RightSideNavRail(
    tabOrder: List<MainTab>,
    selectedTab: MainTab,
    isBatteryUnrestricted: Boolean,
    hazeState: HazeState,
    onSelectTab: (MainTab) -> Unit,
    onEnterCarMode: () -> Unit,
    onOpenSettings: () -> Unit
) {
    val isDark = MaterialTheme.colorScheme.background.luminance() < 0.5f
    Surface(
        color = Color.Transparent,
        border = BorderStroke(
            0.5.dp,
            if (isDark) Color.White.copy(alpha = 0.14f) else MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.55f)
        ),
        modifier = Modifier
            .fillMaxHeight()
            .hazeEffect(state = hazeState, style = HazeMaterials.ultraThin())
            .background(MaterialTheme.colorScheme.surfaceContainerLow.copy(alpha = if (isDark) 0.72f else 0.86f))
            .statusBarsPadding()
            .navigationBarsPadding()
            .displayCutoutPadding()
            .width(84.dp)
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = 6.dp, vertical = 8.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.SpaceBetween
        ) {
            // Top: 1-tap Car Mode launcher
            Surface(
                onClick = onEnterCarMode,
                shape = RoundedCornerShape(14.dp),
                color = if (isDark) Color.White.copy(alpha = 0.08f) else MaterialTheme.colorScheme.surfaceContainerHigh,
                border = BorderStroke(1.dp, Color.White.copy(alpha = if (isDark) 0.14f else 0.5f)),
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 6.dp, vertical = 7.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.Center
                ) {
                    Icon(Icons.Rounded.DirectionsCar, contentDescription = "Tryb Auta", modifier = Modifier.size(16.dp), tint = MaterialTheme.colorScheme.primary)
                    Spacer(modifier = Modifier.width(4.dp))
                    Text("Auto", style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.Bold, maxLines = 1)
                }
            }

            // Center: 4 Main Navigation Tabs (right-thumb zone!)
            Column(
                modifier = Modifier.fillMaxWidth(),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                tabOrder.forEach { tab ->
                    val isSelected = selectedTab == tab
                    val icon = when (tab) {
                        MainTab.HOME -> Icons.Rounded.Home
                        MainTab.RADIO -> Icons.Rounded.Radio
                        MainTab.MUSIC -> Icons.Rounded.LibraryMusic
                        MainTab.AUDIOBOOKS -> Icons.AutoMirrored.Rounded.MenuBook
                    }
                    Surface(
                        selected = isSelected,
                        onClick = { onSelectTab(tab) },
                        shape = RoundedCornerShape(14.dp),
                        color = if (isSelected) MaterialTheme.colorScheme.primary.copy(alpha = if (isDark) 0.22f else 0.14f)
                        else Color.Transparent,
                        border = if (isSelected) BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.45f)) else null,
                        modifier = Modifier
                            .fillMaxWidth()
                            .semantics { role = Role.Tab }
                    ) {
                        Column(
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(2.dp),
                            modifier = Modifier.padding(vertical = 6.dp, horizontal = 2.dp)
                        ) {
                            Icon(
                                imageVector = icon,
                                contentDescription = null, // the visible label below already names the tab
                                tint = if (isSelected) MaterialTheme.colorScheme.primary
                                else MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.size(20.dp)
                            )
                            Text(
                                text = tab.labelPl,
                                style = MaterialTheme.typography.labelSmall,
                                fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium,
                                color = if (isSelected) MaterialTheme.colorScheme.primary
                                else MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                }
            }

            // Bottom: Settings button (with Battery Guard dot if needed)
            Box {
                Surface(
                    onClick = onOpenSettings,
                    shape = CircleShape,
                    color = if (isBatteryUnrestricted) {
                        if (isDark) Color.White.copy(alpha = 0.08f) else MaterialTheme.colorScheme.surfaceContainerHigh
                    } else MaterialTheme.colorScheme.tertiaryContainer,
                    border = BorderStroke(1.dp, Color.White.copy(alpha = if (isDark) 0.14f else 0.5f)),
                    modifier = Modifier.size(40.dp)
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            imageVector = Icons.Rounded.Settings,
                            contentDescription = "Ustawienia",
                            tint = if (isBatteryUnrestricted) MaterialTheme.colorScheme.onSurface
                            else MaterialTheme.colorScheme.onTertiaryContainer,
                            modifier = Modifier.size(20.dp)
                        )
                    }
                }
                if (!isBatteryUnrestricted) {
                    Box(
                        modifier = Modifier
                            .align(Alignment.TopEnd)
                            .size(9.dp)
                            .clip(CircleShape)
                            .background(MaterialTheme.colorScheme.tertiary)
                    )
                }
            }
        }
    }
}

@OptIn(ExperimentalHazeMaterialsApi::class)
@Composable
private fun RadioDriveBottomNavBar(
    tabOrder: List<MainTab>,
    selectedTab: MainTab,
    hazeState: HazeState,
    onSelectTab: (MainTab) -> Unit
) {
    val isDark = MaterialTheme.colorScheme.background.luminance() < 0.5f
    Surface(
        color = Color.Transparent,
        border = BorderStroke(
            0.5.dp,
            if (isDark) Color.White.copy(alpha = 0.12f) else MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f)
        ),
        modifier = Modifier
            .fillMaxWidth()
            .hazeEffect(state = hazeState, style = HazeMaterials.ultraThin())
            .background(MaterialTheme.colorScheme.surfaceContainerLow.copy(alpha = if (isDark) 0.62f else 0.78f))
            .navigationBarsPadding()
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 8.dp, vertical = 6.dp),
            horizontalArrangement = Arrangement.SpaceEvenly,
            verticalAlignment = Alignment.CenterVertically
        ) {
            tabOrder.forEach { tab ->
                val isSelected = selectedTab == tab
                val icon = when (tab) {
                    MainTab.HOME -> Icons.Rounded.Home
                    MainTab.RADIO -> Icons.Rounded.Radio
                    MainTab.MUSIC -> Icons.Rounded.LibraryMusic
                    MainTab.AUDIOBOOKS -> Icons.AutoMirrored.Rounded.MenuBook
                }
                Surface(
                    selected = isSelected,
                    onClick = { onSelectTab(tab) },
                    shape = RoundedCornerShape(16.dp),
                    color = if (isSelected) MaterialTheme.colorScheme.primary.copy(alpha = if (isDark) 0.2f else 0.12f)
                    else Color.Transparent,
                    modifier = Modifier
                        .weight(1f)
                        .semantics { role = Role.Tab }
                ) {
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(2.dp),
                        modifier = Modifier.padding(vertical = 6.dp)
                    ) {
                        Icon(
                            imageVector = icon,
                            contentDescription = null, // the visible label below already names the tab
                            tint = if (isSelected) MaterialTheme.colorScheme.primary
                            else MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(22.dp)
                        )
                        Text(
                            text = tab.labelPl,
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium,
                            color = if (isSelected) MaterialTheme.colorScheme.primary
                            else MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1
                        )
                    }
                }
            }
        }
    }
}

/**
 * Floating Glass Mini-Player docked smoothly above the Bottom Navigation Bar.
 */
@OptIn(ExperimentalHazeMaterialsApi::class)
@Composable
private fun FloatingGlassMiniPlayer(
    state: PlayerUiState,
    hazeState: HazeState,
    onExpand: () -> Unit,
    onTogglePlayPause: () -> Unit,
    onSwipeNext: () -> Unit,
    onSwipePrevious: () -> Unit,
    onSecondaryAction: () -> Unit
) {
    val livePositionMs = LocalPlaybackPositionMs.current.value
    val isRadio = state.activeSource == PlaybackSource.RADIO
    val isBook = state.activeSource == PlaybackSource.AUDIOBOOK
    val isAdBusy = state.adGuard.isStrippingPreRoll || state.adGuard.isSkippingAd
    val isDark = MaterialTheme.colorScheme.background.luminance() < 0.5f

    val density = LocalDensity.current
    val expandThresholdPx = with(density) { 42.dp.toPx() }
    val skipThresholdPx = with(density) { 64.dp.toPx() }
    val maxVisualShiftPx = with(density) { 44.dp.toPx() }
    val scope = rememberCoroutineScope()
    val shiftX = remember { Animatable(0f) }
    val shiftY = remember { Animatable(0f) }

    val progress: Float? = if (!isRadio && state.durationMs > 0L) {
        (livePositionMs.toFloat() / state.durationMs.toFloat()).coerceIn(0f, 1f)
    } else null

    val hasArt = state.liveArtworkPath.isNotBlank() && (
        state.liveArtworkPath.startsWith("http") || File(state.liveArtworkPath).exists()
    )
    val shape = RoundedCornerShape(20.dp)

    Box(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 10.dp, vertical = 6.dp)
            .graphicsLayer {
                translationX = shiftX.value
                translationY = shiftY.value
            }
            .clip(shape)
            .hazeEffect(state = hazeState, style = HazeMaterials.ultraThin())
            .background(
                if (isAdBusy) MaterialTheme.colorScheme.tertiaryContainer.copy(alpha = 0.90f)
                else MaterialTheme.colorScheme.surfaceContainer.copy(alpha = if (isDark) 0.68f else 0.80f)
            )
            .border(
                1.dp,
                Brush.linearGradient(
                    listOf(
                        if (isDark) Color.White.copy(alpha = 0.22f) else Color.White.copy(alpha = 0.8f),
                        MaterialTheme.colorScheme.primary.copy(alpha = if (state.isPlaying) 0.4f else 0.14f),
                        if (isDark) Color.White.copy(alpha = 0.06f) else MaterialTheme.colorScheme.outlineVariant
                    )
                ),
                shape
            )
            .pointerInput(state.activeSource) {
                var totalX = 0f
                var totalY = 0f
                detectDragGestures(
                    onDragStart = {
                        totalX = 0f
                        totalY = 0f
                    },
                    onDrag = { _, dragAmount ->
                        totalX += dragAmount.x
                        totalY += dragAmount.y
                        scope.launch {
                            shiftX.snapTo((totalX * 0.42f).coerceIn(-maxVisualShiftPx, maxVisualShiftPx))
                            shiftY.snapTo((totalY * 0.35f).coerceIn(-maxVisualShiftPx * 0.6f, 0f))
                        }
                    },
                    onDragEnd = {
                        when (
                            PlayerGestureMath.resolveMiniPlayerSwipe(
                                totalDragX = totalX,
                                totalDragY = totalY,
                                verticalThresholdPx = expandThresholdPx,
                                horizontalThresholdPx = skipThresholdPx
                            )
                        ) {
                            MiniPlayerSwipeAction.EXPAND_UP -> onExpand()
                            MiniPlayerSwipeAction.NEXT_LEFT -> onSwipeNext()
                            MiniPlayerSwipeAction.PREVIOUS_RIGHT -> onSwipePrevious()
                            MiniPlayerSwipeAction.NONE -> {}
                        }
                        scope.launch {
                            shiftX.animateTo(0f, spring(dampingRatio = Spring.DampingRatioMediumBouncy, stiffness = Spring.StiffnessMedium))
                        }
                        scope.launch {
                            shiftY.animateTo(0f, spring(dampingRatio = Spring.DampingRatioMediumBouncy, stiffness = Spring.StiffnessMedium))
                        }
                    },
                    onDragCancel = {
                        scope.launch { shiftX.animateTo(0f, spring(stiffness = Spring.StiffnessMedium)) }
                        scope.launch { shiftY.animateTo(0f, spring(stiffness = Spring.StiffnessMedium)) }
                    }
                )
            }
            .clickable(onClick = onExpand)
    ) {
        if (hasArt && !isAdBusy) {
            val model: Any = if (state.liveArtworkPath.startsWith("http")) state.liveArtworkPath else File(state.liveArtworkPath)
            AsyncImage(
                model = model,
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier
                    .matchParentSize()
                    .blur(26.dp)
                    .alpha(if (isDark) 0.22f else 0.12f)
            )
        }

        Column {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 10.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                CoverArtworkBox(
                    artworkPathOrUrl = state.liveArtworkPath,
                    fallbackLabel = when (state.activeSource) {
                        PlaybackSource.RADIO -> state.currentStation?.code ?: "357"
                        PlaybackSource.OFFLINE -> state.currentQueueTitle.ifBlank { "FLAC" }
                        PlaybackSource.AUDIOBOOK -> state.currentAudiobook?.title ?: "BOOK"
                    },
                    fallbackIcon = when (state.activeSource) {
                        PlaybackSource.RADIO -> Icons.Rounded.Radio
                        PlaybackSource.OFFLINE -> Icons.Rounded.Album
                        PlaybackSource.AUDIOBOOK -> Icons.AutoMirrored.Rounded.MenuBook
                    },
                    cornerRadius = 12.dp,
                    brandColorHex = if (isRadio) state.currentStation?.brandColorHex else null,
                    isLogoMode = isRadio,
                    modifier = Modifier.size(44.dp)
                )

                Column(modifier = Modifier.weight(1f)) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        if (state.isPlaying && !state.isBuffering) {
                            AnimatedAudioBars(
                                isPlaying = true,
                                color = MaterialTheme.colorScheme.primary,
                                maxHeight = 10.dp,
                                barWidth = 2.dp
                            )
                        }
                        Text(
                            text = state.liveTitle.ifBlank { state.currentStation?.name ?: "Radio 357" },
                            style = MaterialTheme.typography.titleMedium,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    Text(
                        text = when {
                            state.adGuard.isStrippingPreRoll -> "Wycinam reklamę startową..."
                            state.adGuard.isSkippingAd -> "Reklama pominięta · ${TimeFormatters.formatSeconds(state.adGuard.secondsRemaining)}"
                            state.isBuffering -> "Buforowanie..."
                            isBook && state.durationMs > 0L -> "${TimeFormatters.formatTimestamp(livePositionMs)} / ${TimeFormatters.formatTimestamp(state.durationMs)} · ${state.liveSubtitle}"
                            else -> state.liveSubtitle
                        },
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }

                IconButton(onClick = onSecondaryAction, modifier = Modifier.size(38.dp)) {
                    Icon(
                        imageVector = when (state.activeSource) {
                            PlaybackSource.RADIO -> Icons.Rounded.FastForward
                            PlaybackSource.AUDIOBOOK -> Icons.Rounded.Forward30
                            PlaybackSource.OFFLINE -> Icons.Rounded.SkipNext
                        },
                        contentDescription = when (state.activeSource) {
                            PlaybackSource.RADIO -> if (state.adGuard.isSkippingAd) "Wróć do stacji" else "Pomiń reklamę"
                            PlaybackSource.AUDIOBOOK -> "Do przodu 30 sekund"
                            PlaybackSource.OFFLINE -> "Następny utwór"
                        },
                        tint = if (isAdBusy) MaterialTheme.colorScheme.onTertiaryContainer
                        else MaterialTheme.colorScheme.onSurface
                    )
                }

                FilledTonalIconButton(
                    onClick = onTogglePlayPause,
                    shape = RoundedCornerShape(13.dp),
                    colors = IconButtonDefaults.filledTonalIconButtonColors(
                        containerColor = MaterialTheme.colorScheme.primary,
                        contentColor = MaterialTheme.colorScheme.onPrimary
                    ),
                    modifier = Modifier.size(40.dp)
                ) {
                    if (state.isBuffering || state.adGuard.isStrippingPreRoll) {
                        CircularProgressIndicator(
                            color = MaterialTheme.colorScheme.onPrimary,
                            strokeWidth = 2.dp,
                            modifier = Modifier.size(18.dp)
                        )
                    } else {
                        Icon(
                            imageVector = if (state.isPlaying) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                            contentDescription = if (state.isPlaying) "Pauza" else "Odtwarzaj",
                            modifier = Modifier.size(24.dp)
                        )
                    }
                }
            }

            if (progress != null) {
                LinearProgressIndicator(
                    progress = { progress },
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(2.5.dp),
                    color = MaterialTheme.colorScheme.primary,
                    trackColor = MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = 0.5f)
                )
            }
        }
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
                .clip(RoundedCornerShape(8.dp))
                .clickable(onClick = onAction)
                .padding(horizontal = 6.dp, vertical = 2.dp)
        )
    }
}

@Composable
private fun FeaturedAudiobookResumeCard(
    book: Audiobook,
    isCurrentlyPlaying: Boolean,
    onCardClick: () -> Unit,
    onPlayClick: () -> Unit
) {
    val isDark = MaterialTheme.colorScheme.background.luminance() < 0.5f
    val pct = (book.progressFraction * 100).toInt()
    val chapterTitle = book.chapters.getOrNull(book.currentChapterIndex)?.title ?: "Rozdział ${book.currentChapterIndex + 1}"

    Surface(
        onClick = onCardClick,
        shape = RoundedCornerShape(22.dp),
        color = MaterialTheme.colorScheme.surfaceContainer,
        border = BorderStroke(
            1.dp,
            if (isDark) Color.White.copy(alpha = 0.12f) else MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f)
        ),
        modifier = Modifier.fillMaxWidth()
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            CoverArtworkBox(
                artworkPathOrUrl = book.artworkPath,
                fallbackLabel = book.title,
                fallbackIcon = Icons.AutoMirrored.Rounded.MenuBook,
                cornerRadius = 15.dp,
                modifier = Modifier.size(68.dp)
            )
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(3.dp)
            ) {
                Text(
                    text = book.title,
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = "${book.author} · $chapterTitle",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Spacer(modifier = Modifier.height(2.dp))
                LinearProgressIndicator(
                    progress = { book.progressFraction.coerceIn(0f, 1f) },
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(4.dp)
                        .clip(RoundedCornerShape(4.dp)),
                    color = MaterialTheme.colorScheme.primary,
                    trackColor = MaterialTheme.colorScheme.surfaceContainerHigh
                )
                Text(
                    text = if (book.isCompleted) "Przeczytana · 100%"
                    else "$pct% · zostało ${TimeFormatters.formatRemainingHms(book.remainingMs, book.playbackSpeed)}",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.primary
                )
            }
            FilledTonalIconButton(
                onClick = onPlayClick,
                shape = CircleShape,
                colors = IconButtonDefaults.filledTonalIconButtonColors(
                    containerColor = MaterialTheme.colorScheme.primary,
                    contentColor = MaterialTheme.colorScheme.onPrimary
                ),
                modifier = Modifier.size(44.dp)
            ) {
                Icon(
                    imageVector = if (isCurrentlyPlaying) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                    contentDescription = "Wznów książkę",
                    modifier = Modifier.size(24.dp)
                )
            }
        }
    }
}

@Composable
private fun HomeStationSquareCard(
    station: RadioStation,
    isActive: Boolean,
    isPlaying: Boolean,
    isFavorite: Boolean,
    onClick: () -> Unit
) {
    val isDark = MaterialTheme.colorScheme.background.luminance() < 0.5f
    Surface(
        onClick = onClick,
        shape = RoundedCornerShape(20.dp),
        color = if (isActive) MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.65f)
        else MaterialTheme.colorScheme.surfaceContainer,
        border = BorderStroke(
            1.dp,
            if (isActive) MaterialTheme.colorScheme.primary.copy(alpha = 0.5f)
            else if (isDark) Color.White.copy(alpha = 0.1f)
            else MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f)
        ),
        modifier = Modifier.width(114.dp)
    ) {
        Column(
            modifier = Modifier.padding(10.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Box(modifier = Modifier.size(64.dp)) {
                CoverArtworkBox(
                    artworkPathOrUrl = station.faviconUrl,
                    fallbackLabel = station.code,
                    fallbackIcon = Icons.Rounded.Radio,
                    cornerRadius = 16.dp,
                    brandColorHex = station.brandColorHex,
                    isLogoMode = true,
                    modifier = Modifier.fillMaxSize()
                )
                if (isPlaying) {
                    Surface(
                        shape = CircleShape,
                        color = MaterialTheme.colorScheme.primary,
                        modifier = Modifier
                            .align(Alignment.BottomEnd)
                            .size(22.dp)
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            AnimatedAudioBars(
                                isPlaying = true,
                                color = MaterialTheme.colorScheme.onPrimary,
                                maxHeight = 10.dp,
                                barWidth = 2.dp
                            )
                        }
                    }
                } else if (isFavorite) {
                    Icon(
                        imageVector = Icons.Rounded.Favorite,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier
                            .align(Alignment.TopEnd)
                            .size(16.dp)
                    )
                }
            }
            Text(
                text = station.name,
                style = MaterialTheme.typography.labelLarge,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                text = if (station.isAdFree) "Bez reklam" else station.code,
                style = MaterialTheme.typography.labelMedium,
                color = if (station.isAdFree) MaterialTheme.colorScheme.primary
                else MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1
            )
        }
    }
}

@Composable
private fun BatteryGuardCompactBanner(onClick: () -> Unit) {
    Surface(
        onClick = onClick,
        shape = RoundedCornerShape(18.dp),
        color = MaterialTheme.colorScheme.tertiaryContainer,
        modifier = Modifier.fillMaxWidth()
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Icon(
                imageVector = Icons.Rounded.Shield,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onTertiaryContainer
            )
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = "Chroń granie w tle (Realme / Xiaomi)",
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.onTertiaryContainer
                )
                Text(
                    text = "Dotknij, aby skonfigurować w dziale Samochód i bateria.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onTertiaryContainer.copy(alpha = 0.85f)
                )
            }
        }
    }
}

// ==================== RADIO HISTORY SHEET ====================

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun RadioHistorySheet(
    entries: List<RadioHistoryEntry>,
    savedTracks: List<SavedRadioTrack>,
    onDismiss: () -> Unit,
    onClearHistory: () -> Unit,
    onSaveEntryToRadar: (RadioHistoryEntry) -> Unit,
    onRemoveSavedTrack: (String) -> Unit,
    onOpenLyrics: (String) -> Unit,
    onCopied: (String) -> Unit
) {
    val context = LocalContext.current
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val timeFormatter = remember { SimpleDateFormat("HH:mm", Locale.getDefault()) }
    var selectedTab by remember { mutableIntStateOf(0) } // 0 = Historia, 1 = Radar (Zapisane)
    var historyQuery by remember { mutableStateOf("") }
    var historyStation by remember { mutableStateOf<String?>(null) }
    val historyStations = remember(entries) { entries.map { it.stationName }.filter { it.isNotBlank() }.distinct() }
    val filteredHistory = remember(entries, historyQuery, historyStation) {
        pl.radiodrive.app.data.RadioHistoryStore.filter(entries, historyQuery, historyStation)
    }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = MaterialTheme.colorScheme.surface
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .padding(horizontal = 18.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text("Historia i Radar z radia", style = MaterialTheme.typography.titleLarge)
                    Text(
                        text = "Zapamiętuj utwory z trasy, sprawdzaj teksty i kopiuj tytuły.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                if (selectedTab == 0 && entries.isNotEmpty()) {
                    OutlinedButton(onClick = onClearHistory, shape = RoundedCornerShape(12.dp)) {
                        Text("Wyczyść")
                    }
                } else if (selectedTab == 1 && savedTracks.isNotEmpty()) {
                    FilledTonalButton(
                        onClick = {
                            val exported = SmartLibraryEngine.formatRadarPlaylistText(savedTracks)
                            val clipboard = context.getSystemService(ClipboardManager::class.java)
                            clipboard?.setPrimaryClip(ClipData.newPlainText("3DAC Player Radar", exported))
                            onCopied("Lista Radar (${savedTracks.size} utworów)")
                        },
                        shape = RoundedCornerShape(12.dp),
                        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp)
                    ) {
                        Icon(Icons.Rounded.ContentCopy, contentDescription = null, modifier = Modifier.size(15.dp))
                        Spacer(modifier = Modifier.width(4.dp))
                        Text("Eksportuj", style = MaterialTheme.typography.labelMedium)
                    }
                }
            }

            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                FilterChip(
                    selected = selectedTab == 0,
                    onClick = { selectedTab = 0 },
                    label = { Text("Ostatnio (${entries.size})") }
                )
                FilterChip(
                    selected = selectedTab == 1,
                    onClick = { selectedTab = 1 },
                    label = { Text("Radar · Zapisane (${savedTracks.size})") }
                )
            }

            if (selectedTab == 0) {
                if (entries.isEmpty()) {
                    Surface(
                        shape = RoundedCornerShape(18.dp),
                        color = MaterialTheme.colorScheme.surfaceContainer,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(
                            text = "Historia jest pusta. Gdy stacja prześle tytuł utworu (ICY), pojawi się tutaj automatycznie.",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(18.dp)
                        )
                    }
                    Spacer(modifier = Modifier.height(12.dp))
                } else {
                    OutlinedTextField(
                        value = historyQuery,
                        onValueChange = { historyQuery = it.take(80) },
                        placeholder = { Text("Szukaj utworu lub stacji") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    if (historyStations.size > 1) {
                        Row(
                            modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            FilterChip(selected = historyStation == null, onClick = { historyStation = null }, label = { Text("Wszystkie") })
                            historyStations.forEach { st ->
                                FilterChip(
                                    selected = historyStation == st,
                                    onClick = { historyStation = if (historyStation == st) null else st },
                                    label = { Text(st, maxLines = 1) }
                                )
                            }
                        }
                    }
                    LazyColumn(
                        modifier = Modifier.fillMaxWidth().height(420.dp),
                        contentPadding = PaddingValues(bottom = 16.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        if (filteredHistory.isEmpty()) {
                            item(key = "history_no_match") {
                                Text(
                                    "Brak wyników.",
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.padding(8.dp)
                                )
                            }
                        }
                        val nowMs = System.currentTimeMillis()
                        filteredHistory.groupBy { pl.radiodrive.app.data.RadioHistoryStore.dayLabel(it.timestampMs, nowMs) }
                            .forEach { (day, dayEntries) ->
                                item(key = "history_day_$day") {
                                    Text(
                                        "$day · ${dayEntries.size}",
                                        style = MaterialTheme.typography.labelLarge,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        modifier = Modifier.padding(start = 4.dp, top = 4.dp)
                                    )
                                }
                                itemsIndexed(dayEntries, key = { idx, item -> "${day}_${item.timestampMs}_$idx" }) { _, entry ->
                                    Surface(
                                        onClick = {
                                            val clipboard = context.getSystemService(ClipboardManager::class.java)
                                            clipboard?.setPrimaryClip(ClipData.newPlainText("3DAC Player", entry.trackTitle))
                                            onCopied(entry.trackTitle)
                                        },
                                        shape = RoundedCornerShape(16.dp),
                                        color = MaterialTheme.colorScheme.surfaceContainer,
                                        modifier = Modifier.fillMaxWidth()
                                    ) {
                                        Row(
                                            modifier = Modifier.padding(start = 12.dp, end = 4.dp, top = 10.dp, bottom = 10.dp),
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                                        ) {
                                            Text(
                                                text = timeFormatter.format(Date(entry.timestampMs)),
                                                style = MaterialTheme.typography.labelLarge,
                                                color = MaterialTheme.colorScheme.primary
                                            )
                                            Column(modifier = Modifier.weight(1f)) {
                                                Text(entry.trackTitle, style = MaterialTheme.typography.titleMedium, maxLines = 2, overflow = TextOverflow.Ellipsis)
                                                Text(entry.stationName, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1)
                                            }
                                            IconButton(onClick = { onSaveEntryToRadar(entry) }, modifier = Modifier.size(34.dp)) {
                                                Icon(Icons.Rounded.BookmarkAdd, contentDescription = "Zapisz do Radaru", tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(18.dp))
                                            }
                                            IconButton(onClick = { onOpenLyrics(entry.trackTitle) }, modifier = Modifier.size(34.dp)) {
                                                Icon(Icons.Rounded.Lyrics, contentDescription = "Tekst", tint = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.size(18.dp))
                                            }
                                            IconButton(onClick = {
                                                val search = android.content.Intent(android.content.Intent.ACTION_WEB_SEARCH)
                                                    .putExtra(android.app.SearchManager.QUERY, entry.trackTitle)
                                                runCatching { context.startActivity(search) }
                                            }, modifier = Modifier.size(34.dp)) {
                                                Icon(Icons.Rounded.Search, contentDescription = "Szukaj w sieci", tint = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.size(18.dp))
                                            }
                                        }
                                    }
                                }
                            }
                    }
                }
            } else {
                if (savedTracks.isEmpty()) {
                    Surface(
                        shape = RoundedCornerShape(18.dp),
                        color = MaterialTheme.colorScheme.surfaceContainer,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(
                            text = "Radar jest pusty. W Trybie Auta kliknij „ZAPISZ” lub kliknij ikonę zakładki w Historii, aby zapamiętać utwór z radia na stałe.",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(18.dp)
                        )
                    }
                    Spacer(modifier = Modifier.height(12.dp))
                } else {
                    LazyColumn(
                        modifier = Modifier.fillMaxWidth().height(340.dp),
                        contentPadding = PaddingValues(bottom = 16.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        items(savedTracks, key = { it.id }) { saved ->
                            Surface(
                                onClick = {
                                    val clipboard = context.getSystemService(ClipboardManager::class.java)
                                    clipboard?.setPrimaryClip(ClipData.newPlainText("3DAC Player", saved.trackTitle))
                                    onCopied(saved.trackTitle)
                                },
                                shape = RoundedCornerShape(16.dp),
                                color = MaterialTheme.colorScheme.surfaceContainer,
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Row(
                                    modifier = Modifier.padding(start = 12.dp, end = 4.dp, top = 10.dp, bottom = 10.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(saved.trackTitle, style = MaterialTheme.typography.titleMedium, maxLines = 2, overflow = TextOverflow.Ellipsis)
                                        Text(saved.stationName, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.primary, maxLines = 1)
                                    }
                                    IconButton(onClick = { onOpenLyrics(saved.trackTitle) }, modifier = Modifier.size(34.dp)) {
                                        Icon(Icons.Rounded.Lyrics, contentDescription = "Tekst", tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(18.dp))
                                    }
                                    IconButton(onClick = {
                                        val clipboard = context.getSystemService(ClipboardManager::class.java)
                                        clipboard?.setPrimaryClip(ClipData.newPlainText("3DAC Player", saved.trackTitle))
                                        onCopied(saved.trackTitle)
                                    }, modifier = Modifier.size(34.dp)) {
                                        Icon(Icons.Rounded.ContentCopy, contentDescription = "Kopiuj", tint = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.size(18.dp))
                                    }
                                    IconButton(onClick = { onRemoveSavedTrack(saved.id) }, modifier = Modifier.size(34.dp)) {
                                        Icon(Icons.Rounded.DeleteOutline, contentDescription = "Usuń", tint = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.size(18.dp))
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

// ==================== LIBRARY ROWS & CARDS ====================

@Composable
private fun EmptyLibraryCard(
    icon: ImageVector,
    title: String,
    description: String,
    buttonLabel: String,
    onClick: () -> Unit
) {
    Surface(shape = RoundedCornerShape(24.dp), color = MaterialTheme.colorScheme.surfaceContainer, modifier = Modifier.fillMaxWidth()) {
        Column(
            modifier = Modifier.padding(24.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Icon(imageVector = icon, contentDescription = null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(38.dp))
            Text(text = title, style = MaterialTheme.typography.titleMedium)
            Text(text = description, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Spacer(modifier = Modifier.height(4.dp))
            Button(onClick = onClick, shape = RoundedCornerShape(16.dp)) { Text(buttonLabel) }
        }
    }
}

@Composable
private fun EmptyFilterNotice(message: String) {
    Surface(shape = RoundedCornerShape(20.dp), color = MaterialTheme.colorScheme.surfaceContainer, modifier = Modifier.fillMaxWidth()) {
        Text(text = message, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(18.dp))
    }
}

@Composable
private fun TrackListItemCard(
    track: OfflineTrack,
    isActive: Boolean,
    isPlaying: Boolean,
    isFavorite: Boolean,
    onToggleFavorite: () -> Unit,
    onDelete: (() -> Unit)? = null,
    onPlayNext: (() -> Unit)? = null,
    onAddToQueue: (() -> Unit)? = null,
    onClick: () -> Unit
) {
    var showMenu by remember { mutableStateOf(false) }
    Surface(
        onClick = onClick,
        shape = RoundedCornerShape(18.dp),
        color = if (isActive) MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.6f)
        else MaterialTheme.colorScheme.surfaceContainer,
        modifier = Modifier.fillMaxWidth()
    ) {
        Row(
            modifier = Modifier.padding(start = 12.dp, end = 6.dp, top = 10.dp, bottom = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Box(modifier = Modifier.size(44.dp)) {
                CoverArtworkBox(
                    artworkPathOrUrl = track.artworkPath,
                    fallbackLabel = track.title,
                    fallbackIcon = if (isActive) Icons.Rounded.GraphicEq else Icons.Rounded.MusicNote,
                    cornerRadius = 11.dp,
                    modifier = Modifier.fillMaxSize()
                )
                if (isActive && isPlaying) {
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .clip(RoundedCornerShape(11.dp))
                            .background(Color.Black.copy(alpha = 0.55f)),
                        contentAlignment = Alignment.Center
                    ) {
                        AnimatedAudioBars(isPlaying = true, color = Color.White, maxHeight = 14.dp)
                    }
                }
            }
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = if (track.trackNumber > 0) "${track.trackNumber}. ${track.title}" else track.title,
                    style = MaterialTheme.typography.titleMedium,
                    color = if (isActive) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = listOf(track.artist, track.album.ifBlank { track.folderName })
                        .filter { it.isNotBlank() }.distinct().joinToString(" · "),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            if (track.durationMs > 0L) {
                Text(
                    text = TimeFormatters.formatTimestamp(track.durationMs),
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            IconButton(onClick = onToggleFavorite, modifier = Modifier.size(34.dp)) {
                Icon(
                    imageVector = if (isFavorite) Icons.Rounded.Favorite else Icons.Rounded.FavoriteBorder,
                    contentDescription = "Ulubiony utwór",
                    tint = if (isFavorite) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(18.dp)
                )
            }
            if (onDelete != null || onPlayNext != null || onAddToQueue != null) {
                Box {
                    IconButton(onClick = { showMenu = true }, modifier = Modifier.size(34.dp)) {
                        Icon(
                            imageVector = Icons.Rounded.MoreVert,
                            contentDescription = "Więcej opcji utworu",
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(18.dp)
                        )
                    }
                    TrackActionsMenu(
                        expanded = showMenu,
                        onDismiss = { showMenu = false },
                        onPlayNext = onPlayNext,
                        onAddToQueue = onAddToQueue,
                        onDelete = onDelete,
                        tracksForPlaylist = listOf(track)
                    )
                }
            }
        }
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
private fun StationRowCard(
    station: RadioStation,
    isSelected: Boolean,
    isPlaying: Boolean,
    isFavorite: Boolean,
    onClick: () -> Unit,
    onToggleFavorite: () -> Unit,
    onDelete: (() -> Unit)?,
    modifier: Modifier = Modifier
) {
    Surface(
        onClick = onClick,
        shape = RoundedCornerShape(20.dp),
        color = if (isSelected) MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.65f)
        else MaterialTheme.colorScheme.surfaceContainer,
        border = if (isSelected) BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.45f)) else null,
        modifier = modifier.fillMaxWidth()
    ) {
        Row(
            modifier = Modifier.padding(start = 12.dp, end = 6.dp, top = 11.dp, bottom = 11.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            CoverArtworkBox(
                artworkPathOrUrl = station.faviconUrl,
                fallbackLabel = station.code,
                fallbackIcon = if (isPlaying) Icons.Rounded.GraphicEq else Icons.Rounded.Radio,
                cornerRadius = 13.dp,
                brandColorHex = station.brandColorHex,
                isLogoMode = true,
                modifier = Modifier.size(48.dp)
            )

            Column(modifier = Modifier.weight(1f)) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    if (isPlaying) {
                        AnimatedAudioBars(
                            isPlaying = true,
                            color = MaterialTheme.colorScheme.primary,
                            maxHeight = 11.dp,
                            barWidth = 2.dp
                        )
                    }
                    Text(
                        text = station.name,
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = if (isSelected) FontWeight.Bold else FontWeight.SemiBold,
                        color = if (isSelected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Surface(
                        shape = RoundedCornerShape(6.dp),
                        color = if (station.isAdFree) Color(0xFF10B981).copy(alpha = 0.16f)
                        else MaterialTheme.colorScheme.primary.copy(alpha = 0.14f)
                    ) {
                        Text(
                            text = if (station.isAdFree) "BEZ REKLAM" else "AD-GUARD",
                            style = MaterialTheme.typography.labelMedium,
                            color = if (station.isAdFree) Color(0xFF10B981) else MaterialTheme.colorScheme.primary,
                            modifier = Modifier.padding(horizontal = 5.dp, vertical = 1.dp)
                        )
                    }
                    Text(
                        text = station.subtitle,
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f)
                    )
                }
            }

            IconButton(onClick = onToggleFavorite, modifier = Modifier.size(36.dp)) {
                Icon(
                    imageVector = if (isFavorite) Icons.Rounded.Favorite else Icons.Rounded.FavoriteBorder,
                    contentDescription = "Ulubiona stacja",
                    tint = if (isFavorite) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(19.dp)
                )
            }

            if (onDelete != null) {
                IconButton(onClick = onDelete, modifier = Modifier.size(34.dp)) {
                    Icon(
                        imageVector = Icons.Rounded.DeleteOutline,
                        contentDescription = "Usuń stację",
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(18.dp)
                    )
                }
            }
        }
    }
}

@Composable
private fun FolderRowCard(
    folder: OfflineFolder,
    isActive: Boolean,
    isExpanded: Boolean,
    currentTrackUri: String?,
    favoriteTrackUris: Set<String>,
    onPlayFolder: () -> Unit,
    onToggleExpand: () -> Unit,
    onPlayTrack: (Int) -> Unit,
    onToggleFavoriteTrack: (String) -> Unit,
    onDeleteTrack: (OfflineTrack) -> Unit = {},
    onPlayNext: (OfflineTrack) -> Unit = {},
    onAddToQueue: (OfflineTrack) -> Unit = {},
    onRemoveFolder: () -> Unit
) {
    val totalDur = remember(folder.tracks) { folder.tracks.sumOf { it.durationMs.coerceAtLeast(0L) } }

    Surface(
        shape = RoundedCornerShape(22.dp),
        color = if (isActive) MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.55f)
        else MaterialTheme.colorScheme.surfaceContainer,
        modifier = Modifier.fillMaxWidth()
    ) {
        Column {
            Row(
                modifier = Modifier.fillMaxWidth().clickable(onClick = onPlayFolder).padding(horizontal = 14.dp, vertical = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                CoverArtworkBox(
                    artworkPathOrUrl = folder.artworkPath,
                    fallbackLabel = folder.displayName,
                    fallbackIcon = Icons.Rounded.Folder,
                    cornerRadius = 14.dp,
                    modifier = Modifier.size(46.dp)
                )

                Column(modifier = Modifier.weight(1f)) {
                    Text(text = folder.displayName, style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text(
                        text = buildString {
                            append("${folder.trackCount} plików")
                            if (totalDur > 0L) append(" · ${TimeFormatters.formatCompactRemaining(totalDur)}")
                        },
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }

                IconButton(onClick = onToggleExpand) {
                    Icon(imageVector = if (isExpanded) Icons.Rounded.ExpandLess else Icons.Rounded.ExpandMore, contentDescription = if (isExpanded) "Zwiń folder" else "Rozwiń folder")
                }

                IconButton(onClick = onRemoveFolder) {
                    Icon(imageVector = Icons.Rounded.Close, contentDescription = "Usuń katalog", modifier = Modifier.size(18.dp))
                }
            }

            AnimatedVisibility(visible = isExpanded) {
                Column(
                    modifier = Modifier.fillMaxWidth().padding(start = 14.dp, end = 14.dp, bottom = 12.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    folder.tracks.take(60).forEachIndexed { idx, track ->
                        TrackListItemCard(
                            track = track,
                            isActive = track.uriString == currentTrackUri,
                            isPlaying = false,
                            isFavorite = track.uriString in favoriteTrackUris,
                            onToggleFavorite = { onToggleFavoriteTrack(track.uriString) },
                            onDelete = { onDeleteTrack(track) },
                            onPlayNext = { onPlayNext(track) },
                            onAddToQueue = { onAddToQueue(track) },
                            onClick = { onPlayTrack(idx) }
                        )
                    }
                    if (folder.tracks.size > 60) {
                        Text(
                            text = "+ jeszcze ${folder.tracks.size - 60} utworów w kolejce",
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(top = 4.dp, start = 4.dp)
                        )
                    }
                }
            }
        }
    }
}

internal fun formatMs(ms: Long): String = TimeFormatters.formatTimestamp(ms)

internal fun formatSeconds(seconds: Int): String = TimeFormatters.formatSeconds(seconds)

@Composable
private fun SonoraPillSearchBar(
    query: String,
    onQueryChange: (String) -> Unit,
    placeholder: String,
    modifier: Modifier = Modifier
) {
    val isDark = MaterialTheme.colorScheme.background.luminance() < 0.5f
    Surface(
        shape = RoundedCornerShape(50),
        color = MaterialTheme.colorScheme.surfaceContainer,
        border = BorderStroke(
            1.dp,
            if (query.isNotEmpty()) MaterialTheme.colorScheme.primary.copy(alpha = 0.55f)
            else if (isDark) Color.White.copy(alpha = 0.1f)
            else MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.65f)
        ),
        modifier = modifier
            .fillMaxWidth()
            .height(46.dp)
    ) {
        Row(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = 14.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Icon(
                imageVector = Icons.Rounded.Search,
                contentDescription = null,
                tint = if (query.isNotEmpty()) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(19.dp)
            )
            Box(modifier = Modifier.weight(1f), contentAlignment = Alignment.CenterStart) {
                if (query.isEmpty()) {
                    Text(
                        text = placeholder,
                        style = MaterialTheme.typography.bodyLarge,
                        color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.75f),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                BasicTextField(
                    value = query,
                    onValueChange = onQueryChange,
                    singleLine = true,
                    textStyle = MaterialTheme.typography.bodyLarge.copy(
                        color = MaterialTheme.colorScheme.onSurface
                    ),
                    cursorBrush = SolidColor(MaterialTheme.colorScheme.primary),
                    modifier = Modifier.fillMaxWidth()
                )
            }
            if (query.isNotEmpty()) {
                IconButton(onClick = { onQueryChange("") }, modifier = Modifier.size(28.dp)) {
                    Icon(
                        imageVector = Icons.Rounded.Close,
                        contentDescription = "Wyczyść",
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(17.dp)
                    )
                }
            }
        }
    }
}

@Composable
private fun RadioToHiFiBridgeBanner(
    match: RadioLibraryMatch,
    onPlayHiFi: () -> Unit
) {
    Surface(
        onClick = onPlayHiFi,
        shape = RoundedCornerShape(20.dp),
        color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.72f),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.5f)),
        modifier = Modifier.fillMaxWidth()
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Icon(
                imageVector = Icons.Rounded.GraphicEq,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(24.dp)
            )
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = "Masz ten utwór w ${match.formatTag}!",
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onPrimaryContainer
                )
                Text(
                    text = "${match.track.artist} — ${match.track.title}",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.85f),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            Surface(
                shape = RoundedCornerShape(12.dp),
                color = MaterialTheme.colorScheme.primary
            ) {
                Text(
                    text = "Hi-Fi",
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onPrimary,
                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp)
                )
            }
        }
    }
}

@Composable
private fun SmartCommuteCard(
    selectedMinutes: Int?,
    plan: CommutePlanResult?,
    onSelectMinutes: (Int) -> Unit,
    onPlayBook: (Audiobook) -> Unit,
    onPlayAlbum: (OfflineGroup) -> Unit
) {
    val isDark = MaterialTheme.colorScheme.background.luminance() < 0.5f
    Surface(
        shape = RoundedCornerShape(22.dp),
        color = MaterialTheme.colorScheme.surfaceContainer,
        border = BorderStroke(
            1.dp,
            if (isDark) Color.White.copy(alpha = 0.1f) else MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.55f)
        ),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Icon(
                    imageVector = Icons.Rounded.DirectionsCar,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(19.dp)
                )
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "Dojazd · dopasuj do czasu trasy",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold
                    )
                    Text(
                        text = if (selectedMinutes == null) "Wybierz ile jedziesz, a dobierzemy rozdziały i całe płyty."
                        else "Propozycje na trasę ~${selectedMinutes} min",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }

            LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                items(listOf(15, 30, 45, 60, 90)) { mins ->
                    FilterChip(
                        selected = selectedMinutes == mins,
                        onClick = { onSelectMinutes(mins) },
                        label = { Text("$mins min") }
                    )
                }
            }

            AnimatedVisibility(visible = plan != null) {
                if (plan != null) {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        if (plan.books.isEmpty() && plan.albums.isEmpty()) {
                            Text(
                                text = "Brak dopasowań dla ${plan.targetMinutes} min. Spróbuj wybrać inny czas trasy.",
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        plan.books.forEach { match ->
                            Surface(
                                onClick = { onPlayBook(match.book) },
                                shape = RoundedCornerShape(15.dp),
                                color = MaterialTheme.colorScheme.surfaceContainerHigh,
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 9.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                                ) {
                                    CoverArtworkBox(
                                        artworkPathOrUrl = match.book.artworkPath,
                                        fallbackLabel = match.book.title,
                                        fallbackIcon = Icons.AutoMirrored.Rounded.MenuBook,
                                        cornerRadius = 10.dp,
                                        modifier = Modifier.size(40.dp)
                                    )
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            text = match.book.title,
                                            style = MaterialTheme.typography.labelLarge,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                        Text(
                                            text = match.badgeLabel,
                                            style = MaterialTheme.typography.labelMedium,
                                            color = MaterialTheme.colorScheme.primary
                                        )
                                    }
                                    Icon(
                                        Icons.Rounded.PlayArrow,
                                        contentDescription = "Odtwórz",
                                        tint = MaterialTheme.colorScheme.primary
                                    )
                                }
                            }
                        }
                        plan.albums.forEach { match ->
                            Surface(
                                onClick = { onPlayAlbum(match.group) },
                                shape = RoundedCornerShape(15.dp),
                                color = MaterialTheme.colorScheme.surfaceContainerHigh,
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 9.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                                ) {
                                    CoverArtworkBox(
                                        artworkPathOrUrl = match.group.artworkPath,
                                        fallbackLabel = match.group.title,
                                        fallbackIcon = Icons.Rounded.Album,
                                        cornerRadius = 10.dp,
                                        modifier = Modifier.size(40.dp)
                                    )
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            text = match.group.title,
                                            style = MaterialTheme.typography.labelLarge,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                        Text(
                                            text = "${match.group.subtitle} · ${match.badgeLabel}",
                                            style = MaterialTheme.typography.labelMedium,
                                            color = MaterialTheme.colorScheme.primary,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    }
                                    Icon(
                                        Icons.Rounded.PlayArrow,
                                        contentDescription = "Odtwórz",
                                        tint = MaterialTheme.colorScheme.primary
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}
