package pl.radiodrive.app.ui.host

import android.os.SystemClock
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalWindowInfo
import kotlinx.coroutines.delay
import pl.radiodrive.app.ui.DeskMode

/** When the phone was last touched, for "Na biurko" that opens when it is left alone. */
internal class LastTouch {
    var ms = 0L
        private set

    fun now() {
        ms = SystemClock.elapsedRealtime()
    }
}

/** "Na biurko": opened by hand, or on its own on the charger. */
@Stable
internal class DeskState(shown: MutableState<Boolean>, openedByItself: MutableState<Boolean>, closedHere: MutableState<Boolean>) {
    var shown by shown
        private set
    private var openedByItself by openedByItself
    private var closedHere by closedHere
    /** It will open by itself soon, so the screen has to stay on. */
    var waits by mutableStateOf(false)
        private set
    /** Paused for ten minutes, the desk lets the screen go off. */
    private var screenOn by mutableStateOf(true)
    val keepsScreenOn get() = (shown && screenOn) || waits

    fun open() {
        shown = true
    }

    fun close(charging: Boolean) {
        shown = false
        openedByItself = false
        closedHere = charging
    }

    /** [busy]: something else is open; a dialog or a sheet is noticed here. */
    @Composable
    fun Watch(enabled: Boolean, charging: Boolean, playing: Boolean, busy: Boolean, touch: LastTouch) {
        val waiting = DeskMode.isWaiting(
            enabled = enabled, charging = charging, playing = playing,
            // a dialog or a sheet is a window of its own: this one has no focus then
            busy = shown || busy || !LocalWindowInfo.current.isWindowFocused,
            closed = closedHere
        )
        LaunchedEffect(waiting) {
            waits = waiting
            if (!waiting) return@LaunchedEffect
            touch.now()
            while (true) {
                val left = touch.ms + DeskMode.IDLE_MS - SystemClock.elapsedRealtime()
                if (left <= 0L) break
                delay(left)
            }
            openedByItself = true
            shown = true
        }
        LaunchedEffect(charging) {
            if (!charging) {
                // off the charger: what opened by itself goes by itself
                if (openedByItself) shown = false
                closedHere = false
            }
        }
        LaunchedEffect(shown, playing) {
            screenOn = true
            if (!playing) {
                delay(DeskMode.SCREEN_ON_AFTER_PAUSE_MS)
                screenOn = false
            }
        }
    }
}

@Composable
internal fun rememberDeskState(): DeskState {
    val shown = rememberSaveable { mutableStateOf(false) }
    val openedByItself = rememberSaveable { mutableStateOf(false) }
    val closedHere = rememberSaveable { mutableStateOf(false) }
    return remember(shown, openedByItself, closedHere) { DeskState(shown, openedByItself, closedHere) }
}
