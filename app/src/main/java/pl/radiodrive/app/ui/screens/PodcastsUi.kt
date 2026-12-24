package pl.radiodrive.app.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.FormatListBulleted
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.CreateNewFolder
import androidx.compose.material.icons.rounded.Explore
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.KeyboardArrowUp
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.NotificationAdd
import androidx.compose.material.icons.rounded.NotificationsActive
import androidx.compose.material.icons.rounded.Podcasts
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.UnfoldMore
import androidx.compose.material.icons.rounded.VerticalAlignTop
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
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
import pl.radiodrive.app.data.AutoLists
import pl.radiodrive.app.data.EpisodeFound
import pl.radiodrive.app.data.EpisodeList
import pl.radiodrive.app.data.ExtrasSettings
import pl.radiodrive.app.data.FeedEpisode
import pl.radiodrive.app.data.InboxLayout
import pl.radiodrive.app.data.ListenNext
import pl.radiodrive.app.data.PodcastChapter
import pl.radiodrive.app.data.PodcastCodec
import pl.radiodrive.app.data.PodcastEpisode
import pl.radiodrive.app.data.PodcastFeed
import pl.radiodrive.app.data.PodcastGroups
import pl.radiodrive.app.data.PodcastInbox
import pl.radiodrive.app.data.PodcastLibraryState
import pl.radiodrive.app.data.PodcastPage
import pl.radiodrive.app.data.PodcastPrefs
import pl.radiodrive.app.data.PodcastQueue
import pl.radiodrive.app.data.PodcastRecommendations
import pl.radiodrive.app.data.PodcastRemoval
import pl.radiodrive.app.data.PodcastSubscription
import pl.radiodrive.app.data.Premieres
import pl.radiodrive.app.data.QueuedEpisode
import pl.radiodrive.app.data.RecentPlay
import pl.radiodrive.app.data.StartedEpisodes
import pl.radiodrive.app.data.YouTubeCatalog
import pl.radiodrive.app.data.YouTubeChannelRow
import pl.radiodrive.app.data.YouTubeLinkMeta
import pl.radiodrive.app.data.YouTubeSearchResults
import pl.radiodrive.app.data.coverFor
import pl.radiodrive.app.ui.components.CoverArtworkBox
import pl.radiodrive.app.ui.theme.AppShapes
import pl.radiodrive.app.ui.theme.Corners
import pl.radiodrive.app.util.TimeFormatters
import pl.radiodrive.app.util.plural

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
    /** The part of the tab being shown; null: the one used last ([ExtrasSettings.podcastPage]). */
    val page: PodcastPage? = null,
    /** Episodes newer than this came after the previous visit of that page. */
    val inboxDividerMs: Long = 0L,
    /** "W trakcie" instead of "Nowe". */
    val inboxInProgress: Boolean = false,
    /** Only this podcast's episodes (feed url), or all. */
    val inboxFilter: String? = null,
    /** The page of one day of "Nowe" is open (days since 1970), with only these podcasts, or all. */
    val inboxDay: Long? = null,
    val inboxDayPicked: Set<String> = emptySet(),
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
    val listOpen: Long? = null,
    /** Episodes held down and ticked, to do something with all of them. */
    val selected: List<QueuedEpisode> = emptyList()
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
    /** Out of "W trakcie": its place is forgotten. */
    val forgetStarted: (String) -> Unit = {},
    val forgetStartedMany: (List<String>) -> Unit = {},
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
    val openPage: (PodcastPage) -> Unit = {},
    // the "Nowe" page
    val setInboxView: (inProgress: Boolean) -> Unit = {},
    val setInboxLayout: (InboxLayout) -> Unit = {},
    val setInboxFilter: (String?) -> Unit = {},
    val day: InboxDayActions = InboxDayActions(),
    val markPlayedMany: (List<String>) -> Unit = {},
    val dismissMany: (List<String>) -> Unit = {},
    val queueMany: (List<FeedEpisode>) -> Unit = {},
    val download: (String) -> Unit = {},
    val setAutoHideDays: (Int) -> Unit = {},
    val setDigest: (Boolean) -> Unit = {},
    val setSponsorBlock: (Boolean, List<String>) -> Unit = { _, _ -> },
    /** Settings → "Podcasty i YouTube" (notifications, downloads, SponsorBlock, inbox). */
    val openSettings: () -> Unit = {},
    /** Straight to the look of "Nowe". */
    val openInboxSettings: () -> Unit = {},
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
    val lists: EpisodeListActions = EpisodeListActions(),
    /** Ticks an episode, or unticks it. */
    val select: (PodcastSubscription, PodcastEpisode) -> Unit = { _, _ -> },
    val selection: EpisodeSelectionActions = EpisodeSelectionActions()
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
    val recentPlays: List<RecentPlay> = emptyList(),
    /** When the started episodes were last listened to, as far as it is known. */
    val heardAt: Map<String, Long> = emptyMap()
) {
    val nowMs: Long = System.currentTimeMillis()
    val groups: List<String> by lazy { PodcastGroups.names(subscriptions, extras) }
    /** The chosen group, as long as it still has podcasts. */
    val group: String? get() = browse.group?.takeIf { it in groups }
    /** The part of the tab being shown. */
    val page: PodcastPage get() = browse.page ?: extras.podcastPage
    val selectedUrls: Set<String> by lazy { browse.selected.map { it.audioUrl }.toSet() }
    fun inGroup(feedUrl: String): Boolean = group.let { it == null || PodcastGroups.groupOf(feedUrl, extras) == it }
    /** New episodes of the podcasts one listens to most. */
    val forYou: List<FeedEpisode> by lazy {
        if (!extras.podcastForYou) emptyList()
        else PodcastRecommendations.pick(
            inbox,
            PodcastRecommendations.affinity(subscriptions, library.feeds, progress, listenedMs, nowMs),
            nowMs
        )
    }
    /** The "Nowe" inbox: everything not yet played, started, skipped or queued. */
    val inbox: List<FeedEpisode> by lazy { PodcastInbox.episodes(subscriptions, library.feeds, extras, progress, nowMs) }
    val inProgress: List<FeedEpisode> by lazy { PodcastInbox.inProgress(subscriptions, library.feeds, progress, heardAt) }
    /** Of [inProgress], those nobody has touched for long. */
    val startedLongAgo: List<FeedEpisode> by lazy { StartedEpisodes.longAgo(inProgress, heardAt, nowMs) }
    /** Announced premieres and live streams of followed YouTube channels. */
    val upcoming: List<FeedEpisode> by lazy { PodcastInbox.upcoming(subscriptions, library.feeds, nowMs) }
    val newTotal: Int get() = inbox.size
    /** "Słuchaj dalej": unfinished, favourites' new, "Do posłuchania", other new ones. */
    val listenNext: List<QueuedEpisode> by lazy { ListenNext.build(subscriptions, library.feeds, extras, progress, recentPlays, nowMs) }
    fun newCountOf(feedUrl: String): Int = inbox.count { it.subscription.feedUrl == feedUrl }
    /** The user's own lists; those with a rule hold what fits it now. */
    val lists: List<EpisodeList> by lazy { AutoLists.fill(extras.podcastLists, subscriptions, library.feeds, extras, progress, nowMs) }
    /** The user's own list whose page is open, as long as it exists. */
    val openList: EpisodeList? get() = lists.firstOrNull { it.id == browse.listOpen }
    /** The tab shows a sub-page (podcast, directory, a list, a day) that system Back should close. */
    val hasSubPage: Boolean get() = browse.feed != null || browse.loadingFeed || browse.directoryIndex >= 0 || openList != null || browse.inboxDay != null
    /** The day whose page is on the screen; a podcast opened from it covers it. */
    val openDay: Long? get() = browse.inboxDay?.takeIf { browse.feed == null && !browse.loadingFeed && browse.directoryIndex < 0 && openList == null }
}

/** The Podcasts tab, as items of the main screen's list (one scroll for the whole tab). */
internal fun LazyListScope.podcastsTabItems(model: PodcastTabModel, gridColumns: Int, wholeQueueState: MutableState<Boolean>, queueDrag: QueueDrag) {
    val browse = model.browse
    val feed = browse.feed
    val list = model.openList
    val day = model.openDay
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
        day != null -> inboxDayItems(model, day)
        else -> pageItems(model, gridColumns.coerceIn(2, 4), wholeQueueState, queueDrag)
    }
}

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
internal fun EmptyPodcastsCard(onBrowse: () -> Unit, onImport: () -> Unit) {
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
internal fun PodcastCoverTile(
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
internal fun NewEpisodeRow(
    item: FeedEpisode,
    model: PodcastTabModel,
    modifier: Modifier = Modifier,
    onPlay: () -> Unit = { model.actions.play(item.feed, item.index) },
    /** It is among the new ones and can leave them. */
    canDismiss: Boolean = true,
    /** What moving it to the left does (to the right it is always "Wysłuchany"); without it the row stays. */
    swipeLeft: SwipeAction? = null,
    /** The last line of its menu. */
    lastLine: @Composable (close: () -> Unit) -> Unit = {}
) {
    val ep = item.episode
    val actions = model.actions
    val stored = model.progress[ep.audioUrl]
    val dateFmt = remember { SimpleDateFormat("d MMM", Locale.forLanguageTag("pl-PL")) }
    val status = when {
        ep.isUpcoming(System.currentTimeMillis()) -> PodcastCodec.upcomingLabel(ep.scheduledMs, System.currentTimeMillis())
        stored != null && stored > 0 && ep.durationMs > 0 -> "zostało ${TimeFormatters.formatCompactRemaining(ep.durationMs - stored)}"
        ep.durationMs > 0 -> TimeFormatters.formatCompactRemaining(ep.durationMs)
        else -> ""
    }
    val row: @Composable (Modifier) -> Unit = { m ->
        EpisodeCard(model, item.subscription, ep, onPlay = onPlay, modifier = m) {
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
                if (canRemind(ep)) PremiereBell(Premieres.contains(model.extras.premieres, ep.audioUrl)) { actions.toggleReminder(item.subscription, ep) }
                else QueueToggle(PodcastQueue.contains(model.extras.podcastQueue, ep.audioUrl)) { actions.toggleQueue(item.subscription, ep) }
                EpisodeMenuButton(
                    item.subscription, ep, stored, actions,
                    canDismiss = canDismiss && !ep.isUpcoming(System.currentTimeMillis()), lastLine = lastLine
                )
            }
        }
    }
    if (swipeLeft == null) row(modifier)
    else {
        val right = swipePlayed(actions, ep.audioUrl)
        // while ticking, a slip of the finger must not take an episode away
        SwipeRow(enabled = model.browse.selected.isEmpty(), right = right, left = swipeLeft, modifier = modifier) { row(Modifier.swipeSemantics(right, swipeLeft)) }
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

/** From this many episodes on, a podcast's page has its own search field. */
internal const val FILTER_FROM = 15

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
    val right = swipePlayed(actions, url)
    val left = swipeRemove("Usuń z listy", onRemove)
    SwipeRow(
        enabled = drag.held == null, right = right, left = left,
        modifier = modifier.then(if (held) Modifier.zIndex(1f).graphicsLayer { translationY = drag.offsetOf(url) } else Modifier)
    ) {
        Surface(
            onClick = onPlay,
            shape = AppShapes.medium,
            color = if (held) MaterialTheme.colorScheme.surfaceContainerHighest else MaterialTheme.colorScheme.surfaceContainerHigh,
            shadowElevation = if (held) 8.dp else 0.dp,
            modifier = Modifier.fillMaxWidth().semantics {
                // the same without dragging (TalkBack)
                customActions = buildList {
                    if (!first) add(CustomAccessibilityAction("Wyżej") { up(); true })
                    if (!last) add(CustomAccessibilityAction("Niżej") { down(); true })
                    addAll(swipeAccessibility(right, left))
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
                        val close = { menu = false }
                        EpisodeMenuItems(item.subscription, ep, actions, close)
                        if (!first) {
                            MenuLine("Na początek", Icons.Rounded.VerticalAlignTop) { close(); onPlace(url, saved.firstOrNull()) }
                            MenuLine("Wyżej", Icons.Rounded.KeyboardArrowUp) { close(); up() }
                        }
                        if (!last) MenuLine("Niżej", Icons.Rounded.KeyboardArrowDown) { close(); down() }
                        MenuLine("Otwórz podcast", Icons.Rounded.Podcasts) { close(); actions.open(item.subscription) }
                        MenuLine("Usuń z listy", Icons.Rounded.Close, removes = true) { close(); onRemove() }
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
    /** The card of the row: a tap plays, holding ticks. */
    card: @Composable (@Composable () -> Unit) -> Unit,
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
    card {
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
            menu { close ->
                if (ep.hasChapters) MenuLine(if (chaptersOpen) "Zwiń rozdziały" else "Rozdziały", Icons.AutoMirrored.Rounded.FormatListBulleted) {
                    close()
                    chaptersOpen = !chaptersOpen
                    if (chaptersOpen) onLoadChapters()
                }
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
