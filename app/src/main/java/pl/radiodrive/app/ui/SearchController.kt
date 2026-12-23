package pl.radiodrive.app.ui

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import pl.radiodrive.app.RadioDriveApp
import pl.radiodrive.app.data.AppPreferencesRepository
import pl.radiodrive.app.data.GlobalSearch
import pl.radiodrive.app.data.GlobalSearchInput
import pl.radiodrive.app.data.GlobalSearchResults
import pl.radiodrive.app.data.OfflineLibraryOrganizer
import pl.radiodrive.app.data.PodcastFeed
import pl.radiodrive.app.data.PodcastStore
import pl.radiodrive.app.data.PodcastSubscription
import pl.radiodrive.app.data.UserPlaylist
import pl.radiodrive.app.model.Audiobook
import pl.radiodrive.app.model.OfflineFolder
import pl.radiodrive.app.model.RadioStation

/** "Szukaj wszędzie": stations, music, books, playlists and episodes at once. */
class SearchController(
    private val app: RadioDriveApp,
    private val prefs: AppPreferencesRepository,
    private val scope: CoroutineScope,
    library: Flow<Triple<List<RadioStation>, List<Audiobook>, List<OfflineFolder>>>,
    allPlaylists: Flow<List<UserPlaylist>>,
    private val podcasts: () -> List<PodcastSubscription>
) {
    private val _query = MutableStateFlow("")
    val query: StateFlow<String> = _query.asStateFlow()
    private val feedsOnPhone = MutableStateFlow<List<PodcastFeed>>(emptyList())

    fun search(query: String) {
        _query.value = query.take(120)
    }

    /** Loads cached podcast episodes from disk, so the search can match episode titles. */
    fun prepare() {
        scope.launch {
            val subs = podcasts().ifEmpty { prefs.podcastsFlow.first() }
            feedsOnPhone.value = withContext(Dispatchers.IO) {
                subs.map { sub ->
                    PodcastStore.loadFeed(app, sub.feedUrl)
                        ?.let { it.copy(subscription = sub) }
                        ?: PodcastFeed(sub, emptyList())
                }
            }
        }
    }

    @OptIn(kotlinx.coroutines.FlowPreview::class)
    val results: StateFlow<GlobalSearchResults> = combine(
        _query.debounce(180),
        library,
        allPlaylists,
        feedsOnPhone
    ) { query, (stations, books, folders), playlists, feeds ->
        withContext(Dispatchers.Default) {
            GlobalSearch.search(
                query,
                GlobalSearchInput(
                    stations = stations,
                    tracks = OfflineLibraryOrganizer.allTracks(folders),
                    audiobooks = books,
                    playlists = playlists,
                    podcasts = feeds
                )
            )
        }
    }.stateIn(scope, SharingStarted.WhileSubscribed(5_000), GlobalSearchResults())
}
