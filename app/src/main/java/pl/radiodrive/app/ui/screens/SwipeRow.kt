package pl.radiodrive.app.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.PlaylistAdd
import androidx.compose.material.icons.automirrored.rounded.PlaylistPlay
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.SwipeToDismissBox
import androidx.compose.material3.SwipeToDismissBoxState
import androidx.compose.material3.SwipeToDismissBoxValue
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.launch
import pl.radiodrive.app.ui.theme.AppShapes

/** What moving a row sideways does. */
internal class SwipeAction(val label: String, val icon: ImageVector, val removes: Boolean = false, val run: () -> Unit)

/** To the right, the same on every list. */
internal fun swipePlayed(actions: PodcastActions, audioUrl: String) =
    SwipeAction("Wysłuchany", Icons.Rounded.CheckCircle) { actions.markPlayedMany(listOf(audioUrl)) }

/** To the left, wherever an episode can be taken off. */
internal fun swipeRemove(label: String, onRemove: () -> Unit) = SwipeAction(label, Icons.Rounded.Close, removes = true, run = onRemove)

/** The same as [SwipeRow] without swiping (TalkBack); belongs to what can be clicked in the row. */
internal fun swipeAccessibility(vararg swipes: SwipeAction): List<CustomAccessibilityAction> =
    swipes.map { s -> CustomAccessibilityAction(s.label) { s.run(); true } }

internal fun Modifier.swipeSemantics(vararg swipes: SwipeAction): Modifier = semantics { customActions = swipeAccessibility(*swipes) }

/** A row that can be moved sideways: [right] or [left] shows under it and happens when it is let go. */
@Composable
internal fun SwipeRow(
    enabled: Boolean,
    right: SwipeAction,
    left: SwipeAction,
    modifier: Modifier = Modifier,
    content: @Composable () -> Unit
) {
    val scope = rememberCoroutineScope()
    // not remembered with the list: a row brought back by "Cofnij" must not come back moved away
    val state = remember { SwipeToDismissBoxState(SwipeToDismissBoxValue.Settled) { width -> width * PART_OF_ROW } }
    val happened = remember { booleanArrayOf(false) }
    SwipeToDismissBox(
        state = state,
        gesturesEnabled = enabled,
        modifier = modifier,
        onDismiss = { value ->
            // called again when the list changes before the row is back in its place
            if (!happened[0] && value != SwipeToDismissBoxValue.Settled) {
                happened[0] = true
                if (value == SwipeToDismissBoxValue.StartToEnd) right.run() else left.run()
                scope.launch {
                    state.reset()
                    happened[0] = false
                }
            }
        },
        backgroundContent = {
            val toRight = state.dismissDirection == SwipeToDismissBoxValue.StartToEnd
            val action = if (toRight) right else left
            // at rest nothing may show through at the corners
            if (state.dismissDirection != SwipeToDismissBoxValue.Settled) {
                val colors = MaterialTheme.colorScheme
                Surface(
                    color = if (action.removes) colors.errorContainer else if (toRight) colors.tertiaryContainer else colors.primaryContainer,
                    contentColor = if (action.removes) colors.onErrorContainer else if (toRight) colors.onTertiaryContainer else colors.onPrimaryContainer,
                    shape = AppShapes.medium,
                    modifier = Modifier.fillMaxSize()
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = if (toRight) Arrangement.Start else Arrangement.End,
                        modifier = Modifier.padding(horizontal = 20.dp)
                    ) {
                        Icon(action.icon, contentDescription = null)
                        Spacer(Modifier.width(8.dp))
                        Text(action.label, style = MaterialTheme.typography.labelLarge)
                    }
                }
            }
        }
    ) { content() }
}

/**
 * A song of the library moved sideways joins the queue; nothing here ever deletes it.
 * [row] gets what belongs to the part that can be clicked.
 */
@Composable
internal fun TrackSwipe(onPlayNext: (() -> Unit)?, onAddToQueue: (() -> Unit)?, modifier: Modifier = Modifier, row: @Composable (Modifier) -> Unit) {
    if (onPlayNext == null || onAddToQueue == null) return row(modifier)
    val right = SwipeAction("Zagraj następne", Icons.AutoMirrored.Rounded.PlaylistPlay, run = onPlayNext)
    val left = SwipeAction("Dodaj do kolejki", Icons.AutoMirrored.Rounded.PlaylistAdd, run = onAddToQueue)
    SwipeRow(enabled = true, right = right, left = left, modifier = modifier) { row(Modifier.swipeSemantics(right, left)) }
}

@Composable
internal fun TrackSwipeHint() = SwipeHint("Przesuń utwór w prawo, aby zagrał następny, albo w lewo, aby dodać go do kolejki.")

/** What the swipes do, under the rows. */
@Composable
internal fun SwipeHint(text: String) {
    Text(text, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(horizontal = 4.dp))
}

/** How far a row has to go: a slip of the finger must not take anything away. */
private const val PART_OF_ROW = 0.4f
