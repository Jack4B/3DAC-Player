package pl.radiodrive.app.ui.components

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.draggable
import androidx.compose.foundation.gestures.rememberDraggableState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.unit.dp
import kotlin.math.abs
import kotlin.math.sign
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull

object CoverPagerMath {
    /** Moving the cover left ([offset] below 0) asks for the next one: 1; right for the previous: -1. */
    fun step(offset: Float, velocity: Float, page: Float, fastPx: Float): Int {
        if (page <= 0f || offset == 0f) return 0
        val far = abs(offset) >= page * 0.35f
        val flicked = abs(velocity) >= fastPx && sign(velocity) == sign(offset)
        // moved far, but thrown back at the end
        val returned = abs(velocity) >= fastPx && sign(velocity) != sign(offset)
        return if ((far && !returned) || flicked) (if (offset < 0f) 1 else -1) else 0
    }

    /** Where there is nothing to go to, the cover follows the finger less and less. */
    fun resisted(offset: Float, page: Float): Float = if (page <= 0f) 0f else offset * 0.35f / (1f + abs(offset) / page)
}

/**
 * The cover moves with the finger and its neighbour comes into view. [onStep] gets 1 (next) or -1;
 * the new cover stays in place until [itemKey] says that it is playing. Without a neighbour the
 * cover only gives a little, and [onStep] is called all the same when [stepWithoutNeighbour].
 */
@Composable
fun CoverPager(
    itemKey: Any?,
    hasPrevious: Boolean,
    hasNext: Boolean,
    onStep: (Int) -> Unit,
    modifier: Modifier = Modifier,
    stepWithoutNeighbour: Boolean = false,
    /** Neighbours stay inside the cover's own frame (something else is next to it). */
    clipToCover: Boolean = false,
    neighbour: @Composable (step: Int) -> Unit,
    cover: @Composable BoxScope.() -> Unit
) {
    val scope = rememberCoroutineScope()
    val haptics = LocalHapticFeedback.current
    val density = LocalDensity.current
    val gap = with(density) { 16.dp.toPx() }
    val fast = with(density) { 600.dp.toPx() }
    var page by remember { mutableFloatStateOf(0f) }
    var dragged by remember { mutableFloatStateOf(0f) }
    val offset = remember { Animatable(0f) }
    /** What was playing when the step was made: its cover is still to be replaced. */
    var leaving by remember { mutableStateOf<Any?>(null) }
    val currentKey by rememberUpdatedState(itemKey)
    val currentOnStep by rememberUpdatedState(onStep)
    val hasNeighbour = { step: Int -> if (step > 0) hasNext else hasPrevious }
    // the new item is here: it is the middle one now, wherever the old one had been moved to
    val shift = { if (leaving != null && leaving != itemKey) 0f else offset.value }

    Box(
        modifier
            .onSizeChanged { page = it.width + gap }
            .then(if (clipToCover) Modifier.clipToBounds() else Modifier)
            .draggable(
                state = rememberDraggableState { delta ->
                    val before = crossed(dragged, page)
                    dragged += delta
                    val step = if (dragged < 0f) 1 else -1
                    val now = crossed(dragged, page)
                    if (now != before && now && (hasNeighbour(step) || stepWithoutNeighbour)) haptics.performHapticFeedback(HapticFeedbackType.GestureThresholdActivate)
                    val shown = if (hasNeighbour(step)) dragged.coerceIn(-page, page) else CoverPagerMath.resisted(dragged, page)
                    scope.launch { offset.snapTo(shown) }
                },
                orientation = Orientation.Horizontal,
                enabled = leaving == null,
                onDragStarted = { dragged = offset.value },
                onDragStopped = { velocity ->
                    val step = CoverPagerMath.step(dragged, velocity, page, fast)
                    dragged = 0f
                    val settle = spring<Float>(dampingRatio = Spring.DampingRatioNoBouncy, stiffness = Spring.StiffnessMediumLow)
                    if (step != 0 && hasNeighbour(step)) scope.launch {
                        val old = currentKey
                        leaving = old ?: Unit
                        offset.animateTo(-step * page, settle, velocity)
                        currentOnStep(step)
                        val changed = withTimeoutOrNull(1_500) { snapshotFlow { currentKey }.first { it != old } } != null
                        // not changed (e.g. the list was replaced meanwhile): back to what really plays
                        if (changed) offset.snapTo(0f) else offset.animateTo(0f, settle)
                        leaving = null
                    } else {
                        if (step != 0 && stepWithoutNeighbour) currentOnStep(step)
                        scope.launch { offset.animateTo(0f, settle, velocity * 0.2f) }
                    }
                }
            )
    ) {
        listOf(-1, 1).forEach { step ->
            // composed all the time, so that the picture is ready before it is needed
            if (hasNeighbour(step)) Box(
                Modifier.fillMaxSize().graphicsLayer {
                    val x = shift()
                    alpha = if (x * step < 0f) 1f else 0f
                    translationX = x + step * page
                }
            ) { neighbour(step) }
        }
        Box(Modifier.fillMaxSize().graphicsLayer { translationX = shift() }, content = cover)
    }
}

private fun crossed(dragged: Float, page: Float) = page > 0f && abs(dragged) >= page * 0.35f
