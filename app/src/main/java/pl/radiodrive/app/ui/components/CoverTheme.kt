package pl.radiodrive.app.ui.components

import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.graphics.Color
import pl.radiodrive.app.model.PlaybackSource
import pl.radiodrive.app.model.PlayerUiState
import pl.radiodrive.app.ui.theme.CoverScheme

/** [content] in the colours of what is playing now; the app's own colours when the cover has none. */
@Composable
fun CoverTheme(state: PlayerUiState, content: @Composable () -> Unit) {
    val brand = if (state.activeSource == PlaybackSource.RADIO) state.currentStation?.brandColorHex else null
    val seed = rememberCoverSeed(state.liveArtworkPath, brand)
    val base = MaterialTheme.colorScheme
    val scheme = remember(seed, base) { seed?.let { CoverScheme.from(it, base) } ?: base }
    MaterialTheme(colorScheme = scheme, content = content)
}

/** The leading colour of the cover, else (a black and white logo) the station's own; null when there is neither. */
@Composable
private fun rememberCoverSeed(artworkPathOrUrl: String, brandColorHex: Long?): Color? =
    listOfNotNull(rememberExtractedColors(artworkPathOrUrl)?.primaryGlow, brandColorHex?.let { Color(it) })
        .firstOrNull(CoverScheme::hasColour)
