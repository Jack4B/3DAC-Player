package pl.radiodrive.app.ui.screens

import android.content.res.Configuration
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.MenuBook
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Album
import androidx.compose.material.icons.rounded.ArrowDownward
import androidx.compose.material.icons.rounded.ArrowUpward
import androidx.compose.material.icons.rounded.BookmarkAdd
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.DarkMode
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.FastForward
import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.material.icons.rounded.Folder
import androidx.compose.material.icons.rounded.Forward30
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Radio
import androidx.compose.material.icons.rounded.RestartAlt
import androidx.compose.material.icons.rounded.SkipNext
import androidx.compose.material.icons.rounded.SkipPrevious
import androidx.compose.material.icons.rounded.WbSunny
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.blur
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil3.compose.AsyncImage
import java.io.File
import kotlinx.coroutines.delay
import pl.radiodrive.app.data.OfflineLibraryOrganizer
import pl.radiodrive.app.data.PodcastCodec
import pl.radiodrive.app.model.Audiobook
import pl.radiodrive.app.model.CarTileItem
import pl.radiodrive.app.model.CarTileType
import pl.radiodrive.app.model.OfflineFolder
import pl.radiodrive.app.model.OfflineGroup
import pl.radiodrive.app.model.OfflineSortOrder
import pl.radiodrive.app.model.PlaybackSource
import pl.radiodrive.app.model.PlayerUiState
import pl.radiodrive.app.model.RadioStation
import pl.radiodrive.app.ui.components.AnimatedAudioBars
import pl.radiodrive.app.ui.components.Back15Icon
import pl.radiodrive.app.ui.components.CoverArtworkBox
import pl.radiodrive.app.ui.components.LocalPlaybackPositionMs
import pl.radiodrive.app.ui.components.rememberExpandedSheetState
import pl.radiodrive.app.ui.theme.AppShapes
import pl.radiodrive.app.ui.theme.Corners
import pl.radiodrive.app.ui.theme.NightColors
import pl.radiodrive.app.util.TimeFormatters
import pl.radiodrive.app.util.stableKeys

@Composable
fun CarModeScreen(
    state: PlayerUiState,
    feedbackMessage: String?,
    onConsumeFeedback: () -> Unit,
    onExitCarMode: () -> Unit,
    onToggleNightDimmer: (Boolean) -> Unit,
    onSaveCarTiles: (List<CarTileItem>) -> Unit,
    onTogglePlayPause: () -> Unit,
    onSkipNext: () -> Unit,
    onSkipPrevious: () -> Unit,
    onSeekDelta: (Long) -> Unit,
    onPlayStation: (RadioStation) -> Unit,
    onPlayFolder: (OfflineFolder) -> Unit,
    onPlayAlbum: (OfflineGroup) -> Unit,
    onPlayFavoritesMusic: () -> Unit,
    onPlayAudiobook: (Audiobook) -> Unit,
    onQuickBookmark: () -> Unit,
    onSaveRadioTrackRadar: () -> Unit,
    onTriggerManualAdSkip: () -> Unit,
    onCancelAdSkip: () -> Unit
) {
    val livePositionMs = LocalPlaybackPositionMs.current.value
    val isAdBusy = state.adGuard.isStrippingPreRoll || state.adGuard.isSkippingAd
    val isBook = state.activeSource == PlaybackSource.AUDIOBOOK
    val isRadio = state.activeSource == PlaybackSource.RADIO
    val isEpisode = state.activeSource == PlaybackSource.OFFLINE && PodcastCodec.isEpisode(state.currentTrack)
    val seeks = isBook || isEpisode
    val nightDimmer = state.settings.carNightDimmer

    var showTilesEditor by remember { mutableStateOf(false) }

    val allAlbums = remember(state.offlineFolders) {
        OfflineLibraryOrganizer.groupByAlbums(
            OfflineLibraryOrganizer.allTracks(state.offlineFolders),
            OfflineSortOrder.NAME_ASC
        )
    }

    // Build effective Car Tiles: either user's custom edited pinboard or smart defaults
    val effectiveTiles = remember(state.settings.carTiles, state.stations, state.audiobooks, state.offlineFolders) {
        if (state.settings.carTiles.isNotEmpty()) {
            state.settings.carTiles
        } else {
            buildDefaultCarTiles(state)
        }
    }

    // Show brief car-safe confirmation toast banner (e.g. "Zapisano utwór z radia")
    var bannerText by remember { mutableStateOf<String?>(null) }
    LaunchedEffect(feedbackMessage) {
        if (!feedbackMessage.isNullOrBlank()) {
            bannerText = feedbackMessage
            delay(2500L)
            bannerText = null
            onConsumeFeedback()
        }
    }

    val hasValidBgArt = !nightDimmer && state.liveArtworkPath.isNotBlank() && (
        state.liveArtworkPath.startsWith("http") || File(state.liveArtworkPath).exists()
    )

    // Night Dimmer uses aviation-style pure AMOLED black + warm amber-red zero-glare palette
    val bgColor = if (nightDimmer) NightColors.background else MaterialTheme.colorScheme.background
    val cardColor = if (nightDimmer) NightColors.card else MaterialTheme.colorScheme.surfaceContainer.copy(alpha = 0.88f)
    val accentColor = if (nightDimmer) NightColors.accent else MaterialTheme.colorScheme.primary
    val onAccentColor = if (nightDimmer) NightColors.onAccent else MaterialTheme.colorScheme.onPrimary
    val mainTextColor = if (nightDimmer) NightColors.text else MaterialTheme.colorScheme.onSurface
    val subTextColor = if (nightDimmer) NightColors.textDim else MaterialTheme.colorScheme.onSurfaceVariant

    Surface(
        color = bgColor,
        modifier = Modifier.fillMaxSize()
    ) {
        Box(modifier = Modifier.fillMaxSize()) {
            if (hasValidBgArt) {
                val model: Any = if (state.liveArtworkPath.startsWith("http")) {
                    state.liveArtworkPath
                } else File(state.liveArtworkPath)
                AsyncImage(
                    model = model,
                    contentDescription = null,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier
                        .fillMaxSize()
                        .blur(32.dp)
                        .alpha(0.24f)
                )
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(
                            Brush.verticalGradient(
                                colors = listOf(
                                    bgColor.copy(alpha = 0.55f),
                                    bgColor.copy(alpha = 0.82f),
                                    bgColor.copy(alpha = 0.96f)
                                )
                            )
                        )
                )
            }

            val isLandscape = LocalConfiguration.current.orientation == Configuration.ORIENTATION_LANDSCAPE

            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .statusBarsPadding()
                    .navigationBarsPadding()
                    .displayCutoutPadding()
                    .padding(horizontal = if (isLandscape) 14.dp else 18.dp, vertical = if (isLandscape) 6.dp else 12.dp),
                verticalArrangement = Arrangement.SpaceBetween
            ) {
                // ==================== 1. COCKPIT TOP BAR (STATUS + EDIT TILES + NIGHT DIMMER + EXIT) ====================
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Box(modifier = Modifier.weight(1f), contentAlignment = Alignment.CenterStart) {
                        Surface(
                            shape = AppShapes.medium,
                            color = when {
                                isAdBusy -> MaterialTheme.colorScheme.tertiaryContainer
                                nightDimmer -> NightColors.button
                                else -> MaterialTheme.colorScheme.primaryContainer
                            },
                            border = if (nightDimmer) BorderStroke(1.dp, accentColor.copy(alpha = 0.4f)) else null,
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                AnimatedAudioBars(
                                    isPlaying = state.isPlaying && !state.isBuffering,
                                    color = if (nightDimmer) accentColor else MaterialTheme.colorScheme.onPrimaryContainer,
                                    maxHeight = 12.dp
                                )
                                Text(
                                    text = when {
                                        state.adGuard.isStrippingPreRoll -> "PRE-ROLL"
                                        state.adGuard.isSkippingAd -> "REKLAMA · ${formatSeconds(state.adGuard.secondsRemaining)}"
                                        isBook -> "AUTO · KSIĄŻKA"
                                        isRadio -> "AUTO · RADIO"
                                        isEpisode -> "AUTO · PODCAST"
                                        else -> "AUTO · MUZYKA"
                                    },
                                    style = MaterialTheme.typography.labelLarge,
                                    color = when {
                                        isAdBusy -> MaterialTheme.colorScheme.onTertiaryContainer
                                        nightDimmer -> mainTextColor
                                        else -> MaterialTheme.colorScheme.onPrimaryContainer
                                    },
                                    maxLines = 1,
                                    softWrap = false,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }
                    }

                    Row(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        // Night Dimmer (low-glare aviation night mode)
                        Surface(
                            onClick = { onToggleNightDimmer(!nightDimmer) },
                            shape = CircleShape,
                            color = if (nightDimmer) accentColor.copy(alpha = 0.25f) else MaterialTheme.colorScheme.surfaceContainerHigh,
                            border = if (nightDimmer) BorderStroke(1.dp, accentColor) else null,
                            modifier = Modifier.size(44.dp)
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                Icon(
                                    imageVector = if (nightDimmer) Icons.Rounded.WbSunny else Icons.Rounded.DarkMode,
                                    contentDescription = "Tryb nocny kokpitu",
                                    tint = if (nightDimmer) accentColor else MaterialTheme.colorScheme.onSurface
                                )
                            }
                        }

                        // Edit Car Tiles button
                        Surface(
                            onClick = { showTilesEditor = true },
                            shape = CircleShape,
                            color = if (nightDimmer) NightColors.button else MaterialTheme.colorScheme.surfaceContainerHigh,
                            border = if (nightDimmer) BorderStroke(1.dp, accentColor.copy(alpha = 0.4f)) else null,
                            modifier = Modifier.size(44.dp)
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                Icon(
                                    imageVector = Icons.Rounded.Edit,
                                    contentDescription = "Edytuj kafle",
                                    tint = mainTextColor
                                )
                            }
                        }

                        // Exit Car Mode
                        Surface(
                            onClick = onExitCarMode,
                            shape = AppShapes.medium,
                            color = if (nightDimmer) NightColors.button else MaterialTheme.colorScheme.secondaryContainer,
                            border = if (nightDimmer) BorderStroke(1.dp, accentColor.copy(alpha = 0.4f)) else null,
                            modifier = Modifier.height(44.dp)
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 12.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(4.dp)
                            ) {
                                Icon(Icons.Rounded.Close, contentDescription = null, tint = mainTextColor, modifier = Modifier.size(18.dp))
                                Text("Wyjdź", style = MaterialTheme.typography.labelLarge, color = mainTextColor)
                            }
                        }
                    }
                }

                AnimatedVisibility(visible = !bannerText.isNullOrBlank()) {
                    Surface(
                        shape = AppShapes.medium,
                        color = accentColor,
                        modifier = Modifier.fillMaxWidth().padding(top = 8.dp)
                    ) {
                        Text(
                            text = bannerText.orEmpty(),
                            style = MaterialTheme.typography.labelLarge,
                            color = onAccentColor,
                            modifier = Modifier.padding(horizontal = 16.dp, vertical = 10.dp)
                        )
                    }
                }

                val isTileActive: (CarTileItem) -> Boolean = { tile ->
                    when (tile.type) {
                        CarTileType.STATION -> isRadio && state.currentStation?.id == tile.targetId
                        CarTileType.AUDIOBOOK -> isBook && state.currentAudiobook?.id == tile.targetId
                        CarTileType.FOLDER -> state.activeSource == PlaybackSource.OFFLINE && state.currentFolder?.uriString == tile.targetId
                        CarTileType.ALBUM -> state.activeSource == PlaybackSource.OFFLINE && state.currentQueueTitle == tile.label
                        CarTileType.FAVORITES_MUSIC -> state.activeSource == PlaybackSource.OFFLINE && state.currentQueueTitle == "Ulubione utwory"
                    }
                }
                val onTileClick: (CarTileItem) -> Unit = { tile ->
                    when (tile.type) {
                        CarTileType.STATION -> state.stations.firstOrNull { it.id == tile.targetId }?.let(onPlayStation)
                        CarTileType.AUDIOBOOK -> state.audiobooks.firstOrNull { it.id == tile.targetId }?.let(onPlayAudiobook)
                        CarTileType.FOLDER -> state.offlineFolders.firstOrNull { it.uriString == tile.targetId }?.let(onPlayFolder)
                        CarTileType.ALBUM -> allAlbums.firstOrNull { it.id == tile.targetId || it.title == tile.label }?.let(onPlayAlbum)
                        CarTileType.FAVORITES_MUSIC -> onPlayFavoritesMusic()
                    }
                }

                // ==================== 2. GLANCEABLE NOW PLAYING STAGE ====================
                val nowPlayingCard: @Composable (Modifier) -> Unit = { cardModifier ->
                    Surface(
                        shape = (if (isLandscape) AppShapes.large else AppShapes.extraLarge),
                        color = cardColor,
                        border = if (nightDimmer) BorderStroke(1.dp, accentColor.copy(alpha = 0.28f)) else null,
                        modifier = cardModifier
                    ) {
                        BoxWithConstraints(
                            modifier = Modifier
                                .fillMaxSize()
                                .padding(horizontal = if (isLandscape) 14.dp else 20.dp, vertical = if (isLandscape) 10.dp else 14.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            val badgeText = when (state.activeSource) {
                                PlaybackSource.RADIO -> state.currentStation?.code ?: "357"
                                PlaybackSource.AUDIOBOOK -> {
                                    val rem = state.currentAudiobook?.let { b ->
                                        val before = b.chapters.take(state.currentChapterIndex).sumOf { it.durationMs.coerceAtLeast(0L) }
                                        (b.totalDurationMs - (before + livePositionMs)).coerceAtLeast(0L)
                                    } ?: 0L
                                    "ROZDZ. ${state.currentChapterIndex + 1} · ${TimeFormatters.formatTimestamp(livePositionMs)} · -${TimeFormatters.formatRemainingHms(rem, state.playbackSpeed)}"
                                }
                                PlaybackSource.OFFLINE -> state.currentQueueTitle.ifBlank { state.currentFolder?.displayName ?: "OFFLINE" }.uppercase()
                            }
                            val subtitleText = when {
                                state.adGuard.isStrippingPreRoll -> "Blokuję reklamę pre-roll z serwera..."
                                state.isBuffering -> "Łączenie ze strumieniem..."
                                else -> state.liveSubtitle
                            }

                            if (isLandscape) {
                                val artSize = minOf(maxHeight, maxWidth * 0.42f, 220.dp).coerceAtLeast(60.dp)
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(14.dp)
                                ) {
                                    Box(modifier = Modifier.alpha(if (nightDimmer) 0.55f else 1f)) {
                                        CoverArtworkBox(
                                            artworkPathOrUrl = state.liveArtworkPath,
                                            fallbackLabel = when (state.activeSource) {
                                                PlaybackSource.RADIO -> state.currentStation?.code ?: "357"
                                                PlaybackSource.AUDIOBOOK -> state.currentAudiobook?.title ?: "BOOK"
                                                PlaybackSource.OFFLINE -> state.currentQueueTitle.ifBlank { "FLAC" }
                                            },
                                            fallbackIcon = when (state.activeSource) {
                                                PlaybackSource.RADIO -> Icons.Rounded.Radio
                                                PlaybackSource.AUDIOBOOK -> Icons.AutoMirrored.Rounded.MenuBook
                                                PlaybackSource.OFFLINE -> Icons.Rounded.Album
                                            },
                                            cornerRadius = Corners.medium,
                                            brandColorHex = if (isRadio) state.currentStation?.brandColorHex else null,
                                            isLogoMode = isRadio,
                                            modifier = Modifier.size(artSize)
                                        )
                                    }
                                    Column(
                                        modifier = Modifier.weight(1f),
                                        verticalArrangement = Arrangement.Center
                                    ) {
                                        Text(
                                            text = badgeText,
                                            style = MaterialTheme.typography.labelMedium,
                                            color = accentColor,
                                            fontWeight = FontWeight.ExtraBold,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                        Spacer(modifier = Modifier.height(3.dp))
                                        Text(
                                            text = state.liveTitle.ifBlank { state.currentStation?.name ?: "3DAC Player" },
                                            style = MaterialTheme.typography.titleMedium,
                                            fontWeight = FontWeight.Bold,
                                            color = mainTextColor,
                                            maxLines = 2,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                        Spacer(modifier = Modifier.height(2.dp))
                                        Text(
                                            text = subtitleText,
                                            style = MaterialTheme.typography.bodyMedium,
                                            color = subTextColor,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    }
                                }
                            } else {
                                // the cover takes what the five lines of text leave
                                val textHeight = 150.dp * LocalDensity.current.fontScale
                                val artSize = minOf(maxHeight - textHeight, maxWidth, 360.dp).coerceAtLeast(64.dp)
                                Column(
                                    modifier = Modifier.fillMaxWidth(),
                                    verticalArrangement = Arrangement.Center,
                                    horizontalAlignment = Alignment.CenterHorizontally
                                ) {
                                    Box(modifier = Modifier.alpha(if (nightDimmer) 0.55f else 1f)) {
                                        CoverArtworkBox(
                                            artworkPathOrUrl = state.liveArtworkPath,
                                            fallbackLabel = when (state.activeSource) {
                                                PlaybackSource.RADIO -> state.currentStation?.code ?: "357"
                                                PlaybackSource.AUDIOBOOK -> state.currentAudiobook?.title ?: "BOOK"
                                                PlaybackSource.OFFLINE -> state.currentQueueTitle.ifBlank { "FLAC" }
                                            },
                                            fallbackIcon = when (state.activeSource) {
                                                PlaybackSource.RADIO -> Icons.Rounded.Radio
                                                PlaybackSource.AUDIOBOOK -> Icons.AutoMirrored.Rounded.MenuBook
                                                PlaybackSource.OFFLINE -> Icons.Rounded.Album
                                            },
                                            cornerRadius = Corners.large,
                                            brandColorHex = if (isRadio) state.currentStation?.brandColorHex else null,
                                            isLogoMode = isRadio,
                                            modifier = Modifier.size(artSize)
                                        )
                                    }

                                    Spacer(modifier = Modifier.height(10.dp))

                                    Text(
                                        text = badgeText,
                                        style = MaterialTheme.typography.labelLarge,
                                        color = accentColor,
                                        fontWeight = FontWeight.ExtraBold,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    Spacer(modifier = Modifier.height(4.dp))
                                    Text(
                                        text = state.liveTitle.ifBlank { state.currentStation?.name ?: "3DAC Player" },
                                        style = MaterialTheme.typography.titleLarge,
                                        color = mainTextColor,
                                        textAlign = TextAlign.Center,
                                        maxLines = 2,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    Spacer(modifier = Modifier.height(4.dp))
                                    Text(
                                        text = subtitleText,
                                        style = MaterialTheme.typography.bodyLarge,
                                        color = subTextColor,
                                        textAlign = TextAlign.Center,
                                        maxLines = 2,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                            }
                        }
                    }
                }

                // ==================== 3. OVERSIZED CAR TRANSPORT + CONTEXTUAL ACTIONS ====================
                val transportAndActions: @Composable () -> Unit = {
                    val mainTransportHeight = if (isLandscape) 66.dp else 82.dp
                    val secondaryActionHeight = if (isLandscape) 50.dp else 62.dp
                    Column(verticalArrangement = Arrangement.spacedBy(if (isLandscape) 8.dp else 10.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            FilledTonalButton(
                                onClick = { if (seeks) onSeekDelta(-15_000L) else onSkipPrevious() },
                                shape = AppShapes.large,
                                colors = ButtonDefaults.filledTonalButtonColors(
                                    containerColor = if (nightDimmer) NightColors.button else MaterialTheme.colorScheme.secondaryContainer,
                                    contentColor = mainTextColor
                                ),
                                modifier = Modifier.weight(1f).height(mainTransportHeight)
                            ) {
                                val iconSize = if (isLandscape) 30.dp else 36.dp
                                if (seeks) Back15Icon(Modifier.size(iconSize))
                                else Icon(Icons.Rounded.SkipPrevious, contentDescription = "Poprzedni", modifier = Modifier.size(iconSize))
                            }

                            Button(
                                onClick = onTogglePlayPause,
                                shape = AppShapes.large,
                                colors = ButtonDefaults.buttonColors(
                                    containerColor = accentColor,
                                    contentColor = onAccentColor
                                ),
                                modifier = Modifier.weight(1.7f).height(mainTransportHeight)
                            ) {
                                if (state.isBuffering || state.adGuard.isStrippingPreRoll) {
                                    CircularProgressIndicator(
                                        color = onAccentColor,
                                        strokeWidth = 3.dp,
                                        modifier = Modifier.size(if (isLandscape) 26.dp else 32.dp)
                                    )
                                } else {
                                    Icon(
                                        imageVector = if (state.isPlaying) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                                        contentDescription = if (state.isPlaying) "Pauza" else "Graj",
                                        modifier = Modifier.size(if (isLandscape) 36.dp else 44.dp)
                                    )
                                }
                            }

                            FilledTonalButton(
                                onClick = { if (seeks) onSeekDelta(30_000L) else onSkipNext() },
                                shape = AppShapes.large,
                                colors = ButtonDefaults.filledTonalButtonColors(
                                    containerColor = if (nightDimmer) NightColors.button else MaterialTheme.colorScheme.secondaryContainer,
                                    contentColor = mainTextColor
                                ),
                                modifier = Modifier.weight(1f).height(mainTransportHeight)
                            ) {
                                Icon(
                                    imageVector = if (seeks) Icons.Rounded.Forward30 else Icons.Rounded.SkipNext,
                                    contentDescription = if (seeks) "Do przodu 30s" else "Następny",
                                    modifier = Modifier.size(if (isLandscape) 30.dp else 36.dp)
                                )
                            }
                        }

                        if (isBook) {
                            Button(
                                onClick = onQuickBookmark,
                                shape = AppShapes.large,
                                colors = ButtonDefaults.buttonColors(
                                    containerColor = if (nightDimmer) NightColors.button else MaterialTheme.colorScheme.secondaryContainer,
                                    contentColor = mainTextColor
                                ),
                                modifier = Modifier.fillMaxWidth().height(secondaryActionHeight)
                            ) {
                                Icon(Icons.Rounded.BookmarkAdd, contentDescription = null, modifier = Modifier.size(22.dp))
                                Spacer(modifier = Modifier.width(8.dp))
                                Text("ZAPISZ ZNACZNIK (${formatMs(livePositionMs)})", style = MaterialTheme.typography.titleSmall, maxLines = 1)
                            }
                        } else if (isEpisode) {
                            // The big buttons move within the episode; changing it is a separate, smaller pair.
                            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                                val tonal = ButtonDefaults.filledTonalButtonColors(
                                    containerColor = if (nightDimmer) NightColors.button else MaterialTheme.colorScheme.secondaryContainer,
                                    contentColor = mainTextColor
                                )
                                FilledTonalButton(onSkipPrevious, Modifier.weight(0.6f).height(secondaryActionHeight), shape = AppShapes.large, colors = tonal) {
                                    Icon(Icons.Rounded.SkipPrevious, contentDescription = "Poprzedni odcinek", modifier = Modifier.size(24.dp))
                                }
                                FilledTonalButton(
                                    onClick = onQuickBookmark,
                                    shape = AppShapes.large,
                                    contentPadding = PaddingValues(horizontal = 10.dp),
                                    colors = tonal,
                                    modifier = Modifier.weight(1.4f).height(secondaryActionHeight)
                                ) {
                                    Icon(Icons.Rounded.BookmarkAdd, contentDescription = null, modifier = Modifier.size(20.dp))
                                    Spacer(modifier = Modifier.width(6.dp))
                                    Text("ZAKŁADKA", style = MaterialTheme.typography.labelLarge, maxLines = 1, softWrap = false)
                                }
                                FilledTonalButton(onSkipNext, Modifier.weight(0.6f).height(secondaryActionHeight), shape = AppShapes.large, colors = tonal) {
                                    Icon(Icons.Rounded.SkipNext, contentDescription = "Następny odcinek", modifier = Modifier.size(24.dp))
                                }
                            }
                        } else {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                Button(
                                    onClick = {
                                        if (state.adGuard.isSkippingAd) onCancelAdSkip() else onTriggerManualAdSkip()
                                    },
                                    shape = AppShapes.large,
                                    contentPadding = PaddingValues(horizontal = 10.dp),
                                    colors = ButtonDefaults.buttonColors(
                                        containerColor = when {
                                            isAdBusy -> MaterialTheme.colorScheme.tertiary
                                            nightDimmer -> NightColors.button
                                            else -> MaterialTheme.colorScheme.secondaryContainer
                                        },
                                        contentColor = if (isAdBusy) MaterialTheme.colorScheme.onTertiary else mainTextColor
                                    ),
                                    modifier = Modifier.weight(1.45f).height(secondaryActionHeight)
                                ) {
                                    Icon(Icons.Rounded.FastForward, contentDescription = null, modifier = Modifier.size(20.dp))
                                    Spacer(modifier = Modifier.width(6.dp))
                                    Text(
                                        text = when {
                                            state.adGuard.isStrippingPreRoll -> "PRE-ROLL..."
                                            state.adGuard.isSkippingAd -> "WRÓĆ (${formatSeconds(state.adGuard.secondsRemaining)})"
                                            else -> "POMIŃ REKLAMĘ"
                                        },
                                        style = MaterialTheme.typography.labelLarge,
                                        maxLines = 1,
                                        softWrap = false,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }

                                if (isRadio) {
                                    FilledTonalButton(
                                        onClick = onSaveRadioTrackRadar,
                                        shape = AppShapes.large,
                                        contentPadding = PaddingValues(horizontal = 10.dp),
                                        colors = ButtonDefaults.filledTonalButtonColors(
                                            containerColor = if (nightDimmer) NightColors.buttonActive else MaterialTheme.colorScheme.primaryContainer,
                                            contentColor = if (nightDimmer) accentColor else MaterialTheme.colorScheme.onPrimaryContainer
                                        ),
                                        modifier = Modifier.weight(0.95f).height(secondaryActionHeight)
                                    ) {
                                        Icon(Icons.Rounded.BookmarkAdd, contentDescription = null, modifier = Modifier.size(20.dp))
                                        Spacer(modifier = Modifier.width(5.dp))
                                        Text("ZAPISZ", style = MaterialTheme.typography.labelLarge, maxLines = 1, softWrap = false)
                                    }
                                }
                            }
                        }
                    }
                }

                if (isLandscape) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .weight(1f)
                            .padding(top = 8.dp),
                        horizontalArrangement = Arrangement.spacedBy(14.dp)
                    ) {
                        Column(
                            modifier = Modifier
                                .weight(0.54f)
                                .fillMaxHeight(),
                            verticalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            nowPlayingCard(
                                Modifier
                                    .fillMaxWidth()
                                    .weight(1f)
                            )
                            transportAndActions()
                        }

                        // Right 46%: 2-column infotainment dashboard grid of editable Car Tiles
                        val tileRows = effectiveTiles.chunked(2)
                        LazyColumn(
                            modifier = Modifier
                                .weight(0.46f)
                                .fillMaxHeight(),
                            verticalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            itemsIndexed(tileRows, key = { idx, _ -> "car_grid_row_$idx" }) { _, rowItems ->
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                                ) {
                                    for (tile in rowItems) {
                                        val active = isTileActive(tile)
                                        CarCustomTileChip(
                                            tile = tile,
                                            active = active,
                                            isPlaying = active && state.isPlaying,
                                            nightDimmer = nightDimmer,
                                            accentColor = accentColor,
                                            onAccentColor = onAccentColor,
                                            mainTextColor = mainTextColor,
                                            onClick = { onTileClick(tile) },
                                            modifier = Modifier.weight(1f)
                                        )
                                    }
                                    if (rowItems.size == 1) Spacer(modifier = Modifier.weight(1f))
                                }
                            }
                            item(key = "car_grid_edit") {
                                Surface(
                                    onClick = { showTilesEditor = true },
                                    shape = AppShapes.medium,
                                    color = if (nightDimmer) NightColors.tile else MaterialTheme.colorScheme.surfaceContainer,
                                    border = BorderStroke(1.dp, accentColor.copy(alpha = 0.45f)),
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .height(52.dp)
                                ) {
                                    Row(
                                        modifier = Modifier.fillMaxSize(),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.Center
                                    ) {
                                        Icon(Icons.Rounded.Edit, contentDescription = null, tint = accentColor, modifier = Modifier.size(18.dp))
                                        Spacer(modifier = Modifier.width(6.dp))
                                        Text("Edytuj kafle kokpitu", style = MaterialTheme.typography.titleSmall, color = accentColor)
                                    }
                                }
                            }
                        }
                    }
                } else {
                    nowPlayingCard(
                        Modifier
                            .fillMaxWidth()
                            .weight(1f)
                            .padding(vertical = 10.dp)
                    )

                    // ==================== 3. EDITABLE CAR QUICK TILES ====================
                    LazyRow(
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        contentPadding = PaddingValues(bottom = 12.dp)
                    ) {
                        itemsIndexed(effectiveTiles, key = { idx, t -> "${t.type.id}_${t.targetId}_$idx" }) { _, tile ->
                            val active = isTileActive(tile)
                            CarCustomTileChip(
                                tile = tile,
                                active = active,
                                isPlaying = active && state.isPlaying,
                                nightDimmer = nightDimmer,
                                accentColor = accentColor,
                                onAccentColor = onAccentColor,
                                mainTextColor = mainTextColor,
                                onClick = { onTileClick(tile) }
                            )
                        }

                        // Trailing "+ Edytuj" tile
                        item(key = "car_edit_shortcut") {
                            Surface(
                                onClick = { showTilesEditor = true },
                                shape = AppShapes.medium,
                                color = if (nightDimmer) NightColors.tile else MaterialTheme.colorScheme.surfaceContainer,
                                border = BorderStroke(1.dp, accentColor.copy(alpha = 0.45f)),
                                modifier = Modifier.height(58.dp)
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 16.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    Icon(Icons.Rounded.Edit, contentDescription = null, tint = accentColor, modifier = Modifier.size(18.dp))
                                    Text("Edytuj", style = MaterialTheme.typography.titleMedium, color = accentColor)
                                }
                            }
                        }
                    }

                    transportAndActions()
                }
            }
        }
    }

    if (showTilesEditor) {
        CarTilesEditorSheet(
            currentTiles = effectiveTiles,
            stations = state.stations,
            audiobooks = state.audiobooks,
            folders = state.offlineFolders,
            albums = allAlbums,
            onSave = { updated ->
                onSaveCarTiles(updated)
                showTilesEditor = false
            },
            onResetDefaults = {
                onSaveCarTiles(emptyList())
                showTilesEditor = false
            },
            onDismiss = { showTilesEditor = false }
        )
    }
}

internal fun buildDefaultCarTiles(state: PlayerUiState): List<CarTileItem> {
    val result = mutableListOf<CarTileItem>()
    val orderedStations = state.stations.sortedByDescending { it.id in state.settings.favoriteStationIds }
    orderedStations.take(3).forEach { st ->
        result.add(CarTileItem(CarTileType.STATION, st.id, st.code.ifBlank { st.name.take(10) }))
    }
    val topBook = state.currentAudiobook
        ?: state.audiobooks.filter { it.isStarted }.maxByOrNull { it.lastPlayedAtMs }
        ?: state.audiobooks.firstOrNull()
    if (topBook != null) {
        result.add(CarTileItem(CarTileType.AUDIOBOOK, topBook.id, topBook.title.take(16)))
    }
    if (state.settings.favoriteTrackUris.isNotEmpty()) {
        result.add(CarTileItem(CarTileType.FAVORITES_MUSIC, "favorites", "Ulubione"))
    }
    state.offlineFolders.take(2).forEach { fl ->
        result.add(CarTileItem(CarTileType.FOLDER, fl.uriString, fl.displayName.take(16)))
    }
    return result
}

@Composable
private fun CarCustomTileChip(
    tile: CarTileItem,
    active: Boolean,
    isPlaying: Boolean,
    nightDimmer: Boolean,
    accentColor: Color,
    onAccentColor: Color,
    mainTextColor: Color,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val icon: ImageVector = when (tile.type) {
        CarTileType.STATION -> Icons.Rounded.Radio
        CarTileType.AUDIOBOOK -> Icons.AutoMirrored.Rounded.MenuBook
        CarTileType.FOLDER -> Icons.Rounded.Folder
        CarTileType.ALBUM -> Icons.Rounded.Album
        CarTileType.FAVORITES_MUSIC -> Icons.Rounded.Favorite
    }
    Surface(
        onClick = onClick,
        shape = AppShapes.medium,
        color = when {
            active -> accentColor
            nightDimmer -> NightColors.button
            else -> MaterialTheme.colorScheme.surfaceContainerHigh
        },
        border = if (!active && nightDimmer) BorderStroke(1.dp, accentColor.copy(alpha = 0.25f)) else null,
        modifier = modifier.height(58.dp)
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 14.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            if (isPlaying) {
                AnimatedAudioBars(isPlaying = true, color = onAccentColor, maxHeight = 14.dp, barWidth = 2.5.dp)
            } else {
                Icon(
                    imageVector = icon,
                    contentDescription = null,
                    tint = if (active) onAccentColor else accentColor,
                    modifier = Modifier.size(20.dp)
                )
            }
            Text(
                text = tile.label,
                style = MaterialTheme.typography.titleMedium,
                fontWeight = if (active) FontWeight.Bold else FontWeight.SemiBold,
                color = if (active) onAccentColor else mainTextColor,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun CarTilesEditorSheet(
    currentTiles: List<CarTileItem>,
    stations: List<RadioStation>,
    audiobooks: List<Audiobook>,
    folders: List<OfflineFolder>,
    albums: List<OfflineGroup>,
    onSave: (List<CarTileItem>) -> Unit,
    onResetDefaults: () -> Unit,
    onDismiss: () -> Unit
) {
    val sheetState = rememberExpandedSheetState()
    var draftTiles by remember(currentTiles) { mutableStateOf(currentTiles) }
    var pickerType by remember { mutableStateOf(CarTileType.STATION) }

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
                    Text("Edytuj kafle Trybu Auta", style = MaterialTheme.typography.titleLarge)
                    Text(
                        text = "Ustaw własne skróty: stacje, książki, płyty i foldery.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                IconButton(onClick = onResetDefaults) {
                    Icon(Icons.Rounded.RestartAlt, contentDescription = "Przywróć domyślne")
                }
            }

            // Current pinned tiles list (reorderable & removable)
            if (draftTiles.isNotEmpty()) {
                Text("Aktywne kafle (${draftTiles.size})", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary)
                val draftKeys = remember(draftTiles) { draftTiles.stableKeys("draft_") { "${it.type.id}_${it.targetId}" } }
                LazyColumn(
                    modifier = Modifier.fillMaxWidth().height(175.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    itemsIndexed(draftTiles, key = { idx, _ -> draftKeys[idx] }) { idx, tile ->
                        Surface(
                            shape = AppShapes.medium,
                            color = MaterialTheme.colorScheme.surfaceContainer,
                            modifier = Modifier.animateItem().fillMaxWidth()
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 4.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(tile.label, style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                    Text(tile.type.labelPl, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                }
                                IconButton(
                                    onClick = {
                                        if (idx > 0) {
                                            draftTiles = draftTiles.toMutableList().apply {
                                                val tmp = this[idx - 1]; this[idx - 1] = this[idx]; this[idx] = tmp
                                            }
                                        }
                                    },
                                    enabled = idx > 0,
                                    modifier = Modifier.size(48.dp)
                                ) { Icon(Icons.Rounded.ArrowUpward, contentDescription = "W górę", modifier = Modifier.size(18.dp)) }

                                IconButton(
                                    onClick = {
                                        if (idx < draftTiles.lastIndex) {
                                            draftTiles = draftTiles.toMutableList().apply {
                                                val tmp = this[idx + 1]; this[idx + 1] = this[idx]; this[idx] = tmp
                                            }
                                        }
                                    },
                                    enabled = idx < draftTiles.lastIndex,
                                    modifier = Modifier.size(48.dp)
                                ) { Icon(Icons.Rounded.ArrowDownward, contentDescription = "W dół", modifier = Modifier.size(18.dp)) }

                                IconButton(
                                    onClick = { draftTiles = draftTiles.toMutableList().apply { removeAt(idx) } },
                                    modifier = Modifier.size(48.dp)
                                ) { Icon(Icons.Rounded.DeleteOutline, contentDescription = "Usuń", modifier = Modifier.size(18.dp)) }
                            }
                        }
                    }
                }
            }

            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))

            // Add new tiles picker
            Text("Dodaj kafel", style = MaterialTheme.typography.labelLarge)
            LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                items(CarTileType.entries) { type ->
                    FilterChip(
                        selected = pickerType == type,
                        onClick = { pickerType = type },
                        label = { Text(type.labelPl) }
                    )
                }
            }

            val candidates: List<CarTileItem> = remember(pickerType, stations, audiobooks, folders, albums) {
                when (pickerType) {
                    CarTileType.STATION -> stations.map { CarTileItem(CarTileType.STATION, it.id, it.name.take(16)) }
                    CarTileType.AUDIOBOOK -> audiobooks.map { CarTileItem(CarTileType.AUDIOBOOK, it.id, it.title.take(16)) }
                    CarTileType.FOLDER -> folders.map { CarTileItem(CarTileType.FOLDER, it.uriString, it.displayName.take(16)) }
                    CarTileType.ALBUM -> albums.map { CarTileItem(CarTileType.ALBUM, it.id, it.title.take(16)) }
                    CarTileType.FAVORITES_MUSIC -> listOf(CarTileItem(CarTileType.FAVORITES_MUSIC, "favorites", "Ulubione utwory"))
                }
            }

            LazyColumn(
                modifier = Modifier.fillMaxWidth().height(145.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                items(candidates, key = { "cand_${it.type.id}_${it.targetId}" }) { cand ->
                    val alreadyAdded = draftTiles.any { it.type == cand.type && it.targetId == cand.targetId }
                    Surface(
                        onClick = {
                            if (!alreadyAdded) draftTiles = draftTiles + cand
                        },
                        shape = AppShapes.medium,
                        color = if (alreadyAdded) MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.45f)
                        else MaterialTheme.colorScheme.surfaceContainer,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(cand.label, style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
                            if (alreadyAdded) {
                                Text("Dodano", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.primary)
                            } else {
                                Icon(Icons.Rounded.Add, contentDescription = "Dodaj", tint = MaterialTheme.colorScheme.primary)
                            }
                        }
                    }
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                OutlinedButton(
                    onClick = onDismiss,
                    shape = AppShapes.medium,
                    modifier = Modifier.weight(1f)
                ) { Text("Anuluj") }

                Button(
                    onClick = { onSave(draftTiles) },
                    shape = AppShapes.medium,
                    modifier = Modifier.weight(1.3f)
                ) { Text("Zapisz kafle") }
            }
            Spacer(modifier = Modifier.height(6.dp))
        }
    }
}
