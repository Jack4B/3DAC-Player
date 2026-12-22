package pl.radiodrive.app.ui

import android.net.Uri
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import pl.radiodrive.app.RadioDriveApp
import pl.radiodrive.app.data.AppPreferencesRepository
import pl.radiodrive.app.data.OfflineLibraryOrganizer
import pl.radiodrive.app.data.PlaylistCodec
import pl.radiodrive.app.data.SmartPlaylists
import pl.radiodrive.app.data.UserPlaylist
import pl.radiodrive.app.model.OfflineFolder
import pl.radiodrive.app.model.OfflineTrack
import pl.radiodrive.app.util.plural

/** Playlists: made by hand, computed from the library, and M3U files. */
class PlaylistController(
    private val app: RadioDriveApp,
    private val prefs: AppPreferencesRepository,
    private val scope: CoroutineScope,
    private val feedback: MutableStateFlow<String?>,
    private val folders: StateFlow<List<OfflineFolder>>,
    /** Queue title, tracks, first track. */
    private val playQueue: (String, List<OfflineTrack>, Int) -> Unit
) {
    val playlists: StateFlow<List<UserPlaylist>> = prefs.playlistsFlow
        .stateIn(scope, SharingStarted.WhileSubscribed(5_000), emptyList())

    /** Read-only playlists computed from the library, play counts and favorites. */
    val smartPlaylists: StateFlow<List<UserPlaylist>> = combine(
        folders,
        prefs.listeningTopsFlow,
        prefs.settingsFlow.map { it.favoriteTrackUris }.distinctUntilChanged()
    ) { folders, tops, favs ->
        withContext(Dispatchers.Default) {
            SmartPlaylists.build(OfflineLibraryOrganizer.allTracks(folders), tops, favs.toSet())
        }
    }.stateIn(scope, SharingStarted.WhileSubscribed(5_000), emptyList())

    private fun findPlaylist(id: String) =
        playlists.value.firstOrNull { it.id == id } ?: smartPlaylists.value.firstOrNull { it.id == id }

    /** Playlist entries resolved to playable library tracks (missing files are skipped). */
    fun resolvePlaylist(playlist: UserPlaylist): List<OfflineTrack> =
        PlaylistCodec.resolve(playlist.entries, libraryTracks())

    fun createPlaylist(name: String, initialTracks: List<OfflineTrack> = emptyList()) {
        val clean = name.trim().ifBlank { "Nowa playlista" }.take(80)
        val now = System.currentTimeMillis()
        scope.launch {
            prefs.updatePlaylists { list ->
                list + UserPlaylist(
                    id = "pl_${now}_${(1000..9999).random()}",
                    name = clean,
                    entries = initialTracks.map { PlaylistCodec.entryOf(it) },
                    createdAtMs = now,
                    updatedAtMs = now
                )
            }
            feedback.value = if (initialTracks.isEmpty()) "Utworzono playlistę „$clean”."
            else "Utworzono „$clean” (${initialTracks.size} utw.)."
        }
    }

    fun addTracksToPlaylist(playlistId: String, tracks: List<OfflineTrack>) {
        if (tracks.isEmpty()) return
        scope.launch {
            var name = ""
            prefs.updatePlaylists { list ->
                list.map { p ->
                    if (p.id != playlistId) p else {
                        name = p.name
                        p.copy(
                            entries = (p.entries + tracks.map { PlaylistCodec.entryOf(it) })
                                .take(PlaylistCodec.MAX_ENTRIES),
                            updatedAtMs = System.currentTimeMillis()
                        )
                    }
                }
            }
            feedback.value = if (tracks.size == 1) "Dodano do „$name”: ${tracks.first().title}" else "Dodano ${tracks.size} utw. do „$name”."
        }
    }

    fun removePlaylistEntry(playlistId: String, index: Int) = editPlaylist(playlistId) { p ->
        p.copy(entries = p.entries.filterIndexed { i, _ -> i != index })
    }

    fun movePlaylistEntry(playlistId: String, from: Int, to: Int) = editPlaylist(playlistId) { p ->
        if (from !in p.entries.indices || to !in p.entries.indices) p
        else p.copy(entries = p.entries.toMutableList().apply { add(to, removeAt(from)) })
    }

    fun renamePlaylist(playlistId: String, name: String) = editPlaylist(playlistId) { p ->
        p.copy(name = name.trim().ifBlank { p.name }.take(80))
    }

    fun deletePlaylist(playlistId: String) {
        scope.launch {
            prefs.updatePlaylists { list -> list.filterNot { it.id == playlistId } }
            feedback.value = "Usunięto playlistę."
        }
    }

    private fun editPlaylist(playlistId: String, transform: (UserPlaylist) -> UserPlaylist) {
        scope.launch {
            prefs.updatePlaylists { list ->
                list.map { if (it.id == playlistId) transform(it).copy(updatedAtMs = System.currentTimeMillis()) else it }
            }
        }
    }

    fun playPlaylist(playlist: UserPlaylist, shuffle: Boolean = false, startIndex: Int = 0) {
        val tracks = resolvePlaylist(playlist)
        if (tracks.isEmpty()) {
            feedback.value = "Playlista „${playlist.name}” jest pusta lub jej pliki nie są w bibliotece."
            return
        }
        val queue = if (shuffle) tracks.shuffled() else tracks
        playQueue(playlist.name, queue, if (shuffle) 0 else startIndex.coerceIn(0, queue.lastIndex))
        val missing = playlist.entries.size - tracks.size
        if (missing > 0) feedback.value = "Pominięto ${plural(missing, "brakujący utwór", "brakujące utwory", "brakujących utworów")}."
    }

    fun exportPlaylistM3u(playlistId: String, uri: Uri) {
        val playlist = findPlaylist(playlistId) ?: return
        scope.launch {
            feedback.value = runCatching {
                val text = PlaylistCodec.toM3u(playlist.name, resolvePlaylist(playlist))
                withContext(Dispatchers.IO) {
                    app.contentResolver.openOutputStream(uri, "wt")?.use { it.write(text.toByteArray(Charsets.UTF_8)) }
                        ?: error("brak dostępu do pliku")
                }
                "Wyeksportowano „${playlist.name}” do M3U."
            }.getOrElse { "Nie udało się zapisać M3U: ${it.localizedMessage ?: "błąd"}" }
        }
    }

    fun importPlaylistM3u(uri: Uri, displayName: String) {
        scope.launch {
            feedback.value = runCatching {
                val text = withContext(Dispatchers.IO) {
                    app.contentResolver.openInputStream(uri)?.use { input ->
                        val bytes = input.readBytes()
                        require(bytes.size <= 4 * 1024 * 1024) { "plik jest za duży" }
                        String(bytes, Charsets.UTF_8)
                    } ?: error("brak dostępu do pliku")
                }
                val parsed = PlaylistCodec.parseM3u(text, displayName.substringBeforeLast('.').ifBlank { "Import" })
                val resolved = PlaylistCodec.resolve(parsed.entries, libraryTracks())
                require(resolved.isNotEmpty()) { "żaden utwór z listy nie pasuje do biblioteki" }
                val now = System.currentTimeMillis()
                prefs.updatePlaylists { list ->
                    list + UserPlaylist(
                        id = "pl_${now}_${(1000..9999).random()}",
                        name = parsed.name.take(80),
                        entries = resolved.map { PlaylistCodec.entryOf(it) },
                        createdAtMs = now,
                        updatedAtMs = now
                    )
                }
                "Zaimportowano „${parsed.name}”: ${resolved.size} z ${parsed.entries.size} utworów."
            }.getOrElse { "Import M3U nieudany: ${it.localizedMessage ?: "błąd"}" }
        }
    }

    private fun libraryTracks(): List<OfflineTrack> = OfflineLibraryOrganizer.allTracks(folders.value)
}
