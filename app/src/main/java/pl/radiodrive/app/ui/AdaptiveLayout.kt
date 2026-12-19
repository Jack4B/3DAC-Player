package pl.radiodrive.app.ui

import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/**
 * Window-size rules for the tablet / foldable layout (Material "expanded" width class).
 * Phones in landscape are wide but short, so a minimum height keeps them on the one-pane layout.
 */
fun isTwoPaneWindow(width: Dp, height: Dp): Boolean = width >= 840.dp && height >= 480.dp

/** The player pane takes ~42% of the window, never narrower than 380 dp nor wider than 560 dp. */
fun playerPaneWidth(windowWidth: Dp): Dp = (windowWidth * 0.42f).coerceIn(380.dp, 560.dp)
