package pl.radiodrive.app.ui

import androidx.compose.ui.unit.dp
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class AdaptiveLayoutTest {
    @Test
    fun onlyLargeWindowsGetTwoPanes() {
        assertFalse(isTwoPaneWindow(411.dp, 891.dp)) // phone portrait
        assertFalse(isTwoPaneWindow(891.dp, 411.dp)) // phone landscape
        assertTrue(isTwoPaneWindow(1280.dp, 800.dp)) // tablet landscape
        assertTrue(isTwoPaneWindow(841.dp, 673.dp)) // unfolded foldable
        assertFalse(isTwoPaneWindow(800.dp, 1280.dp)) // tablet portrait stays one pane
    }

    @Test
    fun playerPaneWidthIsClamped() {
        assertEquals(380.dp, playerPaneWidth(840.dp))
        assertEquals(504f, playerPaneWidth(1200.dp).value, 0.01f)
        assertEquals(560.dp, playerPaneWidth(2000.dp))
    }
}
