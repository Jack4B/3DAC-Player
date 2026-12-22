package pl.radiodrive.app.ui

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import pl.radiodrive.app.alarm.AlarmConfig
import pl.radiodrive.app.data.DefaultStations
import pl.radiodrive.app.data.ExtrasSettings
import pl.radiodrive.app.model.PlaybackSource
import pl.radiodrive.app.model.PlayerUiState
import pl.radiodrive.app.ui.screens.deskLine
import pl.radiodrive.app.ui.screens.nextAlarmTime
import java.util.Calendar

class DeskModeTest {
    @Test
    fun opensOnlyOnTheChargerWhilePlayingAndLeftAlone() {
        fun waits(enabled: Boolean = true, charging: Boolean = true, playing: Boolean = true, busy: Boolean = false, closed: Boolean = false) =
            DeskMode.isWaiting(enabled, charging, playing, busy, closed)
        assertTrue(waits())
        assertFalse(waits(enabled = false))
        assertFalse(waits(charging = false))
        assertFalse(waits(playing = false))
        assertFalse(waits(busy = true))
        assertFalse(waits(closed = true))
    }

    @Test
    fun theClockMovesEveryMinuteButNotFar() {
        val day = (0 until 24 * 60).map(DeskMode::shift)
        day.zipWithNext().forEach { (a, b) -> assertTrue(a != b) }
        assertTrue(day.all { (x, y) -> x in -8..8 && y in -8..8 })
    }

    @Test
    fun showsAnAlarmOfTheNextDayOnly() {
        val now = Calendar.getInstance().apply { set(2026, Calendar.DECEMBER, 22, 22, 0, 0) }
        assertEquals("7:05", nextAlarmTime(AlarmConfig(enabled = true, hour = 7, minute = 5), now.timeInMillis))
        assertNull(nextAlarmTime(AlarmConfig(enabled = false, hour = 7, minute = 5), now.timeInMillis))
        // on Fridays only, and it is Tuesday
        assertNull(nextAlarmTime(AlarmConfig(enabled = true, hour = 7, minute = 5, days = setOf(Calendar.FRIDAY)), now.timeInMillis))
    }

    @Test
    fun aStationShowsWhatItPlaysNotItsCodec() {
        val station = DefaultStations.list.first()
        val radio = PlayerUiState(activeSource = PlaybackSource.RADIO, currentStation = station, isPlaying = true, liveSubtitle = station.subtitle)
        assertEquals("", deskLine(radio))
        assertEquals("Kult", deskLine(radio.copy(liveSubtitle = "Kult")))
        assertEquals("Brak sieci", deskLine(radio.copy(isPlaying = false, errorMessage = "Brak sieci")))
    }

    @Test
    fun settingsAreKept() {
        assertTrue(ExtrasSettings.decode("{}").musicBackground)
        val changed = ExtrasSettings(musicBackground = false, deskOnCharger = true, deskHintHidden = true)
        assertEquals(changed, ExtrasSettings.decode(changed.encode()))
    }
}
