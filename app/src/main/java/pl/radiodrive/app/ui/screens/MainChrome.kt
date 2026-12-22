package pl.radiodrive.app.ui.screens

import androidx.compose.ui.semantics.contentDescription
import pl.radiodrive.app.ui.components.LocalPlaybackPositionMs
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.MenuBook
import androidx.compose.material.icons.rounded.Album
import androidx.compose.material.icons.rounded.DirectionsCar
import androidx.compose.material.icons.rounded.FastForward
import androidx.compose.material.icons.rounded.Forward30
import androidx.compose.material.icons.rounded.Home
import androidx.compose.material.icons.rounded.LibraryMusic
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Podcasts
import androidx.compose.material.icons.rounded.Radio
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.SkipNext
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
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
import dev.chrisbanes.haze.materials.ExperimentalHazeMaterialsApi
import dev.chrisbanes.haze.materials.HazeMaterials
import kotlinx.coroutines.launch
import pl.radiodrive.app.model.MainTab
import pl.radiodrive.app.model.PlaybackSource
import pl.radiodrive.app.model.PlayerUiState
import pl.radiodrive.app.ui.components.AnimatedAudioBars
import pl.radiodrive.app.ui.components.CoverArtworkBox
import pl.radiodrive.app.ui.components.MiniPlayerSwipeAction
import pl.radiodrive.app.ui.components.PlayerGestureMath
import pl.radiodrive.app.util.TimeFormatters
import java.io.File

/**
 * Floating Glass Mini-Player docked smoothly above the Bottom Navigation Bar.
 */
@OptIn(ExperimentalHazeMaterialsApi::class)
@Composable
internal fun FloatingGlassMiniPlayer(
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

                IconButton(onClick = onSecondaryAction, modifier = Modifier.size(48.dp)) {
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
                    modifier = Modifier.size(48.dp)
                ) {
                    if (state.isBuffering || state.adGuard.isStrippingPreRoll) {
                        CircularProgressIndicator(
                            color = MaterialTheme.colorScheme.onPrimary,
                            strokeWidth = 2.dp,
                            modifier = Modifier.size(18.dp).semantics { contentDescription = "Łączę. Dotknij, aby zatrzymać" }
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

/**
 * Right-edge Glass Navigation Rail for Landscape mode (thumb-friendly on wide 20:9 displays like Realme GT 7T).
 * Replaces both the bulky Top Bar and Bottom Nav Bar in landscape so content gets 2x more vertical height!
 */
@OptIn(ExperimentalHazeMaterialsApi::class)
@Composable
internal fun RightSideNavRail(
    tabOrder: List<MainTab>,
    selectedTab: MainTab,
    isBatteryUnrestricted: Boolean,
    hazeState: HazeState,
    onSelectTab: (MainTab) -> Unit,
    onEnterCarMode: () -> Unit,
    onOpenSettings: () -> Unit,
    /** Counters on tab icons (e.g. new podcast episodes). */
    badges: Map<MainTab, Int> = emptyMap()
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

            // Center: main navigation tabs (right-thumb zone!); scrolls if a short landscape screen can't fit them all
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f, fill = false)
                    .padding(vertical = 6.dp)
                    .verticalScroll(rememberScrollState()),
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
                    MainTab.PODCASTS -> Icons.Rounded.Podcasts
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
                            BadgedTabIcon(badges[tab] ?: 0) {
                                Icon(
                                    imageVector = icon,
                                    contentDescription = null, // the visible label below already names the tab
                                    tint = if (isSelected) MaterialTheme.colorScheme.primary
                                    else MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.size(20.dp)
                                )
                            }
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
internal fun RadioDriveBottomNavBar(
    tabOrder: List<MainTab>,
    selectedTab: MainTab,
    hazeState: HazeState,
    onSelectTab: (MainTab) -> Unit,
    /** Counters on tab icons (e.g. new podcast episodes). */
    badges: Map<MainTab, Int> = emptyMap()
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
                    MainTab.PODCASTS -> Icons.Rounded.Podcasts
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
                        BadgedTabIcon(badges[tab] ?: 0) {
                            Icon(
                                imageVector = icon,
                                contentDescription = null, // the visible label below already names the tab
                                tint = if (isSelected) MaterialTheme.colorScheme.primary
                                else MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.size(22.dp)
                            )
                        }
                        Text(
                            text = tab.labelPl,
                            // five tabs on a 360 dp phone leave ~68 dp each: "Audiobooki" needs the smaller label
                            style = if (tabOrder.size > 4) MaterialTheme.typography.labelSmall else MaterialTheme.typography.labelMedium,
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
    }
}

// ==================== CLEAN MODERN TOP BAR & BOTTOM NAV ====================

@OptIn(ExperimentalHazeMaterialsApi::class)
@Composable
internal fun CleanAppTopBar(
    title: String,
    subtitle: String,
    isBatteryUnrestricted: Boolean,
    hazeState: HazeState,
    onEnterCarMode: () -> Unit,
    onOpenSettings: () -> Unit,
    modifier: Modifier = Modifier,
    onOpenSearch: (() -> Unit)? = null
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
            if (onOpenSearch != null) {
                Surface(
                    onClick = onOpenSearch,
                    shape = CircleShape,
                    color = if (isDark) Color.White.copy(alpha = 0.08f) else MaterialTheme.colorScheme.surfaceContainerHigh,
                    border = BorderStroke(1.dp, Color.White.copy(alpha = if (isDark) 0.14f else 0.5f)),
                    modifier = Modifier.size(40.dp)
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(Icons.Rounded.Search, contentDescription = "Szukaj wszędzie", modifier = Modifier.size(20.dp))
                    }
                }
            }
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

/** A tab icon with a count bubble when there is something new (e.g. podcast episodes). */
@Composable
private fun BadgedTabIcon(count: Int, icon: @Composable () -> Unit) {
    if (count <= 0) {
        icon()
    } else {
        androidx.compose.material3.BadgedBox(
            badge = { androidx.compose.material3.Badge { Text(if (count > 99) "99+" else "$count") } }
        ) { icon() }
    }
}
