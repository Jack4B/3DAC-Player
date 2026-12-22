package pl.radiodrive.app.ui.theme

import androidx.compose.material3.ColorScheme
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import kotlin.math.PI
import kotlin.math.atan2
import kotlin.math.cbrt
import kotlin.math.cos
import kotlin.math.pow
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * Colours of the player taken from the cover: only the hue and its strength come from the picture,
 * the lightness of every role is fixed, so text stays readable on any cover.
 */
object CoverScheme {
    /** Weaker than this the cover is black and white, and has no colour to take. */
    private const val MIN_CHROMA = 0.03f

    /** Is there a hue to take, not just black, white and grey? */
    fun hasColour(color: Color): Boolean = toOklch(color).second >= MIN_CHROMA

    /** [base] in the hue of [seed]; [base] itself for a colourless cover. */
    fun from(seed: Color, base: ColorScheme): ColorScheme {
        val (_, c, h) = toOklch(seed)
        if (!hasColour(seed)) return base
        val accent = c.coerceIn(0.07f, 0.16f)
        fun tone(l: Float, chroma: Float) = fromOklch(l, chroma, h)

        return if (base.background.luminance() < 0.5f) {
            val black = base.background == Color.Black
            val background = if (black) Color.Black else tone(0.18f, 0.025f)
            base.copy(
                primary = tone(0.80f, accent),
                onPrimary = tone(0.23f, 0.05f),
                primaryContainer = tone(0.42f, accent * 0.7f),
                onPrimaryContainer = tone(0.95f, 0.03f),
                secondary = tone(0.84f, accent * 0.6f),
                onSecondary = tone(0.23f, 0.05f),
                secondaryContainer = tone(if (black) 0.27f else 0.33f, 0.04f),
                onSecondaryContainer = tone(0.94f, 0.02f),
                background = background,
                surface = background,
                onBackground = tone(0.95f, 0.01f),
                onSurface = tone(0.95f, 0.01f),
                surfaceVariant = tone(if (black) 0.25f else 0.31f, 0.035f),
                onSurfaceVariant = tone(0.80f, 0.025f),
                surfaceContainerLowest = if (black) Color.Black else tone(0.15f, 0.02f),
                surfaceContainerLow = tone(if (black) 0.16f else 0.22f, 0.028f),
                surfaceContainer = tone(if (black) 0.20f else 0.26f, 0.03f),
                surfaceContainerHigh = tone(if (black) 0.25f else 0.31f, 0.035f),
                surfaceContainerHighest = tone(if (black) 0.30f else 0.36f, 0.035f),
                outline = tone(0.62f, 0.03f),
                outlineVariant = tone(0.36f, 0.03f)
            )
        } else {
            val background = tone(0.965f, 0.012f)
            base.copy(
                primary = tone(0.47f, accent),
                onPrimary = Color.White,
                primaryContainer = tone(0.90f, 0.05f),
                onPrimaryContainer = tone(0.32f, accent * 0.7f),
                secondary = tone(0.45f, accent * 0.7f),
                onSecondary = Color.White,
                secondaryContainer = tone(0.91f, 0.035f),
                onSecondaryContainer = tone(0.30f, 0.05f),
                background = background,
                surface = background,
                onBackground = tone(0.21f, 0.015f),
                onSurface = tone(0.21f, 0.015f),
                surfaceVariant = tone(0.92f, 0.02f),
                onSurfaceVariant = tone(0.42f, 0.03f),
                surfaceContainerLowest = Color.White,
                surfaceContainerLow = tone(0.95f, 0.015f),
                surfaceContainer = tone(0.985f, 0.006f),
                surfaceContainerHigh = tone(0.92f, 0.02f),
                surfaceContainerHighest = tone(0.89f, 0.025f),
                outline = tone(0.58f, 0.03f),
                outlineVariant = tone(0.86f, 0.02f)
            )
        }
    }

    /** WCAG contrast ratio, 1 to 21. */
    fun contrast(a: Color, b: Color): Float {
        val la = a.luminance() + 0.05f
        val lb = b.luminance() + 0.05f
        return maxOf(la, lb) / minOf(la, lb)
    }

    /** Lightness 0..1, chroma, hue in radians (OKLab: equal lightness looks equally light in every hue). */
    internal fun toOklch(color: Color): Triple<Float, Float, Float> {
        val r = linear(color.red)
        val g = linear(color.green)
        val b = linear(color.blue)
        val l = cbrt(0.4122214708f * r + 0.5363325363f * g + 0.0514459929f * b)
        val m = cbrt(0.2119034982f * r + 0.6806995451f * g + 0.1073969566f * b)
        val s = cbrt(0.0883024619f * r + 0.2817188376f * g + 0.6299787005f * b)
        val okA = 1.9779984951f * l - 2.4285922050f * m + 0.4505937099f * s
        val okB = 0.0259040371f * l + 0.7827717662f * m - 0.8086757660f * s
        return Triple(
            0.2104542553f * l + 0.7936177850f * m - 0.0040720468f * s,
            sqrt(okA * okA + okB * okB),
            atan2(okB, okA).let { if (it < 0) it + (2 * PI).toFloat() else it }
        )
    }

    /** The colour, with the chroma lowered until a screen can show it (the lightness stays). */
    internal fun fromOklch(l: Float, chroma: Float, hue: Float): Color {
        var c = chroma
        while (true) {
            val rgb = rgb(l, c, hue)
            if (c <= 0f || rgb.all { it in -0.002f..1.002f }) {
                return Color(gamma(rgb[0]), gamma(rgb[1]), gamma(rgb[2]))
            }
            c = (c - 0.004f).coerceAtLeast(0f)
        }
    }

    private fun rgb(lightness: Float, chroma: Float, hue: Float): FloatArray {
        val a = chroma * cos(hue)
        val b = chroma * sin(hue)
        val l = cube(lightness + 0.3963377774f * a + 0.2158037573f * b)
        val m = cube(lightness - 0.1055613458f * a - 0.0638541728f * b)
        val s = cube(lightness - 0.0894841775f * a - 1.2914855480f * b)
        return floatArrayOf(
            4.0767416621f * l - 3.3077115913f * m + 0.2309699292f * s,
            -1.2684380046f * l + 2.6097574011f * m - 0.3413193965f * s,
            -0.0041960863f * l - 0.7034186147f * m + 1.7076147010f * s
        )
    }

    private fun cube(x: Float) = x * x * x

    private fun linear(v: Float) = if (v <= 0.04045f) v / 12.92f else ((v + 0.055f) / 1.055f).pow(2.4f)

    private fun gamma(v: Float): Float {
        val x = v.coerceIn(0f, 1f)
        return (if (x <= 0.0031308f) x * 12.92f else 1.055f * x.pow(1f / 2.4f) - 0.055f).coerceIn(0f, 1f)
    }
}
