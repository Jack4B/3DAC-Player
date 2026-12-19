package pl.radiodrive.app.audio

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import pl.radiodrive.app.model.PlaybackSource

class SessionButtonsTest {
    @Test
    fun speedCyclesAndWraps() {
        assertEquals(1.2f, SessionButtons.nextSpeed(1.0f), 0.001f)
        assertEquals(1.5f, SessionButtons.nextSpeed(1.3f), 0.001f)
        assertEquals(0.8f, SessionButtons.nextSpeed(2.0f), 0.001f)
        assertEquals(0.8f, SessionButtons.nextSpeed(2.5f), 0.001f)
    }

    @Test
    fun buttonsDependOnSource() {
        val book = SessionButtons.specs(SessionButtons.State(PlaybackSource.AUDIOBOOK)).map { it.action }
        assertEquals(listOf(SessionButtons.BACK_30, SessionButtons.FWD_30, SessionButtons.SPEED, SessionButtons.BOOKMARK), book)
        val music = SessionButtons.specs(SessionButtons.State(PlaybackSource.OFFLINE, favorite = true)).map { it.label }
        assertTrue(music.contains("Usuń z ulubionych"))
        val radio = SessionButtons.specs(SessionButtons.State(PlaybackSource.RADIO)).map { it.action }
        assertEquals(listOf(SessionButtons.SKIP_AD, SessionButtons.FAV_STATION), radio)
        val ad = SessionButtons.specs(SessionButtons.State(PlaybackSource.OFFLINE, adOverrideActive = true))
        assertEquals("Wróć do radia", ad.single().label)
    }
}
