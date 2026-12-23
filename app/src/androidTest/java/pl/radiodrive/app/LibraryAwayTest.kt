package pl.radiodrive.app

import android.content.Context
import android.content.ContextWrapper
import android.database.DatabaseErrorHandler
import android.database.sqlite.SQLiteDatabase
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import pl.radiodrive.app.data.ArtworkCacheManager
import pl.radiodrive.app.data.IncrementalLibraryIndexer
import pl.radiodrive.app.data.LibraryDatabase
import pl.radiodrive.app.model.AudiobookChapter
import pl.radiodrive.app.model.OfflineTrack
import java.io.File

/** A memory card taken out for a while must not cost the library, or the place in a book. */
@RunWith(AndroidJUnit4::class)
class LibraryAwayTest {
    /** The library of this test alone. */
    private class OwnFiles(base: Context) : ContextWrapper(base) {
        private val dir = File(base.cacheDir, "library_away_test").apply { deleteRecursively(); mkdirs() }

        override fun getApplicationContext(): Context = this
        override fun getFilesDir(): File = File(dir, "files").apply { mkdirs() }
        override fun getDatabasePath(name: String): File = File(dir, name)
        override fun openOrCreateDatabase(name: String, mode: Int, factory: SQLiteDatabase.CursorFactory?): SQLiteDatabase =
            SQLiteDatabase.openOrCreateDatabase(getDatabasePath(name), factory)

        override fun openOrCreateDatabase(
            name: String,
            mode: Int,
            factory: SQLiteDatabase.CursorFactory?,
            errorHandler: DatabaseErrorHandler?
        ): SQLiteDatabase = SQLiteDatabase.openOrCreateDatabase(getDatabasePath(name).path, factory, errorHandler)
    }

    private val card = "content://com.android.externalstorage.documents/tree/ABCD-1234%3ABiblioteka"
    private lateinit var db: LibraryDatabase
    private lateinit var indexer: IncrementalLibraryIndexer

    @Before
    fun setUp() {
        val context = OwnFiles(InstrumentationRegistry.getInstrumentation().targetContext)
        db = LibraryDatabase(context)
        indexer = IncrementalLibraryIndexer(context, db, ArtworkCacheManager(context))
    }

    @After
    fun tearDown() = db.close()

    @Test
    fun booksOfACardTakenOutKeepTheirPlace() = runBlocking {
        val chapters = (0..1).map { AudiobookChapter("$card/document/$it.mp3", "book:1", "Rozdział ${it + 1}", it, 600_000L) }
        db.upsertAudiobookPreservingProgress("book:1", "Lalka", "Bolesław Prus", card, "Biblioteka", "", chapters)
        db.updateAudiobookProgress("book:1", 1, 123_000L, 1.25f)
        db.addAudiobookBookmark("book:1", 0, "Rozdział 1", 5_000L, "tu")

        val outcome = indexer.syncAudiobooksIncremental(setOf(card), fetchOnlineCovers = false)

        assertEquals(0, outcome.removedBooks)
        assertEquals(1, outcome.unavailableRoots)
        val book = outcome.audiobooks.single()
        assertEquals(1 to 123_000L, book.currentChapterIndex to book.currentPositionMs)
        assertEquals("tu", book.bookmarks.single().note)
    }

    @Test
    fun songsOfACardTakenOutStay() = runBlocking {
        db.upsertMusicTracks(listOf(OfflineTrack(uriString = "$card/document/a.mp3", title = "Utwór", artist = "Ktoś", folderUriString = card, folderName = "Biblioteka")))

        val outcome = indexer.syncMusicIncremental(setOf(card), fetchOnlineCovers = false)

        assertEquals(0, outcome.removed)
        assertEquals(listOf("Utwór"), outcome.folders.flatMap { it.tracks }.map { it.title })
    }

    @Test
    fun booksOfARemovedFolderGo() {
        db.upsertAudiobookPreservingProgress("book:1", "Lalka", "", card, "Biblioteka", "", emptyList())
        db.upsertAudiobookPreservingProgress("book:2", "Faraon", "", card, "Biblioteka", "", emptyList())

        assertEquals(1, db.pruneAudiobooksNotIn(setOf("book:2")))
        assertEquals(setOf("book:2"), db.getAudiobookIds(card))
    }
}
