package pl.radiodrive.app.ui.components

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.TextAutoSize
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.List
import androidx.compose.material.icons.automirrored.rounded.MenuBook
import androidx.compose.material.icons.rounded.Album
import androidx.compose.material.icons.rounded.BookmarkAdd
import androidx.compose.material.icons.rounded.Equalizer
import androidx.compose.material.icons.rounded.FastForward
import androidx.compose.material.icons.rounded.FiberManualRecord
import androidx.compose.material.icons.rounded.Forward30
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.Lyrics
import androidx.compose.material.icons.rounded.OpenInFull
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Podcasts
import androidx.compose.material.icons.rounded.Radio
import androidx.compose.material.icons.rounded.SkipNext
import androidx.compose.material.icons.rounded.SkipPrevious
import androidx.compose.material.icons.rounded.Stop
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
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
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil3.compose.AsyncImage
import java.io.File
import java.util.Locale
import pl.radiodrive.app.audio.LocalRadioRecording
import pl.radiodrive.app.data.PodcastCodec
import pl.radiodrive.app.data.YouTubeChannels
import pl.radiodrive.app.model.PlaybackSource
import pl.radiodrive.app.model.PlayerUiState
import pl.radiodrive.app.ui.components.LocalPlaybackPositionMs
import pl.radiodrive.app.ui.theme.AppShapes
import pl.radiodrive.app.ui.theme.Corners
import pl.radiodrive.app.util.TimeFormatters
import pl.radiodrive.app.util.formatSpeed

/**
 * Smooth 4-bar animated audio visualizer that dances organically during playback
 * and rests calmly when paused.
 */
@Composable
fun AnimatedAudioBars(
    isPlaying: Boolean,
    modifier: Modifier = Modifier,
    color: Color = MaterialTheme.colorScheme.primary,
    maxHeight: Dp = 14.dp,
    barWidth: Dp = 3.dp
) {
    val transition = rememberInfiniteTransition(label = "audio_bars")
    val f1 by transition.animateFloat(
        initialValue = 0.25f,
        targetValue = 1.0f,
        animationSpec = infiniteRepeatable(tween(420, easing = FastOutSlowInEasing), RepeatMode.Reverse),
        label = "b1"
    )
    val f2 by transition.animateFloat(
        initialValue = 0.85f,
        targetValue = 0.2f,
        animationSpec = infiniteRepeatable(tween(530, easing = FastOutSlowInEasing), RepeatMode.Reverse),
        label = "b2"
    )
    val f3 by transition.animateFloat(
        initialValue = 0.35f,
        targetValue = 0.95f,
        animationSpec = infiniteRepeatable(tween(360, easing = FastOutSlowInEasing), RepeatMode.Reverse),
        label = "b3"
    )
    val f4 by transition.animateFloat(
        initialValue = 0.7f,
        targetValue = 0.22f,
        animationSpec = infiniteRepeatable(tween(480, easing = FastOutSlowInEasing), RepeatMode.Reverse),
        label = "b4"
    )

    val levels = if (isPlaying) listOf(f1, f2, f3, f4) else listOf(0.28f, 0.28f, 0.28f, 0.28f)

    Row(
        modifier = modifier.height(maxHeight),
        horizontalArrangement = Arrangement.spacedBy(2.dp),
        verticalAlignment = Alignment.Bottom
    ) {
        levels.forEach { level ->
            Box(
                modifier = Modifier
                    .width(barWidth)
                    .height((maxHeight * level).coerceAtLeast(3.dp))
                    .clip(AppShapes.pill)
                    .background(color)
            )
        }
    }
}

/**
 * Translucent glass pill button/chip with subtle luminous border, adaptive to dark, AMOLED, and light themes.
 */
@Composable
fun GlassActionPill(
    label: String,
    icon: ImageVector,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    highlighted: Boolean = false
) {
    val isDark = MaterialTheme.colorScheme.background.luminance() < 0.5f
    val containerColor = when {
        highlighted -> MaterialTheme.colorScheme.primary.copy(alpha = if (isDark) 0.28f else 0.16f)
        isDark -> Color.White.copy(alpha = 0.08f)
        else -> MaterialTheme.colorScheme.surface.copy(alpha = 0.78f)
    }
    val borderColor = when {
        highlighted -> MaterialTheme.colorScheme.primary.copy(alpha = 0.55f)
        isDark -> Color.White.copy(alpha = 0.14f)
        else -> MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.7f)
    }
    val contentColor = if (highlighted) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface

    Surface(
        onClick = onClick,
        shape = AppShapes.medium,
        color = containerColor,
        border = BorderStroke(1.dp, borderColor),
        modifier = modifier
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 6.dp, vertical = 7.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.Center
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = contentColor,
                modifier = Modifier.size(15.dp)
            )
            Spacer(modifier = Modifier.width(4.dp))
            Text(
                text = label,
                style = MaterialTheme.typography.labelMedium,
                color = contentColor,
                maxLines = 1,
                softWrap = false,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

/**
 * Flagship Universal Glassmorphism Hero Player Card for Home Screen.
 * Seamlessly adapts to ALL 3 sources: Radio PL, Offline Music (FLAC/MP3), and Audiobooks,
 * with blurred ambient artwork glow, live audio visualizer bars, animated transitions,
 * interactive seekbar + timestamps, Lyrics, Album Info jump, EQ, and 1-tap Ad-Skip.
 */
@Composable
fun UniversalHeroPlayerCard(
    state: PlayerUiState,
    onExpandPlayer: () -> Unit,
    onTogglePlayPause: () -> Unit,
    onSkipPrevious: () -> Unit,
    onSkipNext: () -> Unit,
    onSeekTo: (Long) -> Unit,
    onSeekDelta: (Long) -> Unit,
    onTriggerManualAdSkip: () -> Unit,
    onCancelAdSkip: () -> Unit,
    onOpenEqualizer: () -> Unit,
    onOpenLyrics: () -> Unit,
    onOpenCurrentAlbum: (() -> Unit)?,
    onOpenRadioHistory: () -> Unit,
    onQuickBookmark: () -> Unit,
    modifier: Modifier = Modifier,
    /** The page of the podcast that plays. */
    onOpenCurrentPodcast: (() -> Unit)? = null
) {
    val livePositionMs = LocalPlaybackPositionMs.current.value
    val isRadio = state.activeSource == PlaybackSource.RADIO
    val isMusic = state.activeSource == PlaybackSource.OFFLINE
    val isBook = state.activeSource == PlaybackSource.AUDIOBOOK
    val isEpisode = isMusic && PodcastCodec.isEpisode(state.currentTrack)
    val isYouTube = isMusic && state.currentTrack?.uriString?.let(YouTubeChannels::isYouTubeAudio) == true
    /** Long recordings: the side buttons move in time, "previous" would lose the place. */
    val seeks = isBook || isEpisode
    val book = state.currentAudiobook
    val isAdBusy = isRadio && (state.adGuard.isStrippingPreRoll || state.adGuard.isSkippingAd)
    val isDark = MaterialTheme.colorScheme.background.luminance() < 0.5f

    val artworkPath = state.liveArtworkPath.ifBlank {
        when (state.activeSource) {
            PlaybackSource.RADIO -> state.currentStation?.faviconUrl.orEmpty()
            PlaybackSource.OFFLINE -> state.currentTrack?.artworkPath.orEmpty()
            PlaybackSource.AUDIOBOOK -> book?.artworkPath.orEmpty()
        }
    }
    val hasValidArt = artworkPath.isNotBlank() && (
        artworkPath.startsWith("http") || File(artworkPath).exists()
    )
    val dynamicColors = rememberDynamicArtworkColors(
        artworkPathOrUrl = artworkPath,
        brandColorHex = if (isRadio) state.currentStation?.brandColorHex else null,
        defaultPrimary = MaterialTheme.colorScheme.primary
    )

    val ambientTransition = rememberInfiniteTransition(label = "hero_glow")
    val glowAlpha by ambientTransition.animateFloat(
        initialValue = if (isDark) 0.24f else 0.14f,
        targetValue = if (isDark) 0.42f else 0.24f,
        animationSpec = infiniteRepeatable(tween(2600, easing = FastOutSlowInEasing), RepeatMode.Reverse),
        label = "glow_alpha"
    )
    val playBtnCorner by animateDpAsState(
        targetValue = if (state.isPlaying) 24.dp else 16.dp,
        animationSpec = tween(250),
        label = "play_corner"
    )

    val heroTitle = state.liveTitle.ifBlank {
        when (state.activeSource) {
            PlaybackSource.RADIO -> state.currentStation?.name ?: "Radio 357"
            PlaybackSource.OFFLINE -> state.currentTrack?.title ?: "Muzyka"
            PlaybackSource.AUDIOBOOK -> book?.title ?: "Audiobook"
        }
    }
    val heroSubtitle = when {
        isRadio && state.adGuard.isStrippingPreRoll -> "Pomijam reklamę na początku…"
        isRadio && state.adGuard.isSkippingAd -> "Reklama pominięta · powrót za ${TimeFormatters.formatSeconds(state.adGuard.secondsRemaining)}"
        state.isBuffering -> "Łączę…"
        isBook && book != null -> {
            val chTotal = book.chapters.size.coerceAtLeast(1)
            val chPos = (state.currentChapterIndex + 1).coerceIn(1, chTotal)
            val before = book.chapters.take(state.currentChapterIndex.coerceAtLeast(0))
                .sumOf { it.durationMs.coerceAtLeast(0L) }
            val rem = (book.totalDurationMs - (before + livePositionMs)).coerceAtLeast(0L)
            "${book.author} · Rozdz. $chPos/$chTotal · -${TimeFormatters.formatCompactRemaining(rem, state.playbackSpeed)}"
        }
        isMusic -> {
            val artist = state.currentTrack?.artist.orEmpty()
            val album = state.currentTrack?.album.orEmpty()
            // a podcast has its name in both
            listOf(artist, album).filter { it.isNotBlank() }.distinct().joinToString(" · ")
                .ifBlank { state.liveSubtitle }
        }
        else -> state.liveSubtitle.ifBlank { state.currentStation?.subtitle ?: "Na żywo" }
    }

    // what a YouTube page hands over is always plain PCM: that says nothing about the sound
    val formatText = if (isYouTube) "" else state.audioFormat.toCompactBadgeString()
    val cardShape = AppShapes.extraLarge
    val baseGlassColor = when {
        isAdBusy -> MaterialTheme.colorScheme.tertiaryContainer
        isDark -> MaterialTheme.colorScheme.surfaceContainer.copy(alpha = 0.86f)
        else -> MaterialTheme.colorScheme.surfaceContainer.copy(alpha = 0.94f)
    }

    val glassBorderBrush = Brush.linearGradient(
        colors = listOf(
            if (isDark) Color.White.copy(alpha = 0.26f) else Color.White.copy(alpha = 0.9f),
            dynamicColors.primaryGlow.copy(alpha = if (state.isPlaying) 0.60f else 0.24f),
            if (isDark) Color.White.copy(alpha = 0.06f) else MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f)
        )
    )

    Box(
        modifier = modifier
            .fillMaxWidth()
            .heroSourceWindow("player", Corners.extraLarge)
            .clip(cardShape)
            .background(baseGlassColor)
            .border(1.dp, glassBorderBrush, cardShape)
    ) {
        // Blurred ambient cover backdrop + luminous color wash
        if (hasValidArt) {
            val model: Any = if (artworkPath.startsWith("http")) artworkPath else File(artworkPath)
            AsyncImage(
                model = model,
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier
                    .matchParentSize()
                    .blur(34.dp)
                    .alpha(if (state.isPlaying) glowAlpha else 0.18f)
            )
        }
        Box(
            modifier = Modifier
                .matchParentSize()
                .background(
                    Brush.verticalGradient(
                        colors = listOf(
                            dynamicColors.primaryGlow.copy(alpha = if (state.isPlaying) 0.22f else 0.10f),
                            baseGlassColor.copy(alpha = if (isDark) 0.70f else 0.78f),
                            baseGlassColor.copy(alpha = if (isDark) 0.92f else 0.95f)
                        )
                    )
                )
        )

        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            // ==================== 1. TOP GLASS STATUS + AUDIO QUALITY + EXPAND ====================
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Box(modifier = Modifier.weight(1f), contentAlignment = Alignment.CenterStart) {
                    Surface(
                        shape = AppShapes.pill,
                        color = when {
                            isAdBusy -> MaterialTheme.colorScheme.tertiary.copy(alpha = 0.24f)
                            state.isPlaying -> MaterialTheme.colorScheme.primary.copy(alpha = if (isDark) 0.24f else 0.14f)
                            else -> MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = 0.85f)
                        },
                        border = BorderStroke(
                            1.dp,
                            if (state.isPlaying) MaterialTheme.colorScheme.primary.copy(alpha = 0.45f)
                            else Color.White.copy(alpha = if (isDark) 0.12f else 0.4f)
                        )
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            AnimatedAudioBars(
                                isPlaying = state.isPlaying && !state.isBuffering,
                                color = if (isAdBusy) MaterialTheme.colorScheme.onTertiaryContainer
                                else MaterialTheme.colorScheme.primary,
                                maxHeight = 12.dp
                            )
                            Text(
                                text = when {
                                    isRadio && state.adGuard.isStrippingPreRoll -> "POMIJAM REKLAMĘ"
                                    isRadio && state.adGuard.isSkippingAd -> "POMIJAM REKLAMĘ"
                                    isRadio && state.currentStation?.isAdFree == true -> "RADIO · BEZ REKLAM"
                                    isRadio -> "RADIO · NA ŻYWO"
                                    isYouTube -> "YOUTUBE"
                                    isEpisode -> "PODCAST"
                                    isMusic -> "MUZYKA"
                                    else -> "KSIĄŻKA · ${formatSpeed(state.playbackSpeed)}"
                                },
                                style = MaterialTheme.typography.labelMedium,
                                color = if (isAdBusy) MaterialTheme.colorScheme.onTertiaryContainer
                                else MaterialTheme.colorScheme.onSurface,
                                maxLines = 1,
                                softWrap = false,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                }

                Row(
                    // the button always sits at the edge
                    horizontalArrangement = Arrangement.spacedBy(6.dp, Alignment.End),
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.weight(1f)
                ) {
                    if (formatText.isNotBlank() || state.settings.eqEnabled) {
                        Surface(
                            onClick = onOpenEqualizer,
                            shape = AppShapes.pill,
                            color = if (state.settings.eqEnabled) MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.85f)
                            else MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = 0.78f),
                            border = BorderStroke(1.dp, Color.White.copy(alpha = if (isDark) 0.14f else 0.5f)),
                            modifier = Modifier.weight(1f, fill = false)
                        ) {
                            Text(
                                text = formatText.ifBlank { "EQ · ${state.settings.eqPreset.labelPl}" },
                                style = MaterialTheme.typography.labelMedium,
                                color = if (state.settings.eqEnabled) MaterialTheme.colorScheme.onPrimaryContainer
                                else MaterialTheme.colorScheme.primary,
                                maxLines = 1,
                                softWrap = false,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                            )
                        }
                    }

                    Surface(
                        onClick = onExpandPlayer,
                        shape = CircleShape,
                        color = if (isDark) Color.White.copy(alpha = 0.10f) else MaterialTheme.colorScheme.surface.copy(alpha = 0.8f),
                        border = BorderStroke(1.dp, Color.White.copy(alpha = if (isDark) 0.16f else 0.6f)),
                        modifier = Modifier.size(44.dp)
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(
                                imageVector = Icons.Rounded.OpenInFull,
                                contentDescription = "Pełny odtwarzacz",
                                tint = MaterialTheme.colorScheme.onSurface,
                                modifier = Modifier.size(16.dp)
                            )
                        }
                    }
                }
            }

            // ==================== 2. ANIMATED ARTWORK + TITLE + LIVE METADATA ====================
            AnimatedContent(
                targetState = Triple(heroTitle, heroSubtitle, artworkPath),
                transitionSpec = {
                    (fadeIn(tween(240)) + slideInHorizontally(tween(240)) { it / 16 }) togetherWith
                        (fadeOut(tween(180)) + slideOutHorizontally(tween(180)) { -it / 16 })
                },
                label = "hero_track_transition"
            ) { (animTitle, animSubtitle, animArt) ->
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable(onClick = onExpandPlayer),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(14.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .size(76.dp)
                            .heroSource("player", Corners.large)
                            .clip(AppShapes.large)
                            .border(
                                1.dp,
                                Color.White.copy(alpha = if (isDark) 0.22f else 0.7f),
                                AppShapes.large
                            )
                    ) {
                        CoverArtworkBox(
                            artworkPathOrUrl = animArt,
                            fallbackLabel = when (state.activeSource) {
                                PlaybackSource.RADIO -> state.currentStation?.code ?: "357"
                                PlaybackSource.OFFLINE -> state.currentQueueTitle.ifBlank { "FLAC" }
                                PlaybackSource.AUDIOBOOK -> book?.title ?: "BOOK"
                            },
                            fallbackIcon = when (state.activeSource) {
                                PlaybackSource.RADIO -> Icons.Rounded.Radio
                                PlaybackSource.OFFLINE -> Icons.Rounded.Album
                                PlaybackSource.AUDIOBOOK -> Icons.AutoMirrored.Rounded.MenuBook
                            },
                            cornerRadius = Corners.large,
                            brandColorHex = if (isRadio) state.currentStation?.brandColorHex else null,
                            isLogoMode = isRadio,
                            modifier = Modifier.fillMaxSize()
                        )
                    }

                    Column(
                        modifier = Modifier.weight(1f),
                        verticalArrangement = Arrangement.spacedBy(3.dp)
                    ) {
                        Text(
                            text = animTitle,
                            style = MaterialTheme.typography.titleLarge,
                            fontWeight = FontWeight.Bold,
                            color = if (isAdBusy) MaterialTheme.colorScheme.onTertiaryContainer
                            else MaterialTheme.colorScheme.onSurface,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            text = animSubtitle,
                            style = MaterialTheme.typography.bodyMedium,
                            color = if (isAdBusy) MaterialTheme.colorScheme.onTertiaryContainer.copy(alpha = 0.85f)
                            else MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            }

            // ==================== 3. INTERACTIVE SEEKBAR (MUSIC & BOOKS) OR AD-SKIP (RADIO) ====================
            if (isRadio) {
                if (state.adGuard.isSkippingAd) {
                    Button(
                        onClick = onCancelAdSkip,
                        shape = AppShapes.medium,
                        colors = ButtonDefaults.buttonColors(
                            containerColor = MaterialTheme.colorScheme.tertiary,
                            contentColor = MaterialTheme.colorScheme.onTertiary
                        ),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Icon(Icons.Rounded.Radio, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(
                            text = "Wróć do ${state.adGuard.returnStationName ?: "stacji"} (${TimeFormatters.formatSeconds(state.adGuard.secondsRemaining)})",
                            style = MaterialTheme.typography.labelLarge
                        )
                    }
                } else if (state.offersAdSkip) {
                    Surface(
                        onClick = onTriggerManualAdSkip,
                        shape = AppShapes.medium,
                        color = if (isDark) Color.White.copy(alpha = 0.08f) else MaterialTheme.colorScheme.surface.copy(alpha = 0.78f),
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.3f)),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                modifier = Modifier.weight(1f)
                            ) {
                                Icon(
                                    Icons.Rounded.FastForward,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.size(18.dp)
                                )
                                Text(
                                    text = "Pomiń reklamę → ${state.settings.adSkipAction.shortPl}",
                                    style = MaterialTheme.typography.labelLarge,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }
                    }
                }
            } else {
                val activeChapter = book?.chapters?.getOrNull(state.currentChapterIndex)
                val effectiveDur = if (state.durationMs > 0L) state.durationMs
                else activeChapter?.durationMs ?: state.currentTrack?.durationMs ?: 0L
                val remaining = (effectiveDur - livePositionMs).coerceAtLeast(0L)

                PrecisionSeekBar(
                    positionMs = livePositionMs,
                    durationMs = effectiveDur,
                    centerLabel = when {
                        isBook && book != null -> "${(book.progressFraction * 100).toInt()}% książki"
                        effectiveDur > 0L -> "-${TimeFormatters.formatTimestamp(remaining)}"
                        else -> null
                    },
                    isPlaying = state.isPlaying && !state.isBuffering,
                    onSeekCommitted = onSeekTo
                )
            }

            // ==================== 4. TACTILE TRANSPORT CONTROLS ====================
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Surface(
                    onClick = { if (seeks) onSeekDelta(-15_000L) else onSkipPrevious() },
                    shape = AppShapes.medium,
                    color = if (isDark) Color.White.copy(alpha = 0.09f) else MaterialTheme.colorScheme.surfaceContainerHigh,
                    border = BorderStroke(1.dp, Color.White.copy(alpha = if (isDark) 0.14f else 0.5f)),
                    modifier = Modifier.size(50.dp)
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        if (seeks) Back15Icon(Modifier.size(26.dp))
                        else Icon(Icons.Rounded.SkipPrevious, contentDescription = "Poprzedni", modifier = Modifier.size(26.dp))
                    }
                }

                Button(
                    onClick = onTogglePlayPause,
                    shape = RoundedCornerShape(playBtnCorner),
                    contentPadding = PaddingValues(horizontal = 8.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = MaterialTheme.colorScheme.primary,
                        contentColor = MaterialTheme.colorScheme.onPrimary
                    ),
                    modifier = Modifier
                        .weight(1f)
                        .height(52.dp)
                ) {
                    if (state.isBuffering || state.adGuard.isStrippingPreRoll) {
                        CircularProgressIndicator(
                            color = MaterialTheme.colorScheme.onPrimary,
                            strokeWidth = 2.5.dp,
                            modifier = Modifier.size(22.dp)
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Text("Buforuję…", style = MaterialTheme.typography.labelLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    } else {
                        Icon(
                            imageVector = if (state.isPlaying) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                            contentDescription = null,
                            modifier = Modifier.size(26.dp)
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(
                            text = if (state.isPlaying) "Pauza" else "Odtwarzaj",
                            style = MaterialTheme.typography.labelLarge,
                            maxLines = 1,
                            autoSize = TextAutoSize.StepBased(minFontSize = 9.sp, maxFontSize = MaterialTheme.typography.labelLarge.fontSize)
                        )
                    }
                }

                Surface(
                    onClick = { if (seeks) onSeekDelta(30_000L) else onSkipNext() },
                    shape = AppShapes.medium,
                    color = if (isDark) Color.White.copy(alpha = 0.09f) else MaterialTheme.colorScheme.surfaceContainerHigh,
                    border = BorderStroke(1.dp, Color.White.copy(alpha = if (isDark) 0.14f else 0.5f)),
                    modifier = Modifier.size(50.dp)
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            imageVector = if (seeks) Icons.Rounded.Forward30 else Icons.Rounded.SkipNext,
                            contentDescription = if (seeks) "Do przodu 30 s" else "Następny",
                            modifier = Modifier.size(26.dp)
                        )
                    }
                }
            }

            // ==================== 5. QUICK GLASS ACTION STRIP (LYRICS / ALBUM / EQ / BOOKMARK) ====================
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                when {
                    isRadio -> {
                        GlassActionPill(
                            label = "Tekst",
                            icon = Icons.Rounded.Lyrics,
                            onClick = onOpenLyrics,
                            modifier = Modifier.weight(1f)
                        )
                        GlassActionPill(
                            label = "Historia",
                            icon = Icons.Rounded.History,
                            onClick = onOpenRadioHistory,
                            modifier = Modifier.weight(1f)
                        )
                        LocalRadioRecording.current?.let { rec ->
                            GlassActionPill(
                                label = if (rec.state.active) "Stop" else "Nagraj",
                                icon = if (rec.state.active) Icons.Rounded.Stop else Icons.Rounded.FiberManualRecord,
                                highlighted = rec.state.active,
                                onClick = rec.toggle,
                                modifier = Modifier.weight(1f)
                            )
                        }
                        GlassActionPill(
                            label = "EQ",
                            icon = Icons.Rounded.Equalizer,
                            highlighted = state.settings.eqEnabled,
                            onClick = onOpenEqualizer,
                            modifier = Modifier.weight(1f)
                        )
                    }
                    isEpisode -> {
                        GlassActionPill(
                            label = "Zakładka",
                            icon = Icons.Rounded.BookmarkAdd,
                            onClick = onQuickBookmark,
                            modifier = Modifier.weight(1f)
                        )
                        if (onOpenCurrentPodcast != null) {
                            GlassActionPill(
                                label = "Podcast",
                                icon = Icons.Rounded.Podcasts,
                                onClick = onOpenCurrentPodcast,
                                modifier = Modifier.weight(1f)
                            )
                        }
                        GlassActionPill(
                            label = "EQ",
                            icon = Icons.Rounded.Equalizer,
                            highlighted = state.settings.eqEnabled,
                            onClick = onOpenEqualizer,
                            modifier = Modifier.weight(1f)
                        )
                    }
                    isMusic -> {
                        GlassActionPill(
                            label = "Tekst",
                            icon = Icons.Rounded.Lyrics,
                            onClick = onOpenLyrics,
                            modifier = Modifier.weight(1f)
                        )
                        if (onOpenCurrentAlbum != null) {
                            GlassActionPill(
                                label = "Album",
                                icon = Icons.Rounded.Album,
                                onClick = onOpenCurrentAlbum,
                                modifier = Modifier.weight(1f)
                            )
                        }
                        GlassActionPill(
                            label = "EQ",
                            icon = Icons.Rounded.Equalizer,
                            highlighted = state.settings.eqEnabled,
                            onClick = onOpenEqualizer,
                            modifier = Modifier.weight(1f)
                        )
                    }
                    else -> {
                        GlassActionPill(
                            label = "Zakładka",
                            icon = Icons.Rounded.BookmarkAdd,
                            onClick = onQuickBookmark,
                            modifier = Modifier.weight(1f)
                        )
                        GlassActionPill(
                            label = "Rozdziały",
                            icon = Icons.AutoMirrored.Rounded.List,
                            onClick = onExpandPlayer,
                            modifier = Modifier.weight(1f)
                        )
                        GlassActionPill(
                            label = "EQ",
                            icon = Icons.Rounded.Equalizer,
                            highlighted = state.settings.eqEnabled,
                            onClick = onOpenEqualizer,
                            modifier = Modifier.weight(1f)
                        )
                    }
                }
            }
        }
    }
}
