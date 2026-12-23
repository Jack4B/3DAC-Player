package pl.radiodrive.app.ui.screens

import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectDragGesturesAfterLongPress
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
import androidx.compose.ui.input.pointer.pointerInput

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

/** Drags the row of [url]: from its handle at once, from the rest of the row after a long press. */
internal fun Modifier.queueDrag(
    drag: QueueDrag,
    url: String,
    saved: List<String>,
    afterLongPress: Boolean,
    haptics: HapticFeedback,
    onPlace: (String, String?) -> Unit
): Modifier = pointerInput(drag, url, saved) {
    val start = {
        haptics.performHapticFeedback(HapticFeedbackType.LongPress)
        drag.start(url, saved)
    }
    val end = { drag.drop()?.let { (moved, before) -> onPlace(moved, before) } ?: Unit }
    if (afterLongPress) {
        detectDragGesturesAfterLongPress(onDragStart = { start() }, onDragEnd = end, onDragCancel = drag::cancel) { change, by ->
            change.consume()
            drag.dragBy(by.y)
        }
    } else {
        detectDragGestures(onDragStart = { start() }, onDragEnd = end, onDragCancel = drag::cancel) { change, by ->
            change.consume()
            drag.dragBy(by.y)
        }
    }
}
