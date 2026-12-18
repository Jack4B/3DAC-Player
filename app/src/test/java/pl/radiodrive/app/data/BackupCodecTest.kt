package pl.radiodrive.app.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class BackupCodecTest {

    private val sample = AppBackup(
        appVersion = "2.6.0",
        createdAtMs = 1_700_000_000_000L,
        preferences = mapOf(
            "eq_enabled" to true,
            "grid_columns" to 3,
            "some_long" to 42L,
            "some_float" to 1.5f,
            "theme_mode" to "DARK",
            "favorite_station_ids" to setOf("r357", "rns"),
            "offline_folder_uris" to setOf("content://tree/primary%3AMusic"),
            "last_session_state_json" to "{}"
        ),
        audiobooks = listOf(
            AudiobookProgressBackup(
                id = "book-1", title = "Lalka", author = "Bolesław Prus",
                chapterIndex = 4, positionMs = 123_456L, playbackSpeed = 1.25f,
                isCompleted = false, lastPlayedAtMs = 99L,
                bookmarks = listOf(BookmarkBackup(2, "Rozdział 3", 5_000L, "ważne"))
            )
        )
    )

    @Test
    fun roundTripKeepsTypesAndDropsDeviceBoundKeys() {
        val decoded = BackupCodec.decode(BackupCodec.encode(sample))
        assertEquals(true, decoded.preferences["eq_enabled"])
        assertEquals(3, decoded.preferences["grid_columns"])
        assertEquals(42L, decoded.preferences["some_long"])
        assertEquals(1.5f, decoded.preferences["some_float"])
        assertEquals("DARK", decoded.preferences["theme_mode"])
        assertEquals(setOf("r357", "rns"), decoded.preferences["favorite_station_ids"])
        assertFalse(decoded.preferences.containsKey("offline_folder_uris"))
        assertFalse(decoded.preferences.containsKey("last_session_state_json"))
        assertEquals(sample.audiobooks, decoded.audiobooks)
    }

    @Test(expected = IllegalArgumentException::class)
    fun rejectsForeignJson() {
        BackupCodec.decode("""{"hello":"world"}""")
    }

    @Test
    fun matchesBooksByIdThenByTitleAndAuthor() {
        val entry = sample.audiobooks.first()
        assertEquals(1, BackupCodec.findMatchingBookIndex(entry, listOf("x", "book-1"), listOf("a" to "b", "c" to "d")))
        assertEquals(0, BackupCodec.findMatchingBookIndex(entry, listOf("new-id"), listOf("  lalka " to "BOLESŁAW  PRUS")))
        assertTrue(BackupCodec.findMatchingBookIndex(entry, listOf("z"), listOf("Inna" to "Ktoś")) < 0)
    }
}
