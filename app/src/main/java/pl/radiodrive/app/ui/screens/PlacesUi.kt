package pl.radiodrive.app.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Bedtime
import androidx.compose.material.icons.automirrored.rounded.Undo
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import pl.radiodrive.app.data.AsleepPlace
import pl.radiodrive.app.data.ListeningStats
import pl.radiodrive.app.data.Place
import pl.radiodrive.app.ui.components.rememberExpandedSheetState
import pl.radiodrive.app.ui.theme.AppShapes
import pl.radiodrive.app.util.TimeFormatters

/** After a long jump: back to where it started. */
@Composable
internal fun JumpBackPill(place: Place, onClick: () -> Unit, modifier: Modifier = Modifier) {
    Surface(onClick = onClick, shape = AppShapes.pill, color = MaterialTheme.colorScheme.secondaryContainer, modifier = modifier) {
        Row(
            modifier = Modifier.padding(horizontal = 14.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Icon(Icons.AutoMirrored.Rounded.Undo, contentDescription = null, tint = MaterialTheme.colorScheme.onSecondaryContainer, modifier = Modifier.size(18.dp))
            Text(
                if (place.chapter.isBlank()) "Wróć do ${place.label}" else "Wróć: ${place.label}",
                style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.onSecondaryContainer,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

/** Places of what plays now that a jump or falling asleep left behind. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun PlacesSheet(places: List<Place>, onGo: (Place) -> Unit, onDismiss: () -> Unit) {
    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = rememberExpandedSheetState()) {
        PlacesList(places, onGo)
    }
}

@Composable
internal fun PlacesList(places: List<Place>, onGo: (Place) -> Unit) {
    Column(
        modifier = Modifier.fillMaxWidth().navigationBarsPadding().padding(horizontal = 18.dp).padding(bottom = 16.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Text("Poprzednie miejsca", style = MaterialTheme.typography.titleLarge)
        Text(
            "Zapisują się same przy dużym skoku. Dotknij, aby tam wrócić.",
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        LazyColumn(verticalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.fillMaxWidth().heightIn(max = 440.dp)) {
            items(places, key = { "${it.atMs}|${it.wholeMs}" }) { place ->
                Surface(
                    onClick = { onGo(place) },
                    shape = AppShapes.medium,
                    color = MaterialTheme.colorScheme.surfaceContainerLow,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(Modifier.padding(horizontal = 14.dp, vertical = 11.dp)) {
                        Text(place.label, style = MaterialTheme.typography.titleMedium, maxLines = 2, overflow = TextOverflow.Ellipsis)
                        Text(whenPl(place.atMs), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
            }
        }
    }
}

/** Asked once after a night: the phone was last touched long before the sound went out. */
@Composable
internal fun AsleepDialog(found: AsleepPlace, onGoBack: () -> Unit, onStay: () -> Unit) {
    AlertDialog(
        onDismissRequest = onStay,
        icon = { Icon(Icons.Rounded.Bedtime, contentDescription = null) },
        title = { Text("Wrócić do miejsca sprzed snu?") },
        text = { Text(asleepText(found)) },
        confirmButton = { Button(onClick = onGoBack) { Text("Wróć do ${TimeFormatters.formatTimestamp(found.place.positionMs)}") } },
        dismissButton = { TextButton(onClick = onStay) { Text("Zostań tu") } }
    )
}

internal fun asleepText(found: AsleepPlace): String =
    "Ostatni ruch przy telefonie był o ${timeOf(found.touchedAtMs)}. Grało wtedy „${found.place.title}” (${found.place.label}), " +
        "a potem jeszcze ${ListeningStats.fmt(found.heardMs)}."

private fun timeOf(atMs: Long): String = SimpleDateFormat("HH:mm", Locale.forLanguageTag("pl")).format(Date(atMs))

private fun whenPl(atMs: Long): String = SimpleDateFormat("d MMMM, HH:mm", Locale.forLanguageTag("pl")).format(Date(atMs))
