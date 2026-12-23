package pl.radiodrive.app.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.text.TextAutoSize
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.PlaylistAdd
import androidx.compose.material.icons.automirrored.rounded.QueueMusic
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import pl.radiodrive.app.data.PodcastEpisode
import pl.radiodrive.app.data.PodcastSubscription
import pl.radiodrive.app.ui.theme.AppShapes
import pl.radiodrive.app.util.plural

/** What can be done with the ticked episodes. */
class EpisodeSelectionActions(
    val clear: () -> Unit = {},
    val queue: () -> Unit = {},
    val pickLists: () -> Unit = {},
    val markPlayed: () -> Unit = {}
)

/** The card of an episode: a tap plays it, holding ticks it; once something is ticked, taps tick too. */
@Composable
internal fun EpisodeCard(
    model: PodcastTabModel,
    sub: PodcastSubscription,
    ep: PodcastEpisode,
    onPlay: () -> Unit,
    modifier: Modifier = Modifier,
    content: @Composable () -> Unit
) {
    val selecting = model.browse.selected.isNotEmpty()
    val ticked = ep.audioUrl in model.selectedUrls
    val select = { model.actions.select(sub, ep) }
    Surface(
        shape = AppShapes.medium,
        color = if (ticked) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceContainer,
        border = if (ticked) BorderStroke(2.dp, MaterialTheme.colorScheme.primary) else null,
        modifier = modifier
            .fillMaxWidth()
            .clip(AppShapes.medium)
            .combinedClickable(
                onClick = if (selecting) select else onPlay,
                onLongClick = select,
                onLongClickLabel = if (ticked) "Odznacz" else "Zaznacz"
            )
            .semantics { if (selecting) selected = ticked }
    ) {
        // the accent colours of a plain card would be lost on the colour of a ticked one
        val colors = MaterialTheme.colorScheme
        val onTicked = colors.copy(primary = colors.onPrimaryContainer, onSurface = colors.onPrimaryContainer, onSurfaceVariant = colors.onPrimaryContainer)
        MaterialTheme(colorScheme = if (ticked) onTicked else colors, content = content)
    }
}

/** In place of the tabs while episodes are ticked. */
@Composable
internal fun EpisodeSelectionBar(count: Int, actions: EpisodeSelectionActions, modifier: Modifier = Modifier) {
    Column(modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 6.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = actions.clear) { Icon(Icons.Rounded.Close, contentDescription = "Zakończ zaznaczanie") }
            Text(
                "Zaznaczono: ${plural(count, "odcinek", "odcinki", "odcinków")}",
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.Bold,
                modifier = Modifier.weight(1f).padding(start = 4.dp)
            )
        }
        Row(Modifier.fillMaxWidth()) {
            SelectionAction("Do posłuchania", Icons.AutoMirrored.Rounded.PlaylistAdd, actions.queue)
            SelectionAction("Do listy…", Icons.AutoMirrored.Rounded.QueueMusic, actions.pickLists)
            SelectionAction("Wysłuchane", Icons.Rounded.CheckCircle, actions.markPlayed)
        }
    }
}

@Composable
private fun RowScope.SelectionAction(label: String, icon: ImageVector, onClick: () -> Unit) {
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(2.dp),
        modifier = Modifier.weight(1f).clip(AppShapes.small).clickable(role = Role.Button, onClick = onClick).padding(vertical = 8.dp, horizontal = 4.dp)
    ) {
        Icon(icon, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
        val style = MaterialTheme.typography.labelLarge
        BasicText(
            label,
            style = style.copy(color = MaterialTheme.colorScheme.onSurface),
            maxLines = 1,
            autoSize = TextAutoSize.StepBased(minFontSize = 9.sp, maxFontSize = style.fontSize)
        )
    }
}
