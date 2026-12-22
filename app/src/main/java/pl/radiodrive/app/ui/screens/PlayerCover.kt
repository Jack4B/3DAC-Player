package pl.radiodrive.app.ui.screens

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.MenuBook
import androidx.compose.material.icons.rounded.Album
import androidx.compose.material.icons.rounded.Radio
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import pl.radiodrive.app.data.YouTubeArtwork
import pl.radiodrive.app.model.Audiobook
import pl.radiodrive.app.model.PlaybackSource
import pl.radiodrive.app.model.PlayerUiState
import pl.radiodrive.app.ui.components.CoverArtworkBox
import pl.radiodrive.app.ui.components.CoverPager
import pl.radiodrive.app.ui.components.DynamicArtworkColors
import pl.radiodrive.app.ui.components.heroTarget
import pl.radiodrive.app.ui.theme.AppShapes
import pl.radiodrive.app.ui.theme.Corners
import pl.radiodrive.app.util.TimeFormatters

/** The cover as big as fits, moved with a finger, with the spectrum over it. */
@Composable
internal fun PlayerCover(
    state: PlayerUiState,
    liveSpectrum: () -> FloatArray,
    onTogglePlayPause: () -> Unit,
    onSkipNext: () -> Unit,
    onSkipPrevious: () -> Unit,
    onSeekDelta: (Long) -> Unit,
    onJumpToQueueIndex: (Int, Boolean) -> Unit,
    onOpenBookOptions: (Audiobook) -> Unit,
    isRadio: Boolean,
    isMusic: Boolean,
    isBook: Boolean,
    book: Audiobook?,
    hasSpectrum: Boolean,
    isEpisode: Boolean,
    isWideArt: Boolean,
    tapFeedbackLabel: String?,
    showTapFeedback: (String) -> Unit,
    liveRemainingBookMs: Long,
    neighbours: Pair<NeighbourCover?, NeighbourCover?>,
    dynamicColors: DynamicArtworkColors,
    isLandscape: Boolean,
    modifier: Modifier
) {
    BoxWithConstraints(
        modifier = modifier,
        contentAlignment = Alignment.Center
    ) {
        // as big as fits: the controls below take their height first
        val coverSize = minOf(maxWidth, maxHeight, 440.dp).coerceAtLeast(100.dp)
        val wideWidth = minOf(maxWidth, maxHeight * 16f / 9f, 600.dp).coerceAtLeast(160.dp)
        CoverPager(
            itemKey = when {
                isMusic -> "${state.currentQueueIndex}|${state.currentTrack?.uriString}"
                isRadio -> state.currentStation?.id
                else -> null
            },
            hasPrevious = neighbours.first != null,
            hasNext = neighbours.second != null,
            // a book has no next cover: a swipe jumps in time
            stepWithoutNeighbour = isBook,
            clipToCover = isLandscape,
            onStep = { step ->
                when {
                    isBook -> {
                        onSeekDelta(if (step > 0) 30_000L else -15_000L)
                        showTapFeedback(if (step > 0) "+30 s ↻" else "↺ -15 s")
                    }
                    step > 0 -> onSkipNext()
                    // "previous" would start a song again from its beginning; here the one before was picked
                    isMusic -> onJumpToQueueIndex(state.previousQueueIndex, false)
                    else -> onSkipPrevious()
                }
            },
            neighbour = { step ->
                (if (step > 0) neighbours.second else neighbours.first)?.let {
                    CoverArtworkBox(
                        artworkPathOrUrl = it.artwork,
                        fallbackLabel = it.label,
                        fallbackIcon = if (isRadio) Icons.Rounded.Radio else Icons.Rounded.Album,
                        cornerRadius = Corners.large,
                        brandColorHex = it.brandColor,
                        isLogoMode = isRadio,
                        modifier = Modifier.fillMaxSize()
                    )
                }
            },
            modifier = Modifier
                .then(if (isWideArt) Modifier.size(wideWidth, wideWidth * 9f / 16f) else Modifier.size(coverSize))
                .testTag("player_cover")
                .heroTarget(Corners.large)
        ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .clip(AppShapes.large)
                .border(
                    1.5.dp,
                    Brush.linearGradient(
                        listOf(
                            Color.White.copy(alpha = 0.34f),
                            dynamicColors.primaryGlow.copy(alpha = if (state.isPlaying) 0.65f else 0.22f),
                            Color.White.copy(alpha = 0.08f)
                        )
                    ),
                    AppShapes.large
                )
                .pointerInput(state.activeSource, book?.id, isEpisode) {
                    detectTapGestures(
                        onTap = {
                            if (isBook && book != null) onOpenBookOptions(book)
                        },
                        onDoubleTap = { offset ->
                            val w = size.width.coerceAtLeast(1)
                            val frac = offset.x / w.toFloat()
                            val label = when {
                                !isRadio && frac < 0.34f -> {
                                    val delta = if (isBook || isEpisode) -15_000L else -10_000L
                                    onSeekDelta(delta)
                                    if (isBook || isEpisode) "↺ -15 s" else "↺ -10 s"
                                }
                                !isRadio && frac > 0.66f -> {
                                    val delta = if (isBook || isEpisode) 30_000L else 10_000L
                                    onSeekDelta(delta)
                                    if (isBook || isEpisode) "+30 s ↻" else "+10 s ↻"
                                }
                                else -> {
                                    onTogglePlayPause()
                                    if (state.isPlaying) "Pauza" else "Odtwarzanie"
                                }
                            }
                            showTapFeedback(label)
                        }
                    )
                }
        ) {
            CoverArtworkBox(
                artworkPathOrUrl = if (isWideArt) YouTubeArtwork.wide(state.liveArtworkPath) else state.liveArtworkPath,
                fallbackArtworkUrl = if (isWideArt) state.liveArtworkPath else "",
                fallbackLabel = when (state.activeSource) {
                    PlaybackSource.RADIO -> state.currentStation?.code ?: "357"
                    PlaybackSource.OFFLINE -> state.currentQueueTitle.ifBlank { "MP3" }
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

            // Real-time 64-bit FFT 16-Band Live Audio Spectrum overlay (FLAC, MP3, Audiobooks & Radio!)
            if (state.isPlaying && hasSpectrum) {
                Canvas(
                    modifier = Modifier
                        .align(Alignment.BottomCenter)
                        .fillMaxWidth()
                        .height(if (isLandscape) 34.dp else 42.dp)
                        .background(
                            Brush.verticalGradient(
                                listOf(Color.Transparent, Color.Black.copy(alpha = 0.56f))
                            )
                        )
                        .padding(horizontal = 14.dp, vertical = 6.dp)
                ) {
                    val bands = liveSpectrum()
                    val count = bands.size.coerceAtLeast(1)
                    val gap = 3.dp.toPx()
                    val barW = ((size.width - gap * (count - 1)) / count).coerceAtLeast(2f)
                    val maxH = size.height
                    for (i in 0 until count) {
                        val mag = bands[i].coerceIn(0.06f, 1f)
                        val h = maxH * mag
                        drawRoundRect(
                            color = dynamicColors.primaryGlow.copy(alpha = 0.88f),
                            topLeft = Offset(i * (barW + gap), maxH - h),
                            size = Size(barW, h),
                            cornerRadius = CornerRadius(barW / 2f, barW / 2f)
                        )
                    }
                }
            }

            // Instant Double-Tap visual feedback pill
            tapFeedbackLabel?.let { lbl ->
                Surface(
                    shape = AppShapes.pill,
                    color = Color.Black.copy(alpha = 0.72f),
                    modifier = Modifier.align(Alignment.Center)
                ) {
                    Text(
                        text = lbl,
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                        color = Color.White,
                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp)
                    )
                }
            }

            // on a small screen it would cover the picture
            if (isBook && book != null && coverSize >= 180.dp) {
                Surface(
                    shape = AppShapes.small,
                    color = Color.Black.copy(alpha = 0.72f),
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .padding(10.dp)
                ) {
                    Text(
                        text = "Do końca: ${TimeFormatters.formatRemainingHms(liveRemainingBookMs, state.playbackSpeed)}",
                        style = MaterialTheme.typography.labelMedium,
                        color = Color.White,
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                    )
                }
            }
        }
        }
    }
}
