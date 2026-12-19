package pl.radiodrive.app

import android.Manifest
import android.os.Build
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isToggleable
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.printToString
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.rule.GrantPermissionRule
import org.junit.Rule
import org.junit.Test
import org.junit.rules.RuleChain
import org.junit.rules.TestRule
import org.junit.runner.RunWith
import pl.radiodrive.app.util.quietly

/** Settings → Salon mode opens; switching it on shows the calibration wizard, which can be cancelled. */
@RunWith(AndroidJUnit4::class)
class SalonSettingsTest {
    private val compose = createAndroidComposeRule<MainActivity>()

    @get:Rule
    val rules: TestRule = RuleChain
        .outerRule(
            if (Build.VERSION.SDK_INT >= 33) GrantPermissionRule.grant(Manifest.permission.POST_NOTIFICATIONS)
            else GrantPermissionRule.grant()
        )
        .around(compose)

    private fun waitForText(text: String, timeoutMs: Long = 15_000) {
        compose.waitUntil(timeoutMillis = timeoutMs) {
            compose.onAllNodes(hasText(text, substring = true) or hasContentDescription(text), useUnmergedTree = true).fetchSemanticsNodes().isNotEmpty()
        }
    }

    private fun hasNode(text: String): Boolean =
        compose.onAllNodes(hasText(text, substring = true) or hasContentDescription(text), useUnmergedTree = true)
            .fetchSemanticsNodes().isNotEmpty()

    // The home header also reads "3DAC Player · 3-w-1"; this hub category exists only in Settings.
    private val hubMarker = "Wygląd i interfejs"

    /** Opens the settings hub; the button can be briefly covered by the intro or a snackbar, so retry the click. */
    private fun openSettingsHub() {
        repeat(4) {
            compose.waitForIdle()
            quietly { compose.onAllNodes(hasContentDescription("Ustawienia")).onFirst().performClick() }
            val opened = runCatching {
                compose.waitUntil(timeoutMillis = 8_000) { hasNode(hubMarker) }
            }.isSuccess
            if (opened) return
        }
        val tree = runCatching { compose.onRoot(useUnmergedTree = true).printToString(maxDepth = 12) }.getOrDefault("?")
        throw AssertionError("Settings hub did not open. Screen:\n" + tree.take(6_000))
    }

    @Test
    fun salonSectionOpensAndCalibrationStarts() {
        waitForText("Szukaj wszędzie", timeoutMs = 30_000)
        Thread.sleep(4_500) // let the startup intro finish
        openSettingsHub()
        waitForText("Tryb Salon")
        compose.onAllNodes(hasText("Tryb Salon")).onFirst().performScrollTo().performClick()
        waitForText("Włącz Tryb Salon")
        compose.waitForIdle()
        if (compose.onAllNodes(hasText("Kalibracja słuchawek")).fetchSemanticsNodes().isEmpty()) {
            compose.onAllNodes(isToggleable()).onFirst().performClick()
        }
        waitForText("Kalibracja słuchawek")
        compose.onAllNodes(hasText("Kalibruj", substring = true)).onFirst().performScrollTo().performClick()
        waitForText("Suszarka pracuje, zaczynamy")
        compose.onAllNodes(hasText("Anuluj")).onFirst().performScrollTo().performClick()
        compose.waitUntil(timeoutMillis = 10_000) {
            compose.onAllNodes(hasText("Suszarka pracuje, zaczynamy")).fetchSemanticsNodes().isEmpty()
        }
    }
}
