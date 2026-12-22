@file:OptIn(ExperimentalMaterial3ExpressiveApi::class)

package pl.radiodrive.app.ui.screens

import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.contentDescription
import pl.radiodrive.app.ui.components.LocalPlaybackPositionMs
import android.content.res.Configuration
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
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
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Article
import androidx.compose.material.icons.automirrored.rounded.List
import androidx.compose.material.icons.automirrored.rounded.MenuBook
import androidx.compose.material.icons.automirrored.rounded.QueueMusic
import androidx.compose.material.icons.automirrored.rounded.VolumeUp
import androidx.compose.material.icons.rounded.Album
import androidx.compose.material3.TextButton
import androidx.compose.material.icons.rounded.Podcasts
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.BookmarkAdd
import androidx.compose.material.icons.rounded.BookmarkBorder
import androidx.compose.material.icons.rounded.Bookmarks
import androidx.compose.material.icons.rounded.ChevronLeft
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.DirectionsCar
import androidx.compose.material.icons.rounded.Equalizer
import androidx.compose.material.icons.rounded.FastForward
import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.material.icons.rounded.FavoriteBorder
import androidx.compose.material.icons.rounded.Forward30
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.Lyrics
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Radio
import androidx.compose.material.icons.rounded.Repeat
import androidx.compose.material.icons.rounded.RepeatOne
import androidx.compose.material.icons.rounded.Replay30
import androidx.compose.material.icons.rounded.SaveAlt
import androidx.compose.material.icons.rounded.Shuffle
import androidx.compose.material.icons.rounded.SkipNext
import androidx.compose.material.icons.rounded.SkipPrevious
import androidx.compose.material.icons.rounded.Speed
import androidx.compose.material.icons.rounded.Timer
import androidx.compose.material.icons.rounded.Cast
import androidx.compose.material.icons.rounded.CastConnected
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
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
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil3.compose.AsyncImage
import dev.chrisbanes.haze.HazeState
import dev.chrisbanes.haze.hazeSource
import pl.radiodrive.app.ui.components.Back15Icon
import pl.radiodrive.app.ui.components.CoverPager
import pl.radiodrive.app.ui.components.appGlass
import pl.radiodrive.app.ui.components.heroFade
import pl.radiodrive.app.ui.components.heroProgress
import pl.radiodrive.app.ui.components.heroTarget
import pl.radiodrive.app.ui.components.rememberPlayShape
import pl.radiodrive.app.util.stableKeys
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.platform.testTag
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import pl.radiodrive.app.data.LrcParser
import pl.radiodrive.app.data.LyricLine
import pl.radiodrive.app.data.RadioLibraryMatch
import pl.radiodrive.app.model.Audiobook
import pl.radiodrive.app.model.PlaybackSource
import pl.radiodrive.app.model.PlayerUiState
import pl.radiodrive.app.model.RepeatModeOption
import pl.radiodrive.app.ui.components.AnimatedAudioBars
import pl.radiodrive.app.ui.components.CoverArtworkBox
import pl.radiodrive.app.ui.components.DynamicAmbientMeshBackground
import pl.radiodrive.app.ui.components.PlayerGestureMath
import pl.radiodrive.app.ui.components.PrecisionSeekBar
import pl.radiodrive.app.ui.components.rememberDynamicArtworkColors
import pl.radiodrive.app.util.TimeFormatters
import pl.radiodrive.app.audio.SleepTimer
import java.io.File
import java.util.Locale
import pl.radiodrive.app.ui.components.rememberExpandedSheetState
import pl.radiodrive.app.ui.components.ValueSlider
import pl.radiodrive.app.ui.theme.AppShapes
import pl.radiodrive.app.ui.theme.Corners

private val NoSpectrum = FloatArray(16)
private val UnifiedGainOptions = listOf(0 to "0 dB", 3 to "+3 dB", 6 to "+6 dB", 9 to "+9 dB")
private val UnifiedSleepPresets = listOf(
    0 to "Wyłącz",
    SleepTimer.END_OF_EPISODE_CHAPTER to "Koniec rozdziału",
    SleepTimer.END_OF_ITEM to "Koniec rozdziału",
    15 to "15 min",
    30 to "30 min",
    45 to "45 min",
    60 to "60 min"
)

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
    val chapters: List<pl.radiodrive.app.data.PodcastChapter> = emptyList(),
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
    nextVolume: pl.radiodrive.app.data.SeriesVolume? = null,
    /** This episode's transcript, null while it is being loaded; asked for with [onLoadTranscript]. */
    transcript: List<pl.radiodrive.app.data.TranscriptLine>? = null,
    onLoadTranscript: () -> Unit = {},
    onOpenPodcast: (() -> Unit)? = null,
    onSetPodcastSpeed: (Float) -> Unit = {},
    onSetPodcastSkipSilence: (Boolean) -> Unit = {},
    /** Sleep timer: stop at the end of the current chapter; gets the chapter starts. */
    onSleepAtEpisodeChapterEnd: (List<Long>) -> Unit = {},
    /** Saved moments of the episode playing now. */
    episodeBookmarks: List<pl.radiodrive.app.data.EpisodeBookmark> = emptyList(),
    onAddEpisodeBookmark: (String) -> Unit = {},
    onDeleteEpisodeBookmark: (Long) -> Unit = {},
    voiceLeveling: Boolean = false,
    onSetVoiceLeveling: (Boolean) -> Unit = {},
    inlineSyncedLyrics: List<LyricLine> = emptyList(),
    /** Read only while drawing: it changes about forty times a second. */
    liveSpectrum: () -> FloatArray = { NoSpectrum },
    /** The words of the song on the whole screen. */
    onOpenFullLyrics: () -> Unit = {},
    radioLibraryMatch: RadioLibraryMatch? = null,
    onPlayRadioLibraryMatch: ((pl.radiodrive.app.model.OfflineTrack) -> Unit)? = null,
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
    onRadioSaveSong: () -> Unit = {}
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

    var showChaptersSheet by remember { mutableStateOf(false) }
    var showBookmarksSheet by remember { mutableStateOf(false) }
    var showSpeedSheet by remember { mutableStateOf(false) }
    var showSleepSheet by remember { mutableStateOf(false) }
    var showRemoteSheet by remember { mutableStateOf(false) }
    val remotePlayback = (androidx.compose.ui.platform.LocalContext.current.applicationContext as? pl.radiodrive.app.RadioDriveApp)?.remotePlayback
    val remoteState = remotePlayback?.state?.collectAsStateWithLifecycle()?.value
    var showQueueSheet by remember { mutableStateOf(false) }
    var showEpisodeInfo by remember { mutableStateOf(false) }
    var showEpisodeChapters by remember { mutableStateOf(false) }
    var showTranscript by remember { mutableStateOf(false) }
    var showEpisodeSpeed by remember { mutableStateOf(false) }
    var showEpisodeBookmarks by remember { mutableStateOf(false) }
    val isEpisode = isMusic && podcastInfo != null && !podcastInfo.isSingleVideo
    // A video's picture is wide: show all of it instead of a square cut out of the middle.
    val isWideArt = isMusic && podcastInfo?.isYouTube == true && pl.radiodrive.app.data.YouTubeArtwork.isVideoThumbnail(state.liveArtworkPath)
    val episodeChapters = if (isEpisode) podcastInfo.chapters else emptyList()
    val episodeTimeMs = (livePositionMs * (podcastInfo?.timeFactor ?: 1f)).toLong()
    val episodeChapterIdx = pl.radiodrive.app.data.PodcastCodec.chapterAt(episodeChapters, episodeTimeMs)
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
                // ==================== 1. SWIPE-DOWN HANDLE + UNIFIED TOP TOOLBAR ====================
                Column(
                    modifier = Modifier.fillMaxWidth().heroFade(),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    if (!isLandscape) {
                        Box(
                            modifier = Modifier
                                .padding(top = 2.dp, bottom = 4.dp)
                                .width(40.dp)
                                .height(4.dp)
                                .clip(CircleShape)
                                .background(MaterialTheme.colorScheme.onSurface.copy(alpha = 0.28f))
                        )
                    }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    IconButton(onClick = onCollapse) {
                        Icon(
                            Icons.Rounded.KeyboardArrowDown,
                            contentDescription = "Zwiń odtwarzacz",
                            modifier = Modifier.size(30.dp)
                        )
                    }

                    Surface(
                        shape = AppShapes.pill,
                        color = if (isAdBusy) MaterialTheme.colorScheme.tertiaryContainer
                        else MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = 0.85f),
                        border = BorderStroke(
                            1.dp,
                            if (state.isPlaying) MaterialTheme.colorScheme.primary.copy(alpha = 0.4f)
                            else Color.White.copy(alpha = 0.14f)
                        ),
                        modifier = Modifier.weight(1f, fill = false)
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 5.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(7.dp)
                        ) {
                            AnimatedAudioBars(
                                isPlaying = state.isPlaying && !state.isBuffering,
                                color = if (isAdBusy) MaterialTheme.colorScheme.onTertiaryContainer
                                else MaterialTheme.colorScheme.primary,
                                maxHeight = 12.dp
                            )
                            Text(
                                text = when {
                                    state.adGuard.isStrippingPreRoll -> "PRE-ROLL BLOKADA"
                                    state.adGuard.isSkippingAd -> "REKLAMA · ${TimeFormatters.formatSeconds(state.adGuard.secondsRemaining)}"
                                    isRadio && state.radioBehindLiveMs > 0L -> "RADIO · −${TimeFormatters.formatTimestamp(state.radioBehindLiveMs)}"
                                    isRadio -> "RADIO NA ŻYWO"
                                    isMusic && podcastInfo?.isYouTube == true -> "YOUTUBE"
                                    isEpisode -> "PODCAST"
                                    isMusic -> "MUZYKA OFFLINE"
                                    else -> "AUDIOBOOK"
                                },
                                style = MaterialTheme.typography.labelMedium,
                                color = if (isAdBusy) MaterialTheme.colorScheme.onTertiaryContainer
                                else MaterialTheme.colorScheme.onSurface,
                                maxLines = 1,
                                softWrap = false,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }

                    Row(verticalAlignment = Alignment.CenterVertically) {
                        if (!isBook && onToggleCurrentFavorite != null) {
                            IconButton(onClick = onToggleCurrentFavorite) {
                                Icon(
                                    imageVector = if (isCurrentFavorite) Icons.Rounded.Favorite else Icons.Rounded.FavoriteBorder,
                                    contentDescription = "Ulubione",
                                    tint = if (isCurrentFavorite) MaterialTheme.colorScheme.primary
                                    else MaterialTheme.colorScheme.onSurface
                                )
                            }
                        }
                        if (remotePlayback != null) {
                            IconButton(onClick = { showRemoteSheet = true }) {
                                Icon(
                                    imageVector = if (remoteState?.connected != null) Icons.Rounded.CastConnected else Icons.Rounded.Cast,
                                    contentDescription = "Odtwarzaj na urządzeniu",
                                    tint = if (remoteState?.connected != null) MaterialTheme.colorScheme.primary
                                    else MaterialTheme.colorScheme.onSurface
                                )
                            }
                        }
                        IconButton(onClick = { showSleepSheet = true }) {
                            Icon(
                                imageVector = Icons.Rounded.Timer,
                                contentDescription = "Wyłącznik czasowy",
                                tint = if (state.sleepTimerRemainingSec != 0) MaterialTheme.colorScheme.primary
                                else MaterialTheme.colorScheme.onSurface
                            )
                        }
                        if (isBook && book != null) {
                            IconButton(onClick = { onOpenBookOptions(book) }) {
                                Icon(Icons.Rounded.MoreVert, contentDescription = "Opcje książki")
                            }
                        } else if (!isMusic || podcastInfo == null) {
                            // episodes have "Auto" in the bottom row; here it would squeeze the label
                            IconButton(onClick = onEnterCarMode) {
                                Icon(Icons.Rounded.DirectionsCar, contentDescription = "Tryb Auta")
                            }
                        }
                    }
                }
                }

                // Active sleep timer pill
                if (state.sleepTimerRemainingSec != 0) {
                    Surface(
                        onClick = { showSleepSheet = true },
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

                // ==================== 2. ADAPTIVE COVER ART / LOGO + SPECTRUM (PORTRAIT & LANDSCAPE) ====================
                val coverStage: @Composable (Modifier) -> Unit = { stageModifier ->
                    BoxWithConstraints(
                        modifier = stageModifier,
                        contentAlignment = Alignment.Center
                    ) {
                        // as big as fits: the controls below take their height first
                        val coverSize = minOf(maxWidth, maxHeight, 440.dp).coerceAtLeast(100.dp)
                        val wideWidth = minOf(maxWidth, maxHeight * 16f / 9f, 600.dp).coerceAtLeast(160.dp)
                        CoverPager(
                            itemKey = when {
                                isMusic -> "${state.currentQueueIndex}|${state.currentTrack?.uriString}"
                                isRadio -> state.currentStation?.id
                                else -> null
                            },
                            hasPrevious = neighbours.first != null,
                            hasNext = neighbours.second != null,
                            // a book has no next cover: a swipe jumps in time
                            stepWithoutNeighbour = isBook,
                            clipToCover = isLandscape,
                            onStep = { step ->
                                when {
                                    isBook -> {
                                        onSeekDelta(if (step > 0) 30_000L else -15_000L)
                                        showTapFeedback(if (step > 0) "+30 s ↻" else "↺ -15 s")
                                    }
                                    step > 0 -> onSkipNext()
                                    // "previous" would start a song again from its beginning; here the one before was picked
                                    isMusic -> onJumpToQueueIndex(state.previousQueueIndex, false)
                                    else -> onSkipPrevious()
                                }
                            },
                            neighbour = { step ->
                                (if (step > 0) neighbours.second else neighbours.first)?.let {
                                    CoverArtworkBox(
                                        artworkPathOrUrl = it.artwork,
                                        fallbackLabel = it.label,
                                        fallbackIcon = if (isRadio) Icons.Rounded.Radio else Icons.Rounded.Album,
                                        cornerRadius = Corners.large,
                                        brandColorHex = it.brandColor,
                                        isLogoMode = isRadio,
                                        modifier = Modifier.fillMaxSize()
                                    )
                                }
                            },
                            modifier = Modifier
                                .then(if (isWideArt) Modifier.size(wideWidth, wideWidth * 9f / 16f) else Modifier.size(coverSize))
                                .testTag("player_cover")
                                .heroTarget(Corners.large)
                        ) {
                        Box(
                            modifier = Modifier
                                .fillMaxSize()
                                .clip(AppShapes.large)
                                .border(
                                    1.5.dp,
                                    Brush.linearGradient(
                                        listOf(
                                            Color.White.copy(alpha = 0.34f),
                                            dynamicColors.primaryGlow.copy(alpha = if (state.isPlaying) 0.65f else 0.22f),
                                            Color.White.copy(alpha = 0.08f)
                                        )
                                    ),
                                    AppShapes.large
                                )
                                .pointerInput(state.activeSource, book?.id, isEpisode) {
                                    detectTapGestures(
                                        onTap = {
                                            if (isBook && book != null) onOpenBookOptions(book)
                                        },
                                        onDoubleTap = { offset ->
                                            val w = size.width.coerceAtLeast(1)
                                            val frac = offset.x / w.toFloat()
                                            val label = when {
                                                !isRadio && frac < 0.34f -> {
                                                    val delta = if (isBook || isEpisode) -15_000L else -10_000L
                                                    onSeekDelta(delta)
                                                    if (isBook || isEpisode) "↺ -15 s" else "↺ -10 s"
                                                }
                                                !isRadio && frac > 0.66f -> {
                                                    val delta = if (isBook || isEpisode) 30_000L else 10_000L
                                                    onSeekDelta(delta)
                                                    if (isBook || isEpisode) "+30 s ↻" else "+10 s ↻"
                                                }
                                                else -> {
                                                    onTogglePlayPause()
                                                    if (state.isPlaying) "Pauza" else "Odtwarzanie"
                                                }
                                            }
                                            showTapFeedback(label)
                                        }
                                    )
                                }
                        ) {
                            CoverArtworkBox(
                                artworkPathOrUrl = if (isWideArt) pl.radiodrive.app.data.YouTubeArtwork.wide(state.liveArtworkPath) else state.liveArtworkPath,
                                fallbackArtworkUrl = if (isWideArt) state.liveArtworkPath else "",
                                fallbackLabel = when (state.activeSource) {
                                    PlaybackSource.RADIO -> state.currentStation?.code ?: "357"
                                    PlaybackSource.OFFLINE -> state.currentQueueTitle.ifBlank { "MP3" }
                                    PlaybackSource.AUDIOBOOK -> book?.title ?: "BOOK"
                                },
                                fallbackIcon = when (state.activeSource) {
                                    PlaybackSource.RADIO -> Icons.Rounded.Radio
                                    PlaybackSource.OFFLINE -> Icons.Rounded.Album
                                    PlaybackSource.AUDIOBOOK -> Icons.AutoMirrored.Rounded.MenuBook
                                },
                                cornerRadius = Corners.large,
                                brandColorHex = if (isRadio) state.currentStation?.brandColorHex else null,
                                isLogoMode = isRadio,
                                modifier = Modifier.fillMaxSize()
                            )

                            // Real-time 64-bit FFT 16-Band Live Audio Spectrum overlay (FLAC, MP3, Audiobooks & Radio!)
                            if (state.isPlaying && hasSpectrum) {
                                Canvas(
                                    modifier = Modifier
                                        .align(Alignment.BottomCenter)
                                        .fillMaxWidth()
                                        .height(if (isLandscape) 34.dp else 42.dp)
                                        .background(
                                            Brush.verticalGradient(
                                                listOf(Color.Transparent, Color.Black.copy(alpha = 0.56f))
                                            )
                                        )
                                        .padding(horizontal = 14.dp, vertical = 6.dp)
                                ) {
                                    val bands = liveSpectrum()
                                    val count = bands.size.coerceAtLeast(1)
                                    val gap = 3.dp.toPx()
                                    val barW = ((size.width - gap * (count - 1)) / count).coerceAtLeast(2f)
                                    val maxH = size.height
                                    for (i in 0 until count) {
                                        val mag = bands[i].coerceIn(0.06f, 1f)
                                        val h = maxH * mag
                                        drawRoundRect(
                                            color = dynamicColors.primaryGlow.copy(alpha = 0.88f),
                                            topLeft = Offset(i * (barW + gap), maxH - h),
                                            size = Size(barW, h),
                                            cornerRadius = CornerRadius(barW / 2f, barW / 2f)
                                        )
                                    }
                                }
                            }

                            // Instant Double-Tap visual feedback pill
                            tapFeedbackLabel?.let { lbl ->
                                Surface(
                                    shape = AppShapes.pill,
                                    color = Color.Black.copy(alpha = 0.72f),
                                    modifier = Modifier.align(Alignment.Center)
                                ) {
                                    Text(
                                        text = lbl,
                                        style = MaterialTheme.typography.titleMedium,
                                        fontWeight = FontWeight.Bold,
                                        color = Color.White,
                                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp)
                                    )
                                }
                            }

                            // on a small screen it would cover the picture
                            if (isBook && book != null && coverSize >= 180.dp) {
                                Surface(
                                    shape = AppShapes.small,
                                    color = Color.Black.copy(alpha = 0.72f),
                                    modifier = Modifier
                                        .align(Alignment.TopEnd)
                                        .padding(10.dp)
                                ) {
                                    Text(
                                        text = "Do końca: ${TimeFormatters.formatRemainingHms(liveRemainingBookMs, state.playbackSpeed)}",
                                        style = MaterialTheme.typography.labelMedium,
                                        color = Color.White,
                                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                                    )
                                }
                            }
                        }
                        }
                    }
                }

                // ==================== 3. CONTROLS STAGE (TITLE, SEEKBAR, TRANSPORT, ACTIONS) ====================
                val controlsStage: @Composable () -> Unit = {
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(
                            text = state.liveTitle,
                            style = if (isLandscape) MaterialTheme.typography.titleMedium else MaterialTheme.typography.titleLarge,
                            fontWeight = FontWeight.Bold,
                            textAlign = TextAlign.Center,
                            maxLines = if (isLandscape) 1 else 2,
                            overflow = TextOverflow.Ellipsis
                        )
                        Spacer(modifier = Modifier.height(2.dp))
                        val playbackError = state.errorMessage?.takeIf { it.isNotBlank() && !state.isPlaying }
                        Text(
                            text = when {
                                state.adGuard.isStrippingPreRoll -> "Wycinam reklamę startową (pre-roll)..."
                                state.isBuffering -> "Buforowanie strumienia..."
                                playbackError != null -> playbackError
                                isBook && book != null -> "${book.author} · Opis i rozdziały"
                                else -> state.liveSubtitle
                            },
                            style = MaterialTheme.typography.bodyMedium,
                            color = when {
                                playbackError != null && !state.isBuffering -> MaterialTheme.colorScheme.error
                                (isEpisode && onOpenPodcast != null) ||
                                    (isMusic && !isEpisode && podcastInfo == null && onOpenCurrentAlbum != null) ||
                                    (isBook && onOpenCurrentBookDetail != null) ->
                                    MaterialTheme.colorScheme.primary
                                else -> MaterialTheme.colorScheme.onSurfaceVariant
                            },
                            textAlign = TextAlign.Center,
                            maxLines = if (playbackError != null) 3 else 1,
                            overflow = TextOverflow.Ellipsis,
                            // Music: the album; a podcast episode: its podcast page.
                            modifier = Modifier.clickable(
                                enabled = (isEpisode && onOpenPodcast != null) ||
                                    (isMusic && podcastInfo == null && onOpenCurrentAlbum != null) ||
                                    (isBook && onOpenCurrentBookDetail != null)
                            ) {
                                when {
                                    isEpisode -> onOpenPodcast?.invoke()
                                    isMusic -> onOpenCurrentAlbum?.invoke()
                                    else -> onOpenCurrentBookDetail?.invoke()
                                }
                            }
                        )

                        // The PCM of a YouTube stream is only how it travels inside the app, not its quality.
                        val fmtLabel = if (isMusic && podcastInfo?.isYouTube == true) "Dźwięk z YouTube" else state.audioFormat.toDisplayString()
                        if (fmtLabel.isNotBlank() || !isRadio) {
                            Spacer(modifier = Modifier.height(if (isLandscape) 4.dp else 6.dp))
                            Row(
                                horizontalArrangement = Arrangement.spacedBy(6.dp, Alignment.CenterHorizontally),
                                verticalAlignment = Alignment.CenterVertically,
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                if (fmtLabel.isNotBlank()) {
                                    Surface(
                                        onClick = onOpenEqualizer,
                                        shape = AppShapes.pill,
                                        color = MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = 0.85f),
                                        modifier = Modifier.weight(1f, fill = false)
                                    ) {
                                        Text(
                                            text = when {
                                                state.settings.bitPerfectDirect -> "$fmtLabel · PURE DIRECT"
                                                state.settings.eqEnabled -> "$fmtLabel · EQ"
                                                else -> fmtLabel
                                            },
                                            style = MaterialTheme.typography.labelMedium,
                                            color = MaterialTheme.colorScheme.primary,
                                            maxLines = 1,
                                            softWrap = false,
                                            overflow = TextOverflow.Ellipsis,
                                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                                        )
                                    }
                                }
                                if (isEpisode) {
                                    val speed = podcastInfo.speed
                                    val changed = kotlin.math.abs(speed - 1f) > 0.01f
                                    Surface(
                                        onClick = { showEpisodeSpeed = true },
                                        shape = AppShapes.pill,
                                        color = if (changed) MaterialTheme.colorScheme.primaryContainer
                                        else MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = 0.78f)
                                    ) {
                                        Text(
                                            text = "Prędkość ${formatSpeed(speed)}",
                                            style = MaterialTheme.typography.labelMedium,
                                            color = if (changed) MaterialTheme.colorScheme.onPrimaryContainer
                                            else MaterialTheme.colorScheme.onSurfaceVariant,
                                            maxLines = 1,
                                            softWrap = false,
                                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                                        )
                                    }
                                } else if (!isRadio) {
                                    val loopA = state.abLoopStartMs
                                    val loopB = state.abLoopEndMs
                                    val loopActive = loopA != null
                                    val loopText = when {
                                        loopA != null && loopB != null ->
                                            "A–B ${TimeFormatters.formatTimestamp(loopA)}–${TimeFormatters.formatTimestamp(loopB)}"
                                        loopA != null -> "A: ${TimeFormatters.formatTimestamp(loopA)} → B"
                                        else -> "Pętla A–B"
                                    }
                                    Surface(
                                        onClick = onCycleAbLoop,
                                        shape = AppShapes.pill,
                                        color = if (loopActive) MaterialTheme.colorScheme.primaryContainer
                                        else MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = 0.78f),
                                        border = if (loopActive) BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.55f)) else null
                                    ) {
                                        Text(
                                            text = loopText,
                                            style = MaterialTheme.typography.labelMedium,
                                            color = if (loopActive) MaterialTheme.colorScheme.onPrimaryContainer
                                            else MaterialTheme.colorScheme.onSurfaceVariant,
                                            maxLines = 1,
                                            softWrap = false,
                                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                                        )
                                    }
                                }
                            }
                        }

                        // Radio -> Offline Library Hi-Fi Bridge (1-tap jump to your own FLAC/MP3 copy)
                        if (isRadio && radioLibraryMatch != null && onPlayRadioLibraryMatch != null) {
                            Spacer(modifier = Modifier.height(6.dp))
                            Surface(
                                onClick = { onPlayRadioLibraryMatch(radioLibraryMatch.track) },
                                shape = AppShapes.pill,
                                color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.92f),
                                border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.6f))
                            ) {
                                Text(
                                    text = "✦ Masz to w ${radioLibraryMatch.formatTag} · Odtwórz w Hi-Fi",
                                    style = MaterialTheme.typography.labelMedium,
                                    fontWeight = FontWeight.Bold,
                                    color = MaterialTheme.colorScheme.onPrimaryContainer,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 5.dp)
                                )
                            }
                        }

                        // YumaPlayer-style Inline Live Karaoke Strip (auto-synced to track playback)
                        if (isMusic && !isEpisode && inlineSyncedLyrics.isNotEmpty()) {
                            Spacer(modifier = Modifier.height(6.dp))
                            val currentLine = inlineSyncedLyrics.getOrNull(inlineLyricIdx)?.text
                                ?: inlineSyncedLyrics.firstOrNull()?.text.orEmpty()
                            val nextLine = inlineSyncedLyrics.getOrNull(inlineLyricIdx + 1)?.text.orEmpty()
                            Surface(
                                onClick = onOpenFullLyrics,
                                shape = AppShapes.medium,
                                color = MaterialTheme.colorScheme.surfaceContainer.copy(alpha = 0.58f),
                                border = BorderStroke(1.dp, dynamicColors.primaryGlow.copy(alpha = 0.3f)),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                AnimatedContent(
                                    targetState = currentLine to nextLine,
                                    transitionSpec = { fadeIn(tween(240)) togetherWith fadeOut(tween(180)) },
                                    label = "inline_karaoke"
                                ) { (curr, next) ->
                                    Column(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(horizontal = 12.dp, vertical = if (isLandscape) 5.dp else 7.dp),
                                        horizontalAlignment = Alignment.CenterHorizontally
                                    ) {
                                        Text(
                                            text = curr,
                                            style = MaterialTheme.typography.labelLarge,
                                            fontWeight = FontWeight.Bold,
                                            color = MaterialTheme.colorScheme.onSurface,
                                            textAlign = TextAlign.Center,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                        if (!isLandscape && next.isNotBlank()) {
                                            Text(
                                                text = next,
                                                style = MaterialTheme.typography.labelMedium,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.72f),
                                                textAlign = TextAlign.Center,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                        }
                                    }
                                }
                            }
                        }

                        if (episodeChapters.isNotEmpty()) {
                            Spacer(modifier = Modifier.height(6.dp))
                            Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                                IconButton(
                                    // like a CD player: a few seconds in, back to this chapter's start first
                                    onClick = {
                                        val start = episodeChapters.getOrNull(episodeChapterIdx)?.startMs ?: 0L
                                        seekToChapter(if (episodeTimeMs - start > 5_000L) episodeChapterIdx else (episodeChapterIdx - 1).coerceAtLeast(0))
                                    },
                                    enabled = episodeChapterIdx >= 0,
                                    modifier = Modifier.size(48.dp)
                                ) {
                                    Icon(Icons.Rounded.ChevronLeft, contentDescription = "Poprzedni rozdział")
                                }
                                Surface(
                                    onClick = { showEpisodeChapters = true },
                                    shape = AppShapes.medium,
                                    color = MaterialTheme.colorScheme.surfaceContainer,
                                    modifier = Modifier.weight(1f)
                                ) {
                                    Text(
                                        text = if (episodeChapterIdx < 0) "Rozdziały (${episodeChapters.size})"
                                        else "${episodeChapterIdx + 1}/${episodeChapters.size} · ${episodeChapters[episodeChapterIdx].title}",
                                        style = MaterialTheme.typography.labelLarge,
                                        textAlign = TextAlign.Center,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 7.dp)
                                    )
                                }
                                IconButton(
                                    onClick = { seekToChapter(episodeChapterIdx + 1) },
                                    enabled = episodeChapterIdx < episodeChapters.lastIndex,
                                    modifier = Modifier.size(48.dp)
                                ) {
                                    Icon(Icons.Rounded.ChevronRight, contentDescription = "Następny rozdział")
                                }
                            }
                        }

                        if (isBook && book != null) {
                            Spacer(modifier = Modifier.height(6.dp))
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                IconButton(
                                    onClick = {
                                        if (activeChapterIdx > 0) {
                                            onPlayAudiobookChapter(book, activeChapterIdx - 1, 0L)
                                        }
                                    },
                                    enabled = activeChapterIdx > 0,
                                    modifier = Modifier.size(48.dp)
                                ) {
                                    Icon(Icons.Rounded.ChevronLeft, contentDescription = "Poprzedni rozdział")
                                }

                                Surface(
                                    onClick = { showChaptersSheet = true },
                                    shape = AppShapes.medium,
                                    color = MaterialTheme.colorScheme.surfaceContainer,
                                    modifier = Modifier.weight(1f)
                                ) {
                                    Row(
                                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 7.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.Center
                                    ) {
                                        Icon(
                                            Icons.AutoMirrored.Rounded.List,
                                            contentDescription = null,
                                            tint = MaterialTheme.colorScheme.primary,
                                            modifier = Modifier.size(16.dp)
                                        )
                                        Spacer(modifier = Modifier.width(6.dp))
                                        Text(
                                            text = "${activeChapterIdx + 1}/${book.chapters.size} · ${activeChapter?.title ?: "Rozdział"}",
                                            style = MaterialTheme.typography.labelLarge,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    }
                                }

                                IconButton(
                                    onClick = {
                                        if (activeChapterIdx < book.chapters.lastIndex) {
                                            onPlayAudiobookChapter(book, activeChapterIdx + 1, 0L)
                                        }
                                    },
                                    enabled = activeChapterIdx < book.chapters.lastIndex,
                                    modifier = Modifier.size(48.dp)
                                ) {
                                    Icon(Icons.Rounded.ChevronRight, contentDescription = "Następny rozdział")
                                }
                            }
                            if (nextVolume != null) {
                                Spacer(modifier = Modifier.height(6.dp))
                                NextVolumeButton(nextVolume, onClick = {
                                    val next = nextVolume.book
                                    onPlayAudiobookChapter(next, next.currentChapterIndex, next.currentPositionMs)
                                })
                            }
                        }
                    }

                    Spacer(modifier = Modifier.height(if (isLandscape) 6.dp else 8.dp))

                    // ==================== 4. PRECISION SEEKBAR OR RADIO AD-GUARD STRIP ====================
                    if (isRadio) {
                        Surface(
                            onClick = {
                                if (state.adGuard.isSkippingAd) onCancelAdSkip() else onTriggerManualAdSkip()
                            },
                            shape = AppShapes.medium,
                            color = if (isAdBusy) MaterialTheme.colorScheme.tertiaryContainer
                            else MaterialTheme.colorScheme.surfaceContainer,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 16.dp, vertical = if (isLandscape) 10.dp else 14.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                                    modifier = Modifier.weight(1f)
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.FastForward,
                                        contentDescription = null,
                                        tint = if (isAdBusy) MaterialTheme.colorScheme.onTertiaryContainer
                                        else MaterialTheme.colorScheme.primary
                                    )
                                    Text(
                                        text = when {
                                            state.adGuard.isStrippingPreRoll -> "Blokuję reklamę startową (pre-roll)..."
                                            state.adGuard.isSkippingAd -> "Wróć do ${state.adGuard.returnStationName ?: "radia"} (${TimeFormatters.formatSeconds(state.adGuard.secondsRemaining)})"
                                            else -> "Pomiń reklamę → ${state.settings.adSkipAction.shortPl}"
                                        },
                                        style = MaterialTheme.typography.labelLarge,
                                        color = if (isAdBusy) MaterialTheme.colorScheme.onTertiaryContainer
                                        else MaterialTheme.colorScheme.onSurface,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                            }
                        }
                        if (state.radioBehindLiveMs >= 0L) {
                            Spacer(modifier = Modifier.height(6.dp))
                            RadioTimeshiftRow(
                                behindMs = state.radioBehindLiveMs,
                                maxBehindMs = state.radioTimeshiftMaxMs,
                                onSeekDelta = onSeekDelta,
                                onGoLive = onRadioGoLive,
                                onSaveSong = onRadioSaveSong
                            )
                        }
                    } else {
                        val effectiveDur = if (state.durationMs > 0L) state.durationMs
                        else activeChapter?.durationMs ?: state.currentTrack?.durationMs ?: 0L
                        PrecisionSeekBar(
                            positionMs = livePositionMs,
                            durationMs = effectiveDur,
                            centerLabel = if (isBook && book != null) "${(book.progressFraction * 100).toInt()}% całości" else null,
                            showFineNudgeButtons = isBook,
                            isPlaying = state.isPlaying && !state.isBuffering,
                            onSeekCommitted = onSeekTo
                        )
                    }

                    Spacer(modifier = Modifier.height(if (isLandscape) 6.dp else 10.dp))

                    // ==================== 5. UNIFIED OVERSIZED TRANSPORT ROW ====================
                    val sideBtnSize = if (isLandscape) 50.dp else 58.dp
                    val playBtnSize = if (isLandscape) 64.dp else 78.dp
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceEvenly,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        val seeks = isBook || isEpisode
                        if (isEpisode) {
                            IconButton(onClick = onSkipPrevious) {
                                Icon(Icons.Rounded.SkipPrevious, contentDescription = "Poprzedni odcinek", tint = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                        }
                        FilledTonalIconButton(
                            onClick = { if (seeks) onSeekDelta(-15_000L) else onSkipPrevious() },
                            shape = CircleShape,
                            modifier = Modifier.size(sideBtnSize)
                        ) {
                            val iconSize = if (isLandscape) 26.dp else 30.dp
                            if (seeks) Back15Icon(Modifier.size(iconSize))
                            else Icon(Icons.Rounded.SkipPrevious, contentDescription = "Poprzedni", modifier = Modifier.size(iconSize))
                        }

                        Button(
                            onClick = onTogglePlayPause,
                            shape = playShape,
                            colors = ButtonDefaults.buttonColors(
                                containerColor = MaterialTheme.colorScheme.primary,
                                contentColor = MaterialTheme.colorScheme.onPrimary
                            ),
                            modifier = Modifier.size(playBtnSize)
                        ) {
                            if (state.isBuffering || state.adGuard.isStrippingPreRoll) {
                                LoadingIndicator(
                                    color = MaterialTheme.colorScheme.onPrimary,
                                    modifier = Modifier.size(if (isLandscape) 30.dp else 36.dp).semantics { contentDescription = "Łączę. Dotknij, aby zatrzymać" }
                                )
                            } else {
                                Icon(
                                    imageVector = if (state.isPlaying) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                                    contentDescription = if (state.isPlaying) "Pauza" else "Odtwarzaj",
                                    modifier = Modifier.size(if (isLandscape) 34.dp else 40.dp)
                                )
                            }
                        }

                        FilledTonalIconButton(
                            onClick = { if (seeks) onSeekDelta(30_000L) else onSkipNext() },
                            shape = CircleShape,
                            modifier = Modifier.size(sideBtnSize)
                        ) {
                            Icon(
                                imageVector = if (seeks) Icons.Rounded.Forward30 else Icons.Rounded.SkipNext,
                                contentDescription = if (seeks) "Do przodu 30 s" else "Następny",
                                modifier = Modifier.size(if (isLandscape) 26.dp else 30.dp)
                            )
                        }
                        if (isEpisode) {
                            IconButton(onClick = onSkipNext) {
                                Icon(Icons.Rounded.SkipNext, contentDescription = "Następny odcinek", tint = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                        }
                    }

                    Spacer(modifier = Modifier.height(if (isLandscape) 6.dp else 8.dp))

                    // ==================== 6. UNIFIED CONTEXTUAL BOTTOM ACTION BAR ====================
                    Row(
                        modifier = Modifier
                            .padding(bottom = 6.dp)
                            .fillMaxWidth()
                            .appGlass(hazeState, AppShapes.extraLarge)
                            .padding(horizontal = 6.dp, vertical = if (isLandscape) 2.dp else 6.dp),
                        horizontalArrangement = Arrangement.spacedBy(2.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        when {
                            isBook && book != null -> {
                                PlayerBottomChip(
                                    icon = Icons.Rounded.Speed,
                                    label = String.format(Locale.US, "%.2gx", state.playbackSpeed),
                                    active = kotlin.math.abs(state.playbackSpeed - 1.0f) > 0.03f || state.skipSilence || state.loudnessGainDb > 0,
                                    onClick = { showSpeedSheet = true },
                                    modifier = Modifier.weight(1f)
                                )
                                PlayerBottomChip(
                                    icon = Icons.Rounded.Bookmarks,
                                    label = "Zakładki (${book.bookmarks.size})",
                                    active = book.bookmarks.isNotEmpty(),
                                    onClick = { showBookmarksSheet = true },
                                    modifier = Modifier.weight(1f)
                                )
                                PlayerBottomChip(
                                    icon = Icons.Rounded.DirectionsCar,
                                    label = "Tryb Auta",
                                    active = false,
                                    onClick = onEnterCarMode,
                                    modifier = Modifier.weight(1f)
                                )
                            }

                            isEpisode -> {
                                // Podcast episode: no shuffle, repeat or lyrics; its description and podcast instead.
                                if (podcastInfo.hasTranscript) {
                                    PlayerBottomChip(
                                        icon = Icons.AutoMirrored.Rounded.Article,
                                        label = "Tekst",
                                        active = false,
                                        onClick = { showTranscript = true },
                                        modifier = Modifier.weight(1f)
                                    )
                                }
                                PlayerBottomChip(
                                    icon = Icons.Rounded.Info,
                                    label = "Opis",
                                    active = false,
                                    onClick = { showEpisodeInfo = true },
                                    modifier = Modifier.weight(1f)
                                )
                                // The podcast's page opens from its name above and from "Opis".
                                PlayerBottomChip(
                                    icon = Icons.Rounded.Bookmarks,
                                    label = when {
                                        podcastInfo.hasTranscript -> "Zakł." // six chips are narrower
                                        episodeBookmarks.isEmpty() -> "Zakładki"
                                        else -> "Zakł. (${episodeBookmarks.size})"
                                    },
                                    active = episodeBookmarks.isNotEmpty(),
                                    onClick = { showEpisodeBookmarks = true },
                                    modifier = Modifier.weight(1f)
                                )
                                PlayerBottomChip(
                                    icon = Icons.Rounded.Equalizer,
                                    label = "EQ",
                                    active = state.settings.eqEnabled,
                                    onClick = onOpenEqualizer,
                                    modifier = Modifier.weight(1f)
                                )
                                PlayerBottomChip(
                                    icon = Icons.AutoMirrored.Rounded.QueueMusic,
                                    label = "Kolejka",
                                    active = false,
                                    onClick = { showQueueSheet = true },
                                    modifier = Modifier.weight(1f)
                                )
                                PlayerBottomChip(
                                    icon = Icons.Rounded.DirectionsCar,
                                    label = "Auto",
                                    active = false,
                                    onClick = onEnterCarMode,
                                    modifier = Modifier.weight(1f)
                                )
                            }

                            isMusic && podcastInfo?.isSingleVideo == true -> {
                                // One YouTube video (e.g. a music video): lyrics make sense, shuffle and repeat do not.
                                PlayerBottomChip(
                                    icon = Icons.Rounded.Lyrics,
                                    label = "Tekst",
                                    active = false,
                                    onClick = onOpenLyrics,
                                    modifier = Modifier.weight(1f)
                                )
                                PlayerBottomChip(
                                    icon = Icons.Rounded.Equalizer,
                                    label = "EQ",
                                    active = state.settings.eqEnabled,
                                    onClick = onOpenEqualizer,
                                    modifier = Modifier.weight(1f)
                                )
                                PlayerBottomChip(
                                    icon = Icons.AutoMirrored.Rounded.QueueMusic,
                                    label = "Kolejka",
                                    active = false,
                                    onClick = { showQueueSheet = true },
                                    modifier = Modifier.weight(1f)
                                )
                                PlayerBottomChip(
                                    icon = Icons.Rounded.DirectionsCar,
                                    label = "Auto",
                                    active = false,
                                    onClick = onEnterCarMode,
                                    modifier = Modifier.weight(1f)
                                )
                            }

                            isMusic -> {
                                PlayerBottomChip(
                                    icon = Icons.Rounded.Shuffle,
                                    label = "Losowo",
                                    active = state.settings.shuffleOffline,
                                    onClick = onToggleShuffle,
                                    modifier = Modifier.weight(1f)
                                )
                                PlayerBottomChip(
                                    icon = if (state.settings.repeatMode == RepeatModeOption.ONE) Icons.Rounded.RepeatOne else Icons.Rounded.Repeat,
                                    label = when (state.settings.repeatMode) {
                                        RepeatModeOption.OFF -> "Powt."
                                        RepeatModeOption.ALL -> "Lista"
                                        RepeatModeOption.ONE -> "1 utw."
                                    },
                                    active = state.settings.repeatMode != RepeatModeOption.OFF,
                                    onClick = onCycleRepeatMode,
                                    modifier = Modifier.weight(1f)
                                )
                                PlayerBottomChip(
                                    icon = Icons.Rounded.Lyrics,
                                    label = "Tekst",
                                    active = false,
                                    onClick = onOpenLyrics,
                                    modifier = Modifier.weight(1f)
                                )
                                PlayerBottomChip(
                                    icon = Icons.Rounded.Equalizer,
                                    label = "EQ",
                                    active = state.settings.eqEnabled,
                                    onClick = onOpenEqualizer,
                                    modifier = Modifier.weight(1f)
                                )
                                PlayerBottomChip(
                                    icon = Icons.AutoMirrored.Rounded.QueueMusic,
                                    label = "Kolejka",
                                    active = false,
                                    onClick = { showQueueSheet = true },
                                    modifier = Modifier.weight(1f)
                                )
                            }

                            else -> {
                                PlayerBottomChip(
                                    icon = Icons.Rounded.Lyrics,
                                    label = "Tekst",
                                    active = false,
                                    onClick = onOpenLyrics,
                                    modifier = Modifier.weight(1f)
                                )
                                PlayerBottomChip(
                                    icon = Icons.Rounded.Equalizer,
                                    label = if (state.settings.eqEnabled) "EQ · Wł." else "EQ",
                                    active = state.settings.eqEnabled,
                                    onClick = onOpenEqualizer,
                                    modifier = Modifier.weight(1f)
                                )
                                PlayerBottomChip(
                                    icon = Icons.Rounded.DirectionsCar,
                                    label = "Auto",
                                    active = false,
                                    onClick = onEnterCarMode,
                                    modifier = Modifier.weight(1f)
                                )
                                PlayerBottomChip(
                                    icon = Icons.Rounded.MoreVert,
                                    label = "Opcje",
                                    active = false,
                                    onClick = onOpenSettings,
                                    modifier = Modifier.weight(1f)
                                )
                            }
                        }
                    }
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
    if (showChaptersSheet && book != null) {
        UnifiedChaptersSheet(
            book = book,
            activeChapterIdx = activeChapterIdx,
            currentPositionMs = livePositionMs,
            onSelectChapter = { idx ->
                onPlayAudiobookChapter(book, idx, 0L)
                showChaptersSheet = false
            },
            onDismiss = { showChaptersSheet = false }
        )
    }

    if (showBookmarksSheet && book != null) {
        UnifiedBookmarksSheet(
            book = book,
            onJumpBookmark = { chIdx, posMs ->
                onPlayAudiobookChapter(book, chIdx, posMs)
                showBookmarksSheet = false
            },
            onAddBookmark = onAddBookmark,
            onDeleteBookmark = onDeleteBookmark,
            onDismiss = { showBookmarksSheet = false }
        )
    }

    if (showSpeedSheet && book != null) {
        UnifiedSpeedAudioSheet(
            speed = state.playbackSpeed,
            skipSilence = state.skipSilence,
            gainDb = state.loudnessGainDb,
            onSpeedChange = onSetAudiobookSpeed,
            onAudioFxChange = { skip, gain -> onSetAudiobookAudioFx(book.id, skip, gain) },
            onDismiss = { showSpeedSheet = false }
        )
    }

    if (showRemoteSheet && remotePlayback != null) {
        RemotePlaybackSheet(remote = remotePlayback, onDismiss = { showRemoteSheet = false })
    }
    if (showSleepSheet) {
        UnifiedSleepTimerSheet(
            activeRemainingSec = state.sleepTimerRemainingSec,
            includeEndOfChapter = !isRadio,
            endLabel = if (isBook) "Koniec rozdziału" else if (isEpisode) "Koniec odcinka" else "Koniec utworu",
            // in the last chapter it would be the same as the end of the episode
            includeEpisodeChapter = episodeChapterIdx < episodeChapters.lastIndex,
            onSelectMinutes = { mins ->
                if (mins == SleepTimer.END_OF_EPISODE_CHAPTER) onSleepAtEpisodeChapterEnd(episodeChapters.map { it.startMs })
                else onSetSleepTimerMinutes(mins)
                showSleepSheet = false
            },
            onDismiss = { showSleepSheet = false }
        )
    }

    if (showEpisodeInfo && podcastInfo != null) {
        EpisodeInfoSheet(
            title = state.liveTitle,
            info = podcastInfo,
            onOpenPodcast = onOpenPodcast?.let { open -> { showEpisodeInfo = false; open() } },
            onOpenTranscript = if (podcastInfo.hasTranscript) ({ showEpisodeInfo = false; showTranscript = true; onLoadTranscript() }) else null,
            onDismiss = { showEpisodeInfo = false }
        )
    }

    if (showEpisodeSpeed && isEpisode) {
        EpisodeSpeedSheet(
            podcastInfo.podcastTitle, podcastInfo.speed, onSetPodcastSpeed, voiceLeveling, onSetVoiceLeveling,
            // YouTube's own player sets the pace
            skipSilence = podcastInfo.skipSilence.takeUnless { podcastInfo.isYouTube },
            onSkipSilence = onSetPodcastSkipSilence
        ) { showEpisodeSpeed = false }
    }
    if (showEpisodeBookmarks && isEpisode) {
        EpisodeBookmarksSheet(
            bookmarks = episodeBookmarks,
            onPlay = { b -> onSeekTo((b.positionMs / podcastInfo.timeFactor).toLong()); showEpisodeBookmarks = false },
            onDelete = onDeleteEpisodeBookmark,
            onDismiss = { showEpisodeBookmarks = false },
            onAdd = onAddEpisodeBookmark
        )
    }
    if (showTranscript && podcastInfo?.hasTranscript == true) {
        // the next episode starts while it is open
        androidx.compose.runtime.LaunchedEffect(state.currentTrack?.uriString) { onLoadTranscript() }
        TranscriptSheet(
            lines = transcript,
            positionMs = episodeTimeMs,
            onSeek = { onSeekTo((it / podcastInfo.timeFactor).toLong()) },
            onRetry = onLoadTranscript,
            onDismiss = { showTranscript = false }
        )
    }
    if (showEpisodeChapters && episodeChapters.isNotEmpty()) {
        EpisodeChaptersSheet(episodeChapters, episodeChapterIdx, onSelect = { seekToChapter(it); showEpisodeChapters = false }) { showEpisodeChapters = false }
    }

    if (showQueueSheet && state.currentQueueTracks.isNotEmpty()) {
        UnifiedMusicQueueSheet(
            queueTitle = state.currentQueueTitle,
            tracks = state.currentQueueTracks,
            currentIndex = state.currentQueueIndex,
            onSelectTrack = { idx ->
                onJumpToQueueIndex(idx, true)
                showQueueSheet = false
            },
            onDismiss = { showQueueSheet = false }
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

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun UnifiedMusicQueueSheet(
    queueTitle: String,
    tracks: List<pl.radiodrive.app.model.OfflineTrack>,
    currentIndex: Int,
    onSelectTrack: (Int) -> Unit,
    onDismiss: () -> Unit
) {
    val sheetState = rememberExpandedSheetState()
    val keys = remember(tracks) { tracks.stableKeys { it.uriString } }
    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = sheetState) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .padding(horizontal = 18.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Text("Kolejka: $queueTitle (${tracks.size})", style = MaterialTheme.typography.titleLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
            LazyColumn(
                modifier = Modifier.fillMaxWidth().height(360.dp),
                contentPadding = PaddingValues(bottom = 16.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                items(tracks.size, key = { keys[it] }) { idx ->
                    val t = tracks[idx]
                    val active = idx == currentIndex
                    Row(
                        modifier = Modifier
                            .animateItem()
                            .fillMaxWidth()
                            .clip(AppShapes.medium)
                            .background(
                                if (active) MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.65f)
                                else MaterialTheme.colorScheme.surfaceContainerLow
                            )
                            .clickable { onSelectTrack(idx) }
                            .padding(horizontal = 14.dp, vertical = 11.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "${idx + 1}. ${t.title}",
                                style = MaterialTheme.typography.bodyLarge,
                                fontWeight = if (active) FontWeight.Bold else FontWeight.Normal,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Text(
                                text = t.artist,
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1
                            )
                        }
                        if (t.durationMs > 0L) {
                            Text(
                                text = TimeFormatters.formatTimestamp(t.durationMs),
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun PlayerBottomChip(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    label: String,
    active: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    Surface(
        onClick = onClick,
        shape = AppShapes.large,
        color = if (active) MaterialTheme.colorScheme.primaryContainer else Color.Transparent,
        modifier = modifier
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 2.dp, vertical = 7.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(3.dp)
        ) {
            Icon(
                imageVector = icon,
                contentDescription = label,
                tint = if (active) MaterialTheme.colorScheme.onPrimaryContainer
                else MaterialTheme.colorScheme.onSurface,
                modifier = Modifier.size(22.dp)
            )
            Text(
                text = label,
                style = MaterialTheme.typography.labelMedium,
                color = if (active) MaterialTheme.colorScheme.onPrimaryContainer
                else MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
                softWrap = false,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun UnifiedChaptersSheet(
    book: Audiobook,
    activeChapterIdx: Int,
    currentPositionMs: Long,
    onSelectChapter: (Int) -> Unit,
    onDismiss: () -> Unit
) {
    val sheetState = rememberExpandedSheetState()
    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = sheetState) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .padding(horizontal = 18.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Text("Rozdziały (${book.chapters.size})", style = MaterialTheme.typography.titleLarge)
            LazyColumn(
                modifier = Modifier.fillMaxWidth().height(360.dp),
                contentPadding = PaddingValues(bottom = 16.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                items(book.chapters, key = { it.uriString }) { ch ->
                    val isCurrent = ch.chapterIndex == activeChapterIdx
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(AppShapes.medium)
                            .background(
                                if (isCurrent) MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.65f)
                                else MaterialTheme.colorScheme.surfaceContainerLow
                            )
                            .clickable { onSelectChapter(ch.chapterIndex) }
                            .padding(horizontal = 14.dp, vertical = 12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = ch.title,
                                style = MaterialTheme.typography.bodyLarge,
                                fontWeight = if (isCurrent) FontWeight.Bold else FontWeight.Normal,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            if (isCurrent) {
                                Text(
                                    text = "Aktualnie · ${TimeFormatters.formatTimestamp(currentPositionMs)}",
                                    style = MaterialTheme.typography.labelMedium,
                                    color = MaterialTheme.colorScheme.primary
                                )
                            }
                        }
                        if (ch.durationMs > 0L) {
                            Text(
                                text = TimeFormatters.formatTimestamp(ch.durationMs),
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun UnifiedBookmarksSheet(
    book: Audiobook,
    onJumpBookmark: (chapterIdx: Int, posMs: Long) -> Unit,
    onAddBookmark: (note: String) -> Unit,
    onDeleteBookmark: (Long) -> Unit,
    onDismiss: () -> Unit
) {
    val sheetState = rememberExpandedSheetState()
    var noteDraft by remember { mutableStateOf("") }
    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = sheetState) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .padding(horizontal = 18.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Text("Znaczniki czasu (${book.bookmarks.size})", style = MaterialTheme.typography.titleLarge)
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                OutlinedTextField(
                    value = noteDraft,
                    onValueChange = { noteDraft = it },
                    placeholder = { Text("Notatka do zakładki (opcjonalnie)...") },
                    singleLine = true,
                    shape = AppShapes.medium,
                    modifier = Modifier.weight(1f)
                )
                Button(
                    onClick = {
                        onAddBookmark(noteDraft)
                        noteDraft = ""
                    },
                    shape = AppShapes.medium,
                    modifier = Modifier.height(54.dp)
                ) {
                    Icon(Icons.Rounded.BookmarkAdd, contentDescription = "Dodaj znacznik")
                }
            }
            if (book.bookmarks.isEmpty()) {
                Box(modifier = Modifier.fillMaxWidth().height(150.dp), contentAlignment = Alignment.Center) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Icon(Icons.Rounded.BookmarkBorder, contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
                        Spacer(modifier = Modifier.height(6.dp))
                        Text("Brak znaczników czasu.", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
            } else {
                LazyColumn(
                    modifier = Modifier.fillMaxWidth().height(250.dp),
                    contentPadding = PaddingValues(bottom = 14.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    items(book.bookmarks, key = { it.id }) { bm ->
                        Surface(
                            onClick = { onJumpBookmark(bm.chapterIndex, bm.positionMs) },
                            shape = AppShapes.medium,
                            color = MaterialTheme.colorScheme.surfaceContainerLow,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = "${bm.chapterTitle} · ${TimeFormatters.formatTimestamp(bm.positionMs)}",
                                        style = MaterialTheme.typography.labelLarge,
                                        color = MaterialTheme.colorScheme.primary,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    if (bm.note.isNotBlank()) {
                                        Text(bm.note, style = MaterialTheme.typography.bodyMedium, maxLines = 2)
                                    }
                                }
                                IconButton(onClick = { onDeleteBookmark(bm.id) }) {
                                    Icon(Icons.Rounded.DeleteOutline, contentDescription = "Usuń znacznik")
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
private fun UnifiedSpeedAudioSheet(
    speed: Float,
    skipSilence: Boolean,
    gainDb: Int,
    onSpeedChange: (Float) -> Unit,
    onAudioFxChange: (Boolean, Int) -> Unit,
    onDismiss: () -> Unit
) {
    val sheetState = rememberExpandedSheetState()
    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = sheetState) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .padding(horizontal = 20.dp, vertical = 10.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text("Prędkość odtwarzania", style = MaterialTheme.typography.titleMedium)
                Text(
                    text = String.format(Locale.US, "%.2fx", speed),
                    style = MaterialTheme.typography.titleLarge,
                    color = MaterialTheme.colorScheme.primary
                )
            }
            ValueSlider(
                value = speed.coerceIn(0.5f, 2.5f),
                onValueChange = { raw ->
                    onSpeedChange((Math.round(raw * 20f) / 20f).coerceIn(0.5f, 2.5f))
                },
                valueRange = 0.5f..2.5f
            )
            FlowRow(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                listOf(1.0f, 1.25f, 1.5f, 1.75f, 2.0f).forEach { preset ->
                    FilterChip(
                        selected = kotlin.math.abs(speed - preset) < 0.03f,
                        onClick = { onSpeedChange(preset) },
                        label = { Text(String.format(Locale.US, "%.2gx", preset), maxLines = 1, softWrap = false) }
                    )
                }
            }
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text("Pomiń ciszę (Skip Silence)", style = MaterialTheme.typography.bodyLarge)
                    Text("Skraca przerwy lektora.", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                Switch(checked = skipSilence, onCheckedChange = { onAudioFxChange(it, gainDb) })
            }
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    Icon(Icons.AutoMirrored.Rounded.VolumeUp, contentDescription = null, modifier = Modifier.size(18.dp))
                    Text("Wzmocnienie głosu lektora", style = MaterialTheme.typography.labelLarge)
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    UnifiedGainOptions.forEach { (db, label) ->
                        FilterChip(
                            selected = gainDb == db,
                            onClick = { onAudioFxChange(skipSilence, db) },
                            label = { Text(label) }
                        )
                    }
                }
            }
            Spacer(modifier = Modifier.height(10.dp))
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun UnifiedSleepTimerSheet(
    activeRemainingSec: Int,
    includeEndOfChapter: Boolean,
    endLabel: String = "Koniec rozdziału",
    includeEpisodeChapter: Boolean = false,
    onSelectMinutes: (Int) -> Unit,
    onDismiss: () -> Unit
) {
    val sheetState = rememberExpandedSheetState()
    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = sheetState) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .padding(horizontal = 20.dp, vertical = 10.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Text("Wyłącznik czasowy (Sleep Timer)", style = MaterialTheme.typography.titleLarge)
            if (activeRemainingSec != 0) {
                Text(
                    text = if (activeRemainingSec == SleepTimer.END_OF_EPISODE_CHAPTER) "Aktywny: koniec rozdziału"
                    else if (activeRemainingSec < 0) "Aktywny: ${endLabel.lowercase()}"
                    else "Pozostało: ${TimeFormatters.formatSeconds(activeRemainingSec)}",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.primary
                )
            }
            UnifiedSleepPresets
                .filter { includeEndOfChapter || it.first != SleepTimer.END_OF_ITEM }
                .filter { includeEpisodeChapter || it.first != SleepTimer.END_OF_EPISODE_CHAPTER }
                .map { (mins, label) -> mins to if (mins == SleepTimer.END_OF_ITEM) endLabel else label }
                .forEach { (mins, label) ->
                    Surface(
                        onClick = { onSelectMinutes(mins) },
                        shape = AppShapes.medium,
                        color = MaterialTheme.colorScheme.surfaceContainerLow,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(
                            text = label,
                            style = MaterialTheme.typography.titleMedium,
                            modifier = Modifier.padding(horizontal = 16.dp, vertical = 13.dp)
                        )
                    }
                }
            Spacer(modifier = Modifier.height(10.dp))
        }
    }
}

/** Radio timeshift controls: 30 s back, how far behind live (tap to go live), 30 s forward. */
@Composable
private fun RadioTimeshiftRow(
    behindMs: Long,
    maxBehindMs: Long,
    onSeekDelta: (Long) -> Unit,
    onGoLive: () -> Unit,
    onSaveSong: () -> Unit
) {
    val isLive = behindMs <= 0L
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        FilledTonalIconButton(
            onClick = { onSeekDelta(-30_000L) },
            enabled = maxBehindMs > behindMs + 5_000L,
            modifier = Modifier.size(44.dp)
        ) {
            Icon(Icons.Rounded.Replay30, contentDescription = "Cofnij radio o 30 s")
        }
        Surface(
            onClick = onGoLive,
            enabled = !isLive,
            shape = AppShapes.medium,
            color = if (isLive) MaterialTheme.colorScheme.surfaceContainer else MaterialTheme.colorScheme.secondaryContainer,
            modifier = Modifier.weight(1f).heightIn(min = 44.dp)
        ) {
            Column(
                modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Center
            ) {
                Text(
                    text = if (isLive) "Na żywo" else "−${TimeFormatters.formatTimestamp(behindMs)} · Wróć na żywo",
                    style = MaterialTheme.typography.labelLarge,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = "Bufor: ${TimeFormatters.formatTimestamp(maxBehindMs)}",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
        FilledTonalIconButton(
            onClick = { onSeekDelta(30_000L) },
            enabled = !isLive,
            modifier = Modifier.size(44.dp)
        ) {
            Icon(Icons.Rounded.Forward30, contentDescription = "Do przodu o 30 s")
        }
        FilledTonalIconButton(onClick = onSaveSong, modifier = Modifier.size(44.dp)) {
            Icon(Icons.Rounded.SaveAlt, contentDescription = "Zapisz ten utwór do pliku")
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class, androidx.compose.foundation.layout.ExperimentalLayoutApi::class)
@Composable
private fun EpisodeSpeedSheet(
    podcast: String,
    speed: Float,
    onSelect: (Float) -> Unit,
    leveling: Boolean,
    onLeveling: (Boolean) -> Unit,
    /** Null: not possible for this podcast. */
    skipSilence: Boolean?,
    onSkipSilence: (Boolean) -> Unit,
    onDismiss: () -> Unit
) {
    ModalBottomSheet(onDismissRequest = onDismiss) {
        Column(
            modifier = Modifier.fillMaxWidth().navigationBarsPadding().padding(horizontal = 20.dp).padding(bottom = 20.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Text("Prędkość odtwarzania", style = MaterialTheme.typography.titleLarge)
            Text(
                "Zapamiętana dla: $podcast",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                listOf(0.8f, 1.0f, 1.2f, 1.5f, 1.75f, 2.0f).forEach { sp ->
                    FilterChip(
                        selected = kotlin.math.abs(speed - sp) < 0.01f,
                        onClick = { onSelect(sp) },
                        label = { Text(formatSpeed(sp)) }
                    )
                }
            }
            if (skipSilence != null) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f).padding(end = 8.dp)) {
                        Text("Pomijaj ciszę", style = MaterialTheme.typography.bodyLarge)
                        Text(
                            "Skraca długie pauzy w mowie. Tylko w tym podcaście.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    Switch(checked = skipSilence, onCheckedChange = onSkipSilence)
                }
            }
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f).padding(end = 8.dp)) {
                    Text("Wyrównaj głośność głosów", style = MaterialTheme.typography.bodyLarge)
                    Text(
                        "Cichy i głośny rozmówca na podobnym poziomie. Dla wszystkich podcastów.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                Switch(checked = leveling, onCheckedChange = onLeveling)
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun EpisodeChaptersSheet(
    chapters: List<pl.radiodrive.app.data.PodcastChapter>,
    current: Int,
    onSelect: (Int) -> Unit,
    onDismiss: () -> Unit
) {
    val listState = androidx.compose.foundation.lazy.rememberLazyListState((current - 2).coerceAtLeast(0))
    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = rememberExpandedSheetState()) {
        Column(
            modifier = Modifier.fillMaxWidth().navigationBarsPadding().padding(horizontal = 18.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Text("Rozdziały (${chapters.size})", style = MaterialTheme.typography.titleLarge)
            LazyColumn(
                state = listState,
                modifier = Modifier.fillMaxWidth().height(400.dp),
                contentPadding = PaddingValues(bottom = 16.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                items(chapters.indices.toList(), key = { it }) { i ->
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(AppShapes.medium)
                            .background(
                                if (i == current) MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.65f)
                                else MaterialTheme.colorScheme.surfaceContainerLow
                            )
                            .clickable { onSelect(i) }
                            .padding(horizontal = 14.dp, vertical = 12.dp),
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Text(
                            TimeFormatters.formatTimestamp(chapters[i].startMs),
                            style = MaterialTheme.typography.labelLarge,
                            color = MaterialTheme.colorScheme.primary
                        )
                        Text(
                            chapters[i].title,
                            style = MaterialTheme.typography.bodyLarge,
                            fontWeight = if (i == current) FontWeight.Bold else FontWeight.Normal,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            }
        }
    }
}

/** "Opis": the episode's description, from the podcast's feed. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun EpisodeInfoSheet(title: String, info: PlayerPodcastInfo, onOpenPodcast: (() -> Unit)?, onOpenTranscript: (() -> Unit)?, onDismiss: () -> Unit) {
    ModalBottomSheet(onDismissRequest = onDismiss) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .padding(horizontal = 20.dp)
                .padding(bottom = 16.dp)
                .verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Text(title, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
            val date = if (info.pubDateMs > 0) {
                java.text.SimpleDateFormat("d MMMM yyyy", Locale.forLanguageTag("pl-PL")).format(java.util.Date(info.pubDateMs))
            } else ""
            Text(
                listOf(info.podcastTitle, date).filter { it.isNotBlank() }.joinToString(" · "),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.primary
            )
            Text(
                info.description.ifBlank { "Ten odcinek nie ma opisu." },
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            if (onOpenTranscript != null) {
                TextButton(onClick = onOpenTranscript) { Text("Transkrypcja odcinka") }
            }
            if (onOpenPodcast != null) {
                TextButton(onClick = onOpenPodcast) { Text("Wszystkie odcinki podcastu") }
            }
        }
    }
}
