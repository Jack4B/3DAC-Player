package pl.radiodrive.app.ui.screens

import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.drag
import androidx.compose.foundation.gestures.scrollBy
import androidx.compose.foundation.lazy.LazyListItemInfo
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.hapticfeedback.HapticFeedback
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.AwaitPointerEventScope
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.PointerInputChange
import androidx.compose.ui.input.pointer.changedToUp
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChange
import androidx.compose.ui.unit.dp

/**
 * Moving the episodes of "Do posłuchania" with a finger, inside the one list of the Podcasts tab.
 * The new order is shown at once and saved when the finger is lifted.
 */
class QueueDrag(private val list: LazyListState) {
    /** The order under the finger, and the saved one it was made from: used only as long as that is still the saved one. */
    private var order by mutableStateOf<List<String>>(emptyList())
    private var basedOn by mutableStateOf<List<String>>(emptyList())
    /** Address of the episode held now. */
    var held by mutableStateOf<String?>(null)
        private set
    private var startOffset = 0
    private var draggedPx by mutableFloatStateOf(0f)

    fun shown(saved: List<String>): List<String> = if (order.isNotEmpty() && saved == basedOn) order else saved

    /** How far the held row is drawn from its place in the list. */
    fun offsetOf(url: String): Float =
        if (url != held) 0f else itemOf(url)?.let { startOffset + draggedPx - it.offset } ?: 0f

    fun start(url: String, saved: List<String>) {
        val item = itemOf(url) ?: return
        order = shown(saved)
        basedOn = saved
        startOffset = item.offset
        draggedPx = 0f
        held = url
    }

    /** Lifted: the episode that now follows the held one (null at the end). */
    fun drop(): Pair<String, String?>? {
        val url = held ?: return null
        held = null
        return if (order == basedOn) null else url to order.getOrNull(order.indexOf(url) + 1)
    }

    fun cancel() {
        held = null
        order = emptyList()
    }

    fun dragBy(px: Float) {
        draggedPx += px
        trade()
    }

    private fun itemOf(url: String): LazyListItemInfo? = list.layoutInfo.visibleItemsInfo.firstOrNull { it.key == KEY + url }

    /** Changes places with the neighbour whose middle has been passed. */
    private fun trade() {
        val url = held ?: return
        val item = itemOf(url) ?: return
        val top = startOffset + draggedPx
        val bottom = top + item.size
        val at = order.indexOf(url)
        val above = order.getOrNull(at - 1)?.let(::itemOf)
        val below = order.getOrNull(at + 1)?.let(::itemOf)
        val to = when {
            above != null && top < above.offset + above.size / 2 -> at - 1
            below != null && bottom > below.offset + below.size / 2 -> at + 1
            else -> return
        }
        // the list holds on to its first row: moved away, it would take the whole list with it
        val first = list.firstVisibleItemIndex
        if (item.index == first || (if (to < at) above else below)?.index == first) {
            list.requestScrollToItem(first, list.firstVisibleItemScrollOffset)
        }
        order = order.toMutableList().apply { add(to, removeAt(at)) }
    }

    /** Held at the edge of the screen, the list goes on by itself. */
    suspend fun scrollAtEdges() {
        while (held != null) {
            withFrameNanos { }
            val item = held?.let(::itemOf) ?: continue
            val top = startOffset + draggedPx
            val info = list.layoutInfo
            val start = info.viewportStartOffset + info.beforeContentPadding
            val end = info.viewportEndOffset - info.afterContentPadding
            val beyond = when {
                top < start -> top - start
                top + item.size > end -> top + item.size - end
                else -> continue
            }
            val at = order.indexOf(held)
            // no further than the list of episodes goes
            if ((beyond < 0 && at == 0) || (beyond > 0 && at == order.lastIndex)) continue
            list.scrollBy((beyond / 8f).coerceIn(-MAX_STEP_PX, MAX_STEP_PX))
            trade()
        }
    }

    companion object {
        /** Keys of the rows in the list. */
        const val KEY = "q_"
        private const val MAX_STEP_PX = 24f
    }
}

@Composable
internal fun rememberQueueDrag(list: LazyListState): QueueDrag {
    val drag = remember(list) { QueueDrag(list) }
    LaunchedEffect(drag.held) { drag.scrollAtEdges() }
    return drag
}

/**
 * Drags the row of [url] after it has been held still: briefly on the handle at its end, longer anywhere else.
 * A finger that moves before that scrolls the list, also when it goes over the handle.
 */
internal fun Modifier.queueDrag(
    drag: QueueDrag,
    url: String,
    saved: List<String>,
    haptics: HapticFeedback,
    onPlace: (String, String?) -> Unit
): Modifier = pointerInput(drag, url, saved) {
    awaitEachGesture {
        // a touch that stops a moving list is taken already, and so is one on the row's own button
        val down = awaitFirstDown()
        val onHandle = down.position.x > size.width - HANDLE_WIDTH.toPx()
        if (!staysHeld(down, if (onHandle) HANDLE_HOLD_MS else maxOf(ROW_HOLD_MS, viewConfiguration.longPressTimeoutMillis))) return@awaitEachGesture
        haptics.performHapticFeedback(HapticFeedbackType.LongPress)
        drag.start(url, saved)
        val lifted = drag(down.id) {
            drag.dragBy(it.positionChange().y)
            it.consume()
        }
        if (lifted) {
            // letting go is not a click on the row
            currentEvent.changes.forEach { if (it.changedToUp()) it.consume() }
            drag.drop()?.let { (moved, before) -> onPlace(moved, before) }
        } else {
            drag.cancel()
        }
    }
}

/** The one finger that went [down] is still there after [holdMs], has not moved and scrolls nothing. */
private suspend fun AwaitPointerEventScope.staysHeld(down: PointerInputChange, holdMs: Long): Boolean {
    val stillPx = STILL.toPx()
    return withTimeoutOrNull(holdMs) {
        while (true) {
            val event = awaitPointerEvent(PointerEventPass.Final)
            val finger = event.changes.singleOrNull() ?: break
            // the touch itself is taken by the row, which can be clicked; a move is taken by the list
            val scrolls = finger.isConsumed && finger.previousPressed
            if (finger.id != down.id || !finger.pressed || scrolls || (finger.position - down.position).getDistance() > stillPx) break
        }
    } == null
}

/** The arrows at the end of a row. */
internal val HANDLE_WIDTH = 44.dp
/** A held finger trembles less than this; one that creeps further is about to scroll. */
private val STILL = 4.dp
/** Longer than a finger rests before it starts to scroll. */
private const val HANDLE_HOLD_MS = 300L
/** Anywhere else on the row: clearly on purpose. */
private const val ROW_HOLD_MS = 500L
