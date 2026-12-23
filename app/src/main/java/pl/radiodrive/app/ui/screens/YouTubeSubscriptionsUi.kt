package pl.radiodrive.app.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AccountCircle
import androidx.compose.material.icons.rounded.FileUpload
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.Podcasts
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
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
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import pl.radiodrive.app.data.PodcastSubscription
import pl.radiodrive.app.data.YouTubeChannels
import pl.radiodrive.app.data.YouTubeSubsImportState
import pl.radiodrive.app.ui.components.CoverArtworkBox
import pl.radiodrive.app.ui.components.rememberExpandedSheetState
import pl.radiodrive.app.ui.theme.AppShapes
import pl.radiodrive.app.ui.theme.Corners

/**
 * "Subskrypcje YouTube": the channels from a Google Takeout `subscriptions.csv`, to pick which
 * become podcasts. Where the creator also has an audio podcast (RSS), that is offered instead.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun YouTubeSubscriptionsSheet(
    state: YouTubeSubsImportState,
    subscribed: List<PodcastSubscription>,
    /** Google sign-in is open to everybody (switched on in the channel list on GitHub). */
    loginOpen: Boolean,
    connected: Boolean,
    onSignIn: () -> Unit,
    onDisconnect: () -> Unit,
    onPickCsv: () -> Unit,
    onCheckRss: () -> Unit,
    onAdd: (selected: Set<String>, preferRss: Set<String>) -> Unit,
    onReset: () -> Unit,
    onDismiss: () -> Unit
) {
    val sheetState = rememberExpandedSheetState()
    var query by rememberSaveable { mutableStateOf("") }
    var selected by remember(state.rows) { mutableStateOf(state.preselected) }
    // Channels where the user switched the audio podcast off and wants YouTube itself.
    var youTubeInstead by remember(state.rows) { mutableStateOf(emptySet<String>()) }
    val subscribedUrls = subscribed.map { it.feedUrl }.toSet()
    fun alreadyHave(id: String): Boolean =
        YouTubeChannels.feedUrlFor(id) in subscribedUrls || state.rss[id]?.feedUrl?.let { it in subscribedUrls } == true
    val key = YouTubeChannels.nameKey(query)
    val shown = state.rows.filter { key.isEmpty() || YouTubeChannels.nameKey(it.title).contains(key) }
    val selectable = shown.filterNot { alreadyHave(it.channelId) }

    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = sheetState) {
        Box {
            LazyColumn(
                modifier = Modifier
                    .fillMaxWidth()
                    .navigationBarsPadding()
                    .padding(horizontal = 16.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                item(key = "title") {
                    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text(
                            if (state.fromAccount && state.preselected.isNotEmpty()) "Nowe subskrypcje YouTube" else "Subskrypcje YouTube",
                            style = MaterialTheme.typography.titleLarge,
                            fontWeight = FontWeight.Bold
                        )
                        Text(
                            "Wybierz kanały, których chcesz słuchać jak podcastów – bez obrazu, przez silnik 3DAC.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
                when {
                    state.loading -> item(key = "loading") { LinearProgressIndicator(Modifier.fillMaxWidth()) }
                    state.rows.isEmpty() -> item(key = "pick") { PickSource(state.error, loginOpen, connected, onSignIn, onDisconnect, onPickCsv) }
                    else -> {
                        item(key = "tools") {
                            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                OutlinedTextField(
                                    value = query,
                                    onValueChange = { query = it.take(60) },
                                    leadingIcon = { Icon(Icons.Rounded.Search, contentDescription = null) },
                                    placeholder = { Text("Szukaj wśród ${state.rows.size} kanałów") },
                                    singleLine = true,
                                    modifier = Modifier.fillMaxWidth()
                                )
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    TextButton(onClick = {
                                        val ids = selectable.map { it.channelId }.toSet()
                                        selected = if (selected.containsAll(ids)) selected - ids else selected + ids
                                    }) {
                                        Text(if (selectable.isNotEmpty() && selected.containsAll(selectable.map { it.channelId })) "Odznacz widoczne" else "Zaznacz widoczne")
                                    }
                                    Spacer(Modifier.weight(1f))
                                    TextButton(onClick = onReset) { Text(if (state.fromAccount) "Wróć" else "Inny plik") }
                                }
                                RssCheckCard(state, onCheckRss)
                            }
                        }
                        itemsIndexed(shown, key = { i, r -> "yt_${i}_${r.channelId}" }) { _, row ->
                            val have = alreadyHave(row.channelId)
                            val rss = state.rss[row.channelId]
                            ChannelRow(
                                title = row.title,
                                imageUrl = row.imageUrl,
                                checked = row.channelId in selected,
                                already = have,
                                rss = rss,
                                useRss = rss != null && row.channelId !in youTubeInstead,
                                onToggle = { selected = if (row.channelId in selected) selected - row.channelId else selected + row.channelId },
                                onUseRss = { use -> youTubeInstead = if (use) youTubeInstead - row.channelId else youTubeInstead + row.channelId }
                            )
                        }
                        item(key = "bottom") { Spacer(Modifier.size(88.dp)) }
                    }
                }
            }
            if (state.rows.isNotEmpty()) {
                Surface(
                    shape = AppShapes.medium,
                    tonalElevation = 6.dp,
                    shadowElevation = 6.dp,
                    modifier = Modifier.align(Alignment.BottomCenter).navigationBarsPadding().padding(12.dp).fillMaxWidth()
                ) {
                    Box(Modifier.padding(horizontal = 12.dp, vertical = 8.dp)) {
                        Button(
                            modifier = Modifier.fillMaxWidth(),
                            onClick = {
                                val preferRss = selected.filter { state.rss.containsKey(it) && it !in youTubeInstead }.toSet()
                                onAdd(selected, preferRss)
                            },
                            enabled = selected.isNotEmpty()
                        ) { Text(if (selected.isEmpty()) "Dodaj do podcastów" else "Dodaj do podcastów (${selected.size})", textAlign = TextAlign.Center) }
                    }
                }
            }
        }
    }
}

@Composable
private fun PickSource(
    error: String,
    loginOpen: Boolean,
    connected: Boolean,
    onSignIn: () -> Unit,
    onDisconnect: () -> Unit,
    onPickCsv: () -> Unit
) {
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        // Google sign-in: the main way once Google has approved the app, a beta before that.
        if (loginOpen || connected) {
            Button(onClick = onSignIn, modifier = Modifier.fillMaxWidth()) {
                Icon(Icons.Rounded.AccountCircle, contentDescription = null, modifier = Modifier.size(18.dp))
                Text(if (connected) "Pobierz moje subskrypcje" else "Zaloguj przez Google", modifier = Modifier.padding(start = 6.dp))
            }
            Text(
                "Tylko odczyt listy subskrypcji. Aplikacja nie widzi hasła i nie zmienia niczego na Twoim koncie.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            if (connected) TextButton(onClick = onDisconnect) { Text("Odłącz konto YouTube") }
            Text("albo z pliku:", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary)
        }
        PickCsv(error, onPickCsv)
        if (!loginOpen && !connected) {
            TextButton(onClick = onSignIn) { Text("Zaloguj przez Google (wersja testowa)") }
        }
    }
}

@Composable
private fun PickCsv(error: String, onPickCsv: () -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Surface(shape = AppShapes.medium, color = MaterialTheme.colorScheme.surfaceContainerHigh, modifier = Modifier.fillMaxWidth()) {
            Row(Modifier.padding(12.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Icon(Icons.Rounded.Info, contentDescription = null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(20.dp))
                Text(
                    "1. Wejdź na takeout.google.com i odznacz wszystko.\n" +
                        "2. Zaznacz „YouTube i YouTube Music”, w „Wszystkie dane z YouTube” zostaw tylko „subskrypcje”.\n" +
                        "3. Pobierz archiwum, rozpakuj je i wybierz tu plik subscriptions.csv.\n" +
                        "Bez logowania w aplikacji – plik czytany jest tylko na telefonie.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
        if (error.isNotBlank()) Text(error, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error)
        Button(onClick = onPickCsv) {
            Icon(Icons.Rounded.FileUpload, contentDescription = null, modifier = Modifier.size(18.dp))
            Text("Wybierz subscriptions.csv", modifier = Modifier.padding(start = 6.dp))
        }
    }
}

@Composable
private fun RssCheckCard(state: YouTubeSubsImportState, onCheckRss: () -> Unit) {
    Surface(shape = AppShapes.medium, color = MaterialTheme.colorScheme.surfaceContainer, modifier = Modifier.fillMaxWidth()) {
        Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text(
                "Część twórców ma też zwykły podcast audio (RSS): pełna jakość silnika 3DAC, bez reklam YouTube, z pobieraniem na później.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            when {
                state.checking -> {
                    val total = minOf(state.rows.size, 150)
                    LinearProgressIndicator(progress = { state.checked.toFloat() / total.coerceAtLeast(1) }, modifier = Modifier.fillMaxWidth())
                    Text("Sprawdzam ${state.checked}/$total… znaleziono ${state.rss.size}", style = MaterialTheme.typography.labelSmall)
                }
                state.checked > 0 -> Text("Znaleziono podcast audio dla ${state.rss.size} kanałów.", style = MaterialTheme.typography.labelMedium)
                else -> OutlinedButton(onClick = onCheckRss) {
                    Icon(Icons.Rounded.Podcasts, contentDescription = null, modifier = Modifier.size(16.dp))
                    Text("Sprawdź, które mają podcast audio", modifier = Modifier.padding(start = 6.dp))
                }
            }
        }
    }
}

@Composable
private fun ChannelRow(
    title: String,
    imageUrl: String,
    checked: Boolean,
    already: Boolean,
    rss: PodcastSubscription?,
    useRss: Boolean,
    onToggle: () -> Unit,
    onUseRss: (Boolean) -> Unit
) {
    Surface(
        onClick = { if (!already) onToggle() },
        shape = AppShapes.medium,
        color = if (checked) MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.6f) else MaterialTheme.colorScheme.surfaceContainerLow,
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(Modifier.padding(horizontal = 6.dp, vertical = 4.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Checkbox(checked = checked || already, enabled = !already, onCheckedChange = { onToggle() })
                if (imageUrl.isNotBlank()) {
                    CoverArtworkBox(artworkPathOrUrl = imageUrl, fallbackLabel = title, modifier = Modifier.size(36.dp), cornerRadius = Corners.medium)
                    Spacer(Modifier.size(10.dp))
                }
                Column(Modifier.weight(1f)) {
                    Text(title, style = MaterialTheme.typography.bodyLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    if (already) {
                        Text("Już subskrybujesz", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
            }
            if (rss != null && !already) {
                FlowRow(Modifier.padding(start = 48.dp, bottom = 4.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FilterChip(selected = useRss, onClick = { onUseRss(true) }, label = { Text("Podcast audio (RSS)") })
                    FilterChip(selected = !useRss, onClick = { onUseRss(false) }, label = { Text("YouTube") })
                }
            }
        }
    }
}
