package pl.radiodrive.app.data

import pl.radiodrive.app.audio.LibrarySearch
import pl.radiodrive.app.model.Audiobook
import pl.radiodrive.app.model.AudiobookBookmark
import pl.radiodrive.app.model.OfflineGroup
import pl.radiodrive.app.model.OfflineSortOrder
import pl.radiodrive.app.model.OfflineTrack
import pl.radiodrive.app.model.RadioStation

data class GlobalSearchInput(
    val stations: List<RadioStation> = emptyList(),
    val tracks: List<OfflineTrack> = emptyList(),
    val audiobooks: List<Audiobook> = emptyList(),
    val playlists: List<UserPlaylist> = emptyList(),
    val podcasts: List<PodcastFeed> = emptyList()
)

data class EpisodeHit(val feed: PodcastFeed, val index: Int) {
    val episode: PodcastEpisode get() = feed.episodes[index]
}

data class GlobalSearchResults(
    val stations: List<RadioStation> = emptyList(),
    val artists: List<OfflineGroup> = emptyList(),
    val albums: List<OfflineGroup> = emptyList(),
    val tracks: List<OfflineTrack> = emptyList(),
    val audiobooks: List<Audiobook> = emptyList(),
    val bookmarks: List<Pair<Audiobook, AudiobookBookmark>> = emptyList(),
    val playlists: List<UserPlaylist> = emptyList(),
    val podcasts: List<PodcastSubscription> = emptyList(),
    val episodes: List<EpisodeHit> = emptyList()
) {
    val total: Int
        get() = stations.size + artists.size + albums.size + tracks.size + audiobooks.size +
            bookmarks.size + playlists.size + podcasts.size + episodes.size
    val isEmpty: Boolean get() = total == 0
}

/** One query over everything the app knows: radio, music, audiobooks, bookmarks, playlists, podcasts. */
object GlobalSearch {
    const val MIN_QUERY = 2

    fun search(rawQuery: String, input: GlobalSearchInput, limitPerSection: Int = 8): GlobalSearchResults {
        val q = LibrarySearch.normalize(rawQuery)
        if (q.length < MIN_QUERY) return GlobalSearchResults()

        fun <T> List<T>.ranked(title: (T) -> String, vararg extra: (T) -> String): List<T> =
            filter { item -> LibrarySearch.matches(q, title(item), *extra.map { it(item) }.toTypedArray()) }
                .sortedWith(compareBy<T> { rank(q, title(it)) }.thenBy { LibrarySearch.normalize(title(it)) })
                .take(limitPerSection)

        val stations = input.stations.ranked({ it.name }, { it.code }, { it.subtitle })
        val artists = OfflineLibraryOrganizer.groupByArtists(input.tracks, OfflineSortOrder.NAME_ASC).ranked({ it.title })
        val albums = OfflineLibraryOrganizer.groupByAlbums(input.tracks, OfflineSortOrder.NAME_ASC).ranked({ it.title }, { it.subtitle })
        val tracks = input.tracks.ranked({ it.title }, { it.artist }, { it.album })
        val books = input.audiobooks.ranked({ it.title }, { it.author })
        val bookmarks = input.audiobooks
            .flatMap { b -> b.bookmarks.map { b to it } }
            .ranked({ it.second.note }, { it.second.chapterTitle }, { it.first.title })
        val playlists = input.playlists.ranked({ it.name })
        val podcasts = input.podcasts.map { it.subscription }.ranked({ it.title }, { it.author })
        val episodes = input.podcasts
            .flatMap { feed -> feed.episodes.indices.map { EpisodeHit(feed, it) } }
            .ranked({ it.episode.title }, { it.feed.subscription.title })
        return GlobalSearchResults(stations, artists, albums, tracks, books, bookmarks, playlists, podcasts, episodes)
    }

    /** 0 = title starts with the query, 1 = a word of the title starts with it, 2 = anywhere. */
    internal fun rank(normalizedQuery: String, title: String): Int {
        val t = LibrarySearch.normalize(title)
        return when {
            t.startsWith(normalizedQuery) -> 0
            t.split(' ').any { it.startsWith(normalizedQuery.substringBefore(' ')) } -> 1
            else -> 2
        }
    }
}
