package pl.radiodrive.app.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.RadioButtonUnchecked
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import pl.radiodrive.app.data.PodcastCodec
import pl.radiodrive.app.data.PodcastEpisode
import pl.radiodrive.app.data.PodcastFeed
import pl.radiodrive.app.data.PodcastSubscription
import pl.radiodrive.app.util.TimeFormatters
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

data class PodcastBrowseState(
    val loadingFeed: Boolean = false,
    val feed: PodcastFeed? = null,
    val searching: Boolean = false,
    val searchResults: List<PodcastSubscription> = emptyList(),
    val message: String? = null
)

class PodcastActions(
    val search: (String) -> Unit,
    val addByUrl: (String) -> Unit,
    val open: (PodcastSubscription) -> Unit,
    val closeFeed: () -> Unit,
    val subscribe: (PodcastSubscription) -> Unit,
    val unsubscribe: (String) -> Unit,
    val play: (PodcastFeed, Int) -> Unit,
    val markPlayed: (String, Boolean) -> Unit
)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PodcastsSheet(
    subscriptions: List<PodcastSubscription>,
    progress: Map<String, Long>,
    browse: PodcastBrowseState,
    actions: PodcastActions,
    onDismiss: () -> Unit
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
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
                FeedView(feed, subscriptions.any { it.feedUrl == feed.subscription.feedUrl }, progress, actions)
            } else if (browse.loadingFeed) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    CircularProgressIndicator(modifier = Modifier.size(22.dp))
                    Text("Pobieram listę odcinków…")
                }
            } else {
                DirectoryView(subscriptions, browse, actions)
            }
        }
    }
}

@Composable
private fun DirectoryView(subscriptions: List<PodcastSubscription>, browse: PodcastBrowseState, actions: PodcastActions) {
    var query by rememberSaveable { mutableStateOf("") }
    val isUrl = PodcastCodec.isHttpUrl(query.trim())
    Text("Podcasty", style = MaterialTheme.typography.titleLarge)
    OutlinedTextField(
        value = query,
        onValueChange = { query = it.take(300) },
        placeholder = { Text("Szukaj podcastu lub wklej adres RSS") },
        singleLine = true,
        modifier = Modifier.fillMaxWidth()
    )
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        if (isUrl) {
            Button(onClick = { actions.addByUrl(query.trim()) }) { Text("Dodaj z adresu RSS") }
        } else {
            Button(onClick = { actions.search(query) }, enabled = query.trim().length >= 2) { Text("Szukaj") }
        }
        if (browse.searching) CircularProgressIndicator(modifier = Modifier.size(22.dp).align(Alignment.CenterVertically))
    }
    browse.message?.let { Text(it, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.error) }

    LazyColumn(
        modifier = Modifier.fillMaxWidth().height(460.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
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
    }
}

@Composable
private fun SectionLabel(text: String) {
    Text(text, style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(top = 4.dp))
}

@Composable
private fun PodcastRow(sub: PodcastSubscription, subscribed: Boolean, onOpen: () -> Unit, onToggle: () -> Unit) {
    Surface(onClick = onOpen, shape = RoundedCornerShape(16.dp), color = MaterialTheme.colorScheme.surfaceContainer, modifier = Modifier.fillMaxWidth()) {
        Row(modifier = Modifier.padding(start = 14.dp, end = 4.dp, top = 10.dp, bottom = 10.dp), verticalAlignment = Alignment.CenterVertically) {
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
private fun FeedView(feed: PodcastFeed, subscribed: Boolean, progress: Map<String, Long>, actions: PodcastActions) {
    val dateFmt = remember { SimpleDateFormat("d.MM.yyyy", Locale.forLanguageTag("pl-PL")) }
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
    if (feed.episodes.isEmpty()) {
        Text("Brak odcinków audio w tym kanale.", style = MaterialTheme.typography.bodyMedium)
        return
    }
    LazyColumn(modifier = Modifier.fillMaxWidth().height(480.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        itemsIndexed(feed.episodes, key = { idx, ep -> "ep_${idx}_${ep.guid}" }) { idx, ep ->
            EpisodeRow(
                ep = ep,
                stored = progress[ep.audioUrl],
                dateText = if (ep.pubDateMs > 0) dateFmt.format(Date(ep.pubDateMs)) else "",
                onPlay = { actions.play(feed, idx) },
                onTogglePlayed = { played -> actions.markPlayed(ep.audioUrl, played) }
            )
        }
    }
}

@Composable
private fun EpisodeRow(ep: PodcastEpisode, stored: Long?, dateText: String, onPlay: () -> Unit, onTogglePlayed: (Boolean) -> Unit) {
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
                    listOf(dateText, status).filter { it.isNotBlank() }.joinToString(" · "),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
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
}
