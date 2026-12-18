package pl.radiodrive.app.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import pl.radiodrive.app.model.Audiobook
import pl.radiodrive.app.model.AudiobookChapter
import pl.radiodrive.app.model.OfflineGroup
import pl.radiodrive.app.model.OfflineTrack

class LibraryDeletionPlannerTest {

    @Test
    fun buildPlanForTrackAndAlbumDeduplicatesUrisAndNeverTargetsRootFolder() {
        val t1 = OfflineTrack(
            uriString = "content://com.android.externalstorage.documents/tree/primary%3AMusic/document/t1",
            title = "Track 1",
            artist = "Artist",
            folderUriString = "content://root/music",
            folderName = "Music"
        )
        val t2 = t1.copy(
            uriString = "content://com.android.externalstorage.documents/tree/primary%3AMusic/document/t2",
            title = "Track 2"
        )

        val singlePlan = LibraryDeletePlanner.buildPlan(LibraryDeleteTarget.SingleTrack(t1))
        assertEquals(listOf(t1.uriString), singlePlan.fileUris)
        assertNull(singlePlan.dedicatedBookFolderUri)
        assertNull(singlePlan.audiobookId)

        val group = OfflineGroup("alb:1", "Album", "Artist", listOf(t1, t2, t1))
        val groupPlan = LibraryDeletePlanner.buildPlan(LibraryDeleteTarget.AlbumOrGroup(group))
        assertEquals(listOf(t1.uriString, t2.uriString), groupPlan.fileUris)
        assertNull(groupPlan.dedicatedBookFolderUri)
    }

    @Test
    fun buildPlanForAudiobookOnlyDeletesDedicatedSubfolderNeverRootDir() {
        val ch1 = AudiobookChapter("content://books/dir1/ch1.mp3", "book:content://books/dir1", "Ch 1", 0, 60_000L)
        val ch2 = AudiobookChapter("content://books/dir1/ch2.mp3", "book:content://books/dir1", "Ch 2", 1, 60_000L)

        // Subfolder audiobook -> dedicated subfolder URI extracted
        val subFolderBook = Audiobook(
            id = "book:content://books/dir1",
            title = "Dune",
            author = "Frank Herbert",
            rootFolderUri = "content://books",
            rootFolderName = "Books",
            chapters = listOf(ch1, ch2)
        )
        val subPlan = LibraryDeletePlanner.buildPlan(LibraryDeleteTarget.AudiobookItem(subFolderBook))
        assertEquals(2, subPlan.fileUris.size)
        assertEquals("content://books/dir1", subPlan.dedicatedBookFolderUri)
        assertEquals("book:content://books/dir1", subPlan.audiobookId)

        // Root-level audiobook -> MUST NOT target rootFolderUri for deletion!
        val rootBook = Audiobook(
            id = "book_root:content://books",
            title = "Loose Book",
            author = "Author",
            rootFolderUri = "content://books",
            rootFolderName = "Books",
            chapters = listOf(ch1)
        )
        val rootPlan = LibraryDeletePlanner.buildPlan(LibraryDeleteTarget.AudiobookItem(rootBook))
        assertEquals(listOf(ch1.uriString), rootPlan.fileUris)
        assertNull(rootPlan.dedicatedBookFolderUri)

        // Single .m4b audiobook -> MUST NOT target parent folder!
        val singleFileBook = Audiobook(
            id = "book_file:content://books/dune.m4b",
            title = "Dune M4B",
            author = "Frank Herbert",
            rootFolderUri = "content://books",
            rootFolderName = "Books",
            chapters = listOf(ch1.copy(uriString = "content://books/dune.m4b"))
        )
        val m4bPlan = LibraryDeletePlanner.buildPlan(LibraryDeleteTarget.AudiobookItem(singleFileBook))
        assertEquals(listOf("content://books/dune.m4b"), m4bPlan.fileUris)
        assertNull(m4bPlan.dedicatedBookFolderUri)
    }

    @Test
    fun deleteResultProducesClearPolishFeedbackForAllOutcomes() {
        val libOnly = LibraryDeleteResult(
            scope = LibraryDeleteScope.LIBRARY_ONLY,
            removedFromLibraryCount = 3,
            deletedSourceFilesCount = 0,
            failedSourceFilesCount = 0,
            permissionDenied = false
        )
        assertTrue(libOnly.toUserFeedbackPl().contains("nietknięte"))

        val permDenied = LibraryDeleteResult(
            scope = LibraryDeleteScope.LIBRARY_AND_SOURCE_FILES,
            removedFromLibraryCount = 0,
            deletedSourceFilesCount = 0,
            failedSourceFilesCount = 1,
            permissionDenied = true
        )
        assertTrue(permDenied.toUserFeedbackPl().contains("Brak uprawnień zapisu"))

        val diskOk = LibraryDeleteResult(
            scope = LibraryDeleteScope.LIBRARY_AND_SOURCE_FILES,
            removedFromLibraryCount = 1,
            deletedSourceFilesCount = 12,
            failedSourceFilesCount = 0,
            permissionDenied = false,
            removedAudiobookId = "book:1"
        )
        assertTrue(diskOk.toUserFeedbackPl().contains("12 plików"))
    }
}
