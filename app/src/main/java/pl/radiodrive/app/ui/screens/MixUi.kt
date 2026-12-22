package pl.radiodrive.app.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Bolt
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import pl.radiodrive.app.model.OfflineTrack
import pl.radiodrive.app.ui.theme.AppShapes

/** Starts "Miks" from one song (the menu of a song); null when there is no library. */
val LocalMixFromTrack = staticCompositionLocalOf<((OfflineTrack) -> Unit)?> { null }

/** One tap: a queue of the user's own music, put together from what they listen to. */
@Composable
internal fun MixCard(onPlay: () -> Unit, modifier: Modifier = Modifier) {
    Surface(
        onClick = onPlay,
        shape = AppShapes.large,
        color = MaterialTheme.colorScheme.secondaryContainer,
        contentColor = MaterialTheme.colorScheme.onSecondaryContainer,
        modifier = modifier.fillMaxWidth()
    ) {
        Row(
            Modifier.padding(horizontal = 16.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            Icon(Icons.Rounded.AutoAwesome, contentDescription = null, modifier = Modifier.size(26.dp))
            Column(Modifier.weight(1f)) {
                Text("Miks", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                Text("Ułożony z tego, czego słuchasz", style = MaterialTheme.typography.bodyMedium)
            }
            Icon(Icons.Rounded.PlayArrow, contentDescription = "Zagraj miks", modifier = Modifier.size(30.dp))
        }
    }
}

/** On the start screen of a charging phone, until it is closed for good. */
@Composable
internal fun DeskHintBar(onOpen: () -> Unit, onHide: () -> Unit) {
    Surface(
        onClick = onOpen,
        shape = AppShapes.medium,
        color = MaterialTheme.colorScheme.surfaceContainerHigh,
        modifier = Modifier.fillMaxWidth()
    ) {
        Row(Modifier.padding(start = 12.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Icon(Icons.Rounded.Bolt, contentDescription = null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(18.dp))
            Text("Telefon się ładuje: zegar i duże przyciski", style = MaterialTheme.typography.labelMedium, modifier = Modifier.weight(1f))
            Text("Na biurko", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary)
            IconButton(onClick = onHide) { Icon(Icons.Rounded.Close, contentDescription = "Ukryj podpowiedź „Na biurko”", modifier = Modifier.size(18.dp)) }
        }
    }
}
