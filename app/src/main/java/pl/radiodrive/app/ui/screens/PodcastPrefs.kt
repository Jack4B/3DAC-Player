package pl.radiodrive.app.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import java.util.Locale
import kotlin.math.abs
import kotlin.math.round
import pl.radiodrive.app.data.PodcastAutoQueue
import pl.radiodrive.app.data.PodcastPrefs
import pl.radiodrive.app.data.YouTubeChannels
import pl.radiodrive.app.ui.theme.AppShapes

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
                            selected = abs(prefs.speed - sp) < 0.01f,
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
    val pattern = if (abs(tenths - round(tenths)) < 0.001f) "%.1f" else "%.2f"
    return pattern.format(Locale.forLanguageTag("pl-PL"), speed) + "×"
}
