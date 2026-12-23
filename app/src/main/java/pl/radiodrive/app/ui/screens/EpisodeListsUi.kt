package pl.radiodrive.app.ui.screens

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.List
import androidx.compose.material.icons.automirrored.rounded.PlaylistAdd
import androidx.compose.material.icons.automirrored.rounded.QueueMusic
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.Home
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Podcasts
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material.icons.rounded.VisibilityOff
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import pl.radiodrive.app.data.AutoLists
import pl.radiodrive.app.data.EpisodeList
import pl.radiodrive.app.data.EpisodeLists
import pl.radiodrive.app.data.FeedEpisode
import pl.radiodrive.app.data.ListenNext
import pl.radiodrive.app.data.PodcastCodec
import pl.radiodrive.app.data.PodcastFeed
import pl.radiodrive.app.data.PodcastQueue
import pl.radiodrive.app.data.QueuedEpisode
import pl.radiodrive.app.data.coverFor
import pl.radiodrive.app.ui.components.CoverArtworkBox
import pl.radiodrive.app.ui.theme.AppShapes
import pl.radiodrive.app.ui.theme.Corners
import pl.radiodrive.app.util.TimeFormatters
import pl.radiodrive.app.util.plural

/** What can be done with the user's own lists of episodes. */
class EpisodeListActions(
    val open: (Long) -> Unit = {},
    val close: () -> Unit = {},
    /** The whole list, or from one of its episodes on. */
    val play: (Long, String?) -> Unit = { _, _ -> },
    /** Opens the dialog with a new name. */
    val rename: (Long) -> Unit = {},
    val delete: (Long) -> Unit = {},
    /** An episode right before another one, or at the end (null). */
    val place: (Long, String, String?) -> Unit = { _, _, _ -> },
    val remove: (Long, String) -> Unit = { _, _ -> },
    val dropFinished: (Long) -> Unit = {},
    val queueAll: (Long) -> Unit = {},
    val showOnStart: (Long, Boolean) -> Unit = { _, _ -> },
    /** A new list (null), or the rule of one that fills itself. */
    val edit: (Long?) -> Unit = {},
    /** Takes an episode off a list that fills itself. */
    val hide: (Long, String) -> Unit = { _, _ -> }
)

/** A list that fills itself looks a little different. */
private fun listIcon(list: EpisodeList) = if (list.rule == null) Icons.AutoMirrored.Rounded.QueueMusic else Icons.Rounded.AutoAwesome

internal fun episodesLabel(n: Int) = plural(n, "odcinek", "odcinki", "odcinków")

/** "Twoje listy" in the Podcasts tab: one tile for each. */
internal fun LazyListScope.episodeListsRow(model: PodcastTabModel) {
    val lists = model.lists
    item(key = "pod_lists_h") {
        SectionHeader(
            if (lists.isEmpty()) "Twoje listy" else "Twoje listy (${lists.size})",
            actionLabel = "Nowa", onAction = { model.actions.lists.edit(null) }, actionIcon = Icons.Rounded.Add
        )
    }
    if (lists.isEmpty()) {
        item(key = "pod_lists_none") {
            Text(
                "Na przykład „Na podróż”. Odcinki dodajesz po kolei albo lista układa się sama.",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(horizontal = 4.dp)
            )
        }
        return
    }
    item(key = "pod_lists_row") {
        LazyRow(horizontalArrangement = Arrangement.spacedBy(12.dp), contentPadding = PaddingValues(horizontal = 2.dp)) {
            items(lists.size, key = { "pl_" + lists[it].id }) { i ->
                val list = lists[i]
                val next = list.episodes.firstOrNull { model.progress[it.audioUrl] != PodcastCodec.FINISHED } ?: list.episodes.firstOrNull()
                Column(
                    Modifier.width(116.dp).clip(AppShapes.medium).clickable { model.actions.lists.open(list.id) }.padding(4.dp),
                    verticalArrangement = Arrangement.spacedBy(2.dp)
                ) {
                    CoverArtworkBox(
                        artworkPathOrUrl = next?.let { it.episode.coverFor(it.subscription) }.orEmpty(),
                        fallbackLabel = list.name,
                        fallbackIcon = listIcon(list),
                        cornerRadius = Corners.medium,
                        modifier = Modifier.size(108.dp)
                    )
                    Text(list.name, style = MaterialTheme.typography.labelLarge, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = 4.dp))
                    Text(episodesLabel(list.episodes.size), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
        }
    }
}

/** The page of one list. */
internal fun LazyListScope.episodeListItems(model: PodcastTabModel, list: EpisodeList, drag: QueueDrag) {
    val actions = model.actions
    item(key = "list_head") { EpisodeListHeader(model, list) }
    if (list.episodes.isEmpty()) {
        item(key = "list_empty") {
            Text(
                if (list.rule == null) "Lista jest pusta. Odcinek dodasz z menu ⋮ obok niego: „Dodaj do listy…”."
                else "Teraz nic tu nie pasuje. Nowe odcinki pojawią się same, a zasady zmienisz w menu ⋮ u góry.",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(vertical = 16.dp, horizontal = 4.dp)
            )
        }
        return
    }
    item(key = "list_play") {
        Button(onClick = { actions.lists.play(list.id, null) }, modifier = Modifier.fillMaxWidth()) {
            Icon(Icons.Rounded.PlayArrow, contentDescription = null, modifier = Modifier.size(18.dp))
            Text("Graj", modifier = Modifier.padding(start = 6.dp))
        }
    }
    if (list.rule != null) {
        // in the order of the rule: nothing to drag here
        items(list.episodes.size, key = { "auto_" + list.episodes[it].audioUrl }) { i ->
            val q = list.episodes[i]
            NewEpisodeRow(
                FeedEpisode(PodcastFeed(q.subscription, listOf(q.episode)), 0), model,
                modifier = Modifier.animateItem(),
                onPlay = { actions.lists.play(list.id, q.audioUrl) },
                canDismiss = false,
                swipeLeft = SwipeAction("Ukryj na tej liście", Icons.Rounded.VisibilityOff, removes = true) { actions.lists.hide(list.id, q.audioUrl) }
            ) { close -> MenuLine("Ukryj na tej liście", Icons.Rounded.VisibilityOff, removes = true) { close(); actions.lists.hide(list.id, q.audioUrl) } }
        }
        return
    }
    val saved = list.episodes.map { it.audioUrl }
    val order = drag.shown(saved)
    val byUrl = list.episodes.associateBy { it.audioUrl }
    items(order.size, key = { QueueDrag.KEY + order[it] }) { idx ->
        val q = byUrl.getValue(order[idx])
        QueueRow(
            item = q,
            stored = model.progress[q.audioUrl],
            first = idx == 0,
            last = idx == order.lastIndex,
            drag = drag,
            saved = saved,
            actions = actions,
            onPlay = { actions.lists.play(list.id, q.audioUrl) },
            onPlace = { url, before -> actions.lists.place(list.id, url, before) },
            onRemove = { actions.lists.remove(list.id, q.audioUrl) },
            modifier = if (drag.held == q.audioUrl) Modifier else Modifier.animateItem()
        )
    }
}

@Composable
private fun EpisodeListHeader(model: PodcastTabModel, list: EpisodeList) {
    val actions = model.actions.lists
    var menu by remember { mutableStateOf(false) }
    val left = PodcastQueue.withoutFinished(list.episodes, model.progress)
    val leftMs = left.sumOf { (it.episode.durationMs - (model.progress[it.audioUrl] ?: 0L)).coerceAtLeast(0L) }
    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
        IconButton(onClick = actions.close) { Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "Wróć") }
        Column(Modifier.weight(1f)) {
            Text(list.name, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold, maxLines = 2, overflow = TextOverflow.Ellipsis)
            Text(
                listOf(episodesLabel(list.episodes.size), if (leftMs > 0L) "zostało ${TimeFormatters.formatCompactRemaining(leftMs)}" else "")
                    .filter { it.isNotBlank() }.joinToString(" · "),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            list.rule?.let {
                Text(AutoLists.describe(it, model.subscriptions), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.primary)
            }
        }
        Box {
            IconButton(onClick = { menu = true }) { Icon(Icons.Rounded.MoreVert, contentDescription = "Opcje listy") }
            DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
                if (left.isNotEmpty()) MenuLine("Dodaj wszystkie do „Do posłuchania”", Icons.AutoMirrored.Rounded.PlaylistAdd) { menu = false; actions.queueAll(list.id) }
                MenuLine(if (list.onStart) "Nie pokazuj na Starcie" else "Pokaż na Starcie", Icons.Rounded.Home) { menu = false; actions.showOnStart(list.id, !list.onStart) }
                if (list.rule != null) MenuLine("Zmień nazwę i zasady", Icons.Rounded.Tune) { menu = false; actions.edit(list.id) }
                else MenuLine("Zmień nazwę", Icons.Rounded.Edit) { menu = false; actions.rename(list.id) }
                val finished = list.episodes.size - left.size
                if (finished > 0) MenuLine("Usuń wysłuchane ($finished)", Icons.Rounded.CheckCircle, removes = true) { menu = false; actions.dropFinished(list.id) }
                MenuLine("Usuń listę", Icons.Rounded.DeleteOutline, removes = true) { menu = false; actions.delete(list.id) }
            }
        }
    }
}

/** "Dodaj do listy…": ticks on the lists the episode is on (all of them, when there are several); a new list can be made here too. */
@Composable
internal fun EpisodeListPicker(
    items: List<QueuedEpisode>,
    queue: List<QueuedEpisode>,
    lists: List<EpisodeList>,
    onToggleQueue: () -> Unit,
    onToggle: (Long) -> Unit,
    onCreate: (String) -> Unit,
    onDismiss: () -> Unit
) {
    /** A new list being named; null when none is. */
    var name by rememberSaveable { mutableStateOf<String?>(null) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Dodaj do listy") },
        text = {
            EpisodeListChoices(items, queue, lists, onToggleQueue, onToggle, name, { name = it }) {
                onCreate(name.orEmpty())
                name = null
            }
        },
        confirmButton = {
            // a name typed and not confirmed is a list too
            TextButton(onClick = { name?.takeIf { it.isNotBlank() }?.let(onCreate); onDismiss() }) { Text("Gotowe") }
        }
    )
}

@Composable
internal fun EpisodeListChoices(
    items: List<QueuedEpisode>,
    queue: List<QueuedEpisode>,
    lists: List<EpisodeList>,
    onToggleQueue: () -> Unit,
    onToggle: (Long) -> Unit,
    /** Of the new list; null until "Nowa lista…". */
    name: String?,
    onName: (String) -> Unit,
    onCreate: () -> Unit
) {
    Column(Modifier.verticalScroll(rememberScrollState())) {
        Text(
            items.singleOrNull()?.episode?.title ?: "Zaznaczone: ${episodesLabel(items.size)}",
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.padding(bottom = 8.dp)
        )
        PickerLine("Do posłuchania", queue.size, items.all { PodcastQueue.contains(queue, it.audioUrl) }, onToggleQueue)
        lists.forEach { list -> PickerLine(list.name, list.episodes.size, items.all { list.has(it.audioUrl) }) { onToggle(list.id) } }
        if (name == null) {
            TextButton(onClick = { onName("") }) {
                Icon(Icons.Rounded.Add, contentDescription = null, modifier = Modifier.size(20.dp))
                Text("Nowa lista…", modifier = Modifier.padding(start = 10.dp))
            }
        } else {
            OutlinedTextField(
                value = name,
                onValueChange = { onName(it.take(EpisodeLists.MAX_NAME)) },
                label = { Text("Nazwa listy") },
                placeholder = { Text("np. Na podróż") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth().padding(top = 8.dp)
            )
            TextButton(onClick = onCreate, enabled = name.isNotBlank(), modifier = Modifier.align(Alignment.End)) { Text("Utwórz listę") }
        }
    }
}

@Composable
private fun PickerLine(name: String, count: Int, on: Boolean, onToggle: () -> Unit) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier.fillMaxWidth().clip(AppShapes.small).toggleable(value = on, role = Role.Checkbox, onValueChange = { onToggle() }).heightIn(min = 48.dp)
    ) {
        Checkbox(checked = on, onCheckedChange = null, modifier = Modifier.padding(horizontal = 12.dp))
        Text(name, style = MaterialTheme.typography.bodyLarge, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
        Text("$count", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(end = 8.dp))
    }
}

/** The lists chosen for the Start screen: a tap opens one, the button plays it. */
internal fun LazyListScope.startListItems(podcasts: PodcastTabModel, onOpenTab: () -> Unit) {
    podcasts.lists.filter { it.onStart && it.episodes.isNotEmpty() }.forEach { list ->
        item(key = "home_list_${list.id}") {
            StartListCard(
                list, podcasts.progress,
                onOpen = { podcasts.actions.lists.open(list.id); onOpenTab() },
                onPlay = { podcasts.actions.lists.play(list.id, null) }
            )
        }
    }
}

@Composable
internal fun StartListCard(list: EpisodeList, progress: Map<String, Long>, onOpen: () -> Unit, onPlay: () -> Unit) {
    val left = PodcastQueue.withoutFinished(list.episodes, progress)
    val leftMs = ListenNext.remainingMs(left, progress)
    val first = left.firstOrNull() ?: list.episodes.first()
    Surface(onClick = onOpen, shape = AppShapes.large, color = MaterialTheme.colorScheme.surfaceContainer, modifier = Modifier.fillMaxWidth()) {
        Row(Modifier.padding(12.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            CoverArtworkBox(
                artworkPathOrUrl = first.episode.coverFor(first.subscription),
                fallbackLabel = list.name,
                fallbackIcon = listIcon(list),
                cornerRadius = Corners.small,
                modifier = Modifier.size(56.dp)
            )
            Column(Modifier.weight(1f)) {
                Text(list.name, style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(
                    if (left.isEmpty()) "wszystko wysłuchane"
                    else listOf(episodesLabel(left.size), if (leftMs > 0L) TimeFormatters.formatCompactRemaining(leftMs) else "").filter { it.isNotBlank() }.joinToString(" · "),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            FilledTonalIconButton(onClick = onPlay) { Icon(Icons.Rounded.PlayArrow, contentDescription = "Graj listę: ${list.name}") }
        }
    }
}
