package pl.radiodrive.app.util

import java.util.Locale
import kotlin.math.abs
import kotlin.math.round

/** "1,0×", "1,25×": tenths where they are enough. */
fun formatSpeed(speed: Float): String {
    val tenths = speed * 10f
    val pattern = if (abs(tenths - round(tenths)) < 0.001f) "%.1f" else "%.2f"
    return pattern.format(Locale.forLanguageTag("pl-PL"), speed) + "×"
}
