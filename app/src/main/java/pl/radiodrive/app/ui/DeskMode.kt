package pl.radiodrive.app.ui

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.BatteryManager
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalContext
import androidx.core.content.ContextCompat

/** "Na biurko": the clock and big buttons for a phone standing on its charger. */
object DeskMode {
    /** Without a touch for this long, a charging phone that plays switches to it. */
    const val IDLE_MS = 20_000L
    /** Paused for longer, the screen may go off. */
    const val SCREEN_ON_AFTER_PAUSE_MS = 10 * 60_000L

    /** Waiting to open on its own: [busy] = another screen or a dialog is in front, [closed] = closed by hand on this charger. */
    fun isWaiting(enabled: Boolean, charging: Boolean, playing: Boolean, busy: Boolean, closed: Boolean): Boolean =
        enabled && charging && playing && !busy && !closed

    /** Every minute everything moves a little (dp), so that a clock left on for hours does not burn into the screen. */
    fun shift(minuteOfDay: Int): Pair<Int, Int> = SHIFTS[Math.floorMod(minuteOfDay, SHIFTS.size)]

    private val SHIFTS = listOf(0 to 0, 5 to 3, 8 to -2, 4 to -6, -2 to -8, -7 to -4, -8 to 2, -4 to 7, 2 to 8)
}

data class PowerState(val charging: Boolean = false, val percent: Int = 0)

private fun powerOf(intent: Intent?): PowerState {
    if (intent == null) return PowerState()
    val level = intent.getIntExtra(BatteryManager.EXTRA_LEVEL, 0)
    val scale = intent.getIntExtra(BatteryManager.EXTRA_SCALE, 100).coerceAtLeast(1)
    // plugged in: a full battery is no longer "charging", but the phone still stands on the charger
    return PowerState(intent.getIntExtra(BatteryManager.EXTRA_PLUGGED, 0) != 0, level * 100 / scale)
}

@Composable
fun rememberPowerState(): State<PowerState> {
    val context = LocalContext.current.applicationContext
    val power = remember { mutableStateOf(PowerState()) }
    DisposableEffect(context) {
        val receiver = object : BroadcastReceiver() {
            override fun onReceive(context: Context, intent: Intent) { power.value = powerOf(intent) }
        }
        // sticky: the present state comes back at once
        power.value = powerOf(
            ContextCompat.registerReceiver(context, receiver, IntentFilter(Intent.ACTION_BATTERY_CHANGED), ContextCompat.RECEIVER_NOT_EXPORTED)
        )
        onDispose { context.unregisterReceiver(receiver) }
    }
    return power
}
