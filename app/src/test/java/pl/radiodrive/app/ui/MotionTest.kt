package pl.radiodrive.app.ui

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import pl.radiodrive.app.data.DefaultStations
import pl.radiodrive.app.data.ExtrasSettings
import pl.radiodrive.app.model.OfflineTrack
import pl.radiodrive.app.model.PlaybackSource
import pl.radiodrive.app.model.PlayerUiState
import pl.radiodrive.app.model.RadioStation
import pl.radiodrive.app.ui.components.CoverPagerMath
import pl.radiodrive.app.ui.components.HeroFrame
import pl.radiodrive.app.ui.components.HeroMath
import pl.radiodrive.app.ui.components.on
import pl.radiodrive.app.ui.screens.coverNeighbours
import pl.radiodrive.app.util.stableKeys

class MotionTest {
    private val tile = Rect(20f, 900f, 66f, 946f)
    private val open = Rect(100f, 200f, 560f, 660f)

    /** What the clipped, scaled and moved cover takes up on the screen. */
    private fun HeroFrame.onScreen(to: Rect) = Rect(
        to.topLeft + translation + clip.topLeft * scale, Size(clip.width * scale, clip.height * scale)
    )

    private fun assertRect(expected: Rect, actual: Rect) {
        listOf(expected.left to actual.left, expected.top to actual.top, expected.right to actual.right, expected.bottom to actual.bottom)
            .forEach { (e, a) -> assertEquals("$expected / $actual", e, a, 0.05f) }
    }

    @Test
    fun aCoverTravelsFromTheTileToItsPlace() {
        assertRect(tile, HeroMath.cover(tile, open, 0f, 10f, 24f).onScreen(open))
        assertRect(open, HeroMath.cover(tile, open, 1f, 10f, 24f).onScreen(open))
        assertRect(Rect(60f, 550f, 313f, 803f), HeroMath.cover(tile, open, 0.5f, 10f, 24f).onScreen(open))
        // the corners are as round on the screen as asked, whatever the scale
        val start = HeroMath.cover(tile, open, 0f, 10f, 24f)
        assertEquals(10f, start.radius * start.scale, 0.01f)
        assertEquals(24f, HeroMath.cover(tile, open, 1f, 10f, 24f).radius, 0.01f)
    }

    @Test
    fun aWideCoverStartsAsTheMiddleOfItself() {
        val wide = Rect(0f, 100f, 640f, 460f)
        val frame = HeroMath.cover(tile, wide, 0f, 0f, 0f)
        assertRect(tile, frame.onScreen(wide))
        assertEquals(wide.height, frame.clip.height, 0.05f)
        assertEquals(wide.width / 2f, frame.clip.center.x, 0.05f)
    }

    @Test
    fun theScreenGrowsOutOfTheTile() {
        val screen = Size(600f, 1200f)
        val start = HeroMath.window(tile, screen, 0f, 12f)
        assertRect(tile, Rect(start.left, start.top, start.right, start.bottom))
        assertEquals(12f, start.topLeftCornerRadius.x, 0f)
        val end = HeroMath.window(tile, screen, 1f, 12f)
        assertRect(Rect(Offset.Zero, screen), Rect(end.left, end.top, end.right, end.bottom))
        assertEquals(0f, end.topLeftCornerRadius.x, 0f)
    }

    @Test
    fun aTileScrolledAwayIsNoPlaceToComeFrom() {
        val area = Rect(0f, 0f, 600f, 1200f)
        assertTrue(HeroMath.isOnScreen(tile, area))
        assertTrue(HeroMath.isOnScreen(Rect(0f, -40f, 100f, 60f), area))
        assertFalse(HeroMath.isOnScreen(Rect(0f, -60f, 100f, 40f), area))
        assertFalse(HeroMath.isOnScreen(Rect(0f, 1300f, 100f, 1400f), area))
        assertFalse(HeroMath.isOnScreen(Rect(0f, 0f, 0f, 0f), area))
    }

    @Test
    fun fadesOnlyInItsPartOfTheWay() {
        assertEquals(listOf(0f, 0f, 0.5f, 1f, 1f), listOf(0f, 0.25f, 0.5f, 0.75f, 1f).map { HeroMath.fade(it, 0.25f, 0.75f) })
    }

    @Test
    fun aCoverMovedFarOrFlickedChangesTheSong() {
        fun step(offset: Float, velocity: Float = 0f) = CoverPagerMath.step(offset, velocity, page = 400f, fastPx = 600f)
        assertEquals(1, step(-150f))
        assertEquals(-1, step(150f))
        assertEquals(0, step(-120f))
        assertEquals(1, step(-30f, -900f))
        assertEquals(-1, step(30f, 900f))
        // thrown back at the end: changed their mind
        assertEquals(0, step(-300f, 900f))
        assertEquals(0, step(0f, 900f))
        assertEquals(0, CoverPagerMath.step(-150f, 0f, page = 0f, fastPx = 600f))
    }

    @Test
    fun withoutANeighbourTheCoverGivesOnlyALittle() {
        val near = CoverPagerMath.resisted(-100f, 400f)
        val far = CoverPagerMath.resisted(-1_000f, 400f)
        assertTrue("$near $far", near < 0f && far < near && far > -140f)
        assertEquals(0f, CoverPagerMath.resisted(50f, 0f), 0f)
    }

    private fun track(n: Int) = OfflineTrack(uriString = "u$n", title = "t$n", artist = "", folderUriString = "f", folderName = "F", artworkPath = "a$n")

    @Test
    fun theNeighboursFollowTheShuffledOrder() {
        val state = PlayerUiState(
            activeSource = PlaybackSource.OFFLINE, currentQueueTracks = List(4, ::track), currentQueueIndex = 1,
            nextQueueIndex = 3, previousQueueIndex = 0
        )
        assertEquals("a0" to "a3", coverNeighbours(state).let { it.first?.artwork to it.second?.artwork })
        assertEquals(null to null, coverNeighbours(state.copy(nextQueueIndex = -1, previousQueueIndex = -1)))
        assertEquals(null to null, coverNeighbours(state.copy(activeSource = PlaybackSource.AUDIOBOOK)))
    }

    @Test
    fun stationsGoRoundTheEndsOfTheList() {
        val stations = DefaultStations.list.take(3)
        val state = PlayerUiState(activeSource = PlaybackSource.RADIO, stations = stations, currentStation = stations[0])
        assertEquals(stations[2].code to stations[1].code, coverNeighbours(state).let { it.first?.label to it.second?.label })
        assertEquals(null to null, coverNeighbours(state.copy(stations = stations.take(1))))
        // playing something that is no longer on the list
        assertNull(coverNeighbours(state.copy(stations = stations.drop(1))).second)
    }

    @Test
    fun keysStayWithTheirItems() {
        val before = listOf("a", "b", "a", "c").stableKeys("q_") { it }
        assertEquals(listOf("q_a", "q_b", "q_a#2", "q_c"), before)
        assertEquals(before.toSet(), listOf("c", "a", "b", "a").stableKeys("q_") { it }.toSet())
        assertEquals(emptyList<String>(), emptyList<String>().stableKeys { it })
    }

    @Test
    fun olderPhonesGetTheVibrationTheyKnow() {
        assertEquals(HapticFeedbackType.ToggleOn, HapticFeedbackType.ToggleOn.on(34))
        assertEquals(HapticFeedbackType.ContextClick, HapticFeedbackType.SegmentTick.on(33))
        assertEquals(HapticFeedbackType.LongPress, HapticFeedbackType.LongPress.on(26))
    }

    @Test
    fun vibrationsAreOnUnlessSwitchedOff() {
        assertTrue(ExtrasSettings.decode("{}").haptics)
        assertFalse(ExtrasSettings.decode(ExtrasSettings(haptics = false).encode()).haptics)
    }
}
