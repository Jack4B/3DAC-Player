package pl.radiodrive.app

import android.Manifest
import android.os.Build
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.rule.GrantPermissionRule
import org.junit.Rule
import org.junit.Test
import org.junit.rules.RuleChain
import org.junit.rules.TestRule
import org.junit.runner.RunWith

/** The app starts on a real device and shows its main screen with the top bar. */
@RunWith(AndroidJUnit4::class)
class AppLaunchTest {
    private val compose = createAndroidComposeRule<MainActivity>()

    @get:Rule
    val rules: TestRule = RuleChain
        .outerRule(
            if (Build.VERSION.SDK_INT >= 33) GrantPermissionRule.grant(Manifest.permission.POST_NOTIFICATIONS)
            else GrantPermissionRule.grant()
        )
        .around(compose)

    @Test
    fun mainScreenShowsGlobalSearch() {
        compose.waitUntil(timeoutMillis = 20_000) {
            compose.onAllNodes(hasContentDescription("Szukaj wszędzie"), useUnmergedTree = true)
                .fetchSemanticsNodes().isNotEmpty()
        }
    }
}
