package pl.radiodrive.app.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.PlaylistPlay
import androidx.compose.material.icons.rounded.UnfoldMore
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex
import kotlinx.coroutines.delay
import pl.radiodrive.app.data.PlayOrder
import pl.radiodrive.app.data.PodcastCodec
import pl.radiodrive.app.model.OfflineTrack
import pl.radiodrive.app.model.PlayerUiState
import pl.radiodrive.app.model.RepeatModeOption
import pl.radiodrive.app.ui.components.LocalPlaybackPositionMs
import pl.radiodrive.app.ui.components.rememberExpandedSheetState
import pl.radiodrive.app.ui.theme.AppShapes
import pl.radiodrive.app.util.TimeFormatters
import pl.radiodrive.app.util.plural
import pl.radiodrive.app.util.stableKeys

/** What can be done to the queue in the player. */
class QueueActions(
    /** Plays the track at this place of the queue. */
    val play: (index: Int) -> Unit = {},
    val remove: (index: Int, uri: String) -> Unit = { _, _ -> },
    /** Places in the order the queue plays in. */
    val move: (from: Int, to: Int, uri: String) -> Unit = { _, _, _ -> },
    val putBack: (track: OfflineTrack, index: Int, position: Int) -> Unit = { _, _, _ -> }
)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun MusicQueueSheet(state: PlayerUiState, actions: QueueActions, onDismiss: () -> Unit) {
    val pickPlaylist = LocalPlaylistPicker.current
    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = rememberExpandedSheetState()) {
        MusicQueue(
            state, actions,
            onPlay = { actions.play(it); onDismiss() },
            onSaveAsPlaylist = pickPlaylist?.let { pick -> { tracks -> onDismiss(); pick(tracks) } },
            modifier = Modifier.navigationBarsPadding().padding(horizontal = 14.dp)
        )
    }
}

private class RemovedTrack(val track: OfflineTrack, val index: Int, val position: Int)

/** The queue in the order it plays, which can be changed: sideways to take off or play next, held to move. */
@Composable
internal fun MusicQueue(
    state: PlayerUiState,
    actions: QueueActions,
    onPlay: (index: Int) -> Unit,
    onSaveAsPlaylist: ((List<OfflineTrack>) -> Unit)?,
    modifier: Modifier = Modifier
) {
    val tracks = state.currentQueueTracks
    /** Place in the queue of each row. */
    val places = remember(tracks, state.queuePlayOrder) { PlayOrder.shown(tracks.size, state.queuePlayOrder) }
    val shown = remember(tracks, places) { places.map { tracks[it] } }
    val keys = remember(shown) { shown.stableKeys { it.uriString } }
    val now = places.indexOf(state.currentQueueIndex)
    // what follows an episode comes from "Do posłuchania" and is changed there
    val episodes = PodcastCodec.isPodcastTrack(tracks.getOrNull(state.currentQueueIndex))
    var removed by remember { mutableStateOf<RemovedTrack?>(null) }
    LaunchedEffect(removed) {
        if (removed != null) {
            delay(UNDO_MS)
            removed = null
        }
    }
    val list = rememberLazyListState(initialFirstVisibleItemIndex = (now - 1).coerceAtLeast(0))
    val drag = rememberQueueDrag(list)
    val order = drag.shown(keys)
    val rowOf = remember(keys) { keys.withIndex().associate { (i, key) -> key to i } }
    val place = { key: String, before: String? ->
        rowOf[key]?.let { from ->
            val target = before?.let(rowOf::get) ?: keys.size
            // taken out first, everything below it goes up by one
            actions.move(from, if (target > from) target - 1 else target, shown[from].uriString)
        }
        Unit
    }

    Column(modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        QueueHeader(state, shown, now, episodes, onSaveAsPlaylist)
        LazyColumn(
            state = list,
            modifier = Modifier.fillMaxWidth().weight(1f, fill = false),
            contentPadding = PaddingValues(bottom = 8.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            items(order, key = { QueueDrag.KEY + it }) { key ->
                val row = rowOf.getValue(key)
                val track = shown[row]
                MusicQueueRow(
                    number = order.indexOf(key) + 1,
                    track = track,
                    playsNow = row == now,
                    fixed = episodes,
                    key = key, saved = keys, drag = drag,
                    onPlay = { onPlay(places[row]) },
                    onPlace = place,
                    onPlayNext = {
                        // coming from above the one that plays, that one goes up
                        if (now >= 0) actions.move(row, if (row < now) now else now + 1, track.uriString)
                    },
                    onRemove = {
                        actions.remove(places[row], track.uriString)
                        removed = RemovedTrack(track, places[row], row)
                    },
                    modifier = if (drag.held == key) Modifier else Modifier.animateItem()
                )
            }
        }
        val gone = removed
        if (gone != null) {
            UndoBar("Usunięto z kolejki: ${gone.track.title}", onUndo = { removed = null; actions.putBack(gone.track, gone.index, gone.position) }, Modifier.padding(bottom = 8.dp))
        } else if (shown.size > 1 && !episodes) {
            Box(Modifier.padding(bottom = 12.dp)) { SwipeHint("W lewo – usuń, w prawo – zagraj następne. Przytrzymaj, aby przenieść.") }
        }
    }
}

@Composable
private fun QueueHeader(state: PlayerUiState, shown: List<OfflineTrack>, now: Int, episodes: Boolean, onSaveAsPlaylist: ((List<OfflineTrack>) -> Unit)?) {
    val position = LocalPlaybackPositionMs.current
    val music = remember(shown) { shown.filterNot { PodcastCodec.isPodcastTrack(it) } }
    // the minutes change far less often than the position
    val left by remember(shown, now, position) {
        derivedStateOf { PlayOrder.leftMs(shown, now, position.value).takeIf { it >= MINUTE_MS }?.let { TimeFormatters.formatCompactRemaining(it) } }
    }
    val total = remember(shown) { PlayOrder.leftMs(shown, 0, 0L).takeIf { it >= MINUTE_MS }?.let { TimeFormatters.formatCompactRemaining(it) } }
    Column(Modifier.padding(horizontal = 4.dp)) {
        Text(state.currentQueueTitle.ifBlank { "Kolejka" }, style = MaterialTheme.typography.titleLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
        Text(
            listOfNotNull(
                if (episodes) plural(shown.size, "odcinek", "odcinki", "odcinków") else plural(shown.size, "utwór", "utwory", "utworów"),
                // repeated, it has no end; episodes have their own speed and place
                if (!episodes && state.settings.repeatMode == RepeatModeOption.OFF) left?.let { "do końca $it" } else total?.let { "razem $it" },
                "losowo".takeIf { state.queuePlayOrder.isNotEmpty() }
            ).joinToString(" · "),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        if (onSaveAsPlaylist != null && !episodes && music.isNotEmpty()) {
            TextButton(onClick = { onSaveAsPlaylist(music) }, contentPadding = PaddingValues(horizontal = 0.dp)) { Text("Zapisz jako playlistę") }
        }
    }
}

@Composable
private fun MusicQueueRow(
    number: Int,
    track: OfflineTrack,
    playsNow: Boolean,
    /** Cannot be moved or taken off. */
    fixed: Boolean,
    key: String,
    saved: List<String>,
    drag: QueueDrag,
    onPlay: () -> Unit,
    onPlace: (String, String?) -> Unit,
    onPlayNext: () -> Unit,
    onRemove: () -> Unit,
    modifier: Modifier = Modifier
) {
    val held = drag.held == key
    val haptics = LocalHapticFeedback.current
    val colors = MaterialTheme.colorScheme
    val quiet = if (playsNow) colors.onPrimaryContainer else colors.onSurfaceVariant
    val at = saved.indexOf(key)
    val right = SwipeAction("Zagraj następne", Icons.AutoMirrored.Rounded.PlaylistPlay, run = onPlayNext)
    val left = swipeRemove("Usuń z kolejki", onRemove)
    SwipeRow(
        // what plays stays
        enabled = drag.held == null && !playsNow && !fixed, right = right, left = left,
        modifier = modifier.then(if (held) Modifier.zIndex(1f).graphicsLayer { translationY = drag.offsetOf(key) } else Modifier)
    ) {
        Surface(
            onClick = onPlay,
            shape = AppShapes.medium,
            color = if (playsNow) colors.primaryContainer else if (held) colors.surfaceContainerHighest else colors.surfaceContainerHigh,
            shadowElevation = if (held) 8.dp else 0.dp,
            modifier = Modifier.fillMaxWidth().semantics {
                // the same without dragging and swiping (TalkBack)
                if (!fixed) customActions = buildList {
                    if (at > 0) add(CustomAccessibilityAction("Wyżej") { onPlace(key, saved[at - 1]); true })
                    if (at < saved.lastIndex) add(CustomAccessibilityAction("Niżej") { onPlace(key, saved.getOrNull(at + 2)); true })
                    if (!playsNow) addAll(swipeAccessibility(right, left))
                }
            }
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = (if (fixed) Modifier else Modifier.queueDrag(drag, key, saved, haptics, onPlace)).padding(start = 14.dp, top = 8.dp, bottom = 8.dp)
            ) {
                Column(Modifier.weight(1f)) {
                    Text(
                        "$number. ${track.title}",
                        style = MaterialTheme.typography.bodyLarge,
                        fontWeight = if (playsNow) FontWeight.Bold else FontWeight.Normal,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    if (track.artist.isNotBlank()) {
                        Text(track.artist, style = MaterialTheme.typography.bodyMedium, color = quiet, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                }
                if (track.durationMs > 0L) {
                    Text(
                        TimeFormatters.formatTimestamp(track.durationMs),
                        style = MaterialTheme.typography.labelMedium,
                        color = quiet,
                        modifier = Modifier.padding(start = 8.dp)
                    )
                }
                Box(contentAlignment = Alignment.Center, modifier = Modifier.size(width = HANDLE_WIDTH, height = 44.dp).testTag("queue_handle")) {
                    if (saved.size > 1 && !fixed) Icon(Icons.Rounded.UnfoldMore, contentDescription = null, tint = quiet)
                }
            }
        }
    }
}

private const val UNDO_MS = 6_000L
private const val MINUTE_MS = 60_000L
