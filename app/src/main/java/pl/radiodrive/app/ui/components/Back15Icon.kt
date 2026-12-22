package pl.radiodrive.app.ui.components

import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Replay
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.text.font.FontWeight

/** Back 15 s: Material has the arrow with 5, 10 and 30, so the number is written in. */
@Composable
internal fun Back15Icon(modifier: Modifier = Modifier) {
    BoxWithConstraints(modifier, contentAlignment = Alignment.Center) {
        val side = maxWidth
        Icon(Icons.Rounded.Replay, contentDescription = "Cofnij 15 s", modifier = Modifier.fillMaxSize())
        val size = with(LocalDensity.current) { (side * 0.27f).toSp() }
        Text(
            "15",
            fontSize = size,
            lineHeight = size,
            fontWeight = FontWeight.Black,
            maxLines = 1,
            softWrap = false,
            modifier = Modifier.padding(top = side * 0.09f).clearAndSetSemantics { }
        )
    }
}
