package pl.radiodrive.app.ui.screens

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.PlaylistAdd
import androidx.compose.material.icons.automirrored.rounded.PlaylistAddCheck
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Podcasts
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Button
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import pl.radiodrive.app.data.EpisodeFound
import pl.radiodrive.app.data.EpisodeSearch
import pl.radiodrive.app.data.PodcastCodec
import pl.radiodrive.app.data.PodcastEpisode
import pl.radiodrive.app.data.PodcastFeed
import pl.radiodrive.app.data.PodcastLibrary
import pl.radiodrive.app.data.PodcastQueue
import pl.radiodrive.app.data.PodcastStore
import pl.radiodrive.app.data.PodcastSubscription
import pl.radiodrive.app.data.Premieres
import pl.radiodrive.app.data.coverFor
import pl.radiodrive.app.ui.components.CoverArtworkBox
import pl.radiodrive.app.ui.theme.AppShapes
import pl.radiodrive.app.ui.theme.Corners
import pl.radiodrive.app.util.TimeFormatters
import pl.radiodrive.app.util.plural

internal fun LazyListScope.podcastDetailItems(model: PodcastTabModel, feed: PodcastFeed) {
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

internal fun LazyListScope.episodesFoundItems(model: PodcastTabModel, found: List<EpisodeFound>) {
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
    val dateFmt = remember { SimpleDateFormat("d MMM yyyy", Locale.forLanguageTag("pl-PL")) }
    val downloaded by produceState(false, ep.audioUrl) {
        value = withContext(Dispatchers.IO) { PodcastStore.downloadedFile(context, ep.audioUrl) != null }
    }
    val actions = model.actions
    EpisodeRow(
        ep = ep,
        cover = ep.coverFor(sub),
        podcastTitle = sub.title,
        stored = model.progress[ep.audioUrl],
        dateText = episodeDate(ep, dateFmt),
        downloaded = downloaded,
        queued = queued,
        chapters = model.browse.chapters[ep.audioUrl],
        chaptersLoading = ep.audioUrl in model.browse.loadingChapters,
        onPlay = { actions.play(feed, idx) },
        onTogglePlayed = { played -> actions.markPlayed(ep.audioUrl, played) },
        onToggleQueue = { actions.toggleQueue(sub, ep) },
        onLoadChapters = { actions.loadChapters(ep) },
        onPlayChapter = { startMs -> actions.playAt(feed, idx, startMs) },
        reminded = Premieres.contains(model.extras.premieres, ep.audioUrl),
        onRemind = { actions.toggleReminder(sub, ep) }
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
