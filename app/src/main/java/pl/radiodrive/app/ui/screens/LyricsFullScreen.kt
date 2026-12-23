package pl.radiodrive.app.ui.screens

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.collectIsDraggedAsState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.displayCutoutPadding
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AvTimer
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.SkipNext
import androidx.compose.material.icons.rounded.SkipPrevious
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.delay
import pl.radiodrive.app.data.LrcParser
import pl.radiodrive.app.data.LyricLine
import pl.radiodrive.app.model.PlaybackSource
import pl.radiodrive.app.model.PlayerUiState
import pl.radiodrive.app.ui.components.DynamicAmbientMeshBackground
import pl.radiodrive.app.ui.components.LocalPlaybackPositionMs
import pl.radiodrive.app.ui.components.PrecisionSeekBar
import pl.radiodrive.app.ui.components.rememberDynamicArtworkColors
import pl.radiodrive.app.ui.components.rememberPlayShape
import pl.radiodrive.app.util.quietly

/** After scrolling by hand the text waits this long before it follows the song again. */
private const val FOLLOW_AGAIN_MS = 4_000L

/**
 * The words of the song playing now, on the whole screen: the line being sung is bright and in the
 * middle, and in files with times of single words it fills up word by word. A tap on a line goes there.
 */
@Composable
fun LyricsFullScreen(
    state: PlayerUiState,
    lines: List<LyricLine>,
    onClose: () -> Unit,
    onSeekTo: (Long) -> Unit,
    onTogglePlayPause: () -> Unit,
    onSkipPrevious: () -> Unit,
    onSkipNext: () -> Unit,
    /** How much later the words are shown (ms), and a change of it; 0 takes the correction back. */
    offsetMs: Int = 0,
    onMove: (Int) -> Unit = {}
) {
    var moving by rememberSaveable { mutableStateOf(offsetMs != 0) }
    val hasWords = state.activeSource == PlaybackSource.OFFLINE && lines.isNotEmpty()
    val colors = rememberDynamicArtworkColors(state.liveArtworkPath)
    Surface(color = MaterialTheme.colorScheme.background, modifier = Modifier.fillMaxSize()) {
        Box(Modifier.fillMaxSize()) {
            DynamicAmbientMeshBackground(colors = colors, isPlaying = state.isPlaying)
            Column(
                Modifier.fillMaxSize().statusBarsPadding().navigationBarsPadding().displayCutoutPadding()
            ) {
                Row(Modifier.fillMaxWidth().padding(start = 24.dp, end = 8.dp, top = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text(
                            state.currentTrack?.title ?: state.liveTitle,
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            state.currentTrack?.artist.orEmpty(),
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    if (hasWords) IconButton(onClick = { moving = !moving }) {
                        Icon(Icons.Rounded.AvTimer, contentDescription = "Przesuń tekst w czasie", tint = if (moving) MaterialTheme.colorScheme.primary else LocalContentColor.current)
                    }
                    IconButton(onClick = onClose) { Icon(Icons.Rounded.Close, contentDescription = "Zamknij tekst") }
                }
                if (hasWords && moving) LyricsOffsetRow(offsetMs, onMove)
                Box(Modifier.weight(1f).fillMaxWidth()) {
                    if (!hasWords) {
                        Text(
                            "Ten utwór nie ma tekstu z czasem wersów.\nTekst wróci, gdy zagra utwór, który go ma.",
                            style = MaterialTheme.typography.titleMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            textAlign = TextAlign.Center,
                            modifier = Modifier.align(Alignment.Center).padding(horizontal = 32.dp)
                        )
                    } else {
                        BigLines(lines, onSeekTo)
                    }
                }
                Transport(state, onSeekTo, onTogglePlayPause, onSkipPrevious, onSkipNext)
            }
        }
    }
}

@Composable
private fun BigLines(lines: List<LyricLine>, onSeekTo: (Long) -> Unit) {
    val positionMs = LocalPlaybackPositionMs.current.value
    val active = LrcParser.activeLineIndex(lines, positionMs)
    val list = rememberLazyListState()
    val dragged by list.interactionSource.collectIsDraggedAsState()
    var follow by remember { mutableStateOf(true) }
    LaunchedEffect(dragged) {
        if (dragged) follow = false else if (!follow) {
            delay(FOLLOW_AGAIN_MS)
            follow = true
        }
    }
    BoxWithConstraints(
        Modifier.fillMaxSize()
            // lines appear and leave softly at both ends
            .graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }
            .drawWithContent {
                drawContent()
                drawRect(
                    Brush.verticalGradient(0f to Color.Transparent, 0.12f to Color.Black, 0.86f to Color.Black, 1f to Color.Transparent),
                    blendMode = BlendMode.DstIn
                )
            }
    ) {
        val height = maxHeight
        // the first line starts at the place where every sung line ends up
        val top = height * 0.36f
        LaunchedEffect(active, follow, lines) {
            if (follow) quietly { list.animateScrollToItem(active.coerceAtLeast(0)) }
        }
        LazyColumn(
            state = list,
            contentPadding = PaddingValues(top = top, bottom = height * 0.6f),
            modifier = Modifier.fillMaxSize()
        ) {
            itemsIndexed(lines, key = { i, _ -> i }) { i, line ->
                BigLine(
                    line = line,
                    isActive = i == active,
                    isPast = i < active,
                    sung = if (i == active) LrcParser.sungChars(line, positionMs) else 0,
                    onClick = { follow = true; onSeekTo(line.timeMs) }
                )
            }
        }
    }
}

@Composable
private fun BigLine(line: LyricLine, isActive: Boolean, isPast: Boolean, sung: Int, onClick: () -> Unit) {
    val strength by animateFloatAsState(
        targetValue = when { isActive -> 1f; isPast -> 0.34f; else -> 0.5f },
        animationSpec = tween(320),
        label = "line"
    )
    val scale by animateFloatAsState(if (isActive) 1f else 0.9f, tween(320), label = "line_scale")
    val color = MaterialTheme.colorScheme.onSurface
    Text(
        // only the sung part of the line is bright, when the file says which part that is
        text = if (!isActive || sung >= line.text.length) buildAnnotatedString { append(line.text) } else buildAnnotatedString {
            append(line.text.take(sung))
            withStyle(SpanStyle(color = color.copy(alpha = 0.5f))) { append(line.text.drop(sung)) }
        },
        style = MaterialTheme.typography.headlineLarge.copy(fontSize = 32.sp, lineHeight = 40.sp),
        fontWeight = FontWeight.ExtraBold,
        color = color,
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClickLabel = "Przejdź do tego wersu", onClick = onClick)
            .semantics { selected = isActive }
            .padding(horizontal = 24.dp, vertical = 10.dp)
            .graphicsLayer {
                alpha = strength
                scaleX = scale
                scaleY = scale
                transformOrigin = TransformOrigin(0f, 0.5f)
            }
    )
}

@Composable
private fun Transport(
    state: PlayerUiState,
    onSeekTo: (Long) -> Unit,
    onTogglePlayPause: () -> Unit,
    onSkipPrevious: () -> Unit,
    onSkipNext: () -> Unit
) {
    Row(
        Modifier.fillMaxWidth().background(MaterialTheme.colorScheme.background.copy(alpha = 0.35f)).padding(horizontal = 16.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        PrecisionSeekBar(
            positionMs = LocalPlaybackPositionMs.current.value,
            durationMs = state.durationMs,
            onSeekCommitted = onSeekTo,
            isPlaying = state.isPlaying,
            modifier = Modifier.weight(1f)
        )
        IconButton(onClick = onSkipPrevious) { Icon(Icons.Rounded.SkipPrevious, contentDescription = "Poprzedni") }
        FilledIconButton(onClick = onTogglePlayPause, shape = rememberPlayShape(state.isPlaying), modifier = Modifier.size(52.dp)) {
            Icon(if (state.isPlaying) Icons.Rounded.Pause else Icons.Rounded.PlayArrow, contentDescription = if (state.isPlaying) "Pauza" else "Graj")
        }
        IconButton(onClick = onSkipNext) { Icon(Icons.Rounded.SkipNext, contentDescription = "Następny") }
    }
}
