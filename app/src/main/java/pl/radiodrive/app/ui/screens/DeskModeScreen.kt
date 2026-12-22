package pl.radiodrive.app.ui.screens

import android.text.format.DateFormat
import android.view.WindowManager
import androidx.activity.compose.LocalActivity
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.displayCutoutPadding
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Alarm
import androidx.compose.material.icons.rounded.Bolt
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Forward30
import androidx.compose.material.icons.rounded.LightMode
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.SkipNext
import androidx.compose.material.icons.rounded.SkipPrevious
import androidx.compose.material.icons.rounded.Bedtime
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import kotlinx.coroutines.delay
import pl.radiodrive.app.data.PodcastCodec
import pl.radiodrive.app.model.PlaybackSource
import pl.radiodrive.app.model.PlayerUiState
import pl.radiodrive.app.ui.DeskMode
import pl.radiodrive.app.ui.PowerState
import pl.radiodrive.app.ui.components.Back15Icon
import pl.radiodrive.app.ui.components.CoverArtworkBox
import pl.radiodrive.app.ui.components.DynamicAmbientMeshBackground
import pl.radiodrive.app.ui.components.rememberDynamicArtworkColors
import pl.radiodrive.app.ui.components.rememberPlayShape
import pl.radiodrive.app.ui.theme.Corners
import pl.radiodrive.app.ui.theme.NightColors
import java.time.LocalDateTime
import java.time.format.DateTimeFormatter
import java.util.Locale

private val dateFormat = DateTimeFormatter.ofPattern("EEEE, d MMMM", Locale.forLanguageTag("pl"))

/**
 * "Na biurko": a phone standing on its charger shows the time, the cover and big buttons.
 * The moon switches to amber on black with the screen turned down, for the bedside table.
 */
@Composable
fun DeskModeScreen(
    state: PlayerUiState,
    power: PowerState,
    /** "7:00", when an alarm is set. */
    alarmTime: String?,
    onClose: () -> Unit,
    onTogglePlayPause: () -> Unit,
    onSkipPrevious: () -> Unit,
    onSkipNext: () -> Unit,
    onSeekDelta: (Long) -> Unit,
    /** Over everything: the ringing alarm with its buttons. */
    banner: @Composable () -> Unit = {},
    now: State<LocalDateTime> = rememberMinuteClock()
) {
    var dimmed by rememberSaveable { mutableStateOf(false) }
    WholeScreen(dimmed)

    val time = now.value
    val (dx, dy) = DeskMode.shift(time.hour * 60 + time.minute)
    val text = if (dimmed) NightColors.text else MaterialTheme.colorScheme.onSurface
    val soft = if (dimmed) NightColors.textDim else MaterialTheme.colorScheme.onSurfaceVariant
    val brand = if (state.activeSource == PlaybackSource.RADIO) state.currentStation?.brandColorHex else null

    Surface(color = if (dimmed) NightColors.background else MaterialTheme.colorScheme.background, contentColor = text, modifier = Modifier.fillMaxSize()) {
        Box(Modifier.fillMaxSize()) {
            if (!dimmed) DynamicAmbientMeshBackground(rememberDynamicArtworkColors(state.liveArtworkPath, brand), state.isPlaying)
            BoxWithConstraints(Modifier.fillMaxSize().displayCutoutPadding().padding(20.dp).offset(dx.dp, dy.dp)) {
                val hours = if (DateFormat.is24HourFormat(LocalContext.current)) "HH:mm" else "h:mm"
                val clock = time.format(DateTimeFormatter.ofPattern(hours))
                val width = maxWidth
                val height = maxHeight
                val note: @Composable () -> Unit = { DeskNotes(power, alarmTime, soft) }
                if (width > height) {
                    val half = (width - 28.dp) / 2
                    val cover = minOf(height * 0.52f, half)
                    Row(Modifier.fillMaxSize(), horizontalArrangement = Arrangement.spacedBy(28.dp), verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.width(half)) {
                            DeskClock(clock, half, height * 0.5f, text)
                            Text(time.format(dateFormat).replaceFirstChar { it.uppercase() }, style = MaterialTheme.typography.titleLarge, color = soft)
                            Spacer(Modifier.height(12.dp))
                            note()
                        }
                        Column(Modifier.width(half).fillMaxHeight(), verticalArrangement = Arrangement.Center, horizontalAlignment = Alignment.CenterHorizontally) {
                            DeskCover(state, cover, dimmed)
                            Spacer(Modifier.height(8.dp))
                            DeskTitles(state, text, soft)
                            Spacer(Modifier.height(8.dp))
                            DeskButtons(state, dimmed, 64.dp, onTogglePlayPause, onSkipPrevious, onSkipNext, onSeekDelta)
                        }
                    }
                } else {
                    val cover = minOf(width * 0.78f, height * 0.38f)
                    Column(Modifier.fillMaxSize(), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.SpaceEvenly) {
                        Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.padding(top = 24.dp)) {
                            DeskClock(clock, width * 0.92f, height * 0.2f, text)
                            Text(time.format(dateFormat).replaceFirstChar { it.uppercase() }, style = MaterialTheme.typography.titleLarge, color = soft)
                            Spacer(Modifier.height(8.dp))
                            note()
                        }
                        DeskCover(state, cover, dimmed)
                        DeskTitles(state, text, soft)
                        DeskButtons(state, dimmed, 80.dp, onTogglePlayPause, onSkipPrevious, onSkipNext, onSeekDelta)
                    }
                }
                Row(Modifier.align(Alignment.TopEnd)) {
                    IconButton(onClick = { dimmed = !dimmed }) {
                        Icon(
                            if (dimmed) Icons.Rounded.LightMode else Icons.Rounded.Bedtime,
                            contentDescription = if (dimmed) "Rozjaśnij" else "Przyciemnij na noc",
                            tint = soft
                        )
                    }
                    IconButton(onClick = onClose) { Icon(Icons.Rounded.Close, contentDescription = "Zamknij tryb „Na biurko”", tint = soft) }
                }
                Box(Modifier.align(Alignment.TopCenter).widthIn(max = 520.dp).padding(top = 48.dp)) { banner() }
            }
        }
    }
}

/** As large as fits in [width] x [height], whatever the font size of the system. */
@Composable
private fun DeskClock(clock: String, width: Dp, height: Dp, color: Color) {
    // a digit is 0.6 of the font's size wide, the colon half of that
    val size = minOf(width / (clock.length * 0.6f - 0.3f), height * 0.95f)
    Text(
        clock,
        fontSize = with(LocalDensity.current) { size.toSp() },
        lineHeight = with(LocalDensity.current) { (size * 1.05f).toSp() },
        fontWeight = FontWeight.SemiBold,
        style = MaterialTheme.typography.displayLarge.copy(fontFeatureSettings = "tnum"),
        maxLines = 1,
        softWrap = false,
        color = color
    )
}

@Composable
private fun DeskNotes(power: PowerState, alarmTime: String?, color: Color) {
    Row(horizontalArrangement = Arrangement.spacedBy(16.dp), verticalAlignment = Alignment.CenterVertically) {
        if (power.charging) DeskNote(Icons.Rounded.Bolt, "${power.percent}%", color)
        if (alarmTime != null) DeskNote(Icons.Rounded.Alarm, alarmTime, color)
    }
}

@Composable
private fun DeskNote(icon: ImageVector, label: String, color: Color) {
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
        Icon(icon, contentDescription = if (icon == Icons.Rounded.Alarm) "Budzik" else "Ładowanie", tint = color, modifier = Modifier.size(18.dp))
        Text(label, style = MaterialTheme.typography.titleMedium, color = color)
    }
}

@Composable
private fun DeskCover(state: PlayerUiState, size: Dp, dimmed: Boolean) {
    val isRadio = state.activeSource == PlaybackSource.RADIO
    CoverArtworkBox(
        artworkPathOrUrl = state.liveArtworkPath,
        fallbackLabel = state.liveTitle.ifBlank { "3DAC" },
        cornerRadius = Corners.large,
        brandColorHex = if (isRadio) state.currentStation?.brandColorHex else null,
        isLogoMode = isRadio,
        modifier = Modifier.size(size).aspectRatio(1f).alpha(if (dimmed) 0.35f else 1f)
    )
}

/** What stands under the title: why nothing plays, else the artist or chapter; not the codec of a station. */
internal fun deskLine(state: PlayerUiState): String = when {
    state.isBuffering -> "Łączę…"
    !state.isPlaying && !state.errorMessage.isNullOrBlank() -> state.errorMessage
    state.activeSource == PlaybackSource.RADIO && state.liveSubtitle == state.currentStation?.subtitle -> ""
    else -> state.liveSubtitle
}

@Composable
private fun DeskTitles(state: PlayerUiState, text: Color, soft: Color) {
    Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.widthIn(max = 520.dp).fillMaxWidth()) {
        Text(
            state.liveTitle.ifBlank { "Nic teraz nie gra" },
            style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold, color = text,
            maxLines = 1, overflow = TextOverflow.Ellipsis, textAlign = TextAlign.Center
        )
        val line = deskLine(state)
        if (line.isNotBlank()) {
            Text(line, style = MaterialTheme.typography.bodyLarge, color = soft, maxLines = 1, overflow = TextOverflow.Ellipsis, textAlign = TextAlign.Center)
        }
    }
}

@Composable
private fun DeskButtons(
    state: PlayerUiState,
    dimmed: Boolean,
    size: Dp,
    onTogglePlayPause: () -> Unit,
    onSkipPrevious: () -> Unit,
    onSkipNext: () -> Unit,
    onSeekDelta: (Long) -> Unit
) {
    // in a book and an episode the big buttons move within it, as in the car mode
    val seeks = state.activeSource == PlaybackSource.AUDIOBOOK || (state.activeSource == PlaybackSource.OFFLINE && PodcastCodec.isEpisode(state.currentTrack))
    val tonal = if (dimmed) IconButtonDefaults.filledTonalIconButtonColors(NightColors.button, NightColors.text) else IconButtonDefaults.filledTonalIconButtonColors()
    val main = if (dimmed) IconButtonDefaults.filledIconButtonColors(NightColors.accent, NightColors.onAccent) else IconButtonDefaults.filledIconButtonColors()
    val icon = Modifier.size(size * 0.5f)
    Row(horizontalArrangement = Arrangement.spacedBy(20.dp), verticalAlignment = Alignment.CenterVertically) {
        FilledTonalIconButton(onClick = { if (seeks) onSeekDelta(-15_000L) else onSkipPrevious() }, colors = tonal, modifier = Modifier.size(size)) {
            if (seeks) Back15Icon(icon) else Icon(Icons.Rounded.SkipPrevious, contentDescription = "Poprzedni", modifier = icon)
        }
        FilledIconButton(onClick = onTogglePlayPause, colors = main, shape = rememberPlayShape(state.isPlaying), modifier = Modifier.size(size * 1.25f)) {
            if (state.isBuffering) CircularProgressIndicator(color = if (dimmed) NightColors.onAccent else MaterialTheme.colorScheme.onPrimary, strokeWidth = 3.dp, modifier = icon)
            else Icon(if (state.isPlaying) Icons.Rounded.Pause else Icons.Rounded.PlayArrow, contentDescription = if (state.isPlaying) "Pauza" else "Graj", modifier = Modifier.size(size * 0.65f))
        }
        FilledTonalIconButton(onClick = { if (seeks) onSeekDelta(30_000L) else onSkipNext() }, colors = tonal, modifier = Modifier.size(size)) {
            Icon(if (seeks) Icons.Rounded.Forward30 else Icons.Rounded.SkipNext, contentDescription = if (seeks) "Do przodu 30s" else "Następny", modifier = icon)
        }
    }
}

/** The time, changing at the start of every minute. */
@Composable
fun rememberMinuteClock(): State<LocalDateTime> = produceState(LocalDateTime.now()) {
    while (true) {
        val t = LocalDateTime.now()
        value = t
        delay(60_000L - (t.second * 1_000L + t.nano / 1_000_000) + 20L)
    }
}

/** Hides the system's bars while shown, and turns the light down when [dimmed]. */
@Composable
private fun WholeScreen(dimmed: Boolean) {
    val window = LocalActivity.current?.window ?: return
    DisposableEffect(window) {
        val bars = WindowCompat.getInsetsController(window, window.decorView)
        bars.systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
        bars.hide(WindowInsetsCompat.Type.systemBars())
        onDispose { bars.show(WindowInsetsCompat.Type.systemBars()) }
    }
    DisposableEffect(window, dimmed) {
        fun light(value: Float) { window.attributes = window.attributes.apply { screenBrightness = value } }
        if (dimmed) light(0.03f)
        onDispose { light(WindowManager.LayoutParams.BRIGHTNESS_OVERRIDE_NONE) }
    }
}
