package pl.radiodrive.app.data

import pl.radiodrive.app.model.OfflineTrack

/** What plays after the current episode, kept in step with "Do posłuchania" while it is being listened to. */
object EpisodeOrder {
    /**
     * [played]: the player's queue up to and with the episode playing now, [upcoming]: the rest of it.
     * [list]: "Do posłuchania" now, [before]: the addresses that were on it until now.
     *
     * Episodes taken off the list go, the ones added come at the end, and those already waiting
     * follow the list's order. When only the podcast's own older episodes were to follow, the list
     * takes their place, the same as when it is there from the start.
     */
    fun upcoming(played: List<OfflineTrack>, upcoming: List<OfflineTrack>, list: List<OfflineTrack>, before: Set<String>): List<OfflineTrack> {
        val current = played.lastOrNull() ?: return upcoming
        val heard = played.map { it.uriString }.toSet()
        val wanted = list.filterNot { it.uriString in heard }
        val ownEpisodesOnly = upcoming.all { it.folderUriString == current.folderUriString && it.uriString !in before }
        if (ownEpisodesOnly) return wanted.ifEmpty { upcoming }

        val onList = wanted.map { it.uriString }.toSet()
        val kept = upcoming.filter { it.uriString !in before || it.uriString in onList }
        val waiting = kept.map { it.uriString }.toSet()
        val inListOrder = wanted.filter { it.uriString in waiting }.iterator()
        val reordered = kept.map { if (it.uriString in onList && inListOrder.hasNext()) inListOrder.next() else it }
        return (reordered + wanted.filterNot { it.uriString in waiting }).distinctBy { it.uriString }
    }
}
