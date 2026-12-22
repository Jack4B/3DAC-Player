package pl.radiodrive.app.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Sort
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Folder
import androidx.compose.material.icons.rounded.LibraryMusic
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Shuffle
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import pl.radiodrive.app.data.UserPlaylist
import pl.radiodrive.app.model.OfflineCategory
import pl.radiodrive.app.model.OfflineFolder
import pl.radiodrive.app.model.OfflineGroup
import pl.radiodrive.app.model.OfflineSortOrder
import pl.radiodrive.app.model.OfflineTrack
import pl.radiodrive.app.model.PlaybackSource
import pl.radiodrive.app.model.PlayerUiState
import pl.radiodrive.app.ui.components.MediaCoverTileCard
import pl.radiodrive.app.ui.theme.AppShapes
import pl.radiodrive.app.util.TimeFormatters
import pl.radiodrive.app.util.plural

/** The "Muzyka" tab. */
internal fun LazyListScope.musicTabItems(
    state: PlayerUiState,
    onOpenAlbumDetail: (OfflineGroup) -> Unit,
    onToggleFavoriteTrack: (String) -> Unit,
    onPlayFolder: (OfflineFolder, Int) -> Unit,
    onPlayQueue: (String, List<OfflineTrack>, Int) -> Unit,
    onRequestDeleteTrack: (OfflineTrack) -> Unit,
    onRequestDeleteGroup: (OfflineGroup) -> Unit,
    onPlayTracksNext: (List<OfflineTrack>) -> Unit,
    onAddTracksToQueue: (List<OfflineTrack>) -> Unit,
    onAddFolderClick: () -> Unit,
    onRefreshMusicLibrary: () -> Unit,
    onToggleShuffle: () -> Unit,
    onPlayMix: () -> Unit,
    allOfflineTracks: List<OfflineTrack>,
    sortedFolders: List<OfflineFolder>,
    artistGroups: List<OfflineGroup>,
    albumGroups: List<OfflineGroup>,
    favoriteTracks: List<OfflineTrack>,
    singleTracks: List<OfflineTrack>,
    sortedAllTracks: List<OfflineTrack>,
    favoriteTracksKeys: List<String>,
    singleTracksKeys: List<String>,
    sortedAllTracksKeys: List<String>,
    gridCols: Int,
    compactTiles: Boolean,
    userPlaylists: List<UserPlaylist>,
    smartPlaylists: List<UserPlaylist>,
    playlistActions: PlaylistActions?,
    offlineCategoryState: MutableState<OfflineCategory>,
    sortOrderState: MutableState<OfflineSortOrder>,
    searchQueryState: MutableState<String>,
    expandedFolderUriState: MutableState<String?>,
    showSortMenuState: MutableState<Boolean>,
    pendingRemoveFolderState: MutableState<Triple<String, String, Boolean>?>,
    openPlaylistIdState: MutableState<String?>,
    showCreatePlaylistState: MutableState<Boolean>
) {
    var offlineCategory by offlineCategoryState
    var sortOrder by sortOrderState
    var searchQuery by searchQueryState
    var expandedFolderUri by expandedFolderUriState
    var showSortMenu by showSortMenuState
    var pendingRemoveFolder by pendingRemoveFolderState
    var openPlaylistId by openPlaylistIdState
    var showCreatePlaylist by showCreatePlaylistState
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
