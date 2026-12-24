package pl.radiodrive.app.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.launch
import pl.radiodrive.app.BuildConfig
import pl.radiodrive.app.data.ExtrasSettings
import pl.radiodrive.app.data.InboxLayout
import pl.radiodrive.app.data.PodcastDownloads
import pl.radiodrive.app.data.PodcastInbox
import pl.radiodrive.app.ui.theme.AppShapes

/** The part of the settings opened from the "Nowe" list. */
internal const val INBOX_LAYOUT_TITLE = "Układ listy „Nowe”"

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
                InboxLayoutOptions(extras.inboxLayout, actions.setInboxLayout)
                Text("Chowaj nowe odcinki starsze niż", style = MaterialTheme.typography.bodyMedium)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    PodcastInbox.AUTO_HIDE_CHOICES.forEach { d ->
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
                    subtitle = "Cichy rozmówca i głośny prowadzący na podobnym poziomie, także między podcastami. Nie działa przy „Dźwięk bez żadnych zmian”.",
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

/** What the "Nowe" list looks like. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun InboxLayoutOptions(layout: InboxLayout, onChange: (InboxLayout) -> Unit) {
    @Composable
    fun Choice(text: String, selected: Boolean, choice: InboxLayout) =
        FilterChip(selected = selected, onClick = { onChange(choice) }, label = { Text(text, maxLines = 1) })

    Column(Modifier.settingsTarget(INBOX_LAYOUT_TITLE), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Text(INBOX_LAYOUT_TITLE, style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.primary)
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Choice("Dzień po dniu", !layout.byPodcast, layout.copy(byPodcast = false))
            Choice("Według podcastu", layout.byPodcast, layout.copy(byPodcast = true))
        }
        Text(if (layout.byPodcast) "Ile odcinków każdego podcastu" else "Ile odcinków z każdego dnia", style = MaterialTheme.typography.bodyMedium)
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            InboxLayout.PER_SECTION.forEach { n ->
                Choice(if (n > 0) "$n" else if (layout.byPodcast) "Same nazwy" else "Same dni", layout.perSection == n, layout.copy(perSection = n))
            }
        }
        if (!layout.byPodcast && layout.perSection > 0) {
            Text("Odcinki na liście z ostatnich", style = MaterialTheme.typography.bodyMedium)
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                InboxLayout.OPEN_DAYS.forEach { d -> Choice(if (d == 1) "Tylko dzisiaj" else "$d dni", layout.openDays == d, layout.copy(openDays = d)) }
            }
            Text(
                "Starsze dni czekają zwinięte pod „Wcześniej”. Stuknięcie dnia pokazuje wszystkie jego odcinki.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        SwitchRow(
            title = "Okładki podcastów nad listą",
            subtitle = "Stuknięcie okładki zostawia na liście tylko ten podcast.",
            checked = layout.covers,
            onChange = { onChange(layout.copy(covers = it)) }
        )
    }
}

@Composable
private fun YouTubeSearchKeyCard(saved: String, onSave: (String) -> Unit) {
    var key by rememberSaveable(saved) { mutableStateOf(saved) }
    val builtIn = BuildConfig.YOUTUBE_API_KEY.isNotBlank()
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
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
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
                title = "Premiera z dzwonkiem na początek listy",
                subtitle = "Dzwonek przy odcinku z „Wkrótce” da znać, gdy się zacznie. Odcinek trafi też na początek „Do posłuchania”.",
                checked = extras.premiereToQueue,
                onChange = actions.setPremiereToQueue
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
                SwitchRow(
                    title = "Pobieraj też początek „Słuchaj dalej”",
                    subtitle = "${PodcastDownloads.PREFETCH} pierwsze odcinki z listy, żeby były gotowe w trasie.",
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
                    used?.let { (n, bytes) -> if (n == 0) "Nic nie jest pobrane" else "$n · ${PodcastDownloads.sizeLabel(bytes)}" }.orEmpty(),
                    style = MaterialTheme.typography.bodyLarge,
                    modifier = Modifier.weight(1f)
                )
                OutlinedButton(onClick = { confirm = true }, enabled = (used?.first ?: 0) > 0) { Text("Usuń wszystkie") }
            }
            if (extras.podcastAutoDownload) {
                Text("Limit miejsca", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    PodcastDownloads.LIMITS_MB.forEach { mb ->
                        FilterChip(
                            selected = extras.podcastDownloadLimitMb == mb,
                            onClick = { actions.setDownloadLimit(mb) },
                            label = { Text(PodcastDownloads.limitLabel(mb)) }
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
internal fun SwitchRow(title: String, subtitle: String, checked: Boolean, onChange: (Boolean) -> Unit) {
    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
        Column(modifier = Modifier.weight(1f).padding(end = 8.dp)) {
            Text(title, style = MaterialTheme.typography.bodyLarge)
            Text(subtitle, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Switch(checked = checked, onCheckedChange = onChange)
    }
}
