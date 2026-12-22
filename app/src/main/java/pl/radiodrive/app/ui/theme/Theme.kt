package pl.radiodrive.app.ui.theme

import android.os.Build
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.ColorScheme
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialExpressiveTheme
import androidx.compose.material3.MotionScheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import pl.radiodrive.app.model.AppColorPalette
import pl.radiodrive.app.model.AppThemeMode

private fun buildDarkPalette(
    primary: Color,
    onPrimary: Color,
    primaryContainer: Color,
    onPrimaryContainer: Color,
    secondary: Color,
    amoledPureBlack: Boolean
): ColorScheme {
    val bg = if (amoledPureBlack) Color(0xFF000000) else Color(0xFF14171A)
    val surfLow = if (amoledPureBlack) Color(0xFF0B0D0F) else Color(0xFF191F23)
    val surf = if (amoledPureBlack) Color(0xFF111417) else Color(0xFF1E2529)
    val surfHigh = if (amoledPureBlack) Color(0xFF191E22) else Color(0xFF263036)

    return darkColorScheme(
        primary = primary,
        onPrimary = onPrimary,
        primaryContainer = primaryContainer,
        onPrimaryContainer = onPrimaryContainer,
        secondary = secondary,
        onSecondary = onPrimary,
        secondaryContainer = surfHigh,
        onSecondaryContainer = Color(0xFFE5ECEE),
        tertiary = Color(0xFFF59E0B),
        onTertiary = Color(0xFF291A00),
        tertiaryContainer = Color(0xFF3E2C0A),
        onTertiaryContainer = Color(0xFFFDE68A),
        background = bg,
        onBackground = Color(0xFFECEFF1),
        surface = bg,
        onSurface = Color(0xFFECEFF1),
        // Not the same as surfaceContainer: text on a card would otherwise get the dimmed onSurfaceVariant.
        surfaceVariant = surfHigh.copy(blue = surfHigh.blue * 0.98f),
        onSurfaceVariant = Color(0xFFA6B4B8),
        surfaceContainerLow = surfLow,
        surfaceContainer = surf,
        surfaceContainerHigh = surfHigh,
        surfaceContainerHighest = Color(0xFF2C353B),
        // the edge of a text field and a switch that is off: has to be seen
        outline = Color(0xFF71828A),
        outlineVariant = Color(0xFF262E33),
        error = Color(0xFFF87171),
        onError = Color(0xFF450A0A)
    )
}

private fun buildLightPalette(
    primary: Color,
    primaryContainer: Color,
    onPrimaryContainer: Color,
    secondaryContainer: Color
): ColorScheme = lightColorScheme(
    primary = primary,
    onPrimary = Color.White,
    primaryContainer = primaryContainer,
    onPrimaryContainer = onPrimaryContainer,
    secondary = primary,
    onSecondary = Color.White,
    secondaryContainer = secondaryContainer,
    onSecondaryContainer = onPrimaryContainer,
    tertiary = Color(0xFFD97706),
    onTertiary = Color.White,
    tertiaryContainer = Color(0xFFFEF3C7),
    onTertiaryContainer = Color(0xFF78350F),
    background = Color(0xFFF4F6F6),
    onBackground = Color(0xFF181B1B),
    surface = Color(0xFFF4F6F6),
    onSurface = Color(0xFF181B1B),
    surfaceVariant = Color(0xFFE4E9E8),
    onSurfaceVariant = Color(0xFF465352),
    surfaceContainerLow = Color(0xFFEDF2F1),
    surfaceContainer = Color(0xFFFFFFFF),
    surfaceContainerHigh = Color(0xFFE4E9E8),
    surfaceContainerHighest = Color(0xFFDDE4E2),
    outline = Color(0xFF7A8986),
    outlineVariant = Color(0xFFD5DFDC),
    error = Color(0xFFDC2626),
    onError = Color.White
)

private val ExpressiveTypography = Typography(
    displaySmall = TextStyle(fontSize = 34.sp, lineHeight = 40.sp, fontWeight = FontWeight.Bold, letterSpacing = (-0.5).sp),
    headlineMedium = TextStyle(fontSize = 24.sp, lineHeight = 30.sp, fontWeight = FontWeight.Bold, letterSpacing = (-0.3).sp),
    titleLarge = TextStyle(fontSize = 20.sp, lineHeight = 26.sp, fontWeight = FontWeight.Bold),
    titleMedium = TextStyle(fontSize = 16.sp, lineHeight = 22.sp, fontWeight = FontWeight.SemiBold),
    bodyLarge = TextStyle(fontSize = 15.sp, lineHeight = 22.sp, fontWeight = FontWeight.Normal),
    bodyMedium = TextStyle(fontSize = 13.sp, lineHeight = 18.sp, fontWeight = FontWeight.Normal),
    labelLarge = TextStyle(fontSize = 14.sp, lineHeight = 20.sp, fontWeight = FontWeight.SemiBold),
    labelMedium = TextStyle(fontSize = 12.sp, lineHeight = 16.sp, fontWeight = FontWeight.SemiBold)
)

@Composable
fun RadioDriveTheme(
    themeMode: AppThemeMode,
    palette: AppColorPalette = AppColorPalette.TEAL,
    amoledPureBlack: Boolean = false,
    content: @Composable () -> Unit
) {
    val context = LocalContext.current
    val useDark = when (themeMode) {
        AppThemeMode.SYSTEM -> isSystemInDarkTheme()
        AppThemeMode.DARK -> true
        AppThemeMode.LIGHT -> false
    }

    val colorScheme = if (palette == AppColorPalette.DYNAMIC && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
        val dyn = if (useDark) dynamicDarkColorScheme(context) else dynamicLightColorScheme(context)
        if (useDark && amoledPureBlack) {
            dyn.copy(
                background = Color.Black,
                surface = Color.Black,
                surfaceContainerLow = Color(0xFF0A0A0A),
                surfaceContainer = Color(0xFF121212)
            )
        } else dyn
    } else if (useDark) {
        when (palette) {
            AppColorPalette.RADIO_357 -> buildDarkPalette(
                primary = Color(0xFFF97316),
                onPrimary = Color(0xFF2E1200),
                primaryContainer = Color(0xFF9A3412),
                onPrimaryContainer = Color(0xFFFFEDD5),
                secondary = Color(0xFFFDBA74),
                amoledPureBlack = amoledPureBlack
            )
            AppColorPalette.TIDAL_BLUE -> buildDarkPalette(
                primary = Color(0xFF38BDF8),
                onPrimary = Color(0xFF082F49),
                primaryContainer = Color(0xFF1E40AF),
                onPrimaryContainer = Color(0xFFDBEAFE),
                secondary = Color(0xFF93C5FD),
                amoledPureBlack = amoledPureBlack
            )
            AppColorPalette.VINYL_RED -> buildDarkPalette(
                primary = Color(0xFFFB7185),
                onPrimary = Color(0xFF4C0519),
                primaryContainer = Color(0xFF9F1239),
                onPrimaryContainer = Color(0xFFFFE4E6),
                secondary = Color(0xFFFDA4AF),
                amoledPureBlack = amoledPureBlack
            )
            else -> buildDarkPalette(
                primary = Color(0xFF14B8A6),
                onPrimary = Color(0xFF042F2E),
                primaryContainer = Color(0xFF0F766E),
                onPrimaryContainer = Color(0xFFCCFBF1),
                secondary = Color(0xFF5EEAD4),
                amoledPureBlack = amoledPureBlack
            )
        }
    } else {
        when (palette) {
            AppColorPalette.RADIO_357 -> buildLightPalette(
                primary = Color(0xFFEA580C),
                primaryContainer = Color(0xFFFFEDD5),
                onPrimaryContainer = Color(0xFF7C2D12),
                secondaryContainer = Color(0xFFFDE6D2)
            )
            AppColorPalette.TIDAL_BLUE -> buildLightPalette(
                primary = Color(0xFF2563EB),
                primaryContainer = Color(0xFFDBEAFE),
                onPrimaryContainer = Color(0xFF1E3A8A),
                secondaryContainer = Color(0xFFE0ECFF)
            )
            AppColorPalette.VINYL_RED -> buildLightPalette(
                primary = Color(0xFFDC2626),
                primaryContainer = Color(0xFFFEE2E2),
                onPrimaryContainer = Color(0xFF7F1D1D),
                secondaryContainer = Color(0xFFFCE4E4)
            )
            else -> buildLightPalette(
                primary = Color(0xFF0D9488),
                primaryContainer = Color(0xFFCCFBF1),
                onPrimaryContainer = Color(0xFF0F4C46),
                secondaryContainer = Color(0xFFDCE9E6)
            )
        }
    }

    // Material 3 Expressive: springy motion and rounder containers across all M3 components.
    MaterialExpressiveTheme(
        colorScheme = colorScheme,
        motionScheme = MotionScheme.expressive(),
        shapes = ExpressiveShapes,
        typography = ExpressiveTypography,
        content = content
    )
}

private val ExpressiveShapes = Shapes(
    extraSmall = RoundedCornerShape(8.dp),
    small = RoundedCornerShape(12.dp),
    medium = RoundedCornerShape(18.dp),
    large = RoundedCornerShape(24.dp),
    extraLarge = RoundedCornerShape(32.dp)
)
