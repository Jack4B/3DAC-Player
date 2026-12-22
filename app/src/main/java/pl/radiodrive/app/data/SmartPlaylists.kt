package pl.radiodrive.app.data

import org.json.JSONObject
import pl.radiodrive.app.audio.LibrarySearch
import pl.radiodrive.app.model.OfflineTrack
import java.time.LocalDate

/**
 * Playlists computed from the library and listening history. They are exposed as read-only
 * [UserPlaylist]s with ids starting with [PREFIX], so the app and Android Auto play them like any
 * other playlist; they are rebuilt whenever the library, play counts or favorites change.
 */
object SmartPlaylists {
    const val PREFIX = "smart:"

    enum class Kind(val id: String, val title: String, val limit: Int) {
        MOST_PLAYED("top", "Najczęściej grane", 100),
        RECENTLY_ADDED("recent", "Ostatnio dodane", 200),
        NEVER_PLAYED("never", "Jeszcze nie grane", 300),
        FAVORITES("favorites", "Ulubione utwory", 1000),
        DAILY_MIX("mix", "Mix dnia", 60)
    }

    fun isSmart(playlistId: String) = playlistId.startsWith(PREFIX)

    /** Play counts per normalised "title + artist", as recorded by [ListeningStats.recordPlay]. */
    fun playCounts(topsJson: String): Map<String, Int> {
        val map = runCatching { JSONObject(topsJson).optJSONObject("t") }.getOrNull() ?: return emptyMap()
        val out = HashMap<String, Int>()
        map.keys().forEach { k ->
            val key = keyOf(k.substringBefore('\u0001'), k.substringAfter('\u0001', ""))
            out[key] = (out[key] ?: 0) + map.optInt(k)
        }
        return out
    }

    /** Plays per [artistKey]. */
    fun artistCounts(topsJson: String): Map<String, Int> {
        val map = runCatching { JSONObject(topsJson).optJSONObject("a") }.getOrNull() ?: return emptyMap()
        val out = HashMap<String, Int>()
        map.keys().forEach { k -> artistKey(k).takeIf { it.isNotBlank() }?.let { out[it] = (out[it] ?: 0) + map.optInt(k) } }
        return out
    }

    /** The artist as compared with others; blank when it is not known who plays. */
    internal fun artistKey(artist: String): String =
        LibrarySearch.normalize(artist).takeUnless { it == "nieznany wykonawca" || it == "<unknown>" }.orEmpty()

    internal fun keyOf(title: String, artist: String) =
        LibrarySearch.normalize(title) + "\u0001" + LibrarySearch.normalize(artist)

    fun tracksFor(
        kind: Kind,
        library: List<OfflineTrack>,
        counts: Map<String, Int>,
        favoriteUris: Set<String>,
        today: LocalDate,
        nowMs: Long = System.currentTimeMillis()
    ): List<OfflineTrack> {
        val unique = library.distinctBy { it.uriString }
        fun plays(t: OfflineTrack) = counts[keyOf(t.title, t.artist)] ?: 0
        return when (kind) {
            Kind.MOST_PLAYED -> unique.filter { plays(it) > 0 }
                .sortedWith(compareByDescending<OfflineTrack> { plays(it) }.thenBy { it.title.lowercase() })
            Kind.RECENTLY_ADDED -> {
                val since = nowMs - 30L * 24 * 3600 * 1000
                unique.filter { it.lastModified in since..nowMs }.sortedByDescending { it.lastModified }
            }
            Kind.NEVER_PLAYED -> unique.filter { plays(it) == 0 }
                .sortedWith(compareBy<OfflineTrack>({ it.artist.lowercase() }, { it.album.lowercase() }, { it.trackNumber }))
            Kind.FAVORITES -> unique.filter { it.uriString in favoriteUris }
                .sortedWith(compareBy({ it.artist.lowercase() }, { it.title.lowercase() }))
            // Same mix all day, a new one tomorrow; favorites and often played tracks come up more.
            Kind.DAILY_MIX -> {
                val rnd = kotlin.random.Random(today.toEpochDay())
                unique.map { t ->
                    val weight = 1.0 + (if (t.uriString in favoriteUris) 2.0 else 0.0) + minOf(plays(t), 10) * 0.2
                    t to rnd.nextDouble() * weight
                }.sortedByDescending { it.second }.map { it.first }
            }
        }.take(kind.limit)
    }

    /** All smart playlists that currently have at least one track. */
    fun build(
        library: List<OfflineTrack>,
        topsJson: String,
        favoriteUris: Set<String>,
        today: LocalDate = LocalDate.now()
    ): List<UserPlaylist> {
        if (library.isEmpty()) return emptyList()
        val counts = playCounts(topsJson)
        return Kind.entries.mapNotNull { kind ->
            val tracks = tracksFor(kind, library, counts, favoriteUris, today)
            if (tracks.isEmpty()) null
            else UserPlaylist(
                id = PREFIX + kind.id,
                name = kind.title,
                entries = tracks.map { PlaylistCodec.entryOf(it) }
            )
        }
    }
}
