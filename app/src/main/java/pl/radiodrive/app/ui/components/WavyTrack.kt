package pl.radiodrive.app.ui.components

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.core.withInfiniteAnimationFrameMillis
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.MotionDurationScale
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.unit.dp
import kotlin.coroutines.coroutineContext

/**
 * The played part is a wave that moves while [waving], and a straight line otherwise. It redraws
 * itself only: nothing is measured or composed again, and on pause it stops altogether.
 */
@Composable
internal fun WavyTrack(fraction: () -> Float, waving: Boolean, color: Color, rest: Color, modifier: Modifier = Modifier) {
    val height by animateFloatAsState(if (waving) 1f else 0f, tween(450), label = "wave_height")
    var phase by remember { mutableFloatStateOf(0f) }
    LaunchedEffect(waving) {
        // animations switched off in the phone's settings: a wave that stands still
        if (!waving || coroutineContext[MotionDurationScale]?.scaleFactor == 0f) return@LaunchedEffect
        var last = withInfiniteAnimationFrameMillis { it }
        while (true) withInfiniteAnimationFrameMillis { now ->
            phase = (phase + (now - last) / WAVE_PERIOD_MS) % 1f
            last = now
        }
    }
    val wave = remember { Path() }
    Canvas(modifier.fillMaxWidth().height(20.dp)) {
        val line = 4.dp.toPx()
        val gap = 6.dp.toPx()
        val middle = size.height / 2f
        val x = size.width * fraction().coerceIn(0f, 1f)
        if (x + gap < size.width) {
            drawLine(rest, Offset(x + gap, middle), Offset(size.width - line / 2f, middle), line, StrokeCap.Round)
        }
        val end = x - gap
        if (end <= line) return@Canvas
        if (height <= 0.01f) {
            drawLine(color, Offset(line / 2f, middle), Offset(end, middle), line, StrokeCap.Round)
            return@Canvas
        }
        val length = 32.dp.toPx()
        // a quadratic curve reaches half way to its control point
        val control = 2f * 3.dp.toPx() * height
        wave.rewind()
        var at = -length * (1f - phase)
        wave.moveTo(at, middle)
        while (at < end) {
            wave.quadraticTo(at + length / 4f, middle - control, at + length / 2f, middle)
            wave.quadraticTo(at + length * 3f / 4f, middle + control, at + length, middle)
            at += length
        }
        clipRect(right = end) { drawPath(wave, color, style = Stroke(line, cap = StrokeCap.Round)) }
    }
}

private const val WAVE_PERIOD_MS = 1_600f
