package pl.radiodrive.app.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Podcasts
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import pl.radiodrive.app.data.ListenNext
import pl.radiodrive.app.data.PodcastCodec
import pl.radiodrive.app.data.QueuedEpisode
import pl.radiodrive.app.data.coverFor
import pl.radiodrive.app.model.PlaybackSource
import pl.radiodrive.app.model.PlayerUiState
import pl.radiodrive.app.ui.components.CoverArtworkBox
import pl.radiodrive.app.util.TimeFormatters
import pl.radiodrive.app.ui.theme.AppShapes
import pl.radiodrive.app.ui.theme.Corners

/**
 * What the card "Słuchaj dalej" offers on the Start screen: nothing while a podcast plays, and
 * never the paused episode that the player card already shows.
 */
internal fun listenNextOffer(podcasts: PodcastTabModel, state: PlayerUiState): List<QueuedEpisode> {
    val inPlayer = state.currentTrack?.takeIf { state.activeSource == PlaybackSource.OFFLINE && PodcastCodec.isPodcastTrack(it) }
    if (inPlayer != null && state.isPlaying) return emptyList()
    return podcasts.listenNext.filterNot { it.audioUrl == inPlayer?.uriString }
}

internal fun LazyListScope.listenNextItem(podcasts: PodcastTabModel, state: PlayerUiState) {
    val items = listenNextOffer(podcasts, state)
    if (items.isEmpty()) return
    item(key = "home_listen_next") {
        ListenNextCard(items, podcasts.progress, onPlay = { podcasts.actions.playListenNext(items) })
    }
}

/** What plays first, how many episodes follow and how long they take. */
@Composable
internal fun ListenNextCard(items: List<QueuedEpisode>, progress: Map<String, Long>, onPlay: () -> Unit) {
    val first = items.first()
    val left = ListenNext.remainingMs(items.take(1), progress)
    val started = (progress[first.audioUrl] ?: 0L) > 0L
    Surface(onClick = onPlay, shape = AppShapes.large, color = MaterialTheme.colorScheme.primaryContainer, modifier = Modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier.padding(12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            CoverArtworkBox(
                artworkPathOrUrl = first.episode.coverFor(first.subscription),
                fallbackLabel = first.subscription.title,
                fallbackIcon = Icons.Rounded.Podcasts,
                cornerRadius = Corners.small,
                modifier = Modifier.size(64.dp)
            )
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    ListenNext.TITLE,
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onPrimaryContainer
                )
                Text(
                    first.episode.title,
                    style = MaterialTheme.typography.titleSmall,
                    color = MaterialTheme.colorScheme.onPrimaryContainer,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    listOf(
                        when {
                            left <= 0L -> first.subscription.title
                            started -> "zostało ${TimeFormatters.formatCompactRemaining(left)}"
                            else -> TimeFormatters.formatCompactRemaining(left)
                        },
                        if (items.size > 1) "potem ${ListenNext.countLabel(items.size - 1)}" else ""
                    ).filter { it.isNotBlank() }.joinToString(" · "),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onPrimaryContainer,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            FilledIconButton(onClick = onPlay) { Icon(Icons.Rounded.PlayArrow, contentDescription = "Graj: ${ListenNext.TITLE}") }
        }
    }
}
