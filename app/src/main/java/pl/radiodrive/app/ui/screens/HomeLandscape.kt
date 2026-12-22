package pl.radiodrive.app.ui.screens

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.displayCutoutPadding
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import dev.chrisbanes.haze.HazeState
import dev.chrisbanes.haze.hazeSource
import pl.radiodrive.app.data.CommutePlanResult
import pl.radiodrive.app.data.PodcastCommutePlan
import pl.radiodrive.app.data.RadioLibraryMatch
import pl.radiodrive.app.model.Audiobook
import pl.radiodrive.app.model.MainTab
import pl.radiodrive.app.model.OfflineGroup
import pl.radiodrive.app.model.OfflineTrack
import pl.radiodrive.app.model.PlaybackSource
import pl.radiodrive.app.model.PlayerUiState
import pl.radiodrive.app.model.RadioStation
import pl.radiodrive.app.ui.components.CoverTheme
import pl.radiodrive.app.ui.components.MediaCoverTileCard
import pl.radiodrive.app.ui.components.UniversalHeroPlayerCard
import pl.radiodrive.app.ui.theme.AppShapes
import pl.radiodrive.app.util.TimeFormatters

/** "Start" on a phone held sideways: the player on the left, everything else on the right. */
@Composable
internal fun HomeLandscape(
    state: PlayerUiState,
    onExpandUnifiedPlayer: () -> Unit,
    onOpenEqualizer: () -> Unit,
    onOpenLyrics: () -> Unit,
    onOpenAlbumDetail: (OfflineGroup) -> Unit,
    onOpenCurrentAlbum: (() -> Unit)?,
    onQuickBookmark: () -> Unit,
    onOpenCurrentPodcast: (() -> Unit)?,
    podcastCount: Int,
    onPlayStation: (RadioStation) -> Unit,
    onPlayQueue: (String, List<OfflineTrack>, Int) -> Unit,
    onPlayRadioLibraryMatch: (OfflineTrack) -> Unit,
    onOpenAudiobookDetail: (Audiobook) -> Unit,
    onPlayAudiobookQuick: (Audiobook) -> Unit,
    onTogglePlayPause: () -> Unit,
    onSkipNext: () -> Unit,
    onSkipPrevious: () -> Unit,
    onSeekTo: (Long) -> Unit,
    onSeekDelta: (Long) -> Unit,
    onTriggerManualAdSkip: () -> Unit,
    onCancelAdSkip: () -> Unit,
    podcastTab: PodcastTabModel?,
    alarmRinging: Boolean,
    onSnoozeAlarm: () -> Unit,
    onStopAlarm: () -> Unit,
    showBatteryHint: Boolean,
    onHideBatteryHint: () -> Unit,
    onOpenBatteryHelp: () -> Unit,
    onPlayMix: () -> Unit,
    showDeskHint: Boolean,
    onOpenDesk: () -> Unit,
    onHideDeskHint: () -> Unit,
    allOfflineTracks: List<OfflineTrack>,
    albumGroups: List<OfflineGroup>,
    orderedStations: List<RadioStation>,
    radioLibraryMatch: RadioLibraryMatch?,
    onOpenTab: (MainTab) -> Unit,
    hazeState: HazeState,
    listState: LazyListState,
    commutePlan: CommutePlanResult?,
    podcastCommutePlan: PodcastCommutePlan?,
    featuredAudiobook: Audiobook?,
    featuredBookNote: String,
    selectTab: (MainTab) -> Unit,
    selectedCommuteMinState: MutableState<Int?>,
    showRadioHistorySheetState: MutableState<Boolean>
) {
    var selectedCommuteMin by selectedCommuteMinState
    var showRadioHistorySheet by showRadioHistorySheetState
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
                            onAction = { onOpenTab(MainTab.AUDIOBOOKS) }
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
                        onAction = { onOpenTab(MainTab.RADIO) }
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
                            onAction = { onOpenTab(MainTab.MUSIC) }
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
}
