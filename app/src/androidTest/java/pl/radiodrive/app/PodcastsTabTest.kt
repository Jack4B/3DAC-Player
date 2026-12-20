package pl.radiodrive.app

import android.Manifest
import android.os.Build
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.printToString
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.rule.GrantPermissionRule
import org.junit.Rule
import org.junit.Test
import org.junit.rules.RuleChain
import org.junit.rules.TestRule
import org.junit.runner.RunWith
import pl.radiodrive.app.util.quietly

/** The bottom bar has a Podcasts tab; on a fresh install it opens the search card and the empty-state hint. */
@RunWith(AndroidJUnit4::class)
class PodcastsTabTest {
    private val compose = createAndroidComposeRule<MainActivity>()

    @get:Rule
    val rules: TestRule = RuleChain
        .outerRule(
            if (Build.VERSION.SDK_INT >= 33) GrantPermissionRule.grant(Manifest.permission.POST_NOTIFICATIONS)
            else GrantPermissionRule.grant()
        )
        .around(compose)

    private val podcastsTab = SemanticsMatcher.expectValue(SemanticsProperties.Role, Role.Tab) and hasText("Podcasty")

    private fun hasNode(text: String): Boolean =
        compose.onAllNodes(hasText(text, substring = true), useUnmergedTree = true).fetchSemanticsNodes().isNotEmpty()

    @Test
    fun podcastsTabOpens() {
        compose.waitUntil(timeoutMillis = 20_000) { compose.onAllNodes(podcastsTab).fetchSemanticsNodes().isNotEmpty() }
        // The tab can be briefly covered by the intro or a snackbar, so retry the click.
        repeat(4) {
            compose.waitForIdle()
            quietly { compose.onAllNodes(podcastsTab).onFirst().performClick() }
            val opened = runCatching {
                // fresh install: the empty-state card; the search field's hint as a fallback
                compose.waitUntil(timeoutMillis = 8_000) { hasNode("Nie subskrybujesz jeszcze podcastów") || hasNode("Szukaj podcastu") }
            }.isSuccess
            if (opened) {
                openManageFromEmptyState()
                return
            }
        }
        val tree = runCatching { compose.onRoot(useUnmergedTree = true).printToString(maxDepth = 12) }.getOrDefault("?")
        throw AssertionError("Podcasts tab did not open. Screen:\n" + tree.take(6_000))
    }

    /** Fresh install: the empty-state card leads to "Zarządzaj", with OPML and YouTube import. */
    private fun openManageFromEmptyState() {
        if (!hasNode("Nie subskrybujesz jeszcze podcastów")) return
        // The button can sit under the bottom navigation bar, where a tap would hit the bar:
        // run its click action directly.
        compose.onAllNodes(hasText("Import z YouTube lub pliku OPML")).onFirst()
            .performScrollTo()
            .performSemanticsAction(SemanticsActions.OnClick)
        val opened = runCatching {
            compose.waitUntil(timeoutMillis = 10_000) { hasNode("Zarządzaj podcastami") && hasNode("Import OPML") && hasNode("Subskrypcje YouTube") }
        }.isSuccess
        if (!opened) {
            val tree = runCatching { compose.onRoot(useUnmergedTree = true).printToString(maxDepth = 12) }.getOrDefault("?")
            throw AssertionError("\"Zarządzaj podcastami\" did not open. Screen:\n" + tree.take(6_000))
        }
    }
}
