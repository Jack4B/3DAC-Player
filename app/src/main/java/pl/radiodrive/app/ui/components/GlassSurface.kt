package pl.radiodrive.app.ui.components

import android.os.Build
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import dev.chrisbanes.haze.HazeInput
import dev.chrisbanes.haze.HazeState
import dev.chrisbanes.haze.blur.HazeBlurStyle
import dev.chrisbanes.haze.blur.HazeColorEffect
import dev.chrisbanes.haze.blur.hazeBlur
import dev.chrisbanes.haze.glass.GlassOptics
import dev.chrisbanes.haze.glass.GlassStyle
import dev.chrisbanes.haze.glass.OpticalSizeValue
import dev.chrisbanes.haze.glass.hazeGlass
import pl.radiodrive.app.model.GlassEffects
import pl.radiodrive.app.ui.theme.isDark

/** The user's choice in the settings. */
val LocalGlassEffects = staticCompositionLocalOf { GlassEffects.FULL }

/** What [choice] can look like on this phone: glass that bends light needs Android 13, blur Android 12. */
fun GlassEffects.on(sdk: Int = Build.VERSION.SDK_INT): GlassEffects = when {
    this == GlassEffects.OFF || sdk < Build.VERSION_CODES.S -> GlassEffects.OFF
    this == GlassEffects.FULL && sdk >= Build.VERSION_CODES.TIRAMISU -> GlassEffects.FULL
    else -> GlassEffects.LIGHT
}

/**
 * The background of a bar that floats over the content marked with `hazeSource(hazeState)`:
 * glass, a blur or a plain colour, depending on [LocalGlassEffects] and the phone. Only for a few
 * fixed elements: every one is drawn anew when what is behind it moves, so never for list items.
 */
@Composable
fun Modifier.appGlass(
    hazeState: HazeState,
    shape: RoundedCornerShape,
    color: Color = MaterialTheme.colorScheme.surfaceContainer
): Modifier {
    val dark = MaterialTheme.isDark
    val input = remember(hazeState) { HazeInput.Sources(hazeState) }
    val edge = remember(dark) {
        Brush.verticalGradient(
            if (dark) listOf(Color.White.copy(alpha = 0.26f), Color.White.copy(alpha = 0.06f))
            else listOf(Color.White.copy(alpha = 0.95f), Color.Black.copy(alpha = 0.08f))
        )
    }
    return when (LocalGlassEffects.current.on()) {
        GlassEffects.FULL -> {
            // The library's own tone follows the phone's dark mode, not the app's: set all of it here.
            val style = remember(shape, color, dark) {
                GlassStyle.regular.then {
                    // blurred through and through: letters behind it must not mix with its own
                    optics(GlassOptics.regular.copy(depth = OpticalSizeValue.Fixed(1f), blurRadius = OpticalSizeValue.Fixed(18.dp)))
                    shape(shape)
                    backgroundColor(color)
                    tint(color.copy(alpha = if (dark) 0.54f else 0.60f))
                    fallbackColor(color.copy(alpha = 0.97f))
                    contrast(if (dark) -0.2f else 0f)
                    whitePoint(if (dark) -0.2f else 0.1f)
                    chromaMultiplier(1.35f)
                    specularIntensity(if (dark) 0.4f else 0.6f)
                    edgeOutline(Color.Black.copy(alpha = if (dark) 0.5f else 0.12f), 0.7.dp, topAndBottomStrength = 0.2f)
                    rimHighlight(if (dark) 0.45f else 0.8f, 1.dp, 0.3f)
                }
            }
            hazeGlass(input = input, style = style).clip(shape)
        }
        GlassEffects.LIGHT -> {
            val style = remember(color, dark) {
                HazeBlurStyle {
                    blurRadius(20.dp)
                    noiseFactor(0f)
                    backgroundColor(color)
                    colorEffects(listOf(HazeColorEffect.tint(color.copy(alpha = if (dark) 0.66f else 0.72f))))
                    fallbackColorEffect(HazeColorEffect.tint(color.copy(alpha = 0.97f)))
                }
            }
            clip(shape).hazeBlur(input = input, style = style).border(1.dp, edge, shape)
        }
        GlassEffects.OFF -> clip(shape).background(color).border(1.dp, edge, shape)
    }
}

/** The same for a bar that spans the whole width: no rounded edge to bend light, so at most a blur. */
@Composable
fun Modifier.appGlassBar(hazeState: HazeState, color: Color = MaterialTheme.colorScheme.background): Modifier {
    if (LocalGlassEffects.current.on() == GlassEffects.OFF) return background(color)
    val alpha = if (MaterialTheme.isDark) 0.55f else 0.72f
    val input = remember(hazeState) { HazeInput.Sources(hazeState) }
    val style = remember(color, alpha) {
        HazeBlurStyle {
            blurRadius(22.dp)
            noiseFactor(0f)
            backgroundColor(color)
            colorEffects(listOf(HazeColorEffect.tint(color.copy(alpha = alpha))))
            fallbackColorEffect(HazeColorEffect.tint(color.copy(alpha = 0.97f)))
        }
    }
    return hazeBlur(input = input, style = style)
}
