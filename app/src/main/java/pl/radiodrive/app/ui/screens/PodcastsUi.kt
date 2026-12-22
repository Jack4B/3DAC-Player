package pl.radiodrive.app.ui.screens

import pl.radiodrive.app.util.stableKeys
import pl.radiodrive.app.util.plural
import pl.radiodrive.app.data.PodcastSearchHistory
import pl.radiodrive.app.data.PodcastRecommendations
import pl.radiodrive.app.data.PodcastAutoQueue
import pl.radiodrive.app.data.PodcastGroups
import androidx.compose.material.icons.rounded.CreateNewFolder
import androidx.compose.material.icons.rounded.Bookmarks
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.rememberCoroutineScope
import kotlinx.coroutines.launch
import androidx.compose.material3.SuggestionChip
import androidx.compose.material3.AssistChip
import androidx.compose.material3.AlertDialog
import android.content.Intent
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import pl.radiodrive.app.data.PodcastInbox
import pl.radiodrive.app.data.YouTubeChannelRow
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.foundation.layout.PaddingValues
import pl.radiodrive.app.data.CatalogChannel
import pl.radiodrive.app.data.YouTubeCatalog
import pl.radiodrive.app.data.PodcastRemoval
import pl.radiodrive.app.data.YouTubeChannels
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.FormatListBulleted
import androidx.compose.material.icons.automirrored.rounded.OpenInNew
import androidx.compose.material.icons.automirrored.rounded.PlaylistAdd
import androidx.compose.material.icons.automirrored.rounded.PlaylistAddCheck
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Explore
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.KeyboardArrowUp
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Podcasts
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.SmartDisplay
import androidx.compose.material.icons.rounded.RadioButtonUnchecked
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.net.toUri
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import pl.radiodrive.app.data.ExtrasSettings
import pl.radiodrive.app.data.FeedEpisode
import pl.radiodrive.app.data.EpisodeFound
import pl.radiodrive.app.data.EpisodeSearch
import pl.radiodrive.app.data.ListenNext
import pl.radiodrive.app.data.PodcastSearchMode
import pl.radiodrive.app.data.RecentPlay
import pl.radiodrive.app.data.PodcastChapter
import pl.radiodrive.app.data.PodcastCodec
import pl.radiodrive.app.data.PodcastDirectory
import pl.radiodrive.app.data.PodcastEpisode
import pl.radiodrive.app.data.PodcastFeed
import pl.radiodrive.app.data.PodcastLibrary
import pl.radiodrive.app.data.PodcastLibraryState
import pl.radiodrive.app.data.PodcastPrefs
import pl.radiodrive.app.data.PodcastQueue
import pl.radiodrive.app.data.PodcastStore
import pl.radiodrive.app.data.PodcastSubscription
import pl.radiodrive.app.data.QueuedEpisode
import pl.radiodrive.app.data.YouTubeLinkMeta
import pl.radiodrive.app.data.YouTubeLinkResolver
import pl.radiodrive.app.data.coverFor
import pl.radiodrive.app.ui.components.CoverArtworkBox
import pl.radiodrive.app.util.TimeFormatters
import pl.radiodrive.app.util.quietly
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import pl.radiodrive.app.ui.theme.AppShapes
import pl.radiodrive.app.ui.theme.Corners

data class PodcastBrowseState(
    val loadingFeed: Boolean = false,
    val feed: PodcastFeed? = null,
    val searching: Boolean = false,
    val searchResults: List<PodcastSubscription> = emptyList(),
    val message: String? = null,
    /** Chapters by episode audio url, once loaded. */
    val chapters: Map<String, List<PodcastChapter>> = emptyMap(),
    val loadingChapters: Set<String> = emptySet(),
    /** Selected category of the directory, or -1 when it is closed. */
    val directoryIndex: Int = -1,
    val directory: List<PodcastSubscription> = emptyList(),
    val directoryLoading: Boolean = false,
    /** Public oEmbed metadata when the user pasted or shared a YouTube video/channel link. */
    val youtubeMeta: YouTubeLinkMeta? = null,
    /** Best matching episode index inside [feed] for the resolved YouTube video, if any. */
    val youtubeMatchedEpisodeIndex: Int? = null,
    /** The "Nowe odcinki" page is open. */
    val inboxOpen: Boolean = false,
    /** Episodes newer than this came after the previous visit of that page. */
    val inboxDividerMs: Long = 0L,
    /** "W trakcie" instead of "Nowe". */
    val inboxInProgress: Boolean = false,
    /** Grouped by podcast instead of by date. */
    val inboxByPodcast: Boolean = false,
    /** Only this podcast's episodes (feed url), or all. */
    val inboxFilter: String? = null,
    /** YouTube search: videos and channels, or null before a search. */
    val ytResults: pl.radiodrive.app.data.YouTubeSearchResults? = null,
    val ytSearching: Boolean = false,
    /** "Moje odcinki": found in the followed podcasts, or null before a search. */
    val episodesFound: List<EpisodeFound>? = null,
    val episodeSearching: Boolean = false,
    /** Episodes of the open [feed] with the typed words, or null when all are shown. */
    val feedFound: List<EpisodeFound>? = null,
    /** Only this group's podcasts in the tab and in "Nowe", or all. */
    val group: String? = null
)

class PodcastActions(
    val search: (String) -> Unit,
    val addByUrl: (String) -> Unit,
    val open: (PodcastSubscription) -> Unit,
    val closeFeed: () -> Unit,
    val subscribe: (PodcastSubscription) -> Unit,
    val unsubscribe: (String) -> Unit,
    val play: (PodcastFeed, Int) -> Unit,
    val markPlayed: (String, Boolean) -> Unit,
    val setPrefs: (String, PodcastPrefs) -> Unit = { _, _ -> },
    val setNotify: (Boolean) -> Unit = {},
    val setAutoDownload: (Boolean, Int) -> Unit = { _, _ -> },
    // downloaded episodes: space limit, "Słuchaj dalej" kept ready, how much they take, delete all
    val setDownloadLimit: (Int) -> Unit = {},
    val setPrefetchNext: (Boolean) -> Unit = {},
    val downloadsUsed: suspend () -> Pair<Int, Long> = { 0 to 0L },
    val clearDownloads: suspend () -> Unit = {},
    val loadChapters: (PodcastEpisode) -> Unit = {},
    val playAt: (PodcastFeed, Int, Long) -> Unit = { _, _, _ -> },
    val browseCategory: (Int) -> Unit = {},
    val closeDirectory: () -> Unit = {},
    val toggleQueue: (PodcastSubscription, PodcastEpisode) -> Unit = { _, _ -> },
    val moveQueue: (String, Int) -> Unit = { _, _ -> },
    val removeFromQueue: (String) -> Unit = {},
    val playQueue: (Int) -> Unit = {},
    val clearSearch: () -> Unit = {},
    /** Shows cached episodes; refreshes from the network only when stale. */
    val loadLibrary: () -> Unit = {},
    val refreshLibrary: () -> Unit = {},
    /** Follows a YouTube channel as audio (channel or video link). */
    val followYouTubeChannel: (String) -> Unit = {},
    /** Opens "Zarządzaj podcastami". */
    val openManage: () -> Unit = {},
    /** Brings back podcasts removed a moment ago. */
    val undoRemoval: () -> Unit = {},
    /** New YouTube subscriptions found by the weekly check: review / hide the banner. */
    val reviewNewYouTube: () -> Unit = {},
    val dismissNewYouTube: () -> Unit = {},
    // "Nowe odcinki" inbox
    val openInbox: () -> Unit = {},
    val closeInbox: () -> Unit = {},
    val setInboxView: (inProgress: Boolean, byPodcast: Boolean) -> Unit = { _, _ -> },
    val setInboxFilter: (String?) -> Unit = {},
    val markPlayedMany: (List<String>) -> Unit = {},
    val dismissMany: (List<String>) -> Unit = {},
    val queueMany: (List<FeedEpisode>) -> Unit = {},
    val download: (String) -> Unit = {},
    val setAutoHideDays: (Int) -> Unit = {},
    val setDigest: (Boolean) -> Unit = {},
    val setSponsorBlock: (Boolean, List<String>) -> Unit = { _, _ -> },
    /** Settings → "Podcasty i YouTube" (notifications, downloads, SponsorBlock, inbox). */
    val openSettings: () -> Unit = {},
    val searchYouTube: (String) -> Unit = {},
    val searchEpisodes: (String) -> Unit = {},
    /** Search inside the open podcast. */
    val filterFeed: (String) -> Unit = {},
    val setContinueQueue: (Boolean) -> Unit = {},
    val setYouTubeApiKey: (String) -> Unit = {},
    val setGroup: (String?) -> Unit = {},
    val assignGroup: (Set<String>, String) -> Unit = { _, _ -> },
    val setLeveling: (Boolean) -> Unit = {},
    val setForYou: (Boolean) -> Unit = {},
    val clearSearches: () -> Unit = {},
    val openBookmarks: () -> Unit = {},
    /** Several episodes (e.g. a "Dojazd" set) as one queue. */
    val playSet: (List<FeedEpisode>, String) -> Unit = { _, _ -> },
    /** "Słuchaj dalej". */
    val playListenNext: (List<QueuedEpisode>) -> Unit = {}
)

/** Everything the Podcasts tab shows, gathered in one place for [MainScreen]. */
class PodcastTabModel(
    val subscriptions: List<PodcastSubscription>,
    val progress: Map<String, Long>,
    val browse: PodcastBrowseState,
    val library: PodcastLibraryState,
    val extras: ExtrasSettings,
    val actions: PodcastActions,
    /** Podcasts removed a moment ago ("Cofnij" is offered). */
    val removal: PodcastRemoval? = null,
    /** Suggested YouTube channels. */
    val catalog: YouTubeCatalog = YouTubeCatalog(),
    /** Channels subscribed on YouTube since the last check (signed-in users). */
    val ytNewChannels: List<YouTubeChannelRow> = emptyList(),
    /** Listening time per podcast, for "Dla Ciebie". */
    val listenedMs: Map<String, Long> = emptyMap(),
    /** Time saved by skipping silence, per podcast. */
    val silenceSavedMs: Map<String, Long> = emptyMap(),
    /** Saved moments of episodes. */
    val bookmarkCount: Int = 0,
    /** "Ostatnio odtwarzane", for what was left unfinished. */
    val recentPlays: List<RecentPlay> = emptyList()
) {
    val nowMs: Long = System.currentTimeMillis()
    val groups: List<String> by lazy { PodcastGroups.names(subscriptions, extras) }
    /** The chosen group, as long as it still has podcasts. */
    val group: String? get() = browse.group?.takeIf { it in groups }
    fun inGroup(feedUrl: String): Boolean = group.let { it == null || PodcastGroups.groupOf(feedUrl, extras) == it }
    /** New episodes of the podcasts one listens to most, from the shown group. */
    val forYou: List<FeedEpisode> by lazy {
        if (!extras.podcastForYou) emptyList()
        else PodcastRecommendations.pick(
            inbox.filter { inGroup(it.subscription.feedUrl) },
            PodcastRecommendations.affinity(subscriptions, library.feeds, progress, listenedMs, nowMs),
            nowMs
        )
    }
    /** The "Nowe" inbox: everything not yet played, started, skipped or queued. */
    val inbox: List<FeedEpisode> by lazy { PodcastInbox.episodes(subscriptions, library.feeds, extras, progress, nowMs) }
    val inProgress: List<FeedEpisode> by lazy { PodcastInbox.inProgress(subscriptions, library.feeds, progress) }
    /** Announced premieres and live streams of followed YouTube channels. */
    val upcoming: List<FeedEpisode> by lazy { PodcastInbox.upcoming(subscriptions, library.feeds, nowMs) }
    val newTotal: Int get() = inbox.size
    /** "Słuchaj dalej": unfinished, favourites' new, "Do posłuchania", other new ones. */
    val listenNext: List<QueuedEpisode> by lazy { ListenNext.build(subscriptions, library.feeds, extras, progress, recentPlays, nowMs) }
    fun newCountOf(feedUrl: String): Int = inbox.count { it.subscription.feedUrl == feedUrl }
    /** The tab shows a sub-page (podcast, directory, new episodes) that system Back should close. */
    val hasSubPage: Boolean get() = browse.feed != null || browse.loadingFeed || browse.directoryIndex >= 0 || browse.inboxOpen
}

/** The Podcasts tab, as items of the main screen's list (one scroll for the whole tab). */
internal fun LazyListScope.podcastsTabItems(model: PodcastTabModel, gridColumns: Int) {
    val browse = model.browse
    val feed = browse.feed
    when {
        feed != null -> podcastDetailItems(model, feed)
        browse.loadingFeed -> item(key = "pod_loading_feed") {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                modifier = Modifier.padding(16.dp)
            ) {
                CircularProgressIndicator(modifier = Modifier.size(22.dp))
                Text("Pobieram listę odcinków…")
            }
        }
        browse.directoryIndex >= 0 -> directoryItems(model)
        browse.inboxOpen -> inboxItems(model)
        else -> overviewItems(model, gridColumns.coerceIn(2, 4))
    }
}

// ---------------------------------------------------------------- overview

private fun LazyListScope.overviewItems(model: PodcastTabModel, columns: Int) {
    val browse = model.browse
    val actions = model.actions
    // The custom order is the stored one; other modes are chosen in "Zarządzaj".
    val subs = PodcastLibrary.sorted(model.subscriptions, model.extras.podcastSort, model.library.feeds, model.progress, model.nowMs, model::newCountOf)
    model.removal?.let { removal -> item(key = "pod_undo") { UndoBar(removal, actions.undoRemoval) } }
    if (model.ytNewChannels.isNotEmpty()) {
        item(key = "pod_yt_new") { NewYouTubeChannelsBanner(model.ytNewChannels, actions.reviewNewYouTube, actions.dismissNewYouTube) }
    }
    item(key = "pod_search") { SearchCard(model) }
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
            val subscribed = subs.any { it.feedUrl == sub.feedUrl }
            PodcastRow(sub, subscribed, onOpen = { actions.open(sub) }, onToggle = { toggleSubscription(actions, sub, subscribed) })
        }
    }

    browse.ytResults?.let { yt -> youTubeResultItems(model, yt) }
    browse.episodesFound?.let { found -> episodesFoundItems(model, found) }

    val queue = PodcastQueue.withoutFinished(model.extras.podcastQueue, model.progress)
    if (queue.isNotEmpty()) {
        item(key = "pod_queue_h") { SectionHeader("Do posłuchania (${queue.size})") }
        val keys = queue.stableKeys("q_") { it.audioUrl }
        items(queue.size, key = { keys[it] }) { idx ->
            val q = queue[idx]
            Box(Modifier.animateItem()) {
            QueueRow(
                item = q,
                stored = model.progress[q.audioUrl],
                first = idx == 0,
                last = idx == queue.lastIndex,
                onPlay = { actions.playQueue(idx) },
                onMove = { delta -> actions.moveQueue(q.audioUrl, delta) },
                onRemove = { actions.removeFromQueue(q.audioUrl) }
            )
            }
        }
    }

    if (subs.isEmpty()) {
        item(key = "pod_empty") { EmptyPodcastsCard(onBrowse = { actions.browseCategory(0) }, onImport = actions.openManage) }
        catalogItems(model)
        return
    }

    if (model.groups.isNotEmpty() || subs.size >= GROUPS_HINT_FROM) {
        item(key = "pod_groups") { GroupChips(model) }
    }
    val inbox = model.inbox.filter { model.inGroup(it.subscription.feedUrl) }
    model.group?.let { g ->
        if (inbox.isNotEmpty()) item(key = "pod_group_play") {
            Button(onClick = { actions.playSet(inbox, g) }, modifier = Modifier.fillMaxWidth()) {
                Icon(Icons.Rounded.PlayArrow, contentDescription = null, modifier = Modifier.size(18.dp))
                Text("Graj nowe: $g (${inbox.size})", maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(start = 6.dp))
            }
        }
    }

    // Announced premieres and live streams: when they start, not playable yet.
    val upcoming = model.upcoming.filter { model.inGroup(it.subscription.feedUrl) }
    if (upcoming.isNotEmpty()) {
        item(key = "pod_soon_h") { SectionHeader("Wkrótce (${upcoming.size})") }
        val soon = upcoming.take(3)
        items(soon.size, key = { "soon_${it}_" + soon[it].episode.audioUrl }) { i ->
            val fe = soon[i]
            NewEpisodeRow(
                item = fe,
                stored = null,
                isNew = false,
                queued = PodcastQueue.contains(model.extras.podcastQueue, fe.episode.audioUrl),
                onPlay = { actions.play(fe.feed, fe.index) },
                onToggleQueue = { actions.toggleQueue(fe.subscription, fe.episode) }
            )
        }
    }
    val forYou = model.forYou
    if (forYou.isNotEmpty()) {
        item(key = "pod_foryou_h") { SectionHeader("Dla Ciebie") }
        items(forYou.size, key = { "fy_${it}_" + forYou[it].episode.audioUrl }) { i ->
            val fe = forYou[i]
            NewEpisodeRow(
                item = fe,
                stored = model.progress[fe.episode.audioUrl],
                isNew = true,
                queued = false,
                onPlay = { actions.play(fe.feed, fe.index) },
                onToggleQueue = { actions.toggleQueue(fe.subscription, fe.episode) }
            )
        }
    }
    // A short preview (a few per podcast); everything is on the "Nowe odcinki" page.
    val latest = PodcastInbox.preview(inbox.filterNot { fe -> forYou.any { it.episode.audioUrl == fe.episode.audioUrl } })
    item(key = "pod_new_h") {
        SectionHeader(
            if (inbox.isEmpty()) "Nowe odcinki" else "Nowe odcinki (${inbox.size})",
            actionLabel = if (model.library.refreshing) null else "Odśwież",
            onAction = actions.refreshLibrary,
            busy = model.library.refreshing
        )
    }
    if (inbox.isEmpty()) {
        item(key = "pod_new_empty") {
            Text(
                if (model.library.refreshing) "Sprawdzam nowe odcinki…" else "Brak nowych odcinków. Wszystko wysłuchane!",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(horizontal = 4.dp)
            )
        }
    }
    val latestKeys = latest.stableKeys("new_") { it.episode.audioUrl }
    items(latest.size, key = { latestKeys[it] }) { i ->
        val fe = latest[i]
        Box(Modifier.animateItem()) {
        NewEpisodeRow(
            item = fe,
            stored = model.progress[fe.episode.audioUrl],
            isNew = true,
            queued = PodcastQueue.contains(model.extras.podcastQueue, fe.episode.audioUrl),
            onPlay = { actions.play(fe.feed, fe.index) },
            onToggleQueue = { actions.toggleQueue(fe.subscription, fe.episode) }
        )
        }
    }

    if (inbox.isNotEmpty() || model.inProgress.isNotEmpty()) {
        item(key = "pod_new_all") {
            FilledTonalButton(onClick = actions.openInbox, modifier = Modifier.fillMaxWidth()) {
                Text(
                    when {
                        inbox.size > latest.size -> "Wszystkie nowe (${inbox.size})"
                        model.inProgress.isNotEmpty() -> "Nowe i w trakcie"
                        else -> "Wszystkie nowe"
                    }
                )
                Icon(Icons.AutoMirrored.Rounded.KeyboardArrowRight, contentDescription = null, modifier = Modifier.padding(start = 4.dp).size(18.dp))
            }
        }
    }
    val shownSubs = subs.filter { model.inGroup(it.feedUrl) }
    item(key = "pod_subs_h") { SectionHeader("${model.group ?: "Twoje podcasty"} (${shownSubs.size})", actionLabel = "Zarządzaj", onAction = actions.openManage) }
    val rows = shownSubs.chunked(columns)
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
    if (model.bookmarkCount > 0) {
        item(key = "pod_bookmarks") {
            TextButton(onClick = actions.openBookmarks, modifier = Modifier.fillMaxWidth().padding(top = 4.dp)) {
                Icon(Icons.Rounded.Bookmarks, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(8.dp))
                Text("Zakładki w odcinkach (${model.bookmarkCount})")
            }
        }
    }
    // Notifications, downloads, SponsorBlock and the inbox live in Settings → Podcasty i YouTube.
    item(key = "pod_settings") {
        TextButton(onClick = actions.openSettings, modifier = Modifier.fillMaxWidth().padding(top = 4.dp)) {
            Icon(Icons.Rounded.Settings, contentDescription = null, modifier = Modifier.size(18.dp))
            Spacer(Modifier.width(8.dp))
            Text("Ustawienia podcastów")
        }
    }
}

/** From this many podcasts on, the tab offers to make groups. */
private const val GROUPS_HINT_FROM = 8

/** "Wszystkie", then the user's groups; without groups yet, a way to make them. */
@Composable
internal fun GroupChips(model: PodcastTabModel) {
    LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
        if (model.groups.isEmpty()) {
            item(key = "gc_new") {
                AssistChip(
                    onClick = model.actions.openManage,
                    leadingIcon = { Icon(Icons.Rounded.CreateNewFolder, contentDescription = null, modifier = Modifier.size(18.dp)) },
                    label = { Text("Podziel podcasty na grupy") }
                )
            }
        } else {
            item(key = "gc_all") {
                FilterChip(selected = model.group == null, onClick = { model.actions.setGroup(null) }, label = { Text("Wszystkie") })
            }
            items(model.groups.size, key = { "gc_" + model.groups[it] }) { i ->
                val g = model.groups[i]
                val new = model.inbox.count { PodcastGroups.groupOf(it.subscription.feedUrl, model.extras) == g }
                FilterChip(
                    selected = model.group == g,
                    onClick = { model.actions.setGroup(if (model.group == g) null else g) },
                    label = { Text(if (new > 0) "$g ($new)" else g) }
                )
            }
        }
    }
}

/** Pick one of the groups, type a new one, or none. */
@Composable
internal fun GroupPickerDialog(title: String, current: String?, groups: List<String>, onPick: (String) -> Unit, onDismiss: () -> Unit) {
    var name by rememberSaveable { mutableStateOf("") }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FilterChip(selected = current == "", onClick = { onPick("") }, label = { Text("Bez grupy") })
                    groups.forEach { g -> FilterChip(selected = current == g, onClick = { onPick(g) }, label = { Text(g) }) }
                }
                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it.take(PodcastGroups.MAX_NAME) },
                    label = { Text("Nowa grupa") },
                    placeholder = { Text("np. Historia") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
            }
        },
        confirmButton = { Button(onClick = { onPick(name) }, enabled = name.isNotBlank()) { Text("Dodaj") } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Anuluj") } }
    )
}

@Composable
private fun NewYouTubeChannelsBanner(channels: List<YouTubeChannelRow>, onReview: () -> Unit, onDismiss: () -> Unit) {
    Surface(shape = AppShapes.medium, color = MaterialTheme.colorScheme.primaryContainer, modifier = Modifier.fillMaxWidth()) {
        Row(Modifier.padding(start = 14.dp, end = 4.dp, top = 8.dp, bottom = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            Icon(Icons.Rounded.Podcasts, contentDescription = null, tint = MaterialTheme.colorScheme.onPrimaryContainer)
            Column(Modifier.weight(1f).padding(horizontal = 10.dp)) {
                Text("Nowe subskrypcje na YouTube (${channels.size})", style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.onPrimaryContainer)
                Text(
                    channels.take(3).joinToString(", ") { it.title } + if (channels.size > 3) "…" else "",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onPrimaryContainer,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            TextButton(onClick = onReview) { Text("Przejrzyj") }
            IconButton(onClick = onDismiss) { Icon(Icons.Rounded.Close, contentDescription = "Ukryj") }
        }
    }
}

/** YouTube search results: channels (open, then follow like a podcast) and videos (play or queue). */
private fun LazyListScope.youTubeResultItems(model: PodcastTabModel, yt: pl.radiodrive.app.data.YouTubeSearchResults) {
    val actions = model.actions
    val followed = model.subscriptions.map { it.feedUrl }.toSet()
    val queued = model.extras.podcastQueue.map { it.audioUrl }.toSet()
    item(key = "yt_res_h") {
        SectionHeader("Na YouTube", actionLabel = "Wyczyść", onAction = actions.clearSearch)
    }
    val channels = yt.channels.take(6)
    items(channels.size, key = { "ytc_${it}_" + channels[it].channelId }) { i ->
        val ch = channels[i]
        val sub = ch.toSubscription()
        PodcastRow(
            sub.copy(author = ch.detail.ifBlank { "Kanał YouTube" }),
            subscribed = sub.feedUrl in followed,
            onOpen = { actions.open(sub) },
            onToggle = { if (sub.feedUrl in followed) actions.open(sub) else actions.subscribe(sub) }
        )
    }
    items(yt.videos.size, key = { "ytv_${it}_" + yt.videos[it].videoId }) { i ->
        val v = yt.videos[i]
        YouTubeVideoRow(
            v,
            queued = pl.radiodrive.app.data.YouTubeChannels.audioUrlFor(v.videoId) in queued,
            onPlay = { actions.play(v.toFeed(), 0) },
            onQueue = { v.toFeed().let { f -> actions.toggleQueue(f.subscription, f.episodes[0]) } }
        )
    }
}

@Composable
private fun YouTubeVideoRow(v: pl.radiodrive.app.data.YouTubeVideoHit, queued: Boolean, onPlay: () -> Unit, onQueue: () -> Unit) {
    Surface(onClick = onPlay, shape = AppShapes.medium, color = MaterialTheme.colorScheme.surfaceContainer, modifier = Modifier.fillMaxWidth()) {
        Row(modifier = Modifier.padding(start = 8.dp, end = 4.dp, top = 8.dp, bottom = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            CoverArtworkBox(
                artworkPathOrUrl = v.thumbnailUrl,
                fallbackLabel = v.title,
                fallbackIcon = Icons.Rounded.SmartDisplay,
                cornerRadius = Corners.small,
                modifier = Modifier.width(96.dp).height(54.dp)
            )
            Column(modifier = Modifier.weight(1f).padding(start = 12.dp)) {
                Text(v.title, style = MaterialTheme.typography.titleSmall, maxLines = 2, overflow = TextOverflow.Ellipsis)
                val detail = buildList {
                    if (v.channelTitle.isNotBlank()) add(v.channelTitle)
                    when {
                        v.live -> add("na żywo")
                        v.upcoming -> add("wkrótce")
                        v.durationSec > 0 -> add(pl.radiodrive.app.util.TimeFormatters.formatSeconds(v.durationSec.toInt()))
                    }
                    when {
                        v.published.isNotBlank() -> add(v.published)
                        v.publishedMs > 0 -> add(SimpleDateFormat("d MMM yyyy", Locale.forLanguageTag("pl")).format(Date(v.publishedMs)))
                    }
                }.joinToString(" · ")
                Text(detail, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            IconButton(onClick = onQueue) {
                Icon(
                    if (queued) Icons.AutoMirrored.Rounded.PlaylistAddCheck else Icons.AutoMirrored.Rounded.PlaylistAdd,
                    contentDescription = if (queued) "Usuń z „Do posłuchania”" else "Dodaj do „Do posłuchania”",
                    tint = MaterialTheme.colorScheme.primary
                )
            }
        }
    }
}

/** "Popularne kanały YouTube": suggested channels not followed yet, one tap opens the channel. */
private fun LazyListScope.catalogItems(model: PodcastTabModel) {
    val followed = model.subscriptions.map { it.feedUrl }.toSet()
    // Channels like the ones listened to first.
    val suggestions = PodcastRecommendations.orderCatalog(model.catalog.channels, model.listenedMs)
        .filterNot { YouTubeChannels.feedUrlFor(it.channelId) in followed }
    if (suggestions.isEmpty()) return
    item(key = "pod_cat_h") { SectionHeader("Popularne kanały YouTube") }
    item(key = "pod_cat_row") {
        LazyRow(horizontalArrangement = Arrangement.spacedBy(12.dp), contentPadding = PaddingValues(horizontal = 2.dp)) {
            items(suggestions.size, key = { "cat_${it}_" + suggestions[it].channelId }) { i ->
                val ch = suggestions[i]
                ChannelSuggestionTile(ch) { model.actions.open(ch.toSubscription()) }
            }
        }
    }
}

@Composable
private fun ChannelSuggestionTile(channel: CatalogChannel, onOpen: () -> Unit) {
    Surface(
        onClick = onOpen,
        shape = AppShapes.medium,
        color = MaterialTheme.colorScheme.surfaceContainer,
        modifier = Modifier.width(132.dp)
    ) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(6.dp),
            modifier = Modifier.padding(10.dp)
        ) {
            CoverArtworkBox(
                artworkPathOrUrl = channel.imageUrl,
                fallbackLabel = channel.title,
                modifier = Modifier.size(84.dp),
                cornerRadius = 42.dp
            )
            Text(
                channel.title,
                style = MaterialTheme.typography.labelLarge,
                fontWeight = FontWeight.SemiBold,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
                textAlign = TextAlign.Center
            )
            if (channel.category.isNotBlank()) {
                Text(
                    channel.category,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    textAlign = TextAlign.Center
                )
            }
        }
    }
}

private fun toggleSubscription(actions: PodcastActions, sub: PodcastSubscription, subscribed: Boolean) {
    if (subscribed) actions.unsubscribe(sub.feedUrl) else actions.subscribe(sub)
}

@Composable
private fun SearchCard(model: PodcastTabModel) {
    val actions = model.actions
    var query by rememberSaveable { mutableStateOf("") }
    var mode by rememberSaveable { mutableStateOf(PodcastSearchMode.PODCASTS) }
    val run: (String, PodcastSearchMode) -> Unit = { q, m ->
        when (m) {
            PodcastSearchMode.PODCASTS -> actions.search(q)
            PodcastSearchMode.YOUTUBE -> actions.searchYouTube(q)
            PodcastSearchMode.MY_EPISODES -> actions.searchEpisodes(q)
        }
    }
    val extractedUrl = YouTubeLinkResolver.extractFirstUrl(query)
    val isYouTube = extractedUrl != null && YouTubeLinkResolver.isYouTubeUrl(extractedUrl)
    Surface(shape = AppShapes.large, color = MaterialTheme.colorScheme.surfaceContainer, modifier = Modifier.fillMaxWidth()) {
        Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            OutlinedTextField(
                value = query,
                onValueChange = { query = it.take(300) },
                placeholder = {
                    Text(
                        when (mode) {
                            PodcastSearchMode.PODCASTS -> "Szukaj podcastu, wklej RSS lub link YouTube"
                            PodcastSearchMode.YOUTUBE -> "Szukaj filmów i kanałów na YouTube"
                            PodcastSearchMode.MY_EPISODES -> "Temat, gość, rozdział w Twoich podcastach"
                        }
                    )
                },
                leadingIcon = { Icon(Icons.Rounded.Search, contentDescription = null) },
                trailingIcon = {
                    if (query.isNotEmpty()) {
                        IconButton(onClick = { query = ""; actions.clearSearch() }) { Icon(Icons.Rounded.Close, contentDescription = "Wyczyść") }
                    }
                },
                singleLine = true,
                shape = AppShapes.medium,
                modifier = Modifier.fillMaxWidth()
            )
            val recent = PodcastSearchHistory.entries(model.extras.podcastSearches).filter { it.mode == mode }.take(5)
            if (query.isBlank() && recent.isNotEmpty()) {
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    recent.forEach { e ->
                        SuggestionChip(
                            onClick = { query = e.query; run(e.query, e.mode) },
                            label = { Text(e.query, maxLines = 1, overflow = TextOverflow.Ellipsis) }
                        )
                    }
                    TextButton(onClick = actions.clearSearches) { Text("Wyczyść") }
                }
            }
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                FilterChip(selected = mode == PodcastSearchMode.PODCASTS, onClick = { mode = PodcastSearchMode.PODCASTS }, label = { Text("Podcasty") })
                FilterChip(
                    selected = mode == PodcastSearchMode.YOUTUBE,
                    onClick = { mode = PodcastSearchMode.YOUTUBE },
                    leadingIcon = { Icon(Icons.Rounded.SmartDisplay, contentDescription = null, modifier = Modifier.size(18.dp)) },
                    label = { Text("YouTube") }
                )
                if (model.subscriptions.isNotEmpty()) {
                    FilterChip(selected = mode == PodcastSearchMode.MY_EPISODES, onClick = { mode = PodcastSearchMode.MY_EPISODES }, label = { Text("Moje odcinki") })
                }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                when {
                    isYouTube -> Button(onClick = { actions.addByUrl(query.trim()) }) { Text("Znajdź z YouTube") }
                    extractedUrl != null -> Button(onClick = { actions.addByUrl(query.trim()) }) { Text("Dodaj z RSS") }
                    else -> Button(onClick = { run(query, mode) }, enabled = query.trim().length >= 2) {
                        Text(
                            when (mode) {
                                PodcastSearchMode.PODCASTS -> "Szukaj"
                                PodcastSearchMode.YOUTUBE -> "Szukaj na YouTube"
                                PodcastSearchMode.MY_EPISODES -> "Szukaj w odcinkach"
                            }
                        )
                    }
                }
                OutlinedButton(onClick = { actions.browseCategory(0) }) {
                    Icon(Icons.Rounded.Explore, contentDescription = null, modifier = Modifier.size(18.dp))
                    Text("Katalog", modifier = Modifier.padding(start = 6.dp))
                }
                if (model.browse.searching || model.browse.ytSearching || model.browse.episodeSearching) CircularProgressIndicator(modifier = Modifier.size(22.dp))
            }
            model.browse.message?.let { Text(it, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.error) }
        }
    }
}

@Composable
private fun YouTubeCard(yt: YouTubeLinkMeta, hasResults: Boolean, onFollow: () -> Unit, onPlayVideo: (() -> Unit)?) {
    val context = LocalContext.current
    Surface(shape = AppShapes.medium, color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.55f), modifier = Modifier.fillMaxWidth()) {
        Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text("Rozpoznano link YouTube", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary)
            Text(yt.title, style = MaterialTheme.typography.titleMedium, maxLines = 2, overflow = TextOverflow.Ellipsis)
            if (yt.authorName.isNotBlank()) {
                Text("Kanał: ${yt.authorName}", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            Text(
                if (hasResults) "Poniżej pasujące podcasty audio (RSS, bez reklam YouTube). Możesz też słuchać samego kanału YouTube."
                else "Ten twórca nie ma podcastu audio w katalogu. Możesz słuchać kanału YouTube jako audio – bez obrazu, przez silnik 3DAC.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            if (onPlayVideo != null) {
                Button(onClick = onPlayVideo) {
                    Icon(Icons.Rounded.PlayArrow, contentDescription = null, modifier = Modifier.size(16.dp))
                    Text("Odtwórz ten film (sam dźwięk)", modifier = Modifier.padding(start = 6.dp))
                }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                FilledTonalButton(onClick = onFollow) {
                    Icon(Icons.Rounded.Podcasts, contentDescription = null, modifier = Modifier.size(16.dp))
                    Text("Słuchaj kanału", modifier = Modifier.padding(start = 6.dp))
                }
                OutlinedButton(onClick = { quietly { context.startActivity(Intent(Intent.ACTION_VIEW, yt.canonicalUrl.toUri())) } }) {
                    Icon(Icons.AutoMirrored.Rounded.OpenInNew, contentDescription = null, modifier = Modifier.size(16.dp))
                    Text("YouTube", modifier = Modifier.padding(start = 6.dp))
                }
            }
        }
    }
}

@Composable
private fun EmptyPodcastsCard(onBrowse: () -> Unit, onImport: () -> Unit) {
    Surface(shape = AppShapes.large, color = MaterialTheme.colorScheme.surfaceContainer, modifier = Modifier.fillMaxWidth()) {
        Column(
            modifier = Modifier.padding(24.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Icon(Icons.Rounded.Podcasts, contentDescription = null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(48.dp))
            Text("Nie subskrybujesz jeszcze podcastów", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
            Text(
                "Wyszukaj po nazwie, wklej adres RSS albo link z YouTube, lub przejrzyj ranking polskich podcastów.",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            FilledTonalButton(onClick = onBrowse) {
                Icon(Icons.Rounded.Explore, contentDescription = null, modifier = Modifier.size(18.dp))
                Text("Przeglądaj katalog", modifier = Modifier.padding(start = 6.dp))
            }
            TextButton(onClick = onImport) { Text("Import z YouTube lub pliku OPML") }
        }
    }
}

@Composable
private fun SectionHeader(title: String, actionLabel: String? = null, onAction: () -> Unit = {}, busy: Boolean = false) {
    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth().padding(top = 6.dp)) {
        Text(title, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
        if (busy) CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp)
        if (actionLabel != null) {
            TextButton(onClick = onAction) {
                if (actionLabel == "Odśwież") Icon(Icons.Rounded.Refresh, contentDescription = null, modifier = Modifier.size(18.dp).padding(end = 4.dp))
                Text(actionLabel)
            }
        }
    }
}

@Composable
private fun PodcastCoverTile(
    sub: PodcastSubscription,
    newCount: Int,
    episodeCount: Int,
    onOpen: () -> Unit,
    modifier: Modifier = Modifier
) {
    Column(modifier = modifier, verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Box {
            Surface(onClick = onOpen, shape = AppShapes.large, color = Color.Transparent) {
                CoverArtworkBox(
                    artworkPathOrUrl = sub.imageUrl,
                    fallbackLabel = sub.title,
                    fallbackIcon = Icons.Rounded.Podcasts,
                    cornerRadius = Corners.large,
                    modifier = Modifier.fillMaxWidth().aspectRatio(1f)
                )
            }
            if (newCount > 0) {
                Surface(
                    shape = AppShapes.small,
                    color = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.align(Alignment.TopEnd).padding(8.dp)
                ) {
                    Text(
                        if (newCount == 1) "1 nowy" else "$newCount nowe",
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onPrimary,
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                    )
                }
            }
        }
        Text(sub.title, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold, maxLines = 2, overflow = TextOverflow.Ellipsis)
        val sub2 = listOf(sub.author, if (episodeCount > 0) "$episodeCount odc." else "").filter { it.isNotBlank() }.joinToString(" · ")
        if (sub2.isNotBlank()) {
            Text(sub2, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
    }
}

@Composable
private fun NewEpisodeRow(
    item: FeedEpisode,
    stored: Long?,
    isNew: Boolean,
    queued: Boolean,
    onPlay: () -> Unit,
    onToggleQueue: () -> Unit
) {
    val ep = item.episode
    val dateFmt = remember { SimpleDateFormat("d MMM", Locale.forLanguageTag("pl-PL")) }
    val status = when {
        ep.isUpcoming(System.currentTimeMillis()) -> PodcastCodec.upcomingLabel(ep.scheduledMs, System.currentTimeMillis())
        stored != null && stored > 0 && ep.durationMs > 0 -> "zostało ${TimeFormatters.formatCompactRemaining(ep.durationMs - stored)}"
        ep.durationMs > 0 -> TimeFormatters.formatCompactRemaining(ep.durationMs)
        else -> ""
    }
    Surface(onClick = onPlay, shape = AppShapes.medium, color = MaterialTheme.colorScheme.surfaceContainer, modifier = Modifier.fillMaxWidth()) {
        Row(modifier = Modifier.padding(start = 8.dp, end = 4.dp, top = 8.dp, bottom = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            CoverArtworkBox(
                artworkPathOrUrl = ep.coverFor(item.subscription),
                fallbackLabel = item.subscription.title,
                fallbackIcon = Icons.Rounded.Podcasts,
                cornerRadius = Corners.small,
                modifier = Modifier.size(60.dp)
            )
            Column(modifier = Modifier.weight(1f).padding(start = 12.dp)) {
                Text(
                    item.subscription.title,
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.primary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(ep.title, style = MaterialTheme.typography.titleSmall, maxLines = 2, overflow = TextOverflow.Ellipsis)
                Text(
                    listOf(if (ep.pubDateMs > 0) dateFmt.format(Date(ep.pubDateMs)) else "", status, if (isNew) "nowy" else "")
                        .filter { it.isNotBlank() }.joinToString(" · "),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            IconButton(onClick = onToggleQueue) {
                Icon(
                    if (queued) Icons.AutoMirrored.Rounded.PlaylistAddCheck else Icons.AutoMirrored.Rounded.PlaylistAdd,
                    contentDescription = if (queued) "Usuń z listy Do posłuchania" else "Dodaj do listy Do posłuchania",
                    tint = if (queued) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
    }
}

@Composable
private fun PodcastRow(sub: PodcastSubscription, subscribed: Boolean, onOpen: () -> Unit, onToggle: () -> Unit, rank: Int = 0) {
    Surface(onClick = onOpen, shape = AppShapes.medium, color = MaterialTheme.colorScheme.surfaceContainer, modifier = Modifier.fillMaxWidth()) {
        Row(modifier = Modifier.padding(start = 8.dp, end = 4.dp, top = 8.dp, bottom = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            if (rank > 0) {
                Text(
                    "$rank",
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.width(30.dp).padding(start = 4.dp)
                )
            }
            CoverArtworkBox(
                artworkPathOrUrl = sub.imageUrl,
                fallbackLabel = sub.title,
                fallbackIcon = Icons.Rounded.Podcasts,
                cornerRadius = Corners.small,
                modifier = Modifier.size(56.dp)
            )
            Column(modifier = Modifier.weight(1f).padding(start = 12.dp)) {
                Text(sub.title, style = MaterialTheme.typography.titleMedium, maxLines = 2, overflow = TextOverflow.Ellipsis)
                if (sub.author.isNotBlank()) {
                    Text(sub.author, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
            }
            IconButton(onClick = onToggle) {
                Icon(
                    if (subscribed) Icons.Rounded.Check else Icons.Rounded.Add,
                    contentDescription = if (subscribed) "Przestań subskrybować" else "Subskrybuj",
                    tint = MaterialTheme.colorScheme.primary
                )
            }
        }
    }
}

// ---------------------------------------------------------------- directory

private fun LazyListScope.directoryItems(model: PodcastTabModel) {
    val browse = model.browse
    val actions = model.actions
    item(key = "dir_header") {
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                IconButton(onClick = actions.closeDirectory) { Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "Wróć") }
                Text("Katalog podcastów", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
                if (browse.directoryLoading) CircularProgressIndicator(modifier = Modifier.size(22.dp))
            }
            LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                itemsIndexed(PodcastDirectory.categories, key = { i, _ -> "cat_$i" }) { i, cat ->
                    FilterChip(selected = browse.directoryIndex == i, onClick = { actions.browseCategory(i) }, label = { Text(cat.label) })
                }
            }
            browse.message?.let { Text(it, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.error) }
            Text(
                "Ranking Apple Podcasts w Polsce. Stuknij, aby zobaczyć odcinki.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
    items(browse.directory.size, key = { i -> "dir_${i}_" + browse.directory[i].feedUrl }) { i ->
        val sub = browse.directory[i]
        val subscribed = model.subscriptions.any { it.feedUrl == sub.feedUrl }
        PodcastRow(sub, subscribed, rank = i + 1, onOpen = { actions.open(sub) }, onToggle = { toggleSubscription(actions, sub, subscribed) })
    }
}

// ---------------------------------------------------------------- one podcast

private fun LazyListScope.podcastDetailItems(model: PodcastTabModel, feed: PodcastFeed) {
    val actions = model.actions
    val stored = model.subscriptions.firstOrNull { it.feedUrl == feed.subscription.feedUrl }
    val subscribed = stored != null
    val sub = if (stored != null) PodcastLibrary.mergeSubscription(stored, feed.subscription) else feed.subscription
    val queuedUrls = model.extras.podcastQueue.map { it.audioUrl }.toSet()
    model.removal?.let { removal -> item(key = "det_undo") { UndoBar(removal, actions.undoRemoval) } }
    item(key = "det_header") {
        PodcastHeader(
            sub = sub,
            feed = feed,
            subscribed = subscribed,
            newCount = model.newCountOf(feed.subscription.feedUrl),
            progress = model.progress,
            actions = actions
        )
    }
    if (subscribed) item(key = "det_prefs") { PodcastPrefsRow(sub.feedUrl, model.extras.prefsFor(sub.feedUrl), actions, model.groups, model.silenceSavedMs[sub.feedUrl] ?: 0L) }
    if (feed.episodes.isEmpty()) {
        item(key = "det_empty") { Text("Brak odcinków audio w tym kanale.", style = MaterialTheme.typography.bodyMedium) }
        return
    }
    model.browse.youtubeMatchedEpisodeIndex?.takeIf { it in feed.episodes.indices }?.let { matchedIdx ->
        item(key = "det_yt_match") {
            Surface(
                onClick = { actions.play(feed, matchedIdx) },
                shape = AppShapes.medium,
                color = MaterialTheme.colorScheme.primaryContainer,
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Icon(Icons.Rounded.PlayArrow, contentDescription = null, tint = MaterialTheme.colorScheme.onPrimaryContainer)
                    Column(modifier = Modifier.weight(1f)) {
                        Text("Dopasowany odcinek z linku YouTube", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onPrimaryContainer)
                        Text(
                            feed.episodes[matchedIdx].title,
                            style = MaterialTheme.typography.titleSmall,
                            color = MaterialTheme.colorScheme.onPrimaryContainer,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            }
        }
    }
    if (feed.episodes.size >= FILTER_FROM) item(key = "det_filter") { FeedFilterField(feed.subscription.feedUrl, actions.filterFeed) }
    val found = model.browse.feedFound
    if (found != null) {
        item(key = "det_eps_h") { SectionHeader(if (found.isEmpty()) "Nie ma takiego odcinka" else "Znalezione (${found.size})") }
        items(found.size, key = { "f_${it}_" + found[it].episode.guid }) { i -> EpisodeFoundRow(found[i], model, showPodcast = false) }
        return
    }
    item(key = "det_eps_h") { SectionHeader("Odcinki (${feed.episodes.size})") }
    items(feed.episodes.size, key = { idx -> "ep_${idx}_" + feed.episodes[idx].guid }) { idx ->
        val ep = feed.episodes[idx]
        DetailEpisodeRow(model, feed, sub, idx, ep, ep.audioUrl in queuedUrls)
    }
}

/** From this many episodes on, a podcast's page has its own search field. */
private const val FILTER_FROM = 15

@Composable
private fun FeedFilterField(feedUrl: String, onFilter: (String) -> Unit) {
    var query by rememberSaveable(feedUrl) { mutableStateOf("") }
    // the field may come back with its text after scrolling or a rotation
    LaunchedEffect(feedUrl) { if (query.isNotBlank()) onFilter(query) }
    OutlinedTextField(
        value = query,
        onValueChange = { query = it.take(100); onFilter(query) },
        placeholder = { Text("Szukaj w odcinkach tego podcastu") },
        leadingIcon = { Icon(Icons.Rounded.Search, contentDescription = null) },
        trailingIcon = {
            if (query.isNotEmpty()) {
                IconButton(onClick = { query = ""; onFilter("") }) { Icon(Icons.Rounded.Close, contentDescription = "Wyczyść") }
            }
        },
        singleLine = true,
        shape = AppShapes.medium,
        modifier = Modifier.fillMaxWidth()
    )
}

private fun LazyListScope.episodesFoundItems(model: PodcastTabModel, found: List<EpisodeFound>) {
    item(key = "ep_found_h") {
        SectionHeader(
            if (found.size >= EpisodeSearch.LIMIT) "W Twoich odcinkach (najlepsze ${found.size})" else "W Twoich odcinkach (${found.size})",
            actionLabel = "Wyczyść",
            onAction = model.actions.clearSearch
        )
    }
    items(found.size, key = { "epf_${it}_" + found[it].episode.audioUrl }) { i -> EpisodeFoundRow(found[i], model, showPodcast = true) }
}

/** A found episode; found in a chapter, it can also be played from that chapter. */
@Composable
private fun EpisodeFoundRow(found: EpisodeFound, model: PodcastTabModel, showPodcast: Boolean) {
    val actions = model.actions
    val ep = found.episode
    val sub = found.feed.subscription
    val queued = PodcastQueue.contains(model.extras.podcastQueue, ep.audioUrl)
    Surface(
        onClick = { actions.play(found.feed, found.index) },
        shape = AppShapes.medium,
        color = MaterialTheme.colorScheme.surfaceContainer,
        modifier = Modifier.fillMaxWidth()
    ) {
        Row(modifier = Modifier.padding(start = 8.dp, end = 4.dp, top = 8.dp, bottom = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            CoverArtworkBox(
                artworkPathOrUrl = ep.coverFor(sub),
                fallbackLabel = sub.title,
                fallbackIcon = Icons.Rounded.Podcasts,
                cornerRadius = Corners.small,
                modifier = Modifier.size(60.dp)
            )
            Column(modifier = Modifier.weight(1f).padding(start = 12.dp)) {
                Text(ep.title, style = MaterialTheme.typography.titleSmall, maxLines = 2, overflow = TextOverflow.Ellipsis)
                val date = if (ep.pubDateMs > 0) SimpleDateFormat("d MMM yyyy", Locale.forLanguageTag("pl-PL")).format(Date(ep.pubDateMs)) else ""
                Text(
                    listOf(if (showPodcast) sub.title else "", date, if (model.progress[ep.audioUrl] == PodcastCodec.FINISHED) "wysłuchany" else "")
                        .filter { it.isNotBlank() }.joinToString(" · "),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                found.chapter?.let { ch ->
                    AssistChip(
                        onClick = { actions.playAt(found.feed, found.index, ch.startMs) },
                        leadingIcon = { Icon(Icons.Rounded.PlayArrow, contentDescription = "Graj od rozdziału", modifier = Modifier.size(18.dp)) },
                        label = { Text("${TimeFormatters.formatTimestamp(ch.startMs)} ${ch.title}", maxLines = 1, overflow = TextOverflow.Ellipsis) }
                    )
                }
                if (found.saidAtMs >= 0L) {
                    AssistChip(
                        onClick = { actions.playAt(found.feed, found.index, found.saidAtMs) },
                        leadingIcon = { Icon(Icons.Rounded.PlayArrow, contentDescription = "Graj od tego zdania", modifier = Modifier.size(18.dp)) },
                        label = { Text("${TimeFormatters.formatTimestamp(found.saidAtMs)} w rozmowie", maxLines = 1) }
                    )
                }
                if (found.snippet.isNotBlank()) {
                    Text(found.snippet, style = MaterialTheme.typography.bodySmall, maxLines = 3, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = 2.dp))
                }
            }
            IconButton(onClick = { actions.toggleQueue(sub, ep) }) {
                Icon(
                    if (queued) Icons.AutoMirrored.Rounded.PlaylistAddCheck else Icons.AutoMirrored.Rounded.PlaylistAdd,
                    contentDescription = if (queued) "Usuń z listy Do posłuchania" else "Dodaj do listy Do posłuchania",
                    tint = if (queued) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
    }
}

@Composable
private fun DetailEpisodeRow(model: PodcastTabModel, feed: PodcastFeed, sub: PodcastSubscription, idx: Int, ep: PodcastEpisode, queued: Boolean) {
    val context = LocalContext.current
    val dateFmt = remember { SimpleDateFormat("d.MM.yyyy", Locale.forLanguageTag("pl-PL")) }
    val downloaded by produceState(false, ep.audioUrl) {
        value = withContext(Dispatchers.IO) { PodcastStore.downloadedFile(context, ep.audioUrl) != null }
    }
    val actions = model.actions
    EpisodeRow(
        ep = ep,
        cover = ep.coverFor(sub),
        podcastTitle = sub.title,
        stored = model.progress[ep.audioUrl],
        dateText = if (ep.pubDateMs > 0) dateFmt.format(Date(ep.pubDateMs)) else "",
        downloaded = downloaded,
        queued = queued,
        chapters = model.browse.chapters[ep.audioUrl],
        chaptersLoading = ep.audioUrl in model.browse.loadingChapters,
        onPlay = { actions.play(feed, idx) },
        onTogglePlayed = { played -> actions.markPlayed(ep.audioUrl, played) },
        onToggleQueue = { actions.toggleQueue(sub, ep) },
        onLoadChapters = { actions.loadChapters(ep) },
        onPlayChapter = { startMs -> actions.playAt(feed, idx, startMs) }
    )
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun PodcastHeader(
    sub: PodcastSubscription,
    feed: PodcastFeed,
    subscribed: Boolean,
    newCount: Int,
    progress: Map<String, Long>,
    actions: PodcastActions
) {
    var descriptionOpen by rememberSaveable(sub.feedUrl) { mutableStateOf(false) }
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        IconButton(onClick = actions.closeFeed) { Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "Wróć") }
        Row(verticalAlignment = Alignment.CenterVertically) {
            CoverArtworkBox(
                artworkPathOrUrl = sub.imageUrl,
                fallbackLabel = sub.title,
                fallbackIcon = Icons.Rounded.Podcasts,
                cornerRadius = Corners.large,
                modifier = Modifier.size(140.dp)
            )
            Column(modifier = Modifier.weight(1f).padding(start = 16.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(sub.title, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold, maxLines = 3, overflow = TextOverflow.Ellipsis)
                if (sub.author.isNotBlank()) {
                    Text(sub.author, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.primary, maxLines = 2, overflow = TextOverflow.Ellipsis)
                }
                Text(
                    listOf(plural(feed.episodes.size, "odcinek", "odcinki", "odcinków"), if (newCount > 0) plural(newCount, "nowy", "nowe", "nowych") else "").filter { it.isNotBlank() }.joinToString(" · "),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            // "Play" resumes the newest episode that is not finished yet.
            val resumeIdx = feed.episodes.indexOfFirst { progress[it.audioUrl] != PodcastCodec.FINISHED }
            if (resumeIdx >= 0) {
                Button(onClick = { actions.play(feed, resumeIdx) }) {
                    Icon(Icons.Rounded.PlayArrow, contentDescription = null, modifier = Modifier.size(18.dp))
                    Text(if ((progress[feed.episodes[resumeIdx].audioUrl] ?: 0L) > 0L) "Wznów" else "Odtwórz najnowszy", modifier = Modifier.padding(start = 6.dp))
                }
            }
            if (subscribed) {
                OutlinedButton(onClick = { actions.unsubscribe(sub.feedUrl) }) {
                    Icon(Icons.Rounded.Check, contentDescription = null, modifier = Modifier.size(18.dp))
                    Text("Subskrybujesz", modifier = Modifier.padding(start = 6.dp))
                }
            } else {
                FilledTonalButton(onClick = { actions.subscribe(sub) }) {
                    Icon(Icons.Rounded.Add, contentDescription = null, modifier = Modifier.size(18.dp))
                    Text("Subskrybuj", modifier = Modifier.padding(start = 6.dp))
                }
            }
        }
        if (feed.description.isNotBlank()) {
            Text(
                feed.description,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = if (descriptionOpen) Int.MAX_VALUE else 3,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.combinedClickable(onClick = { descriptionOpen = !descriptionOpen })
            )
        }
    }
}

// ---------------------------------------------------------------- shared rows

@Composable
internal fun QueueRow(
    item: QueuedEpisode,
    stored: Long?,
    first: Boolean,
    last: Boolean,
    onPlay: () -> Unit,
    onMove: (Int) -> Unit,
    onRemove: () -> Unit
) {
    val ep = item.episode
    val status = when {
        ep.isUpcoming(System.currentTimeMillis()) -> PodcastCodec.upcomingLabel(ep.scheduledMs, System.currentTimeMillis())
        stored != null && stored > 0 && ep.durationMs > 0 -> "zostało ${TimeFormatters.formatCompactRemaining(ep.durationMs - stored)}"
        ep.durationMs > 0 -> TimeFormatters.formatCompactRemaining(ep.durationMs)
        else -> ""
    }
    Surface(onClick = onPlay, shape = AppShapes.medium, color = MaterialTheme.colorScheme.surfaceContainerHigh, modifier = Modifier.fillMaxWidth()) {
        Row(modifier = Modifier.padding(start = 8.dp, end = 2.dp, top = 8.dp, bottom = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            CoverArtworkBox(
                artworkPathOrUrl = ep.coverFor(item.subscription),
                fallbackLabel = item.subscription.title,
                fallbackIcon = Icons.Rounded.Podcasts,
                cornerRadius = Corners.small,
                modifier = Modifier.size(52.dp)
            )
            Column(modifier = Modifier.weight(1f).padding(start = 12.dp)) {
                Text(ep.title, style = MaterialTheme.typography.titleSmall, maxLines = 2, overflow = TextOverflow.Ellipsis)
                Text(
                    listOf(item.subscription.title, status).filter { it.isNotBlank() }.joinToString(" · "),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            IconButton(onClick = { onMove(-1) }, enabled = !first) { Icon(Icons.Rounded.KeyboardArrowUp, contentDescription = "Wyżej") }
            IconButton(onClick = { onMove(1) }, enabled = !last) { Icon(Icons.Rounded.KeyboardArrowDown, contentDescription = "Niżej") }
            IconButton(onClick = onRemove) { Icon(Icons.Rounded.Close, contentDescription = "Usuń z listy") }
        }
    }
}

/** One line for the Settings hub card. */
internal fun podcastHubSubtitle(extras: ExtrasSettings): String = buildList {
    add(if (!extras.podcastNotify) "Bez powiadomień" else if (extras.podcastDigest) "Podsumowanie dzienne" else "Powiadomienia")
    if (extras.podcastAutoDownload) add("Wi‑Fi: ${extras.podcastAutoDownloadCount} najnowsze")
    add(if (extras.sponsorBlock) "SponsorBlock" else "SponsorBlock wył.")
}.joinToString(" · ")

/** Settings → "Podcasty i YouTube". Per-podcast speed and intro skipping stay on the podcast's page. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun PodcastSettingsSection(extras: ExtrasSettings, actions: PodcastActions) {
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        AutomationCard(extras, actions)
        SponsorBlockCard(extras, actions)
        Surface(shape = AppShapes.medium, color = MaterialTheme.colorScheme.surfaceContainer, modifier = Modifier.fillMaxWidth()) {
            Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text("Nowe odcinki", style = MaterialTheme.typography.titleMedium)
                Text(
                    "Odcinek zostaje w „Nowe”, dopóki go nie wysłuchasz, nie pominiesz albo nie dodasz do kolejki. Starsze mogą znikać same.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Text("Chowaj nowe odcinki starsze niż", style = MaterialTheme.typography.bodyMedium)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    pl.radiodrive.app.data.PodcastInbox.AUTO_HIDE_CHOICES.forEach { d ->
                        FilterChip(
                            selected = extras.podcastAutoHideDays == d,
                            onClick = { actions.setAutoHideDays(d) },
                            label = { Text(if (d == 0) "Nigdy" else "$d dni") }
                        )
                    }
                }
            }
        }
        Surface(shape = AppShapes.medium, color = MaterialTheme.colorScheme.surfaceContainer, modifier = Modifier.fillMaxWidth()) {
            Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text("Odtwarzanie", style = MaterialTheme.typography.titleMedium)
                SwitchRow(
                    title = "Po odcinku graj dalej z „Do posłuchania”",
                    subtitle = "Odcinek włączony z dowolnego miejsca przechodzi potem na Twoją listę. Wyłączone: grają starsze odcinki tego samego podcastu.",
                    checked = extras.podcastContinueQueue,
                    onChange = actions.setContinueQueue
                )
                SwitchRow(
                    title = "Wyrównaj głośność głosów",
                    subtitle = "Cichy rozmówca i głośny prowadzący na podobnym poziomie, także między podcastami. Nie działa w trybie Pure Direct.",
                    checked = extras.podcastLeveling,
                    onChange = actions.setLeveling
                )
                SwitchRow(
                    title = "Sekcja „Dla Ciebie”",
                    subtitle = "Nowe odcinki podcastów, których słuchasz najwięcej. Liczone tylko w telefonie, nic nie jest wysyłane.",
                    checked = extras.podcastForYou,
                    onChange = actions.setForYou
                )
            }
        }
        YouTubeSearchKeyCard(extras.youtubeApiKey, actions.setYouTubeApiKey)
        Text(
            "Prędkość i pomijanie intro ustawiasz osobno dla każdego podcastu, na jego stronie.",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(horizontal = 4.dp)
        )
    }
}

@Composable
private fun YouTubeSearchKeyCard(saved: String, onSave: (String) -> Unit) {
    var key by rememberSaveable(saved) { mutableStateOf(saved) }
    val builtIn = pl.radiodrive.app.BuildConfig.YOUTUBE_API_KEY.isNotBlank()
    Surface(shape = AppShapes.medium, color = MaterialTheme.colorScheme.surfaceContainer, modifier = Modifier.fillMaxWidth()) {
        Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text("YouTube: wyszukiwanie", style = MaterialTheme.typography.titleMedium)
            Text(
                when {
                    saved.isNotBlank() -> "Szuka przez oficjalne API YouTube (Twój klucz). Gdy dzienny limit się wyczerpie, czyta stronę wyników."
                    builtIn -> "Szuka przez oficjalne API YouTube (klucz wbudowany). Gdy dzienny limit się wyczerpie, czyta stronę wyników."
                    else -> "Bez klucza czyta publiczną stronę wyników YouTube. Z kluczem API (Google Cloud → YouTube Data API v3) wyniki są pewniejsze."
                },
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            OutlinedTextField(
                value = key,
                onValueChange = { key = it.take(80) },
                label = { Text("Klucz API YouTube (opcjonalnie)") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth()
            )
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(onClick = { onSave(key) }, enabled = key.trim() != saved) { Text("Zapisz") }
                if (saved.isNotBlank()) OutlinedButton(onClick = { key = ""; onSave("") }) { Text("Usuń klucz") }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun SponsorBlockCard(extras: ExtrasSettings, actions: PodcastActions) {
    Surface(shape = AppShapes.medium, color = MaterialTheme.colorScheme.surfaceContainer, modifier = Modifier.fillMaxWidth()) {
        Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text("YouTube: SponsorBlock", style = MaterialTheme.typography.titleMedium)
            SwitchRow(
                title = "Pomijaj wstawki w filmach YouTube",
                subtitle = "Fragmenty zaznaczone przez społeczność SponsorBlock, np. reklamy sponsorów. Nie każdy film je ma. Do serwisu trafia tylko 4-znakowy skrót identyfikatora filmu.",
                checked = extras.sponsorBlock,
                onChange = { actions.setSponsorBlock(it, extras.sponsorBlockCategories) }
            )
            if (extras.sponsorBlock) {
                Text("Co pomijać", style = MaterialTheme.typography.bodyMedium)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    pl.radiodrive.app.data.SponsorBlock.Category.entries.forEach { c ->
                        val on = c.key in extras.sponsorBlockCategories
                        FilterChip(
                            selected = on,
                            onClick = {
                                val next = if (on) extras.sponsorBlockCategories - c.key else extras.sponsorBlockCategories + c.key
                                actions.setSponsorBlock(next.isNotEmpty(), next)
                            },
                            label = { Text(c.label) }
                        )
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun AutomationCard(extras: ExtrasSettings, actions: PodcastActions) {
    Surface(shape = AppShapes.medium, color = MaterialTheme.colorScheme.surfaceContainer, modifier = Modifier.fillMaxWidth()) {
        Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text("Automatycznie", style = MaterialTheme.typography.titleMedium)
            SwitchRow(
                title = "Powiadamiaj o nowych odcinkach",
                subtitle = "Sprawdzane co kilka godzin w tle.",
                checked = extras.podcastNotify,
                onChange = actions.setNotify
            )
            if (extras.podcastNotify) {
                SwitchRow(
                    title = "Jedno podsumowanie dziennie",
                    subtitle = "Zamiast osobnego powiadomienia dla każdego podcastu, np. „12 nowych odcinków w 5 podcastach”.",
                    checked = extras.podcastDigest,
                    onChange = actions.setDigest
                )
            }
            SwitchRow(
                title = "Pobieraj nowe odcinki przez Wi‑Fi",
                subtitle = "Grają bez internetu, także w Android Auto. Wysłuchane są usuwane.",
                checked = extras.podcastAutoDownload,
                onChange = { actions.setAutoDownload(it, extras.podcastAutoDownloadCount) }
            )
            if (extras.podcastAutoDownload) {
                Text("Ile najnowszych odcinków trzymać", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    listOf(1, 2, 3, 5).forEach { n ->
                        FilterChip(
                            selected = extras.podcastAutoDownloadCount == n,
                            onClick = { actions.setAutoDownload(true, n) },
                            label = { Text("$n") }
                        )
                    }
                }
                SwitchRow(
                    title = "Pobieraj też początek „Słuchaj dalej”",
                    subtitle = "${pl.radiodrive.app.data.PodcastDownloads.PREFETCH} pierwsze odcinki z listy, żeby były gotowe w trasie.",
                    checked = extras.podcastPrefetchNext,
                    onChange = actions.setPrefetchNext
                )
            }
        }
    }
    DownloadsCard(extras, actions)
}

/** Space taken by downloaded episodes, its limit and one button to free it. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun DownloadsCard(extras: ExtrasSettings, actions: PodcastActions) {
    var used by remember { mutableStateOf<Pair<Int, Long>?>(null) }
    var confirm by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    LaunchedEffect(extras.podcastDownloadLimitMb, extras.podcastDownloadsKept) { used = actions.downloadsUsed() }
    Surface(shape = AppShapes.medium, color = MaterialTheme.colorScheme.surfaceContainer, modifier = Modifier.fillMaxWidth()) {
        Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text("Pobrane odcinki", style = MaterialTheme.typography.titleMedium)
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    used?.let { (n, bytes) -> if (n == 0) "Nic nie jest pobrane" else "$n · ${pl.radiodrive.app.data.PodcastDownloads.sizeLabel(bytes)}" }.orEmpty(),
                    style = MaterialTheme.typography.bodyLarge,
                    modifier = Modifier.weight(1f)
                )
                OutlinedButton(onClick = { confirm = true }, enabled = (used?.first ?: 0) > 0) { Text("Usuń wszystkie") }
            }
            if (extras.podcastAutoDownload) {
                Text("Limit miejsca", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    pl.radiodrive.app.data.PodcastDownloads.LIMITS_MB.forEach { mb ->
                        FilterChip(
                            selected = extras.podcastDownloadLimitMb == mb,
                            onClick = { actions.setDownloadLimit(mb) },
                            label = { Text(pl.radiodrive.app.data.PodcastDownloads.limitLabel(mb)) }
                        )
                    }
                }
            }
            Text(
                "Wysłuchane są usuwane same, a gdy brakuje miejsca, najdawniej pobrane. Odcinki pobrane ręcznie zostają, dopóki ich nie wysłuchasz.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
    if (confirm) {
        AlertDialog(
            onDismissRequest = { confirm = false },
            title = { Text("Usunąć pobrane odcinki?") },
            text = {
                Text(
                    "Znikną wszystkie pliki odcinków oprócz tego, który teraz gra. Podcasty i postęp słuchania zostają." +
                        if (extras.podcastAutoDownload) " Najnowsze pobiorą się ponownie przez Wi‑Fi." else ""
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    confirm = false
                    scope.launch {
                        actions.clearDownloads()
                        used = actions.downloadsUsed()
                    }
                }) { Text("Usuń") }
            },
            dismissButton = { TextButton(onClick = { confirm = false }) { Text("Anuluj") } }
        )
    }
}

/** "Skraca długie pauzy w mowie. Zaoszczędzone: 12 min" */
internal fun silenceSubtitle(savedMs: Long): String {
    val min = savedMs / 60_000L
    val saved = when {
        savedMs < 1_000L -> return "Skraca długie pauzy w mowie."
        min < 1L -> "${savedMs / 1000} s"
        min < 60L -> "$min min"
        else -> "${min / 60} h ${min % 60} min"
    }
    return "Skraca długie pauzy w mowie. Zaoszczędzone: $saved"
}

@Composable
private fun SwitchRow(title: String, subtitle: String, checked: Boolean, onChange: (Boolean) -> Unit) {
    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
        Column(modifier = Modifier.weight(1f).padding(end = 8.dp)) {
            Text(title, style = MaterialTheme.typography.bodyLarge)
            Text(subtitle, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Switch(checked = checked, onCheckedChange = onChange)
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun PodcastPrefsRow(
    feedUrl: String,
    prefs: PodcastPrefs,
    actions: PodcastActions,
    groups: List<String> = emptyList(),
    silenceSavedMs: Long = 0L
) {
    var open by rememberSaveable(feedUrl) { mutableStateOf(false) }
    var newGroup by rememberSaveable(feedUrl) { mutableStateOf(false) }
    val youTube = YouTubeChannels.isYouTubeFeed(feedUrl)
    val summary = buildString {
        append(if (youTube) "YouTube · ${formatSpeed(prefs.speed)}" else "Prędkość ${formatSpeed(prefs.speed)}")
        if (prefs.group.isNotBlank()) append(" · ${prefs.group}")
        if (prefs.autoQueue != PodcastAutoQueue.OFF) append(" · ulubiony")
        if (prefs.skipIntroSec > 0) append(" · pomija ${prefs.skipIntroSec} s intro")
        if (prefs.skipOutroSec > 0) append(" · kończy ${prefs.skipOutroSec} s wcześniej")
        if (prefs.skipSilence && !youTube) append(" · pomija ciszę")
        if (YouTubeChannels.isChannelFeed(feedUrl)) append(" · " + youTubeKindsLabel(prefs))
        if (prefs.include.isNotBlank() || prefs.exclude.isNotBlank()) append(" · filtr tytułów")
        if (!prefs.notify) append(" · bez powiadomień")
    }
    Surface(onClick = { open = !open }, shape = AppShapes.medium, color = MaterialTheme.colorScheme.surfaceContainer, modifier = Modifier.fillMaxWidth()) {
        Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Rounded.Tune, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                Text(summary, style = MaterialTheme.typography.bodyLarge, modifier = Modifier.weight(1f).padding(start = 10.dp))
                Text(if (open) "Zwiń" else "Zmień", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary)
            }
            if (open) {
                Text("Prędkość tego podcastu", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    listOf(0.8f, 1.0f, 1.2f, 1.5f, 1.75f, 2.0f).forEach { sp ->
                        FilterChip(
                            selected = kotlin.math.abs(prefs.speed - sp) < 0.01f,
                            onClick = { actions.setPrefs(feedUrl, prefs.copy(speed = sp)) },
                            label = { Text(formatSpeed(sp)) }
                        )
                    }
                }
                if (youTube) {
                    Text(
                        "Przyspiesza odtwarzacz YouTube (głos zachowuje wysokość). Czas na pasku odtwarzania jest już przeliczony na tę prędkość.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                if (!youTube) {
                    SwitchRow("Pomijaj ciszę", silenceSubtitle(silenceSavedMs), prefs.skipSilence) {
                        actions.setPrefs(feedUrl, prefs.copy(skipSilence = it))
                    }
                }
                Text("Pomijaj intro na początku odcinka", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    listOf(0, 15, 30, 45, 60, 90).forEach { sec ->
                        FilterChip(
                            selected = prefs.skipIntroSec == sec,
                            onClick = { actions.setPrefs(feedUrl, prefs.copy(skipIntroSec = sec)) },
                            label = { Text(if (sec == 0) "Nie" else "$sec s") }
                        )
                    }
                }
                PrefLabel("Kończ przed końcem odcinka (napisy, reklamy)")
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    listOf(0, 15, 30, 60, 90, 120).forEach { sec ->
                        FilterChip(
                            selected = prefs.skipOutroSec == sec,
                            onClick = { actions.setPrefs(feedUrl, prefs.copy(skipOutroSec = sec)) },
                            label = { Text(if (sec == 0) "Nie" else "$sec s") }
                        )
                    }
                }
                PrefLabel("Grupa")
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FilterChip(selected = prefs.group.isBlank(), onClick = { actions.assignGroup(setOf(feedUrl), "") }, label = { Text("Bez grupy") })
                    groups.forEach { g ->
                        FilterChip(selected = prefs.group == g, onClick = { actions.assignGroup(setOf(feedUrl), g) }, label = { Text(g) })
                    }
                    AssistChip(onClick = { newGroup = true }, label = { Text("Nowa…") })
                }
                if (newGroup) {
                    GroupPickerDialog("Grupa podcastu", prefs.group, groups, onPick = { actions.assignGroup(setOf(feedUrl), it); newGroup = false }) { newGroup = false }
                }
                PrefLabel("Ulubiony: nowe odcinki same trafiają do „Do posłuchania”")
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    listOf(PodcastAutoQueue.OFF to "Nie", PodcastAutoQueue.AT_FRONT to "Na początek", PodcastAutoQueue.AT_END to "Na koniec").forEach { (mode, label) ->
                        FilterChip(
                            selected = prefs.autoQueue == mode,
                            onClick = {
                                val since = if (prefs.autoQueue == PodcastAutoQueue.OFF) System.currentTimeMillis() else prefs.autoQueueSinceMs
                                actions.setPrefs(feedUrl, prefs.copy(autoQueue = mode, autoQueueSinceMs = if (mode == PodcastAutoQueue.OFF) 0L else since))
                            },
                            label = { Text(label) }
                        )
                    }
                }
                PrefLabel("Nowe odcinki znikają z „Nowe” po")
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    listOf(PodcastPrefs.AUTO_HIDE_GENERAL, 1, 2, 7, 14, 30, 0).forEach { d ->
                        FilterChip(
                            selected = prefs.autoHideDays == d,
                            onClick = { actions.setPrefs(feedUrl, prefs.copy(autoHideDays = d)) },
                            label = { Text(when (d) { PodcastPrefs.AUTO_HIDE_GENERAL -> "Jak ogólnie"; 0 -> "Nigdy"; 1 -> "1 dniu"; else -> "$d dniach" }) }
                        )
                    }
                }
                PrefSwitch("Powiadomienia o nowych odcinkach", prefs.notify) { actions.setPrefs(feedUrl, prefs.copy(notify = it)) }
                if (YouTubeChannels.isChannelFeed(feedUrl)) {
                    Text("Co pokazywać z kanału", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        // At least one kind stays on.
                        val on = listOf(prefs.ytVideos, prefs.ytLive, prefs.ytShorts).count { it }
                        FilterChip(
                            selected = prefs.ytVideos,
                            onClick = { if (!prefs.ytVideos || on > 1) actions.setPrefs(feedUrl, prefs.copy(ytVideos = !prefs.ytVideos)) },
                            label = { Text("Filmy") }
                        )
                        FilterChip(
                            selected = prefs.ytLive,
                            onClick = { if (!prefs.ytLive || on > 1) actions.setPrefs(feedUrl, prefs.copy(ytLive = !prefs.ytLive)) },
                            label = { Text("Na żywo") }
                        )
                        FilterChip(
                            selected = prefs.ytShorts,
                            onClick = { if (!prefs.ytShorts || on > 1) actions.setPrefs(feedUrl, prefs.copy(ytShorts = !prefs.ytShorts)) },
                            label = { Text("Shorts") }
                        )
                    }
                    Text(
                        "„Na żywo” to zapisy transmisji – na wielu kanałach (np. Kanał Zero) to główne programy.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                TitleFilterEditor(prefs) { include, exclude -> actions.setPrefs(feedUrl, prefs.copy(include = include, exclude = exclude)) }
            }
        }
    }
}

@Composable
private fun PrefLabel(text: String) {
    Text(text, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
}

@Composable
private fun PrefSwitch(label: String, checked: Boolean, onChange: (Boolean) -> Unit) {
    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
        Text(label, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f))
        Switch(checked = checked, onCheckedChange = onChange)
    }
}

/** "Only titles with …" / "hide titles with …", e.g. one show of a big YouTube channel. */
@Composable
private fun TitleFilterEditor(prefs: PodcastPrefs, onApply: (String, String) -> Unit) {
    var include by rememberSaveable(prefs.include) { mutableStateOf(prefs.include) }
    var exclude by rememberSaveable(prefs.exclude) { mutableStateOf(prefs.exclude) }
    Text("Filtr tytułów (słowa oddziel przecinkiem)", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
    OutlinedTextField(
        value = include,
        onValueChange = { include = it.take(200) },
        label = { Text("Tylko odcinki z") },
        placeholder = { Text("np. Dwóch Typów, Pierwszy gwizdek") },
        singleLine = true,
        modifier = Modifier.fillMaxWidth()
    )
    OutlinedTextField(
        value = exclude,
        onValueChange = { exclude = it.take(200) },
        label = { Text("Ukryj odcinki z") },
        placeholder = { Text("np. zwiastun, #shorts") },
        singleLine = true,
        modifier = Modifier.fillMaxWidth()
    )
    if (include.trim() != prefs.include || exclude.trim() != prefs.exclude) {
        Button(onClick = { onApply(include.trim(), exclude.trim()) }) { Text("Zastosuj filtr") }
    }
}

internal fun youTubeKindsLabel(prefs: PodcastPrefs): String =
    listOfNotNull(
        "filmy".takeIf { prefs.ytVideos },
        "na żywo".takeIf { prefs.ytLive },
        "Shorts".takeIf { prefs.ytShorts }
    ).joinToString(" + ")

internal fun formatSpeed(speed: Float): String {
    val tenths = speed * 10f
    val pattern = if (kotlin.math.abs(tenths - kotlin.math.round(tenths)) < 0.001f) "%.1f" else "%.2f"
    return pattern.format(Locale.forLanguageTag("pl-PL"), speed) + "×"
}

@Composable
internal fun EpisodeRow(
    ep: PodcastEpisode,
    cover: String,
    podcastTitle: String,
    stored: Long?,
    dateText: String,
    downloaded: Boolean,
    queued: Boolean,
    chapters: List<PodcastChapter>?,
    chaptersLoading: Boolean,
    onPlay: () -> Unit,
    onTogglePlayed: (Boolean) -> Unit,
    onToggleQueue: () -> Unit,
    onLoadChapters: () -> Unit,
    onPlayChapter: (Long) -> Unit
) {
    var chaptersOpen by rememberSaveable(ep.audioUrl) { mutableStateOf(false) }
    val finished = stored == PodcastCodec.FINISHED
    val status = when {
        ep.isUpcoming(System.currentTimeMillis()) -> PodcastCodec.upcomingLabel(ep.scheduledMs, System.currentTimeMillis())
        finished -> "Wysłuchany"
        stored != null && stored > 0 && ep.durationMs > 0 -> "Zostało ${TimeFormatters.formatCompactRemaining(ep.durationMs - stored)}"
        stored != null && stored > 0 -> "Wznów od ${TimeFormatters.formatTimestamp(stored)}"
        ep.durationMs > 0 -> TimeFormatters.formatCompactRemaining(ep.durationMs)
        else -> ""
    }
    Surface(onClick = onPlay, shape = AppShapes.medium, color = MaterialTheme.colorScheme.surfaceContainer, modifier = Modifier.fillMaxWidth()) {
        Row(modifier = Modifier.padding(start = 8.dp, end = 4.dp, top = 8.dp, bottom = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            CoverArtworkBox(
                artworkPathOrUrl = cover,
                fallbackLabel = podcastTitle,
                fallbackIcon = Icons.Rounded.Podcasts,
                cornerRadius = Corners.small,
                modifier = Modifier.size(56.dp)
            )
            Column(modifier = Modifier.weight(1f).padding(start = 12.dp)) {
                Text(
                    ep.title,
                    style = MaterialTheme.typography.titleMedium,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                    color = if (finished) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.onSurface
                )
                Text(
                    listOf(dateText, status, if (downloaded) "pobrany" else "").filter { it.isNotBlank() }.joinToString(" · "),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            if (ep.hasChapters) {
                IconButton(onClick = { chaptersOpen = !chaptersOpen; if (chaptersOpen) onLoadChapters() }) {
                    Icon(
                        Icons.AutoMirrored.Rounded.FormatListBulleted,
                        contentDescription = if (chaptersOpen) "Zwiń rozdziały" else "Rozdziały",
                        tint = if (chaptersOpen) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
            IconButton(onClick = onToggleQueue) {
                Icon(
                    if (queued) Icons.AutoMirrored.Rounded.PlaylistAddCheck else Icons.AutoMirrored.Rounded.PlaylistAdd,
                    contentDescription = if (queued) "Usuń z listy Do posłuchania" else "Dodaj do listy Do posłuchania",
                    tint = if (queued) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            IconButton(onClick = { onTogglePlayed(!finished) }) {
                Icon(
                    if (finished) Icons.Rounded.CheckCircle else Icons.Rounded.RadioButtonUnchecked,
                    contentDescription = if (finished) "Oznacz jako niewysłuchany" else "Oznacz jako wysłuchany",
                    tint = if (finished) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
    }
    if (chaptersOpen) {
        Column(modifier = Modifier.fillMaxWidth().padding(start = 12.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            when {
                chaptersLoading -> Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp)
                    Text("Wczytuję rozdziały…", style = MaterialTheme.typography.bodySmall)
                }
                chapters.isNullOrEmpty() -> Text(
                    "Nie udało się wczytać rozdziałów.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                else -> chapters.forEach { ch ->
                    Surface(onClick = { onPlayChapter(ch.startMs) }, shape = AppShapes.small, color = MaterialTheme.colorScheme.surfaceContainerLow, modifier = Modifier.fillMaxWidth()) {
                        Row(modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp)) {
                            Text(
                                TimeFormatters.formatTimestamp(ch.startMs),
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.padding(end = 10.dp)
                            )
                            Text(ch.title, style = MaterialTheme.typography.bodyMedium, maxLines = 2, overflow = TextOverflow.Ellipsis)
                        }
                    }
                }
            }
        }
    }
}
