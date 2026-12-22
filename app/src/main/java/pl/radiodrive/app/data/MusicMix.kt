package pl.radiodrive.app.data

import pl.radiodrive.app.model.OfflineTrack
import kotlin.math.ln
import kotlin.random.Random

/**
 * "Miks": a queue put together from the user's own music. Most of it is what they know and play,
 * some of it are songs never played yet by artists they like, and a little is anything else.
 * Songs played a moment ago come last and one artist does not play twice in a row.
 */
object MusicMix {
    const val TITLE = "Miks"
    const val SIZE = 60

    /** Of every ten songs: known ones, never played ones by liked artists, and the rest. */
    private const val KNOWN = 6
    private const val DISCOVER = 3
    private const val ANY = 1

    /** An artist does not come back for this many songs, as long as there is someone else. */
    private const val ARTIST_GAP = 3

    /**
     * [topsJson]: [ListeningStats.recordPlay]. With [seed] the mix starts with that song and leans
     * towards its artist and album.
     */
    fun build(
        library: List<OfflineTrack>,
        topsJson: String,
        favoriteUris: Set<String>,
        seed: OfflineTrack? = null,
        random: Random = Random.Default,
        limit: Int = SIZE
    ): List<OfflineTrack> {
        // the same song on an album and on a compilation counts once
        val songs = library.distinctBy { it.uriString }.distinctBy(::songKey).filter { seed == null || songKey(it) != songKey(seed) }
        if (songs.isEmpty()) return listOfNotNull(seed)

        val plays = SmartPlaylists.playCounts(topsJson)
        val artistPlays = SmartPlaylists.artistCounts(topsJson)
        val recent = ListeningStats.recentTracks(topsJson).map { SmartPlaylists.keyOf(it.title, it.subtitle) }.toSet()
        val maxPlays = ln(1.0 + (plays.values.maxOrNull() ?: 0))
        val maxArtist = ln(1.0 + (artistPlays.values.maxOrNull() ?: 0))
        val favoriteArtists = library.filter { it.uriString in favoriteUris }.map(::artistKey).toSet()
        val seedArtist = seed?.let(::artistKey)?.takeIf { it.isNotBlank() }

        fun playsOf(t: OfflineTrack) = plays[songKey(t)] ?: 0
        fun liked(t: OfflineTrack): Double {
            val a = artistKey(t)
            val listened = if (maxArtist > 0) ln(1.0 + (artistPlays[a] ?: 0)) / maxArtist else 0.0
            return listened + (if (a in favoriteArtists) 0.5 else 0.0) + (if (a == seedArtist) 1.5 else 0.0)
        }
        fun weight(t: OfflineTrack): Double {
            val song = if (maxPlays > 0) ln(1.0 + playsOf(t)) / maxPlays else 0.0
            val favorite = if (t.uriString in favoriteUris) 0.8 else 0.0
            val album = if (seed != null && seed.album.isNotBlank() && t.album == seed.album && artistKey(t) == seedArtist) 0.5 else 0.0
            val w = 0.15 + 1.2 * liked(t) + 0.6 * song + favorite + album
            return if (songKey(t) in recent) w * 0.1 else w
        }

        // each pool in a random order in which the heavier songs tend to come first
        val order = songs.map { it to ln(random.nextDouble().coerceAtLeast(1e-12)) / weight(it) }.sortedByDescending { it.second }.map { it.first }
        val known = ArrayDeque<OfflineTrack>()
        val discover = ArrayDeque<OfflineTrack>()
        val any = ArrayDeque<OfflineTrack>()
        order.forEach { t ->
            when {
                playsOf(t) > 0 || t.uriString in favoriteUris -> known
                liked(t) > 0.0 -> discover
                else -> any
            }.addLast(t)
        }

        val perArtist = maxOf(3, limit / 8)
        val taken = HashMap<String, Int>()
        val picked = ArrayList<OfflineTrack>()
        val leftOver = ArrayList<OfflineTrack>()
        fun take(from: ArrayDeque<OfflineTrack>): Boolean {
            while (from.isNotEmpty()) {
                val t = from.removeFirst()
                val a = artistKey(t)
                val most = if (a == seedArtist) perArtist * 2 else perArtist
                // songs without an artist are not "the same artist"
                if (a.isNotBlank() && (taken[a] ?: 0) >= most) { leftOver += t; continue }
                taken[a] = (taken[a] ?: 0) + 1
                picked += t
                return true
            }
            return false
        }
        val pools = List(KNOWN) { known } + List(DISCOVER) { discover } + List(ANY) { any }
        val wanted = limit - (if (seed != null) 1 else 0)
        while (picked.size < wanted) {
            val pool = pools[random.nextInt(pools.size)]
            if (!take(pool) && !take(known) && !take(discover) && !take(any)) break
        }
        // a small library: rather more of one artist than a short mix
        leftOver.take((wanted - picked.size).coerceAtLeast(0)).let(picked::addAll)
        return listOfNotNull(seed) + spread(picked.shuffled(random), seed)
    }

    /** Puts the songs so that an artist does not come back at once, the order otherwise kept. */
    internal fun spread(tracks: List<OfflineTrack>, first: OfflineTrack? = null): List<OfflineTrack> {
        val left = tracks.toMutableList()
        val out = ArrayList<OfflineTrack>()
        // as far apart as the artist with the most songs allows
        val most = (left.groupingBy(::artistKey).eachCount() - "").values.maxOrNull() ?: 0
        val gap = if (most < 2) ARTIST_GAP else ((left.size - 1) / (most - 1) - 1).coerceIn(1, ARTIST_GAP)
        while (left.isNotEmpty()) {
            val last = (listOfNotNull(first) + out).takeLast(gap).map(::artistKey).filter { it.isNotBlank() }
            // whoever has the most songs left goes first when it may, or they pile up at the end
            val counts = left.groupingBy(::artistKey).eachCount() - ""
            val free = left.withIndex().filter { artistKey(it.value) !in last }
            val pressing = free.maxByOrNull { counts[artistKey(it.value)] ?: 0 }?.takeIf { (counts[artistKey(it.value)] ?: 0) * (gap + 1) > left.size }
            val next = when {
                free.isEmpty() -> left.indices.maxBy { i -> last.lastIndexOf(artistKey(left[i])).let { if (it < 0) Int.MAX_VALUE else last.size - it } }
                else -> (pressing ?: free.first()).index
            }
            out += left.removeAt(next)
        }
        return out
    }

    /** "Kult, Hey i Republika": who plays in the mix the most, for the message. */
    fun artistsLabel(tracks: List<OfflineTrack>, limit: Int = 3): String {
        val names = tracks.filter { it.artist.isNotBlank() && it.artist != "Nieznany wykonawca" }
            .groupingBy { it.artist.trim() }.eachCount().entries.sortedByDescending { it.value }.take(limit).map { it.key }
        return if (names.size < 2) names.joinToString() else names.dropLast(1).joinToString() + " i " + names.last()
    }

    private fun songKey(t: OfflineTrack) = SmartPlaylists.keyOf(t.title, t.artist)
    private fun artistKey(t: OfflineTrack) = SmartPlaylists.artistKey(t.artist)
}
