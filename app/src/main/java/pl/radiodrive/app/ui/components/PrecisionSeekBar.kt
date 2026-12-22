package pl.radiodrive.app.ui.components

import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.delay
import pl.radiodrive.app.util.TimeFormatters

/**
 * Silky-smooth 120Hz seekbar with zero jump-back:
 * - Holds local drag position while the user's thumb is down (no player seek spam mid-drag).
 * - Commits ONE clean seekTo() on release and holds a brief settle window so stale
 *   500ms ExoPlayer ticks never bounce the thumb backwards.
 * - Updates H:MM:SS timestamps live at full frame rate during scrubbing.
 */
@Composable
fun PrecisionSeekBar(
    positionMs: Long,
    durationMs: Long,
    onSeekCommitted: (Long) -> Unit,
    modifier: Modifier = Modifier,
    centerLabel: String? = null,
    /** The played part waves while this is on. */
    isPlaying: Boolean = false
) {
    val safeDuration = durationMs.coerceAtLeast(1L)
    var isDragging by remember { mutableStateOf(false) }
    var dragPositionMs by remember { mutableLongStateOf(positionMs) }
    var settleLockUntilCommit by remember { mutableStateOf(false) }
    var showRemaining by remember { mutableStateOf(false) }
    val haptics = LocalHapticFeedback.current
    val interaction = remember { MutableInteractionSource() }
    val primary = MaterialTheme.colorScheme.primary
    val rest = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.18f)

    // Clear brief settle lock once player catches up (max 450ms)
    LaunchedEffect(settleLockUntilCommit, dragPositionMs) {
        if (settleLockUntilCommit) {
            delay(450L)
            settleLockUntilCommit = false
        }
    }

    val displayedPosMs = if (isDragging || settleLockUntilCommit) {
        dragPositionMs.coerceIn(0L, safeDuration)
    } else {
        positionMs.coerceIn(0L, safeDuration)
    }

    Column(modifier = modifier.fillMaxWidth()) {
        ValueSlider(
            value = displayedPosMs.toFloat(),
            onValueChange = { newVal ->
                isDragging = true
                dragPositionMs = newVal.toLong().coerceIn(0L, safeDuration)
            },
            onValueChangeFinished = {
                val target = dragPositionMs.coerceIn(0L, safeDuration)
                isDragging = false
                settleLockUntilCommit = true
                haptics.step()
                onSeekCommitted(target)
            },
            valueRange = 0f..safeDuration.toFloat(),
            interactionSource = interaction,
            thumb = {
                SliderDefaults.Thumb(interaction, colors = SliderDefaults.colors(thumbColor = primary), thumbSize = DpSize(4.dp, 26.dp))
            },
            track = {
                WavyTrack({ displayedPosMs / safeDuration.toFloat() }, waving = isPlaying && !isDragging, color = primary, rest = rest)
            },
            modifier = Modifier.fillMaxWidth()
        )

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 4.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = TimeFormatters.formatTimestamp(displayedPosMs),
                style = MaterialTheme.typography.labelLarge,
                color = if (isDragging) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface
            )

            if (!centerLabel.isNullOrBlank()) {
                Text(
                    text = if (isDragging) {
                        "-${TimeFormatters.formatTimestamp((safeDuration - displayedPosMs).coerceAtLeast(0L))}"
                    } else centerLabel,
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }

            Text(
                text = if (showRemaining) {
                    "-${TimeFormatters.formatTimestamp((safeDuration - displayedPosMs).coerceAtLeast(0L))}"
                } else {
                    TimeFormatters.formatTimestamp(safeDuration)
                },
                style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.onSurface,
                modifier = Modifier.clickable { showRemaining = !showRemaining }
            )
        }
    }
}
