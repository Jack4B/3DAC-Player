@file:OptIn(ExperimentalMaterial3ExpressiveApi::class)

package pl.radiodrive.app.ui.screens

import android.content.res.Configuration
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.displayCutoutPadding
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Article
import androidx.compose.material.icons.automirrored.rounded.List
import androidx.compose.material.icons.automirrored.rounded.MenuBook
import androidx.compose.material.icons.rounded.Album
import androidx.compose.material.icons.rounded.Bookmarks
import androidx.compose.material.icons.rounded.FastForward
import androidx.compose.material.icons.rounded.Podcasts
import androidx.compose.material.icons.rounded.Radio
import androidx.compose.material.icons.rounded.Repeat
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.Timer
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material.icons.automirrored.rounded.Undo
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import coil3.compose.AsyncImage
import dev.chrisbanes.haze.HazeState
import dev.chrisbanes.haze.hazeSource
import java.io.File
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import pl.radiodrive.app.RadioDriveApp
import pl.radiodrive.app.audio.SleepTimer
import pl.radiodrive.app.data.EpisodeBookmark
import pl.radiodrive.app.data.LrcParser
import pl.radiodrive.app.data.LyricLine
import pl.radiodrive.app.data.Place
import pl.radiodrive.app.data.PodcastChapter
import pl.radiodrive.app.data.PodcastCodec
import pl.radiodrive.app.data.RadioLibraryMatch
import pl.radiodrive.app.data.SeriesVolume
import pl.radiodrive.app.data.TranscriptLine
import pl.radiodrive.app.data.YouTubeArtwork
import pl.radiodrive.app.model.Audiobook
import pl.radiodrive.app.model.OfflineTrack
import pl.radiodrive.app.model.PlaybackSource
import pl.radiodrive.app.model.PlayerUiState
import pl.radiodrive.app.model.RadioHistoryEntry
import pl.radiodrive.app.ui.components.DynamicAmbientMeshBackground
import pl.radiodrive.app.ui.components.LocalPlaybackPositionMs
import pl.radiodrive.app.ui.components.PlayerGestureMath
import pl.radiodrive.app.ui.components.heroFade
import pl.radiodrive.app.ui.components.heroProgress
import pl.radiodrive.app.ui.components.rememberDynamicArtworkColors
import pl.radiodrive.app.ui.components.rememberPlayShape
import pl.radiodrive.app.ui.theme.AppShapes
import pl.radiodrive.app.util.TimeFormatters

private val NoSpectrum = FloatArray(16)

/**
 * ONE Unified Full-Screen Player for Radio, Offline Music, and Audiobooks.
 *
 * Rendered directly inside the Activity edge-to-edge container (NOT inside a Dialog)
 * and sized dynamically via BoxWithConstraints so elements NEVER overflow off-screen
 * on any phone (tested against Realme GT 7T tall displays, gesture nav, and font scaling).
 */
/** The podcast episode playing now, for podcast-specific player actions. */
data class PlayerPodcastInfo(
    val podcastTitle: String,
    val description: String,
    val pubDateMs: Long,
    /** A single YouTube video from a shared link (e.g. a music video): keeps "Tekst". */
    val isSingleVideo: Boolean,
    val isYouTube: Boolean = false,
    /** The speed set for this podcast. */
    val speed: Float = 1f,
    val skipSilence: Boolean = false,
    /** In the episode's own time. */
    val chapters: List<PodcastChapter> = emptyList(),
    /** The podcast gives this episode's transcript. */
    val hasTranscript: Boolean = false
) {
    /**
     * Episode time per player time: a sped-up YouTube stream is shorter than the video, so its
     * seek bar runs in played time; other podcasts keep the episode's time at any speed.
     */
    val timeFactor: Float get() = if (isYouTube) speed.coerceAtLeast(0.1f) else 1f
}

@Composable
fun UnifiedPlayerScreen(
    state: PlayerUiState,
    podcastInfo: PlayerPodcastInfo? = null,
    /** After the end of a book: the next volume of its series. */
    nextVolume: SeriesVolume? = null,
    /** This episode's transcript, null while it is being loaded; asked for with [onLoadTranscript]. */
    transcript: List<TranscriptLine>? = null,
    onLoadTranscript: () -> Unit = {},
    /** The description is being read: the whole one is wanted. */
    onReadDescription: () -> Unit = {},
    onOpenPodcast: (() -> Unit)? = null,
    onSetPodcastSpeed: (Float) -> Unit = {},
    onSetPodcastSkipSilence: (Boolean) -> Unit = {},
    /** Sleep timer: stop at the end of the current chapter; gets the chapter starts. */
    onSleepAtEpisodeChapterEnd: (List<Long>) -> Unit = {},
    /** Saved moments of the episode playing now. */
    episodeBookmarks: List<EpisodeBookmark> = emptyList(),
    onAddEpisodeBookmark: (String) -> Unit = {},
    onDeleteEpisodeBookmark: (Long) -> Unit = {},
    /** Places of this book or episode that jumps left behind. */
    places: List<Place> = emptyList(),
    onGoToPlace: (Place) -> Unit = {},
    voiceLeveling: Boolean = false,
    onSetVoiceLeveling: (Boolean) -> Unit = {},
    inlineSyncedLyrics: List<LyricLine> = emptyList(),
    /** Read only while drawing: it changes about forty times a second. */
    liveSpectrum: () -> FloatArray = { NoSpectrum },
    /** The words of the song on the whole screen. */
    onOpenFullLyrics: () -> Unit = {},
    radioLibraryMatch: RadioLibraryMatch? = null,
    onPlayRadioLibraryMatch: ((OfflineTrack) -> Unit)? = null,
    onCycleAbLoop: () -> Unit = {},
    onCollapse: () -> Unit,
    onEnterCarMode: () -> Unit,
    onTogglePlayPause: () -> Unit,
    onSkipNext: () -> Unit,
    onSkipPrevious: () -> Unit,
    onSeekTo: (Long) -> Unit,
    onSeekDelta: (Long) -> Unit,
    onToggleShuffle: () -> Unit,
    onCycleRepeatMode: () -> Unit,
    /** The place in the queue, and whether a paused player should start. */
    onJumpToQueueIndex: (Int, Boolean) -> Unit,
    onOpenEqualizer: () -> Unit,
    onOpenLyrics: () -> Unit,
    onOpenCurrentAlbum: (() -> Unit)?,
    onOpenCurrentBookDetail: (() -> Unit)?,
    onToggleCurrentFavorite: (() -> Unit)?,
    onTriggerManualAdSkip: () -> Unit,
    onCancelAdSkip: () -> Unit,
    onPlayAudiobookChapter: (Audiobook, Int, Long) -> Unit,
    onSetAudiobookSpeed: (Float) -> Unit,
    onSetAudiobookAudioFx: (String, Boolean, Int) -> Unit,
    onSetSleepTimerMinutes: (Int) -> Unit,
    onAddBookmark: (String) -> Unit,
    onDeleteBookmark: (Long) -> Unit,
    onOpenBookOptions: (Audiobook) -> Unit,
    onOpenSettings: () -> Unit,
    onRadioGoLive: () -> Unit = {},
    onRadioSaveSong: () -> Unit = {},
    /** "Historia" of the radio. */
    onClearRadioHistory: () -> Unit = {},
    onSaveHistoryEntryToRadar: (RadioHistoryEntry) -> Unit = {},
    onRemoveSavedRadioTrack: (String) -> Unit = {},
    onOpenLyricsForRawTitle: (String) -> Unit = {}
) {
    val livePositionMs = LocalPlaybackPositionMs.current.value
    val isRadio = state.activeSource == PlaybackSource.RADIO
    val isMusic = state.activeSource == PlaybackSource.OFFLINE
    val isBook = state.activeSource == PlaybackSource.AUDIOBOOK
    val book = state.currentAudiobook
    val isAdBusy = state.adGuard.isStrippingPreRoll || state.adGuard.isSkippingAd
    val isCurrentFavorite = when (state.activeSource) {
        PlaybackSource.RADIO -> state.currentStation?.id?.let { it in state.settings.favoriteStationIds } ?: false
        PlaybackSource.OFFLINE -> state.currentTrack?.uriString?.let { it in state.settings.favoriteTrackUris } ?: false
        PlaybackSource.AUDIOBOOK -> false
    }
    val playShape = rememberPlayShape(state.isPlaying)
    val spectrum by rememberUpdatedState(liveSpectrum)
    val hasSpectrum by remember { derivedStateOf { spectrum().any { it > 0.005f } } }
    val openProgress = heroProgress()

    val remotePlayback = (LocalContext.current.applicationContext as? RadioDriveApp)?.remotePlayback
    val remoteState = remotePlayback?.state?.collectAsStateWithLifecycle()?.value
    var sheet by remember { mutableStateOf<PlayerSheet?>(null) }
    val openSheet: (PlayerSheet?) -> Unit = { sheet = it }
    val isEpisode = isMusic && podcastInfo != null && !podcastInfo.isSingleVideo
    // A video's picture is wide: show all of it instead of a square cut out of the middle.
    val isWideArt = isMusic && podcastInfo?.isYouTube == true && YouTubeArtwork.isVideoThumbnail(state.liveArtworkPath)
    val episodeChapters = if (isEpisode) podcastInfo.chapters else emptyList()
    val episodeTimeMs = (livePositionMs * (podcastInfo?.timeFactor ?: 1f)).toLong()
    val episodeChapterIdx = PodcastCodec.chapterAt(episodeChapters, episodeTimeMs)
    val seekToChapter: (Int) -> Unit = { idx ->
        episodeChapters.getOrNull(idx)?.let { onSeekTo((it.startMs / (podcastInfo?.timeFactor ?: 1f)).toLong()) }
    }
    var tapFeedbackLabel by remember { mutableStateOf<String?>(null) }
    val feedbackScope = rememberCoroutineScope()
    val showTapFeedback: (String) -> Unit = { label ->
        tapFeedbackLabel = label
        feedbackScope.launch {
            delay(700L)
            if (tapFeedbackLabel == label) tapFeedbackLabel = null
        }
    }

    val activeChapterIdx = if (book != null) {
        state.currentChapterIndex.coerceIn(0, book.chapters.lastIndex.coerceAtLeast(0))
    } else 0
    val activeChapter = book?.chapters?.getOrNull(activeChapterIdx)

    val liveRemainingBookMs = remember(book, activeChapterIdx, livePositionMs) {
        if (book == null) 0L
        else {
            val before = book.chapters.take(activeChapterIdx).sumOf { it.durationMs.coerceAtLeast(0L) }
            (book.totalDurationMs - (before + livePositionMs)).coerceAtLeast(0L)
        }
    }

    val bgColor = MaterialTheme.colorScheme.background
    val hasValidBgArt = state.liveArtworkPath.isNotBlank() && (
        state.liveArtworkPath.startsWith("http") || File(state.liveArtworkPath).exists()
    )
    val hazeState = remember { HazeState() }
    val neighbours = remember(state.activeSource, state.currentStation?.id, state.stations, state.currentQueueTracks, state.previousQueueIndex, state.nextQueueIndex) {
        coverNeighbours(state)
    }
    val dynamicColors = rememberDynamicArtworkColors(
        artworkPathOrUrl = state.liveArtworkPath,
        brandColorHex = if (isRadio) state.currentStation?.brandColorHex else null,
        defaultPrimary = MaterialTheme.colorScheme.primary
    )
    val inlineLyricIdx = remember(inlineSyncedLyrics, livePositionMs, isMusic) {
        if (isMusic && inlineSyncedLyrics.isNotEmpty()) {
            LrcParser.activeLineIndex(inlineSyncedLyrics, livePositionMs)
        } else -1
    }

    val density = LocalDensity.current
    val isLandscape = LocalConfiguration.current.orientation == Configuration.ORIENTATION_LANDSCAPE
    val collapseThresholdPx = with(density) { 120.dp.toPx() }
    val fastFlickDeltaPx = with(density) { 8.dp.toPx() }
    val scope = rememberCoroutineScope()
    val dragOffsetY = remember { Animatable(0f) }
    var lastDragDeltaY by remember { mutableFloatStateOf(0f) }

    val currentOffsetY = dragOffsetY.value
    val collapseScale = PlayerGestureMath.computeCollapseScale(currentOffsetY, collapseThresholdPx)
    val topCornerDp = PlayerGestureMath.computeCollapseCornerDp(currentOffsetY, collapseThresholdPx).dp
    val backdropAlpha = PlayerGestureMath.computeBackdropAlpha(currentOffsetY, collapseThresholdPx)

    Box(
        modifier = Modifier
            .fillMaxSize()
            .drawBehind { drawRect(Color.Black, alpha = backdropAlpha * openProgress()) }
            .pointerInput(collapseThresholdPx, fastFlickDeltaPx) {
                detectVerticalDragGestures(
                    onDragStart = { lastDragDeltaY = 0f },
                    onVerticalDrag = { _, dragAmount ->
                        lastDragDeltaY = dragAmount
                        val next = (dragOffsetY.value + dragAmount).coerceAtLeast(0f)
                        scope.launch { dragOffsetY.snapTo(next) }
                    },
                    onDragEnd = {
                        if (PlayerGestureMath.shouldCollapseOnRelease(
                                offsetY = dragOffsetY.value,
                                lastDeltaY = lastDragDeltaY,
                                collapseThresholdPx = collapseThresholdPx,
                                fastFlickDeltaPx = fastFlickDeltaPx
                            )
                        ) {
                            onCollapse()
                        } else {
                            scope.launch {
                                dragOffsetY.animateTo(
                                    targetValue = 0f,
                                    animationSpec = spring(
                                        dampingRatio = Spring.DampingRatioMediumBouncy,
                                        stiffness = Spring.StiffnessMedium
                                    )
                                )
                            }
                        }
                    },
                    onDragCancel = {
                        scope.launch {
                            dragOffsetY.animateTo(0f, spring(stiffness = Spring.StiffnessMedium))
                        }
                    }
                )
            }
    ) {
    Surface(
        color = Color.Transparent,
        contentColor = MaterialTheme.colorScheme.onBackground,
        shape = RoundedCornerShape(topStart = topCornerDp, topEnd = topCornerDp),
        modifier = Modifier
            .fillMaxSize()
            .graphicsLayer {
                // pulled down and let go: on its way to the mini-player it leaves this behind
                val open = openProgress()
                translationY = currentOffsetY * open
                val scale = 1f - (1f - collapseScale) * open
                scaleX = scale
                scaleY = scale
            }
    ) {
        Box(modifier = Modifier.fillMaxSize()) {
            // What the glass bar of buttons shows through: the moving colours of the cover
            Box(Modifier.fillMaxSize().heroFade(0f, 0.25f).background(bgColor).hazeSource(hazeState)) {
            DynamicAmbientMeshBackground(
                colors = dynamicColors,
                isPlaying = state.isPlaying
            )

            // Subtle atmospheric blurred artwork/logo layer blended into the mesh
            if (hasValidBgArt) {
                val model: Any = if (state.liveArtworkPath.startsWith("http")) {
                    state.liveArtworkPath
                } else File(state.liveArtworkPath)
                AsyncImage(
                    model = model,
                    contentDescription = null,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier
                        .fillMaxSize()
                        .blur(40.dp)
                        .alpha(0.18f)
                )
            }
            }

            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .statusBarsPadding()
                    .navigationBarsPadding()
                    .displayCutoutPadding()
                    .padding(horizontal = if (isLandscape) 16.dp else 20.dp, vertical = if (isLandscape) 2.dp else 6.dp),
                verticalArrangement = Arrangement.SpaceBetween
            ) {
                PlayerTopBar(
                    state = state,
                    podcastInfo = podcastInfo,
                    onCollapse = onCollapse,
                    onToggleCurrentFavorite = onToggleCurrentFavorite,
                    isRadio = isRadio,
                    isMusic = isMusic,
                    isBook = isBook,
                    isAdBusy = isAdBusy,
                    isCurrentFavorite = isCurrentFavorite,
                    remotePlayback = remotePlayback,
                    remoteState = remoteState,
                    openSheet = openSheet,
                    isEpisode = isEpisode,
                    isLandscape = isLandscape
                )

                // Active sleep timer pill
                if (state.sleepTimerRemainingSec != 0) {
                    Surface(
                        onClick = { openSheet(PlayerSheet.SLEEP) },
                        shape = AppShapes.pill,
                        color = MaterialTheme.colorScheme.primaryContainer,
                        modifier = Modifier.align(Alignment.CenterHorizontally).heroFade()
                    ) {
                        Text(
                            text = when {
                                state.sleepTimerRemainingSec < 0 -> when {
                                    state.sleepTimerRemainingSec == SleepTimer.END_OF_EPISODE_CHAPTER || isBook -> "Timer snu: koniec rozdziału"
                                    isEpisode -> "Timer snu: koniec odcinka"
                                    else -> "Timer snu: koniec utworu"
                                }
                                state.sleepTimerRemainingSec in 1..30 -> "Wyciszanie · ${state.sleepTimerRemainingSec} s"
                                else -> "Timer snu: ${TimeFormatters.formatSeconds(state.sleepTimerRemainingSec)}"
                            },
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onPrimaryContainer,
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 4.dp)
                        )
                    }
                }

                state.jumpBack?.let { place ->
                    JumpBackPill(place, onClick = { onGoToPlace(place) }, modifier = Modifier.align(Alignment.CenterHorizontally).padding(top = 4.dp).heroFade())
                }

                val coverStage: @Composable (Modifier) -> Unit = { stageModifier ->
                    PlayerCover(
                        state = state,
                        liveSpectrum = liveSpectrum,
                        onTogglePlayPause = onTogglePlayPause,
                        onSkipNext = onSkipNext,
                        onSkipPrevious = onSkipPrevious,
                        onSeekDelta = onSeekDelta,
                        onJumpToQueueIndex = onJumpToQueueIndex,
                        onOpenBookOptions = onOpenBookOptions,
                        isRadio = isRadio,
                        isMusic = isMusic,
                        isBook = isBook,
                        book = book,
                        hasSpectrum = hasSpectrum,
                        isEpisode = isEpisode,
                        isWideArt = isWideArt,
                        tapFeedbackLabel = tapFeedbackLabel,
                        showTapFeedback = showTapFeedback,
                        liveRemainingBookMs = liveRemainingBookMs,
                        neighbours = neighbours,
                        dynamicColors = dynamicColors,
                        isLandscape = isLandscape,
                        modifier = stageModifier
                    )
                }

                val controlsStage: @Composable () -> Unit = {
                    PlayerTitles(
                        state = state,
                        podcastInfo = podcastInfo,
                        nextVolume = nextVolume,
                        onOpenPodcast = onOpenPodcast,
                        inlineSyncedLyrics = inlineSyncedLyrics,
                        onOpenFullLyrics = onOpenFullLyrics,
                        radioLibraryMatch = radioLibraryMatch,
                        onPlayRadioLibraryMatch = onPlayRadioLibraryMatch,
                        onCycleAbLoop = onCycleAbLoop,
                        onOpenEqualizer = onOpenEqualizer,
                        onOpenCurrentAlbum = onOpenCurrentAlbum,
                        onOpenCurrentBookDetail = onOpenCurrentBookDetail,
                        onPlayAudiobookChapter = onPlayAudiobookChapter,
                        isRadio = isRadio,
                        isMusic = isMusic,
                        isBook = isBook,
                        book = book,
                        openSheet = openSheet,
                        isEpisode = isEpisode,
                        episodeChapters = episodeChapters,
                        episodeTimeMs = episodeTimeMs,
                        episodeChapterIdx = episodeChapterIdx,
                        seekToChapter = seekToChapter,
                        activeChapterIdx = activeChapterIdx,
                        activeChapter = activeChapter,
                        dynamicColors = dynamicColors,
                        inlineLyricIdx = inlineLyricIdx,
                        isLandscape = isLandscape
                    )

                    Spacer(modifier = Modifier.height(if (isLandscape) 6.dp else 8.dp))

                    PlayerProgress(
                        state = state,
                        onSeekTo = onSeekTo,
                        onSeekDelta = onSeekDelta,
                        onTriggerManualAdSkip = onTriggerManualAdSkip,
                        onCancelAdSkip = onCancelAdSkip,
                        onRadioGoLive = onRadioGoLive,
                        onRadioSaveSong = onRadioSaveSong,
                        livePositionMs = livePositionMs,
                        isRadio = isRadio,
                        isBook = isBook,
                        book = book,
                        isAdBusy = isAdBusy,
                        activeChapter = activeChapter,
                        isLandscape = isLandscape
                    )

                    Spacer(modifier = Modifier.height(if (isLandscape) 6.dp else 10.dp))

                    PlayerTransport(
                        state = state,
                        onTogglePlayPause = onTogglePlayPause,
                        onSkipNext = onSkipNext,
                        onSkipPrevious = onSkipPrevious,
                        onSeekDelta = onSeekDelta,
                        onToggleShuffle = onToggleShuffle,
                        onCycleRepeatMode = onCycleRepeatMode,
                        showTapFeedback = showTapFeedback,
                        isBook = isBook,
                        playShape = playShape,
                        isEpisode = isEpisode,
                        hasPlayOrder = isMusic && podcastInfo == null,
                        isLandscape = isLandscape
                    )

                    Spacer(modifier = Modifier.height(if (isLandscape) 6.dp else 8.dp))

                    PlayerActionBar(
                        state = state,
                        podcastInfo = podcastInfo,
                        onEnterCarMode = onEnterCarMode,
                        onOpenEqualizer = onOpenEqualizer,
                        onOpenLyrics = onOpenLyrics,
                        isRadio = isRadio,
                        book = book.takeIf { isBook },
                        openSheet = openSheet,
                        isEpisode = isEpisode,
                        hazeState = hazeState,
                        isLandscape = isLandscape
                    )
                }

                if (isLandscape) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .weight(1f)
                            .padding(top = 2.dp),
                        horizontalArrangement = Arrangement.spacedBy(18.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        coverStage(
                            Modifier
                                .weight(0.42f)
                                .fillMaxHeight()
                        )
                        Column(
                            modifier = Modifier
                                .weight(0.58f)
                                .fillMaxHeight()
                                .verticalScroll(rememberScrollState()),
                            verticalArrangement = Arrangement.Center,
                            horizontalAlignment = Alignment.CenterHorizontally
                        ) {
                            Column(Modifier.fillMaxWidth().heroFade(), horizontalAlignment = Alignment.CenterHorizontally) { controlsStage() }
                        }
                    }
                } else {
                    coverStage(
                        Modifier
                            .fillMaxWidth()
                            .weight(1f)
                            .padding(vertical = 8.dp)
                    )
                    Column(Modifier.fillMaxWidth().heroFade(), horizontalAlignment = Alignment.CenterHorizontally) { controlsStage() }
                }
            }
        }
    }
    }

    // Sub-sheets for Audiobook / Sleep Timer
    if (sheet == PlayerSheet.CHAPTERS && book != null) {
        UnifiedChaptersSheet(
            book = book,
            activeChapterIdx = activeChapterIdx,
            currentPositionMs = livePositionMs,
            onSelectChapter = { idx ->
                onPlayAudiobookChapter(book, idx, 0L)
                openSheet(null)
            },
            onDismiss = { openSheet(null) }
        )
    }

    if (sheet == PlayerSheet.BOOKMARKS && book != null) {
        UnifiedBookmarksSheet(
            book = book,
            onJumpBookmark = { chIdx, posMs ->
                onPlayAudiobookChapter(book, chIdx, posMs)
                openSheet(null)
            },
            onAddBookmark = onAddBookmark,
            onDeleteBookmark = onDeleteBookmark,
            onDismiss = { openSheet(null) }
        )
    }

    if (sheet == PlayerSheet.SPEED && book != null) {
        UnifiedSpeedAudioSheet(
            speed = state.playbackSpeed,
            skipSilence = state.skipSilence,
            gainDb = state.loudnessGainDb,
            onSpeedChange = onSetAudiobookSpeed,
            onAudioFxChange = { skip, gain -> onSetAudiobookAudioFx(book.id, skip, gain) },
            onDismiss = { openSheet(null) }
        )
    }

    if (sheet == PlayerSheet.REMOTE && remotePlayback != null) {
        RemotePlaybackSheet(remote = remotePlayback, onDismiss = { openSheet(null) })
    }
    if (sheet == PlayerSheet.SLEEP) {
        UnifiedSleepTimerSheet(
            activeRemainingSec = state.sleepTimerRemainingSec,
            includeEndOfChapter = !isRadio,
            endLabel = if (isBook) "Koniec rozdziału" else if (isEpisode) "Koniec odcinka" else "Koniec utworu",
            // in the last chapter it would be the same as the end of the episode
            includeEpisodeChapter = episodeChapterIdx < episodeChapters.lastIndex,
            onSelectMinutes = { mins ->
                if (mins == SleepTimer.END_OF_EPISODE_CHAPTER) onSleepAtEpisodeChapterEnd(episodeChapters.map { it.startMs })
                else onSetSleepTimerMinutes(mins)
                openSheet(null)
            },
            onDismiss = { openSheet(null) }
        )
    }

    if (sheet == PlayerSheet.EPISODE_INFO && podcastInfo != null) {
        LaunchedEffect(state.currentTrack?.uriString) { onReadDescription() }
        EpisodeInfoSheet(
            title = state.liveTitle,
            info = podcastInfo,
            onOpenPodcast = onOpenPodcast?.let { open -> { openSheet(null); open() } },
            onOpenTranscript = if (podcastInfo.hasTranscript) ({ openSheet(PlayerSheet.TRANSCRIPT); onLoadTranscript() }) else null,
            onDismiss = { openSheet(null) }
        )
    }

    if (sheet == PlayerSheet.EPISODE_SPEED && isEpisode) {
        EpisodeSpeedSheet(
            podcastInfo.podcastTitle, podcastInfo.speed, onSetPodcastSpeed, voiceLeveling, onSetVoiceLeveling,
            // YouTube's own player sets the pace
            skipSilence = podcastInfo.skipSilence.takeUnless { podcastInfo.isYouTube },
            onSkipSilence = onSetPodcastSkipSilence
        ) { openSheet(null) }
    }
    if (sheet == PlayerSheet.EPISODE_BOOKMARKS && isEpisode) {
        EpisodeBookmarksSheet(
            bookmarks = episodeBookmarks,
            onPlay = { b -> onSeekTo((b.positionMs / podcastInfo.timeFactor).toLong()); openSheet(null) },
            onDelete = onDeleteEpisodeBookmark,
            onDismiss = { openSheet(null) },
            onAdd = onAddEpisodeBookmark
        )
    }
    if (sheet == PlayerSheet.TRANSCRIPT && podcastInfo?.hasTranscript == true) {
        // the next episode starts while it is open
        LaunchedEffect(state.currentTrack?.uriString) { onLoadTranscript() }
        TranscriptSheet(
            lines = transcript,
            positionMs = episodeTimeMs,
            onSeek = { onSeekTo((it / podcastInfo.timeFactor).toLong()) },
            onRetry = onLoadTranscript,
            onDismiss = { openSheet(null) }
        )
    }
    if (sheet == PlayerSheet.EPISODE_CHAPTERS && episodeChapters.isNotEmpty()) {
        EpisodeChaptersSheet(episodeChapters, episodeChapterIdx, onSelect = { seekToChapter(it); openSheet(null) }) { openSheet(null) }
    }

    if (sheet == PlayerSheet.PLACES && places.isNotEmpty()) {
        PlacesSheet(places, onGo = { openSheet(null); onGoToPlace(it) }, onDismiss = { openSheet(null) })
    }

    if (sheet == PlayerSheet.RADIO_HISTORY) {
        RadioHistorySheet(
            entries = state.radioHistory,
            savedTracks = state.savedRadioTracks,
            onDismiss = { openSheet(null) },
            onClearHistory = onClearRadioHistory,
            onSaveEntryToRadar = onSaveHistoryEntryToRadar,
            onRemoveSavedTrack = onRemoveSavedRadioTrack,
            onOpenLyrics = { openSheet(null); onOpenLyricsForRawTitle(it) },
            onCopied = { showTapFeedback("Skopiowano") }
        )
    }

    if (sheet == PlayerSheet.MORE) {
        fun action(icon: ImageVector, title: String, about: String, onClick: () -> Unit) =
            PlayerMoreAction(icon, title, about) { openSheet(null); onClick() }
        PlayerMoreSheet(
            title = state.liveTitle,
            actions = buildList {
                if (isRadio && !state.offersAdSkip) {
                    add(action(Icons.Rounded.FastForward, "Pomiń reklamę", "Gdyby się jednak trafiła: ${state.settings.adSkipAction.shortPl}", onTriggerManualAdSkip))
                }
                if (isEpisode) {
                    add(PlayerMoreAction(Icons.Rounded.Bookmarks, "Zakładki (${episodeBookmarks.size})", "Zapisane miejsca w tym odcinku") { openSheet(PlayerSheet.EPISODE_BOOKMARKS) })
                    if (podcastInfo.hasTranscript) {
                        add(PlayerMoreAction(Icons.AutoMirrored.Rounded.Article, "Tekst odcinka", "Czytaj razem z dźwiękiem") { openSheet(PlayerSheet.TRANSCRIPT) })
                    }
                    if (onOpenPodcast != null) add(action(Icons.Rounded.Podcasts, "Strona podcastu", podcastInfo.podcastTitle, onOpenPodcast))
                } else if (!isRadio) {
                    val from = state.abLoopStartMs
                    add(
                        action(
                            Icons.Rounded.Repeat, "Pętla A–B",
                            when {
                                from == null -> "Powtarza fragment. Zacznij go w tym miejscu"
                                state.abLoopEndMs == null -> "Zakończ fragment w tym miejscu"
                                else -> "Wyłącz powtarzanie fragmentu"
                            },
                            onCycleAbLoop
                        )
                    )
                }
                if (places.isNotEmpty() && (isBook || isEpisode)) {
                    add(PlayerMoreAction(Icons.AutoMirrored.Rounded.Undo, "Poprzednie miejsca (${places.size})", "Wróć tam, gdzie było przed skokiem") { openSheet(PlayerSheet.PLACES) })
                }
                if (isMusic && podcastInfo == null && onOpenCurrentAlbum != null) {
                    add(action(Icons.Rounded.Album, "Album", state.currentTrack?.album?.ifBlank { null } ?: "Wszystkie utwory", onOpenCurrentAlbum))
                }
                if (isBook && book != null) {
                    if (onOpenCurrentBookDetail != null) add(action(Icons.AutoMirrored.Rounded.MenuBook, "Opis i rozdziały", book.author, onOpenCurrentBookDetail))
                    add(action(Icons.Rounded.Tune, "Opcje książki", "Okładka, cykl, postęp, dzielenie na części") { onOpenBookOptions(book) })
                }
                add(action(Icons.Rounded.Settings, "Ustawienia", "Cała aplikacja", onOpenSettings))
            },
            hint = if (isBook || isEpisode) "Przytrzymaj cofanie lub przewijanie w odtwarzaczu, aby przeskoczyć o minutę." else "",
            onDismiss = { openSheet(null) }
        )
    }

    if (sheet == PlayerSheet.QUEUE && state.currentQueueTracks.isNotEmpty()) {
        UnifiedMusicQueueSheet(
            queueTitle = state.currentQueueTitle,
            tracks = state.currentQueueTracks,
            currentIndex = state.currentQueueIndex,
            onSelectTrack = { idx ->
                onJumpToQueueIndex(idx, true)
                openSheet(null)
            },
            onDismiss = { openSheet(null) }
        )
    }
}

/** The covers on both sides of the one that plays. */
internal data class NeighbourCover(val artwork: String, val label: String, val brandColor: Long? = null)

/** Previous and next; null where a swipe leads nowhere (one song, one station, a book). */
internal fun coverNeighbours(state: PlayerUiState): Pair<NeighbourCover?, NeighbourCover?> = when (state.activeSource) {
    PlaybackSource.OFFLINE -> {
        fun at(index: Int) = state.currentQueueTracks.getOrNull(index)?.let { NeighbourCover(it.artworkPath, state.currentQueueTitle.ifBlank { "MP3" }) }
        at(state.previousQueueIndex) to at(state.nextQueueIndex)
    }
    PlaybackSource.RADIO -> {
        val index = state.stations.indexOfFirst { it.id == state.currentStation?.id }
        // the order "next" goes in, round the ends
        fun at(step: Int) = state.stations.takeIf { index >= 0 && it.size > 1 }?.let { it[(index + step).mod(it.size)] }
            ?.let { NeighbourCover(it.faviconUrl, it.code, it.brandColorHex) }
        at(-1) to at(1)
    }
    PlaybackSource.AUDIOBOOK -> null to null
}

