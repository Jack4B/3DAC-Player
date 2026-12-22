package pl.radiodrive.app.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Sort
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.InputChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp

/**
 * The one row above the covers in "Muzyka" and "Książki": filters, sorting and a menu for the rest.
 * Searching is the magnifier at the top; what it was asked to show here is [query], with a cross to take it off.
 */
@Composable
internal fun <T> LibraryToolbar(
    sortOptions: List<T>,
    sortOrder: T,
    sortLabel: (T) -> String,
    onSort: (T) -> Unit,
    query: String,
    onClearQuery: () -> Unit,
    syncing: String?,
    menu: @Composable ColumnScope.(close: () -> Unit) -> Unit,
    modifier: Modifier = Modifier,
    filters: LazyListScope.() -> Unit
) {
    var showSort by remember { mutableStateOf(false) }
    var showMenu by remember { mutableStateOf(false) }
    Column(modifier, verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            LazyRow(modifier = Modifier.weight(1f), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                if (query.isNotBlank()) {
                    item(key = "query") {
                        InputChip(
                            selected = true,
                            onClick = onClearQuery,
                            label = { Text("„$query”", maxLines = 1, overflow = TextOverflow.Ellipsis) },
                            trailingIcon = { Icon(Icons.Rounded.Close, contentDescription = "Pokaż wszystko", modifier = Modifier.size(18.dp)) }
                        )
                    }
                }
                filters()
            }
            Box {
                IconButton(onClick = { showSort = true }) {
                    Icon(Icons.AutoMirrored.Rounded.Sort, contentDescription = "Sortuj", tint = MaterialTheme.colorScheme.primary)
                }
                DropdownMenu(expanded = showSort, onDismissRequest = { showSort = false }) {
                    sortOptions.forEach { option ->
                        DropdownMenuItem(
                            text = {
                                Text(
                                    if (option == sortOrder) "✓ ${sortLabel(option)}" else sortLabel(option),
                                    fontWeight = if (option == sortOrder) FontWeight.Bold else FontWeight.Normal
                                )
                            },
                            onClick = {
                                onSort(option)
                                showSort = false
                            }
                        )
                    }
                }
            }
            Box {
                IconButton(onClick = { showMenu = true }) {
                    Icon(Icons.Rounded.MoreVert, contentDescription = "Więcej opcji biblioteki")
                }
                DropdownMenu(expanded = showMenu, onDismissRequest = { showMenu = false }) { menu { showMenu = false } }
            }
        }
        if (syncing != null) {
            Row(
                modifier = Modifier.fillMaxWidth().padding(horizontal = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                CircularProgressIndicator(modifier = Modifier.size(14.dp), strokeWidth = 2.dp)
                Text(
                    syncing,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
    }
}

/** What the last look for new files found, at the top of the menu. */
@Composable
internal fun LibraryMenuNote(text: String) {
    if (text.isBlank()) return
    Text(
        text,
        style = MaterialTheme.typography.labelMedium,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp)
    )
}
