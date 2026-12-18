package pl.radiodrive.app.ui.components

import kotlin.math.abs

enum class MiniPlayerSwipeAction {
    NONE,
    EXPAND_UP,
    NEXT_LEFT,
    PREVIOUS_RIGHT
}

/**
 * Pure physics & threshold calculations for Sonora touch gestures:
 * - Full-screen player swipe-down-to-collapse (distance + quick fling velocity)
 * - Mini-player swipe-up-to-expand & swipe-left/right track/station/chapter navigation
 */
object PlayerGestureMath {

    /**
     * Returns true when releasing a downward drag on the full-screen player should collapse it.
     * Supports both pulling past [collapseThresholdPx] and a quick downward flick.
     */
    fun shouldCollapseOnRelease(
        offsetY: Float,
        lastDeltaY: Float,
        collapseThresholdPx: Float,
        fastFlickDeltaPx: Float = 18f
    ): Boolean {
        if (collapseThresholdPx <= 0f || offsetY <= 0f) return false
        if (offsetY >= collapseThresholdPx) return true
        return offsetY >= collapseThresholdPx * 0.32f && lastDeltaY >= fastFlickDeltaPx
    }

    /**
     * Subtle scale-down (1.0 -> 0.94) as the user drags the full-screen player down.
     */
    fun computeCollapseScale(offsetY: Float, collapseThresholdPx: Float): Float {
        if (collapseThresholdPx <= 0f || offsetY <= 0f) return 1f
        val progress = (offsetY / (collapseThresholdPx * 2.2f)).coerceIn(0f, 1f)
        return 1f - (progress * 0.06f)
    }

    /**
     * Rounded top corners (0dp -> 28dp) while dragging the full-screen player downward.
     */
    fun computeCollapseCornerDp(offsetY: Float, collapseThresholdPx: Float): Float {
        if (collapseThresholdPx <= 0f || offsetY <= 0f) return 0f
        val progress = (offsetY / collapseThresholdPx).coerceIn(0f, 1f)
        return progress * 28f
    }

    /**
     * Dimmed scrim alpha (0.55 -> 0.0) behind the full-screen player as it slides down.
     */
    fun computeBackdropAlpha(offsetY: Float, collapseThresholdPx: Float): Float {
        if (collapseThresholdPx <= 0f || offsetY <= 0f) return 0.55f
        val progress = (offsetY / (collapseThresholdPx * 2.5f)).coerceIn(0f, 1f)
        return (0.55f * (1f - progress)).coerceIn(0f, 0.55f)
    }

    /**
     * Classifies a finished drag gesture on the docked FloatingGlassMiniPlayer.
     */
    fun resolveMiniPlayerSwipe(
        totalDragX: Float,
        totalDragY: Float,
        verticalThresholdPx: Float,
        horizontalThresholdPx: Float
    ): MiniPlayerSwipeAction {
        val absX = abs(totalDragX)
        val absY = abs(totalDragY)
        return when {
            absY > absX && totalDragY <= -verticalThresholdPx -> MiniPlayerSwipeAction.EXPAND_UP
            absX >= absY && totalDragX <= -horizontalThresholdPx -> MiniPlayerSwipeAction.NEXT_LEFT
            absX >= absY && totalDragX >= horizontalThresholdPx -> MiniPlayerSwipeAction.PREVIOUS_RIGHT
            else -> MiniPlayerSwipeAction.NONE
        }
    }
}
