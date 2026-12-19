package pl.radiodrive.app.widget

import org.junit.Assert.assertEquals
import org.junit.Test

class WidgetProgressTest {
    @Test
    fun progressIsRoundedToTwoPercentSteps() {
        assertEquals(-1, PlayerWidgetProvider.progressPermille(10_000L, 0L))
        assertEquals(0, PlayerWidgetProvider.progressPermille(0L, 100_000L))
        assertEquals(500, PlayerWidgetProvider.progressPermille(50_000L, 100_000L))
        assertEquals(500, PlayerWidgetProvider.progressPermille(51_900L, 100_000L))
        assertEquals(520, PlayerWidgetProvider.progressPermille(52_000L, 100_000L))
        assertEquals(1000, PlayerWidgetProvider.progressPermille(120_000L, 100_000L))
        assertEquals(0, PlayerWidgetProvider.progressPermille(-5L, 100_000L))
    }
}
