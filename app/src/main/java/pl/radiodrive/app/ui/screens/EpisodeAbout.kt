package pl.radiodrive.app.ui.screens

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.PlaylistAdd
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Podcasts
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.LinkAnnotation
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextLinkStyles
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import java.text.SimpleDateFormat
import java.util.Locale
import pl.radiodrive.app.data.DescriptionText
import pl.radiodrive.app.data.PodcastCodec
import pl.radiodrive.app.data.coverFor
import pl.radiodrive.app.ui.podcast.EpisodeDetailsLoader
import pl.radiodrive.app.ui.components.CoverArtworkBox
import pl.radiodrive.app.ui.theme.AppShapes
import pl.radiodrive.app.ui.theme.Corners
import pl.radiodrive.app.util.TimeFormatters

/** "Opis odcinka": what the episode is about, its chapters, and what can be done with it. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun EpisodeAboutSheet(
    info: EpisodeDetailsLoader.EpisodeInfo,
    stored: Long?,
    onPlay: (atMs: Long?) -> Unit,
    onPickLists: () -> Unit,
    onOpenPodcast: () -> Unit,
    onDismiss: () -> Unit
) {
    ModalBottomSheet(onDismissRequest = onDismiss) {
        EpisodeAbout(info, stored, onPlay, onPickLists, onOpenPodcast, Modifier.verticalScroll(rememberScrollState()).navigationBarsPadding())
    }
}

@Composable
internal fun EpisodeAbout(
    info: EpisodeDetailsLoader.EpisodeInfo,
    stored: Long?,
    onPlay: (atMs: Long?) -> Unit,
    onPickLists: () -> Unit,
    onOpenPodcast: () -> Unit,
    modifier: Modifier = Modifier
) {
    val ep = info.episode
    val sub = info.subscription
    val now = System.currentTimeMillis()
    val dateFmt = remember { SimpleDateFormat("d MMMM yyyy", Locale.forLanguageTag("pl-PL")) }
    Column(modifier.fillMaxWidth().padding(horizontal = 20.dp).padding(bottom = 16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            CoverArtworkBox(
                artworkPathOrUrl = ep.coverFor(sub),
                fallbackLabel = sub.title,
                fallbackIcon = Icons.Rounded.Podcasts,
                cornerRadius = Corners.medium,
                modifier = Modifier.size(88.dp)
            )
            Column(Modifier.weight(1f).padding(start = 14.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(ep.title, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                Text(sub.title, style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary, maxLines = 1, overflow = TextOverflow.Ellipsis)
                val status = when {
                    ep.isUpcoming(now) -> PodcastCodec.upcomingLabel(ep.scheduledMs, now)
                    stored == PodcastCodec.FINISHED -> "wysłuchany"
                    stored != null && stored > 0 && ep.durationMs > 0 -> "zostało ${TimeFormatters.formatCompactRemaining(ep.durationMs - stored)}"
                    ep.durationMs > 0 -> TimeFormatters.formatCompactRemaining(ep.durationMs)
                    else -> ""
                }
                Text(
                    listOf(episodeDate(ep, dateFmt), status).filter { it.isNotBlank() }.joinToString(" · "),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
        FlowRow(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            if (!ep.isUpcoming(now)) Button(onClick = { onPlay(null) }) {
                Icon(Icons.Rounded.PlayArrow, contentDescription = null, modifier = Modifier.size(18.dp))
                Text("Odtwórz", modifier = Modifier.padding(start = 6.dp))
            }
            FilledTonalButton(onClick = onPickLists) {
                Icon(Icons.AutoMirrored.Rounded.PlaylistAdd, contentDescription = null, modifier = Modifier.size(18.dp))
                Text("Dodaj do listy…", modifier = Modifier.padding(start = 6.dp))
            }
        }
        when {
            ep.description.isNotBlank() -> DescriptionBody(ep.description)
            !info.loading -> Text("Ten odcinek nie ma opisu.", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        if (info.loading) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp)
                Text("Wczytuję cały opis…", style = MaterialTheme.typography.bodySmall)
            }
        }
        if (ep.chapters.isNotEmpty()) {
            Text("Rozdziały (${ep.chapters.size})", style = MaterialTheme.typography.titleSmall, modifier = Modifier.padding(top = 8.dp))
            Column {
                ep.chapters.forEach { ch ->
                    Row(Modifier.fillMaxWidth().clip(AppShapes.small).clickable { onPlay(ch.startMs) }.padding(vertical = 10.dp, horizontal = 4.dp)) {
                        Text(
                            TimeFormatters.formatTimestamp(ch.startMs),
                            style = MaterialTheme.typography.labelLarge,
                            color = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.padding(end = 12.dp)
                        )
                        Text(ch.title, style = MaterialTheme.typography.bodyMedium)
                    }
                }
            }
        }
        TextButton(onClick = onOpenPodcast) { Text("Wszystkie odcinki podcastu") }
    }
}

/** A description that can be selected, with links that open. */
@Composable
internal fun DescriptionBody(description: String) {
    val link = SpanStyle(color = MaterialTheme.colorScheme.primary, textDecoration = TextDecoration.Underline)
    val text = remember(description, link) {
        buildAnnotatedString {
            append(description)
            DescriptionText.links(description).forEach { addLink(LinkAnnotation.Url(description.substring(it), TextLinkStyles(link)), it.first, it.last + 1) }
        }
    }
    SelectionContainer { Text(text, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant) }
}
