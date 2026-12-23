package pl.radiodrive.app.ui.screens

import android.content.Intent
import androidx.compose.animation.animateContentSize
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.OpenInNew
import androidx.compose.material.icons.automirrored.rounded.PlaylistAdd
import androidx.compose.material.icons.automirrored.rounded.PlaylistAddCheck
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Explore
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Podcasts
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.SmartDisplay
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SuggestionChip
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
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.net.toUri
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import pl.radiodrive.app.data.CatalogChannel
import pl.radiodrive.app.data.PodcastDirectory
import pl.radiodrive.app.data.PodcastRecommendations
import pl.radiodrive.app.data.PodcastSearchHistory
import pl.radiodrive.app.data.PodcastSearchMode
import pl.radiodrive.app.data.YouTubeChannelRow
import pl.radiodrive.app.data.YouTubeChannels
import pl.radiodrive.app.data.YouTubeLinkMeta
import pl.radiodrive.app.data.YouTubeLinkResolver
import pl.radiodrive.app.data.YouTubeSearchResults
import pl.radiodrive.app.data.YouTubeVideoHit
import pl.radiodrive.app.ui.components.CoverArtworkBox
import pl.radiodrive.app.ui.theme.AppShapes
import pl.radiodrive.app.ui.theme.Corners
import pl.radiodrive.app.util.TimeFormatters
import pl.radiodrive.app.util.quietly

@Composable
internal fun NewYouTubeChannelsBanner(channels: List<YouTubeChannelRow>, onReview: () -> Unit, onDismiss: () -> Unit) {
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
internal fun LazyListScope.youTubeResultItems(model: PodcastTabModel, yt: YouTubeSearchResults) {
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
            queued = YouTubeChannels.audioUrlFor(v.videoId) in queued,
            onPlay = { actions.play(v.toFeed(), 0) },
            onQueue = { v.toFeed().let { f -> actions.toggleQueue(f.subscription, f.episodes[0]) } }
        )
    }
}

@Composable
private fun YouTubeVideoRow(v: YouTubeVideoHit, queued: Boolean, onPlay: () -> Unit, onQueue: () -> Unit) {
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
                        v.durationSec > 0 -> add(TimeFormatters.formatSeconds(v.durationSec.toInt()))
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
internal fun LazyListScope.catalogItems(model: PodcastTabModel) {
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

/** One row until it is used; the kind of search, the last ones and the button come with the keyboard. */
@Composable
internal fun SearchCard(model: PodcastTabModel) {
    val actions = model.actions
    val focus = LocalFocusManager.current
    var query by rememberSaveable { mutableStateOf("") }
    var mode by rememberSaveable { mutableStateOf(PodcastSearchMode.PODCASTS) }
    var focused by remember { mutableStateOf(false) }
    val run: (String, PodcastSearchMode) -> Unit = { q, m ->
        when (m) {
            PodcastSearchMode.PODCASTS -> actions.search(q)
            PodcastSearchMode.YOUTUBE -> actions.searchYouTube(q)
            PodcastSearchMode.MY_EPISODES -> actions.searchEpisodes(q)
        }
    }
    val extractedUrl = YouTubeLinkResolver.extractFirstUrl(query)
    val isYouTube = extractedUrl != null && YouTubeLinkResolver.isYouTubeUrl(extractedUrl)
    val canSearch = extractedUrl != null || query.trim().length >= 2
    val submit = {
        focus.clearFocus()
        if (extractedUrl != null) actions.addByUrl(query.trim()) else run(query, mode)
    }
    val open = focused || query.isNotEmpty()
    Column(modifier = Modifier.fillMaxWidth().animateContentSize(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedTextField(
                value = query,
                onValueChange = { query = it.take(300) },
                placeholder = {
                    Text(
                        when {
                            !open -> "Znajdź podcast lub film"
                            mode == PodcastSearchMode.PODCASTS -> "Nazwa, adres RSS lub link YouTube"
                            mode == PodcastSearchMode.YOUTUBE -> "Film lub kanał na YouTube"
                            else -> "Temat, gość lub rozdział"
                        },
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                },
                leadingIcon = { Icon(Icons.Rounded.Search, contentDescription = null) },
                trailingIcon = {
                    if (open) {
                        IconButton(onClick = { query = ""; actions.clearSearch(); focus.clearFocus() }) { Icon(Icons.Rounded.Close, contentDescription = "Zamknij szukanie") }
                    }
                },
                singleLine = true,
                shape = AppShapes.large,
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                keyboardActions = KeyboardActions(onSearch = { if (canSearch) submit() }),
                modifier = Modifier.weight(1f).onFocusChanged { focused = it.isFocused }
            )
            FilledTonalIconButton(onClick = { actions.browseCategory(0) }, modifier = Modifier.size(52.dp)) {
                Icon(Icons.Rounded.Explore, contentDescription = "Katalog podcastów")
            }
        }
        if (open) {
            LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                item { FilterChip(selected = mode == PodcastSearchMode.PODCASTS, onClick = { mode = PodcastSearchMode.PODCASTS }, label = { Text("Podcasty") }) }
                item {
                    FilterChip(
                        selected = mode == PodcastSearchMode.YOUTUBE,
                        onClick = { mode = PodcastSearchMode.YOUTUBE },
                        leadingIcon = { Icon(Icons.Rounded.SmartDisplay, contentDescription = null, modifier = Modifier.size(18.dp)) },
                        label = { Text("YouTube") }
                    )
                }
                if (model.subscriptions.isNotEmpty()) item {
                    FilterChip(selected = mode == PodcastSearchMode.MY_EPISODES, onClick = { mode = PodcastSearchMode.MY_EPISODES }, label = { Text("Moje odcinki") })
                }
            }
            val recent = PodcastSearchHistory.entries(model.extras.podcastSearches).filter { it.mode == mode }.take(5)
            if (query.isBlank() && recent.isNotEmpty()) {
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    recent.forEach { e ->
                        SuggestionChip(
                            onClick = { query = e.query; focus.clearFocus(); run(e.query, e.mode) },
                            label = { Text(e.query, maxLines = 1, overflow = TextOverflow.Ellipsis) }
                        )
                    }
                    TextButton(onClick = actions.clearSearches) { Text("Wyczyść") }
                }
            }
            if (query.isNotBlank()) {
                Button(onClick = submit, enabled = canSearch) {
                    Text(
                        when {
                            isYouTube -> "Znajdź z YouTube"
                            extractedUrl != null -> "Dodaj z RSS"
                            mode == PodcastSearchMode.PODCASTS -> "Szukaj"
                            mode == PodcastSearchMode.YOUTUBE -> "Szukaj na YouTube"
                            else -> "Szukaj w odcinkach"
                        }
                    )
                }
            }
        }
        if (model.browse.searching || model.browse.ytSearching || model.browse.episodeSearching) CircularProgressIndicator(modifier = Modifier.size(22.dp))
        model.browse.message?.let { Text(it, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.error) }
    }
}

@Composable
internal fun YouTubeCard(yt: YouTubeLinkMeta, hasResults: Boolean, onFollow: () -> Unit, onPlayVideo: (() -> Unit)?) {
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

internal fun LazyListScope.directoryItems(model: PodcastTabModel) {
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
