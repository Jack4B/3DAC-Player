package pl.radiodrive.app

import android.os.Build
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.ui.graphics.Color
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test
import pl.radiodrive.app.data.ExtrasSettings
import pl.radiodrive.app.model.GlassEffects
import pl.radiodrive.app.ui.components.on
import pl.radiodrive.app.ui.theme.CoverScheme

/** The player in the colours of the cover, and which glass a phone can show. */
class CoverSchemeTest {
    private val dark = darkColorScheme(background = Color(0xFF14171A), surface = Color(0xFF14171A))
    private val black = darkColorScheme(background = Color.Black, surface = Color.Black)
    private val light = lightColorScheme(background = Color(0xFFF4F6F6), surface = Color(0xFFF4F6F6))

    /** Every hue, from washed out to full, from nearly black to nearly white. */
    private val seeds = buildList {
        for (hue in 0 until 360 step 15) for (sat in listOf(0.35f, 0.7f, 1f)) for (value in listOf(0.25f, 0.6f, 1f)) {
            add(Color.hsv(hue.toFloat(), sat, value))
        }
    }.filter(CoverScheme::hasColour)

    private fun assertContrast(what: String, seed: Color, text: Color, on: Color, min: Float) {
        val contrast = CoverScheme.contrast(text, on)
        assertTrue("$what on cover $seed: $contrast", contrast >= min)
    }

    private fun assertReadable(base: ColorScheme) = seeds.forEach { seed ->
        val s = CoverScheme.from(seed, base)
        listOf(s.background, s.surfaceContainerLow, s.surfaceContainer, s.surfaceContainerHigh).forEach { surface ->
            assertContrast("text", seed, s.onSurface, surface, 7f)
            assertContrast("dim text", seed, s.onSurfaceVariant, surface, 4.5f)
            assertContrast("accent", seed, s.primary, surface, 4.5f)
        }
        assertContrast("play button", seed, s.onPrimary, s.primary, 4.5f)
        assertContrast("active button", seed, s.onPrimaryContainer, s.primaryContainer, 4.5f)
        assertContrast("side button", seed, s.onSecondaryContainer, s.secondaryContainer, 4.5f)
    }

    @Test fun everyCoverStaysReadableInTheDark() = assertReadable(dark)
    @Test fun everyCoverStaysReadableOnBlack() = assertReadable(black)
    @Test fun everyCoverStaysReadableInTheLight() = assertReadable(light)

    @Test
    fun theHueComesFromTheCover() {
        val orange = CoverScheme.from(Color(0xFFBE4614), dark)
        val blue = CoverScheme.from(Color(0xFF14286E), dark)
        assertTrue(orange.primary.red > orange.primary.blue)
        assertTrue(blue.primary.blue > blue.primary.red)
        assertNotEquals(orange.background, blue.background)
        assertEquals("warnings keep their colour", dark.tertiary, orange.tertiary)
    }

    @Test
    fun aBlackAndWhiteCoverKeepsTheAppColours() {
        listOf(Color.Black, Color.White, Color(0xFF808080), Color(0xFF7F8280)).forEach {
            assertFalse(CoverScheme.hasColour(it))
            assertSame(dark, CoverScheme.from(it, dark))
        }
    }

    @Test
    fun blackBackgroundStaysBlack() = assertEquals(Color.Black, CoverScheme.from(Color(0xFFBE4614), black).background)

    @Test
    fun coloursSurviveTheTripThroughOklch() = seeds.forEach { seed ->
        val (l, c, h) = CoverScheme.toOklch(seed)
        val back = CoverScheme.fromOklch(l, c, h)
        assertEquals(seed.red, back.red, 0.02f)
        assertEquals(seed.green, back.green, 0.02f)
        assertEquals(seed.blue, back.blue, 0.02f)
    }

    @Test
    fun olderPhonesGetWhatTheyCanShow() {
        assertEquals(GlassEffects.FULL, GlassEffects.FULL.on(Build.VERSION_CODES.TIRAMISU))
        assertEquals(GlassEffects.LIGHT, GlassEffects.FULL.on(Build.VERSION_CODES.S))
        assertEquals(GlassEffects.OFF, GlassEffects.FULL.on(Build.VERSION_CODES.R))
        assertEquals(GlassEffects.LIGHT, GlassEffects.LIGHT.on(35))
        assertEquals(GlassEffects.OFF, GlassEffects.OFF.on(35))
    }

    @Test
    fun glassAndTheClosedWarningAreRemembered() {
        val saved = ExtrasSettings(glassEffects = GlassEffects.LIGHT, batteryHintHiddenOn = "Pixel 9")
        assertEquals(saved, ExtrasSettings.decode(saved.encode()))
        val old = ExtrasSettings.decode("{\"glass\":\"??\"}")
        assertEquals(GlassEffects.FULL, old.glassEffects)
        assertEquals("", old.batteryHintHiddenOn)
    }
}
