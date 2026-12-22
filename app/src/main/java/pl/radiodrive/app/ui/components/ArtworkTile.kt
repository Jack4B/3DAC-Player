package pl.radiodrive.app.ui.components

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.MenuBook
import androidx.compose.material.icons.rounded.Album
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.ScaleFactor
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import coil3.compose.AsyncImage
import java.io.File
import kotlin.math.absoluteValue
import pl.radiodrive.app.data.YouTubeArtwork
import pl.radiodrive.app.ui.theme.AppShapes
import pl.radiodrive.app.ui.theme.Corners

private val TileGradients = listOf(
    listOf(Color(0xFF0F766E), Color(0xFF134E4A)),
    listOf(Color(0xFF1D4ED8), Color(0xFF1E3A8A)),
    listOf(Color(0xFFB45309), Color(0xFF78350F)),
    listOf(Color(0xFF7E22CE), Color(0xFF4C1D95)),
    listOf(Color(0xFFBE123C), Color(0xFF881337)),
    listOf(Color(0xFF0369A1), Color(0xFF0C4A6E)),
    listOf(Color(0xFF3F6212), Color(0xFF1A2E05)),
    listOf(Color(0xFF334155), Color(0xFF0F172A))
)

/**
 * Displays a local cached cover file or remote station logo via Coil,
 * with crisp brand-colored monogram fallback when offline or loading fails.
 */
@Composable
fun CoverArtworkBox(
    artworkPathOrUrl: String,
    fallbackLabel: String,
    modifier: Modifier = Modifier,
    fallbackIcon: ImageVector = Icons.Rounded.Album,
    cornerRadius: Dp = Corners.medium,
    brandColorHex: Long? = null,
    isLogoMode: Boolean = false,
    /** Shown when [artworkPathOrUrl] cannot be loaded (e.g. no sharper picture of an old video). */
    fallbackArtworkUrl: String = ""
) {
    val palette = if (brandColorHex != null) {
        val base = Color(brandColorHex)
        listOf(base, base.copy(alpha = 0.82f))
    } else {
        TileGradients[(fallbackLabel.hashCode().absoluteValue) % TileGradients.size]
    }

    var firstFailed by remember(artworkPathOrUrl) { mutableStateOf(false) }
    var imageFailed by remember(artworkPathOrUrl) { mutableStateOf(false) }
    val art = if (firstFailed) fallbackArtworkUrl else artworkPathOrUrl
    val hasValidArt = !imageFailed && art.isNotBlank() && (art.startsWith("http") || File(art).exists())

    Box(
        modifier = modifier
            .clip(RoundedCornerShape(cornerRadius))
            .background(
                if (hasValidArt && isLogoMode) Brush.linearGradient(listOf(Color.White, Color(0xFFF3F4F6)))
                else Brush.linearGradient(palette)
            )
            .then(
                if (hasValidArt && isLogoMode) {
                    Modifier.border(1.dp, MaterialTheme.colorScheme.outlineVariant, RoundedCornerShape(cornerRadius))
                } else Modifier
            ),
        contentAlignment = Alignment.Center
    ) {
        if (hasValidArt) {
            val model: Any = if (art.startsWith("http")) art else File(art)
            AsyncImage(
                model = model,
                contentDescription = fallbackLabel,
                contentScale = when {
                    isLogoMode -> ContentScale.Fit
                    YouTubeArtwork.isLetterboxed(art) -> CropLetterbox
                    else -> ContentScale.Crop
                },
                onError = { if (!firstFailed && fallbackArtworkUrl.isNotBlank()) firstFailed = true else imageFailed = true },
                modifier = if (isLogoMode) Modifier.fillMaxSize().padding(4.dp) else Modifier.fillMaxSize()
            )
        } else {
            BoxWithConstraints(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            // a small cover has room for the icon only
            val iconSize = if (isLogoMode && maxHeight < 100.dp) 18.dp else (maxHeight * 0.2f).coerceIn(28.dp, 84.dp)
            val withLabel = maxHeight >= 52.dp * LocalDensity.current.fontScale.coerceAtLeast(1f)
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                modifier = Modifier.padding(if (withLabel) 6.dp else 2.dp)
            ) {
                Icon(
                    imageVector = fallbackIcon,
                    contentDescription = null,
                    tint = Color.White.copy(alpha = 0.9f),
                    modifier = Modifier.size(iconSize)
                )
                if (withLabel) Spacer(modifier = Modifier.height(2.dp))
                if (withLabel) Text(
                    text = fallbackLabel.take(4).trim().uppercase(),
                    style = if (iconSize > 48.dp) MaterialTheme.typography.headlineMedium else MaterialTheme.typography.labelMedium,
                    color = Color.White,
                    fontWeight = FontWeight.ExtraBold,
                    maxLines = 1
                )
            }
            }
        }
    }
}

/** Crop for a 4:3 picture whose 16:9 frame sits between black bars: the bars stay outside. */
private object CropLetterbox : ContentScale {
    override fun computeScaleFactor(
        srcSize: Size,
        dstSize: Size
    ): ScaleFactor {
        val scale = maxOf(dstSize.width / srcSize.width, dstSize.height / (srcSize.height * 0.75f))
        return ScaleFactor(scale, scale)
    }
}

/**
 * Spotify / Tidal / Voice-style square cover tile with tap, long-press context menu,
 * optional overflow button, quick Play FAB, and progress bar.
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun MediaCoverTileCard(
    title: String,
    subtitle: String,
    artworkPath: String,
    isActive: Boolean,
    onCardClick: () -> Unit,
    onPlayClick: () -> Unit,
    modifier: Modifier = Modifier,
    isPlaying: Boolean = false,
    isBook: Boolean = false,
    compact: Boolean = false,
    progressFraction: Float? = null,
    badgeText: String? = null,
    onLongClick: (() -> Unit)? = null,
    /** The page that grows out of this cover, see [HeroScreen]. */
    heroKey: String? = null
) {
    val cardRadius = if (compact) Corners.medium else Corners.large
    val artRadius = if (compact) Corners.small else Corners.medium
    val innerPad = if (compact) 7.dp else 10.dp

    Surface(
        shape = RoundedCornerShape(cardRadius),
        color = if (isActive) {
            MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.55f)
        } else {
            MaterialTheme.colorScheme.surfaceContainer
        },
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(cardRadius))
            .combinedClickable(
                onClick = onCardClick,
                onLongClick = onLongClick
            )
    ) {
        Column(modifier = Modifier.padding(innerPad)) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .aspectRatio(1f)
                    .heroSource(heroKey, artRadius)
            ) {
                CoverArtworkBox(
                    artworkPathOrUrl = artworkPath,
                    fallbackLabel = title,
                    fallbackIcon = if (isBook) Icons.AutoMirrored.Rounded.MenuBook else Icons.Rounded.Album,
                    cornerRadius = artRadius,
                    modifier = Modifier.fillMaxSize()
                )

                if (!badgeText.isNullOrBlank()) {
                    Surface(
                        shape = AppShapes.small,
                        color = Color.Black.copy(alpha = 0.68f),
                        modifier = Modifier
                            .align(Alignment.TopStart)
                            .padding(if (compact) 5.dp else 8.dp)
                    ) {
                        Text(
                            text = badgeText,
                            style = MaterialTheme.typography.labelMedium,
                            color = Color.White,
                            maxLines = 1,
                            modifier = Modifier.padding(
                                horizontal = if (compact) 5.dp else 8.dp,
                                vertical = if (compact) 2.dp else 3.dp
                            )
                        )
                    }
                }

                // Top-right 3-dot quick menu button for books (same actions as long-press!)
                if (onLongClick != null) {
                    Surface(
                        onClick = onLongClick,
                        shape = CircleShape,
                        color = Color.Black.copy(alpha = 0.55f),
                        modifier = Modifier
                            .align(Alignment.TopEnd)
                            .padding(if (compact) 5.dp else 7.dp)
                            .size(if (compact) 26.dp else 30.dp)
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(
                                imageVector = Icons.Rounded.MoreVert,
                                contentDescription = "Opcje $title",
                                tint = Color.White,
                                modifier = Modifier.size(if (compact) 15.dp else 18.dp)
                            )
                        }
                    }
                }

                Surface(
                    onClick = onPlayClick,
                    shape = CircleShape,
                    color = MaterialTheme.colorScheme.primary,
                    shadowElevation = 4.dp,
                    modifier = Modifier
                        .align(Alignment.BottomEnd)
                        .padding(if (compact) 5.dp else 8.dp)
                        .size(if (compact) 32.dp else 40.dp)
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        if (isActive && isPlaying) {
                            AnimatedAudioBars(
                                isPlaying = true,
                                color = MaterialTheme.colorScheme.onPrimary,
                                maxHeight = if (compact) 12.dp else 15.dp,
                                barWidth = if (compact) 2.2.dp else 2.6.dp
                            )
                        } else {
                            Icon(
                                imageVector = Icons.Rounded.PlayArrow,
                                contentDescription = "Odtwórz $title",
                                tint = MaterialTheme.colorScheme.onPrimary,
                                modifier = Modifier.size(if (compact) 20.dp else 24.dp)
                            )
                        }
                    }
                }
            }

            if (progressFraction != null) {
                Spacer(modifier = Modifier.height(if (compact) 6.dp else 8.dp))
                LinearProgressIndicator(
                    progress = { progressFraction.coerceIn(0f, 1f) },
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(4.dp)
                        .clip(AppShapes.bar),
                    color = MaterialTheme.colorScheme.primary,
                    trackColor = MaterialTheme.colorScheme.surfaceContainerHigh
                )
            }

            Spacer(modifier = Modifier.height(if (compact) 6.dp else 8.dp))
            Text(
                text = title,
                style = if (compact) MaterialTheme.typography.labelLarge else MaterialTheme.typography.titleMedium,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                text = subtitle,
                style = if (compact) MaterialTheme.typography.labelMedium else MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}
