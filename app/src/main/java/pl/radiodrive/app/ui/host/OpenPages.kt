package pl.radiodrive.app.ui.host

import androidx.compose.runtime.Composable
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import pl.radiodrive.app.model.Audiobook
import pl.radiodrive.app.model.OfflineGroup
import pl.radiodrive.app.ui.screens.SettingsSection

/** Which pages and windows are open over the tabs. */
@Stable
internal class OpenPages(saved: List<MutableState<Boolean>>, bookId: MutableState<String?>) {
    var player by saved[0]
    var settings by saved[1]
    var equalizer by saved[2]
    var fullLyrics by saved[3]
    var search by saved[4]
    var stats by saved[5]
    var yearSummary by saved[6]
    var alarm by saved[7]
    var recordings by saved[8]
    var youTubeImport by saved[9]
    var settingsSection by mutableStateOf<SettingsSection?>(null)
    var settingsTarget by mutableStateOf<String?>(null)
        private set
    /** Album or artist pages, the last one on top. */
    var albums by mutableStateOf<List<OfflineGroup>>(emptyList())
        private set
    var bookId by bookId

    /** [target]: the title of an option there to scroll to and mark. */
    fun openSettings(section: SettingsSection? = null, target: String? = null) {
        settingsSection = section
        settingsTarget = target
        settings = true
    }

    fun openAlbum(group: OfflineGroup) {
        bookId = null
        albums = listOf(group)
    }

    fun pushAlbum(group: OfflineGroup) {
        albums = albums + group
    }

    /** Closes the page on top; returns the one now visible. */
    fun closeAlbum(): OfflineGroup? {
        albums = albums.dropLast(1)
        return albums.lastOrNull()
    }

    fun openBook(book: Audiobook) {
        albums = emptyList()
        bookId = book.id
    }

    fun closeDetails() {
        albums = emptyList()
        bookId = null
    }

    /** All but the player and the pages of albums and books. */
    fun closeWindows() {
        settings = false
        equalizer = false
        fullLyrics = false
        search = false
        stats = false
        yearSummary = false
        alarm = false
        recordings = false
        youTubeImport = false
    }

    companion object {
        const val SAVED = 10
    }
}

@Composable
internal fun rememberOpenPages(): OpenPages {
    val saved = List(OpenPages.SAVED) { rememberSaveable { mutableStateOf(false) } }
    val bookId = rememberSaveable { mutableStateOf<String?>(null) }
    return remember { OpenPages(saved, bookId) }
}
