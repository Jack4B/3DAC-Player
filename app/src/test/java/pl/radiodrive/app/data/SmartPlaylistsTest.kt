package pl.radiodrive.app.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import pl.radiodrive.app.model.OfflineTrack
import java.time.LocalDate

class SmartPlaylistsTest {
    private val now = 1_800_000_000_000L
    private val day = 24L * 3600 * 1000
    private fun t(n: Int, artist: String = "A", ageDays: Long = 100) = OfflineTrack(
        uriString = "u$n", title = "Song $n", artist = artist, folderUriString = "f", folderName = "f",
        lastModified = now - ageDays * day
    )

    private val lib = listOf(t(1), t(2), t(3, ageDays = 2), t(4, "B", ageDays = 10))
    private var tops = ""

    init {
        repeat(3) { tops = ListeningStats.recordPlay(tops, "A", "", "Song 2") }
        tops = ListeningStats.recordPlay(tops, "a", "", "song 1") // case differs, still matches
    }

    private fun ids(kind: SmartPlaylists.Kind) =
        SmartPlaylists.tracksFor(kind, lib, SmartPlaylists.playCounts(tops), setOf("u4"), LocalDate.of(2026, 12, 19), now).map { it.uriString }

    @Test
    fun mostPlayedByCount() = assertEquals(listOf("u2", "u1"), ids(SmartPlaylists.Kind.MOST_PLAYED))

    @Test
    fun neverPlayed() = assertEquals(listOf("u3", "u4"), ids(SmartPlaylists.Kind.NEVER_PLAYED))

    @Test
    fun recentlyAddedWithin30DaysNewestFirst() = assertEquals(listOf("u3", "u4"), ids(SmartPlaylists.Kind.RECENTLY_ADDED))

    @Test
    fun favorites() = assertEquals(listOf("u4"), ids(SmartPlaylists.Kind.FAVORITES))

    @Test
    fun dailyMixIsStableForTheDayAndCoversLibrary() {
        val a = ids(SmartPlaylists.Kind.DAILY_MIX)
        assertEquals(a, ids(SmartPlaylists.Kind.DAILY_MIX))
        assertEquals(lib.map { it.uriString }.toSet(), a.toSet())
    }

    @Test
    fun buildSkipsEmptyAndUsesSmartIds() {
        val lists = SmartPlaylists.build(lib, tops, emptySet())
        assertTrue(lists.all { SmartPlaylists.isSmart(it.id) })
        assertTrue(lists.none { it.id == "smart:favorites" })
        assertTrue(SmartPlaylists.build(emptyList(), tops, emptySet()).isEmpty())
    }
}
