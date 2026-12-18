package pl.radiodrive.app.ui.components

import androidx.compose.runtime.State
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.staticCompositionLocalOf

/**
 * Live playback position (ms), ticking every ~250 ms.
 *
 * Kept out of [pl.radiodrive.app.model.PlayerUiState] on purpose: if the position lived in the big
 * UI state, every tick would recompose the whole MainScreen tree. Leaf composables that actually show
 * the position read `LocalPlaybackPositionMs.current.value`, so only they recompose.
 */
val LocalPlaybackPositionMs = staticCompositionLocalOf<State<Long>> { mutableLongStateOf(0L) }
