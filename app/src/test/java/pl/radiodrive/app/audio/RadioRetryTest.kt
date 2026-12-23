package pl.radiodrive.app.audio

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import pl.radiodrive.app.audio.RadioRetry.Step
import pl.radiodrive.app.model.RadioStation

class RadioRetryTest {
    private val retry = RadioRetry()
    private val station = RadioStation(id = "a", code = "A", name = "Radio A", streamUrl = "http://a", subtitle = "Dobra muzyka")
    private val withSpare = station.copy(id = "b", backupStreamUrl = "http://b2")

    @Test
    fun stationThatNeverPlayedGoesThroughAllConnections() {
        retry.starting(byHand = true)
        assertEquals(Step.SPARE_STREAM, retry.next(withSpare, online = true))
        assertEquals(Step.PLAIN_CONNECTION, retry.next(withSpare, online = true))
        assertTrue(retry.usesPlainConnection(withSpare))
        assertFalse(retry.onSpareStream)
    }

    @Test
    fun droppedNetworkDoesNotCostAStationItsRewinding() {
        retry.starting(byHand = true)
        retry.playing(station)
        assertEquals(Step.WHEN_ONLINE, retry.next(station, online = false))
        assertEquals(Step.AGAIN, retry.next(station, online = true))
        assertEquals(Step.AGAIN, retry.next(station, online = true, silent = true))
        assertFalse(retry.usesPlainConnection(station))
    }

    @Test
    fun noNetworkIsNotTheStationsFault() {
        retry.starting(byHand = true)
        repeat(20) { assertEquals(Step.WHEN_ONLINE, retry.next(withSpare, online = false)) }
        assertFalse(retry.usesPlainConnection(withSpare))
        assertEquals(Step.SPARE_STREAM, retry.next(withSpare, online = true))
    }

    @Test
    fun triesLessAndLessOftenAndThenGivesUp() {
        retry.starting(byHand = true)
        retry.playing(station)
        val waits = List(6) {
            assertEquals(Step.AGAIN, retry.next(station, online = true))
            retry.starting(byHand = false)
            retry.delayMs
        }
        assertEquals(listOf(2_000L, 4_000L, 8_000L, 16_000L, 16_000L, 16_000L), waits)
        assertEquals(Step.GIVE_UP, retry.next(station, online = true))
        // chosen again: all the tries are back
        retry.starting(byHand = true)
        assertEquals(Step.AGAIN, retry.next(station, online = true))
        assertEquals(2_000L, retry.delayMs)
    }

    @Test
    fun silentStationIsNotTriedForever() {
        retry.starting(byHand = true)
        assertEquals(Step.PLAIN_CONNECTION, retry.next(station, online = true, silent = true))
        assertEquals(Step.GIVE_UP, retry.next(station, online = true, silent = true))
    }

    @Test
    fun songIsNotTheStationsNameOrDescription() {
        assertEquals("Dżem · Wehikuł czasu", RadioSong.playing(station, "Radio A", "Dżem · Wehikuł czasu"))
        assertNull(RadioSong.playing(station, "Radio A", "Dobra muzyka"))
        assertNull(RadioSong.playing(station, "Radio A", ""))
        assertNull(RadioSong.playing(null, "", ""))
    }
}
