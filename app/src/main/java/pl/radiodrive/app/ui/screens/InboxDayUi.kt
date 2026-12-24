package pl.radiodrive.app.ui.screens

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import java.time.ZoneId
import pl.radiodrive.app.data.FeedEpisode
import pl.radiodrive.app.data.InboxDays
import pl.radiodrive.app.ui.theme.AppShapes
import pl.radiodrive.app.util.plural
import pl.radiodrive.app.util.stableKeys

/** A day of "Nowe" opened on its own page. */
class InboxDayActions(
    /** With only some podcasts picked from the start, or with none: all of them. */
    val open: (day: Long, picked: Set<String>) -> Unit = { _, _ -> },
    val close: () -> Unit = {},
    val pick: (Set<String>) -> Unit = {}
)

/** "Nowe" by date: a few episodes of each day ([InboxLayout.perSection]); the older days are only named. */
internal fun LazyListScope.inboxDays(model: PodcastTabModel, shown: List<FeedEpisode>, filter: String?) {
    val layout = model.extras.inboxLayout
    val (old, recent) = InboxDays.of(shown, model.nowMs, layout.openDays).partition { it.isOld && layout.perSection > 0 }
    val open = { day: InboxDays.Day -> model.actions.day.open(day.day, setOfNotNull(filter)) }
    recent.forEach { day ->
        item(key = "ih_${day.day}") { DayRow(day) { open(day) } }
        val visible = day.episodes.take(layout.perSection)
        val keys = visible.stableKeys("ie_") { it.episode.audioUrl }
        visible.forEachIndexed { i, fe -> inboxEpisodeItem(model, fe, keys[i], model.browse.inboxDividerMs) }
        // with none shown the row of the day is enough
        if (visible.isNotEmpty() && day.episodes.size > visible.size) {
            item(key = "ih_more_${day.day}") {
                TextButton(onClick = { open(day) }) { Text("Pokaż wszystkie z tego dnia (${day.episodes.size})") }
            }
        }
    }
    if (old.isNotEmpty()) {
        item(key = "ih_old") { SectionHeader("Wcześniej") }
        old.forEach { day -> item(key = "ih_${day.day}") { DayRow(day) { open(day) } } }
    }
}

@Composable
private fun DayRow(day: InboxDays.Day, onOpen: () -> Unit) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier.fillMaxWidth().clip(AppShapes.small).clickable(onClickLabel = "Otwórz ten dzień", role = Role.Button, onClick = onOpen).heightIn(min = 48.dp).padding(horizontal = 4.dp)
    ) {
        Text(
            "${day.title} (${day.episodes.size})",
            style = MaterialTheme.typography.titleSmall,
            color = MaterialTheme.colorScheme.primary,
            modifier = Modifier.weight(1f)
        )
        Icon(Icons.AutoMirrored.Rounded.KeyboardArrowRight, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
    }
}

/** The page of one day: everything that came out then, or only from the podcasts picked on top. */
internal fun LazyListScope.inboxDayItems(model: PodcastTabModel, day: Long) {
    val actions = model.actions
    val all = InboxDays.of(model.inbox.filter { model.inGroup(it.subscription.feedUrl) }, model.nowMs).firstOrNull { it.day == day }?.episodes.orEmpty()
    val sources = InboxDays.sources(all)
    val picked = model.browse.inboxDayPicked.filter { url -> sources.any { it.subscription.feedUrl == url } }.toSet()
    val shown = InboxDays.fromPicked(all, picked)
    val title = InboxDays.title(day, model.nowMs, ZoneId.systemDefault())

    item(key = "day_head") {
        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
            IconButton(onClick = actions.day.close) { Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "Wróć") }
            Column(Modifier.weight(1f)) {
                Text(title, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
                Text(
                    listOfNotNull(
                        plural(all.size, "nowy odcinek", "nowe odcinki", "nowych odcinków"),
                        plural(sources.size, "podcast", "podcasty", "podcastów").takeIf { sources.isNotEmpty() },
                        model.group?.let { "grupa: $it" }
                    ).joinToString(" · "),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            if (shown.isNotEmpty()) InboxMenu(model, shown, title)
        }
    }
    if (all.isEmpty()) {
        item(key = "day_empty") {
            Text(
                "Z tego dnia nic już nie czeka.",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(vertical = 16.dp, horizontal = 4.dp)
            )
        }
        return
    }
    if (sources.size > 1) {
        item(key = "day_pick") {
            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp).padding(start = 4.dp)) {
                Text(
                    if (picked.isEmpty()) "Wybierz podcasty, których chcesz posłuchać" else "Wybrane: ${picked.size} z ${sources.size}",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.weight(1f)
                )
                if (picked.isNotEmpty()) TextButton(onClick = { actions.day.pick(emptySet()) }) { Text("Wyczyść", maxLines = 1) }
            }
        }
        item(key = "day_sources") {
            LazyRow(horizontalArrangement = Arrangement.spacedBy(10.dp), contentPadding = PaddingValues(horizontal = 2.dp)) {
                items(sources.size, key = { sources[it].subscription.feedUrl }) { i ->
                    val sub = sources[i].subscription
                    val isPicked = sub.feedUrl in picked
                    PodcastFilterAvatar(sub.imageUrl, sub.title, sources[i].count, isPicked) {
                        actions.day.pick(if (isPicked) picked - sub.feedUrl else picked + sub.feedUrl)
                    }
                }
            }
        }
    }
    item(key = "day_play") {
        Button(onClick = { actions.playSet(shown, title) }, modifier = Modifier.fillMaxWidth()) {
            Icon(Icons.Rounded.PlayArrow, contentDescription = null, modifier = Modifier.size(18.dp))
            Text(
                "${if (picked.isEmpty()) "Graj wszystkie" else "Graj wybrane"} (${shown.size})",
                maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(start = 6.dp)
            )
        }
    }
    val keys = shown.stableKeys("de_") { it.episode.audioUrl }
    shown.forEachIndexed { i, fe -> inboxEpisodeItem(model, fe, keys[i], model.browse.inboxDividerMs) }
}
