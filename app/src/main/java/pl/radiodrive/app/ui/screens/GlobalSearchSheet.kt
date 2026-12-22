package pl.radiodrive.app.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.MenuBook
import androidx.compose.material.icons.automirrored.rounded.PlaylistPlay
import androidx.compose.material.icons.rounded.Album
import androidx.compose.material.icons.rounded.Bookmark
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material.icons.rounded.Person
import androidx.compose.material.icons.rounded.Podcasts
import androidx.compose.material.icons.rounded.Radio
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import pl.radiodrive.app.data.EpisodeHit
import pl.radiodrive.app.data.GlobalSearch
import pl.radiodrive.app.data.GlobalSearchResults
import pl.radiodrive.app.data.PodcastFeed
import pl.radiodrive.app.data.PodcastSubscription
import pl.radiodrive.app.data.UserPlaylist
import pl.radiodrive.app.model.Audiobook
import pl.radiodrive.app.model.AudiobookBookmark
import pl.radiodrive.app.model.MainTab
import pl.radiodrive.app.model.OfflineGroup
import pl.radiodrive.app.model.OfflineTrack
import pl.radiodrive.app.model.RadioStation
import pl.radiodrive.app.ui.components.rememberExpandedSheetState
import pl.radiodrive.app.ui.theme.AppShapes
import pl.radiodrive.app.util.TimeFormatters
import pl.radiodrive.app.util.plural
import pl.radiodrive.app.util.quietly

class GlobalSearchActions(
    val playStation: (RadioStation) -> Unit,
    val openGroup: (OfflineGroup) -> Unit,
    val playTrack: (OfflineTrack) -> Unit,
    val openAudiobook: (Audiobook) -> Unit,
    val playBookmark: (Audiobook, AudiobookBookmark) -> Unit,
    val playPlaylist: (UserPlaylist) -> Unit,
    val openPodcast: (PodcastSubscription) -> Unit,
    val playEpisode: (PodcastFeed, Int) -> Unit,
    /** All matches among the covers of "Muzyka" or "Książki". */
    val showInTab: (LibraryFilter) -> Unit = {}
)

/** Show in [tab] only what matches [query]. */
data class LibraryFilter(val tab: MainTab, val query: String)

/** The kinds of results, those of the tab the search was opened from first. */
internal fun searchOrder(from: MainTab): List<MainTab> =
    listOf(MainTab.RADIO, MainTab.MUSIC, MainTab.AUDIOBOOKS, MainTab.PODCASTS).sortedBy { it != from }

/** One search box for radio, music, audiobooks, bookmarks, playlists and podcasts. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun GlobalSearchSheet(
    query: String,
    results: GlobalSearchResults,
    onQueryChange: (String) -> Unit,
    actions: GlobalSearchActions,
    onDismiss: () -> Unit,
    openedFrom: MainTab = MainTab.HOME
) {
    val sheetState = rememberExpandedSheetState()
    val focus = remember { FocusRequester() }
    LaunchedEffect(Unit) { quietly { focus.requestFocus() } }
    // Every pick closes the search, so the player / detail screen is visible right away.
    val pick: (() -> Unit) -> Unit = { action -> action(); onDismiss() }
    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = sheetState) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .fillMaxHeight(0.94f)
                .navigationBarsPadding()
                .imePadding()
                .padding(horizontal = 16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            OutlinedTextField(
                value = query,
                onValueChange = onQueryChange,
                singleLine = true,
                placeholder = { Text("Stacje, utwory, książki, podcasty…") },
                leadingIcon = { Icon(Icons.Rounded.Search, contentDescription = null) },
                trailingIcon = {
                    if (query.isNotEmpty()) {
                        IconButton(onClick = { onQueryChange("") }) { Icon(Icons.Rounded.Close, contentDescription = "Wyczyść") }
                    }
                },
                shape = AppShapes.medium,
                modifier = Modifier.fillMaxWidth().focusRequester(focus)
            )
            val trimmed = query.trim()
            when {
                trimmed.length < GlobalSearch.MIN_QUERY -> Hint("Wpisz co najmniej ${GlobalSearch.MIN_QUERY} znaki. Szukam w radiu, muzyce, audiobookach, zakładkach, playlistach i podcastach.")
                results.isEmpty -> Hint("Nic nie znaleziono dla „$trimmed”.")
                else -> LazyColumn(verticalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.fillMaxWidth()) {
                    val showAll: (MainTab) -> Unit = { tab -> pick { actions.showInTab(LibraryFilter(tab, trimmed)) } }
                    searchOrder(openedFrom).forEach { kind ->
                        when (kind) {
                            MainTab.RADIO -> {
                            section("Radio", results.stations, { "st_" + it.id }) { st ->
                                ResultRow(Icons.Rounded.Radio, st.name, st.subtitle) { pick { actions.playStation(st) } }
                            }
                            }
                            MainTab.MUSIC -> {
                            section("Artyści", results.artists, { "ar_" + it.id }) { g ->
                                ResultRow(Icons.Rounded.Person, g.title, plural(g.trackCount, "utwór", "utwory", "utworów")) { pick { actions.openGroup(g) } }
                            }
                            section("Albumy", results.albums, { "al_" + it.id }) { g ->
                                ResultRow(Icons.Rounded.Album, g.title, g.subtitle) { pick { actions.openGroup(g) } }
                            }
                            section("Utwory", results.tracks, { "tr_" + it.uriString }) { t ->
                                ResultRow(Icons.Rounded.MusicNote, t.title, listOf(t.artist, t.album).filter { it.isNotBlank() }.joinToString(" · ")) {
                                    pick { actions.playTrack(t) }
                                }
                            }
                                if (results.artists.isNotEmpty() || results.albums.isNotEmpty() || results.tracks.isNotEmpty()) {
                                    item(key = "all_music") { ShowAllButton("Pokaż wszystkie w Muzyce") { showAll(MainTab.MUSIC) } }
                                }
                            section("Playlisty", results.playlists, { "pl_" + it.id }) { p ->
                                ResultRow(Icons.AutoMirrored.Rounded.PlaylistPlay, p.name, "${plural(p.entries.size, "utwór", "utwory", "utworów")} · odtwórz") { pick { actions.playPlaylist(p) } }
                            }
                            }
                            MainTab.AUDIOBOOKS -> {
                            section("Audiobooki", results.audiobooks, { "bk_" + it.id }) { b ->
                                ResultRow(Icons.AutoMirrored.Rounded.MenuBook, b.title, b.author) { pick { actions.openAudiobook(b) } }
                            }
                                if (results.audiobooks.isNotEmpty()) {
                                    item(key = "all_books") { ShowAllButton("Pokaż wszystkie w Książkach") { showAll(MainTab.AUDIOBOOKS) } }
                                }
                            section("Zakładki", results.bookmarks, { "bm_" + it.second.id }) { (b, bm) ->
                                ResultRow(
                                    Icons.Rounded.Bookmark,
                                    bm.note.ifBlank { bm.chapterTitle },
                                    "${b.title} · ${bm.chapterTitle} · ${TimeFormatters.formatTimestamp(bm.positionMs)}"
                                ) { pick { actions.playBookmark(b, bm) } }
                            }
                            }
                            MainTab.PODCASTS -> {
                            section("Podcasty", results.podcasts, { "pc_" + it.feedUrl }) { sub ->
                                ResultRow(Icons.Rounded.Podcasts, sub.title, sub.author) { pick { actions.openPodcast(sub) } }
                            }
                            section("Odcinki podcastów", results.episodes, { "ep_" + it.feed.subscription.feedUrl + it.index }) { hit: EpisodeHit ->
                                ResultRow(Icons.Rounded.Podcasts, hit.episode.title, hit.feed.subscription.title) {
                                    pick { actions.playEpisode(hit.feed, hit.index) }
                                }
                            }
                            }
                            MainTab.HOME -> Unit
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun ShowAllButton(label: String, onClick: () -> Unit) {
    TextButton(onClick = onClick) { Text(label) }
}

private fun <T> LazyListScope.section(title: String, list: List<T>, key: (T) -> String, row: @Composable (T) -> Unit) {
    if (list.isEmpty()) return
    item(key = "h_$title") {
        Text(
            title,
            style = MaterialTheme.typography.labelLarge,
            color = MaterialTheme.colorScheme.primary,
            modifier = Modifier.padding(top = 8.dp, bottom = 2.dp)
        )
    }
    // The position keeps keys unique even when a source returns the same entry twice.
    itemsIndexed(list, key = { i, item -> "${title}_${i}_" + key(item) }) { _, item -> row(item) }
}

@Composable
private fun Hint(text: String) {
    Text(text, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(top = 8.dp))
}

@Composable
private fun ResultRow(icon: ImageVector, title: String, subtitle: String, onClick: () -> Unit) {
    Surface(onClick = onClick, shape = AppShapes.medium, color = MaterialTheme.colorScheme.surfaceContainer, modifier = Modifier.fillMaxWidth()) {
        Row(modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
            Icon(icon, contentDescription = null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(22.dp))
            Column(modifier = Modifier.weight(1f).padding(start = 12.dp)) {
                Text(title, style = MaterialTheme.typography.bodyLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
                if (subtitle.isNotBlank()) {
                    Text(subtitle, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
            }
        }
    }
}
