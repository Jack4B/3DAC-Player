package pl.radiodrive.app.ui.components

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

private val NeonCyan = Color(0xFF00F0FF)
private val NeonMagenta = Color(0xFFD946EF)
private val NeonAmber = Color(0xFFFFB020)
private val ObsidianDeep = Color(0xFF070B14)
private val ObsidianMid = Color(0xFF0E1628)

/**
 * Choreographed Flagship Neon Intro Overlay for 3DAC Player:
 * - Mirrors the 3-segment neon Play launcher icon (Cyan = Radio, Magenta = 64-bit FLAC, Amber = Audiobooks)
 * - Segments fly in along geometric vectors and lock into the Play triangle with a neon bloom & acoustic wave
 * - Reveals the "3DAC PLAYER" emblem, then smoothly scales and dissolves into the live app (~1.85s)
 * - Tapping anywhere skips immediately without blocking audio playback.
 */
@Composable
fun NeonIntroOverlay(
    onFinished: () -> Unit
) {
    val segCyanProgress = remember { Animatable(0f) }
    val segMagentaProgress = remember { Animatable(0f) }
    val segAmberProgress = remember { Animatable(0f) }
    val ignitionBloom = remember { Animatable(0f) }
    val waveRipple = remember { Animatable(0f) }
    val titleAlpha = remember { Animatable(0f) }
    val exitProgress = remember { Animatable(0f) }

    LaunchedEffect(Unit) {
        // Staggered spring assembly of the 3 neon Play segments
        launch {
            segCyanProgress.animateTo(
                1f,
                animationSpec = spring(dampingRatio = 0.68f, stiffness = Spring.StiffnessMediumLow)
            )
        }
        launch {
            delay(90L)
            segMagentaProgress.animateTo(
                1f,
                animationSpec = spring(dampingRatio = 0.68f, stiffness = Spring.StiffnessMediumLow)
            )
        }
        launch {
            delay(180L)
            segAmberProgress.animateTo(
                1f,
                animationSpec = spring(dampingRatio = 0.66f, stiffness = Spring.StiffnessMediumLow)
            )
        }

        // Neon ignition flash + acoustic ripple right as segments lock in
        delay(420L)
        launch {
            ignitionBloom.animateTo(1f, tween(340, easing = FastOutSlowInEasing))
            ignitionBloom.animateTo(0.45f, tween(450, easing = FastOutSlowInEasing))
        }
        launch {
            waveRipple.animateTo(1f, tween(780, easing = FastOutSlowInEasing))
        }
        launch {
            delay(110L)
            titleAlpha.animateTo(1f, tween(380, easing = FastOutSlowInEasing))
        }

        // Hold briefly so the emblem shines, then zoom-dissolve into the app
        delay(1080L)
        exitProgress.animateTo(1f, tween(360, easing = LinearEasing))
        onFinished()
    }

    val overallAlpha = (1f - exitProgress.value).coerceIn(0f, 1f)
    val exitScale = 1f + exitProgress.value * 0.14f

    Box(
        modifier = Modifier
            .fillMaxSize()
            .alpha(overallAlpha)
            .background(
                Brush.radialGradient(
                    colors = listOf(ObsidianMid, ObsidianDeep, Color(0xFF04060C))
                )
            )
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                onClick = onFinished
            ),
        contentAlignment = Alignment.Center
    ) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center,
            modifier = Modifier
                .graphicsLayer {
                    scaleX = exitScale
                    scaleY = exitScale
                }
                .padding(horizontal = 24.dp)
        ) {
            // Animated 3-Segment Neon Play Emblem
            Canvas(modifier = Modifier.size(196.dp)) {
                val w = size.width
                val h = size.height
                val cx = w * 0.52f
                val cy = h * 0.50f
                val bloom = ignitionBloom.value
                val ripple = waveRipple.value

                // Atmospheric multi-color radial glow behind the 3 segments
                drawCircle(
                    brush = Brush.radialGradient(
                        colors = listOf(
                            NeonCyan.copy(alpha = 0.14f + bloom * 0.18f),
                            NeonMagenta.copy(alpha = 0.08f + bloom * 0.10f),
                            Color.Transparent
                        ),
                        center = Offset(cx, cy),
                        radius = w * 0.56f
                    ),
                    radius = w * 0.56f,
                    center = Offset(cx, cy)
                )

                // Expanding acoustic pulse ring on segment lock
                if (ripple > 0.01f && ripple < 0.99f) {
                    val rippleRadius = w * (0.24f + ripple * 0.34f)
                    val rippleAlpha = ((1f - ripple) * 0.55f).coerceIn(0f, 1f)
                    drawCircle(
                        brush = Brush.sweepGradient(
                            colors = listOf(
                                NeonCyan.copy(alpha = rippleAlpha),
                                NeonAmber.copy(alpha = rippleAlpha),
                                NeonMagenta.copy(alpha = rippleAlpha),
                                NeonCyan.copy(alpha = rippleAlpha)
                            ),
                            center = Offset(cx, cy)
                        ),
                        radius = rippleRadius,
                        center = Offset(cx, cy),
                        style = Stroke(width = (3.5.dp.toPx() * (1f - ripple * 0.5f)).coerceAtLeast(1f))
                    )
                }

                // Geometry scaled cleanly to 0..108 coordinate space matching ic_launcher_monochrome
                val s = w / 108f

                // 1. Top-Left Segment (Cyan - Radio) flies in from top-left
                val pCyan = segCyanProgress.value
                val dxCyan = (1f - pCyan) * (-w * 0.28f)
                val dyCyan = (1f - pCyan) * (-h * 0.24f)
                val cyanPath = Path().apply {
                    moveTo(31f * s, 21f * s)
                    lineTo(61.5f * s, 38.5f * s)
                    lineTo(50.5f * s, 49.5f * s)
                    lineTo(31f * s, 39.5f * s)
                    close()
                }
                translate(dxCyan, dyCyan) {
                    drawNeonSegment(
                        path = cyanPath,
                        neonColor = NeonCyan,
                        alpha = pCyan.coerceIn(0f, 1f),
                        bloom = bloom
                    )
                }

                // 2. Bottom-Left Segment (Magenta - 64-bit FLAC Music) flies in from bottom-left
                val pMag = segMagentaProgress.value
                val dxMag = (1f - pMag) * (-w * 0.26f)
                val dyMag = (1f - pMag) * (h * 0.26f)
                val magPath = Path().apply {
                    moveTo(31f * s, 45.5f * s)
                    lineTo(50.5f * s, 55.5f * s)
                    lineTo(60f * s, 70f * s)
                    lineTo(31f * s, 86.5f * s)
                    close()
                }
                translate(dxMag, dyMag) {
                    drawNeonSegment(
                        path = magPath,
                        neonColor = NeonMagenta,
                        alpha = pMag.coerceIn(0f, 1f),
                        bloom = bloom
                    )
                }

                // 3. Right Apex Segment (Amber-Gold - Audiobooks) flies in from right
                val pAmb = segAmberProgress.value
                val dxAmb = (1f - pAmb) * (w * 0.34f)
                val dyAmb = (1f - pAmb) * (h * 0.02f)
                val ambPath = Path().apply {
                    moveTo(66.5f * s, 41.5f * s)
                    lineTo(87.5f * s, 54f * s)
                    lineTo(65.5f * s, 67f * s)
                    lineTo(55.5f * s, 53.5f * s)
                    close()
                }
                translate(dxAmb, dyAmb) {
                    drawNeonSegment(
                        path = ambPath,
                        neonColor = NeonAmber,
                        alpha = pAmb.coerceIn(0f, 1f),
                        bloom = bloom
                    )
                }
            }

            Spacer(modifier = Modifier.height(14.dp))

            // Flagship Title & 3-pillar Neon Spectrum Bar
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                modifier = Modifier
                    .alpha(titleAlpha.value)
                    .graphicsLayer {
                        translationY = (1f - titleAlpha.value) * 18f
                    }
            ) {
                Text(
                    text = "3DAC PLAYER",
                    color = Color.White,
                    fontSize = 28.sp,
                    fontWeight = FontWeight.ExtraBold,
                    letterSpacing = (2.5f + titleAlpha.value * 2.5f).sp
                )

                Spacer(modifier = Modifier.height(8.dp))

                // 3-segment neon accent underline
                Row(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Box(
                        modifier = Modifier
                            .width(34.dp)
                            .height(3.dp)
                            .clip(RoundedCornerShape(50))
                            .background(NeonCyan)
                    )
                    Box(
                        modifier = Modifier
                            .width(34.dp)
                            .height(3.dp)
                            .clip(RoundedCornerShape(50))
                            .background(NeonMagenta)
                    )
                    Box(
                        modifier = Modifier
                            .width(34.dp)
                            .height(3.dp)
                            .clip(RoundedCornerShape(50))
                            .background(NeonAmber)
                    )
                }

                Spacer(modifier = Modifier.height(10.dp))

                Text(
                    text = "RADIO  ·  64-BIT FLAC  ·  AUDIOBOOKI",
                    color = Color(0xFF94A3B8),
                    fontSize = 11.sp,
                    fontWeight = FontWeight.SemiBold,
                    letterSpacing = 1.8.sp
                )
            }
        }
    }
}

private fun DrawScope.drawNeonSegment(
    path: Path,
    neonColor: Color,
    alpha: Float,
    bloom: Float
) {
    if (alpha <= 0.01f) return
    val a = alpha.coerceIn(0f, 1f)
    // Sculpted dark obsidian-glass core fill
    drawPath(
        path = path,
        color = Color(0xFF0D1526).copy(alpha = 0.88f * a)
    )
    // Outer soft neon halo
    drawPath(
        path = path,
        color = neonColor.copy(alpha = (0.18f + bloom * 0.24f) * a),
        style = Stroke(
            width = (10.dp.toPx() + bloom * 5.dp.toPx()),
            cap = StrokeCap.Round,
            join = StrokeJoin.Round
        )
    )
    // Mid glow tube
    drawPath(
        path = path,
        color = neonColor.copy(alpha = (0.55f + bloom * 0.30f) * a),
        style = Stroke(
            width = 4.6.dp.toPx(),
            cap = StrokeCap.Round,
            join = StrokeJoin.Round
        )
    )
    // Crisp hot neon core filament
    drawPath(
        path = path,
        color = Color.White.copy(alpha = (0.72f + bloom * 0.28f) * a),
        style = Stroke(
            width = 1.7.dp.toPx(),
            cap = StrokeCap.Round,
            join = StrokeJoin.Round
        )
    )
}
