package pl.radiodrive.app.data

import org.json.JSONArray
import org.json.JSONObject

/**
 * The podcast side of the progress sync: settings of each podcast (group, favourite, speed…),
 * "Do posłuchania", own lists and episode bookmarks. Every change carries its time, so the later one wins and
 * something removed on one phone does not come back from another.
 */
data class PodcastSyncState(
    val prefs: Map<String, PodcastPrefs> = emptyMap(),
    val queue: List<QueuedEpisode> = emptyList(),
    /** When the list last changed: its order wins over an older one's. */
    val queueAtMs: Long = 0L,
    /** Episodes taken off the list, and when. */
    val queueRemoved: Map<String, Long> = emptyMap(),
    /** Favourites' episodes already queued once. */
    val autoQueued: List<String> = emptyList(),
    val lists: List<EpisodeList> = emptyList(),
    val listsRemoved: Map<Long, Long> = emptyMap(),
    val bookmarks: List<EpisodeBookmark> = emptyList(),
    val bookmarksDeleted: Set<Long> = emptySet()
)

object PodcastSync {
    const val MAX_REMEMBERED = 500

    /**
     * Notes the time of every change between [old] and [new]. Runs on each settings write, so no
     * place that edits a podcast's settings or the queue has to think about it. A change that brings
     * its own later time (from the sync) keeps it.
     */
    fun stamp(old: ExtrasSettings, new: ExtrasSettings, nowMs: Long): ExtrasSettings {
        var out = new
        if (old.podcastPrefs != new.podcastPrefs) {
            val prefs = new.podcastPrefs.toMutableMap()
            // Settings that are gone went with an unfollowed podcast: nothing to tell the other phones.
            for ((url, after) in new.podcastPrefs) {
                val before = old.prefsFor(url)
                val changed = before.copy(changedAtMs = 0L) != after.copy(changedAtMs = 0L)
                if (changed && after.changedAtMs <= before.changedAtMs) prefs[url] = after.copy(changedAtMs = nowMs)
                else if (!changed && after.changedAtMs < before.changedAtMs) prefs[url] = before
            }
            out = out.copy(podcastPrefs = prefs)
        }
        if (old.podcastQueue != new.podcastQueue && new.podcastQueueAtMs <= old.podcastQueueAtMs) {
            val had = old.podcastQueue.map { it.audioUrl }.toSet()
            val has = new.podcastQueue.map { it.audioUrl }.toSet()
            val removed = (new.podcastQueueRemoved - has) + (had - has).associateWith { nowMs }
            out = out.copy(
                podcastQueue = new.podcastQueue.map { if (it.audioUrl !in had && it.addedAtMs == 0L) it.copy(addedAtMs = nowMs) else it },
                podcastQueueAtMs = nowMs,
                podcastQueueRemoved = newest(removed)
            )
        }
        return EpisodeLists.stamp(old, out, nowMs)
    }

    fun stateOf(extras: ExtrasSettings, bookmarks: List<EpisodeBookmark>) = PodcastSyncState(
        prefs = extras.podcastPrefs,
        queue = extras.podcastQueue,
        queueAtMs = extras.podcastQueueAtMs,
        queueRemoved = extras.podcastQueueRemoved,
        autoQueued = extras.podcastAutoQueued,
        lists = extras.podcastLists,
        listsRemoved = extras.podcastListsRemoved,
        bookmarks = bookmarks,
        bookmarksDeleted = extras.podcastBookmarksDeleted
    )

    /** Everything except the bookmarks, which are stored on their own. */
    fun applyTo(extras: ExtrasSettings, s: PodcastSyncState): ExtrasSettings = extras.copy(
        podcastPrefs = s.prefs,
        podcastQueue = s.queue,
        podcastQueueAtMs = s.queueAtMs,
        podcastQueueRemoved = s.queueRemoved,
        podcastAutoQueued = s.autoQueued,
        podcastLists = s.lists,
        podcastListsRemoved = s.listsRemoved,
        podcastBookmarksDeleted = s.bookmarksDeleted
    )

    /** [finished]: episodes played to the end on any phone, which leave the list. */
    fun merge(local: PodcastSyncState, remote: PodcastSyncState, finished: Set<String>): PodcastSyncState {
        val prefs = (local.prefs.keys + remote.prefs.keys).associateWith { url ->
            val l = local.prefs[url]
            val r = remote.prefs[url]
            if (l == null || (r != null && r.changedAtMs > l.changedAtMs)) r!! else l
        }
        val removed = (local.queueRemoved.keys + remote.queueRemoved.keys)
            .associateWith { maxOf(local.queueRemoved[it] ?: 0L, remote.queueRemoved[it] ?: 0L) }
        val (first, second) = if (remote.queueAtMs > local.queueAtMs) remote.queue to local.queue else local.queue to remote.queue
        val addedAt = (local.queue + remote.queue).groupBy { it.audioUrl }.mapValues { (_, l) -> l.maxOf { it.addedAtMs } }
        val queue = (first + second).distinctBy { it.audioUrl }.filter { q ->
            val off = removed[q.audioUrl]
            q.audioUrl !in finished && (off == null || addedAt.getValue(q.audioUrl) > off)
        }.map { it.copy(addedAtMs = addedAt.getValue(it.audioUrl)) }.take(PodcastQueue.MAX_SIZE)
        val listsRemoved = (local.listsRemoved.keys + remote.listsRemoved.keys)
            .associateWith { maxOf(local.listsRemoved[it] ?: 0L, remote.listsRemoved[it] ?: 0L) }
        val lists = EpisodeLists.merge(local.lists, remote.lists, listsRemoved)
        val deleted = (local.bookmarksDeleted + remote.bookmarksDeleted).sortedDescending().take(MAX_REMEMBERED).toSet()
        return PodcastSyncState(
            prefs = prefs,
            queue = queue,
            queueAtMs = maxOf(local.queueAtMs, remote.queueAtMs),
            queueRemoved = newest(removed - queue.map { it.audioUrl }.toSet()),
            autoQueued = (local.autoQueued + remote.autoQueued).distinct().takeLast(PodcastAutoQueue.MAX_REMEMBERED),
            lists = lists,
            listsRemoved = newest(listsRemoved - lists.map { it.id }.toSet()),
            bookmarks = (local.bookmarks + remote.bookmarks).distinctBy { it.createdAtMs }.filter { it.createdAtMs !in deleted }
                .sortedByDescending { it.createdAtMs }.take(EpisodeBookmarks.MAX),
            bookmarksDeleted = deleted
        )
    }

    private fun <K> newest(m: Map<K, Long>): Map<K, Long> =
        if (m.size <= MAX_REMEMBERED) m else m.entries.sortedByDescending { it.value }.take(MAX_REMEMBERED).associate { it.key to it.value }

    /** What the user is told: how many podcasts, queued episodes and bookmarks came from elsewhere. */
    fun summaryParts(local: PodcastSyncState, merged: PodcastSyncState): List<String> = buildList {
        val prefs = merged.prefs.count { (k, v) -> (local.prefs[k] ?: PodcastPrefs()).copy(changedAtMs = 0L) != v.copy(changedAtMs = 0L) }
        if (prefs > 0) add("ustawienia podcastów: $prefs")
        val had = local.queue.map { it.audioUrl }.toSet()
        val has = merged.queue.map { it.audioUrl }.toSet()
        val queue = (has - had).size + (had - has).size
        if (queue > 0) add("„Do posłuchania”: $queue")
        val lists = (local.lists + merged.lists).map { it.id }.distinct().count { id ->
            local.lists.firstOrNull { it.id == id }?.copy(changedAtMs = 0L) != merged.lists.firstOrNull { it.id == id }?.copy(changedAtMs = 0L)
        }
        if (lists > 0) add("własne listy: $lists")
        val marks = local.bookmarks.map { it.createdAtMs }.toSet()
        val now = merged.bookmarks.map { it.createdAtMs }.toSet()
        val changed = (now - marks).size + (marks - now).size
        if (changed > 0) add("zakładki: $changed")
    }

    fun encode(s: PodcastSyncState): JSONObject = JSONObject()
        .put("prefs", JSONObject().apply { s.prefs.forEach { (k, v) -> put(k, v.encode()) } })
        .put("queue", PodcastQueue.encode(s.queue))
        .put("queueAt", s.queueAtMs)
        .put("queueRemoved", encodeTimes(s.queueRemoved))
        .put("autoQueued", JSONArray(s.autoQueued))
        .put("lists", EpisodeLists.encode(s.lists))
        .put("listsRemoved", EpisodeLists.encodeRemoved(s.listsRemoved))
        .put("bookmarks", JSONArray(EpisodeBookmarks.encode(s.bookmarks)))
        .put("bookmarksDeleted", JSONArray(s.bookmarksDeleted.toList()))

    fun decode(o: JSONObject?): PodcastSyncState {
        if (o == null) return PodcastSyncState()
        val p = o.optJSONObject("prefs")
        return PodcastSyncState(
            prefs = p?.keys()?.asSequence()?.filter { PodcastCodec.isHttpUrl(it) }?.associateWith { PodcastPrefs.decode(p.optJSONObject(it)) }.orEmpty(),
            queue = PodcastQueue.decode(o.optJSONArray("queue")),
            queueAtMs = o.optLong("queueAt"),
            queueRemoved = decodeTimes(o.optJSONObject("queueRemoved")),
            autoQueued = o.optJSONArray("autoQueued")?.let { a -> (0 until a.length()).map { a.optString(it) }.filter { it.isNotBlank() } }.orEmpty(),
            lists = EpisodeLists.decode(o.optJSONArray("lists")),
            listsRemoved = EpisodeLists.decodeRemoved(o.optJSONObject("listsRemoved")),
            bookmarks = EpisodeBookmarks.decode(o.optJSONArray("bookmarks")?.toString()),
            bookmarksDeleted = decodeIds(o.optJSONArray("bookmarksDeleted"))
        )
    }

    fun encodeTimes(m: Map<String, Long>): JSONObject = JSONObject().apply { m.forEach { (k, v) -> put(k, v) } }
    fun decodeTimes(o: JSONObject?): Map<String, Long> = o?.keys()?.asSequence()?.associateWith { o.optLong(it) }.orEmpty()
    fun decodeIds(a: JSONArray?): Set<Long> = a?.let { (0 until it.length()).map { i -> it.optLong(i) }.filter { id -> id > 0L }.toSet() }.orEmpty()
}
