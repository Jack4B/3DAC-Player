package pl.radiodrive.app.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.List
import androidx.compose.material.icons.automirrored.rounded.VolumeUp
import androidx.compose.material.icons.rounded.BookmarkAdd
import androidx.compose.material.icons.rounded.BookmarkBorder
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Timer
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.abs
import pl.radiodrive.app.audio.SleepTimer
import pl.radiodrive.app.data.PodcastChapter
import pl.radiodrive.app.model.Audiobook
import pl.radiodrive.app.model.OfflineTrack
import pl.radiodrive.app.ui.components.ValueSlider
import pl.radiodrive.app.ui.components.rememberExpandedSheetState
import pl.radiodrive.app.ui.theme.AppShapes
import pl.radiodrive.app.util.TimeFormatters
import pl.radiodrive.app.util.stableKeys

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun UnifiedMusicQueueSheet(
    queueTitle: String,
    tracks: List<OfflineTrack>,
    currentIndex: Int,
    onSelectTrack: (Int) -> Unit,
    onDismiss: () -> Unit
) {
    val sheetState = rememberExpandedSheetState()
    val keys = remember(tracks) { tracks.stableKeys { it.uriString } }
    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = sheetState) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .padding(horizontal = 18.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Text("Kolejka: $queueTitle (${tracks.size})", style = MaterialTheme.typography.titleLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
            LazyColumn(
                modifier = Modifier.fillMaxWidth().height(360.dp),
                contentPadding = PaddingValues(bottom = 16.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                items(tracks.size, key = { keys[it] }) { idx ->
                    val t = tracks[idx]
                    val active = idx == currentIndex
                    Row(
                        modifier = Modifier
                            .animateItem()
                            .fillMaxWidth()
                            .clip(AppShapes.medium)
                            .background(
                                if (active) MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.65f)
                                else MaterialTheme.colorScheme.surfaceContainerLow
                            )
                            .clickable { onSelectTrack(idx) }
                            .padding(horizontal = 14.dp, vertical = 11.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "${idx + 1}. ${t.title}",
                                style = MaterialTheme.typography.bodyLarge,
                                fontWeight = if (active) FontWeight.Bold else FontWeight.Normal,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Text(
                                text = t.artist,
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1
                            )
                        }
                        if (t.durationMs > 0L) {
                            Text(
                                text = TimeFormatters.formatTimestamp(t.durationMs),
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun UnifiedChaptersSheet(
    book: Audiobook,
    activeChapterIdx: Int,
    currentPositionMs: Long,
    onSelectChapter: (Int) -> Unit,
    onDismiss: () -> Unit
) {
    val sheetState = rememberExpandedSheetState()
    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = sheetState) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .padding(horizontal = 18.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Text("Rozdziały (${book.chapters.size})", style = MaterialTheme.typography.titleLarge)
            LazyColumn(
                modifier = Modifier.fillMaxWidth().height(360.dp),
                contentPadding = PaddingValues(bottom = 16.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                items(book.chapters, key = { it.uriString }) { ch ->
                    val isCurrent = ch.chapterIndex == activeChapterIdx
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(AppShapes.medium)
                            .background(
                                if (isCurrent) MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.65f)
                                else MaterialTheme.colorScheme.surfaceContainerLow
                            )
                            .clickable { onSelectChapter(ch.chapterIndex) }
                            .padding(horizontal = 14.dp, vertical = 12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = ch.title,
                                style = MaterialTheme.typography.bodyLarge,
                                fontWeight = if (isCurrent) FontWeight.Bold else FontWeight.Normal,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            if (isCurrent) {
                                Text(
                                    text = "Aktualnie · ${TimeFormatters.formatTimestamp(currentPositionMs)}",
                                    style = MaterialTheme.typography.labelMedium,
                                    color = MaterialTheme.colorScheme.primary
                                )
                            }
                        }
                        if (ch.durationMs > 0L) {
                            Text(
                                text = TimeFormatters.formatTimestamp(ch.durationMs),
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun UnifiedBookmarksSheet(
    book: Audiobook,
    onJumpBookmark: (chapterIdx: Int, posMs: Long) -> Unit,
    onAddBookmark: (note: String) -> Unit,
    onDeleteBookmark: (Long) -> Unit,
    onDismiss: () -> Unit
) {
    val sheetState = rememberExpandedSheetState()
    var noteDraft by remember { mutableStateOf("") }
    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = sheetState) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .padding(horizontal = 18.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Text("Znaczniki czasu (${book.bookmarks.size})", style = MaterialTheme.typography.titleLarge)
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                OutlinedTextField(
                    value = noteDraft,
                    onValueChange = { noteDraft = it },
                    placeholder = { Text("Notatka do zakładki (opcjonalnie)...") },
                    singleLine = true,
                    shape = AppShapes.medium,
                    modifier = Modifier.weight(1f)
                )
                Button(
                    onClick = {
                        onAddBookmark(noteDraft)
                        noteDraft = ""
                    },
                    shape = AppShapes.medium,
                    modifier = Modifier.height(54.dp)
                ) {
                    Icon(Icons.Rounded.BookmarkAdd, contentDescription = "Dodaj znacznik")
                }
            }
            if (book.bookmarks.isEmpty()) {
                Box(modifier = Modifier.fillMaxWidth().height(150.dp), contentAlignment = Alignment.Center) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Icon(Icons.Rounded.BookmarkBorder, contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
                        Spacer(modifier = Modifier.height(6.dp))
                        Text("Brak znaczników czasu.", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
            } else {
                LazyColumn(
                    modifier = Modifier.fillMaxWidth().height(250.dp),
                    contentPadding = PaddingValues(bottom = 14.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    items(book.bookmarks, key = { it.id }) { bm ->
                        Surface(
                            onClick = { onJumpBookmark(bm.chapterIndex, bm.positionMs) },
                            shape = AppShapes.medium,
                            color = MaterialTheme.colorScheme.surfaceContainerLow,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = "${bm.chapterTitle} · ${TimeFormatters.formatTimestamp(bm.positionMs)}",
                                        style = MaterialTheme.typography.labelLarge,
                                        color = MaterialTheme.colorScheme.primary,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    if (bm.note.isNotBlank()) {
                                        Text(bm.note, style = MaterialTheme.typography.bodyMedium, maxLines = 2)
                                    }
                                }
                                IconButton(onClick = { onDeleteBookmark(bm.id) }) {
                                    Icon(Icons.Rounded.DeleteOutline, contentDescription = "Usuń znacznik")
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
internal fun UnifiedSpeedAudioSheet(
    speed: Float,
    skipSilence: Boolean,
    gainDb: Int,
    onSpeedChange: (Float) -> Unit,
    onAudioFxChange: (Boolean, Int) -> Unit,
    onDismiss: () -> Unit
) {
    val sheetState = rememberExpandedSheetState()
    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = sheetState) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .padding(horizontal = 20.dp, vertical = 10.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text("Prędkość odtwarzania", style = MaterialTheme.typography.titleMedium)
                Text(
                    text = String.format(Locale.US, "%.2fx", speed),
                    style = MaterialTheme.typography.titleLarge,
                    color = MaterialTheme.colorScheme.primary
                )
            }
            ValueSlider(
                value = speed.coerceIn(0.5f, 2.5f),
                onValueChange = { raw ->
                    onSpeedChange((Math.round(raw * 20f) / 20f).coerceIn(0.5f, 2.5f))
                },
                valueRange = 0.5f..2.5f
            )
            FlowRow(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                listOf(1.0f, 1.25f, 1.5f, 1.75f, 2.0f).forEach { preset ->
                    FilterChip(
                        selected = abs(speed - preset) < 0.03f,
                        onClick = { onSpeedChange(preset) },
                        label = { Text(String.format(Locale.US, "%.2gx", preset), maxLines = 1, softWrap = false) }
                    )
                }
            }
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text("Pomiń ciszę (Skip Silence)", style = MaterialTheme.typography.bodyLarge)
                    Text("Skraca przerwy lektora.", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                Switch(checked = skipSilence, onCheckedChange = { onAudioFxChange(it, gainDb) })
            }
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    Icon(Icons.AutoMirrored.Rounded.VolumeUp, contentDescription = null, modifier = Modifier.size(18.dp))
                    Text("Wzmocnienie głosu lektora", style = MaterialTheme.typography.labelLarge)
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    UnifiedGainOptions.forEach { (db, label) ->
                        FilterChip(
                            selected = gainDb == db,
                            onClick = { onAudioFxChange(skipSilence, db) },
                            label = { Text(label) }
                        )
                    }
                }
            }
            Spacer(modifier = Modifier.height(10.dp))
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun UnifiedSleepTimerSheet(
    activeRemainingSec: Int,
    includeEndOfChapter: Boolean,
    endLabel: String = "Koniec rozdziału",
    includeEpisodeChapter: Boolean = false,
    onSelectMinutes: (Int) -> Unit,
    onDismiss: () -> Unit
) {
    val sheetState = rememberExpandedSheetState()
    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = sheetState) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .padding(horizontal = 20.dp, vertical = 10.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Text("Wyłącznik czasowy (Sleep Timer)", style = MaterialTheme.typography.titleLarge)
            if (activeRemainingSec != 0) {
                Text(
                    text = if (activeRemainingSec == SleepTimer.END_OF_EPISODE_CHAPTER) "Aktywny: koniec rozdziału"
                    else if (activeRemainingSec < 0) "Aktywny: ${endLabel.lowercase()}"
                    else "Pozostało: ${TimeFormatters.formatSeconds(activeRemainingSec)}",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.primary
                )
            }
            UnifiedSleepPresets
                .filter { includeEndOfChapter || it.first != SleepTimer.END_OF_ITEM }
                .filter { includeEpisodeChapter || it.first != SleepTimer.END_OF_EPISODE_CHAPTER }
                .map { (mins, label) -> mins to if (mins == SleepTimer.END_OF_ITEM) endLabel else label }
                .forEach { (mins, label) ->
                    Surface(
                        onClick = { onSelectMinutes(mins) },
                        shape = AppShapes.medium,
                        color = MaterialTheme.colorScheme.surfaceContainerLow,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(
                            text = label,
                            style = MaterialTheme.typography.titleMedium,
                            modifier = Modifier.padding(horizontal = 16.dp, vertical = 13.dp)
                        )
                    }
                }
            Spacer(modifier = Modifier.height(10.dp))
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
internal fun EpisodeSpeedSheet(
    podcast: String,
    speed: Float,
    onSelect: (Float) -> Unit,
    leveling: Boolean,
    onLeveling: (Boolean) -> Unit,
    /** Null: not possible for this podcast. */
    skipSilence: Boolean?,
    onSkipSilence: (Boolean) -> Unit,
    onDismiss: () -> Unit
) {
    ModalBottomSheet(onDismissRequest = onDismiss) {
        Column(
            modifier = Modifier.fillMaxWidth().navigationBarsPadding().padding(horizontal = 20.dp).padding(bottom = 20.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Text("Prędkość odtwarzania", style = MaterialTheme.typography.titleLarge)
            Text(
                "Zapamiętana dla: $podcast",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                listOf(0.8f, 1.0f, 1.2f, 1.5f, 1.75f, 2.0f).forEach { sp ->
                    FilterChip(
                        selected = abs(speed - sp) < 0.01f,
                        onClick = { onSelect(sp) },
                        label = { Text(formatSpeed(sp)) }
                    )
                }
            }
            if (skipSilence != null) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f).padding(end = 8.dp)) {
                        Text("Pomijaj ciszę", style = MaterialTheme.typography.bodyLarge)
                        Text(
                            "Skraca długie pauzy w mowie. Tylko w tym podcaście.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    Switch(checked = skipSilence, onCheckedChange = onSkipSilence)
                }
            }
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f).padding(end = 8.dp)) {
                    Text("Wyrównaj głośność głosów", style = MaterialTheme.typography.bodyLarge)
                    Text(
                        "Cichy i głośny rozmówca na podobnym poziomie. Dla wszystkich podcastów.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                Switch(checked = leveling, onCheckedChange = onLeveling)
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun EpisodeChaptersSheet(
    chapters: List<PodcastChapter>,
    current: Int,
    onSelect: (Int) -> Unit,
    onDismiss: () -> Unit
) {
    val listState = rememberLazyListState((current - 2).coerceAtLeast(0))
    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = rememberExpandedSheetState()) {
        Column(
            modifier = Modifier.fillMaxWidth().navigationBarsPadding().padding(horizontal = 18.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Text("Rozdziały (${chapters.size})", style = MaterialTheme.typography.titleLarge)
            LazyColumn(
                state = listState,
                modifier = Modifier.fillMaxWidth().height(400.dp),
                contentPadding = PaddingValues(bottom = 16.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                items(chapters.indices.toList(), key = { it }) { i ->
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(AppShapes.medium)
                            .background(
                                if (i == current) MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.65f)
                                else MaterialTheme.colorScheme.surfaceContainerLow
                            )
                            .clickable { onSelect(i) }
                            .padding(horizontal = 14.dp, vertical = 12.dp),
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Text(
                            TimeFormatters.formatTimestamp(chapters[i].startMs),
                            style = MaterialTheme.typography.labelLarge,
                            color = MaterialTheme.colorScheme.primary
                        )
                        Text(
                            chapters[i].title,
                            style = MaterialTheme.typography.bodyLarge,
                            fontWeight = if (i == current) FontWeight.Bold else FontWeight.Normal,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            }
        }
    }
}

/** "Opis": the episode's description, from the podcast's feed. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun EpisodeInfoSheet(title: String, info: PlayerPodcastInfo, onOpenPodcast: (() -> Unit)?, onOpenTranscript: (() -> Unit)?, onDismiss: () -> Unit) {
    ModalBottomSheet(onDismissRequest = onDismiss) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .padding(horizontal = 20.dp)
                .padding(bottom = 16.dp)
                .verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Text(title, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
            val date = if (info.pubDateMs > 0) {
                SimpleDateFormat("d MMMM yyyy", Locale.forLanguageTag("pl-PL")).format(Date(info.pubDateMs))
            } else ""
            Text(
                listOf(info.podcastTitle, date).filter { it.isNotBlank() }.joinToString(" · "),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.primary
            )
            Text(
                info.description.ifBlank { "Ten odcinek nie ma opisu." },
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            if (onOpenTranscript != null) {
                TextButton(onClick = onOpenTranscript) { Text("Transkrypcja odcinka") }
            }
            if (onOpenPodcast != null) {
                TextButton(onClick = onOpenPodcast) { Text("Wszystkie odcinki podcastu") }
            }
        }
    }
}

/** A line of "Więcej". */
internal class PlayerMoreAction(val icon: ImageVector, val title: String, val about: String, val onClick: () -> Unit)

/** "Więcej": what is used less often, so that the bar of the player stays the same for everything. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun PlayerMoreSheet(title: String, actions: List<PlayerMoreAction>, hint: String, onDismiss: () -> Unit) {
    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = rememberExpandedSheetState()) {
        PlayerMoreList(title, actions, hint)
    }
}

@Composable
internal fun PlayerMoreList(title: String, actions: List<PlayerMoreAction>, hint: String) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .navigationBarsPadding()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 18.dp)
            .padding(bottom = 16.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        Text(
            title,
            style = MaterialTheme.typography.titleLarge,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.padding(bottom = 4.dp)
        )
        actions.forEach { action ->
            Surface(
                onClick = action.onClick,
                shape = AppShapes.medium,
                color = MaterialTheme.colorScheme.surfaceContainerLow,
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 11.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(14.dp)
                ) {
                    Icon(action.icon, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                    Column(Modifier.weight(1f)) {
                        Text(action.title, style = MaterialTheme.typography.titleMedium)
                        Text(action.about, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
            }
        }
        if (hint.isNotBlank()) {
            Text(
                hint,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(horizontal = 4.dp, vertical = 6.dp)
            )
        }
    }
}

private val UnifiedGainOptions = listOf(0 to "0 dB", 3 to "+3 dB", 6 to "+6 dB", 9 to "+9 dB")

private val UnifiedSleepPresets = listOf(
    0 to "Wyłącz",
    SleepTimer.END_OF_EPISODE_CHAPTER to "Koniec rozdziału",
    SleepTimer.END_OF_ITEM to "Koniec rozdziału",
    15 to "15 min",
    30 to "30 min",
    45 to "45 min",
    60 to "60 min"
)

/** What can open over the player; one at a time. */
internal enum class PlayerSheet { CHAPTERS, BOOKMARKS, SPEED, SLEEP, REMOTE, QUEUE, EPISODE_INFO, EPISODE_CHAPTERS, TRANSCRIPT, EPISODE_SPEED, EPISODE_BOOKMARKS, RADIO_HISTORY, MORE }
