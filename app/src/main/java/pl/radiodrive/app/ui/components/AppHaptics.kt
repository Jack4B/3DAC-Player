package pl.radiodrive.app.ui.components

import android.os.Build
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.remember
import androidx.compose.ui.hapticfeedback.HapticFeedback
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback

/** The short vibrations of buttons and gestures inside [content]: all of them or none. */
@Composable
fun AppHaptics(enabled: Boolean, content: @Composable () -> Unit) {
    val phone = LocalHapticFeedback.current
    val haptics = remember(phone, enabled) { if (enabled) PhoneHaptics(phone) else NoHaptics }
    CompositionLocalProvider(LocalHapticFeedback provides haptics, content = content)
}

private object NoHaptics : HapticFeedback {
    override fun performHapticFeedback(hapticFeedbackType: HapticFeedbackType) = Unit
}

private class PhoneHaptics(private val phone: HapticFeedback) : HapticFeedback {
    override fun performHapticFeedback(hapticFeedbackType: HapticFeedbackType) = phone.performHapticFeedback(hapticFeedbackType.on())
}

/** Android 14 added separate vibrations for switches and gestures; older phones know the plain click. */
internal fun HapticFeedbackType.on(sdk: Int = Build.VERSION.SDK_INT): HapticFeedbackType = when {
    sdk >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE -> this
    this == HapticFeedbackType.LongPress || this == HapticFeedbackType.TextHandleMove -> this
    else -> HapticFeedbackType.ContextClick
}

/** Switched [on] or off: play and pause, a favourite, a setting. */
fun HapticFeedback.toggled(on: Boolean) =
    performHapticFeedback(if (on) HapticFeedbackType.ToggleOn else HapticFeedbackType.ToggleOff)

/** One step: the next song, a tab, a jump in time. */
fun HapticFeedback.step() = performHapticFeedback(HapticFeedbackType.SegmentTick)
