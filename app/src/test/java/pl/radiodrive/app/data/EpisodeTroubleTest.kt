package pl.radiodrive.app.data

import org.junit.Assert.assertEquals
import org.junit.Test
import pl.radiodrive.app.data.EpisodeTrouble.Action

class EpisodeTroubleTest {
    private fun decide(
        file: Boolean = true, online: Boolean = true, nearEnd: Boolean = false, played: Boolean = false,
        retried: Boolean = false, chosen: Boolean = false, canGoOn: Boolean = true, skipped: Int = 0
    ) = EpisodeTrouble.decide(file, online, nearEnd, played, retried, chosen, canGoOn, skipped)

    @Test
    fun aDeletedEpisodeOnTheListIsSkipped() {
        assertEquals(Action.SKIP, decide())
        assertEquals(Action.SKIP, decide(skipped = 2))
        assertEquals(Action.STOP, decide(skipped = 3))
        assertEquals(Action.STOP, decide(canGoOn = false))
    }

    @Test
    fun theOnePickedByHandIsNotReplaced() {
        assertEquals(Action.STOP, decide(chosen = true))
        // it did play and broke off: once more, then on
        assertEquals(Action.RETRY, decide(chosen = true, played = true))
        assertEquals(Action.SKIP, decide(chosen = true, played = true, retried = true))
    }

    @Test
    fun theLastSecondsAreNotPlayedAgain() {
        assertEquals(Action.MOVE_ON, decide(nearEnd = true, played = true))
        assertEquals(Action.STOP, decide(nearEnd = true, played = true, canGoOn = false))
    }

    @Test
    fun withoutInternetOrSoundNothingIsSkipped() {
        assertEquals(Action.STOP, decide(online = false))
        assertEquals(Action.STOP, decide(online = false, played = true))
        assertEquals(Action.STOP, decide(file = false))
    }
}
