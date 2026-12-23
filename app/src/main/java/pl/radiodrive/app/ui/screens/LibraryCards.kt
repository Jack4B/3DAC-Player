package pl.radiodrive.app.ui.screens

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.TextAutoSize
import androidx.compose.foundation.text.input.TextFieldLineLimits
import androidx.compose.foundation.text.input.rememberTextFieldState
import androidx.compose.foundation.text.input.setTextAndPlaceCursorAtEnd
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.MenuBook
import androidx.compose.material.icons.rounded.Album
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.DirectionsCar
import androidx.compose.material.icons.rounded.ExpandLess
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.material.icons.rounded.FavoriteBorder
import androidx.compose.material.icons.rounded.Folder
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Podcasts
import androidx.compose.material.icons.rounded.Radio
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.Button
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import pl.radiodrive.app.data.CommutePlanResult
import pl.radiodrive.app.data.FeedEpisode
import pl.radiodrive.app.data.PodcastCommutePlan
import pl.radiodrive.app.data.RadioLibraryMatch
import pl.radiodrive.app.data.coverFor
import pl.radiodrive.app.model.Audiobook
import pl.radiodrive.app.model.OfflineFolder
import pl.radiodrive.app.model.OfflineGroup
import pl.radiodrive.app.model.OfflineTrack
import pl.radiodrive.app.model.RadioStation
import pl.radiodrive.app.ui.components.AnimatedAudioBars
import pl.radiodrive.app.ui.components.CoverArtworkBox
import pl.radiodrive.app.ui.components.heroSource
import pl.radiodrive.app.ui.components.step
import pl.radiodrive.app.ui.theme.AppShapes
import pl.radiodrive.app.ui.theme.Corners
import pl.radiodrive.app.ui.theme.StatusColors
import pl.radiodrive.app.util.TimeFormatters
import pl.radiodrive.app.util.plural

@Composable
internal fun StationRowCard(
    station: RadioStation,
    isSelected: Boolean,
    isPlaying: Boolean,
    isFavorite: Boolean,
    onClick: () -> Unit,
    onToggleFavorite: () -> Unit,
    onDelete: (() -> Unit)?,
    modifier: Modifier = Modifier,
    /** The song on air, known for the station that plays. */
    nowPlaying: String = "",
    skipsAds: Boolean = true
) {
    // On the highlighted row text takes the colour made for that background: accent on accent is hard to read.
    val onRow = if (isSelected) MaterialTheme.colorScheme.onPrimaryContainer else null
    val badge = when {
        onRow != null -> onRow
        !station.isAdFree -> MaterialTheme.colorScheme.primary
        else -> StatusColors.good
    }
    Surface(
        onClick = onClick,
        shape = AppShapes.large,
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
                cornerRadius = Corners.small,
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
                            color = onRow ?: MaterialTheme.colorScheme.primary,
                            maxHeight = 11.dp,
                            barWidth = 2.dp
                        )
                    }
                    Text(
                        text = station.name,
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = if (isSelected) FontWeight.Bold else FontWeight.SemiBold,
                        color = onRow ?: MaterialTheme.colorScheme.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    if (station.isAdFree || skipsAds) {
                        Surface(
                            shape = AppShapes.bar,
                            color = badge.copy(alpha = 0.14f)
                        ) {
                            Text(
                                text = if (station.isAdFree) "Bez reklam" else "Pomija reklamy",
                                style = MaterialTheme.typography.labelMedium,
                                maxLines = 1,
                                autoSize = TextAutoSize.StepBased(minFontSize = 8.sp, maxFontSize = MaterialTheme.typography.labelMedium.fontSize),
                                overflow = TextOverflow.Ellipsis,
                                color = badge,
                                modifier = Modifier.padding(horizontal = 5.dp, vertical = 1.dp)
                            )
                        }
                    }
                    Text(
                        text = nowPlaying.ifBlank { station.subtitle },
                        style = MaterialTheme.typography.bodyMedium,
                        color = onRow?.copy(alpha = 0.9f) ?: MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f)
                    )
                }
            }

            IconButton(onClick = onToggleFavorite, modifier = Modifier.size(48.dp)) {
                Icon(
                    imageVector = if (isFavorite) Icons.Rounded.Favorite else Icons.Rounded.FavoriteBorder,
                    contentDescription = "Ulubiona stacja",
                    tint = onRow ?: if (isFavorite) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(19.dp)
                )
            }

            if (onDelete != null) {
                var showMenu by remember(station.id) { mutableStateOf(false) }
                Box {
                    IconButton(onClick = { showMenu = true }) {
                        Icon(
                            imageVector = Icons.Rounded.MoreVert,
                            contentDescription = "Więcej: ${station.name}",
                            tint = onRow ?: MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(20.dp)
                        )
                    }
                    DropdownMenu(expanded = showMenu, onDismissRequest = { showMenu = false }) {
                        MenuLine("Usuń stację", Icons.Rounded.DeleteOutline, removes = true) { showMenu = false; onDelete() }
                    }
                }
            }
        }
    }
}

@Composable
internal fun TrackListItemCard(
    track: OfflineTrack,
    isActive: Boolean,
    isPlaying: Boolean,
    isFavorite: Boolean,
    onToggleFavorite: () -> Unit,
    modifier: Modifier = Modifier,
    onDelete: (() -> Unit)? = null,
    onPlayNext: (() -> Unit)? = null,
    onAddToQueue: (() -> Unit)? = null,
    onClick: () -> Unit
) {
    var showMenu by remember { mutableStateOf(false) }
    TrackSwipe(onPlayNext, onAddToQueue, modifier) { row ->
        Surface(
            onClick = onClick,
            shape = AppShapes.medium,
            color = if (isActive) MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.6f)
            else MaterialTheme.colorScheme.surfaceContainer,
            modifier = row.fillMaxWidth()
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
                        cornerRadius = Corners.small,
                        modifier = Modifier.fillMaxSize()
                    )
                    if (isActive && isPlaying) {
                        Box(
                            modifier = Modifier
                                .fillMaxSize()
                                .clip(AppShapes.small)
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
                IconButton(onClick = onToggleFavorite, modifier = Modifier.size(48.dp)) {
                    Icon(
                        imageVector = if (isFavorite) Icons.Rounded.Favorite else Icons.Rounded.FavoriteBorder,
                        contentDescription = "Ulubiony utwór",
                        tint = if (isFavorite) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(18.dp)
                    )
                }
                if (onDelete != null || onPlayNext != null || onAddToQueue != null) {
                    Box {
                        IconButton(onClick = { showMenu = true }, modifier = Modifier.size(48.dp)) {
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
}

@Composable
internal fun FolderRowCard(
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
        shape = AppShapes.large,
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
                    cornerRadius = Corners.medium,
                    modifier = Modifier.size(46.dp)
                )

                Column(modifier = Modifier.weight(1f)) {
                    Text(text = folder.displayName, style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text(
                        text = buildString {
                            append(plural(folder.trackCount, "plik", "pliki", "plików"))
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
                            text = "+ jeszcze ${plural(folder.tracks.size - 60, "utwór", "utwory", "utworów")} w kolejce",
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

@Composable
internal fun FeaturedAudiobookResumeCard(
    book: Audiobook,
    isCurrentlyPlaying: Boolean,
    onCardClick: () -> Unit,
    onPlayClick: () -> Unit,
    /** Why this book, e.g. "Następny tom cyklu"; replaces the author and chapter. */
    note: String = ""
) {
    val isDark = MaterialTheme.colorScheme.background.luminance() < 0.5f
    val pct = (book.progressFraction * 100).toInt()
    val chapterTitle = book.chapters.getOrNull(book.currentChapterIndex)?.title ?: "Rozdział ${book.currentChapterIndex + 1}"

    Surface(
        onClick = onCardClick,
        shape = AppShapes.large,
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
                cornerRadius = Corners.medium,
                modifier = Modifier.size(68.dp).heroSource("book:${book.id}", Corners.medium)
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
                    text = note.ifBlank { "${book.author} · $chapterTitle" },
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
                        .clip(AppShapes.bar),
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
internal fun HomeStationSquareCard(
    station: RadioStation,
    isActive: Boolean,
    isPlaying: Boolean,
    isFavorite: Boolean,
    onClick: () -> Unit
) {
    val isDark = MaterialTheme.colorScheme.background.luminance() < 0.5f
    Surface(
        onClick = onClick,
        shape = AppShapes.large,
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
                    cornerRadius = Corners.medium,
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
internal fun SmartCommuteCard(
    selectedMinutes: Int?,
    plan: CommutePlanResult?,
    onSelectMinutes: (Int) -> Unit,
    onPlayBook: (Audiobook) -> Unit,
    onPlayAlbum: (OfflineGroup) -> Unit,
    podcastPlan: PodcastCommutePlan? = null,
    onPlayPodcasts: (List<FeedEpisode>, String) -> Unit = { _, _ -> }
) {
    val isDark = MaterialTheme.colorScheme.background.luminance() < 0.5f
    Surface(
        shape = AppShapes.large,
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
                        // Podcasts first: what is waiting to be heard is usually the best pick for a drive.
                        podcastPlan?.single?.let { c ->
                            CommutePodcastRow(
                                cover = c.item.episode.coverFor(c.item.subscription),
                                title = c.item.episode.title,
                                subtitle = "${c.item.subscription.title} · ${c.minutes} min",
                                onClick = { onPlayPodcasts(listOf(c.item), "Dojazd ${plan.targetMinutes} min") }
                            )
                        }
                        if (podcastPlan != null && podcastPlan.set.isNotEmpty()) {
                            CommutePodcastRow(
                                cover = podcastPlan.set.first().item.episode.coverFor(podcastPlan.set.first().item.subscription),
                                title = "Zestaw: ${podcastPlan.set.size} odcinki · ${podcastPlan.setMinutes} min",
                                subtitle = podcastPlan.set.joinToString(", ") { it.item.subscription.title }.take(120),
                                onClick = { onPlayPodcasts(podcastPlan.set.map { it.item }, "Dojazd ${plan.targetMinutes} min") }
                            )
                        }
                        if (plan.books.isEmpty() && plan.albums.isEmpty() && (podcastPlan == null || podcastPlan.isEmpty)) {
                            Text(
                                text = "Brak dopasowań dla ${plan.targetMinutes} min. Spróbuj wybrać inny czas trasy.",
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        plan.books.forEach { match ->
                            Surface(
                                onClick = { onPlayBook(match.book) },
                                shape = AppShapes.medium,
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
                                        cornerRadius = Corners.small,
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
                                shape = AppShapes.medium,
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
                                        cornerRadius = Corners.small,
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

@Composable
private fun CommutePodcastRow(cover: String, title: String, subtitle: String, onClick: () -> Unit) {
    Surface(
        onClick = onClick,
        shape = AppShapes.medium,
        color = MaterialTheme.colorScheme.surfaceContainerHigh,
        modifier = Modifier.fillMaxWidth()
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 9.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            CoverArtworkBox(
                artworkPathOrUrl = cover,
                fallbackLabel = title,
                fallbackIcon = Icons.Rounded.Podcasts,
                cornerRadius = Corners.small,
                modifier = Modifier.size(40.dp)
            )
            Column(modifier = Modifier.weight(1f)) {
                Text(text = title, style = MaterialTheme.typography.labelLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.primary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            Icon(Icons.Rounded.PlayArrow, contentDescription = "Odtwórz", tint = MaterialTheme.colorScheme.primary)
        }
    }
}

@Composable
internal fun SonoraPillSearchBar(
    query: String,
    onQueryChange: (String) -> Unit,
    placeholder: String,
    modifier: Modifier = Modifier
) {
    val isDark = MaterialTheme.colorScheme.background.luminance() < 0.5f
    Surface(
        shape = AppShapes.pill,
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
                // State-based field, kept in step with the hoisted query both ways (typing and the clear button).
                val fieldState = rememberTextFieldState(query)
                val latestQuery by rememberUpdatedState(query)
                val latestOnChange by rememberUpdatedState(onQueryChange)
                LaunchedEffect(fieldState) {
                    snapshotFlow { fieldState.text.toString() }.collect { if (it != latestQuery) latestOnChange(it) }
                }
                LaunchedEffect(query) {
                    if (fieldState.text.toString() != query) fieldState.setTextAndPlaceCursorAtEnd(query)
                }
                BasicTextField(
                    state = fieldState,
                    lineLimits = TextFieldLineLimits.SingleLine,
                    textStyle = MaterialTheme.typography.bodyLarge.copy(
                        color = MaterialTheme.colorScheme.onSurface
                    ),
                    cursorBrush = SolidColor(MaterialTheme.colorScheme.primary),
                    modifier = Modifier.fillMaxWidth()
                )
            }
            if (query.isNotEmpty()) {
                IconButton(onClick = { onQueryChange("") }, modifier = Modifier.size(48.dp)) {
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
internal fun RadioToHiFiBridgeBanner(
    match: RadioLibraryMatch,
    onPlayHiFi: () -> Unit
) {
    Surface(
        onClick = onPlayHiFi,
        shape = AppShapes.large,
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
                shape = AppShapes.small,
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
internal fun EmptyLibraryCard(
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
internal fun EmptyFilterNotice(message: String) {
    Surface(shape = AppShapes.large, color = MaterialTheme.colorScheme.surfaceContainer, modifier = Modifier.fillMaxWidth()) {
        Text(text = message, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(18.dp))
    }
}
