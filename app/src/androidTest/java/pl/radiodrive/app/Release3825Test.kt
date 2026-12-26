package pl.radiodrive.app

import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import pl.radiodrive.app.data.ExtrasSettings
import pl.radiodrive.app.data.SponsorBlock
import pl.radiodrive.app.model.AppThemeMode
import pl.radiodrive.app.ui.screens.PodcastActions
import pl.radiodrive.app.ui.screens.SponsorBlockSettingsSection
import pl.radiodrive.app.ui.theme.RadioDriveTheme

/** 3.8.25: SponsorBlock has its own page of the settings, with the newer kinds of parts. */
@RunWith(AndroidJUnit4::class)
class Release3825Test {
    @get:Rule
    val compose = createAndroidComposeRule<ComponentActivity>()

    private var extras by mutableStateOf(ExtrasSettings(sponsorBlockCategories = listOf("sponsor")))
    private val actions = PodcastActions(
        search = {}, addByUrl = {}, open = {}, closeFeed = {}, subscribe = {}, unsubscribe = {}, play = { _, _ -> }, markPlayed = { _, _ -> },
        setSponsorBlock = { on, kinds -> extras = extras.copy(sponsorBlock = on, sponsorBlockCategories = kinds) }
    )

    private fun tap(text: String) = compose.onNodeWithText(text).performScrollTo().performClick()

    @Test
    fun kindsAreChosenAndComeBackAfterSwitchingOff() {
        compose.setContent {
            RadioDriveTheme(themeMode = AppThemeMode.DARK) { Column(Modifier.verticalScroll(rememberScrollState())) { SponsorBlockSettingsSection(extras, actions) } }
        }
        tap("Dygresje i żarty")
        tap("Powitania i pożegnania")
        assertEquals(listOf("sponsor", "filler", "hook"), extras.sponsorBlockCategories)

        // the last one switched off turns it off; switched on again, it skips the usual parts
        tap("Dygresje i żarty")
        tap("Powitania i pożegnania")
        tap("Sponsor")
        assertEquals(false, extras.sponsorBlock)
        compose.onNodeWithText("Czołówka").assertDoesNotExist()
        tap("Pomijaj wstawki w filmach YouTube") // the title switches too
        assertEquals(true, extras.sponsorBlock)
        assertEquals(SponsorBlock.DEFAULT_CATEGORIES, extras.sponsorBlockCategories.toSet())
        compose.onNodeWithText("Czołówka").performScrollTo().assertIsDisplayed()
    }
}
