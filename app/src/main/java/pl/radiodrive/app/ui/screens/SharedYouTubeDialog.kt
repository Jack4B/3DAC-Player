package pl.radiodrive.app.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Podcasts
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import pl.radiodrive.app.data.PodcastSubscription
import pl.radiodrive.app.data.SharedYouTubeState
import pl.radiodrive.app.data.YouTubeLinkMeta
import pl.radiodrive.app.ui.components.CoverArtworkBox
import pl.radiodrive.app.ui.theme.Corners

/** "Udostępnij → 3DAC" from the YouTube app: follow the channel, or play just this video, in one tap. */
@Composable
fun SharedYouTubeDialog(
    state: SharedYouTubeState,
    onFollow: (PodcastSubscription) -> Unit,
    onOpenChannel: (PodcastSubscription) -> Unit,
    onPlayVideo: (YouTubeLinkMeta, String) -> Unit,
    onDismiss: () -> Unit
) {
    val channel = state.channel
    val videoId = state.meta?.videoId
    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Text(
                when {
                    state.loading -> "Sprawdzam link…"
                    channel != null && state.subscribed -> "Już słuchasz tego kanału"
                    channel != null -> "Dodać kanał do podcastów?"
                    else -> "Link YouTube"
                }
            )
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                when {
                    state.loading -> Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        CircularProgressIndicator(modifier = Modifier.size(24.dp), strokeWidth = 2.dp)
                        Text("Odczytuję kanał z YouTube…", style = MaterialTheme.typography.bodyMedium)
                    }
                    state.error.isNotBlank() -> Text(state.error, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.error)
                    else -> {
                        if (channel != null) {
                            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                                CoverArtworkBox(
                                    artworkPathOrUrl = channel.imageUrl,
                                    fallbackLabel = channel.title,
                                    modifier = Modifier.size(56.dp),
                                    cornerRadius = Corners.extraLarge
                                )
                                Column(Modifier.weight(1f)) {
                                    Text(channel.title, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold, maxLines = 2, overflow = TextOverflow.Ellipsis)
                                    Text("Nowe odcinki w karcie Podcasty, bez obrazu", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                }
                            }
                        }
                        if (videoId != null && state.meta.title.isNotBlank()) {
                            Text("Film: ${state.meta.title}", style = MaterialTheme.typography.bodyMedium, maxLines = 3, overflow = TextOverflow.Ellipsis)
                        }
                    }
                }
                if (!state.loading && (videoId != null || channel != null)) {
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.fillMaxWidth()) {
                        if (channel != null) {
                            Button(
                                onClick = { if (state.subscribed) onOpenChannel(channel) else onFollow(channel) },
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Icon(Icons.Rounded.Podcasts, contentDescription = null, modifier = Modifier.size(18.dp))
                                Text(if (state.subscribed) "Otwórz kanał" else "Subskrybuj kanał", modifier = Modifier.padding(start = 6.dp))
                            }
                        }
                        if (videoId != null) {
                            FilledTonalButton(onClick = { onPlayVideo(state.meta, videoId) }, modifier = Modifier.fillMaxWidth()) {
                                Icon(Icons.Rounded.PlayArrow, contentDescription = null, modifier = Modifier.size(18.dp))
                                Text("Odtwórz ten film (sam dźwięk)", modifier = Modifier.padding(start = 6.dp))
                            }
                        }
                    }
                }
            }
        },
        confirmButton = {},
        dismissButton = { TextButton(onClick = onDismiss) { Text("Anuluj") } }
    )
}
