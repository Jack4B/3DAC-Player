package pl.radiodrive.app.ui.screens

import android.content.res.Configuration
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.PlaylistAdd
import androidx.compose.material.icons.automirrored.rounded.PlaylistPlay
import androidx.compose.material.icons.automirrored.rounded.QueueMusic
import androidx.compose.material.icons.rounded.Album
import androidx.compose.material.icons.rounded.DeleteForever
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.ExpandLess
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.material.icons.rounded.FavoriteBorder
import androidx.compose.material.icons.rounded.ImageSearch
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.Lyrics
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.PhotoLibrary
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Schedule
import androidx.compose.material.icons.rounded.Shuffle
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex
import coil3.compose.AsyncImage
import java.io.File
import pl.radiodrive.app.data.AlbumRichInfo
import pl.radiodrive.app.model.OfflineGroup
import pl.radiodrive.app.model.OfflineTrack
import pl.radiodrive.app.model.PlaybackSource
import pl.radiodrive.app.model.PlayerUiState
import pl.radiodrive.app.ui.components.AnimatedAudioBars
import pl.radiodrive.app.ui.components.CoverArtworkBox
import pl.radiodrive.app.ui.components.MediaCoverTileCard
import pl.radiodrive.app.ui.components.heroFade
import pl.radiodrive.app.ui.components.heroTarget
import pl.radiodrive.app.ui.components.rememberExpandedSheetState
import pl.radiodrive.app.ui.theme.AppShapes
import pl.radiodrive.app.ui.theme.Corners
import pl.radiodrive.app.util.TimeFormatters
import pl.radiodrive.app.util.plural
import pl.radiodrive.app.util.stableKeys

/**
 * Full-screen Apple Music / Tidal-inspired Album & Artist Detail View.
 * Features blurred glass cover hero, total duration & release metadata,
 * online Wikipedia / iTunes album info card, numbered tracklist with exact durations,
 * live playing visualizer, and 1-tap lyrics lookup per track.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun AlbumDetailScreen(
    group: OfflineGroup,
    albumInfo: AlbumRichInfo?,
    isLoadingInfo: Boolean,
    state: PlayerUiState,
    onBack: () -> Unit,
    onPlayTrack: (Int) -> Unit,
    onShufflePlay: () -> Unit,
    onToggleFavoriteTrack: (String) -> Unit,
    onOpenTrackLyrics: (OfflineTrack) -> Unit,
    onOpenSubGroup: (OfflineGroup) -> Unit = {},
    onPlaySubGroup: (OfflineGroup) -> Unit = {},
    onOpenAlbumOptions: (OfflineGroup) -> Unit = {},
    onDeleteTrack: (OfflineTrack) -> Unit = {},
    onPlayTracksNext: (List<OfflineTrack>) -> Unit = {},
    onAddTracksToQueue: (List<OfflineTrack>) -> Unit = {},
    onDeleteGroup: (OfflineGroup) -> Unit = {},
    onExpandPlayer: () -> Unit
) {
    val bgColor = MaterialTheme.colorScheme.background
    val isDark = bgColor.luminance() < 0.5f
    val isLandscape = LocalConfiguration.current.orientation == Configuration.ORIENTATION_LANDSCAPE
    val hasArt = group.artworkPath.isNotBlank() && (
        group.artworkPath.startsWith("http") || File(group.artworkPath).exists()
    )
    val trackKeys = remember(group.tracks) { group.tracks.stableKeys { it.uriString } }
    var expandFullBio by remember(group.id) { mutableStateOf(false) }

    val totalDurationMs = remember(group.tracks) {
        group.tracks.sumOf { it.durationMs.coerceAtLeast(0L) }
    }
    val avgDurationMs = remember(group.tracks, totalDurationMs) {
        if (group.tracks.isEmpty()) 0L else totalDurationMs / group.tracks.size
    }
    val artistDisplay = albumInfo?.artist?.ifBlank { null }
        ?: group.tracks.map { it.artist }.filter { it.isNotBlank() }.distinct().take(2).joinToString(", ")
            .ifBlank { "Nieznany wykonawca" }

    Surface(color = bgColor, modifier = Modifier.fillMaxSize()) {
        Box(modifier = Modifier.fillMaxSize()) {
            // Ambient blurred top backdrop
            if (hasArt) {
                val model: Any = if (group.artworkPath.startsWith("http")) group.artworkPath else File(group.artworkPath)
                AsyncImage(
                    model = model,
                    contentDescription = null,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(380.dp)
                        .blur(36.dp)
                        .alpha(if (isDark) 0.34f else 0.22f)
                )
            }
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(400.dp)
                    .background(
                        Brush.verticalGradient(
                            listOf(
                                bgColor.copy(alpha = 0.25f),
                                bgColor.copy(alpha = 0.78f),
                                bgColor
                            )
                        )
                    )
            )

            val topBarContent: @Composable () -> Unit = {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Surface(
                        onClick = onBack,
                        shape = CircleShape,
                        color = if (isDark) Color.White.copy(alpha = 0.12f)
                        else MaterialTheme.colorScheme.surface.copy(alpha = 0.85f),
                        border = BorderStroke(1.dp, Color.White.copy(alpha = if (isDark) 0.18f else 0.6f)),
                        modifier = Modifier.size(40.dp)
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(
                                imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                                contentDescription = "Wróć"
                            )
                        }
                    }

                    Row(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        if (state.liveTitle.isNotBlank()) {
                            Surface(
                                onClick = onExpandPlayer,
                                shape = AppShapes.pill,
                                color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.9f),
                                border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.4f))
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    AnimatedAudioBars(
                                        isPlaying = state.isPlaying,
                                        color = MaterialTheme.colorScheme.onPrimaryContainer,
                                        maxHeight = 12.dp
                                    )
                                    Text(
                                        text = state.liveTitle.take(16),
                                        style = MaterialTheme.typography.labelMedium,
                                        color = MaterialTheme.colorScheme.onPrimaryContainer,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                            }
                        }

                        Surface(
                            onClick = { onOpenAlbumOptions(group) },
                            shape = CircleShape,
                            color = if (isDark) Color.White.copy(alpha = 0.12f)
                            else MaterialTheme.colorScheme.surface.copy(alpha = 0.85f),
                            border = BorderStroke(1.dp, Color.White.copy(alpha = if (isDark) 0.18f else 0.6f)),
                            modifier = Modifier.size(40.dp)
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                Icon(
                                    imageVector = Icons.Rounded.MoreVert,
                                    contentDescription = "Opcje albumu i okładki"
                                )
                            }
                        }
                    }
                }
            }

            val heroContent: @Composable () -> Unit = {
                val coverDp = if (isLandscape) 136.dp else 204.dp
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 4.dp)
                ) {
                    Box(
                        modifier = Modifier
                            // on its way from the library it passes over the texts below
                            .zIndex(1f)
                            .size(coverDp)
                            .heroTarget(if (isLandscape) Corners.large else Corners.extraLarge)
                            .clip((if (isLandscape) AppShapes.large else AppShapes.extraLarge))
                            .border(
                                1.5.dp,
                                Brush.linearGradient(
                                    listOf(
                                        Color.White.copy(alpha = if (isDark) 0.32f else 0.9f),
                                        MaterialTheme.colorScheme.primary.copy(alpha = 0.35f),
                                        Color.White.copy(alpha = 0.08f)
                                    )
                                ),
                                (if (isLandscape) AppShapes.large else AppShapes.extraLarge)
                            )
                            .clickable { onOpenAlbumOptions(group) }
                    ) {
                        CoverArtworkBox(
                            artworkPathOrUrl = group.artworkPath,
                            fallbackLabel = group.title,
                            fallbackIcon = Icons.Rounded.Album,
                            cornerRadius = if (isLandscape) Corners.large else Corners.extraLarge,
                            modifier = Modifier.fillMaxSize()
                        )
                    }

                    Column(Modifier.fillMaxWidth().heroFade(), horizontalAlignment = Alignment.CenterHorizontally) {
                    Spacer(modifier = Modifier.height(if (isLandscape) 10.dp else 14.dp))

                    Text(
                        text = group.title,
                        style = if (isLandscape) MaterialTheme.typography.titleLarge else MaterialTheme.typography.headlineMedium,
                        fontWeight = FontWeight.Bold,
                        textAlign = TextAlign.Center,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                    Spacer(modifier = Modifier.height(3.dp))
                    Text(
                        text = artistDisplay,
                        style = if (isLandscape) MaterialTheme.typography.titleSmall else MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.primary,
                        textAlign = TextAlign.Center,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )

                    Spacer(modifier = Modifier.height(8.dp))

                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(6.dp, Alignment.CenterHorizontally),
                        verticalArrangement = Arrangement.spacedBy(5.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        if (group.isCollection) {
                            val n = group.subGroups.size
                            val plural = when {
                                n == 1 -> "płyta"
                                n % 10 in 2..4 && n % 100 !in 12..14 -> "płyty"
                                else -> "płyt"
                            }
                            MetaBadge("$n $plural / roczników", highlight = true)
                        }
                        MetaBadge(plural(group.trackCount, "utwór", "utwory", "utworów"))
                        if (totalDurationMs > 0L) {
                            MetaBadge("Czas: ${TimeFormatters.formatRemainingHms(totalDurationMs)}")
                        }
                        albumInfo?.releaseYear?.takeIf { it.isNotBlank() }?.let { MetaBadge(it) }
                        albumInfo?.genre?.takeIf { it.isNotBlank() }?.let { MetaBadge(it) }
                        albumInfo?.formatsSummary?.takeIf { it.isNotBlank() }?.let { MetaBadge(it, highlight = !group.isCollection) }
                    }

                    Spacer(modifier = Modifier.height(if (isLandscape) 10.dp else 14.dp))

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Button(
                            onClick = { onPlayTrack(0) },
                            shape = AppShapes.medium,
                            contentPadding = PaddingValues(horizontal = 10.dp),
                            modifier = Modifier
                                .weight(1f)
                                .height(if (isLandscape) 44.dp else 50.dp)
                        ) {
                            Icon(Icons.Rounded.PlayArrow, contentDescription = null)
                            Spacer(modifier = Modifier.width(5.dp))
                            Text(
                                text = if (group.isCollection) "Odtwórz serię" else "Odtwórz",
                                style = MaterialTheme.typography.labelLarge,
                                maxLines = 1,
                                softWrap = false,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                        FilledTonalButton(
                            onClick = onShufflePlay,
                            shape = AppShapes.medium,
                            contentPadding = PaddingValues(horizontal = 10.dp),
                            modifier = Modifier
                                .weight(0.75f)
                                .height(if (isLandscape) 44.dp else 50.dp)
                        ) {
                            Icon(Icons.Rounded.Shuffle, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(modifier = Modifier.width(5.dp))
                            Text("Losowo", style = MaterialTheme.typography.labelLarge, maxLines = 1, softWrap = false)
                        }
                    }
                    }
                }
            }

            val infoCardContent: @Composable () -> Unit = {
                Surface(
                    shape = AppShapes.large,
                    color = if (isDark) MaterialTheme.colorScheme.surfaceContainer.copy(alpha = 0.85f)
                    else MaterialTheme.colorScheme.surfaceContainer,
                    border = BorderStroke(
                        1.dp,
                        if (isDark) Color.White.copy(alpha = 0.12f)
                        else MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.7f)
                    ),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { expandFullBio = !expandFullBio }
                            .padding(13.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.Info,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.size(18.dp)
                                )
                                Text("Informacje o płycie", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                            }
                            if (isLoadingInfo) {
                                CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp)
                            } else {
                                Icon(
                                    imageVector = if (expandFullBio) Icons.Rounded.ExpandLess else Icons.Rounded.ExpandMore,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }

                        if (!albumInfo?.summary.isNullOrBlank()) {
                            Text(
                                text = albumInfo.summary,
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = if (expandFullBio) 14 else 3,
                                overflow = TextOverflow.Ellipsis
                            )
                        } else if (!isLoadingInfo) {
                            Text(
                                text = buildString {
                                    append(plural(group.trackCount, "utwór", "utwory", "utworów"))
                                    if (totalDurationMs > 0L) {
                                        append(" · łączny czas ${TimeFormatters.formatRemainingHms(totalDurationMs)}")
                                    }
                                    if (avgDurationMs > 0L) {
                                        append(" (śr. ${TimeFormatters.formatTimestamp(avgDurationMs)} / utwór)")
                                    }
                                },
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }

                        AnimatedVisibility(visible = expandFullBio) {
                            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                if (avgDurationMs > 0L) {
                                    Text(
                                        text = "Średnia długość utworu: ${TimeFormatters.formatTimestamp(avgDurationMs)}",
                                        style = MaterialTheme.typography.labelMedium,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                                albumInfo?.folderSummary?.takeIf { it.isNotBlank() }?.let {
                                    Text(
                                        text = "Katalog: $it",
                                        style = MaterialTheme.typography.labelMedium,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                                albumInfo?.labelOrCopyright?.takeIf { it.isNotBlank() }?.let {
                                    Text(
                                        text = "Wydanie: $it",
                                        style = MaterialTheme.typography.labelMedium,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                                albumInfo?.wikiSourceLabel?.takeIf { it.isNotBlank() }?.let {
                                    Text(
                                        text = "Źródło opisu: $it",
                                        style = MaterialTheme.typography.labelMedium,
                                        color = MaterialTheme.colorScheme.primary
                                    )
                                }
                            }
                        }
                    }
                }
            }

            val addListContent: LazyListScope.(Int) -> Unit = { subCols ->
                item(key = "tracks_header") {
                    Row(
                        modifier = Modifier
                            .heroFade()
                            .fillMaxWidth()
                            .padding(horizontal = 4.dp, vertical = 2.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = if (group.isCollection) "Albumy i roczniki (${group.subGroups.size})" else "Lista utworów",
                            style = MaterialTheme.typography.labelLarge,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        if (totalDurationMs > 0L) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(4.dp)
                            ) {
                                Icon(
                                    Icons.Rounded.Schedule,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.size(14.dp)
                                )
                                Text(
                                    text = TimeFormatters.formatTimestamp(totalDurationMs),
                                    style = MaterialTheme.typography.labelMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                    }
                }

                if (group.isCollection) {
                    val subRows = group.subGroups.chunked(subCols)
                    itemsIndexed(subRows, key = { idx, _ -> "sub_row_${subCols}_$idx" }) { _, rowItems ->
                        Row(
                            modifier = Modifier.heroFade().fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(if (subCols >= 3) 10.dp else 12.dp)
                        ) {
                            for (sub in rowItems) {
                                val subDurMs = sub.tracks.sumOf { it.durationMs.coerceAtLeast(0L) }
                                val subBadge = if (subDurMs > 0L) {
                                    "${sub.trackCount} · ${TimeFormatters.formatCompactRemaining(subDurMs)}"
                                } else "${sub.trackCount} utw."
                                val isSubActive = state.activeSource == PlaybackSource.OFFLINE &&
                                    state.currentTrack?.uriString?.let { cur -> sub.tracks.any { it.uriString == cur } } == true
                                MediaCoverTileCard(
                                    title = sub.title,
                                    subtitle = sub.subtitle,
                                    artworkPath = sub.artworkPath,
                                    isActive = isSubActive,
                                    isPlaying = state.isPlaying,
                                    compact = subCols >= 3,
                                    badgeText = subBadge,
                                    onCardClick = { onOpenSubGroup(sub) },
                                    onLongClick = { onOpenAlbumOptions(sub) },
                                    onPlayClick = { onPlaySubGroup(sub) },
                                    modifier = Modifier.weight(1f)
                                )
                            }
                            repeat(subCols - rowItems.size) { Spacer(modifier = Modifier.weight(1f)) }
                        }
                    }
                } else {
                    itemsIndexed(group.tracks, key = { idx, _ -> trackKeys[idx] }) { idx, track ->
                        val isCurrent = state.activeSource == PlaybackSource.OFFLINE &&
                            state.currentTrack?.uriString == track.uriString

                        TrackSwipe(
                            onPlayNext = { onPlayTracksNext(listOf(track)) },
                            onAddToQueue = { onAddTracksToQueue(listOf(track)) },
                            modifier = Modifier.animateItem().heroFade()
                        ) { row ->
                            Surface(
                                onClick = { onPlayTrack(idx) },
                                shape = AppShapes.medium,
                                color = if (isCurrent) MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.6f)
                                else MaterialTheme.colorScheme.surfaceContainer,
                                border = if (isCurrent) BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.45f)) else null,
                                modifier = row.fillMaxWidth()
                            ) {
                                Row(
                                    modifier = Modifier.padding(start = 14.dp, end = 6.dp, top = 10.dp, bottom = 10.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                                ) {
                                    Box(
                                        modifier = Modifier.width(28.dp),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        if (isCurrent) {
                                            AnimatedAudioBars(
                                                isPlaying = state.isPlaying,
                                                color = MaterialTheme.colorScheme.primary,
                                                maxHeight = 14.dp
                                            )
                                        } else {
                                            Text(
                                                text = (if (track.trackNumber > 0) track.trackNumber else idx + 1).toString(),
                                                style = MaterialTheme.typography.labelLarge,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant
                                            )
                                        }
                                    }

                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            text = track.title,
                                            style = MaterialTheme.typography.titleMedium,
                                            fontWeight = if (isCurrent) FontWeight.Bold else FontWeight.SemiBold,
                                            color = if (isCurrent) MaterialTheme.colorScheme.primary
                                            else MaterialTheme.colorScheme.onSurface,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                        Text(
                                            text = listOf(
                                                track.artist,
                                                track.fileName.substringAfterLast('.', "").uppercase()
                                                    .takeIf { it.length in 2..5 }.orEmpty()
                                            ).filter { it.isNotBlank() }.joinToString(" · "),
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

                                    val isFav = track.uriString in state.settings.favoriteTrackUris
                                    IconButton(
                                        onClick = { onToggleFavoriteTrack(track.uriString) },
                                        modifier = Modifier.size(48.dp)
                                    ) {
                                        Icon(
                                            imageVector = if (isFav) Icons.Rounded.Favorite else Icons.Rounded.FavoriteBorder,
                                            contentDescription = "Ulubiony",
                                            tint = if (isFav) MaterialTheme.colorScheme.primary
                                            else MaterialTheme.colorScheme.onSurfaceVariant,
                                            modifier = Modifier.size(18.dp)
                                        )
                                    }

                                    IconButton(
                                        onClick = { onOpenTrackLyrics(track) },
                                        modifier = Modifier.size(48.dp)
                                    ) {
                                        Icon(
                                            imageVector = Icons.Rounded.Lyrics,
                                            contentDescription = "Tekst utworu",
                                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                            modifier = Modifier.size(18.dp)
                                        )
                                    }

                                    var showTrackMenu by remember(track.uriString) { mutableStateOf(false) }
                                    Box {
                                        IconButton(
                                            onClick = { showTrackMenu = true },
                                            modifier = Modifier.size(48.dp)
                                        ) {
                                            Icon(
                                                imageVector = Icons.Rounded.MoreVert,
                                                contentDescription = "Więcej opcji utworu",
                                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                                modifier = Modifier.size(18.dp)
                                            )
                                        }
                                        TrackActionsMenu(
                                            expanded = showTrackMenu,
                                            onDismiss = { showTrackMenu = false },
                                            onPlayNext = { onPlayTracksNext(listOf(track)) },
                                            onAddToQueue = { onAddTracksToQueue(listOf(track)) },
                                            onDelete = { onDeleteTrack(track) },
                                            tracksForPlaylist = listOf(track)
                                        )
                                    }
                                }
                            }
                        }
                    }
                    item(key = "tracks_swipe_hint") { TrackSwipeHint() }
                }
            }

            if (isLandscape) {
                Row(
                    modifier = Modifier
                        .fillMaxSize()
                        .statusBarsPadding()
                        .navigationBarsPadding()
                        .displayCutoutPadding()
                        .padding(horizontal = 14.dp, vertical = 6.dp),
                    horizontalArrangement = Arrangement.spacedBy(16.dp)
                ) {
                    Column(
                        modifier = Modifier
                            .weight(0.38f)
                            .fillMaxHeight()
                            .verticalScroll(rememberScrollState()),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        topBarContent()
                        heroContent()
                        infoCardContent()
                        Spacer(modifier = Modifier.height(8.dp))
                    }

                    LazyColumn(
                        modifier = Modifier
                            .weight(0.62f)
                            .fillMaxHeight(),
                        contentPadding = PaddingValues(top = 4.dp, bottom = 20.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        addListContent(3)
                    }
                }
            } else {
                LazyColumn(
                    modifier = Modifier
                        .fillMaxSize()
                        .statusBarsPadding()
                        .navigationBarsPadding(),
                    contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 28.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    item(key = "top_bar") { Box(Modifier.heroFade()) { topBarContent() } }
                    item(key = "album_hero") { Box(Modifier.zIndex(1f)) { heroContent() } }
                    item(key = "album_info_card") { Box(Modifier.heroFade()) { infoCardContent() } }
                    addListContent(2)
                }
            }
        }
    }
}

@Composable
private fun MetaBadge(text: String, highlight: Boolean = false) {
    val isDark = MaterialTheme.colorScheme.background.luminance() < 0.5f
    Surface(
        shape = AppShapes.pill,
        color = if (highlight) MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.85f)
        else if (isDark) Color.White.copy(alpha = 0.08f)
        else MaterialTheme.colorScheme.surfaceContainerHigh,
        border = BorderStroke(
            1.dp,
            if (highlight) MaterialTheme.colorScheme.primary.copy(alpha = 0.4f)
            else Color.White.copy(alpha = if (isDark) 0.12f else 0.5f)
        )
    ) {
        Text(
            text = text,
            style = MaterialTheme.typography.labelMedium,
            color = if (highlight) MaterialTheme.colorScheme.onPrimaryContainer
            else MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
        )
    }
}

/**
 * Context menu for any Music Album / Artist group (long-press tile or tap cover / ⋮ in AlbumDetailScreen):
 * Online Cover Search + Crop, Gallery Cover Picker, Clear Wrong Cover, and Delete Album.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AlbumOptionsSheet(
    group: OfflineGroup,
    onDismiss: () -> Unit,
    onSearchCoverOnline: () -> Unit,
    onPickCoverGallery: () -> Unit,
    onClearCover: () -> Unit,
    onDeleteGroup: () -> Unit,
    onPlayNext: (() -> Unit)? = null,
    onAddToQueue: (() -> Unit)? = null
) {
    val sheetState = rememberExpandedSheetState()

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
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Row(
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.padding(bottom = 6.dp)
            ) {
                CoverArtworkBox(
                    artworkPathOrUrl = group.artworkPath,
                    fallbackLabel = group.title,
                    fallbackIcon = Icons.Rounded.Album,
                    cornerRadius = Corners.medium,
                    modifier = Modifier.size(56.dp)
                )
                Column(modifier = Modifier.weight(1f)) {
                    Text(group.title, style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text(
                        text = "${group.subtitle} · ${group.trackCount} utw.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }

            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)

            if (onPlayNext != null) {
                AlbumMenuActionRow(
                    icon = Icons.AutoMirrored.Rounded.PlaylistPlay,
                    title = "Zagraj następną",
                    subtitle = "Wstaw całą płytę zaraz po bieżącym utworze",
                    onClick = {
                        onDismiss()
                        onPlayNext()
                    }
                )
            }
            if (onAddToQueue != null) {
                AlbumMenuActionRow(
                    icon = Icons.AutoMirrored.Rounded.QueueMusic,
                    title = "Dodaj płytę do kolejki",
                    subtitle = "Na koniec aktualnie granej listy",
                    onClick = {
                        onDismiss()
                        onAddToQueue()
                    }
                )
            }
            val playlistPicker = LocalPlaylistPicker.current
            if (playlistPicker != null && group.tracks.isNotEmpty()) {
                AlbumMenuActionRow(
                    icon = Icons.AutoMirrored.Rounded.PlaylistAdd,
                    title = "Dodaj płytę do playlisty",
                    subtitle = "${group.tracks.size} utw. do nowej lub istniejącej playlisty",
                    onClick = {
                        onDismiss()
                        playlistPicker(group.tracks)
                    }
                )
            }

            AlbumMenuActionRow(
                icon = Icons.Rounded.ImageSearch,
                title = "Pobierz okładkę płyty z sieci (wyszukaj i przytnij)",
                subtitle = "iTunes HD, Obrazy HD i Google Grafika + kadrowanie 1:1",
                onClick = {
                    onDismiss()
                    onSearchCoverOnline()
                }
            )
            AlbumMenuActionRow(
                icon = Icons.Rounded.PhotoLibrary,
                title = "Wybierz okładkę płyty z galerii telefonu",
                subtitle = "Przytnij własny obraz do kwadratu 1:1",
                onClick = {
                    onDismiss()
                    onPickCoverGallery()
                }
            )
            if (group.artworkPath.isNotBlank()) {
                AlbumMenuActionRow(
                    icon = Icons.Rounded.DeleteOutline,
                    title = "Wyczyść błędną okładkę tej płyty",
                    subtitle = "Usuwa przypisaną okładkę ze wszystkich utworów tego albumu",
                    onClick = {
                        onClearCover()
                        onDismiss()
                    }
                )
            }
            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))
            AlbumMenuActionRow(
                icon = Icons.Rounded.DeleteForever,
                title = "Usuń album (z biblioteki lub z telefonu)",
                subtitle = "Pozwala ukryć w aplikacji albo skasować pliki źródłowe (${group.trackCount} utw.)",
                isDestructive = true,
                onClick = {
                    onDismiss()
                    onDeleteGroup()
                }
            )
            Spacer(modifier = Modifier.height(10.dp))
        }
    }
}

@Composable
private fun AlbumMenuActionRow(
    icon: ImageVector,
    title: String,
    subtitle: String,
    isDestructive: Boolean = false,
    onClick: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(AppShapes.medium)
            .clickable(onClick = onClick)
            .padding(horizontal = 10.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        Icon(
            icon,
            contentDescription = null,
            tint = if (isDestructive) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.primary
        )
        Column(modifier = Modifier.weight(1f)) {
            Text(
                title,
                style = MaterialTheme.typography.titleMedium,
                color = if (isDestructive) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurface
            )
            Text(subtitle, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}
