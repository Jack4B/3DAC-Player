package pl.radiodrive.app.ui.screens

import androidx.compose.foundation.layout.Box
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.MenuDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.vector.ImageVector

/**
 * One line of a "⋮" menu, the same in the whole app. The order is the same too: playing and lists,
 * then what it is about, changing it, going elsewhere, and what removes something ([removes]) last.
 */
@Composable
internal fun MenuLine(title: String, icon: ImageVector, removes: Boolean = false, onClick: () -> Unit) {
    val error = MaterialTheme.colorScheme.error
    DropdownMenuItem(
        text = { Text(title) },
        leadingIcon = { Icon(icon, contentDescription = null) },
        onClick = onClick,
        colors = if (removes) MenuDefaults.itemColors(textColor = error, leadingIconColor = error) else MenuDefaults.itemColors()
    )
}

/** The ⋮ of a row with its menu; the lines call the given function to close it. */
@Composable
internal fun RowMenu(description: String, lines: @Composable (close: () -> Unit) -> Unit) {
    var open by remember { mutableStateOf(false) }
    Box {
        IconButton(onClick = { open = true }) {
            Icon(Icons.Rounded.MoreVert, contentDescription = description, tint = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        DropdownMenu(expanded = open, onDismissRequest = { open = false }) { lines { open = false } }
    }
}
