package pl.radiodrive.app

import androidx.activity.ComponentActivity
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.unit.Density
import androidx.test.ext.junit.runners.AndroidJUnit4
import java.time.LocalDate
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import pl.radiodrive.app.data.DefaultStations
import pl.radiodrive.app.data.EpisodeList
import pl.radiodrive.app.data.EpisodeRule
import pl.radiodrive.app.data.ExtrasSettings
import pl.radiodrive.app.data.PodcastEpisode
import pl.radiodrive.app.data.PodcastFeed
import pl.radiodrive.app.data.PodcastLibraryState
import pl.radiodrive.app.data.PodcastPage
import pl.radiodrive.app.data.PodcastPrefs
import pl.radiodrive.app.data.PodcastSubscription
import pl.radiodrive.app.data.QueuedEpisode
import pl.radiodrive.app.model.AppSettings
import pl.radiodrive.app.model.AppThemeMode
import pl.radiodrive.app.model.OfflineTrack
import pl.radiodrive.app.model.PlayerUiState
import pl.radiodrive.app.model.StartupTabChoice
import pl.radiodrive.app.ui.RemoteSearchUiState
import pl.radiodrive.app.ui.screens.EpisodeListEditorContent
import pl.radiodrive.app.ui.screens.EpisodeSelectionActions
import pl.radiodrive.app.ui.screens.EpisodeSelectionBar
import pl.radiodrive.app.ui.screens.MainScreen
import pl.radiodrive.app.ui.screens.MusicQueue
import pl.radiodrive.app.ui.screens.PodcastActions
import pl.radiodrive.app.ui.screens.PodcastBrowseState
import pl.radiodrive.app.ui.screens.PodcastTabModel
import pl.radiodrive.app.ui.screens.QueueActions
import pl.radiodrive.app.ui.screens.SettingsScreen
import pl.radiodrive.app.ui.screens.SettingsSection
import pl.radiodrive.app.ui.theme.RadioDriveTheme

/**
 * On a narrow phone (360 dp) with large letters (130%) no label is broken inside a word,
 * like "Albu-m" on a button. Every tab, every part of Podcasts and every section of Settings.
 */
@RunWith(AndroidJUnit4::class)
class TextFitTest {
    @get:Rule
    val compose = createAndroidComposeRule<ComponentActivity>()

    private val subs = listOf("Kanał Zero", "Raport o stanie świata", "Rozmowy z pisarzami i naukowcami").mapIndexed { i, t -> PodcastSubscription("https://x.pl/$i", t, "Autor") }
    private val feeds = subs.map { s ->
        PodcastFeed(s, (1..4).map { PodcastEpisode("${s.feedUrl}$it", "Odcinek o sztucznej inteligencji $it", "${s.feedUrl}/$it.mp3", pubDateMs = System.currentTimeMillis() - it * 3_600_000L, durationMs = 5_000_000L) })
    }
    private fun q(i: Int, e: Int) = QueuedEpisode(subs[i], feeds[i].episodes[e])
    private val lists = listOf(EpisodeList(1L, "Na podróż", listOf(q(0, 0), q(1, 0)), onStart = true), EpisodeList(2L, "Najkrótsze z całego tygodnia", rule = EpisodeRule("Publicystyka", days = 7)))

    private fun podcasts(browse: PodcastBrowseState) = PodcastTabModel(
        subscriptions = subs,
        progress = mapOf(q(1, 1).audioUrl to 60_000L),
        browse = browse,
        library = PodcastLibraryState(feeds.associateBy { it.subscription.feedUrl }),
        extras = ExtrasSettings(
            podcastQueue = listOf(q(0, 1), q(1, 1)),
            podcastLists = lists,
            podcastPrefs = mapOf(subs[0].feedUrl to PodcastPrefs(group = "Publicystyka"), subs[1].feedUrl to PodcastPrefs(group = "Świat")),
            podcastInboxSinceMs = 1L,
            podcastSubscribedAt = subs.associate { it.feedUrl to 1L }
        ),
        actions = PodcastActions(search = {}, addByUrl = {}, open = {}, closeFeed = {}, subscribe = {}, unsubscribe = {}, play = { _, _ -> }, markPlayed = { _, _ -> })
    )

    private fun state(tab: StartupTabChoice) = DefaultStations.list.take(6).let {
        PlayerUiState(stations = it, currentStation = it[0], liveTitle = it[0].name, liveSubtitle = it[0].subtitle, settings = AppSettings(showStartupIntro = false, startupTab = tab))
    }

    /** Shows each screen in turn and collects the labels cut inside a word. */
    private fun check(screens: List<Pair<String, @Composable () -> Unit>>) {
        var current by mutableStateOf(0)
        compose.mainClock.autoAdvance = false
        compose.setContent {
            val width = LocalWindowInfo.current.containerSize.width
            CompositionLocalProvider(LocalDensity provides Density(width / 360f, 1.3f)) {
                RadioDriveTheme(themeMode = AppThemeMode.DARK) {
                    Box(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background)) { key(current) { screens[current].second() } }
                }
            }
        }
        val broken = screens.indices.flatMap { i ->
            compose.runOnUiThread { current = i }
            compose.mainClock.advanceTimeBy(1_500)
            brokenWords().map { "${screens[i].first}: $it" }
        }
        assertEquals("", broken.joinToString("\n"))
    }

    private fun brokenWords(): List<String> =
        compose.onAllNodes(SemanticsMatcher.keyIsDefined(SemanticsActions.GetTextLayoutResult), useUnmergedTree = true).fetchSemanticsNodes().mapNotNull { node ->
            val layouts = mutableListOf<TextLayoutResult>()
            node.config[SemanticsActions.GetTextLayoutResult].action?.invoke(layouts)
            val layout = layouts.firstOrNull() ?: return@mapNotNull null
            val text = layout.layoutInput.text.text
            (0 until layout.lineCount - 1).map(layout::getLineEnd)
                .firstOrNull { it in 1 until text.length && text[it - 1].isLetterOrDigit() && text[it].isLetterOrDigit() }
                ?.let { "${text.take(it).takeLast(30)}|${text.drop(it).take(30)}" }
        }

    @Test
    fun wordsAreWholeOnTheTabs() = check(
        StartupTabChoice.entries.map { tab -> tab.name to @Composable { Main(state(tab), podcasts(PodcastBrowseState())) } }
    )

    @Test
    fun wordsAreWholeInPodcasts() = check(
        listOf(
            "Nowe" to PodcastBrowseState(page = PodcastPage.NEW),
            "dzień" to PodcastBrowseState(page = PodcastPage.NEW, inboxDay = LocalDate.now().toEpochDay(), inboxDayPicked = setOf(subs[0].feedUrl)),
            "Podcasty" to PodcastBrowseState(page = PodcastPage.SHOWS),
            "podcast" to PodcastBrowseState(feed = feeds[2]),
            "lista" to PodcastBrowseState(listOpen = 1L),
            "lista, która układa się sama" to PodcastBrowseState(listOpen = 2L),
            "zaznaczanie" to PodcastBrowseState(page = PodcastPage.NEW, selected = listOf(q(0, 0)))
        ).map { (name, browse) -> name to @Composable { Main(state(StartupTabChoice.PODCASTS), podcasts(browse)) } } +
            ("kolejka" to @Composable {
                val tracks = (1..3).map {
                    OfflineTrack("u$it", "Niezapomniany utwór $it", "Orkiestra symfoniczna", "Płyta", folderUriString = "f", folderName = "F", durationMs = 4_000_000L, fileName = "$it.mp3")
                }
                MusicQueue(PlayerUiState(currentQueueTitle = "Najczęściej słuchane w tym roku", currentQueueTracks = tracks, queuePlayOrder = listOf(1, 0, 2)), QueueActions(), {}, {})
            }) +
            ("pasek" to @Composable { EpisodeSelectionBar(12, EpisodeSelectionActions()) }) +
            ("zasady listy" to @Composable {
                val m = podcasts(PodcastBrowseState())
                val rule = EpisodeRule(feeds = listOf(subs[0].feedUrl), maxMinutes = 40, hidden = listOf("x"))
                EpisodeListEditorContent(EpisodeList(2L, "Lista", rule = rule), subs, m.library.feeds, m.extras, m.progress) { _, _ -> }
            })
    )

    @Test
    fun wordsAreWholeInSettings() = check(
        (listOf(null) + SettingsSection.entries).map { s -> "Ustawienia ${s?.name.orEmpty()}" to @Composable { Settings(state(StartupTabChoice.HOME), s) } }
    )
}

@Composable
private fun Main(st: PlayerUiState, podcasts: PodcastTabModel) = MainScreen(
    podcastTab = podcasts,
    state = st,
    remoteSearch = RemoteSearchUiState(),
    feedbackMessage = null,
    onConsumeFeedback = {},
    onExpandUnifiedPlayer = {},
    onOpenEqualizer = {},
    onOpenLyrics = {},
    onOpenAlbumDetail = {},
    onOpenCurrentAlbum = null,
    onQuickBookmark = {},
    onClearRadioHistory = {},
    onSaveHistoryEntryToRadar = {},
    onRemoveSavedRadioTrack = {},
    onOpenLyricsForRawTitle = {},
    onToggleFavoriteStation = {},
    onToggleFavoriteTrack = {},
    onPlayStation = {},
    onPlayFolder = { _, _ -> },
    onPlayQueue = { _, _, _ -> },
    onOpenAudiobookDetail = {},
    onPlayAudiobookQuick = {},
    onOpenAudiobookOptions = {},
    onTogglePlayPause = {},
    onSkipNext = {},
    onSkipPrevious = {},
    onSeekTo = {},
    onSeekDelta = {},
    onTriggerManualAdSkip = {},
    onCancelAdSkip = {},
    onAddFolderClick = {},
    onRemoveFolder = {},
    onRefreshMusicLibrary = {},
    onAddAudiobookFolderClick = {},
    onRemoveAudiobookFolder = {},
    onRefreshAudiobooksLibrary = {},
    onSearchRemoteStations = { _, _, _ -> },
    onAddRemoteStation = {},
    onAddCustomStation = { _, _, _, _ -> },
    onRemoveStation = {},
    onToggleShuffle = {},
    onOpenSettings = {},
    onEnterCarMode = {},
    recentPlays = emptyList()
)

@Composable
private fun Settings(st: PlayerUiState, section: SettingsSection?) = SettingsScreen(
    state = st,
    cacheSizeBytes = 12_000_000L,
    onClose = {},
    onOpenEqualizer = {},
    onAutoSourceEqChange = {},
    onCrossfadeSecondsChange = {},
    onSelectEqPreset = {},
    onCycleRepeatMode = {},
    onToggleShuffle = {},
    onThemeModeChange = {},
    onColorPaletteChange = {},
    onAmoledPureBlackChange = {},
    onTabOrderChange = {},
    onStartupTabChange = {},
    onDefaultMusicCategoryChange = {},
    onDefaultAudiobookFilterChange = {},
    onGridColumnsChange = {},
    onAdSkipEnabledChange = {},
    onAcousticAdDetectionChange = {},
    onAdSkipActionChange = {},
    onAdSkipSecondsChange = {},
    onAdKeywordsChange = {},
    onPatronUrlChange = {},
    onFallbackFolderChange = {},
    onCarKeepScreenOnChange = {},
    onBluetoothAutoPlayChange = {},
    onFetchCoversOnlineChange = {},
    onAudiobookAutoRewindChange = {},
    onAddMusicFolder = {},
    onRemoveMusicFolder = {},
    onAddAudiobookFolder = {},
    onRemoveAudiobookFolder = {},
    onRestoreDefaultStations = {},
    onRefreshAllLibraries = {},
    onClearMetadataCache = {},
    onRefreshBatteryStatus = {},
    initialSection = section
)
