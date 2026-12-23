package pl.radiodrive.app.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.FormatListBulleted
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Bookmarks
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.CreateNewFolder
import androidx.compose.material.icons.rounded.Explore
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.KeyboardArrowUp
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.NotificationAdd
import androidx.compose.material.icons.rounded.NotificationsActive
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Podcasts
import androidx.compose.material.icons.rounded.RadioButtonUnchecked
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.UnfoldMore
import androidx.compose.material.icons.rounded.VerticalAlignTop
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import pl.radiodrive.app.data.EpisodeFound
import pl.radiodrive.app.data.EpisodeList
import pl.radiodrive.app.data.ExtrasSettings
import pl.radiodrive.app.data.FeedEpisode
import pl.radiodrive.app.data.ListenNext
import pl.radiodrive.app.data.PodcastChapter
import pl.radiodrive.app.data.PodcastCodec
import pl.radiodrive.app.data.PodcastEpisode
import pl.radiodrive.app.data.PodcastFeed
import pl.radiodrive.app.data.PodcastGroups
import pl.radiodrive.app.data.PodcastInbox
import pl.radiodrive.app.data.PodcastLibrary
import pl.radiodrive.app.data.PodcastLibraryState
import pl.radiodrive.app.data.PodcastPrefs
import pl.radiodrive.app.data.PodcastQueue
import pl.radiodrive.app.data.PodcastRecommendations
import pl.radiodrive.app.data.PodcastRemoval
import pl.radiodrive.app.data.PodcastSubscription
import pl.radiodrive.app.data.Premieres
import pl.radiodrive.app.data.QueuedEpisode
import pl.radiodrive.app.data.RecentPlay
import pl.radiodrive.app.data.YouTubeCatalog
import pl.radiodrive.app.data.YouTubeChannelRow
import pl.radiodrive.app.data.YouTubeChannels
import pl.radiodrive.app.data.YouTubeLinkMeta
import pl.radiodrive.app.data.YouTubeSearchResults
import pl.radiodrive.app.data.coverFor
import pl.radiodrive.app.ui.components.CoverArtworkBox
import pl.radiodrive.app.ui.theme.AppShapes
import pl.radiodrive.app.ui.theme.Corners
import pl.radiodrive.app.util.TimeFormatters
import pl.radiodrive.app.util.plural
import pl.radiodrive.app.util.stableKeys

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
    val ytResults: YouTubeSearchResults? = null,
    val ytSearching: Boolean = false,
    /** "Moje odcinki": found in the followed podcasts, or null before a search. */
    val episodesFound: List<EpisodeFound>? = null,
    val episodeSearching: Boolean = false,
    /** Episodes of the open [feed] with the typed words, or null when all are shown. */
    val feedFound: List<EpisodeFound>? = null,
    /** Only this group's podcasts in the tab and in "Nowe", or all. */
    val group: String? = null,
    /** The page of one of the user's own lists is open. */
    val listOpen: Long? = null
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
    /** An episode right before another one of "Do posłuchania", or at its end (null). */
    val placeInQueue: (String, String?) -> Unit = { _, _ -> },
    /** The bell of an announced premiere: tell when it starts. */
    val toggleReminder: (PodcastSubscription, PodcastEpisode) -> Unit = { _, _ -> },
    val setPremiereToQueue: (Boolean) -> Unit = {},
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
    val playListenNext: (List<QueuedEpisode>) -> Unit = {},
    /** "Opis odcinka" and "Dodaj do listy…" of an episode's menu. */
    val showInfo: (PodcastSubscription, PodcastEpisode) -> Unit = { _, _ -> },
    val pickLists: (PodcastSubscription, PodcastEpisode) -> Unit = { _, _ -> },
    val lists: EpisodeListActions = EpisodeListActions()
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
    /** The user's own list whose page is open, as long as it exists. */
    val openList: EpisodeList? get() = extras.podcastLists.firstOrNull { it.id == browse.listOpen }
    /** The tab shows a sub-page (podcast, directory, a list, new episodes) that system Back should close. */
    val hasSubPage: Boolean get() = browse.feed != null || browse.loadingFeed || browse.directoryIndex >= 0 || openList != null || browse.inboxOpen
}

/** The Podcasts tab, as items of the main screen's list (one scroll for the whole tab). */
internal fun LazyListScope.podcastsTabItems(model: PodcastTabModel, gridColumns: Int, wholeQueueState: MutableState<Boolean>, queueDrag: QueueDrag) {
    val browse = model.browse
    val feed = browse.feed
    val list = model.openList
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
        list != null -> episodeListItems(model, list, queueDrag)
        browse.inboxOpen -> inboxItems(model)
        else -> overviewItems(model, gridColumns.coerceIn(2, 4), wholeQueueState, queueDrag)
    }
}

// ---------------------------------------------------------------- overview

private fun LazyListScope.overviewItems(model: PodcastTabModel, columns: Int, wholeQueueState: MutableState<Boolean>, queueDrag: QueueDrag) {
    var wholeQueue by wholeQueueState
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

    if (model.extras.podcastLists.isNotEmpty()) episodeListsRow(model)

    if (subs.isEmpty()) {
        item(key = "pod_empty") { EmptyPodcastsCard(onBrowse = { actions.browseCategory(0) }, onImport = actions.openManage) }
        catalogItems(model)
        return
    }

    if (model.groups.isNotEmpty()) {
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
                queued = PodcastQueue.contains(model.extras.podcastQueue, fe.episode.audioUrl),
                reminded = Premieres.contains(model.extras.premieres, fe.episode.audioUrl),
                actions = actions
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
                queued = false,
                actions = actions
            )
        }
    }
    // A short preview (a few per podcast); everything is on the "Nowe odcinki" page.
    val latest = PodcastInbox.preview(inbox.filterNot { fe -> forYou.any { it.episode.audioUrl == fe.episode.audioUrl } }, size = NEW_PREVIEW)
    item(key = "pod_new_h") {
        SectionHeader(
            if (inbox.isEmpty()) "Nowe odcinki" else "Nowe odcinki (${inbox.size})",
            actionLabel = if (model.library.refreshing) null else "Odśwież",
            actionIcon = Icons.Rounded.Refresh,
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
            queued = PodcastQueue.contains(model.extras.podcastQueue, fe.episode.audioUrl),
            actions = actions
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
    if (model.groups.isEmpty() && subs.size >= GROUPS_HINT_FROM) item(key = "pod_groups_hint") { GroupChips(model) }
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
/** Episodes of "Do posłuchania" and "Nowe odcinki" shown before asking for all of them. */
private const val QUEUE_PREVIEW = 3
private const val NEW_PREVIEW = 5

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

internal fun toggleSubscription(actions: PodcastActions, sub: PodcastSubscription, subscribed: Boolean) {
    if (subscribed) actions.unsubscribe(sub.feedUrl) else actions.subscribe(sub)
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
internal fun SectionHeader(title: String, actionLabel: String? = null, onAction: () -> Unit = {}, busy: Boolean = false, actionIcon: ImageVector? = null) {
    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth().padding(top = 6.dp)) {
        Text(title, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
        if (busy) CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp)
        if (actionLabel != null) {
            TextButton(onClick = onAction) {
                if (actionIcon != null) Icon(actionIcon, contentDescription = null, modifier = Modifier.padding(end = 4.dp).size(18.dp))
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
                        plural(newCount, "nowy", "nowe", "nowych"),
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

/** The bell of an announced episode: a notification when it starts. */
@Composable
internal fun PremiereBell(on: Boolean, onToggle: () -> Unit) {
    IconButton(onClick = onToggle) {
        Icon(
            if (on) Icons.Rounded.NotificationsActive else Icons.Rounded.NotificationAdd,
            contentDescription = if (on) "Nie przypominaj o premierze" else "Przypomnij, gdy się zacznie",
            tint = if (on) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
}

/** Announced with a known start: there is something to remind about. */
internal fun canRemind(ep: PodcastEpisode): Boolean = ep.scheduledMs > System.currentTimeMillis()

/** When it came out; nothing for an announced premiere, whose status already says when it starts. */
internal fun episodeDate(ep: PodcastEpisode, format: SimpleDateFormat): String =
    if (ep.pubDateMs <= 0L || ep.isUpcoming(System.currentTimeMillis())) "" else format.format(Date(ep.pubDateMs))

@Composable
private fun NewEpisodeRow(
    item: FeedEpisode,
    stored: Long?,
    queued: Boolean,
    actions: PodcastActions,
    reminded: Boolean = false
) {
    val ep = item.episode
    val dateFmt = remember { SimpleDateFormat("d MMM", Locale.forLanguageTag("pl-PL")) }
    val status = when {
        ep.isUpcoming(System.currentTimeMillis()) -> PodcastCodec.upcomingLabel(ep.scheduledMs, System.currentTimeMillis())
        stored != null && stored > 0 && ep.durationMs > 0 -> "zostało ${TimeFormatters.formatCompactRemaining(ep.durationMs - stored)}"
        ep.durationMs > 0 -> TimeFormatters.formatCompactRemaining(ep.durationMs)
        else -> ""
    }
    Surface(
        onClick = { actions.play(item.feed, item.index) },
        shape = AppShapes.medium,
        color = MaterialTheme.colorScheme.surfaceContainer,
        modifier = Modifier.fillMaxWidth()
    ) {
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
                    listOf(episodeDate(ep, dateFmt), status)
                        .filter { it.isNotBlank() }.joinToString(" · "),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            if (canRemind(ep)) PremiereBell(reminded) { actions.toggleReminder(item.subscription, ep) }
            else QueueToggle(queued) { actions.toggleQueue(item.subscription, ep) }
            EpisodeMenuButton(item.subscription, ep, stored, actions, canDismiss = !ep.isUpcoming(System.currentTimeMillis()))
        }
    }
}

@Composable
internal fun PodcastRow(sub: PodcastSubscription, subscribed: Boolean, onOpen: () -> Unit, onToggle: () -> Unit, rank: Int = 0) {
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

// ---------------------------------------------------------------- one podcast

/** From this many episodes on, a podcast's page has its own search field. */
internal const val FILTER_FROM = 15

// ---------------------------------------------------------------- shared rows

@Composable
internal fun QueueRow(
    item: QueuedEpisode,
    stored: Long?,
    first: Boolean,
    last: Boolean,
    drag: QueueDrag,
    /** Addresses in the saved order. */
    saved: List<String>,
    actions: PodcastActions,
    onPlay: () -> Unit,
    onPlace: (String, String?) -> Unit,
    onRemove: () -> Unit,
    modifier: Modifier = Modifier
) {
    var menu by remember { mutableStateOf(false) }
    val held = drag.held == item.audioUrl
    val haptics = LocalHapticFeedback.current
    val url = item.audioUrl
    val at = saved.indexOf(url)
    val up = { onPlace(url, saved.getOrNull(at - 1)) }
    val down = { onPlace(url, saved.getOrNull(at + 2)) }
    val ep = item.episode
    val status = when {
        ep.isUpcoming(System.currentTimeMillis()) -> PodcastCodec.upcomingLabel(ep.scheduledMs, System.currentTimeMillis())
        // on the user's own lists only
        stored == PodcastCodec.FINISHED -> "wysłuchany"
        stored != null && stored > 0 && ep.durationMs > 0 -> "zostało ${TimeFormatters.formatCompactRemaining(ep.durationMs - stored)}"
        ep.durationMs > 0 -> TimeFormatters.formatCompactRemaining(ep.durationMs)
        else -> ""
    }
    Surface(
        onClick = onPlay,
        shape = AppShapes.medium,
        color = if (held) MaterialTheme.colorScheme.surfaceContainerHighest else MaterialTheme.colorScheme.surfaceContainerHigh,
        shadowElevation = if (held) 8.dp else 0.dp,
        modifier = modifier.then(
            if (held) Modifier.zIndex(1f).graphicsLayer { translationY = drag.offsetOf(url) } else Modifier
        ).fillMaxWidth().semantics {
            // the same without dragging (TalkBack)
            customActions = buildList {
                if (!first) add(CustomAccessibilityAction("Wyżej") { up(); true })
                if (!last) add(CustomAccessibilityAction("Niżej") { down(); true })
            }
        }
    ) {
        Row(
            // inside the clickable card: a long press that drags is not a click
            modifier = Modifier
                .queueDrag(drag, url, saved, haptics, onPlace)
                .padding(start = 8.dp, end = 2.dp, top = 8.dp, bottom = 8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            CoverArtworkBox(
                artworkPathOrUrl = ep.coverFor(item.subscription),
                fallbackLabel = item.subscription.title,
                fallbackIcon = Icons.Rounded.Podcasts,
                cornerRadius = Corners.small,
                modifier = Modifier.size(60.dp)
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
            Box {
                IconButton(onClick = { menu = true }) { Icon(Icons.Rounded.MoreVert, contentDescription = "Opcje odcinka na liście") }
                DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
                    EpisodeMenuItems(item.subscription, ep, actions) { menu = false }
                    if (!first) {
                        DropdownMenuItem(text = { Text("Na początek") }, leadingIcon = { Icon(Icons.Rounded.VerticalAlignTop, contentDescription = null) }, onClick = { menu = false; onPlace(url, saved.firstOrNull()) })
                        DropdownMenuItem(text = { Text("Wyżej") }, leadingIcon = { Icon(Icons.Rounded.KeyboardArrowUp, contentDescription = null) }, onClick = { menu = false; up() })
                    }
                    if (!last) {
                        DropdownMenuItem(text = { Text("Niżej") }, leadingIcon = { Icon(Icons.Rounded.KeyboardArrowDown, contentDescription = null) }, onClick = { menu = false; down() })
                    }
                    DropdownMenuItem(text = { Text("Otwórz podcast") }, leadingIcon = { Icon(Icons.Rounded.Podcasts, contentDescription = null) }, onClick = { menu = false; actions.open(item.subscription) })
                    DropdownMenuItem(text = { Text("Usuń z listy") }, leadingIcon = { Icon(Icons.Rounded.Close, contentDescription = null) }, onClick = { menu = false; onRemove() })
                }
            }
            if (!first || !last) {
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier.size(width = HANDLE_WIDTH - 2.dp, height = 60.dp).testTag("queue_handle")
                ) {
                    Icon(Icons.Rounded.UnfoldMore, contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
        }
    }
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
    onPlayChapter: (Long) -> Unit,
    /** The "⋮" of the row, with what the row adds to it. */
    menu: @Composable (@Composable (close: () -> Unit) -> Unit) -> Unit,
    reminded: Boolean = false,
    onRemind: () -> Unit = {}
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
            if (canRemind(ep)) PremiereBell(reminded, onRemind) else QueueToggle(queued, onToggleQueue)
            IconButton(onClick = { onTogglePlayed(!finished) }, modifier = Modifier.size(ROW_BUTTON)) {
                Icon(
                    if (finished) Icons.Rounded.CheckCircle else Icons.Rounded.RadioButtonUnchecked,
                    contentDescription = if (finished) "Oznacz jako niewysłuchany" else "Oznacz jako wysłuchany",
                    tint = if (finished) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            menu { close ->
                if (ep.hasChapters) DropdownMenuItem(
                    text = { Text(if (chaptersOpen) "Zwiń rozdziały" else "Rozdziały") },
                    leadingIcon = { Icon(Icons.AutoMirrored.Rounded.FormatListBulleted, contentDescription = null) },
                    onClick = { close(); chaptersOpen = !chaptersOpen; if (chaptersOpen) onLoadChapters() }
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
