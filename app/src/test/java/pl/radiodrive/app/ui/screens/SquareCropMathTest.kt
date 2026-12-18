package pl.radiodrive.app.ui.screens

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class SquareCropMathTest {

    @Test
    fun portraitBookCoverAllowsVerticalPanWithoutHorizontalBlackBarsAtScale1() {
        // Classic 2:3 book cover (400x600) in 300x300 square cropper
        val (maxX, maxY) = SquareCropMath.maxPanOffsets(
            bitmapWidth = 400,
            bitmapHeight = 600,
            viewportSize = 300,
            scale = 1f
        )
        assertEquals(0f, maxX, 0.01f)
        assertEquals(75f, maxY, 0.01f)

        // Centered crop at scale=1 selects full width and middle 400px height (top = 100/600)
        val center = SquareCropMath.computeCropRect(400, 600, 300, 1f, 0f, 0f)
        assertEquals(0f, center.left, 0.01f)
        assertEquals(1f, center.width, 0.01f)
        assertEquals(100f / 600f, center.top, 0.01f)
        assertEquals(400f / 600f, center.height, 0.01f)

        // Panning all the way down (positive offsetY) reveals the exact top of the book cover (top = 0)
        val topAligned = SquareCropMath.computeCropRect(400, 600, 300, 1f, 0f, 999f)
        assertEquals(0f, topAligned.top, 0.01f)
        assertTrue(topAligned.top + topAligned.height <= 1.001f)
    }

    @Test
    fun zoomedSquareImageCropsExactCenterHalfAtScale2() {
        val rect = SquareCropMath.computeCropRect(
            bitmapWidth = 800,
            bitmapHeight = 800,
            viewportSize = 400,
            scale = 2f,
            offsetX = 0f,
            offsetY = 0f
        )
        assertEquals(0.25f, rect.left, 0.01f)
        assertEquals(0.25f, rect.top, 0.01f)
        assertEquals(0.5f, rect.width, 0.01f)
        assertEquals(0.5f, rect.height, 0.01f)
    }
}
