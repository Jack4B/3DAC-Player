package pl.radiodrive.app.ui.screens

import android.content.Intent
import androidx.core.net.toUri
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.FormatListBulleted
import androidx.compose.material.icons.automirrored.rounded.PlaylistAdd
import androidx.compose.material.icons.automirrored.rounded.PlaylistAddCheck
import androidx.compose.material.icons.automirrored.rounded.OpenInNew
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Explore
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.KeyboardArrowUp
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.RadioButtonUnchecked
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Switch
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import pl.radiodrive.app.data.ExtrasSettings
import pl.radiodrive.app.data.PodcastChapter
import pl.radiodrive.app.data.PodcastCodec
import pl.radiodrive.app.data.PodcastDirectory
import pl.radiodrive.app.data.PodcastQueue
import pl.radiodrive.app.data.QueuedEpisode
import pl.radiodrive.app.data.PodcastPrefs
import pl.radiodrive.app.data.PodcastStore
import pl.radiodrive.app.data.PodcastEpisode
import pl.radiodrive.app.data.PodcastFeed
import pl.radiodrive.app.data.PodcastSubscription
import pl.radiodrive.app.data.YouTubeLinkMeta
import pl.radiodrive.app.data.YouTubeLinkResolver
import pl.radiodrive.app.util.TimeFormatters
import pl.radiodrive.app.util.quietly
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import pl.radiodrive.app.ui.components.rememberExpandedSheetState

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
    val youtubeMatchedEpisodeIndex: Int? = null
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
    val loadChapters: (PodcastEpisode) -> Unit = {},
    val playAt: (PodcastFeed, Int, Long) -> Unit = { _, _, _ -> },
    val browseCategory: (Int) -> Unit = {},
    val closeDirectory: () -> Unit = {},
    val toggleQueue: (PodcastSubscription, PodcastEpisode) -> Unit = { _, _ -> },
    val moveQueue: (String, Int) -> Unit = { _, _ -> },
    val removeFromQueue: (String) -> Unit = {},
    val playQueue: (Int) -> Unit = {}
)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PodcastsSheet(
    subscriptions: List<PodcastSubscription>,
    progress: Map<String, Long>,
    browse: PodcastBrowseState,
    actions: PodcastActions,
    onDismiss: () -> Unit,
    extras: ExtrasSettings = ExtrasSettings()
) {
    val sheetState = rememberExpandedSheetState()
    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = sheetState) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .padding(horizontal = 18.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            val feed = browse.feed
            if (feed != null) {
                FeedView(
                    feed = feed,
                    subscribed = subscriptions.any { it.feedUrl == feed.subscription.feedUrl },
                    progress = progress,
                    actions = actions,
                    prefs = extras.prefsFor(feed.subscription.feedUrl),
                    browse = browse,
                    queuedUrls = extras.podcastQueue.map { it.audioUrl }.toSet()
                )
            } else if (browse.loadingFeed) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    CircularProgressIndicator(modifier = Modifier.size(22.dp))
                    Text("Pobieram listę odcinków…")
                }
            } else if (browse.directoryIndex >= 0) {
                CategoryView(subscriptions, browse, actions)
            } else {
                DirectoryView(subscriptions, progress, browse, actions, extras)
            }
        }
    }
}

@Composable
private fun DirectoryView(
    subscriptions: List<PodcastSubscription>,
    progress: Map<String, Long>,
    browse: PodcastBrowseState,
    actions: PodcastActions,
    extras: ExtrasSettings
) {
    val queue = PodcastQueue.withoutFinished(extras.podcastQueue, progress)
    var query by rememberSaveable { mutableStateOf("") }
    val extractedUrl = YouTubeLinkResolver.extractFirstUrl(query)
    val isYouTube = extractedUrl != null && YouTubeLinkResolver.isYouTubeUrl(extractedUrl)
    val isUrl = extractedUrl != null
    val context = LocalContext.current
    Text("Podcasty", style = MaterialTheme.typography.titleLarge)
    OutlinedTextField(
        value = query,
        onValueChange = { query = it.take(300) },
        placeholder = { Text("Szukaj podcastu, wklej RSS lub link YouTube") },
        singleLine = true,
        modifier = Modifier.fillMaxWidth()
    )
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        if (isYouTube) {
            Button(onClick = { actions.addByUrl(query.trim()) }) { Text("Znajdź z YouTube") }
        } else if (isUrl) {
            Button(onClick = { actions.addByUrl(query.trim()) }) { Text("Dodaj z adresu RSS") }
        } else {
            Button(onClick = { actions.search(query) }, enabled = query.trim().length >= 2) { Text("Szukaj") }
        }
        OutlinedButton(onClick = { actions.browseCategory(0) }) {
            Icon(Icons.Rounded.Explore, contentDescription = null, modifier = Modifier.size(18.dp))
            Text("Przeglądaj", modifier = Modifier.padding(start = 6.dp))
        }
        if (browse.searching) CircularProgressIndicator(modifier = Modifier.size(22.dp).align(Alignment.CenterVertically))
    }
    browse.message?.let { Text(it, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.error) }

    LazyColumn(
        modifier = Modifier.fillMaxWidth().height(460.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        browse.youtubeMeta?.let { yt ->
            item(key = "yt_resolved_card") {
                Surface(
                    shape = RoundedCornerShape(16.dp),
                    color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.55f),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier.padding(14.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Text(
                            text = "Rozpoznano link YouTube",
                            style = MaterialTheme.typography.labelLarge,
                            color = MaterialTheme.colorScheme.primary
                        )
                        Text(
                            text = yt.title,
                            style = MaterialTheme.typography.titleMedium,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis
                        )
                        if (yt.authorName.isNotBlank()) {
                            Text(
                                text = "Kanał: ${yt.authorName}",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        Text(
                            text = if (browse.searchResults.isNotEmpty()) {
                                "Poniżej znajdziesz pasujące oficjalne podcasty audio RSS (bez reklam YouTube)."
                            } else {
                                "Ten kanał nie publikuje oficjalnego podcastu audio RSS w katalogu. Możesz otworzyć film w YouTube lub wkleić własny adres RSS (np. z Podsync)."
                            },
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        OutlinedButton(
                            onClick = {
                                quietly {
                                    context.startActivity(Intent(Intent.ACTION_VIEW, yt.canonicalUrl.toUri()))
                                }
                            }
                        ) {
                            Icon(Icons.AutoMirrored.Rounded.OpenInNew, contentDescription = null, modifier = Modifier.size(16.dp))
                            Text("Otwórz w YouTube", modifier = Modifier.padding(start = 6.dp))
                        }
                    }
                }
            }
        }
        if (browse.searchResults.isNotEmpty()) {
            item(key = "pod_results_h") { SectionLabel("Wyniki wyszukiwania") }
            items(browse.searchResults, key = { "res_" + it.feedUrl }) { sub ->
                PodcastRow(
                    sub = sub,
                    subscribed = subscriptions.any { it.feedUrl == sub.feedUrl },
                    onOpen = { actions.open(sub) },
                    onToggle = { if (subscriptions.any { it.feedUrl == sub.feedUrl }) actions.unsubscribe(sub.feedUrl) else actions.subscribe(sub) }
                )
            }
        }
        if (queue.isNotEmpty()) {
            item(key = "pod_queue_h") { SectionLabel("Do posłuchania (${queue.size})") }
            itemsIndexed(queue, key = { _, q -> "q_" + q.audioUrl }) { idx, q ->
                QueueRow(
                    item = q,
                    stored = progress[q.audioUrl],
                    first = idx == 0,
                    last = idx == queue.lastIndex,
                    onPlay = { actions.playQueue(idx) },
                    onMove = { delta -> actions.moveQueue(q.audioUrl, delta) },
                    onRemove = { actions.removeFromQueue(q.audioUrl) }
                )
            }
        }
        item(key = "pod_subs_h") { SectionLabel("Twoje podcasty (${subscriptions.size})") }
        if (subscriptions.isEmpty()) {
            item(key = "pod_empty") {
                Text(
                    "Wyszukaj podcast po nazwie (katalog Apple Podcasts) albo wklej adres kanału RSS.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
        items(subscriptions, key = { "sub_" + it.feedUrl }) { sub ->
            PodcastRow(sub = sub, subscribed = true, onOpen = { actions.open(sub) }, onToggle = { actions.unsubscribe(sub.feedUrl) })
        }
        if (subscriptions.isNotEmpty()) {
            item(key = "pod_auto") { AutomationCard(extras, actions) }
        }
    }
}

@Composable
private fun CategoryView(subscriptions: List<PodcastSubscription>, browse: PodcastBrowseState, actions: PodcastActions) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        IconButton(onClick = actions.closeDirectory) { Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "Wróć") }
        Text("Katalog podcastów", style = MaterialTheme.typography.titleLarge, modifier = Modifier.weight(1f))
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
    LazyColumn(modifier = Modifier.fillMaxWidth().height(460.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        itemsIndexed(browse.directory, key = { i, sub -> "dir_${i}_" + sub.feedUrl }) { i, sub ->
            val subscribed = subscriptions.any { it.feedUrl == sub.feedUrl }
            PodcastRow(
                sub = sub,
                subscribed = subscribed,
                rank = i + 1,
                onOpen = { actions.open(sub) },
                onToggle = { if (subscribed) actions.unsubscribe(sub.feedUrl) else actions.subscribe(sub) }
            )
        }
    }
}

@Composable
private fun QueueRow(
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
        stored != null && stored > 0 && ep.durationMs > 0 -> "zostało ${TimeFormatters.formatCompactRemaining(ep.durationMs - stored)}"
        ep.durationMs > 0 -> TimeFormatters.formatCompactRemaining(ep.durationMs)
        else -> ""
    }
    Surface(onClick = onPlay, shape = RoundedCornerShape(16.dp), color = MaterialTheme.colorScheme.surfaceContainerHigh, modifier = Modifier.fillMaxWidth()) {
        Row(modifier = Modifier.padding(start = 14.dp, end = 2.dp, top = 8.dp, bottom = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            Column(modifier = Modifier.weight(1f)) {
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

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun AutomationCard(extras: ExtrasSettings, actions: PodcastActions) {
    Surface(shape = RoundedCornerShape(16.dp), color = MaterialTheme.colorScheme.surfaceContainer, modifier = Modifier.fillMaxWidth().padding(top = 8.dp)) {
        Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text("Automatycznie", style = MaterialTheme.typography.titleMedium)
            SwitchRow(
                title = "Powiadamiaj o nowych odcinkach",
                subtitle = "Sprawdzane co kilka godzin w tle.",
                checked = extras.podcastNotify,
                onChange = actions.setNotify
            )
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
            }
        }
    }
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
private fun PodcastPrefsRow(feedUrl: String, prefs: PodcastPrefs, actions: PodcastActions) {
    var open by rememberSaveable(feedUrl) { mutableStateOf(false) }
    val summary = buildString {
        append("Prędkość ${formatSpeed(prefs.speed)}")
        if (prefs.skipIntroSec > 0) append(" · pomija ${prefs.skipIntroSec} s intro")
    }
    Surface(onClick = { open = !open }, shape = RoundedCornerShape(16.dp), color = MaterialTheme.colorScheme.surfaceContainer, modifier = Modifier.fillMaxWidth()) {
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
            }
        }
    }
}

internal fun formatSpeed(speed: Float): String {
    val tenths = speed * 10f
    val pattern = if (kotlin.math.abs(tenths - kotlin.math.round(tenths)) < 0.001f) "%.1f" else "%.2f"
    return pattern.format(Locale.forLanguageTag("pl-PL"), speed) + "×"
}

@Composable
private fun SectionLabel(text: String) {
    Text(text, style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(top = 4.dp))
}

@Composable
private fun PodcastRow(sub: PodcastSubscription, subscribed: Boolean, onOpen: () -> Unit, onToggle: () -> Unit, rank: Int = 0) {
    Surface(onClick = onOpen, shape = RoundedCornerShape(16.dp), color = MaterialTheme.colorScheme.surfaceContainer, modifier = Modifier.fillMaxWidth()) {
        Row(modifier = Modifier.padding(start = 14.dp, end = 4.dp, top = 10.dp, bottom = 10.dp), verticalAlignment = Alignment.CenterVertically) {
            if (rank > 0) {
                Text(
                    "$rank",
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.padding(end = 12.dp)
                )
            }
            Column(modifier = Modifier.weight(1f)) {
                Text(sub.title, style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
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

@Composable
private fun FeedView(
    feed: PodcastFeed,
    subscribed: Boolean,
    progress: Map<String, Long>,
    actions: PodcastActions,
    prefs: PodcastPrefs,
    browse: PodcastBrowseState,
    queuedUrls: Set<String>
) {
    val dateFmt = remember { SimpleDateFormat("d.MM.yyyy", Locale.forLanguageTag("pl-PL")) }
    val context = LocalContext.current
    val downloaded by produceState(emptySet<String>(), feed) {
        value = withContext(Dispatchers.IO) {
            feed.episodes.take(80).filter { PodcastStore.downloadedFile(context, it.audioUrl) != null }.map { it.audioUrl }.toSet()
        }
    }
    Row(verticalAlignment = Alignment.CenterVertically) {
        IconButton(onClick = actions.closeFeed) { Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "Wróć") }
        Column(modifier = Modifier.weight(1f)) {
            Text(feed.subscription.title, style = MaterialTheme.typography.titleLarge, maxLines = 2, overflow = TextOverflow.Ellipsis)
            if (feed.subscription.author.isNotBlank()) {
                Text(feed.subscription.author, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1)
            }
        }
    }
    OutlinedButton(onClick = { if (subscribed) actions.unsubscribe(feed.subscription.feedUrl) else actions.subscribe(feed.subscription) }) {
        Text(if (subscribed) "Subskrybujesz · usuń" else "Subskrybuj")
    }
    if (subscribed) PodcastPrefsRow(feed.subscription.feedUrl, prefs, actions)
    if (feed.episodes.isEmpty()) {
        Text("Brak odcinków audio w tym kanale.", style = MaterialTheme.typography.bodyMedium)
        return
    }
    val matchedIdx = browse.youtubeMatchedEpisodeIndex?.takeIf { it in feed.episodes.indices }
    if (matchedIdx != null) {
        val matchedEp = feed.episodes[matchedIdx]
        Surface(
            onClick = { actions.play(feed, matchedIdx) },
            shape = RoundedCornerShape(16.dp),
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
                    Text(
                        "Dopasowany odcinek z linku YouTube",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onPrimaryContainer
                    )
                    Text(
                        matchedEp.title,
                        style = MaterialTheme.typography.titleSmall,
                        color = MaterialTheme.colorScheme.onPrimaryContainer,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
        }
    }
    LazyColumn(modifier = Modifier.fillMaxWidth().height(480.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        itemsIndexed(feed.episodes, key = { idx, ep -> "ep_${idx}_${ep.guid}" }) { idx, ep ->
            EpisodeRow(
                ep = ep,
                stored = progress[ep.audioUrl],
                dateText = if (ep.pubDateMs > 0) dateFmt.format(Date(ep.pubDateMs)) else "",
                downloaded = ep.audioUrl in downloaded,
                queued = ep.audioUrl in queuedUrls,
                chapters = browse.chapters[ep.audioUrl],
                chaptersLoading = ep.audioUrl in browse.loadingChapters,
                onPlay = { actions.play(feed, idx) },
                onTogglePlayed = { played -> actions.markPlayed(ep.audioUrl, played) },
                onToggleQueue = { actions.toggleQueue(feed.subscription, ep) },
                onLoadChapters = { actions.loadChapters(ep) },
                onPlayChapter = { startMs -> actions.playAt(feed, idx, startMs) }
            )
        }
    }
}

@Composable
private fun EpisodeRow(
    ep: PodcastEpisode,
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
        finished -> "Wysłuchany"
        stored != null && stored > 0 && ep.durationMs > 0 -> "Zostało ${TimeFormatters.formatCompactRemaining(ep.durationMs - stored)}"
        stored != null && stored > 0 -> "Wznów od ${TimeFormatters.formatTimestamp(stored)}"
        ep.durationMs > 0 -> TimeFormatters.formatCompactRemaining(ep.durationMs)
        else -> ""
    }
    Surface(onClick = onPlay, shape = RoundedCornerShape(16.dp), color = MaterialTheme.colorScheme.surfaceContainer, modifier = Modifier.fillMaxWidth()) {
        Row(modifier = Modifier.padding(start = 14.dp, end = 4.dp, top = 10.dp, bottom = 10.dp), verticalAlignment = Alignment.CenterVertically) {
            Column(modifier = Modifier.weight(1f)) {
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
                    Surface(onClick = { onPlayChapter(ch.startMs) }, shape = RoundedCornerShape(10.dp), color = MaterialTheme.colorScheme.surfaceContainerLow, modifier = Modifier.fillMaxWidth()) {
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
