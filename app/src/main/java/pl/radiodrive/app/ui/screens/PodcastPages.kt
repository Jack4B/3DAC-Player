package pl.radiodrive.app.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.text.TextAutoSize
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.rounded.Bookmarks
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import pl.radiodrive.app.data.PodcastLibrary
import pl.radiodrive.app.data.PodcastPage
import pl.radiodrive.app.data.PodcastQueue
import pl.radiodrive.app.data.YouTubeChannels
import pl.radiodrive.app.ui.theme.AppShapes
import pl.radiodrive.app.util.plural
import pl.radiodrive.app.util.stableKeys

/** The tab without anything open in it: the switch on top, then one of its three parts. */
internal fun LazyListScope.pageItems(model: PodcastTabModel, columns: Int, wholeQueueState: MutableState<Boolean>, queueDrag: QueueDrag) {
    val actions = model.actions
    model.removal?.let { removal -> item(key = "pod_undo") { UndoBar(removal.label, actions.undoRemoval) } }
    if (model.ytNewChannels.isNotEmpty()) {
        item(key = "pod_yt_new") { NewYouTubeChannelsBanner(model.ytNewChannels, actions.reviewNewYouTube, actions.dismissNewYouTube) }
    }
    if (model.subscriptions.isEmpty()) {
        item(key = "pod_search") { SearchCard(model) }
        searchResultItems(model)
        queueItems(model, wholeQueueState, queueDrag)
        if (model.lists.isNotEmpty()) episodeListsRow(model)
        item(key = "pod_empty") { EmptyPodcastsCard(onBrowse = { actions.browseCategory(0) }, onImport = actions.openManage) }
        catalogItems(model)
        return
    }
    item(key = "pod_pages") { PageSwitch(model.page, model.newTotal, actions.openPage) }
    // the new episodes have filters of their own on top
    if (model.page != PodcastPage.NEW) {
        item(key = "pod_search") { SearchCard(model) }
        searchResultItems(model)
    }
    when (model.page) {
        PodcastPage.LISTEN -> listenItems(model, wholeQueueState, queueDrag)
        PodcastPage.NEW -> inboxItems(model)
        PodcastPage.SHOWS -> showsItems(model, columns)
    }
}

@Composable
private fun PageSwitch(page: PodcastPage, newCount: Int, onOpen: (PodcastPage) -> Unit) {
    SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
        PodcastPage.entries.forEachIndexed { i, p ->
            SegmentedButton(
                selected = page == p,
                onClick = { onOpen(p) },
                shape = SegmentedButtonDefaults.itemShape(i, PodcastPage.entries.size),
                // the colour tells which one it is; a tick would take the room of the words
                icon = {},
                contentPadding = PaddingValues(horizontal = 6.dp),
                label = {
                    val style = MaterialTheme.typography.labelLarge
                    BasicText(
                        if (p == PodcastPage.NEW && newCount > 0) "${p.titlePl} ($newCount)" else p.titlePl,
                        style = style.copy(color = LocalContentColor.current),
                        maxLines = 1,
                        autoSize = TextAutoSize.StepBased(minFontSize = 9.sp, maxFontSize = style.fontSize)
                    )
                }
            )
        }
    }
}

private fun LazyListScope.searchResultItems(model: PodcastTabModel) {
    val browse = model.browse
    val actions = model.actions
    browse.youtubeMeta?.let { yt ->
        item(key = "pod_yt") {
            YouTubeCard(
                yt,
                hasResults = browse.searchResults.isNotEmpty(),
                onFollow = { actions.followYouTubeChannel(yt.canonicalUrl) },
                onPlayVideo = yt.videoId?.let { id -> { actions.play(YouTubeChannels.singleVideoFeed(yt, id), 0) } }
            )
        }
    }
    if (browse.searchResults.isNotEmpty()) {
        item(key = "pod_results_h") {
            SectionHeader("Wyniki wyszukiwania", actionLabel = "Wyczyść", onAction = actions.clearSearch)
        }
        items(browse.searchResults.size, key = { "res_${it}_" + browse.searchResults[it].feedUrl }) { i ->
            val sub = browse.searchResults[i]
            val subscribed = model.subscriptions.any { it.feedUrl == sub.feedUrl }
            PodcastRow(sub, subscribed, onOpen = { actions.open(sub) }, onToggle = { toggleSubscription(actions, sub, subscribed) })
        }
    }
    browse.ytResults?.let { yt -> youTubeResultItems(model, yt) }
    browse.episodesFound?.let { found -> episodesFoundItems(model, found) }
}

/** "Do posłuchania", in the order it will play. */
private fun LazyListScope.queueItems(model: PodcastTabModel, wholeQueueState: MutableState<Boolean>, queueDrag: QueueDrag) {
    var wholeQueue by wholeQueueState
    val actions = model.actions
    val queue = PodcastQueue.withoutFinished(model.extras.podcastQueue, model.progress)
    if (queue.isEmpty()) return
    item(key = "pod_queue_h") {
        SectionHeader("Do posłuchania (${queue.size})", actionLabel = "Graj", actionIcon = Icons.Rounded.PlayArrow, onAction = { actions.playQueue(0) })
    }
    val saved = queue.map { it.audioUrl }
    val order = queueDrag.shown(saved)
    val byUrl = queue.associateBy { it.audioUrl }
    // a long list would push everything else off the screen
    val shown = if (wholeQueue || queue.size <= QUEUE_PREVIEW + 1) queue.size else QUEUE_PREVIEW
    items(shown, key = { QueueDrag.KEY + order[it] }) { idx ->
        val q = byUrl.getValue(order[idx])
        QueueRow(
            item = q,
            stored = model.progress[q.audioUrl],
            first = idx == 0,
            last = idx == order.lastIndex,
            drag = queueDrag,
            saved = saved,
            actions = actions,
            onPlay = { actions.playQueue(saved.indexOf(q.audioUrl)) },
            onPlace = actions.placeInQueue,
            onRemove = { actions.removeFromQueue(q.audioUrl) },
            modifier = if (queueDrag.held == q.audioUrl) Modifier else Modifier.animateItem()
        )
    }
    if (queue.size > QUEUE_PREVIEW + 1) {
        item(key = "pod_queue_all") {
            TextButton(onClick = { wholeQueue = !wholeQueue }, modifier = Modifier.fillMaxWidth()) {
                Text(if (wholeQueue) "Pokaż mniej" else "Pokaż całą listę (${queue.size})")
            }
        }
    }
}

/** "Do słuchania": what was chosen, what was started, what may be liked. */
private fun LazyListScope.listenItems(model: PodcastTabModel, wholeQueueState: MutableState<Boolean>, queueDrag: QueueDrag) {
    val actions = model.actions
    val queued = model.extras.podcastQueue.map { it.audioUrl }.toSet()
    val started = model.inProgress.filterNot { it.episode.audioUrl in queued }
    if (PodcastQueue.withoutFinished(model.extras.podcastQueue, model.progress).isEmpty()) {
        item(key = "pod_queue_empty") { NothingChosen(model.newTotal, onNew = { actions.openPage(PodcastPage.NEW) }) }
    }
    queueItems(model, wholeQueueState, queueDrag)
    episodeListsRow(model)
    if (started.isNotEmpty()) {
        item(key = "pod_started_h") {
            SectionHeader(
                "W trakcie (${started.size})",
                actionLabel = if (started.size > STARTED_PREVIEW) "Wszystkie" else null,
                onAction = { actions.setInboxView(true, model.browse.inboxByPodcast); actions.openPage(PodcastPage.NEW) }
            )
        }
        val shown = started.take(STARTED_PREVIEW)
        val keys = shown.stableKeys("st_") { it.episode.audioUrl }
        items(shown.size, key = { keys[it] }) { i ->
            val url = shown[i].episode.audioUrl
            NewEpisodeRow(
                shown[i], model,
                modifier = Modifier.animateItem(),
                canDismiss = false,
                swipeLeft = swipeRemove("Usuń z „W trakcie”") { actions.forgetStarted(url) }
            ) { close -> ForgetStartedLine(actions, url, close) }
        }
    }
    val longAgo = model.startedLongAgo.filterNot { it.episode.audioUrl in queued }
    if (longAgo.size >= LONG_AGO_FROM) {
        item(key = "pod_long_ago") {
            StartedLongAgo(
                longAgo.size,
                onShow = { actions.setInboxView(true, model.browse.inboxByPodcast); actions.openPage(PodcastPage.NEW) },
                onForget = { actions.forgetStartedMany(longAgo.map { it.episode.audioUrl }) }
            )
        }
    }
    if (started.isNotEmpty() || PodcastQueue.withoutFinished(model.extras.podcastQueue, model.progress).isNotEmpty()) {
        item(key = "pod_swipe_hint") { SwipeHint("Przesuń odcinek w lewo, aby go usunąć, albo w prawo, aby oznaczyć jako wysłuchany.") }
    }
    if (model.forYou.isNotEmpty()) {
        item(key = "pod_foryou_h") { SectionHeader("Dla Ciebie") }
        val keys = model.forYou.stableKeys("fy_") { it.episode.audioUrl }
        items(model.forYou.size, key = { keys[it] }) { i -> NewEpisodeRow(model.forYou[i], model) }
    }
    if (model.bookmarkCount > 0) {
        item(key = "pod_bookmarks") { QuietButton("Zakładki w odcinkach (${model.bookmarkCount})", Icons.Rounded.Bookmarks, actions.openBookmarks) }
    }
}

/** Offers to tidy up "W trakcie" once a few episodes have been lying there. */
@Composable
private fun StartedLongAgo(count: Int, onShow: () -> Unit, onForget: () -> Unit) {
    Surface(shape = AppShapes.medium, color = MaterialTheme.colorScheme.surfaceContainerLow, modifier = Modifier.fillMaxWidth()) {
        Column(Modifier.padding(start = 16.dp, end = 8.dp, top = 12.dp, bottom = 4.dp)) {
            Text(
                plural(count, "zaczęty odcinek czeka od dawna.", "zaczęte odcinki czekają od dawna.", "zaczętych odcinków czeka od dawna."),
                style = MaterialTheme.typography.bodyMedium
            )
            FlowRow(horizontalArrangement = Arrangement.spacedBy(4.dp, Alignment.End), modifier = Modifier.fillMaxWidth()) {
                TextButton(onClick = onShow) { Text("Zobacz", maxLines = 1, softWrap = false) }
                TextButton(onClick = onForget) { Text("Usuń wszystkie", maxLines = 1) }
            }
        }
    }
}

/** From this many episodes left alone on, tidying up is offered. */
private const val LONG_AGO_FROM = 3

@Composable
private fun NothingChosen(newCount: Int, onNew: () -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        SectionHeader("Do posłuchania")
        Text(
            "Lista jest pusta. Odcinek dodasz przyciskiem obok niego albo przesuwając go w lewo na stronie „Nowe”.",
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(horizontal = 4.dp)
        )
        if (newCount > 0) FilledTonalButton(onClick = onNew, modifier = Modifier.fillMaxWidth()) {
            Text("Zobacz ${plural(newCount, "nowy odcinek", "nowe odcinki", "nowych odcinków")}")
            Icon(Icons.AutoMirrored.Rounded.KeyboardArrowRight, contentDescription = null, modifier = Modifier.padding(start = 4.dp).size(18.dp))
        }
    }
}

/** "Podcasty": the followed ones and where to find more. */
private fun LazyListScope.showsItems(model: PodcastTabModel, columns: Int) {
    val actions = model.actions
    // The custom order is the stored one; other modes are chosen in "Zarządzaj".
    val subs = PodcastLibrary.sorted(model.subscriptions, model.extras.podcastSort, model.library.feeds, model.progress, model.nowMs, model::newCountOf)
    val shown = subs.filter { model.inGroup(it.feedUrl) }
    if (model.groups.isNotEmpty()) item(key = "pod_groups") { GroupChips(model) }
    item(key = "pod_subs_h") { SectionHeader("${model.group ?: "Twoje podcasty"} (${shown.size})", actionLabel = "Zarządzaj", onAction = actions.openManage) }
    if (model.groups.isEmpty() && subs.size >= GROUPS_HINT_FROM) item(key = "pod_groups_hint") { GroupChips(model) }
    val rows = shown.chunked(columns)
    items(rows.size, key = { "subs_row_${it}_" + rows[it].first().feedUrl }) { r ->
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp), modifier = Modifier.fillMaxWidth()) {
            rows[r].forEach { sub ->
                PodcastCoverTile(
                    sub = sub,
                    newCount = model.newCountOf(sub.feedUrl),
                    episodeCount = model.library.feeds[sub.feedUrl]?.episodes?.size ?: 0,
                    onOpen = { actions.open(sub) },
                    modifier = Modifier.weight(1f)
                )
            }
            repeat(columns - rows[r].size) { Spacer(modifier = Modifier.weight(1f)) }
        }
    }
    catalogItems(model)
    // Notifications, downloads, SponsorBlock and the inbox live in Settings → Podcasty i YouTube.
    item(key = "pod_settings") { QuietButton("Ustawienia podcastów", Icons.Rounded.Settings, actions.openSettings) }
}

@Composable
private fun QuietButton(label: String, icon: ImageVector, onClick: () -> Unit) {
    TextButton(onClick = onClick, modifier = Modifier.fillMaxWidth().padding(top = 4.dp)) {
        Icon(icon, contentDescription = null, modifier = Modifier.size(18.dp))
        Spacer(Modifier.width(8.dp))
        Text(label)
    }
}

/** From this many podcasts on, the tab offers to make groups. */
private const val GROUPS_HINT_FROM = 8
/** Episodes of "Do posłuchania" and "W trakcie" shown before asking for all of them. */
private const val QUEUE_PREVIEW = 5
private const val STARTED_PREVIEW = 3
