package pl.radiodrive.app.ui.theme

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.unit.dp

/** The corner radii of the whole app. A picture inside a card uses the step below the card's own. */
object Corners {
    /** Progress bars and other thin marks. */
    val bar = 4.dp
    /** Covers in rows, badges, small chips. */
    val small = 12.dp
    /** Buttons, rows, fields. */
    val medium = 16.dp
    /** Cards and tiles. */
    val large = 22.dp
    /** Big covers, sheets, floating glass bars. */
    val extraLarge = 28.dp
}

/** [Corners] as ready shapes. */
object AppShapes {
    val bar = RoundedCornerShape(Corners.bar)
    val small = RoundedCornerShape(Corners.small)
    val medium = RoundedCornerShape(Corners.medium)
    val large = RoundedCornerShape(Corners.large)
    val extraLarge = RoundedCornerShape(Corners.extraLarge)
    val pill = RoundedCornerShape(50)
}

/** Is the theme in use here a dark one? */
val MaterialTheme.isDark: Boolean
    @Composable @ReadOnlyComposable get() = colorScheme.background.luminance() < 0.5f

/** Meanings that keep their colour in every palette; darker on a light background to stay readable. */
object StatusColors {
    val good: Color @Composable @ReadOnlyComposable get() = if (MaterialTheme.isDark) Color(0xFF34D399) else Color(0xFF047857)
    val warning: Color @Composable @ReadOnlyComposable get() = if (MaterialTheme.isDark) Color(0xFFFBBF24) else Color(0xFFB45309)
    val bad: Color @Composable @ReadOnlyComposable get() = if (MaterialTheme.isDark) Color(0xFFF87171) else Color(0xFFDC2626)
    val info: Color @Composable @ReadOnlyComposable get() = if (MaterialTheme.isDark) Color(0xFF22D3EE) else Color(0xFF0E7490)
}

/** Amber on black for driving at night: no blue light, no glare. */
object NightColors {
    val background = Color(0xFF000000)
    val card = Color(0xFF0E0907)
    val tile = Color(0xFF140D06)
    val button = Color(0xFF1A1108)
    val buttonActive = Color(0xFF241608)
    val accent = Color(0xFFF59E0B)
    val onAccent = Color(0xFF1A0D00)
    val text = Color(0xFFFDE68A)
    val textDim = Color(0xFFD08A2E)
}
