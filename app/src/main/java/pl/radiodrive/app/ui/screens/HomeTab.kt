package pl.radiodrive.app.ui.screens

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Podcasts
import androidx.compose.material.icons.rounded.Shield
import androidx.compose.material.icons.rounded.SystemUpdate
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import pl.radiodrive.app.data.RadioLibraryMatch
import pl.radiodrive.app.model.OfflineTrack
import pl.radiodrive.app.model.PlayerUiState
import pl.radiodrive.app.ui.components.CoverTheme
import pl.radiodrive.app.ui.components.UniversalHeroPlayerCard
import pl.radiodrive.app.ui.theme.AppShapes

/** The "Start" tab. */
internal fun LazyListScope.homeTabItems(
    state: PlayerUiState,
    onExpandUnifiedPlayer: () -> Unit,
    onOpenEqualizer: () -> Unit,
    onOpenLyrics: () -> Unit,
    onOpenCurrentAlbum: (() -> Unit)?,
    onQuickBookmark: () -> Unit,
    onOpenCurrentPodcast: (() -> Unit)?,
    onPlayRadioLibraryMatch: (OfflineTrack) -> Unit,
    onTogglePlayPause: () -> Unit,
    onSkipNext: () -> Unit,
    onSkipPrevious: () -> Unit,
    onSeekTo: (Long) -> Unit,
    onSeekDelta: (Long) -> Unit,
    onTriggerManualAdSkip: () -> Unit,
    onCancelAdSkip: () -> Unit,
    /** A version to install, until its bar is closed. */
    newVersion: String?,
    onOpenUpdates: () -> Unit,
    onHideNewVersion: () -> Unit,
    showBatteryHint: Boolean,
    onHideBatteryHint: () -> Unit,
    onOpenBatteryHelp: () -> Unit,
    showDeskHint: Boolean,
    onOpenDesk: () -> Unit,
    onHideDeskHint: () -> Unit,
    radioLibraryMatch: RadioLibraryMatch?,
    showRadioHistorySheetState: MutableState<Boolean>,
    /** The parts below the player card. */
    sections: LazyListScope.() -> Unit
) {
    var showRadioHistorySheet by showRadioHistorySheetState
    item(key = "universal_hero_player") {
        CoverTheme(state) { UniversalHeroPlayerCard(
            state = state,
            onExpandPlayer = onExpandUnifiedPlayer,
            onTogglePlayPause = onTogglePlayPause,
            onSkipPrevious = onSkipPrevious,
            onSkipNext = onSkipNext,
            onSeekTo = onSeekTo,
            onSeekDelta = onSeekDelta,
            onTriggerManualAdSkip = onTriggerManualAdSkip,
            onCancelAdSkip = onCancelAdSkip,
            onOpenEqualizer = onOpenEqualizer,
            onOpenLyrics = onOpenLyrics,
            onOpenCurrentAlbum = onOpenCurrentAlbum,
            onOpenRadioHistory = { showRadioHistorySheet = true },
            onQuickBookmark = onQuickBookmark,
            onOpenCurrentPodcast = onOpenCurrentPodcast
        ) }
    }

    if (newVersion != null) {
        item(key = "new_version") { NewVersionBar(newVersion, onOpen = onOpenUpdates, onHide = onHideNewVersion) }
    }

    if (showBatteryHint && !state.isBatteryUnrestricted) {
        item(key = "battery_banner") {
            BatteryHintBar(onClick = onOpenBatteryHelp, onHide = onHideBatteryHint)
        }
    }

    if (showDeskHint) {
        item(key = "desk_hint") { DeskHintBar(onOpen = onOpenDesk, onHide = onHideDeskHint) }
    }

    // Radar -> Offline Library Hi-Fi Bridge (1-tap jump from radio stream to your local FLAC/MP3!)
    if (radioLibraryMatch != null) {
        item(key = "home_radio_hifi_match") {
            RadioToHiFiBridgeBanner(
                match = radioLibraryMatch,
                onPlayHiFi = { onPlayRadioLibraryMatch(radioLibraryMatch.track) }
            )
        }
    }

    sections()
}

@Composable
internal fun HomeSectionHeader(
    title: String,
    actionLabel: String,
    onAction: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 2.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(text = title, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f).padding(end = 8.dp))
        Text(
            text = actionLabel,
            maxLines = 1,
            style = MaterialTheme.typography.labelLarge,
            color = MaterialTheme.colorScheme.primary,
            modifier = Modifier
                .clip(AppShapes.small)
                .clickable(onClick = onAction)
                .padding(horizontal = 6.dp, vertical = 2.dp)
        )
    }
}

@Composable
internal fun HomePodcastsCard(
    podcastCount: Int,
    onClick: () -> Unit
) {
    Surface(
        onClick = onClick,
        shape = AppShapes.large,
        color = MaterialTheme.colorScheme.surfaceContainer,
        modifier = Modifier.fillMaxWidth()
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Surface(
                shape = AppShapes.medium,
                color = MaterialTheme.colorScheme.primaryContainer,
                modifier = Modifier.size(44.dp)
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(
                        imageVector = Icons.Rounded.Podcasts,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onPrimaryContainer,
                        modifier = Modifier.size(24.dp)
                    )
                }
            }
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = if (podcastCount > 0) "Podcasty ($podcastCount)" else "Podcasty",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = if (podcastCount > 0) "Katalog, subskrypcje, RSS i linki YouTube"
                    else "Szukaj w katalogu, wklej RSS lub link YouTube",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            Surface(
                shape = AppShapes.small,
                color = MaterialTheme.colorScheme.primary.copy(alpha = 0.14f)
            ) {
                Text(
                    text = if (podcastCount > 0) "Otwórz" else "Dodaj",
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp)
                )
            }
        }
    }
}

/** One line about a version to install; closed, it comes back with the next version. */
@Composable
internal fun NewVersionBar(version: String, onOpen: () -> Unit, onHide: () -> Unit) {
    Surface(
        onClick = onOpen,
        shape = AppShapes.medium,
        color = MaterialTheme.colorScheme.primaryContainer,
        contentColor = MaterialTheme.colorScheme.onPrimaryContainer,
        modifier = Modifier.fillMaxWidth()
    ) {
        Row(
            modifier = Modifier.padding(start = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Icon(Icons.Rounded.SystemUpdate, contentDescription = null, modifier = Modifier.size(18.dp))
            Text("Jest nowa wersja $version", style = MaterialTheme.typography.labelMedium, modifier = Modifier.weight(1f))
            Text("Zobacz", style = MaterialTheme.typography.labelLarge)
            IconButton(onClick = onHide) {
                Icon(Icons.Rounded.Close, contentDescription = "Ukryj informację o nowej wersji", modifier = Modifier.size(18.dp))
            }
        }
    }
}

/** One line, and closed for good with the cross; the dot on the settings button stays. */
@Composable
internal fun BatteryHintBar(onClick: () -> Unit, onHide: () -> Unit) {
    Surface(
        onClick = onClick,
        shape = AppShapes.medium,
        color = MaterialTheme.colorScheme.tertiaryContainer.copy(alpha = 0.7f),
        contentColor = MaterialTheme.colorScheme.onTertiaryContainer,
        modifier = Modifier.fillMaxWidth()
    ) {
        Row(
            modifier = Modifier.padding(start = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Icon(Icons.Rounded.Shield, contentDescription = null, modifier = Modifier.size(18.dp))
            Text(
                text = "Telefon może przerywać granie w tle",
                style = MaterialTheme.typography.labelMedium,
                modifier = Modifier.weight(1f)
            )
            Text("Ustaw", style = MaterialTheme.typography.labelLarge)
            IconButton(onClick = onHide) {
                Icon(Icons.Rounded.Close, contentDescription = "Ukryj ostrzeżenie o baterii", modifier = Modifier.size(18.dp))
            }
        }
    }
}
