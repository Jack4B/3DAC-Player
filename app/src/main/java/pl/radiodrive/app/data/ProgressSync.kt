package pl.radiodrive.app.data

import android.content.Context
import android.net.Uri
import android.os.Build
import java.text.Normalizer
import java.util.Locale
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject

/** Where an audiobook stopped, as one device saw it. */
data class SyncBook(
    val id: String,
    val title: String,
    val author: String,
    val chapterIndex: Int,
    val positionMs: Long,
    val speed: Float,
    val completed: Boolean,
    val lastPlayedAtMs: Long,
    /** How many chapters the book has there (0 = not known) and the position counted from its start. */
    val chapterCount: Int = 0,
    val wholeMs: Long = 0L
)

/** The shared sync file's content, and the same view of this device. */
data class SyncSnapshot(
    val updatedAtMs: Long = 0L,
    val device: String = "",
    val podcastProgress: Map<String, Long> = emptyMap(),
    val books: List<SyncBook> = emptyList(),
    val favoriteStations: Set<String> = emptySet(),
    val podcasts: List<PodcastSubscription> = emptyList(),
    /** Episodes skipped in the "Nowe" inbox ("Pomiń"), so they stay skipped on every phone. */
    val dismissed: Set<String> = emptySet(),
    /** Podcast settings (groups, favourites…), "Do posłuchania" and episode bookmarks. */
    val podcastState: PodcastSyncState = PodcastSyncState()
)

/** What this device has to take over from the other ones. */
data class SyncChanges(
    val podcastProgress: Map<String, Long> = emptyMap(),
    /** Remote state for local books, keyed by the local book id. */
    val books: Map<String, SyncBook> = emptyMap(),
    val newFavoriteStations: Set<String> = emptySet(),
    val newPodcasts: List<PodcastSubscription> = emptyList(),
    val newDismissed: Set<String> = emptySet(),
    /** Set when anything in the podcast state came from another phone, with its summary. */
    val podcastState: PodcastSyncState? = null,
    val podcastSummary: List<String> = emptyList()
) {
    val isEmpty: Boolean get() = podcastSummary.isEmpty() && podcastProgress.isEmpty() && books.isEmpty() && newFavoriteStations.isEmpty() && newPodcasts.isEmpty() && newDismissed.isEmpty()
}

data class SyncMerge(val merged: SyncSnapshot, val changes: SyncChanges)

/**
 * Progress sync through one JSON file that every device reads and writes (a file in Google Drive,
 * a synced folder, a memory card). No server and no account: the file is the meeting point.
 *
 * Rules: an audiobook follows whichever device played it last; a podcast episode keeps the furthest
 * position and "wysłuchany" wins; favourite stations and podcast subscriptions are added, never removed;
 * podcast settings, "Do posłuchania" and bookmarks follow the latest change ([PodcastSync]).
 */
object ProgressSync {
    const val VERSION = 1
    const val FILE_NAME = "3dac-player-sync.json"
    private const val MAX_BYTES = 4 * 1024 * 1024

    fun mergePodcastPosition(a: Long?, b: Long?): Long? = when {
        a == null -> b
        b == null -> a
        a == PodcastCodec.FINISHED || b == PodcastCodec.FINISHED -> PodcastCodec.FINISHED
        else -> maxOf(a, b)
    }

    fun bookKey(title: String, author: String): String {
        val raw = "$title|$author".lowercase(Locale.ROOT)
        return Normalizer.normalize(raw, Normalizer.Form.NFD).replace(Regex("\\p{Mn}+"), "").replace(Regex("[^a-z0-9|]+"), "")
    }

    fun merge(local: SyncSnapshot, remote: SyncSnapshot, nowMs: Long, device: String): SyncMerge {
        // Podcasts
        val urls = local.podcastProgress.keys + remote.podcastProgress.keys
        val progress = urls.associateWith { mergePodcastPosition(local.podcastProgress[it], remote.podcastProgress[it])!! }
        val progressChanges = progress.filter { (url, v) -> local.podcastProgress[url] != v }

        // Audiobooks: matched by id, then by title + author.
        val bookChanges = mutableMapOf<String, SyncBook>()
        val mergedBooks = local.books.associateBy { bookKey(it.title, it.author) }.toMutableMap()
        for (r in remote.books) {
            val l = local.books.firstOrNull { it.id == r.id } ?: local.books.firstOrNull { bookKey(it.title, it.author) == bookKey(r.title, r.author) }
            if (l == null) {
                mergedBooks.putIfAbsent(bookKey(r.title, r.author), r)
                continue
            }
            if (r.lastPlayedAtMs > l.lastPlayedAtMs + 1_000L &&
                (r.chapterIndex != l.chapterIndex || r.positionMs != l.positionMs || r.completed != l.completed)
            ) {
                bookChanges[l.id] = r
                mergedBooks[bookKey(l.title, l.author)] = r.copy(id = l.id, title = l.title, author = l.author)
            }
        }

        val stations = local.favoriteStations + remote.favoriteStations
        val podcasts = (local.podcasts + remote.podcasts).distinctBy { it.feedUrl }
        val newPodcasts = remote.podcasts.filter { r -> local.podcasts.none { it.feedUrl == r.feedUrl } }.distinctBy { it.feedUrl }
        // skipped episodes: the newest ones from both, capped like on the phone
        val dismissed = (local.dismissed + remote.dismissed).toList().takeLast(PodcastInbox.MAX_DISMISSED).toSet()

        val state = PodcastSync.merge(
            local.podcastState, remote.podcastState,
            finished = progress.filterValues { it == PodcastCodec.FINISHED }.keys
        )

        return SyncMerge(
            merged = SyncSnapshot(
                updatedAtMs = nowMs,
                device = device,
                podcastProgress = progress,
                books = mergedBooks.values.sortedByDescending { it.lastPlayedAtMs },
                favoriteStations = stations,
                podcasts = podcasts,
                dismissed = dismissed,
                podcastState = state
            ),
            changes = SyncChanges(
                podcastProgress = progressChanges,
                books = bookChanges,
                newFavoriteStations = remote.favoriteStations - local.favoriteStations,
                newPodcasts = newPodcasts,
                newDismissed = remote.dismissed - local.dismissed,
                podcastState = state.takeIf { it != local.podcastState },
                podcastSummary = PodcastSync.summaryParts(local.podcastState, state)
            )
        )
    }

    fun encode(s: SyncSnapshot): String = JSONObject()
        .put("app", "3DAC Player")
        .put("v", VERSION)
        .put("updated", s.updatedAtMs)
        .put("device", s.device)
        .put("podcastProgress", JSONObject().apply { s.podcastProgress.forEach { (k, v) -> put(k, v) } })
        .put("audiobooks", JSONArray().apply {
            s.books.forEach { b ->
                put(
                    JSONObject().put("id", b.id).put("title", b.title).put("author", b.author)
                        .put("chapter", b.chapterIndex).put("position", b.positionMs).put("speed", b.speed.toDouble())
                        .put("completed", b.completed).put("lastPlayed", b.lastPlayedAtMs)
                        .put("chapters", b.chapterCount).put("whole", b.wholeMs)
                )
            }
        })
        .put("favoriteStations", JSONArray(s.favoriteStations.sorted()))
        .put("podcasts", JSONArray(PodcastCodec.encodeSubs(s.podcasts)))
        .put("dismissed", JSONArray(s.dismissed.toList()))
        .put("podcastState", PodcastSync.encode(s.podcastState))
        .toString(1)

    /** An empty file (just created) decodes to an empty snapshot; anything else must be ours. */
    fun decode(raw: String): SyncSnapshot {
        if (raw.isBlank()) return SyncSnapshot()
        val o = JSONObject(raw)
        require(o.optString("app") == "3DAC Player") { "To nie jest plik synchronizacji 3DAC Player." }
        require(o.optInt("v", 0) <= VERSION) { "Plik zapisała nowsza wersja aplikacji — zaktualizuj ją." }
        val pp = o.optJSONObject("podcastProgress")
        val books = o.optJSONArray("audiobooks") ?: JSONArray()
        val stations = o.optJSONArray("favoriteStations") ?: JSONArray()
        return SyncSnapshot(
            updatedAtMs = o.optLong("updated"),
            device = o.optString("device"),
            podcastProgress = pp?.keys()?.asSequence()?.associateWith { pp.optLong(it) }.orEmpty(),
            books = (0 until books.length()).mapNotNull { i ->
                val b = books.optJSONObject(i) ?: return@mapNotNull null
                val title = b.optString("title")
                if (title.isBlank()) return@mapNotNull null
                SyncBook(
                    id = b.optString("id"),
                    title = title,
                    author = b.optString("author"),
                    chapterIndex = b.optInt("chapter").coerceAtLeast(0),
                    positionMs = b.optLong("position").coerceAtLeast(0L),
                    speed = b.optDouble("speed", 1.0).toFloat().coerceIn(0.5f, 3.0f),
                    completed = b.optBoolean("completed"),
                    lastPlayedAtMs = b.optLong("lastPlayed"),
                    chapterCount = b.optInt("chapters"),
                    wholeMs = b.optLong("whole")
                )
            },
            favoriteStations = (0 until stations.length()).mapNotNull { stations.optString(it).takeIf { s -> s.isNotBlank() } }.toSet(),
            podcasts = PodcastCodec.decodeSubs(o.optJSONArray("podcasts")?.toString() ?: "[]"),
            dismissed = o.optJSONArray("dismissed")?.let { a -> (0 until a.length()).mapNotNull { a.optString(it).takeIf { u -> u.isNotBlank() } } }.orEmpty().toSet(),
            podcastState = PodcastSync.decode(o.optJSONObject("podcastState"))
        )
    }

    fun summary(changes: SyncChanges): String {
        if (changes.isEmpty) return "Wszystko było aktualne."
        val parts = buildList {
            if (changes.books.isNotEmpty()) add("książki: ${changes.books.size}")
            if (changes.podcastProgress.isNotEmpty()) add("odcinki: ${changes.podcastProgress.size}")
            if (changes.newFavoriteStations.isNotEmpty()) add("ulubione stacje: ${changes.newFavoriteStations.size}")
            if (changes.newPodcasts.isNotEmpty()) add("podcasty: ${changes.newPodcasts.size}")
            if (changes.newDismissed.isNotEmpty()) add("pominięte odcinki: ${changes.newDismissed.size}")
            addAll(changes.podcastSummary)
        }
        return "Pobrano z innych urządzeń — " + parts.joinToString(", ") + "."
    }

    /**
     * Reads the shared file, takes over what the other devices did, then writes the merged state back.
     * Returns the summary shown to the user.
     */
    suspend fun run(context: Context, prefs: AppPreferencesRepository, db: LibraryDatabase, uri: Uri): Pair<String, SyncChanges> =
        withContext(Dispatchers.IO) {
            val resolver = context.contentResolver
            val raw = resolver.openInputStream(uri)?.use { input ->
                val bytes = input.readBytes()
                require(bytes.size <= MAX_BYTES) { "Plik synchronizacji jest za duży." }
                String(bytes, Charsets.UTF_8)
            } ?: throw IllegalStateException("Nie można odczytać pliku synchronizacji.")
            val remote = decode(raw)

            val settings = prefs.settingsFlow.first()
            val roots = prefs.audiobookFolderUrisFlow.first()
            val library = db.loadAudiobooks(roots)
            val extras = prefs.extrasFlow.first()
            val bookmarks = prefs.episodeBookmarksFlow.first()
            val local = SyncSnapshot(
                podcastProgress = prefs.podcastProgressFlow.first(),
                books = library.filter { it.isStarted || it.isCompleted }.map {
                    SyncBook(it.id, it.title, it.author, it.currentChapterIndex, it.currentPositionMs, it.playbackSpeed, it.isCompleted, it.lastPlayedAtMs,
                        it.chapters.size, BookPosition.whole(it.chapters, it.currentChapterIndex, it.currentPositionMs))
                },
                favoriteStations = settings.favoriteStationIds,
                podcasts = prefs.podcastsFlow.first(),
                dismissed = extras.podcastDismissed.toSet(),
                podcastState = PodcastSync.stateOf(extras, bookmarks)
            )
            val device = (Build.MANUFACTURER + " " + Build.MODEL).trim()
            val result = merge(local, remote, System.currentTimeMillis(), device)
            val c = result.changes

            if (c.podcastProgress.isNotEmpty()) prefs.setPodcastProgressAll(c.podcastProgress)
            c.books.forEach { (localId, r) ->
                val book = library.firstOrNull { it.id == localId } ?: return@forEach
                val (chapter, position) = BookPosition.fromElsewhere(book.chapters, r.chapterIndex, r.positionMs, r.chapterCount, r.wholeMs)
                db.updateAudiobookProgress(localId, chapter, position, r.speed, r.lastPlayedAtMs)
                if (r.completed != book.isCompleted) {
                    if (r.completed) db.setAudiobookCompleted(localId, true)
                    else db.updateAudiobookCompletedFlag(localId, false)
                }
            }
            if (c.newFavoriteStations.isNotEmpty()) prefs.addFavoriteStations(c.newFavoriteStations)
            if (c.newPodcasts.isNotEmpty()) prefs.updatePodcasts { list -> (list + c.newPodcasts).distinctBy { it.feedUrl } }
            if (c.newDismissed.isNotEmpty()) prefs.updateExtras { it.copy(podcastDismissed = PodcastInbox.dismiss(it.podcastDismissed, c.newDismissed)) }

            if (c.podcastState != null) {
                val finished = result.merged.podcastProgress.filterValues { it == PodcastCodec.FINISHED }.keys
                // merged with what is stored at that moment, in case something changed while the file was read
                prefs.updateExtras { PodcastSync.applyTo(it, PodcastSync.merge(PodcastSync.stateOf(it, emptyList()), remote.podcastState, finished)) }
                prefs.updateEpisodeBookmarks { now ->
                    PodcastSync.merge(PodcastSyncState(bookmarks = now, bookmarksDeleted = extras.podcastBookmarksDeleted), remote.podcastState, finished).bookmarks
                }
            }

            val out = resolver.openOutputStream(uri, "wt") ?: throw IllegalStateException("Nie można zapisać pliku synchronizacji.")
            out.use { it.write(encode(result.merged).toByteArray(Charsets.UTF_8)) }
            summary(c) to c
        }
}
