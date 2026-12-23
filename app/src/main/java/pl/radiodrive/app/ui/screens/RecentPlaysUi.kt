package pl.radiodrive.app.ui.screens

import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.MenuBook
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.LibraryMusic
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Podcasts
import androidx.compose.material.icons.rounded.Radio
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import pl.radiodrive.app.data.RecentKind
import pl.radiodrive.app.data.RecentPlay
import pl.radiodrive.app.ui.components.CoverArtworkBox
import pl.radiodrive.app.ui.theme.AppShapes
import pl.radiodrive.app.ui.theme.Corners

internal fun recentKindLabel(kind: RecentKind): String = when (kind) {
    RecentKind.RADIO -> "Radio"
    RecentKind.MUSIC -> "Muzyka"
    RecentKind.AUDIOBOOK -> "Audiobook"
    RecentKind.PODCAST -> "Podcast"
}

/** "Kontynuuj" on the Start tab: radio, music, audiobooks and podcasts in one row. */
internal fun LazyListScope.continueItems(
    entries: List<RecentPlay>,
    onResume: (RecentPlay) -> Unit,
    onRemove: (String) -> Unit,
    onClear: () -> Unit,
    /** The page of an audiobook, by its id. */
    onOpenBook: (String) -> Unit
) {
    if (entries.isEmpty()) return
    item(key = "home_recent_h") {
        HomeSectionHeader(title = "Kontynuuj", actionLabel = "Wyczyść", onAction = onClear)
    }
    item(key = "home_recent_row") {
        LazyRow(horizontalArrangement = Arrangement.spacedBy(12.dp), contentPadding = PaddingValues(horizontal = 2.dp)) {
            items(entries.size, key = { "recent_${it}_" + entries[it].id }) { i ->
                RecentTile(entries[i], onResume = { onResume(entries[i]) }, onRemove = { onRemove(entries[i].id) },
                    onOpenBook = { onOpenBook(entries[i].audiobookId) })
            }
        }
    }
}

@Composable
private fun RecentTile(entry: RecentPlay, onResume: () -> Unit, onRemove: () -> Unit, onOpenBook: () -> Unit) {
    var menu by remember { mutableStateOf(false) }
    val kindIcon = when (entry.kind) {
        RecentKind.RADIO -> Icons.Rounded.Radio
        RecentKind.MUSIC -> Icons.Rounded.LibraryMusic
        RecentKind.AUDIOBOOK -> Icons.AutoMirrored.Rounded.MenuBook
        RecentKind.PODCAST -> Icons.Rounded.Podcasts
    }
    Box {
        Surface(
            shape = AppShapes.medium,
            color = MaterialTheme.colorScheme.surfaceContainer,
            modifier = Modifier
                .width(140.dp)
                .clip(AppShapes.medium)
                .combinedClickable(onClick = onResume, onLongClick = { menu = true })
                .semantics { contentDescription = "${recentKindLabel(entry.kind)}: ${entry.title}. Wznów" }
        ) {
            Column(Modifier.padding(8.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Box {
                    CoverArtworkBox(
                        artworkPathOrUrl = entry.artwork,
                        fallbackLabel = entry.title,
                        fallbackIcon = kindIcon,
                        modifier = Modifier.size(124.dp),
                        cornerRadius = Corners.small
                    )
                    // what kind of thing it is, at a glance
                    Surface(
                        shape = CircleShape,
                        color = MaterialTheme.colorScheme.surface.copy(alpha = 0.85f),
                        modifier = Modifier.align(Alignment.TopStart).padding(6.dp)
                    ) {
                        Icon(kindIcon, contentDescription = null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.padding(5.dp).size(16.dp))
                    }
                    if (entry.progress > 0f) {
                        LinearProgressIndicator(
                            progress = { entry.progress },
                            modifier = Modifier.align(Alignment.BottomCenter).padding(6.dp).fillMaxWidth()
                        )
                    }
                }
                // room for two lines of the title and one below, so that all cards are equally tall
                Column(
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                    modifier = Modifier.heightIn(min = with(LocalDensity.current) { 56.sp.toDp() } + 4.dp)
                ) {
                    Text(entry.title, style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.SemiBold, maxLines = 2, overflow = TextOverflow.Ellipsis)
                    Text(
                        entry.subtitle.ifBlank { recentKindLabel(entry.kind) },
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
        }
        DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
            MenuLine("Wznów", Icons.Rounded.PlayArrow) { menu = false; onResume() }
            if (entry.kind == RecentKind.AUDIOBOOK) MenuLine("Opis i rozdziały", Icons.Rounded.Info) { menu = false; onOpenBook() }
            MenuLine("Usuń z historii", Icons.Rounded.Close, removes = true) { menu = false; onRemove() }
        }
    }
}
