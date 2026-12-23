package pl.radiodrive.app.ui.podcast

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import pl.radiodrive.app.data.EpisodeList
import pl.radiodrive.app.data.EpisodeLists
import pl.radiodrive.app.data.PodcastCodec
import pl.radiodrive.app.data.PodcastEpisode
import pl.radiodrive.app.data.PodcastQueue
import pl.radiodrive.app.data.PodcastSubscription
import pl.radiodrive.app.data.QueuedEpisode

/** The user's own lists of episodes. */
class EpisodeListsController(center: PodcastController) : PodcastPart(center) {
    private val _listPick = MutableStateFlow<List<QueuedEpisode>>(emptyList())

    /** The episodes that "Dodaj do listy…" is open for; empty when it is closed. */
    val listPick: StateFlow<List<QueuedEpisode>> = _listPick.asStateFlow()

    fun pickEpisodeLists(sub: PodcastSubscription, ep: PodcastEpisode) { _listPick.value = listOf(QueuedEpisode(sub, ep)) }

    /** For everything ticked. */
    fun pickListsForSelected() { _listPick.value = browse.value.selected }

    fun closeListPick() {
        _listPick.value = emptyList()
        center.clearSelection()
    }

    private val _listRenamed = MutableStateFlow<Long?>(null)

    /** The own list whose name is being changed. */
    val listRenamed: StateFlow<Long?> = _listRenamed.asStateFlow()

    fun askEpisodeListName(id: Long?) { _listRenamed.value = id }

    fun openEpisodeList(id: Long) = browse.update { it.copy(listOpen = id, selected = emptyList()) }

    fun closeEpisodeList() = browse.update { it.copy(listOpen = null) }

    private fun editLists(edit: (List<EpisodeList>) -> List<EpisodeList>) {
        scope.launch { prefs.updateExtras { it.copy(podcastLists = edit(it.podcastLists)) } }
    }

    /** The same with "Cofnij", which brings back the list as it was. */
    private fun editListWithUndo(id: Long, label: (EpisodeList) -> String, edit: (List<EpisodeList>) -> List<EpisodeList>) {
        val before = episodeList(id) ?: return
        editLists(edit)
        center.offerPodcastUndo(label(before)) { prefs.updateExtras { it.copy(podcastLists = EpisodeLists.restore(it.podcastLists, before)) } }
    }

    private fun episodeList(id: Long): EpisodeList? = extras.value.podcastLists.firstOrNull { it.id == id }

    fun toggleOnEpisodeList(id: Long, items: List<QueuedEpisode>) = editLists { EpisodeLists.toggle(it, id, items) }

    fun showListOnStart(id: Long, on: Boolean) = editLists { EpisodeLists.setOnStart(it, id, on) }

    fun createEpisodeList(name: String, first: List<QueuedEpisode>) {
        val full = extras.value.podcastLists.size >= EpisodeLists.MAX_LISTS
        if (full) showFeedback("Masz już ${EpisodeLists.MAX_LISTS} list – usuń którąś, aby dodać nową.")
        else editLists { EpisodeLists.create(it, name, first, System.currentTimeMillis()) }
    }

    fun renameEpisodeList(id: Long, name: String) = editLists { EpisodeLists.rename(it, id, name) }

    fun placeOnEpisodeList(id: Long, audioUrl: String, beforeUrl: String?) = editLists { EpisodeLists.place(it, id, audioUrl, beforeUrl) }

    fun removeFromEpisodeList(id: Long, audioUrl: String) =
        editListWithUndo(id, { "Usunięto z listy „${it.name}”" }) { EpisodeLists.remove(it, id, audioUrl) }

    fun dropFinishedFromEpisodeList(id: Long) =
        editListWithUndo(id, { "Usunięto wysłuchane z listy „${it.name}”" }) { EpisodeLists.dropFinished(it, id, podcastProgress.value) }

    fun deleteEpisodeList(id: Long) {
        editListWithUndo(id, { "Usunięto listę „${it.name}”" }) { lists -> lists.filterNot { it.id == id } }
        closeEpisodeList()
    }

    /** The whole list to "Do posłuchania". */
    fun queueEpisodeList(id: Long) {
        val left = episodeList(id)?.let { PodcastQueue.withoutFinished(it.episodes, podcastProgress.value) }.orEmpty()
        center.episodes.queueEpisodes(left)
    }

    /** Plays the list, or from one of its episodes on. */
    fun playEpisodeList(id: Long, fromUrl: String?) {
        val list = episodeList(id) ?: return
        list.episodes.firstOrNull { it.audioUrl == fromUrl }?.let { if (center.play.refuseUpcoming(it.episode)) return }
        val (items, start) = EpisodeLists.toPlay(list, podcastProgress.value, fromUrl, System.currentTimeMillis())
        val first = items.getOrNull(start) ?: return
        playQueue(list.queueTitle, items.map { PodcastCodec.toTrack(it.subscription, it.episode) }, start, center.play.podcastStartMs(first.subscription.feedUrl, first.episode, null))
    }
}
