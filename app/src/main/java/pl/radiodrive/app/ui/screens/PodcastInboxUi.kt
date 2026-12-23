package pl.radiodrive.app.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.PlaylistAdd
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.Podcasts
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.SwipeToDismissBox
import androidx.compose.material3.SwipeToDismissBoxValue
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberSwipeToDismissBoxState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import java.text.SimpleDateFormat
import java.util.Locale
import kotlinx.coroutines.launch
import pl.radiodrive.app.data.FeedEpisode
import pl.radiodrive.app.data.PodcastCodec
import pl.radiodrive.app.data.PodcastInbox
import pl.radiodrive.app.data.Premieres
import pl.radiodrive.app.data.coverFor
import pl.radiodrive.app.ui.components.CoverArtworkBox
import pl.radiodrive.app.ui.theme.AppShapes
import pl.radiodrive.app.ui.theme.Corners
import pl.radiodrive.app.util.TimeFormatters
import pl.radiodrive.app.util.stableKeys

/** Episodes shown per podcast in the "Według podcastu" view before "Pokaż wszystkie". */
private const val PER_PODCAST_IN_GROUPS = 5

/**
 * "Nowe odcinki": the whole inbox (or the episodes in progress), by date or by podcast, with a
 * podcast filter, swipe actions (right: played, left: "Do posłuchania") and actions for all.
 */
internal fun LazyListScope.inboxItems(model: PodcastTabModel) {
    val browse = model.browse
    val actions = model.actions
    val source = (if (browse.inboxInProgress) model.inProgress else model.inbox).filter { model.inGroup(it.subscription.feedUrl) }
    val filter = browse.inboxFilter?.takeIf { f -> source.any { it.subscription.feedUrl == f } }
    val shown = if (filter == null) source else source.filter { it.subscription.feedUrl == filter }
    val sinceVisit = if (browse.inboxDividerMs > 0) shown.count { it.episode.pubDateMs > browse.inboxDividerMs } else 0

    item(key = "inbox_head") {
        InboxHeader(model, shown, sinceVisit)
    }
    item(key = "inbox_modes") {
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            FilterChip(
                selected = !browse.inboxInProgress,
                onClick = { actions.setInboxView(false, browse.inboxByPodcast) },
                label = { Text("Nowe (${model.inbox.size})") }
            )
            FilterChip(
                selected = browse.inboxInProgress,
                onClick = { actions.setInboxView(true, browse.inboxByPodcast) },
                label = { Text("W trakcie (${model.inProgress.size})") }
            )
            if (!browse.inboxInProgress) {
                FilterChip(
                    selected = browse.inboxByPodcast,
                    onClick = { actions.setInboxView(false, !browse.inboxByPodcast) },
                    label = { Text(if (browse.inboxByPodcast) "Według podcastu" else "Chronologicznie") }
                )
            }
        }
    }
    if (model.groups.isNotEmpty()) item(key = "inbox_groups") { GroupChips(model) }
    // Podcasts with something here: tap one to see only its episodes.
    val podcasts = source.groupBy { it.subscription.feedUrl }.entries.sortedByDescending { it.value.size }
    if (podcasts.size > 1) {
        item(key = "inbox_filter") {
            LazyRow(horizontalArrangement = Arrangement.spacedBy(10.dp), contentPadding = PaddingValues(horizontal = 2.dp)) {
                items(podcasts.size, key = { "if_${it}_" + podcasts[it].key }) { i ->
                    val (url, eps) = podcasts[i]
                    PodcastFilterAvatar(
                        cover = eps.first().subscription.imageUrl,
                        title = eps.first().subscription.title,
                        count = eps.size,
                        selected = filter == url,
                        onClick = { actions.setInboxFilter(if (filter == url) null else url) }
                    )
                }
            }
        }
    }

    // "Wkrótce": announced premieres and live streams (not new until they start).
    val soon = if (browse.inboxInProgress) emptyList() else model.upcoming.filter { model.inGroup(it.subscription.feedUrl) }.filter { filter == null || it.subscription.feedUrl == filter }
    if (soon.isNotEmpty()) {
        item(key = "inbox_soon_h") {
            Text(
                "Wkrótce (${soon.size})",
                style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.tertiary,
                modifier = Modifier.padding(top = 8.dp, start = 4.dp)
            )
        }
        soon.forEachIndexed { i, fe -> inboxEpisodeItem(model, fe, "is_${i}_" + fe.episode.audioUrl, 0L) }
    }
    if (shown.isEmpty()) {
        item(key = "inbox_empty") {
            Text(
                if (browse.inboxInProgress) "Nic nie jest w trakcie. Zaczęte odcinki pojawią się tutaj."
                else "Wszystko obsłużone – nowe odcinki pojawią się tutaj, gdy wyjdą.",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(vertical = 16.dp)
            )
        }
    } else if (browse.inboxByPodcast && !browse.inboxInProgress && filter == null) {
        // Sections per podcast, the most new first.
        podcasts.forEach { (url, eps) ->
            item(key = "ig_h_$url") {
                Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth().padding(top = 8.dp)) {
                    Text(
                        "${eps.first().subscription.title} (${eps.size})",
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f)
                    )
                    TextButton(onClick = { actions.markPlayedMany(eps.map { it.episode.audioUrl }) }) { Text("Wysłuchane") }
                }
            }
            val visible = eps.take(PER_PODCAST_IN_GROUPS)
            val keys = visible.stableKeys("ig_${url}_") { it.episode.audioUrl }
            visible.forEachIndexed { i, fe -> inboxEpisodeItem(model, fe, keys[i], browse.inboxDividerMs) }
            if (eps.size > visible.size) {
                item(key = "ig_more_$url") {
                    TextButton(onClick = { actions.setInboxFilter(url) }) { Text("Pokaż wszystkie (${eps.size})") }
                }
            }
        }
    } else {
        // By date: Dzisiaj, Wczoraj, W tym tygodniu, Wcześniej.
        var lastGroup: PodcastInbox.DateGroup? = null
        val keys = shown.stableKeys("ie_") { it.episode.audioUrl }
        shown.forEachIndexed { i, fe ->
            val group = PodcastInbox.groupOf(fe.episode.pubDateMs, model.nowMs)
            if (group != lastGroup) {
                lastGroup = group
                item(key = "ih_${group.name}") {
                    Text(
                        group.label,
                        style = MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.padding(top = 8.dp, start = 4.dp)
                    )
                }
            }
            inboxEpisodeItem(model, fe, keys[i], browse.inboxDividerMs)
        }
    }

    if (!browse.inboxInProgress) {
        item(key = "inbox_settings") { InboxHint(model.extras.podcastAutoHideDays, actions.openSettings) }
    }
}

private fun LazyListScope.inboxEpisodeItem(model: PodcastTabModel, fe: FeedEpisode, key: String, dividerMs: Long) {
    item(key = key) {
        Box(Modifier.animateItem()) {
        InboxEpisodeRow(
            fe = fe,
            stored = model.progress[fe.episode.audioUrl],
            sinceLastVisit = dividerMs > 0 && fe.episode.pubDateMs > dividerMs,
            reminded = Premieres.contains(model.extras.premieres, fe.episode.audioUrl),
            actions = model.actions
        )
        }
    }
}

@Composable
private fun InboxHeader(model: PodcastTabModel, shown: List<FeedEpisode>, sinceVisit: Int) {
    val actions = model.actions
    var menu by remember { mutableStateOf(false) }
    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
        IconButton(onClick = actions.closeInbox) { Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "Wróć") }
        Column(Modifier.weight(1f)) {
            Text(
                if (model.browse.inboxInProgress) "W trakcie" else "Nowe odcinki",
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.Bold
            )
            val sub = buildList {
                add("${shown.size} odc.")
                if (sinceVisit > 0) add("$sinceVisit od Twojej ostatniej wizyty")
            }.joinToString(" · ")
            Text(sub, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        if (shown.isNotEmpty()) {
            Box {
                IconButton(onClick = { menu = true }) { Icon(Icons.Rounded.MoreVert, contentDescription = "Akcje dla wszystkich") }
                DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
                    DropdownMenuItem(
                        text = { Text("Graj po kolei (${shown.size})") },
                        onClick = { menu = false; actions.playSet(shown, model.group ?: "Nowe odcinki") }
                    )
                    DropdownMenuItem(
                        text = { Text("Wszystkie do „Do posłuchania” (${shown.size})") },
                        onClick = { menu = false; actions.queueMany(shown) }
                    )
                    DropdownMenuItem(
                        text = { Text("Oznacz wszystkie jako wysłuchane") },
                        onClick = { menu = false; actions.markPlayedMany(shown.map { it.episode.audioUrl }) }
                    )
                    if (!model.browse.inboxInProgress) {
                        val weekAgo = model.nowMs - 7L * 24 * 60 * 60 * 1000
                        val older = shown.filter { it.episode.pubDateMs < weekAgo }
                        if (older.isNotEmpty()) {
                            DropdownMenuItem(
                                text = { Text("Pomiń starsze niż tydzień (${older.size})") },
                                onClick = { menu = false; actions.dismissMany(older.map { it.episode.audioUrl }) }
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun PodcastFilterAvatar(cover: String, title: String, count: Int, selected: Boolean, onClick: () -> Unit) {
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        modifier = Modifier
            .width(68.dp)
            .clip(AppShapes.small)
            .combinedClickable(onClick = onClick)
            .padding(vertical = 4.dp)
    ) {
        Box {
            Surface(
                shape = CircleShape,
                color = if (selected) MaterialTheme.colorScheme.primary else Color.Transparent,
                modifier = Modifier.size(56.dp)
            ) {
                CoverArtworkBox(
                    artworkPathOrUrl = cover,
                    fallbackLabel = title,
                    fallbackIcon = Icons.Rounded.Podcasts,
                    cornerRadius = Corners.extraLarge,
                    modifier = Modifier.padding(if (selected) 3.dp else 0.dp).fillMaxSize()
                )
            }
            Surface(
                shape = CircleShape,
                color = MaterialTheme.colorScheme.primary,
                modifier = Modifier.align(Alignment.TopEnd)
            ) {
                Text(
                    "$count",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onPrimary,
                    modifier = Modifier.padding(horizontal = 6.dp, vertical = 1.dp)
                )
            }
        }
        Text(
            title,
            style = MaterialTheme.typography.labelSmall,
            fontWeight = if (selected) FontWeight.Bold else FontWeight.Normal,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}

@Composable
private fun InboxEpisodeRow(fe: FeedEpisode, stored: Long?, sinceLastVisit: Boolean, reminded: Boolean, actions: PodcastActions) {
    val ep = fe.episode
    val url = ep.audioUrl
    val scope = rememberCoroutineScope()
    var menu by remember { mutableStateOf(false) }
    val state = rememberSwipeToDismissBoxState()
    val dateFmt = remember { SimpleDateFormat("d MMM", Locale.forLanguageTag("pl-PL")) }
    val status = when {
        ep.isUpcoming(System.currentTimeMillis()) -> PodcastCodec.upcomingLabel(ep.scheduledMs, System.currentTimeMillis())
        stored != null && stored > 0 && stored != PodcastCodec.FINISHED && ep.durationMs > 0 ->
            "zostało ${TimeFormatters.formatCompactRemaining(ep.durationMs - stored)}"
        ep.durationMs > 0 -> TimeFormatters.formatCompactRemaining(ep.durationMs)
        else -> ""
    }
    SwipeToDismissBox(
        state = state,
        onDismiss = { value ->
            when (value) {
                SwipeToDismissBoxValue.StartToEnd -> actions.markPlayedMany(listOf(url))
                SwipeToDismissBoxValue.EndToStart -> actions.queueMany(listOf(fe))
                SwipeToDismissBoxValue.Settled -> Unit
            }
            scope.launch { state.reset() }
        },
        backgroundContent = {
            val toRight = state.dismissDirection == SwipeToDismissBoxValue.StartToEnd
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = if (toRight) Arrangement.Start else Arrangement.End,
                modifier = Modifier
                    .fillMaxSize()
                    .clip(AppShapes.medium)
                    .background(if (toRight) MaterialTheme.colorScheme.tertiaryContainer else MaterialTheme.colorScheme.primaryContainer)
                    .padding(horizontal = 20.dp)
            ) {
                Icon(if (toRight) Icons.Rounded.CheckCircle else Icons.AutoMirrored.Rounded.PlaylistAdd, contentDescription = null)
                Spacer(Modifier.width(8.dp))
                Text(if (toRight) "Wysłuchany" else "Do posłuchania", style = MaterialTheme.typography.labelLarge)
            }
        }
    ) {
        Box {
            Surface(
                shape = AppShapes.medium,
                color = MaterialTheme.colorScheme.surfaceContainer,
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(AppShapes.medium)
                    .combinedClickable(onClick = { actions.play(fe.feed, fe.index) }, onLongClick = { menu = true })
                    // the same actions without swiping (TalkBack)
                    .semantics {
                        customActions = listOf(
                            CustomAccessibilityAction("Wysłuchany") { actions.markPlayedMany(listOf(url)); true },
                            CustomAccessibilityAction("Do posłuchania") { actions.queueMany(listOf(fe)); true },
                            CustomAccessibilityAction("Pomiń") { actions.dismissMany(listOf(url)); true }
                        )
                    }
            ) {
                Row(Modifier.padding(start = 8.dp, end = 4.dp, top = 8.dp, bottom = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                    CoverArtworkBox(
                        artworkPathOrUrl = ep.coverFor(fe.subscription),
                        fallbackLabel = fe.subscription.title,
                        fallbackIcon = Icons.Rounded.Podcasts,
                        cornerRadius = Corners.small,
                        modifier = Modifier.size(56.dp)
                    )
                    Column(Modifier.weight(1f).padding(start = 12.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            if (sinceLastVisit) {
                                Box(Modifier.padding(end = 6.dp).size(8.dp).clip(CircleShape).background(MaterialTheme.colorScheme.primary))
                            }
                            Text(
                                fe.subscription.title,
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.primary,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                        Text(ep.title, style = MaterialTheme.typography.titleSmall, maxLines = 2, overflow = TextOverflow.Ellipsis)
                        Text(
                            listOf(episodeDate(ep, dateFmt), status).filter { it.isNotBlank() }.joinToString(" · "),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    if (canRemind(ep)) PremiereBell(reminded) { actions.toggleReminder(fe.subscription, ep) }
                    IconButton(onClick = { menu = true }) { Icon(Icons.Rounded.MoreVert, contentDescription = "Więcej: ${ep.title}") }
                }
            }
            DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
                DropdownMenuItem(text = { Text("Odtwórz") }, onClick = { menu = false; actions.play(fe.feed, fe.index) })
                DropdownMenuItem(text = { Text("Do posłuchania") }, onClick = { menu = false; actions.queueMany(listOf(fe)) })
                DropdownMenuItem(text = { Text("Wysłuchany") }, onClick = { menu = false; actions.markPlayedMany(listOf(url)) })
                DropdownMenuItem(text = { Text("Pomiń") }, onClick = { menu = false; actions.dismissMany(listOf(url)) })
                if (PodcastCodec.isHttpUrl(url)) {
                    DropdownMenuItem(text = { Text("Pobierz") }, onClick = { menu = false; actions.download(url) })
                }
                DropdownMenuItem(text = { Text("Otwórz podcast") }, onClick = { menu = false; actions.open(fe.subscription) })
            }
        }
    }
}

/** Gesture tip; how long episodes stay is set in Settings → Podcasty i YouTube. */
@Composable
private fun InboxHint(days: Int, onOpenSettings: () -> Unit) {
    Column(Modifier.padding(top = 16.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
        Text(
            "Przesuń odcinek w prawo – wysłuchany, w lewo – do „Do posłuchania”. Przytrzymaj, by pominąć lub pobrać.",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        TextButton(onClick = onOpenSettings, contentPadding = PaddingValues(0.dp)) {
            Text(if (days > 0) "Starsze niż $days dni chowają się same · Zmień" else "Odcinki nie chowają się same · Zmień")
        }
    }
}
