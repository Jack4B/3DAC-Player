package pl.radiodrive.app.data

import org.json.JSONArray
import org.json.JSONObject

/** A list of episodes made by the user ("Na podróż"). Finished episodes stay on it, unlike on "Do posłuchania". */
data class EpisodeList(
    /** When it was made; the same on every synced phone. */
    val id: Long,
    val name: String,
    val episodes: List<QueuedEpisode> = emptyList(),
    /** For the sync: the later version of a list wins. */
    val changedAtMs: Long = 0L,
    /** Shown on the Start screen, ready to play. */
    val onStart: Boolean = false,
    /** A list that fills itself: its [episodes] come from [AutoLists.fill] and are not saved. */
    val rule: EpisodeRule? = null
) {
    /** What the player calls the queue made from it. */
    val queueTitle: String get() = "$TITLE_START$name”"

    fun has(audioUrl: String): Boolean = PodcastQueue.contains(episodes, audioUrl)

    companion object {
        private const val TITLE_START = "Lista „"

        /** The player goes through one of these lists, so "Do posłuchania" does not take its place. */
        fun isQueueTitle(title: String): Boolean = title.startsWith(TITLE_START)
    }
}

object EpisodeLists {
    const val MAX_LISTS = 30
    const val MAX_NAME = 40

    private fun clean(name: String) = name.trim().take(MAX_NAME)

    private fun change(lists: List<EpisodeList>, id: Long, edit: (EpisodeList) -> EpisodeList) = lists.map { if (it.id == id) edit(it) else it }

    /** A new list with [first] on it; the name of an existing one adds to that one. */
    fun create(lists: List<EpisodeList>, name: String, first: List<QueuedEpisode>, nowMs: Long): List<EpisodeList> {
        val wanted = clean(name)
        if (wanted.isEmpty()) return lists
        val same = lists.firstOrNull { it.rule == null && it.name.equals(wanted, ignoreCase = true) }
        return when {
            same != null -> change(lists, same.id) { it.copy(episodes = first.fold(it.episodes, PodcastQueue::add)) }
            lists.size >= MAX_LISTS -> lists
            else -> lists + EpisodeList(newId(lists, nowMs), wanted, first)
        }
    }

    private fun newId(lists: List<EpisodeList>, nowMs: Long) = maxOf(nowMs, (lists.maxOfOrNull { it.id } ?: 0L) + 1)

    /** A list that fills itself: a new one when there is no [id], else its new name and rule. */
    fun setRule(lists: List<EpisodeList>, id: Long?, name: String, rule: EpisodeRule, nowMs: Long): List<EpisodeList> {
        val wanted = clean(name)
        return when {
            wanted.isEmpty() -> lists
            id != null -> change(lists, id) { it.copy(name = wanted, rule = rule) }
            lists.size >= MAX_LISTS -> lists
            else -> lists + EpisodeList(newId(lists, nowMs), wanted, rule = rule)
        }
    }

    /** Takes an episode off a list that fills itself, for good. */
    fun hide(lists: List<EpisodeList>, id: Long, audioUrl: String): List<EpisodeList> =
        change(lists, id) { list -> list.copy(rule = list.rule?.let { AutoLists.hide(it, audioUrl) }) }

    fun rename(lists: List<EpisodeList>, id: Long, name: String): List<EpisodeList> =
        if (clean(name).isEmpty()) lists else change(lists, id) { it.copy(name = clean(name)) }

    /** Those missing are added; when all are there, all are taken off. */
    fun toggle(lists: List<EpisodeList>, id: Long, items: List<QueuedEpisode>): List<EpisodeList> = change(lists, id) { list ->
        val edit = if (items.all { list.has(it.audioUrl) }) PodcastQueue::toggle else PodcastQueue::add
        list.copy(episodes = items.fold(list.episodes, edit))
    }

    fun setOnStart(lists: List<EpisodeList>, id: Long, on: Boolean): List<EpisodeList> = change(lists, id) { it.copy(onStart = on) }

    fun remove(lists: List<EpisodeList>, id: Long, audioUrl: String): List<EpisodeList> =
        change(lists, id) { it.copy(episodes = PodcastQueue.remove(it.episodes, audioUrl)) }

    fun place(lists: List<EpisodeList>, id: Long, audioUrl: String, beforeUrl: String?): List<EpisodeList> =
        change(lists, id) { it.copy(episodes = PodcastQueue.place(it.episodes, audioUrl, beforeUrl)) }

    fun dropFinished(lists: List<EpisodeList>, id: Long, progress: Map<String, Long>): List<EpisodeList> =
        change(lists, id) { it.copy(episodes = PodcastQueue.withoutFinished(it.episodes, progress)) }

    /** "Cofnij": the list as it was, also when it has been deleted. */
    fun restore(lists: List<EpisodeList>, list: EpisodeList): List<EpisodeList> =
        if (lists.any { it.id == list.id }) change(lists, list.id) { list.copy(changedAtMs = it.changedAtMs) } else (lists + list).sortedBy { it.id }

    /**
     * What plays, and from which place: the whole list, or from [fromUrl] on. Finished episodes are
     * passed over, except the chosen one and when there is nothing else left.
     */
    fun toPlay(list: EpisodeList, progress: Map<String, Long>, fromUrl: String?, nowMs: Long): Pair<List<QueuedEpisode>, Int> {
        val out = list.episodes.filterNot { it.episode.isUpcoming(nowMs) }
        val left = out.filter { it.audioUrl == fromUrl || progress[it.audioUrl] != PodcastCodec.FINISHED }.ifEmpty { out }
        return left to left.indexOfFirst { it.audioUrl == fromUrl }.coerceAtLeast(0)
    }

    // ---------- sync ----------

    /** Notes when each list changed or was deleted; see [PodcastSync.stamp]. */
    fun stamp(old: ExtrasSettings, new: ExtrasSettings, nowMs: Long): ExtrasSettings {
        if (old.podcastLists == new.podcastLists) return new
        val before = old.podcastLists.associateBy { it.id }
        val lists = new.podcastLists.map { list ->
            val was = before[list.id]
            val known = was?.changedAtMs ?: old.podcastListsRemoved[list.id] ?: 0L
            val changed = was == null || was.copy(changedAtMs = 0L) != list.copy(changedAtMs = 0L)
            if (changed && list.changedAtMs <= known) list.copy(changedAtMs = nowMs) else list
        }
        val has = lists.map { it.id }.toSet()
        val gone = (before.keys - has - new.podcastListsRemoved.keys).associateWith { nowMs }
        return new.copy(podcastLists = lists, podcastListsRemoved = (new.podcastListsRemoved - has) + gone)
    }

    /** The later version of every list, without those deleted after it. */
    fun merge(local: List<EpisodeList>, remote: List<EpisodeList>, removed: Map<Long, Long>): List<EpisodeList> {
        val theirs = remote.associateBy { it.id }
        val ours = local.associateBy { it.id }
        return (ours.keys + theirs.keys).sorted().mapNotNull { id -> listOfNotNull(ours[id], theirs[id]).maxByOrNull { it.changedAtMs } }
            .filter { it.changedAtMs > (removed[it.id] ?: 0L) }
            .take(MAX_LISTS)
    }

    // ---------- storage ----------

    fun encode(lists: List<EpisodeList>): JSONArray = JSONArray().apply {
        lists.forEach { put(JSONObject().put("id", it.id).put("n", it.name).put("at", it.changedAtMs).put("st", it.onStart).put("r", it.rule?.let(AutoLists::encode))
            .put("e", PodcastQueue.encode(if (it.rule == null) it.episodes else emptyList()))) }
    }

    fun decode(arr: JSONArray?): List<EpisodeList> = (0 until (arr?.length() ?: 0)).mapNotNull { i ->
        val o = arr?.optJSONObject(i) ?: return@mapNotNull null
        val name = clean(o.optString("n"))
        val id = o.optLong("id")
        if (id <= 0L || name.isEmpty()) null
        else EpisodeList(id, name, PodcastQueue.decode(o.optJSONArray("e")), o.optLong("at"), o.optBoolean("st"), AutoLists.decode(o.optJSONObject("r")))
    }.distinctBy { it.id }.take(MAX_LISTS)

    fun encodeRemoved(m: Map<Long, Long>): JSONObject = PodcastSync.encodeTimes(m.entries.associate { it.key.toString() to it.value })

    fun decodeRemoved(o: JSONObject?): Map<Long, Long> =
        PodcastSync.decodeTimes(o).mapNotNull { (k, v) -> k.toLongOrNull()?.let { it to v } }.toMap()
}
