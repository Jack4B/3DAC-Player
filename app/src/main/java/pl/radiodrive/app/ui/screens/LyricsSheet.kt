package pl.radiodrive.app.ui.screens

import android.content.ClipData
import android.content.ClipboardManager
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.Fullscreen
import androidx.compose.material.icons.rounded.Lyrics
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import java.util.Locale
import kotlin.math.abs
import pl.radiodrive.app.data.LrcParser
import pl.radiodrive.app.data.LyricsResult
import pl.radiodrive.app.ui.components.LocalPlaybackPositionMs
import pl.radiodrive.app.ui.components.rememberExpandedSheetState
import pl.radiodrive.app.ui.theme.AppShapes
import pl.radiodrive.app.util.TimeFormatters
import pl.radiodrive.app.util.quietly

data class LyricsUiState(
    val isOpen: Boolean = false,
    val isLoading: Boolean = false,
    val queryTitle: String = "",
    val queryArtist: String = "",
    val canSeekToLine: Boolean = false,
    /** The song playing now, when these are its words. */
    val trackUri: String? = null,
    /** How much later they are shown (ms). */
    val offsetMs: Int = 0,
    val result: LyricsResult? = null,
    val error: String? = null
)

/** Words that run ahead of the song or lag behind it: moved by half a second, remembered for this song. */
@Composable
internal fun LyricsOffsetRow(offsetMs: Int, onMove: (Int) -> Unit, modifier: Modifier = Modifier) {
    Row(modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.Center) {
        TextButton(onClick = { onMove(-LrcParser.OFFSET_STEP_MS) }, modifier = Modifier.semantics { contentDescription = "Tekst o pół sekundy wcześniej" }) { Text("−0,5 s") }
        TextButton(onClick = { onMove(0) }, enabled = offsetMs != 0) {
            Text(
                if (offsetMs == 0) "Tekst nie w porę? Przesuń" else lyricsOffsetLabel(offsetMs),
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        TextButton(onClick = { onMove(LrcParser.OFFSET_STEP_MS) }, modifier = Modifier.semantics { contentDescription = "Tekst o pół sekundy później" }) { Text("+0,5 s") }
    }
}

internal fun lyricsOffsetLabel(offsetMs: Int): String {
    val seconds = "%.1f".format(Locale.forLanguageTag("pl-PL"), abs(offsetMs) / 1000f)
    return "$seconds s ${if (offsetMs < 0) "wcześniej" else "później"} · Cofnij"
}

/**
 * Karaoke-style Synced LRC & Plain Lyrics bottom sheet.
 * - Auto-scrolls smoothly to the active timestamped lyric line during offline playback.
 * - Tap any synced line to jump straight to that moment in the track.
 * - Works for live Radio ICY tracks as well as offline FLAC/MP3 tracks.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun LyricsSheet(
    lyricsState: LyricsUiState,
    onDismiss: () -> Unit,
    onRetrySearch: (artist: String, title: String) -> Unit,
    onSeekToMs: (Long) -> Unit,
    onCopiedNotice: (String) -> Unit,
    /** Null when these are not the words of the song playing now. */
    onFullScreen: (() -> Unit)? = null,
    /** Shows the words this much (ms) later; 0 takes the correction back. */
    onMove: (Int) -> Unit = {}
) {
    val currentPositionMs = LocalPlaybackPositionMs.current.value
    val context = LocalContext.current
    val sheetState = rememberExpandedSheetState()
    var showSearchEditor by remember { mutableStateOf(false) }
    var artistDraft by remember(lyricsState.queryArtist) { mutableStateOf(lyricsState.queryArtist) }
    var titleDraft by remember(lyricsState.queryTitle) { mutableStateOf(lyricsState.queryTitle) }

    val listState = rememberLazyListState()
    val syncedLines = lyricsState.result?.syncedLines.orEmpty()
    val activeIdx = remember(syncedLines, currentPositionMs, lyricsState.canSeekToLine) {
        if (lyricsState.canSeekToLine && syncedLines.isNotEmpty()) {
            LrcParser.activeLineIndex(syncedLines, currentPositionMs)
        } else -1
    }

    LaunchedEffect(activeIdx) {
        if (activeIdx >= 0 && syncedLines.isNotEmpty()) {
            val target = (activeIdx - 2).coerceAtLeast(0)
            quietly { listState.animateScrollToItem(target) }
        }
    }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = MaterialTheme.colorScheme.surface
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .padding(horizontal = 20.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            // Header
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    modifier = Modifier.weight(1f),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Lyrics,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary
                    )
                    Column {
                        Text(
                            text = lyricsState.result?.trackTitle?.ifBlank { lyricsState.queryTitle }
                                ?: lyricsState.queryTitle.ifBlank { "Tekst piosenki" },
                            style = MaterialTheme.typography.titleLarge,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        val sub = listOf(
                            lyricsState.result?.artistName?.ifBlank { lyricsState.queryArtist } ?: lyricsState.queryArtist,
                            lyricsState.result?.sourceLabel.orEmpty()
                        ).filter { it.isNotBlank() }.joinToString(" · ")
                        if (sub.isNotBlank()) {
                            Text(
                                text = sub,
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.primary,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                }

                Row {
                    if (onFullScreen != null && lyricsState.canSeekToLine && syncedLines.isNotEmpty()) {
                        IconButton(onClick = onFullScreen) {
                            Icon(Icons.Rounded.Fullscreen, contentDescription = "Tekst na cały ekran")
                        }
                    }
                    if (lyricsState.result?.hasAnyLyrics == true && !lyricsState.result.isInstrumental) {
                        IconButton(onClick = {
                            val fullText = if (lyricsState.result.plainLyrics.isNotBlank()) {
                                lyricsState.result.plainLyrics
                            } else {
                                lyricsState.result.syncedLines.joinToString("\n") { it.text }
                            }
                            val cb = context.getSystemService(ClipboardManager::class.java)
                            cb?.setPrimaryClip(ClipData.newPlainText("RadioDrive Lyrics", fullText))
                            onCopiedNotice("Skopiowano tekst utworu do schowka.")
                        }) {
                            Icon(Icons.Rounded.ContentCopy, contentDescription = "Kopiuj tekst")
                        }
                    }
                    IconButton(onClick = { showSearchEditor = !showSearchEditor }) {
                        Icon(
                            Icons.Rounded.Search,
                            contentDescription = "Zmień zapytanie",
                            tint = if (showSearchEditor) MaterialTheme.colorScheme.primary
                            else MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }

            // Optional manual search editor for messy tags or radio titles
            AnimatedVisibility(visible = showSearchEditor) {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedTextField(
                            value = artistDraft,
                            onValueChange = { artistDraft = it },
                            label = { Text("Artysta") },
                            singleLine = true,
                            shape = AppShapes.medium,
                            modifier = Modifier.weight(1f)
                        )
                        OutlinedTextField(
                            value = titleDraft,
                            onValueChange = { titleDraft = it },
                            label = { Text("Tytuł") },
                            singleLine = true,
                            shape = AppShapes.medium,
                            modifier = Modifier.weight(1f)
                        )
                    }
                    Button(
                        onClick = {
                            onRetrySearch(artistDraft.trim(), titleDraft.trim())
                            showSearchEditor = false
                        },
                        shape = AppShapes.medium,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text("Szukaj tekstu w LRCLIB")
                    }
                }
            }

            when {
                lyricsState.isLoading -> {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(260.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Column(
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            CircularProgressIndicator()
                            Text(
                                text = "Szukam zsynchronizowanego tekstu (LRCLIB)...",
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }

                lyricsState.result?.isInstrumental == true -> {
                    Surface(
                        shape = AppShapes.large,
                        color = MaterialTheme.colorScheme.surfaceContainer,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(
                            modifier = Modifier.padding(28.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Icon(
                                Icons.Rounded.MusicNote,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(36.dp)
                            )
                            Text("Utwór instrumentalny", style = MaterialTheme.typography.titleMedium)
                            Text(
                                text = "Ten utwór nie zawiera ścieżki wokalnej.",
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                    Spacer(modifier = Modifier.height(12.dp))
                }

                syncedLines.isNotEmpty() -> {
                    if (lyricsState.canSeekToLine) {
                        Text(
                            text = "Dotknij dowolnego wersu, aby przeskoczyć w utworze",
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    if (lyricsState.trackUri != null) LyricsOffsetRow(lyricsState.offsetMs, onMove)
                    LazyColumn(
                        state = listState,
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(420.dp),
                        contentPadding = PaddingValues(vertical = 12.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        itemsIndexed(syncedLines, key = { idx, _ -> idx }) { idx, line ->
                            val isActive = idx == activeIdx
                            val textColor by animateColorAsState(
                                targetValue = when {
                                    isActive -> MaterialTheme.colorScheme.primary
                                    activeIdx >= 0 && idx < activeIdx -> MaterialTheme.colorScheme.onSurface.copy(alpha = 0.42f)
                                    else -> MaterialTheme.colorScheme.onSurface.copy(alpha = if (lyricsState.canSeekToLine) 0.72f else 0.92f)
                                },
                                animationSpec = tween(220),
                                label = "lyric_color"
                            )
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable(enabled = lyricsState.canSeekToLine) {
                                        onSeekToMs(line.timeMs)
                                    }
                                    .padding(vertical = if (isActive) 6.dp else 2.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                Text(
                                    text = TimeFormatters.formatTimestamp(line.timeMs),
                                    style = MaterialTheme.typography.labelMedium,
                                    color = if (isActive) MaterialTheme.colorScheme.primary
                                    else MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.55f),
                                    modifier = Modifier.width(42.dp)
                                )
                                Text(
                                    text = line.text,
                                    style = if (isActive) MaterialTheme.typography.titleLarge else MaterialTheme.typography.bodyLarge,
                                    fontWeight = if (isActive) FontWeight.Bold else FontWeight.Normal,
                                    color = textColor,
                                    lineHeight = if (isActive) 28.sp else 23.sp,
                                    modifier = Modifier.weight(1f)
                                )
                            }
                        }
                    }
                }

                !lyricsState.result?.plainLyrics.isNullOrBlank() -> {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(420.dp)
                            .verticalScroll(rememberScrollState())
                            .padding(vertical = 6.dp)
                    ) {
                        Text(
                            text = lyricsState.result.plainLyrics,
                            style = MaterialTheme.typography.bodyLarge,
                            lineHeight = 26.sp,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        Spacer(modifier = Modifier.height(20.dp))
                    }
                }

                else -> {
                    Surface(
                        shape = AppShapes.large,
                        color = MaterialTheme.colorScheme.surfaceContainer,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(
                            modifier = Modifier.padding(22.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Text(
                                text = lyricsState.error ?: "Nie znaleziono tekstu dla tego utworu.",
                                style = MaterialTheme.typography.bodyLarge,
                                textAlign = TextAlign.Center,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            Button(
                                onClick = { showSearchEditor = true },
                                shape = AppShapes.medium
                            ) {
                                Icon(Icons.Rounded.Search, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(modifier = Modifier.width(6.dp))
                                Text("Wpisz artystę / tytuł ręcznie")
                            }
                        }
                    }
                    Spacer(modifier = Modifier.height(12.dp))
                }
            }
        }
    }
}
