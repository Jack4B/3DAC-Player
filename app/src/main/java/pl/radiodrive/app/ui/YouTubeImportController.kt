package pl.radiodrive.app.ui

import android.net.Uri
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicInteger
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.withContext
import pl.radiodrive.app.RadioDriveApp
import pl.radiodrive.app.data.AppPreferencesRepository
import pl.radiodrive.app.data.ParsedTrackList
import pl.radiodrive.app.data.PlaylistCodec
import pl.radiodrive.app.data.UserPlaylist
import pl.radiodrive.app.data.WantedTrack
import pl.radiodrive.app.data.YouTubeImportState
import pl.radiodrive.app.data.YouTubeTrackImport
import pl.radiodrive.app.model.OfflineTrack

/** Playlists from YouTube matched to the songs on the phone. Only titles are read (Takeout CSV, pasted list,
 * oEmbed, public playlist feed); nothing is downloaded from YouTube. */
class YouTubeImportController(
    private val app: RadioDriveApp,
    private val prefs: AppPreferencesRepository,
    private val scope: CoroutineScope,
    private val feedback: MutableStateFlow<String?>,
    private val libraryTracks: () -> List<OfflineTrack>
) {
    private val _youTubeImport = MutableStateFlow(YouTubeImportState())
    val youTubeImport: StateFlow<YouTubeImportState> = _youTubeImport.asStateFlow()
    private var youTubeImportJob: Job? = null

    fun importYouTubeText(text: String) {
        val parsed = YouTubeTrackImport.parseText(text)
        if (parsed.tracks.isEmpty() && parsed.playlistIds.isEmpty()) {
            _youTubeImport.value = YouTubeImportState(
                error = "Nie znalazłem utworów. Wklej link do playlisty, linki do filmów albo listę „Wykonawca – Tytuł”, po jednej w wierszu."
            )
            return
        }
        runYouTubeImport { parsed }
    }

    fun importYouTubeCsv(uri: Uri, displayName: String) {
        runYouTubeImport {
            val text = withContext(Dispatchers.IO) {
                app.contentResolver.openInputStream(uri)?.use { input ->
                    val bytes = input.readBytes()
                    require(bytes.size <= 8 * 1024 * 1024) { "plik jest za duży" }
                    String(bytes, Charsets.UTF_8)
                } ?: error("brak dostępu do pliku")
            }
            val name = displayName.substringBeforeLast('.').removeSuffix("-videos").ifBlank { "YouTube" }
            YouTubeTrackImport.parseCsv(text, name).also {
                require(it.tracks.isNotEmpty()) { "w pliku nie ma kolumny Video ID ani tytułów utworów" }
            }
        }
    }

    private fun runYouTubeImport(source: suspend () -> ParsedTrackList) {
        val yt = YouTubeTrackImport
        youTubeImportJob?.cancel()
        _youTubeImport.value = YouTubeImportState(working = true, stage = "Czytam listę…")
        youTubeImportJob = scope.launch {
            val result = runCatching {
                val parsed = source()
                var name = parsed.name
                val wanted = parsed.tracks.toMutableList()
                val notes = ArrayList<String>()
                for (id in parsed.playlistIds) {
                    _youTubeImport.update { it.copy(stage = "Pobieram playlistę z YouTube…") }
                    val list = withContext(Dispatchers.IO) { yt.fetchPlaylist(id) }
                    if (list == null) {
                        notes += "Nie udało się odczytać playlisty – musi być publiczna lub niepubliczna (z linkiem), nie prywatna."
                        continue
                    }
                    if (name.isBlank()) name = list.name
                    wanted += list.tracks
                    if (list.tracks.size >= 15) {
                        notes += "YouTube udostępnia z linku tylko pierwsze ${list.tracks.size} pozycji. Całą playlistę zaimportujesz z pliku CSV z Google Takeout."
                    }
                }
                // Video ids without a title: ask oEmbed, 4 at a time.
                val ids = wanted.filter { it.title.isBlank() && it.videoId.isNotBlank() }.map { it.videoId }.distinct()
                val toLookup = ids.take(yt.MAX_LOOKUPS)
                val named = ConcurrentHashMap<String, WantedTrack>()
                if (toLookup.isNotEmpty()) {
                    val done = AtomicInteger()
                    _youTubeImport.update { it.copy(stage = "Sprawdzam tytuły w YouTube…", progress = 0, total = toLookup.size) }
                    val gate = Semaphore(4)
                    withContext(Dispatchers.IO) {
                        toLookup.map { id ->
                            async {
                                gate.acquire()
                                try {
                                    runCatching { yt.lookupVideo(id) }.getOrNull()?.let { named[id] = it }
                                } finally {
                                    gate.release()
                                }
                                val n = done.incrementAndGet()
                                _youTubeImport.update { it.copy(progress = n) }
                            }
                        }.awaitAll()
                    }
                    if (ids.size > toLookup.size) notes += "Sprawdzono pierwsze ${toLookup.size} z ${ids.size} filmów."
                }
                val resolved = wanted.mapNotNull { w ->
                    if (w.title.isNotBlank()) w else named[w.videoId]
                }
                val unnamed = wanted.size - resolved.size
                require(resolved.isNotEmpty()) {
                    if (wanted.isEmpty()) "lista jest pusta" else "YouTube nie podał tytułów tych filmów (prywatne, usunięte albo brak internetu)"
                }
                _youTubeImport.update { it.copy(stage = "Dopasowuję do biblioteki…", progress = 0, total = 0) }
                val library = libraryTracks()
                val matches = withContext(Dispatchers.Default) { yt.match(resolved, library) }
                YouTubeImportState(
                    name = name.ifBlank { "Z YouTube" }.take(80),
                    matches = matches,
                    unnamed = unnamed,
                    note = buildList {
                        addAll(notes)
                        if (library.isEmpty()) add("Biblioteka muzyki jest pusta – dodaj folder z muzyką, aby dopasować utwory.")
                    }.joinToString("\n")
                )
            }
            _youTubeImport.value = result.getOrElse { e ->
                if (e is CancellationException) throw e
                YouTubeImportState(error = "Import nieudany: ${e.localizedMessage ?: "błąd"}")
            }
        }
    }

    /** Saves the found songs (minus [skipped] positions in the match list) as a new playlist. */
    fun saveYouTubeImport(name: String, skipped: Set<Int>) {
        val state = _youTubeImport.value
        val tracks = state.matches.mapIndexedNotNull { i, m -> m.track?.takeIf { i !in skipped } }.distinctBy { it.uriString }
        if (tracks.isEmpty()) {
            feedback.value = "Brak dopasowanych utworów do zapisania."
            return
        }
        val title = name.trim().ifBlank { state.name }.take(80)
        scope.launch {
            val now = System.currentTimeMillis()
            prefs.updatePlaylists { list ->
                list + UserPlaylist(
                    id = "pl_${now}_${(1000..9999).random()}",
                    name = title,
                    entries = tracks.map { PlaylistCodec.entryOf(it) },
                    createdAtMs = now,
                    updatedAtMs = now
                )
            }
            val missing = state.matches.size - state.foundCount
            feedback.value = "Utworzono playlistę „$title”: ${tracks.size} utw." + if (missing > 0) " Brakuje $missing." else ""
            _youTubeImport.value = YouTubeImportState()
        }
    }

    fun clearYouTubeImport() {
        youTubeImportJob?.cancel()
        _youTubeImport.value = YouTubeImportState()
    }
}
