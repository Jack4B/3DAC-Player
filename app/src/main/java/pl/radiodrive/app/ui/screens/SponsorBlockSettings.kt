package pl.radiodrive.app.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import pl.radiodrive.app.data.ExtrasSettings
import pl.radiodrive.app.data.SponsorBlock
import pl.radiodrive.app.ui.theme.AppShapes
import pl.radiodrive.app.util.plural

/** One line for the Settings hub card. */
internal fun sponsorBlockHubSubtitle(extras: ExtrasSettings): String {
    val kinds = extras.sponsorBlockCategories.size
    return if (extras.sponsorBlock && kinds > 0) "Pomija ${plural(kinds, "rodzaj", "rodzaje", "rodzajów")} wstawek w filmach" else "Wyłączony"
}

/** Settings → "SponsorBlock w YouTube". */
@Composable
internal fun SponsorBlockSettingsSection(extras: ExtrasSettings, actions: PodcastActions) {
    val chosen = extras.sponsorBlockCategories
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Surface(shape = AppShapes.medium, color = MaterialTheme.colorScheme.surfaceContainer, modifier = Modifier.fillMaxWidth()) {
            Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                SwitchRow(
                    title = "Pomijaj wstawki w filmach YouTube",
                    subtitle = "Fragmenty zaznaczone przez społeczność SponsorBlock. Nie każdy film je ma, a w nowych mogą pojawić się w trakcie słuchania.",
                    checked = extras.sponsorBlock,
                    onChange = { on ->
                        // the last kind switched off turned all of it off: start again from the usual ones
                        actions.setSponsorBlock(on, chosen.ifEmpty { SponsorBlock.DEFAULT_CATEGORIES.toList() })
                    }
                )
            }
        }
        if (extras.sponsorBlock) {
            Surface(shape = AppShapes.medium, color = MaterialTheme.colorScheme.surfaceContainer, modifier = Modifier.fillMaxWidth()) {
                Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("Co pomijać", style = MaterialTheme.typography.titleMedium)
                    SponsorBlock.Category.entries.forEach { kind ->
                        SwitchRow(kind.label, kind.about, checked = kind.key in chosen, onChange = { on ->
                            val next = if (on) chosen + kind.key else chosen - kind.key
                            actions.setSponsorBlock(next.isNotEmpty(), next)
                        })
                    }
                }
            }
        }
        Text(
            "Dane: sponsor.ajay.app (CC BY-NC-SA 4.0). Do serwisu trafia tylko ${SponsorBlock.PREFIX_LENGTH}-znakowy skrót identyfikatora filmu.",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(horizontal = 14.dp)
        )
    }
}
