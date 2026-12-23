package pl.radiodrive.app.data

import androidx.core.database.sqlite.transaction
import android.content.ContentValues
import android.content.Context
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteOpenHelper
import pl.radiodrive.app.model.Audiobook
import pl.radiodrive.app.model.AudiobookBookmark
import pl.radiodrive.app.model.AudiobookChapter
import pl.radiodrive.app.model.OfflineFolder
import pl.radiodrive.app.model.OfflineTrack
import pl.radiodrive.app.util.quietly

data class CachedFileFingerprint(
    val uriString: String,
    val lastModified: Long,
    val fileSize: Long,
    val artworkPath: String
)

class LibraryDatabase(context: Context) : SQLiteOpenHelper(context, DB_NAME, null, DB_VERSION) {

    override fun onConfigure(db: SQLiteDatabase) {
        super.onConfigure(db)
        quietly { db.enableWriteAheadLogging() }
    }

    override fun onCreate(db: SQLiteDatabase) {
        db.execSQL(
            """
            CREATE TABLE music_tracks (
                uri_string TEXT PRIMARY KEY,
                folder_uri TEXT NOT NULL,
                folder_name TEXT NOT NULL,
                sub_folder_name TEXT NOT NULL DEFAULT '',
                title TEXT NOT NULL,
                artist TEXT NOT NULL,
                album TEXT NOT NULL DEFAULT '',
                track_number INTEGER NOT NULL DEFAULT 0,
                duration_ms INTEGER NOT NULL DEFAULT 0,
                file_name TEXT NOT NULL DEFAULT '',
                artwork_path TEXT NOT NULL DEFAULT '',
                last_modified INTEGER NOT NULL DEFAULT 0,
                file_size INTEGER NOT NULL DEFAULT 0
            )
            """.trimIndent()
        )
        db.execSQL("CREATE INDEX idx_music_folder ON music_tracks(folder_uri)")

        db.execSQL(
            """
            CREATE TABLE audiobooks (
                id TEXT PRIMARY KEY,
                title TEXT NOT NULL,
                author TEXT NOT NULL,
                root_folder_uri TEXT NOT NULL,
                root_folder_name TEXT NOT NULL,
                artwork_path TEXT NOT NULL DEFAULT '',
                current_chapter_index INTEGER NOT NULL DEFAULT 0,
                current_position_ms INTEGER NOT NULL DEFAULT 0,
                playback_speed REAL NOT NULL DEFAULT 1.0,
                is_completed INTEGER NOT NULL DEFAULT 0,
                skip_silence INTEGER NOT NULL DEFAULT 0,
                loudness_gain_db INTEGER NOT NULL DEFAULT 0,
                custom_meta INTEGER NOT NULL DEFAULT 0,
                last_played_at_ms INTEGER NOT NULL DEFAULT 0
            )
            """.trimIndent()
        )

        db.execSQL(
            """
            CREATE TABLE audiobook_chapters (
                uri_string TEXT PRIMARY KEY,
                audiobook_id TEXT NOT NULL,
                title TEXT NOT NULL,
                chapter_index INTEGER NOT NULL,
                duration_ms INTEGER NOT NULL DEFAULT 0,
                last_modified INTEGER NOT NULL DEFAULT 0,
                file_size INTEGER NOT NULL DEFAULT 0
            )
            """.trimIndent()
        )
        db.execSQL("CREATE INDEX idx_chapters_book ON audiobook_chapters(audiobook_id)")

        db.execSQL(
            """
            CREATE TABLE audiobook_bookmarks (
                id INTEGER PRIMARY KEY AUTOINCREMENT,
                audiobook_id TEXT NOT NULL,
                chapter_index INTEGER NOT NULL,
                chapter_title TEXT NOT NULL,
                position_ms INTEGER NOT NULL,
                note TEXT NOT NULL DEFAULT '',
                created_at_ms INTEGER NOT NULL
            )
            """.trimIndent()
        )
        db.execSQL("CREATE INDEX idx_bookmarks_book ON audiobook_bookmarks(audiobook_id)")

        db.execSQL(
            """
            CREATE TABLE hidden_library_items (
                item_key TEXT PRIMARY KEY,
                item_type TEXT NOT NULL
            )
            """.trimIndent()
        )
    }

    override fun onUpgrade(db: SQLiteDatabase, oldVersion: Int, newVersion: Int) {
        if (oldVersion < 2) {
            quietly { db.execSQL("ALTER TABLE audiobooks ADD COLUMN is_completed INTEGER NOT NULL DEFAULT 0") }
            quietly { db.execSQL("ALTER TABLE audiobooks ADD COLUMN skip_silence INTEGER NOT NULL DEFAULT 0") }
            quietly { db.execSQL("ALTER TABLE audiobooks ADD COLUMN loudness_gain_db INTEGER NOT NULL DEFAULT 0") }
            quietly { db.execSQL("ALTER TABLE audiobooks ADD COLUMN custom_meta INTEGER NOT NULL DEFAULT 0") }
        }
        if (oldVersion < 3) {
            quietly {
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS hidden_library_items (
                        item_key TEXT PRIMARY KEY,
                        item_type TEXT NOT NULL
                    )
                    """.trimIndent()
                )
            }
        }
    }

    // ==================== MUSIC CACHE ====================

    fun getCachedMusicFolderUris(): Set<String> {
        val result = mutableSetOf<String>()
        readableDatabase.rawQuery("SELECT DISTINCT folder_uri FROM music_tracks", null).use { c ->
            while (c.moveToNext()) {
                val uri = c.getString(0)
                if (!uri.isNullOrBlank()) result.add(uri)
            }
        }
        return result
    }

    fun getMusicFingerprintsByFolder(folderUri: String): Map<String, CachedFileFingerprint> {
        val map = mutableMapOf<String, CachedFileFingerprint>()
        readableDatabase.rawQuery(
            "SELECT uri_string, last_modified, file_size, artwork_path FROM music_tracks WHERE folder_uri = ?",
            arrayOf(folderUri)
        ).use { c ->
            while (c.moveToNext()) {
                val uri = c.getString(0)
                map[uri] = CachedFileFingerprint(
                    uriString = uri,
                    lastModified = c.getLong(1),
                    fileSize = c.getLong(2),
                    artworkPath = c.getString(3) ?: ""
                )
            }
        }
        return map
    }

    fun upsertMusicTracks(tracks: List<OfflineTrack>) {
        if (tracks.isEmpty()) return
        val db = writableDatabase
        db.transaction {
            for (t in tracks) {
                val cv = ContentValues().apply {
                    put("uri_string", t.uriString)
                    put("folder_uri", t.folderUriString)
                    put("folder_name", t.folderName)
                    put("sub_folder_name", t.subFolderName)
                    put("title", t.title)
                    put("artist", t.artist)
                    put("album", t.album)
                    put("track_number", t.trackNumber)
                    put("duration_ms", t.durationMs)
                    put("file_name", t.fileName)
                    put("artwork_path", t.artworkPath)
                    put("last_modified", t.lastModified)
                    put("file_size", t.fileSize)
                }
                db.insertWithOnConflict("music_tracks", null, cv, SQLiteDatabase.CONFLICT_REPLACE)
            }
        }
    }

    fun updateAlbumArtwork(albumName: String, artworkPath: String) {
        if (albumName.isBlank() || artworkPath.isBlank()) return
        val cv = ContentValues().apply { put("artwork_path", artworkPath) }
        writableDatabase.update(
            "music_tracks",
            cv,
            "LOWER(album) = LOWER(?) AND (artwork_path IS NULL OR artwork_path = '')",
            arrayOf(albumName)
        )
    }

    fun updateTracksArtworkByUris(uris: Collection<String>, artworkPath: String) {
        if (uris.isEmpty()) return
        val db = writableDatabase
        db.transaction {
            val cv = ContentValues().apply { put("artwork_path", artworkPath) }
            for (uri in uris) {
                db.update("music_tracks", cv, "uri_string = ?", arrayOf(uri))
            }
        }
    }

    fun clearAllMusicArtwork(): Int {
        val cv = ContentValues().apply {
            put("artwork_path", "")
            put("last_modified", 0L)
        }
        return writableDatabase.update("music_tracks", cv, null, null)
    }

    fun deleteMusicTracksByUris(uris: Collection<String>) {
        if (uris.isEmpty()) return
        val db = writableDatabase
        db.transaction {
            for (uri in uris) {
                db.delete("music_tracks", "uri_string = ?", arrayOf(uri))
            }
        }
    }

    fun deleteMusicTracksOutsideFolders(activeFolderUris: Set<String>): Int {
        val db = writableDatabase
        if (activeFolderUris.isEmpty()) {
            return db.delete("music_tracks", null, null)
        }
        val placeholders = activeFolderUris.joinToString(",") { "?" }
        return db.delete(
            "music_tracks",
            "folder_uri NOT IN ($placeholders)",
            activeFolderUris.toTypedArray()
        )
    }

    fun loadMusicFolders(activeFolderUris: Set<String>): List<OfflineFolder> {
        if (activeFolderUris.isEmpty()) return emptyList()
        val tracksByFolder = linkedMapOf<String, MutableList<OfflineTrack>>()
        val folderNames = mutableMapOf<String, String>()

        readableDatabase.rawQuery(
            """
            SELECT uri_string, folder_uri, folder_name, sub_folder_name, title, artist, album,
                   track_number, duration_ms, file_name, artwork_path, last_modified, file_size
            FROM music_tracks
            ORDER BY LOWER(folder_name), LOWER(sub_folder_name),
                     CASE WHEN track_number > 0 THEN track_number ELSE 999999 END,
                     LOWER(title)
            """.trimIndent(),
            null
        ).use { c ->
            while (c.moveToNext()) {
                val folderUri = c.getString(1)
                if (folderUri !in activeFolderUris) continue
                val folderName = c.getString(2)
                folderNames[folderUri] = folderName
                val track = OfflineTrack(
                    uriString = c.getString(0),
                    folderUriString = folderUri,
                    folderName = folderName,
                    subFolderName = c.getString(3) ?: "",
                    title = c.getString(4),
                    artist = c.getString(5),
                    album = c.getString(6) ?: "",
                    trackNumber = c.getInt(7),
                    durationMs = c.getLong(8),
                    fileName = c.getString(9) ?: "",
                    artworkPath = c.getString(10) ?: "",
                    lastModified = c.getLong(11),
                    fileSize = c.getLong(12)
                )
                tracksByFolder.getOrPut(folderUri) { mutableListOf() }.add(track)
            }
        }

        return tracksByFolder.map { (uri, tracks) ->
            OfflineFolder(
                uriString = uri,
                displayName = folderNames[uri] ?: "Folder",
                tracks = tracks,
                artworkPath = tracks.firstOrNull { it.artworkPath.isNotBlank() }?.artworkPath ?: ""
            )
        }.sortedBy { it.displayName.lowercase() }
    }

    // ==================== AUDIOBOOKS CACHE ====================

    fun getCachedAudiobookRootUris(): Set<String> {
        val result = mutableSetOf<String>()
        readableDatabase.rawQuery("SELECT DISTINCT root_folder_uri FROM audiobooks", null).use { c ->
            while (c.moveToNext()) {
                val uri = c.getString(0)
                if (!uri.isNullOrBlank()) result.add(uri)
            }
        }
        return result
    }

    fun getAudiobookChaptersMap(audiobookId: String): Map<String, AudiobookChapter> {
        val map = mutableMapOf<String, AudiobookChapter>()
        readableDatabase.rawQuery(
            """
            SELECT uri_string, title, chapter_index, duration_ms, last_modified, file_size
            FROM audiobook_chapters WHERE audiobook_id = ?
            """.trimIndent(),
            arrayOf(audiobookId)
        ).use { c ->
            while (c.moveToNext()) {
                val uri = c.getString(0)
                map[uri] = AudiobookChapter(
                    uriString = uri,
                    audiobookId = audiobookId,
                    title = c.getString(1),
                    chapterIndex = c.getInt(2),
                    durationMs = c.getLong(3),
                    lastModified = c.getLong(4),
                    fileSize = c.getLong(5)
                )
            }
        }
        return map
    }

    fun deleteAudiobooksOutsideRoots(activeRootUris: Set<String>): Int {
        val db = writableDatabase
        db.beginTransaction()
        var removed = 0
        try {
            if (activeRootUris.isEmpty()) {
                removed = db.delete("audiobooks", null, null)
                db.delete("audiobook_chapters", null, null)
                db.delete("audiobook_bookmarks", null, null)
            } else {
                val placeholders = activeRootUris.joinToString(",") { "?" }
                val args = activeRootUris.toTypedArray()
                val orphanIds = mutableListOf<String>()
                db.rawQuery("SELECT id FROM audiobooks WHERE root_folder_uri NOT IN ($placeholders)", args).use { c ->
                    while (c.moveToNext()) orphanIds.add(c.getString(0))
                }
                if (orphanIds.isNotEmpty()) {
                    val idPlaceholders = orphanIds.joinToString(",") { "?" }
                    val idArgs = orphanIds.toTypedArray()
                    removed = db.delete("audiobooks", "id IN ($idPlaceholders)", idArgs)
                    db.delete("audiobook_chapters", "audiobook_id IN ($idPlaceholders)", idArgs)
                    db.delete("audiobook_bookmarks", "audiobook_id IN ($idPlaceholders)", idArgs)
                }
            }
            db.setTransactionSuccessful()
        } finally {
            db.endTransaction()
        }
        return removed
    }

    fun getAudiobookChapterFingerprints(audiobookId: String): Map<String, CachedFileFingerprint> {
        val map = mutableMapOf<String, CachedFileFingerprint>()
        readableDatabase.rawQuery(
            "SELECT uri_string, last_modified, file_size FROM audiobook_chapters WHERE audiobook_id = ?",
            arrayOf(audiobookId)
        ).use { c ->
            while (c.moveToNext()) {
                // Chapters embedded in one file share that file's fingerprint (virtual URIs carry a suffix)
                val uri = EmbeddedChapters.fileUriOf(c.getString(0))
                map[uri] = CachedFileFingerprint(uri, c.getLong(1), c.getLong(2), "")
            }
        }
        return map
    }

    fun getExistingAudiobookArtwork(audiobookId: String): String {
        readableDatabase.rawQuery(
            "SELECT artwork_path FROM audiobooks WHERE id = ?",
            arrayOf(audiobookId)
        ).use { c ->
            if (c.moveToFirst()) return c.getString(0) ?: ""
        }
        return ""
    }

    fun upsertAudiobookPreservingProgress(
        id: String,
        title: String,
        author: String,
        rootFolderUri: String,
        rootFolderName: String,
        artworkPath: String,
        chapters: List<AudiobookChapter>
    ) {
        val db = writableDatabase
        db.transaction {
            var existingChapterIdx = 0
            var existingPosMs = 0L
            var existingSpeed = 1.0f
            var existingCompleted = 0
            var existingSkipSilence = 0
            var existingGainDb = 0
            var existingCustomMeta = 0
            var existingTitle = title
            var existingAuthor = author
            var existingLastPlayed = 0L
            var existingArtwork = ""

            db.rawQuery(
                """
                SELECT current_chapter_index, current_position_ms, playback_speed, last_played_at_ms,
                       artwork_path, is_completed, skip_silence, loudness_gain_db, custom_meta, title, author
                FROM audiobooks WHERE id = ?
                """.trimIndent(),
                arrayOf(id)
            ).use { c ->
                if (c.moveToFirst()) {
                    existingChapterIdx = c.getInt(0)
                    existingPosMs = c.getLong(1)
                    existingSpeed = c.getFloat(2)
                    existingLastPlayed = c.getLong(3)
                    existingArtwork = c.getString(4) ?: ""
                    existingCompleted = c.getInt(5)
                    existingSkipSilence = c.getInt(6)
                    existingGainDb = c.getInt(7)
                    existingCustomMeta = c.getInt(8)
                    if (existingCustomMeta == 1) {
                        existingTitle = c.getString(9) ?: title
                        existingAuthor = c.getString(10) ?: author
                    }
                }
            }

            var safeChapterIdx = if (chapters.isEmpty()) 0 else existingChapterIdx.coerceIn(0, chapters.lastIndex)
            // A single-file book that just gained embedded chapters: its saved position was an offset
            // into the whole file. Move it to the chapter that contains that offset.
            EmbeddedChapters.remapWholeFilePosition(
                clips = chapters.map { it.clipRange },
                chapterIndex = safeChapterIdx,
                positionMs = existingPosMs,
                chapterDurationMs = chapters.getOrNull(safeChapterIdx)?.durationMs ?: 0L
            )?.let { (idx, pos) ->
                safeChapterIdx = idx
                existingPosMs = pos
            }
            val resolvedArtwork = existingArtwork.ifBlank { artworkPath }

            val bookCv = ContentValues().apply {
                put("id", id)
                put("title", existingTitle)
                put("author", existingAuthor)
                put("root_folder_uri", rootFolderUri)
                put("root_folder_name", rootFolderName)
                put("artwork_path", resolvedArtwork)
                put("current_chapter_index", safeChapterIdx)
                put("current_position_ms", existingPosMs)
                put("playback_speed", existingSpeed)
                put("is_completed", existingCompleted)
                put("skip_silence", existingSkipSilence)
                put("loudness_gain_db", existingGainDb)
                put("custom_meta", existingCustomMeta)
                put("last_played_at_ms", existingLastPlayed)
            }
            db.insertWithOnConflict("audiobooks", null, bookCv, SQLiteDatabase.CONFLICT_REPLACE)

            db.delete("audiobook_chapters", "audiobook_id = ?", arrayOf(id))
            for (ch in chapters) {
                val chCv = ContentValues().apply {
                    put("uri_string", ch.uriString)
                    put("audiobook_id", id)
                    put("title", ch.title)
                    put("chapter_index", ch.chapterIndex)
                    put("duration_ms", ch.durationMs)
                    put("last_modified", ch.lastModified)
                    put("file_size", ch.fileSize)
                }
                db.insertWithOnConflict("audiobook_chapters", null, chCv, SQLiteDatabase.CONFLICT_REPLACE)
            }

        }
    }

    /** Divides a book differently; the place in it and the bookmarks stay at the same moment. */
    fun replaceAudiobookChapters(book: Audiobook, chapters: List<AudiobookChapter>) {
        if (chapters.isEmpty()) return
        val (chapter, position) = BookPosition.locate(chapters, BookPosition.whole(book.chapters, book.currentChapterIndex, book.currentPositionMs))
        val db = writableDatabase
        db.transaction {
            update(
                "audiobooks",
                ContentValues().apply {
                    put("current_chapter_index", chapter)
                    put("current_position_ms", position)
                },
                "id = ?", arrayOf(book.id)
            )
            delete("audiobook_chapters", "audiobook_id = ?", arrayOf(book.id))
            chapters.forEachIndexed { i, ch ->
                insertWithOnConflict(
                    "audiobook_chapters", null,
                    ContentValues().apply {
                        put("uri_string", ch.uriString)
                        put("audiobook_id", book.id)
                        put("title", ch.title)
                        put("chapter_index", i)
                        put("duration_ms", ch.durationMs)
                        put("last_modified", ch.lastModified)
                        put("file_size", ch.fileSize)
                    },
                    SQLiteDatabase.CONFLICT_REPLACE
                )
            }
            for (mark in book.bookmarks) {
                val (idx, pos) = BookPosition.locate(chapters, BookPosition.whole(book.chapters, mark.chapterIndex, mark.positionMs))
                update(
                    "audiobook_bookmarks",
                    ContentValues().apply {
                        put("chapter_index", idx)
                        put("chapter_title", chapters[idx].title)
                        put("position_ms", pos)
                    },
                    "id = ?", arrayOf(mark.id.toString())
                )
            }
        }
    }

    fun updateAudiobookArtwork(audiobookId: String, artworkPath: String) {
        val cv = ContentValues().apply { put("artwork_path", artworkPath) }
        writableDatabase.update("audiobooks", cv, "id = ?", arrayOf(audiobookId))
    }

    fun renameAudiobook(audiobookId: String, newTitle: String, newAuthor: String) {
        val cv = ContentValues().apply {
            put("title", newTitle.trim())
            put("author", newAuthor.trim().ifBlank { "Autor nieznany" })
            put("custom_meta", 1)
        }
        writableDatabase.update("audiobooks", cv, "id = ?", arrayOf(audiobookId))
    }

    fun setAudiobookCompleted(audiobookId: String, completed: Boolean) {
        val cv = ContentValues().apply {
            put("is_completed", if (completed) 1 else 0)
            if (!completed) {
                put("current_chapter_index", 0)
                put("current_position_ms", 0L)
            }
        }
        writableDatabase.update("audiobooks", cv, "id = ?", arrayOf(audiobookId))
    }

    /** Only the "finished" flag; the position stays (progress sync). */
    fun updateAudiobookCompletedFlag(audiobookId: String, completed: Boolean) {
        val cv = ContentValues().apply { put("is_completed", if (completed) 1 else 0) }
        writableDatabase.update("audiobooks", cv, "id = ?", arrayOf(audiobookId))
    }

    fun resetAudiobookProgress(audiobookId: String) {
        val cv = ContentValues().apply {
            put("is_completed", 0)
            put("current_chapter_index", 0)
            put("current_position_ms", 0L)
        }
        writableDatabase.update("audiobooks", cv, "id = ?", arrayOf(audiobookId))
    }

    fun updateAudiobookAudioFx(audiobookId: String, skipSilence: Boolean, loudnessGainDb: Int) {
        val cv = ContentValues().apply {
            put("skip_silence", if (skipSilence) 1 else 0)
            put("loudness_gain_db", loudnessGainDb.coerceIn(0, 9))
        }
        writableDatabase.update("audiobooks", cv, "id = ?", arrayOf(audiobookId))
    }

    fun updateAudiobookProgress(
        audiobookId: String,
        chapterIndex: Int,
        positionMs: Long,
        playbackSpeed: Float,
        lastPlayedAtMs: Long = System.currentTimeMillis()
    ) {
        val cv = ContentValues().apply {
            put("current_chapter_index", chapterIndex.coerceAtLeast(0))
            put("current_position_ms", positionMs.coerceAtLeast(0L))
            put("playback_speed", playbackSpeed.coerceIn(0.5f, 3.0f))
            put("last_played_at_ms", lastPlayedAtMs)
        }
        writableDatabase.update("audiobooks", cv, "id = ?", arrayOf(audiobookId))
    }

    fun addAudiobookBookmark(
        audiobookId: String,
        chapterIndex: Int,
        chapterTitle: String,
        positionMs: Long,
        note: String
    ): Long {
        val cv = ContentValues().apply {
            put("audiobook_id", audiobookId)
            put("chapter_index", chapterIndex)
            put("chapter_title", chapterTitle)
            put("position_ms", positionMs.coerceAtLeast(0L))
            put("note", note.trim())
            put("created_at_ms", System.currentTimeMillis())
        }
        return writableDatabase.insert("audiobook_bookmarks", null, cv)
    }

    fun updateAudiobookBookmarkNote(bookmarkId: Long, note: String) {
        val cv = ContentValues().apply { put("note", note.trim()) }
        writableDatabase.update("audiobook_bookmarks", cv, "id = ?", arrayOf(bookmarkId.toString()))
    }

    fun deleteAudiobookBookmark(bookmarkId: Long) {
        writableDatabase.delete("audiobook_bookmarks", "id = ?", arrayOf(bookmarkId.toString()))
    }

    fun deleteAudiobookById(audiobookId: String) {
        val db = writableDatabase
        db.transaction {
            db.delete("audiobooks", "id = ?", arrayOf(audiobookId))
            db.delete("audiobook_chapters", "audiobook_id = ?", arrayOf(audiobookId))
            db.delete("audiobook_bookmarks", "audiobook_id = ?", arrayOf(audiobookId))
        }
    }

    // ==================== LIBRARY-ONLY HIDDEN ITEMS ====================

    fun addHiddenItems(keys: Collection<String>, itemType: String) {
        if (keys.isEmpty()) return
        val db = writableDatabase
        db.transaction {
            for (key in keys) {
                val cv = ContentValues().apply {
                    put("item_key", key)
                    put("item_type", itemType)
                }
                db.insertWithOnConflict("hidden_library_items", null, cv, SQLiteDatabase.CONFLICT_REPLACE)
            }
        }
    }

    fun getHiddenKeys(itemType: String): Set<String> {
        val out = mutableSetOf<String>()
        readableDatabase.rawQuery(
            "SELECT item_key FROM hidden_library_items WHERE item_type = ?",
            arrayOf(itemType)
        ).use { c ->
            while (c.moveToNext()) {
                val k = c.getString(0)
                if (!k.isNullOrBlank()) out.add(k)
            }
        }
        return out
    }

    fun getHiddenCount(): Int {
        readableDatabase.rawQuery("SELECT COUNT(*) FROM hidden_library_items", null).use { c ->
            return if (c.moveToFirst()) c.getInt(0) else 0
        }
    }

    fun clearAllHiddenItems(): Int {
        return writableDatabase.delete("hidden_library_items", null, null)
    }

    fun getAudiobookIds(rootFolderUri: String): Set<String> {
        val ids = mutableSetOf<String>()
        readableDatabase.rawQuery("SELECT id FROM audiobooks WHERE root_folder_uri = ?", arrayOf(rootFolderUri)).use { c ->
            while (c.moveToNext()) ids += c.getString(0)
        }
        return ids
    }

    fun pruneAudiobooksNotIn(validBookIds: Set<String>): Int {
        val gone = mutableListOf<String>()
        readableDatabase.rawQuery("SELECT id FROM audiobooks", null).use { c ->
            while (c.moveToNext()) c.getString(0).let { if (it !in validBookIds) gone += it }
        }
        // one by one: a query takes only so many arguments
        writableDatabase.transaction {
            gone.forEach { id ->
                delete("audiobooks", "id = ?", arrayOf(id))
                delete("audiobook_chapters", "audiobook_id = ?", arrayOf(id))
                delete("audiobook_bookmarks", "audiobook_id = ?", arrayOf(id))
            }
        }
        return gone.size
    }

    fun loadAudiobooks(activeRootUris: Set<String>): List<Audiobook> {
        if (activeRootUris.isEmpty()) return emptyList()

        val chaptersByBook = mutableMapOf<String, MutableList<AudiobookChapter>>()
        readableDatabase.rawQuery(
            """
            SELECT uri_string, audiobook_id, title, chapter_index, duration_ms, last_modified, file_size
            FROM audiobook_chapters
            ORDER BY audiobook_id, chapter_index ASC
            """.trimIndent(),
            null
        ).use { c ->
            while (c.moveToNext()) {
                val bookId = c.getString(1)
                chaptersByBook.getOrPut(bookId) { mutableListOf() }.add(
                    AudiobookChapter(
                        uriString = c.getString(0),
                        audiobookId = bookId,
                        title = c.getString(2),
                        chapterIndex = c.getInt(3),
                        durationMs = c.getLong(4),
                        lastModified = c.getLong(5),
                        fileSize = c.getLong(6)
                    )
                )
            }
        }

        val bookmarksByBook = mutableMapOf<String, MutableList<AudiobookBookmark>>()
        readableDatabase.rawQuery(
            """
            SELECT id, audiobook_id, chapter_index, chapter_title, position_ms, note, created_at_ms
            FROM audiobook_bookmarks
            ORDER BY chapter_index ASC, position_ms ASC
            """.trimIndent(),
            null
        ).use { c ->
            while (c.moveToNext()) {
                val bookId = c.getString(1)
                bookmarksByBook.getOrPut(bookId) { mutableListOf() }.add(
                    AudiobookBookmark(
                        id = c.getLong(0),
                        audiobookId = bookId,
                        chapterIndex = c.getInt(2),
                        chapterTitle = c.getString(3),
                        positionMs = c.getLong(4),
                        note = c.getString(5) ?: "",
                        createdAtMs = c.getLong(6)
                    )
                )
            }
        }

        val books = mutableListOf<Audiobook>()
        readableDatabase.rawQuery(
            """
            SELECT id, title, author, root_folder_uri, root_folder_name, artwork_path,
                   current_chapter_index, current_position_ms, playback_speed, last_played_at_ms,
                   is_completed, skip_silence, loudness_gain_db
            FROM audiobooks
            ORDER BY is_completed ASC, last_played_at_ms DESC, LOWER(title) ASC
            """.trimIndent(),
            null
        ).use { c ->
            while (c.moveToNext()) {
                val rootUri = c.getString(3)
                if (rootUri !in activeRootUris) continue
                val id = c.getString(0)
                val chapters = chaptersByBook[id].orEmpty()
                if (chapters.isEmpty()) continue
                books.add(
                    Audiobook(
                        id = id,
                        title = c.getString(1),
                        author = c.getString(2),
                        rootFolderUri = rootUri,
                        rootFolderName = c.getString(4),
                        artworkPath = c.getString(5) ?: "",
                        chapters = chapters,
                        currentChapterIndex = c.getInt(6).coerceIn(0, chapters.lastIndex),
                        currentPositionMs = c.getLong(7).coerceAtLeast(0L),
                        playbackSpeed = c.getFloat(8).coerceIn(0.5f, 3.0f),
                        lastPlayedAtMs = c.getLong(9),
                        isCompleted = c.getInt(10) == 1,
                        skipSilence = c.getInt(11) == 1,
                        loudnessGainDb = c.getInt(12).coerceIn(0, 9),
                        bookmarks = bookmarksByBook[id].orEmpty()
                    )
                )
            }
        }
        return books
    }

    fun getAllReferencedArtworkPaths(): Set<String> {
        val paths = mutableSetOf<String>()
        readableDatabase.rawQuery("SELECT DISTINCT artwork_path FROM music_tracks WHERE artwork_path != ''", null).use { c ->
            while (c.moveToNext()) paths.add(c.getString(0))
        }
        readableDatabase.rawQuery("SELECT DISTINCT artwork_path FROM audiobooks WHERE artwork_path != ''", null).use { c ->
            while (c.moveToNext()) paths.add(c.getString(0))
        }
        return paths
    }

    companion object {
        const val HIDDEN_TYPE_TRACK = "track"
        const val HIDDEN_TYPE_BOOK = "book"
        private const val DB_NAME = "radiodrive_library_cache.db"
        private const val DB_VERSION = 3
    }
}
