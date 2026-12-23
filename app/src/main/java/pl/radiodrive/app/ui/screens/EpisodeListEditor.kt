package pl.radiodrive.app.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.Saver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import org.json.JSONObject
import pl.radiodrive.app.data.AutoLists
import pl.radiodrive.app.data.EpisodeList
import pl.radiodrive.app.data.EpisodeLists
import pl.radiodrive.app.data.EpisodeRule
import pl.radiodrive.app.data.ExtrasSettings
import pl.radiodrive.app.data.PodcastFeed
import pl.radiodrive.app.data.PodcastGroups
import pl.radiodrive.app.data.PodcastSubscription
import pl.radiodrive.app.ui.components.rememberExpandedSheetState
import pl.radiodrive.app.util.plural

private val RuleSaver = Saver<EpisodeRule, String>(save = { AutoLists.encode(it).toString() }, restore = { AutoLists.decode(JSONObject(it)) })

/** "Nowa lista", or the name and rule of [list] that fills itself. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun EpisodeListEditor(
    list: EpisodeList?,
    subscriptions: List<PodcastSubscription>,
    feeds: Map<String, PodcastFeed>,
    extras: ExtrasSettings,
    progress: Map<String, Long>,
    /** Without a rule the list is filled by hand. */
    onSave: (String, EpisodeRule?) -> Unit,
    onDismiss: () -> Unit
) {
    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = rememberExpandedSheetState()) {
        EpisodeListEditorContent(list, subscriptions, feeds, extras, progress, onSave)
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun EpisodeListEditorContent(
    list: EpisodeList?,
    subscriptions: List<PodcastSubscription>,
    feeds: Map<String, PodcastFeed>,
    extras: ExtrasSettings,
    progress: Map<String, Long>,
    onSave: (String, EpisodeRule?) -> Unit
) {
    var name by rememberSaveable(list?.id) { mutableStateOf(list?.name.orEmpty()) }
    var auto by rememberSaveable(list?.id) { mutableStateOf(list != null) }
    var rule by rememberSaveable(list?.id, stateSaver = RuleSaver) { mutableStateOf(list?.rule ?: EpisodeRule()) }
    // chosen, though perhaps nothing is ticked yet
    var choosing by rememberSaveable(list?.id) { mutableStateOf(rule.feeds.isNotEmpty()) }
    val taken = extras.podcastLists.any { it.id != list?.id && it.name.equals(name.trim(), ignoreCase = true) }
    Column(Modifier.fillMaxWidth().navigationBarsPadding().imePadding().padding(horizontal = 20.dp)) {
        Column(
            verticalArrangement = Arrangement.spacedBy(12.dp),
            modifier = Modifier.weight(1f, fill = false).verticalScroll(rememberScrollState())
        ) {
            Text(if (list == null) "Nowa lista" else "Nazwa i zasady listy", style = MaterialTheme.typography.titleLarge, modifier = Modifier.semantics { heading() })
            OutlinedTextField(
                value = name,
                onValueChange = { name = it.take(EpisodeLists.MAX_NAME) },
                singleLine = true,
                label = { Text("Nazwa listy") },
                isError = taken,
                supportingText = if (taken) ({ Text("Masz już listę o tej nazwie.") }) else null,
                modifier = Modifier.fillMaxWidth()
            )
            if (list == null) {
                Choices("Odcinki", listOf(false to "Dodaję ręcznie", true to "Układa się sama"), auto) { auto = it }
                Text(
                    if (auto) "Nowe odcinki, które pasują do zasad, pojawiają się same, a wysłuchane znikają."
                    else "Odcinek dodasz z menu ⋮ obok niego: „Dodaj do listy…”.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            if (auto) {
                val groups = remember(subscriptions, extras) { PodcastGroups.names(subscriptions, extras) }
                // a group that no longer exists stays visible, as it is what the rule says
                val shownGroups = if (rule.group.isBlank() || rule.group in groups) groups else groups + rule.group
                val from = if (choosing) CHOSEN else rule.group
                Choices("Skąd", listOf("" to "Wszystkie podcasty") + shownGroups.map { it to it } + (CHOSEN to "Wybrane podcasty"), from) {
                    choosing = it == CHOSEN
                    rule = rule.copy(group = if (choosing) "" else it, feeds = emptyList())
                }
                if (choosing) {
                    Column {
                        subscriptions.forEach { sub ->
                            PodcastTick(sub.title, sub.feedUrl in rule.feeds) { on ->
                                rule = rule.copy(feeds = if (on) rule.feeds + sub.feedUrl else rule.feeds - sub.feedUrl)
                            }
                        }
                    }
                }
                Choices("Jak długie", AutoLists.MINUTE_CHOICES.map { it to if (it == 0) "Dowolnie" else "Do $it min" }, rule.maxMinutes) { rule = rule.copy(maxMinutes = it) }
                Choices("Z jakiego czasu", AutoLists.DAY_CHOICES.map { it to if (it == 0) "Dowolnego" else "Ostatnie $it dni" }, rule.days) { rule = rule.copy(days = it) }
                Choices("Kolejność", EpisodeRule.Order.entries.map { it to it.titlePl }, rule.order) { rule = rule.copy(order = it) }
                if (rule.hidden.isNotEmpty()) {
                    TextButton(onClick = { rule = rule.copy(hidden = emptyList()) }) {
                        Text("Przywróć ${plural(rule.hidden.size, "ukryty odcinek", "ukryte odcinki", "ukrytych odcinków")}")
                    }
                }
            }
        }
        val ready = name.isNotBlank() && !taken && (!auto || !choosing || rule.feeds.isNotEmpty())
        if (auto) {
            val now = remember { System.currentTimeMillis() }
            val fits = remember(rule, feeds, progress, extras, subscriptions) { AutoLists.build(rule, subscriptions, feeds, extras, progress, now).size }
            val unknown = remember(rule, feeds, progress, extras, subscriptions) { AutoLists.ofUnknownLength(rule, subscriptions, feeds, extras, progress, now) }
            Text(
                when {
                    choosing && rule.feeds.isEmpty() -> "Zaznacz przynajmniej jeden podcast."
                    fits == AutoLists.MAX_EPISODES -> "Lista pokaże pierwsze $fits odcinków."
                    fits > 0 -> "Teraz pasuje: ${episodesLabel(fits)}."
                    else -> "Teraz nic nie pasuje. Nowe odcinki pojawią się same."
                } + if (unknown > 0) " Bez podanej długości, więc pominięte: $unknown." else "",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(top = 12.dp)
            )
        }
        Button(
            onClick = { onSave(name.trim(), if (auto) rule else null) },
            enabled = ready,
            modifier = Modifier.fillMaxWidth().padding(vertical = 12.dp)
        ) { Text(if (list == null) "Utwórz listę" else "Zapisz") }
    }
}

/** Stands for "chosen podcasts" among the names of groups. */
private const val CHOSEN = "\u0000"

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun <T> Choices(title: String, choices: List<Pair<T, String>>, selected: T, onSelect: (T) -> Unit) {
    Column {
        Text(title, style = MaterialTheme.typography.labelLarge)
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
            choices.forEach { (value, label) ->
                FilterChip(
                    selected = value == selected,
                    onClick = { onSelect(value) },
                    label = { Text(label, maxLines = 1, overflow = TextOverflow.Ellipsis) }
                )
            }
        }
    }
}

@Composable
private fun PodcastTick(title: String, on: Boolean, onChange: (Boolean) -> Unit) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier.fillMaxWidth().toggleable(value = on, role = Role.Checkbox, onValueChange = onChange).padding(vertical = 8.dp)
    ) {
        Checkbox(checked = on, onCheckedChange = null)
        Text(title, style = MaterialTheme.typography.bodyLarge, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(start = 12.dp))
    }
}
