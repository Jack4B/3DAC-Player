package pl.radiodrive.app.ui.components

import androidx.activity.BackEventCompat
import androidx.activity.compose.PredictiveBackHandler
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.unit.dp
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import kotlin.coroutines.cancellation.CancellationException
import kotlinx.coroutines.launch
import pl.radiodrive.app.ui.theme.AppShapes

/** How far the back gesture has gone: 0 = not started, 1 = as far as it goes. */
@Stable
class BackPreview {
    internal val amount = Animatable(0f)
    internal var fromLeft by mutableStateOf(true)
}

/**
 * The system's back gesture. While the finger moves, [backPreview] makes the screen smaller so that the
 * one behind shows; letting go calls [onBack], going back to the edge cancels. Phones older than
 * Android 14, and the back button, have no "while": they go straight to [onBack].
 */
@Composable
fun rememberBackPreview(enabled: Boolean, onBack: () -> Unit): BackPreview {
    val preview = remember { BackPreview() }
    val scope = rememberCoroutineScope()
    PredictiveBackHandler(enabled) { events ->
        try {
            events.collect {
                preview.fromLeft = it.swipeEdge != BackEventCompat.EDGE_RIGHT
                preview.amount.snapTo(it.progress.coerceIn(0f, 1f))
            }
            onBack()
            scope.launch { preview.amount.animateTo(0f, tween(260)) }
        } catch (e: CancellationException) {
            scope.launch { preview.amount.animateTo(0f, tween(180)) }
            throw e
        }
    }
    return preview
}

/** A screen over the others that comes and goes softly; the back gesture closes it. */
@Composable
fun FadeLayer(visible: Boolean, onBack: () -> Unit, content: @Composable () -> Unit) {
    AnimatedVisibility(visible = visible, enter = fadeIn(tween(220)), exit = fadeOut(tween(180))) {
        val back = rememberBackPreview(enabled = visible, onBack = onBack)
        Box(Modifier.fillMaxSize().backPreview(back)) { content() }
    }
}

/** [open] is 1 for an open screen; as it closes on its own way, the preview gives in. */
fun Modifier.backPreview(preview: BackPreview, open: State<Float>? = null): Modifier = graphicsLayer {
    val amount = preview.amount.value * (open?.value ?: 1f)
    if (amount > 0f) {
        val scale = 1f - 0.12f * amount
        scaleX = scale
        scaleY = scale
        // towards the edge opposite the finger, leaving 8 dp
        val room = (size.width * (1f - scale) / 2f - 8.dp.toPx() * amount).coerceAtLeast(0f)
        translationX = if (preview.fromLeft) room else -room
        clip = true
        shape = AppShapes.extraLarge
    }
}
