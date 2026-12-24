package pl.radiodrive.app.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.displayCutoutPadding
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.unit.dp
import dev.chrisbanes.haze.HazeState
import dev.chrisbanes.haze.hazeSource
import pl.radiodrive.app.data.RadioLibraryMatch
import pl.radiodrive.app.model.OfflineTrack
import pl.radiodrive.app.model.PlayerUiState
import pl.radiodrive.app.ui.components.CoverTheme
import pl.radiodrive.app.ui.components.UniversalHeroPlayerCard
import pl.radiodrive.app.ui.theme.AppShapes

/** "Start" on a phone held sideways: the player on the left, everything else on the right. */
@Composable
internal fun HomeLandscape(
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
    alarmRinging: Boolean,
    onSnoozeAlarm: () -> Unit,
    onStopAlarm: () -> Unit,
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
    hazeState: HazeState,
    listState: LazyListState,
    showRadioHistorySheetState: MutableState<Boolean>,
    /** The parts beside the player card. */
    sections: LazyListScope.() -> Unit
) {
    var showRadioHistorySheet by showRadioHistorySheetState
    // ==================== LANDSCAPE 2-PANE HOME DASHBOARD (NO CRAMPED TOP/BOTTOM BARS!) ====================
    Row(
        modifier = Modifier
            .fillMaxSize()
            .hazeSource(state = hazeState)
            .statusBarsPadding()
            .navigationBarsPadding()
            .displayCutoutPadding()
            .padding(start = 14.dp, end = 10.dp, top = 8.dp, bottom = 8.dp),
        horizontalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        Column(
            modifier = Modifier
                .weight(0.46f)
                .fillMaxHeight()
                .verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            if (alarmRinging) AlarmRingingCard(onSnoozeAlarm, onStopAlarm)
            if (!state.errorMessage.isNullOrBlank()) {
                Surface(
                    shape = AppShapes.medium,
                    color = MaterialTheme.colorScheme.error.copy(alpha = 0.14f),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(
                        text = state.errorMessage,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.error,
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp)
                    )
                }
            }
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
            if (radioLibraryMatch != null) {
                RadioToHiFiBridgeBanner(
                    match = radioLibraryMatch,
                    onPlayHiFi = { onPlayRadioLibraryMatch(radioLibraryMatch.track) }
                )
            }
            if (newVersion != null) NewVersionBar(newVersion, onOpen = onOpenUpdates, onHide = onHideNewVersion)
            if (showBatteryHint && !state.isBatteryUnrestricted) {
                BatteryHintBar(onClick = onOpenBatteryHelp, onHide = onHideBatteryHint)
            }
            if (showDeskHint) DeskHintBar(onOpen = onOpenDesk, onHide = onHideDeskHint)
        }

        LazyColumn(
            state = listState,
            modifier = Modifier
                .weight(0.54f)
                .fillMaxHeight(),
            contentPadding = PaddingValues(bottom = 12.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            sections()
        }
    }
}
