package pl.radiodrive.app.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Checklist
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.CreateNewFolder
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.FileDownload
import androidx.compose.material.icons.rounded.FileUpload
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.KeyboardArrowUp
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.Podcasts
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.SmartDisplay
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import pl.radiodrive.app.data.ExtrasSettings
import pl.radiodrive.app.data.PodcastAutoQueue
import pl.radiodrive.app.data.PodcastFeed
import pl.radiodrive.app.data.PodcastGroups
import pl.radiodrive.app.data.PodcastInbox
import pl.radiodrive.app.data.PodcastLibrary
import pl.radiodrive.app.data.PodcastLibraryState
import pl.radiodrive.app.data.PodcastRemoval
import pl.radiodrive.app.data.PodcastSubscription
import pl.radiodrive.app.data.YouTubeChannels
import pl.radiodrive.app.ui.components.CoverArtworkBox
import pl.radiodrive.app.ui.components.rememberExpandedSheetState
import pl.radiodrive.app.ui.theme.AppShapes
import pl.radiodrive.app.ui.theme.Corners
import pl.radiodrive.app.util.stableKeys

/** What the "Zarządzaj podcastami" sheet can do; built in MainActivity. */
class PodcastManageActions(
    val open: (PodcastSubscription) -> Unit,
    val setSort: (String) -> Unit,
    val move: (String, Int) -> Unit,
    val unsubscribe: (Set<String>, Boolean) -> Unit,
    val undo: () -> Unit,
    val markAllPlayed: (String) -> Unit,
    val deleteDownloads: (String) -> Unit,
    val refresh: (String) -> Unit,
    val exportOpml: () -> Unit,
    val importOpml: () -> Unit,
    val importYouTube: () -> Unit,
    val assignGroup: (Set<String>, String) -> Unit = { _, _ -> },
    val downloadSizes: suspend () -> Map<String, Long>
)

private enum class ManageFilter(val label: String) { ALL("Wszystkie"), INACTIVE("Nieaktywne"), BROKEN("Nie odświeżają się") }

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PodcastManageSheet(
    subscriptions: List<PodcastSubscription>,
    library: PodcastLibraryState,
    progress: Map<String, Long>,
    extras: ExtrasSettings,
    sortMode: String,
    removal: PodcastRemoval?,
    actions: PodcastManageActions,
    onDismiss: () -> Unit
) {
    val sheetState = rememberExpandedSheetState()
    val nowMs = remember { System.currentTimeMillis() }
    var filter by rememberSaveable { mutableStateOf(ManageFilter.ALL) }
    var selecting by rememberSaveable { mutableStateOf(false) }
    var selected by remember { mutableStateOf(emptySet<String>()) }
    var confirm by remember { mutableStateOf<Set<String>?>(null) }
    var grouping by remember { mutableStateOf<Set<String>?>(null) }
    val groups = PodcastGroups.names(subscriptions, extras)
    val sizes by produceState(emptyMap<String, Long>(), library.feeds.keys, removal) { value = actions.downloadSizes() }

    val inactive = subscriptions.filter { PodcastLibrary.isInactive(library.feeds[it.feedUrl], nowMs) }
    val broken = subscriptions.filter { it.feedUrl in library.failed }
    val newCountOf: (String) -> Int = { url -> PodcastInbox.count(library.feeds[url], extras, progress, nowMs) }
    val ordered = PodcastLibrary.sorted(subscriptions, sortMode, library.feeds, progress, nowMs, newCountOf)
    val shown = when (filter) {
        ManageFilter.ALL -> ordered
        ManageFilter.INACTIVE -> ordered.filter { s -> inactive.any { it.feedUrl == s.feedUrl } }
        ManageFilter.BROKEN -> ordered.filter { s -> broken.any { it.feedUrl == s.feedUrl } }
    }
    val canReorder = sortMode == PodcastLibrary.SORT_CUSTOM && filter == ManageFilter.ALL && !selecting

    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = sheetState) {
        Box {
            LazyColumn(
                modifier = Modifier
                    .fillMaxWidth()
                    .navigationBarsPadding()
                    .padding(horizontal = 16.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                item(key = "head") {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            "Zarządzaj podcastami (${subscriptions.size})",
                            style = MaterialTheme.typography.titleLarge,
                            fontWeight = FontWeight.Bold,
                            modifier = Modifier.weight(1f)
                        )
                        TextButton(onClick = { selecting = !selecting; selected = emptySet() }) {
                            Icon(if (selecting) Icons.Rounded.Close else Icons.Rounded.Checklist, contentDescription = null, modifier = Modifier.size(18.dp))
                            Text(if (selecting) "Anuluj" else "Zaznacz", modifier = Modifier.padding(start = 4.dp))
                        }
                    }
                }
                item(key = "tools") {
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        OutlinedButton(onClick = actions.importYouTube) {
                            Icon(Icons.Rounded.SmartDisplay, contentDescription = null, modifier = Modifier.size(16.dp))
                            Text("Subskrypcje YouTube", modifier = Modifier.padding(start = 6.dp))
                        }
                        OutlinedButton(onClick = actions.importOpml) {
                            Icon(Icons.Rounded.FileUpload, contentDescription = null, modifier = Modifier.size(16.dp))
                            Text("Import OPML", modifier = Modifier.padding(start = 6.dp))
                        }
                        OutlinedButton(onClick = actions.exportOpml, enabled = subscriptions.isNotEmpty()) {
                            Icon(Icons.Rounded.FileDownload, contentDescription = null, modifier = Modifier.size(16.dp))
                            Text("Eksport OPML", modifier = Modifier.padding(start = 6.dp))
                        }
                    }
                }
                item(key = "sort") {
                    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Text("Kolejność na karcie", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary)
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            PodcastLibrary.SORT_MODES.forEach { mode ->
                                FilterChip(selected = sortMode == mode, onClick = { actions.setSort(mode) }, label = { Text(PodcastLibrary.sortLabel(mode)) })
                            }
                        }
                    }
                }
                if (inactive.isNotEmpty() || broken.isNotEmpty()) {
                    item(key = "filter") {
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            ManageFilter.entries.forEach { f ->
                                val n = when (f) {
                                    ManageFilter.ALL -> subscriptions.size
                                    ManageFilter.INACTIVE -> inactive.size
                                    ManageFilter.BROKEN -> broken.size
                                }
                                if (f == ManageFilter.ALL || n > 0) {
                                    FilterChip(selected = filter == f, onClick = { filter = f }, label = { Text("${f.label} ($n)") })
                                }
                            }
                        }
                    }
                }
                if (filter != ManageFilter.ALL) {
                    item(key = "filter_hint") {
                        Text(
                            if (filter == ManageFilter.INACTIVE) "Bez nowego odcinka od ponad ${PodcastLibrary.INACTIVE_DAYS} dni – może warto je usunąć."
                            else "Ostatnie odświeżenie się nie udało. Jeśli tak zostanie, adres mógł się zmienić – usuń i dodaj podcast ponownie.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
                if (subscriptions.isEmpty()) {
                    item(key = "empty") {
                        Text(
                            "Nie subskrybujesz jeszcze podcastów. Dodaj je w karcie, z pliku OPML albo z subskrypcji YouTube.",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
                val shownKeys = shown.stableKeys("m_") { it.feedUrl }
                itemsIndexed(shown, key = { i, _ -> shownKeys[i] }) { i, sub ->
                    Box(Modifier.animateItem()) {
                    ManageRow(
                        sub = sub,
                        feed = library.feeds[sub.feedUrl],
                        newCount = newCountOf(sub.feedUrl),
                        nowMs = nowMs,
                        sizeBytes = sizes[sub.feedUrl] ?: 0L,
                        inactive = inactive.any { it.feedUrl == sub.feedUrl },
                        broken = sub.feedUrl in library.failed,
                        selecting = selecting,
                        checked = sub.feedUrl in selected,
                        canMoveUp = canReorder && i > 0,
                        canMoveDown = canReorder && i < shown.lastIndex,
                        onToggle = { selected = if (sub.feedUrl in selected) selected - sub.feedUrl else selected + sub.feedUrl },
                        actions = actions,
                        group = extras.prefsFor(sub.feedUrl).group,
                        favourite = extras.prefsFor(sub.feedUrl).autoQueue != PodcastAutoQueue.OFF,
                        onGroup = { grouping = setOf(sub.feedUrl) },
                        onUnsubscribe = { confirm = setOf(sub.feedUrl) }
                    )
                    }
                }
                item(key = "bottom") { Spacer(Modifier.size(if (selecting || removal != null) 88.dp else 16.dp)) }
            }

            // Bottom bar: bulk actions while selecting, or "Cofnij" right after a removal.
            Column(modifier = Modifier.align(Alignment.BottomCenter).navigationBarsPadding().padding(12.dp)) {
                if (removal != null) {
                    UndoBar(removal, actions.undo)
                } else if (selecting) {
                    Surface(shape = AppShapes.medium, tonalElevation = 6.dp, shadowElevation = 6.dp, modifier = Modifier.fillMaxWidth()) {
                        FlowRow(Modifier.padding(horizontal = 12.dp, vertical = 8.dp), itemVerticalAlignment = Alignment.CenterVertically) {
                            Text("${selected.size}", fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
                            TextButton(onClick = {
                                selected = if (selected.size == shown.size) emptySet() else shown.map { it.feedUrl }.toSet()
                            }) { Text(if (selected.size == shown.size && shown.isNotEmpty()) "Odznacz" else "Wszystkie") }
                            TextButton(onClick = { grouping = selected }, enabled = selected.isNotEmpty()) { Text("Grupa") }
                            TextButton(onClick = { selected.forEach(actions.markAllPlayed) }, enabled = selected.isNotEmpty()) { Text("Wysłuchane") }
                            Button(onClick = { confirm = selected }, enabled = selected.isNotEmpty()) { Text("Wypisz") }
                        }
                    }
                }
            }
        }
    }

    grouping?.let { urls ->
        GroupPickerDialog(
            title = if (urls.size == 1) "Grupa podcastu" else "Grupa dla ${urls.size} podcastów",
            current = urls.map { extras.prefsFor(it).group }.distinct().singleOrNull(),
            groups = groups,
            onPick = { name ->
                actions.assignGroup(urls, name)
                grouping = null
                selecting = false
                selected = emptySet()
            },
            onDismiss = { grouping = null }
        )
    }

    confirm?.let { urls ->
        var withData by remember(urls) { mutableStateOf(false) }
        val titles = subscriptions.filter { it.feedUrl in urls }.map { it.title }
        AlertDialog(
            onDismissRequest = { confirm = null },
            title = { Text(if (titles.size == 1) "Wypisać się z „${titles.first()}”?" else "Wypisać się z ${titles.size} podcastów?") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("Przez kilka sekund możesz to cofnąć.", style = MaterialTheme.typography.bodyMedium)
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Checkbox(checked = withData, onCheckedChange = { withData = it })
                        Text("Usuń też pobrane odcinki i zapamiętane miejsca odsłuchu", style = MaterialTheme.typography.bodyMedium)
                    }
                }
            },
            confirmButton = {
                Button(onClick = {
                    actions.unsubscribe(urls, withData)
                    confirm = null
                    selecting = false
                    selected = emptySet()
                }) { Text("Wypisz") }
            },
            dismissButton = { TextButton(onClick = { confirm = null }) { Text("Anuluj") } }
        )
    }
}

@Composable
internal fun UndoBar(removal: PodcastRemoval, onUndo: () -> Unit, modifier: Modifier = Modifier) {
    Surface(
        shape = AppShapes.medium,
        color = MaterialTheme.colorScheme.inverseSurface,
        contentColor = MaterialTheme.colorScheme.inverseOnSurface,
        shadowElevation = 6.dp,
        modifier = modifier.fillMaxWidth()
    ) {
        Row(Modifier.padding(start = 16.dp, end = 6.dp, top = 4.dp, bottom = 4.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(removal.label, maxLines = 2, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
            TextButton(onClick = onUndo) { Text("Cofnij", color = MaterialTheme.colorScheme.inversePrimary, fontWeight = FontWeight.Bold) }
        }
    }
}

@Composable
private fun ManageRow(
    sub: PodcastSubscription,
    feed: PodcastFeed?,
    newCount: Int,
    nowMs: Long,
    sizeBytes: Long,
    inactive: Boolean,
    broken: Boolean,
    selecting: Boolean,
    checked: Boolean,
    canMoveUp: Boolean,
    canMoveDown: Boolean,
    onToggle: () -> Unit,
    actions: PodcastManageActions,
    group: String,
    favourite: Boolean,
    onGroup: () -> Unit,
    onUnsubscribe: () -> Unit
) {
    var menu by remember { mutableStateOf(false) }
    val latest = PodcastLibrary.latestPubDate(feed)
    val details = buildList {
        if (group.isNotBlank()) add(group)
        if (favourite) add("ulubiony")
        add(if (YouTubeChannels.isYouTubeFeed(sub.feedUrl)) "YouTube" else "RSS")
        if (feed != null) add("${feed.episodes.size} odc.")
        if (latest > 0) add("ostatni " + SimpleDateFormat("d MMM yyyy", Locale.forLanguageTag("pl-PL")).format(Date(latest)))
        if (newCount > 0) add("$newCount nowe")
        if (sizeBytes > 0) add(formatCacheSize(sizeBytes))
    }.joinToString(" · ")
    Surface(
        onClick = { if (selecting) onToggle() else actions.open(sub) },
        shape = AppShapes.medium,
        color = if (checked) MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.6f) else MaterialTheme.colorScheme.surfaceContainer,
        modifier = Modifier.fillMaxWidth()
    ) {
        Row(Modifier.padding(start = 8.dp, end = 2.dp, top = 8.dp, bottom = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            if (selecting) Checkbox(checked = checked, onCheckedChange = { onToggle() })
            CoverArtworkBox(
                artworkPathOrUrl = sub.imageUrl,
                fallbackLabel = sub.title,
                modifier = Modifier.size(48.dp),
                cornerRadius = Corners.small
            )
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Text(sub.title, style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(details, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 2)
                if (broken || inactive) {
                    Text(
                        if (broken) "Nie odświeża się" else "Nieaktywny od ponad ${PodcastLibrary.INACTIVE_DAYS} dni",
                        style = MaterialTheme.typography.labelSmall,
                        color = if (broken) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.tertiary
                    )
                }
            }
            if (!selecting) {
                if (canMoveUp || canMoveDown) {
                    Column {
                        IconButton(onClick = { actions.move(sub.feedUrl, -1) }, enabled = canMoveUp, modifier = Modifier.size(48.dp, 38.dp)) {
                            Icon(Icons.Rounded.KeyboardArrowUp, contentDescription = "Wyżej")
                        }
                        IconButton(onClick = { actions.move(sub.feedUrl, 1) }, enabled = canMoveDown, modifier = Modifier.size(48.dp, 38.dp)) {
                            Icon(Icons.Rounded.KeyboardArrowDown, contentDescription = "Niżej")
                        }
                    }
                }
                Box {
                    IconButton(onClick = { menu = true }) { Icon(Icons.Rounded.MoreVert, contentDescription = "Więcej: ${sub.title}") }
                    DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
                        MenuLine("Odśwież", Icons.Rounded.Refresh) { menu = false; actions.refresh(sub.feedUrl) }
                        if (feed != null) MenuLine("Oznacz wszystko jako wysłuchane", Icons.Rounded.CheckCircle) { menu = false; actions.markAllPlayed(sub.feedUrl) }
                        MenuLine("Grupa…", Icons.Rounded.CreateNewFolder) { menu = false; onGroup() }
                        MenuLine("Otwórz podcast", Icons.Rounded.Podcasts) { menu = false; actions.open(sub) }
                        if (sizeBytes > 0) MenuLine("Usuń pobrane (${formatCacheSize(sizeBytes)})", Icons.Rounded.DeleteOutline, removes = true) { menu = false; actions.deleteDownloads(sub.feedUrl) }
                        MenuLine("Wypisz się", Icons.Rounded.Close, removes = true) { menu = false; onUnsubscribe() }
                    }
                }
            }
        }
    }
}
