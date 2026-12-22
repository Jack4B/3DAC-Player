package pl.radiodrive.app.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Cast
import androidx.compose.material.icons.rounded.CastConnected
import androidx.compose.material.icons.rounded.DirectionsCar
import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.material.icons.rounded.FavoriteBorder
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.Timer
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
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
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import pl.radiodrive.app.cast.RemotePlayback
import pl.radiodrive.app.cast.RemotePlaybackState
import pl.radiodrive.app.model.Audiobook
import pl.radiodrive.app.model.PlayerUiState
import pl.radiodrive.app.ui.components.AnimatedAudioBars
import pl.radiodrive.app.ui.components.heroFade
import pl.radiodrive.app.ui.theme.AppShapes
import pl.radiodrive.app.util.TimeFormatters

/** The handle to pull the player down, what the music plays on, and the buttons at the top. */
@Composable
internal fun PlayerTopBar(
    state: PlayerUiState,
    podcastInfo: PlayerPodcastInfo?,
    onCollapse: () -> Unit,
    onEnterCarMode: () -> Unit,
    onToggleCurrentFavorite: (() -> Unit)?,
    onOpenBookOptions: (Audiobook) -> Unit,
    isRadio: Boolean,
    isMusic: Boolean,
    isBook: Boolean,
    book: Audiobook?,
    isAdBusy: Boolean,
    isCurrentFavorite: Boolean,
    remotePlayback: RemotePlayback?,
    remoteState: RemotePlaybackState?,
    openSheet: (PlayerSheet?) -> Unit,
    isEpisode: Boolean,
    isLandscape: Boolean
) {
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
                IconButton(onClick = { openSheet(PlayerSheet.REMOTE) }) {
                    Icon(
                        imageVector = if (remoteState?.connected != null) Icons.Rounded.CastConnected else Icons.Rounded.Cast,
                        contentDescription = "Odtwarzaj na urządzeniu",
                        tint = if (remoteState?.connected != null) MaterialTheme.colorScheme.primary
                        else MaterialTheme.colorScheme.onSurface
                    )
                }
            }
            IconButton(onClick = { openSheet(PlayerSheet.SLEEP) }) {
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
}
