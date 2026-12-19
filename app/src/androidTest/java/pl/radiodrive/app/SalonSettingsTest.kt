package pl.radiodrive.app

import android.Manifest
import android.content.Intent
import android.os.Build
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isToggleable
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.rule.GrantPermissionRule
import org.junit.Rule
import org.junit.Test
import org.junit.rules.RuleChain
import org.junit.rules.TestRule
import org.junit.runner.RunWith

/** The Salon quick-tile shortcut opens Settings → Salon mode; switching it on shows the calibration wizard. */
@RunWith(AndroidJUnit4::class)
class SalonSettingsTest {
    private val compose = createEmptyComposeRule()

    @get:Rule
    val rules: TestRule = RuleChain
        .outerRule(
            if (Build.VERSION.SDK_INT >= 33) GrantPermissionRule.grant(Manifest.permission.POST_NOTIFICATIONS)
            else GrantPermissionRule.grant()
        )
        .around(compose)

    private fun waitForText(text: String, timeoutMs: Long = 15_000) {
        compose.waitUntil(timeoutMillis = timeoutMs) {
            compose.onAllNodes(hasText(text, substring = true), useUnmergedTree = true).fetchSemanticsNodes().isNotEmpty()
        }
    }

    @Test
    fun salonSectionOpensAndCalibrationStarts() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val intent = Intent(context, MainActivity::class.java).setAction(LaunchActions.SALON_SETTINGS)
        ActivityScenario.launch<MainActivity>(intent).use {
            waitForText("Włącz Tryb Salon")
            Thread.sleep(4_500) // let the startup intro finish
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
}
