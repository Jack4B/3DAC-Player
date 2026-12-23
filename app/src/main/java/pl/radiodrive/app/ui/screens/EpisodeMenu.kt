package pl.radiodrive.app.ui.screens

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.PlaylistAdd
import androidx.compose.material.icons.automirrored.rounded.PlaylistAddCheck
import androidx.compose.material.icons.automirrored.rounded.QueueMusic
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Checklist
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.Podcasts
import androidx.compose.material.icons.rounded.RadioButtonUnchecked
import androidx.compose.material.icons.rounded.VisibilityOff
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import pl.radiodrive.app.data.PodcastCodec
import pl.radiodrive.app.data.PodcastEpisode
import pl.radiodrive.app.data.PodcastSubscription

/** The "⋮" of an episode, the same on every list: what it is about, own lists, played, skip, download, its podcast. */
@Composable
internal fun EpisodeMenuButton(
    sub: PodcastSubscription,
    ep: PodcastEpisode,
    stored: Long?,
    actions: PodcastActions,
    canDismiss: Boolean = false,
    canOpen: Boolean = true,
    /** For a row without its own button for "Do posłuchania". */
    onQueue: (() -> Unit)? = null,
    extra: @Composable (close: () -> Unit) -> Unit = {},
    lastLine: @Composable (close: () -> Unit) -> Unit = {}
) {
    var open by remember { mutableStateOf(false) }
    Box {
        IconButton(onClick = { open = true }, modifier = Modifier.size(ROW_BUTTON)) {
            Icon(Icons.Rounded.MoreVert, contentDescription = "Więcej: ${ep.title}", tint = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        EpisodeMenu(open, { open = false }, sub, ep, stored, actions, canDismiss, canOpen, onQueue, extra, lastLine)
    }
}

@Composable
internal fun EpisodeMenu(
    open: Boolean,
    onDismiss: () -> Unit,
    sub: PodcastSubscription,
    ep: PodcastEpisode,
    stored: Long?,
    actions: PodcastActions,
    /** It is among the new ones and can leave them. */
    canDismiss: Boolean = false,
    canOpen: Boolean = true,
    /** For a row without its own button for "Do posłuchania". */
    onQueue: (() -> Unit)? = null,
    extra: @Composable (close: () -> Unit) -> Unit = {},
    /** What takes it off the list it is on. */
    lastLine: @Composable (close: () -> Unit) -> Unit = {}
) {
    val url = ep.audioUrl
    val finished = stored == PodcastCodec.FINISHED
    DropdownMenu(expanded = open, onDismissRequest = onDismiss) {
        if (onQueue != null) MenuLine("Do posłuchania", Icons.AutoMirrored.Rounded.PlaylistAdd) { onDismiss(); onQueue() }
        EpisodeMenuItems(sub, ep, actions, onDismiss)
        extra(onDismiss)
        if (PodcastCodec.isHttpUrl(url)) MenuLine("Pobierz", Icons.Rounded.Download) { onDismiss(); actions.download(url) }
        MenuLine(if (finished) "Oznacz jako niewysłuchany" else "Oznacz jako wysłuchany", if (finished) Icons.Rounded.RadioButtonUnchecked else Icons.Rounded.CheckCircle) {
            onDismiss()
            // from the new ones it disappears, so that can be undone
            if (finished) actions.markPlayed(url, false) else actions.markPlayedMany(listOf(url))
        }
        MenuLine("Zaznacz kilka odcinków", Icons.Rounded.Checklist) { onDismiss(); actions.select(sub, ep) }
        if (canOpen) MenuLine("Otwórz podcast", Icons.Rounded.Podcasts) { onDismiss(); actions.open(sub) }
        if (canDismiss) MenuLine("Pomiń", Icons.Rounded.VisibilityOff) { onDismiss(); actions.dismissMany(listOf(url)) }
        lastLine(onDismiss)
    }
}

/** Takes an episode out of "W trakcie". */
@Composable
internal fun ForgetStartedLine(actions: PodcastActions, audioUrl: String, close: () -> Unit) =
    MenuLine("Usuń z „W trakcie”", Icons.Rounded.Close, removes = true) { close(); actions.forgetStarted(audioUrl) }

/** What every menu of an episode has first. */
@Composable
internal fun EpisodeMenuItems(sub: PodcastSubscription, ep: PodcastEpisode, actions: PodcastActions, close: () -> Unit) {
    MenuLine("Dodaj do listy…", Icons.AutoMirrored.Rounded.QueueMusic) { close(); actions.pickLists(sub, ep) }
    MenuLine("Opis odcinka", Icons.Rounded.Info) { close(); actions.showInfo(sub, ep) }
}

/** One tap puts the episode on "Do posłuchania", another takes it off. */
@Composable
internal fun QueueToggle(queued: Boolean, onToggle: () -> Unit) {
    IconButton(onClick = onToggle, modifier = Modifier.size(ROW_BUTTON)) {
        Icon(
            if (queued) Icons.AutoMirrored.Rounded.PlaylistAddCheck else Icons.AutoMirrored.Rounded.PlaylistAdd,
            contentDescription = if (queued) "Usuń z listy Do posłuchania" else "Dodaj do listy Do posłuchania",
            tint = if (queued) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
}

/** Buttons side by side at the end of a row: a little narrower than usual, so the title keeps its place. */
internal val ROW_BUTTON = DpSize(40.dp, 48.dp)
