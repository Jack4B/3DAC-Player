package pl.radiodrive.app.ui.components

import androidx.compose.animation.core.withInfiniteAnimationFrameNanos
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.MotionDurationScale
import kotlinx.coroutines.currentCoroutineContext
import kotlin.math.exp

/** How the bands of the live spectrum turn into slow, soft movement of the background. */
internal class PulseMath {
    var bass = 0f; private set
    var middle = 0f; private set
    var treble = 0f; private set
    private var usualBass = 0f
    private var usualMiddle = 0f
    private var usualTreble = 0f

    /** [dtMs] since the last step; [bands] from the lowest to the highest, 0..1. */
    fun step(bands: FloatArray, dtMs: Float) {
        val dt = dtMs.coerceIn(0f, 100f)
        val n = bands.size
        val low = average(bands, 0, n / 4)
        val mid = average(bands, n / 4, n * 5 / 8)
        val high = average(bands, n * 5 / 8, n)
        // what stands out from the last two seconds is the beat; loud music alone does not glow
        bass = follow(bass, beat(low, usualBass), dt)
        middle = follow(middle, beat(mid, usualMiddle), dt)
        treble = follow(treble, beat(high, usualTreble), dt)
        usualBass = approach(usualBass, low, dt, USUAL_MS)
        usualMiddle = approach(usualMiddle, mid, dt, USUAL_MS)
        usualTreble = approach(usualTreble, high, dt, USUAL_MS)
    }

    val isStill: Boolean get() = bass < 0.004f && middle < 0.004f && treble < 0.004f

    private fun beat(now: Float, usual: Float) = ((now - usual * 0.85f) * 2.4f).coerceIn(0f, 1f)
    private fun follow(from: Float, to: Float, dt: Float) = approach(from, to, dt, if (to > from) RISE_MS else FALL_MS)
    private fun approach(from: Float, to: Float, dt: Float, timeMs: Float) = from + (to - from) * (1f - exp(-dt / timeMs))

    private fun average(bands: FloatArray, from: Int, to: Int): Float {
        if (to <= from) return 0f
        var sum = 0f
        for (i in from until to) sum += bands[i]
        return sum / (to - from)
    }

    companion object {
        // Slow enough not to flash: a rise takes over a tenth of a second, a fall half of one.
        const val RISE_MS = 90f
        const val FALL_MS = 380f
        const val USUAL_MS = 2_000f
    }
}

/** The pulse of what is playing. Read it while drawing: it changes with every frame. */
@Stable
class MusicPulse {
    var bass by mutableFloatStateOf(0f); internal set
    var middle by mutableFloatStateOf(0f); internal set
    var treble by mutableFloatStateOf(0f); internal set
}

/** Set by the screens' parent; null = the background does not follow the music. */
val LocalMusicPulse = staticCompositionLocalOf<MusicPulse?> { null }

/** Follows [spectrum] while [active], then calms down and stops asking for frames. */
@Composable
fun rememberMusicPulse(active: Boolean, spectrum: () -> FloatArray): MusicPulse {
    val pulse = remember { MusicPulse() }
    val latest by rememberUpdatedState(spectrum)
    val math = remember { PulseMath() }
    LaunchedEffect(active) {
        // "Remove animations" in the system settings
        if (currentCoroutineContext()[MotionDurationScale]?.scaleFactor == 0f) return@LaunchedEffect
        val silence = FloatArray(16)
        var last = withInfiniteAnimationFrameNanos { it }
        while (active || !math.isStill) {
            withInfiniteAnimationFrameNanos { now ->
                math.step(if (active) latest() else silence, (now - last) / 1_000_000f)
                last = now
                pulse.bass = math.bass
                pulse.middle = math.middle
                pulse.treble = math.treble
            }
        }
        pulse.bass = 0f
        pulse.middle = 0f
        pulse.treble = 0f
    }
    return pulse
}
