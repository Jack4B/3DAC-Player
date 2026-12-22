package pl.radiodrive.app.ui.screens

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.MenuBook
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.LibraryMusic
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material.icons.rounded.Podcasts
import androidx.compose.material.icons.rounded.Radio
import androidx.compose.material.icons.rounded.Shield
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import pl.radiodrive.app.data.CommutePlanResult
import pl.radiodrive.app.data.PodcastCodec
import pl.radiodrive.app.data.PodcastCommutePlan
import pl.radiodrive.app.data.RadioLibraryMatch
import pl.radiodrive.app.data.RecentPlay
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

/** The "Start" tab. */
internal fun LazyListScope.homeTabItems(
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
    onAddFolderClick: () -> Unit,
    onAddAudiobookFolderClick: () -> Unit,
    podcastTab: PodcastTabModel?,
    recentPlays: List<RecentPlay>,
    onResumeRecent: (RecentPlay) -> Unit,
    onRemoveRecent: (String) -> Unit,
    onClearRecent: () -> Unit,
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
        PodcastCodec.isPodcastTrack(state.currentTrack) -> state.currentTrack?.uriString?.let { "podcast:$it" }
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
                onAction = { onOpenTab(MainTab.RADIO) }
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
                    onAction = { onOpenTab(MainTab.MUSIC) }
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

@Composable
internal fun HomeSectionHeader(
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

@Composable
internal fun HomePodcastsCard(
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
