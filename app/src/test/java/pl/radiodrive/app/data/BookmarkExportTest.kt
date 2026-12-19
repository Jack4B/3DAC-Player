package pl.radiodrive.app.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import pl.radiodrive.app.model.AudiobookBookmark

class BookmarkExportTest {
    private val bm = AudiobookBookmark(7, "book:with:colons", 3, "Rozdział 4", 125_000, "Ważne", 0)

    @Test
    fun mediaIdRoundTrip() {
        assertEquals(Triple("book:with:colons", 3, 125_000L), BookmarkExport.parseMediaId(BookmarkExport.mediaId(bm)))
        assertNull(BookmarkExport.parseMediaId("bookmark:x:1:b"))
        assertNull(BookmarkExport.parseMediaId("audiobook:abc"))
    }
}
