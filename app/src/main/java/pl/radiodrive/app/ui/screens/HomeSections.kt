package pl.radiodrive.app.ui.screens

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.MenuBook
import androidx.compose.material.icons.rounded.ArrowDownward
import androidx.compose.material.icons.rounded.ArrowUpward
import androidx.compose.material.icons.rounded.BarChart
import androidx.compose.material.icons.rounded.LibraryMusic
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import pl.radiodrive.app.data.CommutePlanResult
import pl.radiodrive.app.data.HomeLayout
import pl.radiodrive.app.data.HomeSection
import pl.radiodrive.app.data.PodcastCommutePlan
import pl.radiodrive.app.data.RecentPlay
import pl.radiodrive.app.model.Audiobook
import pl.radiodrive.app.model.MainTab
import pl.radiodrive.app.model.OfflineGroup
import pl.radiodrive.app.model.OfflineTrack
import pl.radiodrive.app.model.PlaybackSource
import pl.radiodrive.app.model.PlayerUiState
import pl.radiodrive.app.model.RadioStation
import pl.radiodrive.app.ui.components.MediaCoverTileCard
import pl.radiodrive.app.ui.components.rememberExpandedSheetState
import pl.radiodrive.app.ui.theme.AppShapes
import pl.radiodrive.app.util.TimeFormatters

/**
 * The parts of the Start screen below the player card, in the order and with the choice of
 * [layout]; the same upright and sideways ([compact]: beside the player card, a little tighter).
 */
internal fun LazyListScope.homeSectionItems(
    layout: HomeLayout,
    compact: Boolean,
    state: PlayerUiState,
    /** What can be gone back to, already without what is shown elsewhere on this screen. */
    continueWith: List<RecentPlay>,
    onResumeRecent: (RecentPlay) -> Unit,
    onRemoveRecent: (String) -> Unit,
    onClearRecent: () -> Unit,
    onOpenAudiobookDetail: (Audiobook) -> Unit,
    onPlayAudiobookQuick: (Audiobook) -> Unit,
    podcastTab: PodcastTabModel?,
    podcastCount: Int,
    onPlayMix: () -> Unit,
    selectedCommuteMin: Int?,
    onSelectCommuteMin: (Int?) -> Unit,
    commutePlan: CommutePlanResult?,
    podcastCommutePlan: PodcastCommutePlan?,
    orderedStations: List<RadioStation>,
    onPlayStation: (RadioStation) -> Unit,
    albumGroups: List<OfflineGroup>,
    onOpenAlbumDetail: (OfflineGroup) -> Unit,
    onPlayQueue: (String, List<OfflineTrack>, Int) -> Unit,
    onAddFolderClick: () -> Unit,
    onAddAudiobookFolderClick: () -> Unit,
    onOpenRadioHistory: () -> Unit,
    onOpenTab: (MainTab) -> Unit,
    onEditSections: () -> Unit,
    onOpenStats: (() -> Unit)? = null
) {
    val gap = if (compact) 6.dp else 8.dp
    layout.visible.forEach { section ->
        when (section) {
            HomeSection.CONTINUE -> continueItems(
                entries = continueWith,
                onResume = onResumeRecent,
                onRemove = onRemoveRecent,
                onClear = onClearRecent,
                onOpenBook = { id -> state.audiobooks.firstOrNull { it.id == id }?.let(onOpenAudiobookDetail) }
            )
            HomeSection.LISTEN_NEXT -> podcastTab?.let { listenNextItem(it, state) }
            HomeSection.EPISODE_LISTS -> podcastTab?.let { pt -> startListItems(pt, onOpenTab = { onOpenTab(MainTab.PODCASTS) }) }
            HomeSection.MIX -> if (state.offlineFolders.any { it.tracks.isNotEmpty() }) {
                item(key = "home_mix") { MixCard(onPlay = onPlayMix) }
            }
            HomeSection.COMMUTE -> if (state.audiobooks.isNotEmpty() || albumGroups.isNotEmpty() || podcastTab?.subscriptions?.isNotEmpty() == true) {
                item(key = "home_smart_commute") {
                    SmartCommuteCard(
                        selectedMinutes = selectedCommuteMin,
                        plan = commutePlan,
                        onSelectMinutes = { mins ->
                            onSelectCommuteMin(if (selectedCommuteMin == mins) null else mins)
                        },
                        onPlayBook = onPlayAudiobookQuick,
                        onPlayAlbum = { group -> onPlayQueue(group.title, group.tracks, 0) },
                        podcastPlan = podcastCommutePlan,
                        onPlayPodcasts = { items, title -> podcastTab?.actions?.playSet?.invoke(items, title) }
                    )
                }
            }
            HomeSection.STATIONS -> item(key = "home_stations_rail") {
                Column(verticalArrangement = Arrangement.spacedBy(gap)) {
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
            HomeSection.ALBUMS -> if (albumGroups.isNotEmpty()) {
                item(key = "home_albums_rail") {
                    Column(verticalArrangement = Arrangement.spacedBy(gap)) {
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
                                Box(modifier = Modifier.width(if (compact) 136.dp else 148.dp)) {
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
            }
            HomeSection.RADIO_HISTORY -> if (state.radioHistory.isNotEmpty()) {
                item(key = "home_radio_history_peek") {
                    Column(verticalArrangement = Arrangement.spacedBy(gap)) {
                        HomeSectionHeader(
                            title = "Ostatnio grane w radiu",
                            actionLabel = "Historia (${state.radioHistory.size})",
                            onAction = { onOpenRadioHistory() }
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
                                            .clickable { onOpenRadioHistory() },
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
            HomeSection.PODCASTS -> item(key = "home_podcasts_card") {
                HomePodcastsCard(podcastCount = podcastCount, onClick = { onOpenTab(MainTab.PODCASTS) })
            }
        }
    }
    if (state.offlineFolders.isEmpty() && albumGroups.isEmpty()) {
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
    item(key = "home_edit") {
        FlowRow(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.Center) {
            if (onOpenStats != null) TextButton(onClick = onOpenStats) {
                Icon(Icons.Rounded.BarChart, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(8.dp))
                Text("Statystyki słuchania")
            }
            TextButton(onClick = onEditSections) {
                Icon(Icons.Rounded.Tune, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(8.dp))
                Text("Dostosuj Start")
            }
        }
    }
}

/** What to show on the Start screen and in what order; also in "Wygląd i interfejs". */
@Composable
internal fun HomeSectionsEditor(layout: HomeLayout, onChange: (HomeLayout) -> Unit) {
    layout.order.forEachIndexed { index, section ->
        val shown = section !in layout.hidden
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Row(
                modifier = Modifier
                    .weight(1f)
                    .clip(AppShapes.small)
                    .toggleable(value = shown, role = Role.Switch, onValueChange = { onChange(layout.show(section, it)) })
                    .padding(vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Switch(checked = shown, onCheckedChange = null)
                Column(Modifier.weight(1f)) {
                    Text(section.titlePl, style = MaterialTheme.typography.titleMedium)
                    Text(section.aboutPl, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
            IconButton(onClick = { onChange(layout.move(section, -1)) }, enabled = index > 0) {
                Icon(Icons.Rounded.ArrowUpward, contentDescription = "Wyżej: ${section.titlePl}")
            }
            IconButton(onClick = { onChange(layout.move(section, 1)) }, enabled = index < layout.order.lastIndex) {
                Icon(Icons.Rounded.ArrowDownward, contentDescription = "Niżej: ${section.titlePl}")
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun HomeSectionsSheet(layout: HomeLayout, onChange: (HomeLayout) -> Unit, onDismiss: () -> Unit) {
    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = rememberExpandedSheetState()) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 18.dp)
                .padding(bottom = 16.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Text("Dostosuj Start", style = MaterialTheme.typography.titleLarge)
            Text(
                "Wyłącz to, z czego nie korzystasz, i ustaw resztę po swojemu.",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            HomeSectionsEditor(layout, onChange)
            if (layout != HomeLayout()) {
                TextButton(onClick = { onChange(HomeLayout()) }) { Text("Przywróć domyślny układ") }
            }
        }
    }
}
