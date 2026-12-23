package pl.radiodrive.app.audio

import android.content.Context
import androidx.annotation.OptIn
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.util.UnstableApi
import pl.radiodrive.app.data.AudiobookSeries
import pl.radiodrive.app.data.AutoLists
import pl.radiodrive.app.data.BookmarkExport
import pl.radiodrive.app.data.EpisodeBookmark
import pl.radiodrive.app.data.EpisodeList
import pl.radiodrive.app.data.EpisodeLists
import pl.radiodrive.app.data.ExtrasSettings
import pl.radiodrive.app.data.FeedEpisode
import pl.radiodrive.app.data.ListenNext
import pl.radiodrive.app.data.OfflineLibraryOrganizer
import pl.radiodrive.app.data.PlaylistCodec
import pl.radiodrive.app.data.PodcastFeed
import pl.radiodrive.app.data.PodcastGroups
import pl.radiodrive.app.data.PodcastInbox
import pl.radiodrive.app.data.PodcastQueue
import pl.radiodrive.app.data.PodcastStore
import pl.radiodrive.app.data.PodcastSubscription
import pl.radiodrive.app.data.QueuedEpisode
import pl.radiodrive.app.data.RecentKind
import pl.radiodrive.app.data.RecentPlay
import pl.radiodrive.app.data.UserPlaylist
import pl.radiodrive.app.data.coverFor
import pl.radiodrive.app.model.Audiobook
import pl.radiodrive.app.model.OfflineSortOrder
import pl.radiodrive.app.model.OfflineTrack
import pl.radiodrive.app.model.RadioStation
import pl.radiodrive.app.util.TimeFormatters

/** The browse tree and search of Android Auto: what is under each entry and what can be played from it. */
@OptIn(UnstableApi::class)
internal class LibraryBrowser(
    private val context: Context,
    private val mediaItems: LibraryMediaItems,
    private val host: Host
) {

    /** What it shows; read each time, because the service keeps these up to date. */
    interface Host {
        val stations: List<RadioStation>
        val station: RadioStation?
        val playlists: List<UserPlaylist>
        val podcasts: List<PodcastSubscription>
        val progress: Map<String, Long>
        val bookmarks: List<EpisodeBookmark>
        /** "Ostatnio odtwarzane". */
        val recent: List<RecentPlay>
        val extras: ExtrasSettings
    }

    fun root(): MediaItem = mediaItems.node(NODE_ROOT, "3DAC Player")

    /** "playlistplay:<id>:<index>" -> (playlist, resolved tracks, index). */
    fun resolvePlaylistMediaId(mediaId: String): Triple<UserPlaylist, List<OfflineTrack>, Int>? {
        val body = mediaId.removePrefix("playlistplay:")
        val id = body.substringBeforeLast(':')
        val idx = body.substringAfterLast(':').toIntOrNull() ?: 0
        val playlist = host.playlists.firstOrNull { it.id == id } ?: return null
        val tracks = PlaylistCodec.resolve(
            playlist.entries,
            OfflineLibraryOrganizer.allTracks(PlaybackEngineBridge.cachedFolders.value)
        )
        if (tracks.isEmpty()) return null
        return Triple(playlist, tracks, idx.coerceIn(0, tracks.lastIndex))
    }

    /** "Do posłuchania" without finished episodes (same list as in the app). */
    fun listenQueue(): List<QueuedEpisode> =
        PodcastQueue.playable(host.extras.podcastQueue, host.progress, System.currentTimeMillis())

    /** One of the user's own lists; a list that fills itself with what fits its rule now. */
    private fun episodeList(id: String): EpisodeList? {
        val list = host.extras.podcastLists.firstOrNull { it.id == id.toLongOrNull() } ?: return null
        val rule = list.rule ?: return list
        val feeds = AutoLists.sources(rule, host.podcasts, host.extras).mapNotNull { sub -> podcastFeedFor(sub.feedUrl)?.let { sub.feedUrl to it } }.toMap()
        return AutoLists.fill(listOf(list), host.podcasts, feeds, host.extras, host.progress, System.currentTimeMillis()).single()
    }

    /** "podlistplay:<id>:<episode>" -> (list, what plays, index); without an episode the whole list. */
    fun resolveEpisodeListMediaId(mediaId: String): Triple<EpisodeList, List<QueuedEpisode>, Int>? {
        val body = mediaId.removePrefix("podlistplay:")
        val list = episodeList(body.substringBefore(':')) ?: return null
        val (items, start) = EpisodeLists.toPlay(list, host.progress, body.substringAfter(':'), System.currentTimeMillis())
        return Triple(list, items, start)
    }

    fun podcastFeedFor(feedUrl: String): PodcastFeed? {
        val sub = host.podcasts.firstOrNull { it.feedUrl == feedUrl } ?: return null
        val cached = PodcastStore.loadFeed(context, feedUrl) ?: return null
        // The subscription keeps the directory artwork/title when the feed has none.
        return cached.copy(subscription = sub.copy(imageUrl = sub.imageUrl.ifBlank { cached.subscription.imageUrl }))
    }

    /** The "Nowe" inbox of these podcasts, newest first. */
    fun newEpisodesOf(subs: List<PodcastSubscription>): List<FeedEpisode> {
        val feeds = subs.mapNotNull { sub -> podcastFeedFor(sub.feedUrl)?.let { sub.feedUrl to it } }.toMap()
        return PodcastInbox.episodes(subs, feeds, host.extras, host.progress, System.currentTimeMillis()).take(50)
    }

    /** "Słuchaj dalej": the same list as on the Start tab. */
    fun listenNext(): List<QueuedEpisode> =
        ListenNext.build(host.extras, host.progress, host.recent, newEpisodesOf(host.podcasts), System.currentTimeMillis()) { feedUrl, audioUrl ->
            podcastFeedFor(feedUrl)?.let { feed -> feed.episodes.firstOrNull { it.audioUrl == audioUrl }?.let { QueuedEpisode(feed.subscription, it) } }
        }

    /** What Android Auto shows under [parentId]. */
    fun children(parentId: String): List<MediaItem> {
        val folders = PlaybackEngineBridge.cachedFolders.value
        val allTracks = OfflineLibraryOrganizer.allTracks(folders)
        val books = PlaybackEngineBridge.cachedAudiobooks.value

        return when {
            parentId == NODE_ROOT -> listOf(
                mediaItems.node(NODE_RESUME, "Wznów"),
                mediaItems.node(NODE_RADIO, "Polskie Radio (357)"),
                mediaItems.node(NODE_AUDIOBOOKS, "Audiobooki (${books.size})"),
                mediaItems.node(NODE_BOOKMARKS, "Zakładki"),
                mediaItems.node(NODE_ALBUMS, "Albumy", gridChildren = true),
                mediaItems.node(NODE_PLAYLISTS, "Playlisty (${host.playlists.size})"),
                mediaItems.node(NODE_PODCASTS, "Podcasty (${host.podcasts.size})", gridChildren = true),
                mediaItems.node(NODE_NEW_EPISODES, "Nowe odcinki"),
                mediaItems.node(NODE_LISTEN_QUEUE, "Do posłuchania (${listenQueue().size})"),
                mediaItems.node(NODE_ARTISTS, "Artyści"),
                mediaItems.node(NODE_FOLDERS, "Foldery"),
                mediaItems.node(NODE_SINGLES, "Single")
            )
            parentId == NODE_RESUME -> buildResumeItems(books)
            parentId == NODE_RADIO -> host.stations.map { station ->
                MediaItem.Builder()
                    .setMediaId("radio:${station.id}")
                    .setUri(station.streamUrl)
                    .setMediaMetadata(
                        MediaMetadata.Builder()
                            .setTitle(station.name)
                            .setSubtitle(station.subtitle)
                            .setIsBrowsable(false)
                            .setIsPlayable(true)
                            .build()
                    )
                    .build()
            }
            parentId == NODE_AUDIOBOOKS -> books.map { book ->
                MediaItem.Builder()
                    .setMediaId("audiobook:${book.id}")
                    .setMediaMetadata(
                        MediaMetadata.Builder()
                            .setTitle(book.title)
                            .setSubtitle("${book.author} · ${(book.progressFraction * 100).toInt()}%")
                            .setArtworkUri(mediaItems.artworkUri(book.artworkPath))
                            .setIsBrowsable(false)
                            .setIsPlayable(true)
                            .build()
                    )
                    .build()
            }
            parentId == NODE_FOLDERS -> folders.map { folder ->
                mediaItems.node("folder:${folder.uriString}", "${folder.displayName} (${folder.trackCount})")
            }
            parentId == NODE_ARTISTS -> OfflineLibraryOrganizer.groupByArtists(allTracks, OfflineSortOrder.NAME_ASC)
                .map { g -> mediaItems.node(g.id, "${g.title} (${g.trackCount})", artwork = g.artworkPath) }
            parentId == NODE_ALBUMS -> OfflineLibraryOrganizer.groupByAlbums(allTracks, OfflineSortOrder.NAME_ASC)
                .map { g -> mediaItems.node(g.id, "${g.title} (${g.trackCount})", artwork = g.artworkPath) }
            parentId == NODE_SINGLES -> OfflineLibraryOrganizer.extractSingles(allTracks, OfflineSortOrder.NAME_ASC)
                .map { mediaItems.track(it) }
            parentId == NODE_BOOKMARKS -> books
                .flatMap { book -> book.bookmarks.map { book to it } }
                .sortedByDescending { it.second.createdAtMs }
                .take(60)
                .let { fromBooks ->
                    // podcast moments first: they are the ones saved with one tap in the car
                    host.bookmarks.take(40).map { b ->
                        MediaItem.Builder()
                            .setMediaId("epbookmark:${b.createdAtMs}")
                            .setMediaMetadata(
                                MediaMetadata.Builder()
                                    .setTitle(b.note.ifBlank { b.title })
                                    .setSubtitle("${b.podcast} · ${TimeFormatters.formatTimestamp(b.positionMs)}")
                                    .setArtworkUri(mediaItems.artworkUri(b.image))
                                    .setIsBrowsable(false)
                                    .setIsPlayable(true)
                                    .build()
                            )
                            .build()
                    } + fromBooks.map { (book, bm) ->
                    MediaItem.Builder()
                        .setMediaId(BookmarkExport.mediaId(bm))
                        .setMediaMetadata(
                            MediaMetadata.Builder()
                                .setTitle(bm.note.ifBlank { bm.chapterTitle })
                                .setSubtitle("${book.title} · ${bm.chapterTitle} · ${TimeFormatters.formatTimestamp(bm.positionMs)}")
                                .setArtworkUri(mediaItems.artworkUri(book.artworkPath))
                                .setIsBrowsable(false)
                                .setIsPlayable(true)
                                .build()
                        )
                        .build()
                    }
                }
            parentId == NODE_LISTEN_QUEUE -> listenQueue().mapIndexed { idx, q ->
                mediaItems.podcastEpisode(PodcastFeed(q.subscription, listOf(q.episode)), 0, q.episode, host.progress[q.audioUrl])
                    .buildUpon().setMediaId("podqueue:$idx").build()
            }
            // The same "Nowe" inbox as in the app, newest first.
            parentId == NODE_NEW_EPISODES -> {
                newEpisodesOf(host.podcasts).map { fe -> mediaItems.podcastEpisode(fe.feed, fe.index, fe.episode, host.progress[fe.episode.audioUrl]) }
            }
            // The user's own lists of episodes first, then groups, each a folder with its new episodes and podcasts.
            parentId == NODE_PODCASTS -> host.extras.podcastLists.map { list ->
                val rule = list.rule
                // counting what fits a rule would read every feed; that is done when the list is opened
                if (rule != null) mediaItems.node("podlist:${list.id}", list.queueTitle, artwork = AutoLists.sources(rule, host.podcasts, host.extras).firstOrNull()?.imageUrl.orEmpty())
                else {
                    val cover = list.episodes.firstOrNull()?.let { it.episode.coverFor(it.subscription) }.orEmpty()
                    mediaItems.node("podlist:${list.id}", "${list.queueTitle} (${list.episodes.size})", artwork = cover)
                }
            } + PodcastGroups.names(host.podcasts, host.extras).map { g ->
                val inGroup = PodcastGroups.inGroup(host.podcasts, g, host.extras)
                mediaItems.node("podgroup:$g", "$g (${inGroup.size})", artwork = inGroup.firstOrNull()?.imageUrl.orEmpty())
            } + host.podcasts.map { sub ->
                mediaItems.node("podcast:${sub.feedUrl}", sub.title, artwork = sub.imageUrl)
            }
            parentId.startsWith("podlist:") -> {
                val list = episodeList(parentId.removePrefix("podlist:"))
                list?.episodes.orEmpty().filterNot { it.episode.isUpcoming(System.currentTimeMillis()) }.map { q ->
                    mediaItems.podcastEpisode(PodcastFeed(q.subscription, listOf(q.episode)), 0, q.episode, host.progress[q.audioUrl])
                        .buildUpon().setMediaId("podlistplay:${list?.id}:${q.audioUrl}").build()
                }
            }
            parentId.startsWith("podgroup:") -> {
                val group = parentId.removePrefix("podgroup:")
                val inGroup = PodcastGroups.inGroup(host.podcasts, group, host.extras)
                val new = newEpisodesOf(inGroup)
                val playAll = if (new.isEmpty()) emptyList() else listOf(
                    MediaItem.Builder()
                        .setMediaId("podgroupplay:$group")
                        .setMediaMetadata(
                            MediaMetadata.Builder().setTitle("Graj nowe (${new.size})").setSubtitle(group)
                                .setIsBrowsable(false).setIsPlayable(true).build()
                        )
                        .build()
                )
                playAll + new.map { fe -> mediaItems.podcastEpisode(fe.feed, fe.index, fe.episode, null) } +
                    inGroup.map { sub -> mediaItems.node("podcast:${sub.feedUrl}", sub.title, artwork = sub.imageUrl) }
            }
            parentId.startsWith("podcast:") -> {
                val feed = podcastFeedFor(parentId.removePrefix("podcast:"))
                feed?.episodes?.take(40)?.mapIndexed { idx, ep -> mediaItems.podcastEpisode(feed, idx, ep, host.progress[ep.audioUrl]) }.orEmpty()
            }
            parentId == NODE_PLAYLISTS -> host.playlists.map { p ->
                mediaItems.node("playlist:${p.id}", "${p.name} (${p.entries.size})")
            }
            parentId.startsWith("playlist:") -> {
                val playlist = host.playlists.firstOrNull { it.id == parentId.removePrefix("playlist:") }
                if (playlist == null) emptyList() else {
                    val tracks = PlaylistCodec.resolve(playlist.entries, allTracks)
                    tracks.mapIndexed { idx, t ->
                        mediaItems.track(t).buildUpon().setMediaId("playlistplay:${playlist.id}:$idx").build()
                    }
                }
            }
            parentId.startsWith("folder:") -> {
                val uri = parentId.removePrefix("folder:")
                folders.firstOrNull { it.uriString == uri }?.tracks?.map { mediaItems.track(it) } ?: emptyList()
            }
            parentId.startsWith("artist:") -> {
                OfflineLibraryOrganizer.groupByArtists(allTracks, OfflineSortOrder.NAME_ASC)
                    .firstOrNull { it.id == parentId }?.tracks?.map { mediaItems.track(it) } ?: emptyList()
            }
            parentId.startsWith("album:") -> {
                OfflineLibraryOrganizer.groupByAlbums(allTracks, OfflineSortOrder.NAME_ASC)
                    .firstOrNull { it.id == parentId }?.tracks?.map { mediaItems.track(it) } ?: emptyList()
            }
            else -> emptyList()
        }
    }

    /** "Wznów": podcasts and the most recent audiobooks, whichever was played last first, then the last radio station. */
    private fun buildResumeItems(books: List<Audiobook>): List<MediaItem> {
        // after the end of a book, the next volume of its series
        val nextVolume = books.maxByOrNull { it.lastPlayedAtMs }?.takeIf { it.isCompleted && it.lastPlayedAtMs > 0L }
            ?.let { AudiobookSeries.next(it.id, AudiobookSeries.all(books, host.extras.bookSeries))?.book }
        val recentBooks = (listOfNotNull(nextVolume) + books
            .filter { it.isStarted && !it.isCompleted }
            .sortedByDescending { it.lastPlayedAtMs })
            .distinctBy { it.id }
            .take(5)
            .map { mediaItems.audiobook(it) }
        val station = host.station?.let { listOf(mediaItems.station(it)) }.orEmpty()
        val podcasts = listenNext().let { next ->
            if (next.isEmpty()) return@let emptyList()
            listOf(
                MediaItem.Builder()
                    .setMediaId(LISTEN_NEXT_ID)
                    .setMediaMetadata(
                        MediaMetadata.Builder()
                            .setTitle("${ListenNext.TITLE} (${ListenNext.countLabel(next.size)})")
                            .setSubtitle(next.first().episode.title)
                            .setArtworkUri(mediaItems.artworkUri(next.first().episode.coverFor(next.first().subscription)))
                            .setIsBrowsable(false)
                            .setIsPlayable(true)
                            .build()
                    )
                    .build()
            )
        }
        val podcastAt = host.recent.firstOrNull { it.kind == RecentKind.PODCAST }?.playedAtMs ?: 0L
        val bookAt = books.maxOfOrNull { it.lastPlayedAtMs } ?: 0L
        return (if (podcastAt >= bookAt) podcasts + recentBooks else recentBooks + podcasts) + station
    }

    /** Simple case/diacritics-insensitive search across stations, audiobooks, albums and tracks. */
    fun searchLibraryItems(rawQuery: String): List<MediaItem> {
        val query = LibrarySearch.normalize(rawQuery)
        if (query.isBlank()) return emptyList()
        val folders = PlaybackEngineBridge.cachedFolders.value
        val allTracks = OfflineLibraryOrganizer.allTracks(folders)
        val books = PlaybackEngineBridge.cachedAudiobooks.value

        // Every result gets a relevance score; the kind only breaks ties (stations, books, albums, ...).
        val scored = mutableListOf<Triple<Int, Int, MediaItem>>()
        host.stations.forEach { st ->
            val sc = LibrarySearch.score(query, st.name, st.code)
            if (sc > 0) scored += Triple(sc, 6, mediaItems.station(st))
        }
        books.forEach { b ->
            val sc = LibrarySearch.score(query, b.title, b.author)
            if (sc > 0) scored += Triple(sc, 5, mediaItems.audiobook(b))
        }
        OfflineLibraryOrganizer.groupByAlbums(allTracks, OfflineSortOrder.NAME_ASC).forEach { g ->
            val sc = LibrarySearch.score(query, g.title, g.subtitle)
            if (sc > 0) scored += Triple(sc, 4, mediaItems.node(g.id, "${g.title} (${g.trackCount})", artwork = g.artworkPath))
        }
        host.playlists.forEach { p ->
            val sc = LibrarySearch.score(query, p.name)
            if (sc > 0) scored += Triple(sc, 3, mediaItems.node("playlist:${p.id}", "${p.name} (${p.entries.size})"))
        }
        host.podcasts.forEach { sub ->
            val sc = LibrarySearch.score(query, sub.title, sub.author)
            if (sc > 0) scored += Triple(sc, 3, mediaItems.node("podcast:${sub.feedUrl}", sub.title, artwork = sub.imageUrl))
            podcastFeedFor(sub.feedUrl)?.let { feed ->
                feed.episodes.take(60).forEachIndexed { idx, ep ->
                    val esc = LibrarySearch.score(query, ep.title, sub.title)
                    if (esc > 0) scored += Triple(esc - 5, 1, mediaItems.podcastEpisode(feed, idx, ep, host.progress[ep.audioUrl]))
                }
            }
        }
        allTracks.forEach { t ->
            val sc = LibrarySearch.score(query, t.title, t.artist, t.album)
            if (sc > 0) scored += Triple(sc, 2, mediaItems.track(t))
        }
        return scored
            .sortedWith(compareByDescending<Triple<Int, Int, MediaItem>> { it.first }.thenByDescending { it.second })
            .take(60)
            .map { it.third }
    }

    fun resolvePlayableMediaItem(item: MediaItem): MediaItem? {
        if (item.localConfiguration != null) return item
        val id = item.mediaId
        val uri: String? = when {
            id.startsWith("radio:") -> host.stations.firstOrNull { it.id == id.removePrefix("radio:") }?.streamUrl
            id.startsWith("offline:") -> id.removePrefix("offline:")
            id.startsWith("playlistplay:") -> resolvePlaylistMediaId(id)?.let { (_, tracks, idx) -> tracks.getOrNull(idx)?.uriString }
            id.startsWith("podgroupplay:") -> newEpisodesOf(
                PodcastGroups.inGroup(host.podcasts, id.removePrefix("podgroupplay:"), host.extras)
            ).firstOrNull()?.episode?.audioUrl
            id.startsWith("epbookmark:") -> host.bookmarks
                .firstOrNull { it.createdAtMs == id.removePrefix("epbookmark:").toLongOrNull() }?.audioUrl
            id == LISTEN_NEXT_ID -> listenNext().firstOrNull()?.audioUrl
            id.startsWith("podlistplay:") -> resolveEpisodeListMediaId(id)?.let { (_, items, idx) -> items.getOrNull(idx)?.audioUrl }
            id.startsWith("podqueue:") -> listenQueue().getOrNull(id.removePrefix("podqueue:").toIntOrNull() ?: -1)?.audioUrl
            id.startsWith("podcastplay:") -> id.removePrefix("podcastplay:").let { body ->
                podcastFeedFor(body.substringAfter(':'))?.episodes?.getOrNull(body.substringBefore(':').toIntOrNull() ?: -1)?.audioUrl
            }
            id.startsWith("bookmark:") -> BookmarkExport.parseMediaId(id)?.let { (bookId, ch, _) ->
                val book = PlaybackEngineBridge.cachedAudiobooks.value.firstOrNull { it.id == bookId } ?: return null
                return book.chapters.getOrNull(ch)?.let { mediaItems.chapter(book, it).buildUpon().setMediaId(id).build() }
            }
            id.startsWith("audiobook:") -> PlaybackEngineBridge.cachedAudiobooks.value
                .firstOrNull { it.id == id.removePrefix("audiobook:") }
                ?.let { book ->
                    val ch = book.chapters.getOrNull(book.currentChapterIndex) ?: book.chapters.firstOrNull()
                    return ch?.let { mediaItems.chapter(book, it).buildUpon().setMediaId(id).build() }
                }
            else -> null
        }
        return uri?.takeIf { it.isNotBlank() }?.let { item.buildUpon().setUri(it).build() }
    }

    companion object {
        /** Plays "Słuchaj dalej". */
        const val LISTEN_NEXT_ID = "podnext:"
        private const val NODE_ROOT = "radiodrive_root"
        private const val NODE_RESUME = "radiodrive_resume"
        private const val NODE_RADIO = "radiodrive_radio"
        private const val NODE_AUDIOBOOKS = "radiodrive_audiobooks"
        private const val NODE_FOLDERS = "radiodrive_folders"
        private const val NODE_ARTISTS = "radiodrive_artists"
        private const val NODE_ALBUMS = "radiodrive_albums"
        private const val NODE_SINGLES = "radiodrive_singles"
        private const val NODE_PLAYLISTS = "radiodrive_playlists"
        private const val NODE_PODCASTS = "radiodrive_podcasts"
        private const val NODE_LISTEN_QUEUE = "radiodrive_listen_queue"
        private const val NODE_NEW_EPISODES = "radiodrive_new_episodes"
        private const val NODE_BOOKMARKS = "radiodrive_bookmarks"
    }
}
