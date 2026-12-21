package pl.radiodrive.app

import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.Column
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTextReplacement
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import pl.radiodrive.app.data.AudiobookSeries
import pl.radiodrive.app.data.ExtrasSettings
import pl.radiodrive.app.data.ListeningStats
import pl.radiodrive.app.data.PodcastAdvice
import pl.radiodrive.app.data.SeriesChoice
import pl.radiodrive.app.data.SeriesPlace
import pl.radiodrive.app.data.TranscriptLine
import pl.radiodrive.app.model.AppThemeMode
import pl.radiodrive.app.model.Audiobook
import pl.radiodrive.app.ui.screens.BookSeriesCard
import pl.radiodrive.app.ui.screens.BookSeriesDialog
import pl.radiodrive.app.ui.screens.DownloadsCard
import pl.radiodrive.app.ui.screens.ListeningStatsDetails
import pl.radiodrive.app.ui.screens.PodcastActions
import pl.radiodrive.app.ui.screens.PodcastHints
import pl.radiodrive.app.ui.screens.PodcastStatsCard
import pl.radiodrive.app.ui.screens.TranscriptContent
import pl.radiodrive.app.ui.theme.RadioDriveTheme
import java.time.LocalDate

/** Transcripts, series of audiobooks, downloaded episodes and podcast statistics. */
@RunWith(AndroidJUnit4::class)
class Release385Test {
    @get:Rule
    val compose = createAndroidComposeRule<ComponentActivity>()

    @Test
    fun aTappedSentenceIsPlayedAndTheTextCanBeSearched() {
        val seeks = mutableListOf<Long>()
        val lines = listOf(TranscriptLine(0, "Dzień dobry.", "Anna"), TranscriptLine(65_000, "Jedziemy do Łodzi.", "Jan"))
        compose.setContent { RadioDriveTheme(themeMode = AppThemeMode.DARK) { TranscriptContent(lines, 70_000, { seeks += it }, {}) } }
        compose.onNodeWithText("Anna").assertIsDisplayed()
        compose.onNodeWithText("Jedziemy do Łodzi.").performClick()
        compose.onNode(hasSetTextAction()).performTextInput("lodzi")
        compose.onNodeWithText("Dzień dobry.").assertDoesNotExist()
        compose.onNodeWithText("Jedziemy do Łodzi.").assertIsDisplayed()
        assertEquals(listOf(65_000L), seeks)
    }

    @Test
    fun aTranscriptThatFailedCanBeAskedForAgain() {
        var retries = 0
        compose.setContent { RadioDriveTheme(themeMode = AppThemeMode.LIGHT) { TranscriptContent(emptyList(), 0, {}, { retries++ }) } }
        compose.onNodeWithText("Spróbuj ponownie").performClick()
        compose.runOnIdle { assertEquals(1, retries) }
    }

    @Test
    fun volumesOpenFromTheSeriesCard() {
        fun book(n: Int) = Audiobook("b$n", "Diuna $n", "Frank Herbert", "r", "Audiobooki", isCompleted = n == 1)
        val series = AudiobookSeries.all(listOf(book(2), book(1))).single()
        val opened = mutableListOf<String>()
        compose.setContent { RadioDriveTheme(themeMode = AppThemeMode.DARK) { BookSeriesCard(series, "b1") { opened += it.id } } }
        compose.onNodeWithText("Cykl „Diuna” · przeczytane 1 z 2").assertIsDisplayed()
        compose.onNodeWithText("Diuna 2").performClick()
        compose.runOnIdle { assertEquals(listOf("b2"), opened) }
    }

    @Test
    fun seriesIsCorrectedByHand() {
        val saved = mutableListOf<SeriesChoice?>()
        compose.setContent { RadioDriveTheme(themeMode = AppThemeMode.DARK) { BookSeriesDialog(SeriesPlace("Diuna", 2f), null, { saved += it }, {}) } }
        compose.onNode(hasSetTextAction() and hasText("2")).performTextReplacement("3,5")
        compose.onNodeWithText("Zapisz").performClick()
        compose.onNodeWithText("Ta książka nie jest z cyklu").performClick()
        compose.runOnIdle { assertEquals(listOf(SeriesChoice("Diuna", 3.5f), SeriesChoice("")), saved) }
    }

    @Test
    fun downloadsShowTheirSizeAndAreClearedAfterAQuestion() {
        var left = 3 to 1536L * 1024 * 1024
        val limits = mutableListOf<Int>()
        val actions = PodcastActions(
            search = {}, addByUrl = {}, open = {}, closeFeed = {}, subscribe = {}, unsubscribe = {}, play = { _, _ -> }, markPlayed = { _, _ -> },
            setDownloadLimit = { limits += it }, downloadsUsed = { left }, clearDownloads = { left = 0 to 0L }
        )
        compose.setContent { RadioDriveTheme(themeMode = AppThemeMode.DARK) { DownloadsCard(ExtrasSettings(podcastAutoDownload = true), actions) } }
        compose.onNodeWithText("3 · 1,5 GB").assertIsDisplayed()
        compose.onNodeWithText("2 GB").performClick()
        compose.onNodeWithText("Usuń wszystkie").performClick()
        compose.onNodeWithText("Usuń").performClick()
        compose.onNodeWithText("Nic nie jest pobrane").assertIsDisplayed()
        assertEquals(listOf(2048), limits)
    }

    @Test
    fun statisticsShowWeeksAndPodcastsToLetGo() {
        val monday = LocalDate.of(2026, 12, 21)
        val details = ListeningStatsDetails(
            podcastWeeks = (7 downTo 0).map { ListeningStats.WeekStat(monday.minusWeeks(it.toLong()), if (it == 1) 7_200_000L else 0L) },
            episodesFinished = 12, episodesAbandoned = 4, silenceSavedMs = 60_000L
        )
        val removed = mutableListOf<String>()
        compose.setContent {
            RadioDriveTheme(themeMode = AppThemeMode.LIGHT) {
                Column {
                    PodcastStatsCard(details, Color.Red)
                    PodcastHints(listOf(PodcastAdvice.Hint("f", "Stary podcast", "Od 7 mies. nie ma nowego odcinka."))) { removed += it }
                }
            }
        }
        compose.onNodeWithText("12").assertIsDisplayed()
        compose.onNodeWithContentDescription("Tydzień od 14 gru", substring = true).performClick()
        compose.onNodeWithText("14 gru – 20 gru", substring = true).assertIsDisplayed()
        compose.onNodeWithText("Usuń").performClick()
        compose.runOnIdle { assertTrue(removed == listOf("f")) }
    }
}
