package pl.radiodrive.app.ui.components

import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.FilledTonalButton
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
import pl.radiodrive.app.ui.theme.AppShapes

/**
 * Pure helper for precision scrubbing calculations (unit-testable).
 */
internal object SeekBarMath {
    fun clampTarget(positionMs: Long, durationMs: Long): Long {
        val safeDur = durationMs.coerceAtLeast(0L)
        return positionMs.coerceIn(0L, safeDur)
    }

    fun applyNudge(currentMs: Long, deltaMs: Long, durationMs: Long): Long =
        clampTarget(currentMs + deltaMs, durationMs)
}

/**
 * Silky-smooth 120Hz seekbar with zero jump-back:
 * - Holds local drag position while the user's thumb is down (no player seek spam mid-drag).
 * - Commits ONE clean seekTo() on release and holds a brief settle window so stale
 *   500ms ExoPlayer ticks never bounce the thumb backwards.
 * - Updates H:MM:SS timestamps live at full frame rate during scrubbing.
 * - For long recordings (> 15 min), provides fine-precision nudge pills (-1m, -10s, +10s, +1m).
 */
@Composable
fun PrecisionSeekBar(
    positionMs: Long,
    durationMs: Long,
    onSeekCommitted: (Long) -> Unit,
    modifier: Modifier = Modifier,
    centerLabel: String? = null,
    showFineNudgeButtons: Boolean = false,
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

        // Precision micro-step buttons for long audiobooks (> 15 min) where 1px of slider = 1-3 min
        if (showFineNudgeButtons && durationMs >= 15L * 60_000L) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 6.dp),
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                val nudges = listOf(
                    -60_000L to "-1 min",
                    -10_000L to "-10 s",
                    10_000L to "+10 s",
                    60_000L to "+1 min"
                )
                nudges.forEach { (delta, label) ->
                    FilledTonalButton(
                        onClick = {
                            val next = SeekBarMath.applyNudge(displayedPosMs, delta, safeDuration)
                            dragPositionMs = next
                            settleLockUntilCommit = true
                            haptics.step()
                            onSeekCommitted(next)
                        },
                        contentPadding = PaddingValues(horizontal = 4.dp, vertical = 0.dp),
                        shape = AppShapes.small,
                        modifier = Modifier
                            .weight(1f)
                            .height(32.dp)
                    ) {
                        Text(label, style = MaterialTheme.typography.labelMedium, maxLines = 1)
                    }
                }
            }
        }
    }
}
