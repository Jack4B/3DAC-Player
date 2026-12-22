package pl.radiodrive.app.ui.screens

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.TextAutoSize
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.List
import androidx.compose.material.icons.automirrored.rounded.QueueMusic
import androidx.compose.material.icons.rounded.Bookmarks
import androidx.compose.material.icons.rounded.ChevronLeft
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material.icons.rounded.DirectionsCar
import androidx.compose.material.icons.rounded.Equalizer
import androidx.compose.material.icons.rounded.FastForward
import androidx.compose.material.icons.rounded.Forward30
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.Lyrics
import androidx.compose.material.icons.rounded.MoreHoriz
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
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.chrisbanes.haze.HazeState
import java.util.Locale
import kotlin.math.abs
import pl.radiodrive.app.data.LyricLine
import pl.radiodrive.app.data.PodcastChapter
import pl.radiodrive.app.data.RadioLibraryMatch
import pl.radiodrive.app.data.SeriesVolume
import pl.radiodrive.app.model.Audiobook
import pl.radiodrive.app.model.AudiobookChapter
import pl.radiodrive.app.model.OfflineTrack
import pl.radiodrive.app.model.PlayerUiState
import pl.radiodrive.app.model.RepeatModeOption
import pl.radiodrive.app.ui.components.Back15Icon
import pl.radiodrive.app.ui.components.DynamicArtworkColors
import pl.radiodrive.app.ui.components.PrecisionSeekBar
import pl.radiodrive.app.ui.components.appGlass
import pl.radiodrive.app.ui.theme.AppShapes
import pl.radiodrive.app.util.TimeFormatters

/**
 * Five buttons in the same places whatever plays: what belongs to it (words, description, speed),
 * the equalizer, what comes next, the car mode and everything used less often.
 */
@Composable
internal fun PlayerActionBar(
    state: PlayerUiState,
    podcastInfo: PlayerPodcastInfo?,
    onEnterCarMode: () -> Unit,
    onOpenEqualizer: () -> Unit,
    onOpenLyrics: () -> Unit,
    isRadio: Boolean,
    book: Audiobook?,
    openSheet: (PlayerSheet?) -> Unit,
    isEpisode: Boolean,
    hazeState: HazeState,
    isLandscape: Boolean
) {
    Row(
        modifier = Modifier
            .padding(bottom = 6.dp)
            .fillMaxWidth()
            .appGlass(hazeState, AppShapes.extraLarge)
            .padding(horizontal = 6.dp, vertical = if (isLandscape) 2.dp else 6.dp),
        horizontalArrangement = Arrangement.spacedBy(2.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        val slot = Modifier.weight(1f)
        when {
            book != null -> PlayerBottomChip(
                icon = Icons.Rounded.Speed,
                label = String.format(Locale.US, "%.2gx", state.playbackSpeed),
                active = abs(state.playbackSpeed - 1.0f) > 0.03f || state.skipSilence || state.loudnessGainDb > 0,
                onClick = { openSheet(PlayerSheet.SPEED) },
                modifier = slot,
                description = "Prędkość i głos lektora"
            )
            isEpisode && podcastInfo != null ->
                PlayerBottomChip(Icons.Rounded.Info, "Opis", active = false, onClick = { openSheet(PlayerSheet.EPISODE_INFO) }, modifier = slot)
            else -> PlayerBottomChip(Icons.Rounded.Lyrics, "Tekst", active = false, onClick = onOpenLyrics, modifier = slot)
        }
        PlayerBottomChip(Icons.Rounded.Equalizer, "EQ", active = state.settings.eqEnabled, onClick = onOpenEqualizer, modifier = slot, description = "Korektor")
        when {
            book != null -> PlayerBottomChip(
                Icons.Rounded.Bookmarks, "Zakładki", active = book.bookmarks.isNotEmpty(), onClick = { openSheet(PlayerSheet.BOOKMARKS) }, modifier = slot
            )
            isRadio -> PlayerBottomChip(Icons.Rounded.History, "Historia", active = false, onClick = { openSheet(PlayerSheet.RADIO_HISTORY) }, modifier = slot)
            else -> PlayerBottomChip(Icons.AutoMirrored.Rounded.QueueMusic, "Kolejka", active = false, onClick = { openSheet(PlayerSheet.QUEUE) }, modifier = slot)
        }
        PlayerBottomChip(Icons.Rounded.DirectionsCar, "Auto", active = false, onClick = onEnterCarMode, modifier = slot, description = "Tryb Auta")
        PlayerBottomChip(Icons.Rounded.MoreHoriz, "Więcej", active = false, onClick = { openSheet(PlayerSheet.MORE) }, modifier = slot)
    }
}

/**
 * Previous, play and next, or the skips of a book and an episode (held down: a whole minute).
 * On the outside: the episodes around this one, or shuffle and repeat for music.
 */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
internal fun PlayerTransport(
    state: PlayerUiState,
    onTogglePlayPause: () -> Unit,
    onSkipNext: () -> Unit,
    onSkipPrevious: () -> Unit,
    onSeekDelta: (Long) -> Unit,
    onToggleShuffle: () -> Unit,
    onCycleRepeatMode: () -> Unit,
    showTapFeedback: (String) -> Unit,
    isBook: Boolean,
    playShape: Shape,
    isEpisode: Boolean,
    /** Music with a queue of its own order: not radio, an episode or one video. */
    hasPlayOrder: Boolean,
    isLandscape: Boolean
) {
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
        } else if (hasPlayOrder) {
            val on = state.settings.shuffleOffline
            PlayOrderButton(Icons.Rounded.Shuffle, "Losowo", if (on) "Włączone" else "Wyłączone", active = on, onClick = onToggleShuffle)
        }
        SkipButton(
            onClick = { if (seeks) onSeekDelta(-15_000L) else onSkipPrevious() },
            onHold = if (seeks) ({ onSeekDelta(-60_000L); showTapFeedback("−1 min") }) else null,
            holdLabel = "Cofnij o minutę",
            size = sideBtnSize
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

        SkipButton(
            onClick = { if (seeks) onSeekDelta(30_000L) else onSkipNext() },
            onHold = if (seeks) ({ onSeekDelta(60_000L); showTapFeedback("+1 min") }) else null,
            holdLabel = "Do przodu o minutę",
            size = sideBtnSize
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
        } else if (hasPlayOrder) {
            val mode = state.settings.repeatMode
            PlayOrderButton(
                icon = if (mode == RepeatModeOption.ONE) Icons.Rounded.RepeatOne else Icons.Rounded.Repeat,
                label = "Powtarzanie",
                stateText = when (mode) {
                    RepeatModeOption.OFF -> "Wyłączone"
                    RepeatModeOption.ALL -> "Cała lista"
                    RepeatModeOption.ONE -> "Jeden utwór"
                },
                active = mode != RepeatModeOption.OFF,
                onClick = onCycleRepeatMode
            )
        }
    }
}

/** Shuffle or repeat, at the ends of the play buttons; filled while it is on. */
@Composable
private fun PlayOrderButton(icon: ImageVector, label: String, stateText: String, active: Boolean, onClick: () -> Unit) {
    IconButton(
        onClick = onClick,
        colors = IconButtonDefaults.iconButtonColors(
            containerColor = if (active) MaterialTheme.colorScheme.primaryContainer else Color.Transparent,
            contentColor = if (active) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.onSurfaceVariant
        ),
        modifier = Modifier.semantics { stateDescription = stateText }
    ) {
        Icon(icon, contentDescription = label)
    }
}

/** A round button next to "play"; [onHold] makes the longer skip. */
@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun SkipButton(onClick: () -> Unit, onHold: (() -> Unit)?, holdLabel: String, size: Dp, content: @Composable () -> Unit) {
    Surface(
        shape = CircleShape,
        color = MaterialTheme.colorScheme.secondaryContainer,
        contentColor = MaterialTheme.colorScheme.onSecondaryContainer,
        modifier = Modifier
            .size(size)
            .clip(CircleShape)
            .combinedClickable(role = Role.Button, onLongClickLabel = holdLabel.takeIf { onHold != null }, onLongClick = onHold, onClick = onClick)
    ) {
        Box(contentAlignment = Alignment.Center) { content() }
    }
}

/** Title, artist or station, quality, the line being sung, the present chapter. */
@Composable
internal fun PlayerTitles(
    state: PlayerUiState,
    podcastInfo: PlayerPodcastInfo?,
    nextVolume: SeriesVolume?,
    onOpenPodcast: (() -> Unit)?,
    inlineSyncedLyrics: List<LyricLine>,
    onOpenFullLyrics: () -> Unit,
    radioLibraryMatch: RadioLibraryMatch?,
    onPlayRadioLibraryMatch: ((OfflineTrack) -> Unit)?,
    onCycleAbLoop: () -> Unit,
    onOpenEqualizer: () -> Unit,
    onOpenCurrentAlbum: (() -> Unit)?,
    onOpenCurrentBookDetail: (() -> Unit)?,
    onPlayAudiobookChapter: (Audiobook, Int, Long) -> Unit,
    isRadio: Boolean,
    isMusic: Boolean,
    isBook: Boolean,
    book: Audiobook?,
    openSheet: (PlayerSheet?) -> Unit,
    isEpisode: Boolean,
    episodeChapters: List<PodcastChapter>,
    episodeTimeMs: Long,
    episodeChapterIdx: Int,
    seekToChapter: (Int) -> Unit,
    activeChapterIdx: Int,
    activeChapter: AudiobookChapter?,
    dynamicColors: DynamicArtworkColors,
    inlineLyricIdx: Int,
    isLandscape: Boolean
) {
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
        val loopStart = state.abLoopStartMs
        if (fmtLabel.isNotBlank() || isEpisode || loopStart != null) {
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
                if (isEpisode && podcastInfo != null) {
                    val speed = podcastInfo.speed
                    val changed = abs(speed - 1f) > 0.01f
                    Surface(
                        onClick = { openSheet(PlayerSheet.EPISODE_SPEED) },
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
                } else if (!isRadio && loopStart != null) {
                    // a loop is started from "Więcej"; the next taps set its end and take it off
                    val loopEnd = state.abLoopEndMs
                    Surface(
                        onClick = onCycleAbLoop,
                        shape = AppShapes.pill,
                        color = MaterialTheme.colorScheme.primaryContainer,
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.55f))
                    ) {
                        Text(
                            text = if (loopEnd != null) "A–B ${TimeFormatters.formatTimestamp(loopStart)}–${TimeFormatters.formatTimestamp(loopEnd)}"
                            else "A: ${TimeFormatters.formatTimestamp(loopStart)} → B",
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onPrimaryContainer,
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
                    onClick = { openSheet(PlayerSheet.EPISODE_CHAPTERS) },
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
                    onClick = { openSheet(PlayerSheet.CHAPTERS) },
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
}

@Composable
private fun PlayerBottomChip(
    icon: ImageVector,
    label: String,
    active: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    /** Read aloud instead of a short [label]. */
    description: String = label
) {
    Surface(
        onClick = onClick,
        shape = AppShapes.large,
        color = if (active) MaterialTheme.colorScheme.primaryContainer else Color.Transparent,
        modifier = modifier.semantics { contentDescription = description }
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
                contentDescription = null,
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
                // a large font on a small phone: smaller letters instead of "Zakła…"
                autoSize = TextAutoSize.StepBased(minFontSize = 9.sp, maxFontSize = MaterialTheme.typography.labelMedium.fontSize, stepSize = 0.5.sp)
            )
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

/** The seek bar; for radio the button that skips an ad and, when the stream can be wound back, that. */
@Composable
internal fun PlayerProgress(
    state: PlayerUiState,
    onSeekTo: (Long) -> Unit,
    onSeekDelta: (Long) -> Unit,
    onTriggerManualAdSkip: () -> Unit,
    onCancelAdSkip: () -> Unit,
    onRadioGoLive: () -> Unit,
    onRadioSaveSong: () -> Unit,
    livePositionMs: Long,
    isRadio: Boolean,
    isBook: Boolean,
    book: Audiobook?,
    isAdBusy: Boolean,
    activeChapter: AudiobookChapter?,
    isLandscape: Boolean
) {
    if (isRadio) {
        if (state.offersAdSkip) Surface(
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
            if (state.offersAdSkip) Spacer(modifier = Modifier.height(6.dp))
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
            isPlaying = state.isPlaying && !state.isBuffering,
            onSeekCommitted = onSeekTo
        )
    }
}
