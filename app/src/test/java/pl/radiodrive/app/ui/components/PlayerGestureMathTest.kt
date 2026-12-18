package pl.radiodrive.app.ui.components

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class PlayerGestureMathTest {

    @Test
    fun swipeDownCollapsesOnDistanceThresholdOrFastFlick() {
        val threshold = 300f
        assertFalse(PlayerGestureMath.shouldCollapseOnRelease(0f, 0f, threshold))
        assertFalse(PlayerGestureMath.shouldCollapseOnRelease(80f, 4f, threshold))
        assertTrue(PlayerGestureMath.shouldCollapseOnRelease(310f, 0f, threshold))
        assertTrue(PlayerGestureMath.shouldCollapseOnRelease(110f, 22f, threshold, fastFlickDeltaPx = 18f))
        assertFalse(PlayerGestureMath.shouldCollapseOnRelease(50f, 25f, threshold, fastFlickDeltaPx = 18f))
    }

    @Test
    fun collapseVisualPhysicsStayWithinExpectedBounds() {
        val threshold = 300f
        assertEquals(1f, PlayerGestureMath.computeCollapseScale(0f, threshold), 0.0001f)
        assertTrue(PlayerGestureMath.computeCollapseScale(300f, threshold) in 0.94f..0.99f)
        assertEquals(0.94f, PlayerGestureMath.computeCollapseScale(1200f, threshold), 0.001f)

        assertEquals(0f, PlayerGestureMath.computeCollapseCornerDp(0f, threshold), 0.0001f)
        assertEquals(14f, PlayerGestureMath.computeCollapseCornerDp(150f, threshold), 0.01f)
        assertEquals(28f, PlayerGestureMath.computeCollapseCornerDp(500f, threshold), 0.01f)

        assertEquals(0.55f, PlayerGestureMath.computeBackdropAlpha(0f, threshold), 0.0001f)
        assertTrue(PlayerGestureMath.computeBackdropAlpha(300f, threshold) < 0.55f)
        assertEquals(0f, PlayerGestureMath.computeBackdropAlpha(1500f, threshold), 0.0001f)
    }

    @Test
    fun miniPlayerSwipeClassifiesExpandNextPreviousAndSmallJitters() {
        assertEquals(
            MiniPlayerSwipeAction.EXPAND_UP,
            PlayerGestureMath.resolveMiniPlayerSwipe(totalDragX = 12f, totalDragY = -120f, verticalThresholdPx = 100f, horizontalThresholdPx = 140f)
        )
        assertEquals(
            MiniPlayerSwipeAction.NEXT_LEFT,
            PlayerGestureMath.resolveMiniPlayerSwipe(totalDragX = -160f, totalDragY = -20f, verticalThresholdPx = 100f, horizontalThresholdPx = 140f)
        )
        assertEquals(
            MiniPlayerSwipeAction.PREVIOUS_RIGHT,
            PlayerGestureMath.resolveMiniPlayerSwipe(totalDragX = 175f, totalDragY = 15f, verticalThresholdPx = 100f, horizontalThresholdPx = 140f)
        )
        assertEquals(
            MiniPlayerSwipeAction.NONE,
            PlayerGestureMath.resolveMiniPlayerSwipe(totalDragX = 35f, totalDragY = -25f, verticalThresholdPx = 100f, horizontalThresholdPx = 140f)
        )
    }
}
