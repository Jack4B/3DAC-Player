package pl.radiodrive.app.data

import android.content.Context
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.provider.DocumentsContract
import androidx.core.net.toUri
import androidx.documentfile.provider.DocumentFile
import java.io.File
import java.io.FileInputStream
import java.nio.ByteBuffer
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import pl.radiodrive.app.model.Audiobook
import pl.radiodrive.app.model.AudiobookChapter
import pl.radiodrive.app.model.OfflineFolder
import pl.radiodrive.app.model.OfflineTrack
import pl.radiodrive.app.util.quietly

data class SafChildEntry(
    val documentId: String,
    val uriString: String,
    val displayName: String,
    val mimeType: String,
    val lastModified: Long,
    val fileSize: Long
) {
    val isDirectory: Boolean get() = mimeType == DocumentsContract.Document.MIME_TYPE_DIR
}

data class DiscoveredAudioFile(
    val uriString: String,
    val fileName: String,
    val lastModified: Long,
    val fileSize: Long,
    val rootUri: String,
    val rootName: String,
    val subFolderName: String,
    val folderCoverPath: String = ""
)

data class IncrementalDiffResult(
    val toIndex: List<DiscoveredAudioFile>,
    val toRemoveUris: Set<String>,
    val unchangedCount: Int
)

data class MusicSyncOutcome(
    val folders: List<OfflineFolder>,
    val addedOrUpdated: Int,
    val removed: Int,
    val unchanged: Int,
    /** Folders that could not be read now; what is known of them stays. */
    val unavailableRoots: Int = 0
)

data class AudiobookSyncOutcome(
    val audiobooks: List<Audiobook>,
    val addedOrUpdatedBooks: Int,
    val removedBooks: Int,
    /** Folders that could not be read now; their books stay, with the place in them. */
    val unavailableRoots: Int = 0
)

/**
 * High-speed incremental library indexer backed by SQLite (LibraryDatabase) and disk artwork cache.
 * - Uses batched single-query DocumentsContract projections (1 Binder IPC per directory instead of ~7 per file).
 * - Reuses unchanged SQLite entries for both music tracks and individual audiobook chapters.
 * - Detects folder artwork in the same directory pass with zero extra SAF queries.
 * - Persists negative online cover misses across app restarts so startup/refresh never stalls on repeated HTTP lookups.
 */
class IncrementalLibraryIndexer(
    private val context: Context,
    private val database: LibraryDatabase,
    private val artworkCache: ArtworkCacheManager
) {

    private val audioExtensions = setOf(
        "mp3", "flac", "m4a", "aac", "ogg", "opus", "wav", "wma", "m4b"
    )

    suspend fun loadCachedMusic(activeFolderUris: Set<String>): List<OfflineFolder> =
        withContext(Dispatchers.IO) {
            database.loadMusicFolders(activeFolderUris)
        }

    suspend fun loadCachedAudiobooks(activeRootUris: Set<String>): List<Audiobook> =
        withContext(Dispatchers.IO) {
            database.loadAudiobooks(activeRootUris)
        }

    suspend fun getCachedMusicFolderUris(): Set<String> = withContext(Dispatchers.IO) {
        database.getCachedMusicFolderUris()
    }

    suspend fun getCachedAudiobookRootUris(): Set<String> = withContext(Dispatchers.IO) {
        database.getCachedAudiobookRootUris()
    }

    suspend fun pruneRemovedMusicFolders(activeFolderUris: Set<String>): Int = withContext(Dispatchers.IO) {
        val removed = database.deleteMusicTracksOutsideFolders(activeFolderUris)
        if (removed > 0) {
            artworkCache.pruneOrphanArtwork(database.getAllReferencedArtworkPaths())
        }
        removed
    }

    suspend fun pruneRemovedAudiobookRoots(activeRootUris: Set<String>): Int = withContext(Dispatchers.IO) {
        val removed = database.deleteAudiobooksOutsideRoots(activeRootUris)
        if (removed > 0) {
            artworkCache.pruneOrphanArtwork(database.getAllReferencedArtworkPaths())
        }
        removed
    }

    suspend fun syncMusicIncremental(
        activeFolderUris: Set<String>,
        fetchOnlineCovers: Boolean
    ): MusicSyncOutcome = withContext(Dispatchers.IO) {
        var totalAddedOrUpdated = 0
        var totalRemoved = database.deleteMusicTracksOutsideFolders(activeFolderUris)
        var totalUnchanged = 0
        val unavailable = mutableSetOf<String>()

        val tagSemaphore = Semaphore(permits = 6)
        val hiddenTrackUris = database.getHiddenKeys(LibraryDatabase.HIDDEN_TYPE_TRACK)

        for (rootUriStr in activeFolderUris) {
            val rootUri = rootUriStr.toUri()
            val rootInfo = resolveTreeRootInfo(rootUri)
            if (rootInfo == null) {
                // a card taken out or a folder not mounted yet: its songs wait for it
                totalUnchanged += database.getMusicFingerprintsByFolder(rootUriStr).size
                unavailable += rootUriStr
                continue
            }

            val (rootDocId, rootName) = rootInfo
            val discovered = mutableListOf<DiscoveredAudioFile>()
            val scan = FolderScan()
            collectMusicFilesFast(
                scan = scan,
                treeUri = rootUri,
                dirDocId = rootDocId,
                dirUriString = DocumentsContract.buildDocumentUriUsingTree(rootUri, rootDocId).toString(),
                rootUri = rootUriStr,
                rootName = rootName,
                currentSubFolder = "",
                inheritedCoverPath = "",
                depth = 0,
                maxDepth = 5,
                out = discovered
            )

            val visibleDiscovered = if (hiddenTrackUris.isEmpty()) discovered
            else discovered.filter { it.uriString !in hiddenTrackUris }
            val cachedMap = database.getMusicFingerprintsByFolder(rootUriStr)
            val diff = computeIncrementalDiff(visibleDiscovered, cachedMap)
            totalUnchanged += diff.unchangedCount

            if (!scan.complete) {
                // some of it could not be read: what was not found may well be there
                totalUnchanged += diff.toRemoveUris.size
                unavailable += rootUriStr
            } else if (diff.toRemoveUris.isNotEmpty()) {
                database.deleteMusicTracksByUris(diff.toRemoveUris)
                totalRemoved += diff.toRemoveUris.size
            }

            if (diff.toIndex.isNotEmpty()) {
                val parsedTracks = coroutineScope {
                    diff.toIndex.map { file ->
                        async(Dispatchers.IO) {
                            tagSemaphore.withPermit {
                                extractMusicTrackMetadata(file)
                            }
                        }
                    }.awaitAll()
                }
                database.upsertMusicTracks(parsedTracks)
                totalAddedOrUpdated += parsedTracks.size
            }
        }

        // Parallel online album cover enrichment for albums missing embedded/folder art
        if (fetchOnlineCovers) {
            val currentFolders = database.loadMusicFolders(activeFolderUris)
            val tracksByAlbum = currentFolders
                .flatMap { it.tracks }
                .filter { it.album.isNotBlank() }
                .groupBy { it.album.trim().lowercase() }

            val albumsMissingArt = tracksByAlbum.values
                .filter { albumTracks -> albumTracks.all { it.artworkPath.isBlank() } }
                .take(25)

            if (albumsMissingArt.isNotEmpty()) {
                val netSemaphore = Semaphore(permits = 4)
                coroutineScope {
                    albumsMissingArt.map { albumTracks ->
                        async(Dispatchers.IO) {
                            netSemaphore.withPermit {
                                val sample = albumTracks.first()
                                val distinctArtists = albumTracks
                                    .map { it.artist.trim().lowercase() }
                                    .filter { it.isNotBlank() && it != "nieznany wykonawca" }
                                    .distinct()
                                    .size
                                val isCompilation = distinctArtists >= 3 ||
                                    sample.artist.contains("various", ignoreCase = true) ||
                                    sample.artist.contains("różni", ignoreCase = true)
                                val onlinePath = artworkCache.fetchOnlineAlbumCover(
                                    artist = sample.artist,
                                    album = sample.album,
                                    isCompilation = isCompilation
                                )
                                if (onlinePath.isNotBlank()) {
                                    database.updateAlbumArtwork(sample.album, onlinePath)
                                }
                            }
                        }
                    }.awaitAll()
                }
            }
        }

        if (totalRemoved > 0) {
            artworkCache.pruneOrphanArtwork(database.getAllReferencedArtworkPaths())
        }

        MusicSyncOutcome(
            folders = database.loadMusicFolders(activeFolderUris),
            addedOrUpdated = totalAddedOrUpdated,
            removed = totalRemoved,
            unchanged = totalUnchanged,
            unavailableRoots = unavailable.size
        )
    }

    suspend fun syncAudiobooksIncremental(
        activeRootUris: Set<String>,
        fetchOnlineCovers: Boolean
    ): AudiobookSyncOutcome = withContext(Dispatchers.IO) {
        val validBookIds = mutableSetOf<String>()
        val unavailable = mutableSetOf<String>()
        var updatedBooks = 0
        val tagSemaphore = Semaphore(permits = 6)
        val bookSemaphore = Semaphore(permits = 4)
        val hiddenBookIds = database.getHiddenKeys(LibraryDatabase.HIDDEN_TYPE_BOOK)

        data class BookSyncJob(
            val bookId: String,
            val fallbackTitle: String,
            val rootUriStr: String,
            val rootName: String,
            val folderCover: String,
            val files: List<DiscoveredAudioFile>
        )

        val jobs = mutableListOf<BookSyncJob>()

        for (rootUriStr in activeRootUris) {
            val rootUri = rootUriStr.toUri()
            val rootInfo = resolveTreeRootInfo(rootUri)
            val rootScan = FolderScan()
            val children = if (rootInfo == null) emptyList() else listDirectoryChildrenFast(rootUri, rootInfo.first, rootScan)
            if (rootInfo == null || !rootScan.complete) {
                // a card taken out or a folder not mounted yet: its books wait for it, with the place in them
                validBookIds += database.getAudiobookIds(rootUriStr)
                unavailable += rootUriStr
                continue
            }
            val (rootDocId, rootName) = rootInfo
            val rootDocUriStr = DocumentsContract.buildDocumentUriUsingTree(rootUri, rootDocId).toString()

            // Strategy (like Voice Audiobook Player):
            // 1) Each subdirectory containing audio files is treated as a multi-chapter Audiobook.
            // 2) Loose audio files directly inside root are either single-file books (.m4b / single file)
            //    or grouped as one book named after rootFolder if multiple chapters sit directly in root.
            val subDirs = children.filter { it.isDirectory && !it.displayName.startsWith(".") }
            val rootAudioFiles = children.filter { !it.isDirectory && !it.displayName.startsWith(".") && isAudioFile(it.displayName, it.mimeType) }

            for (bookDir in subDirs) {
                val bookName = bookDir.displayName
                val bookFiles = mutableListOf<DiscoveredAudioFile>()
                val bookId = "book:${bookDir.uriString}"
                val scan = FolderScan()
                val dirChildren = listDirectoryChildrenFast(rootUri, bookDir.documentId, scan)
                val folderCover = resolveAndCacheDirCover(dirChildren, "book_dir_${bookDir.uriString}")
                collectFlatBookFilesFromListing(
                    scan = scan,
                    treeUri = rootUri,
                    children = dirChildren,
                    rootUri = rootUriStr,
                    rootName = rootName,
                    bookSubFolder = bookName,
                    folderCover = folderCover,
                    depth = 0,
                    maxDepth = 3,
                    out = bookFiles
                )
                if (bookId in hiddenBookIds) continue
                if (!scan.complete) {
                    // read only in part: the book stays as it was
                    validBookIds.add(bookId)
                    unavailable += rootUriStr
                    continue
                }
                if (bookFiles.isEmpty()) continue
                validBookIds.add(bookId)
                jobs.add(
                    BookSyncJob(
                        bookId = bookId,
                        fallbackTitle = bookName,
                        rootUriStr = rootUriStr,
                        rootName = rootName,
                        folderCover = folderCover,
                        files = bookFiles
                    )
                )
            }

            if (rootAudioFiles.isNotEmpty()) {
                val folderCover = resolveAndCacheDirCover(children, "book_root_$rootDocUriStr")
                val allM4bOrSingle = rootAudioFiles.all {
                    it.displayName.lowercase().endsWith(".m4b")
                } || (subDirs.isNotEmpty() && rootAudioFiles.size <= 3)

                if (allM4bOrSingle) {
                    for (singleFile in rootAudioFiles) {
                        val bookId = "book_file:${singleFile.uriString}"
                        if (bookId in hiddenBookIds) continue
                        validBookIds.add(bookId)
                        val discovered = listOf(
                            DiscoveredAudioFile(
                                uriString = singleFile.uriString,
                                fileName = singleFile.displayName,
                                lastModified = singleFile.lastModified,
                                fileSize = singleFile.fileSize,
                                rootUri = rootUriStr,
                                rootName = rootName,
                                subFolderName = "",
                                folderCoverPath = folderCover
                            )
                        )
                        jobs.add(
                            BookSyncJob(
                                bookId = bookId,
                                fallbackTitle = singleFile.displayName.substringBeforeLast('.'),
                                rootUriStr = rootUriStr,
                                rootName = rootName,
                                folderCover = folderCover,
                                files = discovered
                            )
                        )
                    }
                } else {
                    val bookId = "book_root:$rootUriStr"
                    if (bookId !in hiddenBookIds) {
                        validBookIds.add(bookId)
                        val discovered = rootAudioFiles.map { f ->
                            DiscoveredAudioFile(
                                uriString = f.uriString,
                                fileName = f.displayName,
                                lastModified = f.lastModified,
                                fileSize = f.fileSize,
                                rootUri = rootUriStr,
                                rootName = rootName,
                                subFolderName = "",
                                folderCoverPath = folderCover
                            )
                        }
                        jobs.add(
                            BookSyncJob(
                                bookId = bookId,
                                fallbackTitle = rootName,
                                rootUriStr = rootUriStr,
                                rootName = rootName,
                                folderCover = folderCover,
                                files = discovered
                            )
                        )
                    }
                }
            }
        }

        if (jobs.isNotEmpty()) {
            val changedFlags = coroutineScope {
                jobs.map { job ->
                    async(Dispatchers.IO) {
                        bookSemaphore.withPermit {
                            syncSingleAudiobook(
                                bookId = job.bookId,
                                fallbackTitle = job.fallbackTitle,
                                rootUriStr = job.rootUriStr,
                                rootName = job.rootName,
                                folderCover = job.folderCover,
                                files = job.files,
                                fetchOnlineCovers = fetchOnlineCovers,
                                semaphore = tagSemaphore
                            )
                        }
                    }
                }.awaitAll()
            }
            updatedBooks = changedFlags.count { it }
        }

        val removedBooks = database.pruneAudiobooksNotIn(validBookIds)
        if (removedBooks > 0) {
            artworkCache.pruneOrphanArtwork(database.getAllReferencedArtworkPaths())
        }

        AudiobookSyncOutcome(
            audiobooks = database.loadAudiobooks(activeRootUris),
            addedOrUpdatedBooks = updatedBooks,
            removedBooks = removedBooks,
            unavailableRoots = unavailable.size
        )
    }

    private suspend fun syncSingleAudiobook(
        bookId: String,
        fallbackTitle: String,
        rootUriStr: String,
        rootName: String,
        folderCover: String,
        files: List<DiscoveredAudioFile>,
        fetchOnlineCovers: Boolean,
        semaphore: Semaphore
    ): Boolean {
        val sortedFiles = files.sortedWith(naturalFileNameComparator)
        val cachedChapters = database.getAudiobookChapterFingerprints(bookId)
        val diff = computeIncrementalDiff(sortedFiles, cachedChapters)
        val existingArtwork = database.getExistingAudiobookArtwork(bookId)
        val artworkStillExists = existingArtwork.isNotBlank() && File(existingArtwork).exists()

        if (diff.toIndex.isEmpty() && diff.toRemoveUris.isEmpty()) {
            // Chapters completely unchanged! Only try online cover enrichment if still missing artwork.
            if (!artworkStillExists) {
                var resolved = folderCover
                if (resolved.isBlank() && fetchOnlineCovers) {
                    val nameSplit = fallbackTitle.split(" - ", limit = 2)
                    val guessAuthor = if (nameSplit.size == 2) nameSplit[0].trim() else ""
                    val guessTitle = if (nameSplit.size == 2) nameSplit[1].trim() else fallbackTitle
                    resolved = artworkCache.fetchOnlineAudiobookCover(guessAuthor, guessTitle)
                }
                if (resolved.isNotBlank()) {
                    database.updateAudiobookArtwork(bookId, resolved)
                    return true
                }
            }
            return false // Zero MediaMetadataRetriever calls!
        }

        var bookTitle = fallbackTitle
        var bookAuthor = ""
        var resolvedCover = if (artworkStillExists) existingArtwork else folderCover

        // Parse folder name "Author - Title" if applicable
        val nameSplit = fallbackTitle.split(" - ", limit = 2)
        if (nameSplit.size == 2) {
            bookAuthor = nameSplit[0].trim()
            bookTitle = nameSplit[1].trim()
        }

        // Reuse unchanged chapters from SQLite so adding/removing 1 chapter never re-reads all 100 chapters!
        val cachedChapterRows = database.getAudiobookChaptersMap(bookId)
        val toIndexUris = diff.toIndex.mapTo(HashSet()) { it.uriString }

        val cachedRowsByFile = cachedChapterRows.values
            .groupBy { it.fileUri }
            .mapValues { (_, rows) -> rows.sortedBy { it.chapterIndex } }

        val chapters = coroutineScope {
            sortedFiles.mapIndexed { idx, file ->
                async(Dispatchers.IO) {
                    val reused = cachedRowsByFile[file.uriString]
                    val mustExtractForCover = (idx == 0 && resolvedCover.isBlank())
                    if (!reused.isNullOrEmpty() && file.uriString !in toIndexUris && !mustExtractForCover) {
                        // One-off upgrade: a single-file book indexed before embedded chapters were
                        // supported gets its chapters now (header reads only, no full metadata pass).
                        val upgraded = if (sortedFiles.size == 1 && reused.size == 1 && reused[0].clipRange == null) {
                            readEmbeddedChapters(file, reused[0].durationMs).mapIndexed { i, ch ->
                                reused[0].copy(
                                    uriString = EmbeddedChapters.virtualUri(file.uriString, ch.startMs, ch.endMs),
                                    title = ch.title.ifBlank { "Rozdział ${i + 1}" },
                                    durationMs = ch.endMs - ch.startMs
                                )
                            }
                        } else emptyList()
                        ChapterExtraction(
                            chapters = upgraded.ifEmpty { reused },
                            detectedAuthor = "",
                            detectedAlbum = "",
                            extractedCover = ""
                        )
                    } else {
                        semaphore.withPermit {
                            readAudiobookChapterMeta(file, bookId, idx, needCover = mustExtractForCover)
                        }
                    }
                }
            }.awaitAll()
        }

        val firstMeta = chapters.firstOrNull()
        if (firstMeta != null) {
            if (firstMeta.detectedAlbum.isNotBlank()) bookTitle = firstMeta.detectedAlbum
            if (firstMeta.detectedAuthor.isNotBlank()) bookAuthor = firstMeta.detectedAuthor
            if (resolvedCover.isBlank() && firstMeta.extractedCover.isNotBlank()) {
                resolvedCover = firstMeta.extractedCover
            }
        }

        if (resolvedCover.isBlank() && fetchOnlineCovers) {
            resolvedCover = artworkCache.fetchOnlineAudiobookCover(bookAuthor, bookTitle)
        }

        database.upsertAudiobookPreservingProgress(
            id = bookId,
            title = bookTitle.ifBlank { fallbackTitle },
            author = bookAuthor.ifBlank { "Autor nieznany" },
            rootFolderUri = rootUriStr,
            rootFolderName = rootName,
            artworkPath = resolvedCover,
            // Flatten (one file may hold many embedded chapters) and renumber sequentially
            chapters = chapters.flatMap { it.chapters }.mapIndexed { i, ch -> ch.copy(chapterIndex = i) }
        )
        return true
    }

    private data class ChapterExtraction(
        val chapters: List<AudiobookChapter>,
        val detectedAuthor: String,
        val detectedAlbum: String,
        val extractedCover: String
    )

    private fun readAudiobookChapterMeta(
        file: DiscoveredAudioFile,
        bookId: String,
        index: Int,
        needCover: Boolean
    ): ChapterExtraction {
        var title = file.fileName.substringBeforeLast('.').replace('_', ' ').trim()
        var author = ""
        var album = ""
        var durationMs = 0L
        var coverPath = ""

        val retriever = MediaMetadataRetriever()
        try {
            retriever.setDataSource(context, file.uriString.toUri())
            retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_TITLE)
                ?.trim()?.takeIf { it.isNotBlank() }?.let { title = it }
            author = (retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_ARTIST)
                ?: retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_ALBUMARTIST))
                ?.trim().orEmpty()
            album = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_ALBUM)?.trim().orEmpty()
            durationMs = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)?.toLongOrNull() ?: 0L

            if (needCover) {
                val pic = retriever.embeddedPicture
                if (pic != null) {
                    coverPath = artworkCache.saveEmbeddedBytes("book_embed_$bookId", pic)
                }
            }
        } catch (_: Exception) {
        } finally {
            quietly { retriever.release() }
        }

        val embedded = readEmbeddedChapters(file, durationMs)
        val chapterList = if (embedded.isNotEmpty()) {
            embedded.mapIndexed { i, ch ->
                AudiobookChapter(
                    uriString = EmbeddedChapters.virtualUri(file.uriString, ch.startMs, ch.endMs),
                    audiobookId = bookId,
                    title = ch.title.ifBlank { "Rozdział ${i + 1}" },
                    chapterIndex = index,
                    durationMs = ch.endMs - ch.startMs,
                    lastModified = file.lastModified,
                    fileSize = file.fileSize
                )
            }
        } else {
            listOf(
                AudiobookChapter(
                    uriString = file.uriString,
                    audiobookId = bookId,
                    title = title.ifBlank { "Rozdział ${index + 1}" },
                    chapterIndex = index,
                    durationMs = durationMs,
                    lastModified = file.lastModified,
                    fileSize = file.fileSize
                )
            )
        }

        return ChapterExtraction(
            chapters = chapterList,
            detectedAuthor = author,
            detectedAlbum = album,
            extractedCover = coverPath
        )
    }

    /** Chapters embedded in an M4B/M4A/MP3 file (Nero chpl, QuickTime chapter track, ID3 CHAP). */
    private fun readEmbeddedChapters(file: DiscoveredAudioFile, durationMs: Long): List<EmbeddedChapter> {
        val ext = file.fileName.substringAfterLast('.', "").lowercase()
        if (ext !in setOf("m4b", "m4a", "mp4", "mp3")) return emptyList()
        return runCatching {
            context.contentResolver.openFileDescriptor(file.uriString.toUri(), "r")?.use { pfd ->
                FileInputStream(pfd.fileDescriptor).channel.use { channel ->
                    val source = object : ByteSource {
                        override val size: Long = channel.size()
                        override fun read(position: Long, length: Int): ByteArray {
                            if (position < 0 || position >= size || length <= 0) return ByteArray(0)
                            val buf = ByteBuffer.allocate(minOf(length.toLong(), size - position).toInt())
                            var p = position
                            while (buf.hasRemaining()) {
                                val n = channel.read(buf, p)
                                if (n <= 0) break
                                p += n
                            }
                            return buf.array().copyOf(buf.position())
                        }
                    }
                    EmbeddedChapters.read(source, file.fileName, durationMs)
                }
            }.orEmpty()
        }.getOrDefault(emptyList())
    }

    private fun extractMusicTrackMetadata(file: DiscoveredAudioFile): OfflineTrack {
        val (fallbackArtist, fallbackTitle, fallbackTrackNum) = parseFileName(file.fileName)

        var tagTitle: String? = null
        var tagArtist: String? = null
        var tagAlbum: String? = null
        var tagTrackNum = 0
        var tagDurationMs = 0L
        var artworkPath = file.folderCoverPath

        val retriever = MediaMetadataRetriever()
        try {
            retriever.setDataSource(context, file.uriString.toUri())
            tagTitle = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_TITLE)?.trim()
            tagArtist = (retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_ARTIST)
                ?: retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_ALBUMARTIST))?.trim()
            tagAlbum = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_ALBUM)?.trim()
            tagTrackNum = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_CD_TRACK_NUMBER)
                ?.substringBefore('/')
                ?.trim()
                ?.toIntOrNull() ?: 0
            tagDurationMs = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)
                ?.toLongOrNull() ?: 0L

            val embedded = retriever.embeddedPicture
            if (embedded != null) {
                val artKey = if (!tagAlbum.isNullOrBlank()) {
                    "embed_album_${tagArtist.orEmpty().lowercase()}_${tagAlbum.lowercase()}"
                } else {
                    "embed_track_${file.uriString}"
                }
                val saved = artworkCache.saveEmbeddedBytes(artKey, embedded)
                if (saved.isNotBlank()) artworkPath = saved
            }
        } catch (_: Exception) {
        } finally {
            quietly { retriever.release() }
        }

        val resolvedTitle = tagTitle?.takeIf { it.isNotBlank() } ?: fallbackTitle
        val resolvedArtist = tagArtist?.takeIf { it.isNotBlank() }
            ?: fallbackArtist.takeIf { it.isNotBlank() }
            ?: file.subFolderName.takeIf { it.isNotBlank() }
            ?: file.rootName
        val resolvedAlbum = tagAlbum?.takeIf { it.isNotBlank() }
            ?: file.subFolderName.takeIf { it.isNotBlank() && !it.equals(resolvedArtist, ignoreCase = true) }
            ?: ""

        return OfflineTrack(
            uriString = file.uriString,
            title = resolvedTitle,
            artist = resolvedArtist,
            album = resolvedAlbum,
            trackNumber = if (tagTrackNum > 0) tagTrackNum else fallbackTrackNum,
            folderUriString = file.rootUri,
            folderName = file.rootName,
            subFolderName = file.subFolderName,
            durationMs = tagDurationMs,
            fileName = file.fileName,
            artworkPath = artworkPath,
            lastModified = file.lastModified,
            fileSize = file.fileSize
        )
    }

    /**
     * Resolves a SAF tree URI's root documentId and display name in a single ContentResolver query,
     * returning null if the folder no longer exists or permission was revoked.
     */
    private fun resolveTreeRootInfo(treeUri: Uri): Pair<String, String>? {
        return runCatching {
            val rootDocId = DocumentsContract.getTreeDocumentId(treeUri) ?: return null
            val rootDocUri = DocumentsContract.buildDocumentUriUsingTree(treeUri, rootDocId)
            var displayName: String? = null
            var isDir = false
            var found = false

            context.contentResolver.query(
                rootDocUri,
                arrayOf(
                    DocumentsContract.Document.COLUMN_DISPLAY_NAME,
                    DocumentsContract.Document.COLUMN_MIME_TYPE
                ),
                null,
                null,
                null
            )?.use { cursor ->
                if (cursor.moveToFirst()) {
                    found = true
                    displayName = cursor.getString(0)
                    isDir = cursor.getString(1) == DocumentsContract.Document.MIME_TYPE_DIR
                }
            }

            if (!found || !isDir) {
                // Fallback validation via DocumentFile for quirky OEM SAF providers
                val doc = DocumentFile.fromTreeUri(context, treeUri)
                if (doc == null || !doc.exists() || !doc.isDirectory) return null
                displayName = doc.name
            }

            val resolvedName = displayName?.takeIf { it.isNotBlank() } ?: extractFallbackFolderName(treeUri)
            rootDocId to resolvedName
        }.getOrNull()
    }

    /** Whether everything in a folder could be listed. An empty folder and one that failed to open look the same otherwise. */
    private class FolderScan {
        var complete = true
    }

    /**
     * Lists all immediate children of [parentDocId] inside [treeUri] in ONE Binder IPC call
     * (fetches documentId, displayName, mimeType, lastModified, size together).
     */
    private fun listDirectoryChildrenFast(treeUri: Uri, parentDocId: String, scan: FolderScan): List<SafChildEntry> {
        val childrenUri = DocumentsContract.buildChildDocumentsUriUsingTree(treeUri, parentDocId)
        val result = ArrayList<SafChildEntry>(32)
        val listed = runCatching {
            context.contentResolver.query(
                childrenUri,
                SAF_CHILD_PROJECTION,
                null,
                null,
                null
            )?.use { cursor ->
                val idxId = cursor.getColumnIndex(DocumentsContract.Document.COLUMN_DOCUMENT_ID)
                val idxName = cursor.getColumnIndex(DocumentsContract.Document.COLUMN_DISPLAY_NAME)
                val idxMime = cursor.getColumnIndex(DocumentsContract.Document.COLUMN_MIME_TYPE)
                val idxMod = cursor.getColumnIndex(DocumentsContract.Document.COLUMN_LAST_MODIFIED)
                val idxSize = cursor.getColumnIndex(DocumentsContract.Document.COLUMN_SIZE)
                if (idxId < 0 || idxName < 0) return@use null

                while (cursor.moveToNext()) {
                    val docId = cursor.getString(idxId) ?: continue
                    val name = cursor.getString(idxName) ?: continue
                    val mime = if (idxMime >= 0) cursor.getString(idxMime).orEmpty() else ""
                    val lastMod = if (idxMod >= 0 && !cursor.isNull(idxMod)) cursor.getLong(idxMod) else 0L
                    val size = if (idxSize >= 0 && !cursor.isNull(idxSize)) cursor.getLong(idxSize) else 0L
                    val docUri = DocumentsContract.buildDocumentUriUsingTree(treeUri, docId).toString()

                    result.add(
                        SafChildEntry(
                            documentId = docId,
                            uriString = docUri,
                            displayName = name,
                            mimeType = mime,
                            lastModified = lastMod,
                            fileSize = size
                        )
                    )
                }
                result
            }
        }.getOrNull()
        if (listed == null) scan.complete = false
        return result
    }

    private fun resolveAndCacheDirCover(children: List<SafChildEntry>, cacheKey: String): String {
        val cached = artworkCache.getCachedCoverPathIfExists(cacheKey)
        if (cached.isNotBlank()) return cached
        val coverEntry = resolveBestFolderCover(children) ?: return ""
        return artworkCache.saveFolderCoverUriIfUncached(coverEntry.uriString.toUri(), cacheKey)
    }

    private fun collectMusicFilesFast(
        scan: FolderScan,
        treeUri: Uri,
        dirDocId: String,
        dirUriString: String,
        rootUri: String,
        rootName: String,
        currentSubFolder: String,
        inheritedCoverPath: String,
        depth: Int,
        maxDepth: Int,
        out: MutableList<DiscoveredAudioFile>
    ) {
        if (depth > maxDepth) return
        val children = listDirectoryChildrenFast(treeUri, dirDocId, scan)
        if (children.isEmpty()) return

        val localCover = resolveAndCacheDirCover(children, "dir_$dirUriString")
            .ifBlank { inheritedCoverPath }

        for (entry in children) {
            if (entry.displayName.startsWith(".")) continue
            if (entry.isDirectory) {
                // Only inherit a parent directory's cover into multi-disc subfolders (CD1 / Disc 2);
                // NEVER bleed a parent folder's image into distinct album subfolders (e.g. yearly compilations)!
                // Preserve nested parent / child folder path (e.g. "25 lat Listy Przebojów Trójki / 1982")
                // so OfflineLibraryOrganizer can collapse boxsets & yearly collections into 1 drill-down tile!
                val isMultiDisc = ArtworkCacheManager.isMultiDiscSubFolder(entry.displayName)
                val nextSubFolder = when {
                    isMultiDisc && currentSubFolder.isNotBlank() -> currentSubFolder
                    currentSubFolder.isNotBlank() -> "$currentSubFolder / ${entry.displayName}"
                    else -> entry.displayName
                }
                collectMusicFilesFast(
                    scan = scan,
                    treeUri = treeUri,
                    dirDocId = entry.documentId,
                    dirUriString = entry.uriString,
                    rootUri = rootUri,
                    rootName = rootName,
                    currentSubFolder = nextSubFolder,
                    inheritedCoverPath = if (isMultiDisc) localCover else "",
                    depth = depth + 1,
                    maxDepth = maxDepth,
                    out = out
                )
            } else if (isAudioFile(entry.displayName, entry.mimeType)) {
                out.add(
                    DiscoveredAudioFile(
                        uriString = entry.uriString,
                        fileName = entry.displayName,
                        lastModified = entry.lastModified,
                        fileSize = entry.fileSize,
                        rootUri = rootUri,
                        rootName = rootName,
                        subFolderName = currentSubFolder,
                        folderCoverPath = localCover
                    )
                )
            }
        }
    }

    private fun collectFlatBookFilesFromListing(
        scan: FolderScan,
        treeUri: Uri,
        children: List<SafChildEntry>,
        rootUri: String,
        rootName: String,
        bookSubFolder: String,
        folderCover: String,
        depth: Int,
        maxDepth: Int,
        out: MutableList<DiscoveredAudioFile>
    ) {
        if (depth > maxDepth) return
        for (entry in children) {
            if (entry.displayName.startsWith(".")) continue
            if (entry.isDirectory) {
                if (depth < maxDepth) {
                    val subChildren = listDirectoryChildrenFast(treeUri, entry.documentId, scan)
                    collectFlatBookFilesFromListing(
                        scan = scan,
                        treeUri = treeUri,
                        children = subChildren,
                        rootUri = rootUri,
                        rootName = rootName,
                        bookSubFolder = bookSubFolder,
                        folderCover = folderCover,
                        depth = depth + 1,
                        maxDepth = maxDepth,
                        out = out
                    )
                }
            } else if (isAudioFile(entry.displayName, entry.mimeType)) {
                out.add(
                    DiscoveredAudioFile(
                        uriString = entry.uriString,
                        fileName = entry.displayName,
                        lastModified = entry.lastModified,
                        fileSize = entry.fileSize,
                        rootUri = rootUri,
                        rootName = rootName,
                        subFolderName = bookSubFolder,
                        folderCoverPath = folderCover
                    )
                )
            }
        }
    }

    private fun isAudioFile(name: String, mimeType: String?): Boolean {
        if (mimeType?.startsWith("audio/") == true) return true
        val ext = name.substringAfterLast('.', "").lowercase()
        return ext in audioExtensions
    }

    private fun parseFileName(fileName: String): Triple<String, String, Int> {
        val noExt = fileName.substringBeforeLast('.').replace('_', ' ').trim()
        val trackMatch = Regex("^(\\d{1,3})[\\s._-]+(.*)$").find(noExt)
        val trackNum = trackMatch?.groupValues?.getOrNull(1)?.toIntOrNull() ?: 0
        val stripped = trackMatch?.groupValues?.getOrNull(2)?.trim() ?: noExt
        val split = stripped.split(" - ", limit = 2)
        return if (split.size == 2) {
            Triple(split[0].trim(), split[1].trim(), trackNum)
        } else {
            Triple("", stripped.ifBlank { fileName }, trackNum)
        }
    }

    private fun extractFallbackFolderName(uri: Uri): String {
        val last = uri.lastPathSegment ?: return "Katalog audio"
        return last.substringAfterLast(':').substringAfterLast('/').ifBlank { "Katalog audio" }
    }

    companion object {
        private val SAF_CHILD_PROJECTION = arrayOf(
            DocumentsContract.Document.COLUMN_DOCUMENT_ID,
            DocumentsContract.Document.COLUMN_DISPLAY_NAME,
            DocumentsContract.Document.COLUMN_MIME_TYPE,
            DocumentsContract.Document.COLUMN_LAST_MODIFIED,
            DocumentsContract.Document.COLUMN_SIZE
        )

        /**
         * Pure helper: picks the best cover image from a single SAF directory listing.
         * Prefers standard names (cover.jpg, folder.jpg, front.png, etc.) over arbitrary image files.
         */
        internal fun resolveBestFolderCover(children: List<SafChildEntry>): SafChildEntry? {
            var fallbackImage: SafChildEntry? = null
            for (entry in children) {
                if (entry.isDirectory || entry.displayName.startsWith(".")) continue
                if (ArtworkCacheManager.isPreferredCoverFileName(entry.displayName)) {
                    return entry
                }
                if (fallbackImage == null && ArtworkCacheManager.isImageFileName(entry.displayName)) {
                    fallbackImage = entry
                }
            }
            return fallbackImage
        }

        /**
         * Pure incremental diff: identifies newly added / modified files vs missing files
         * while skipping unchanged entries completely.
         */
        fun computeIncrementalDiff(
            discovered: List<DiscoveredAudioFile>,
            cached: Map<String, CachedFileFingerprint>
        ): IncrementalDiffResult {
            val discoveredUris = HashSet<String>(discovered.size)
            val toIndex = mutableListOf<DiscoveredAudioFile>()
            var unchanged = 0

            for (file in discovered) {
                discoveredUris.add(file.uriString)
                val existing = cached[file.uriString]
                val isUnchanged = existing != null &&
                    existing.lastModified == file.lastModified &&
                    existing.fileSize == file.fileSize
                if (isUnchanged) {
                    unchanged++
                } else {
                    toIndex.add(file)
                }
            }

            val toRemove = cached.keys.filterTo(mutableSetOf()) { it !in discoveredUris }
            return IncrementalDiffResult(
                toIndex = toIndex,
                toRemoveUris = toRemove,
                unchangedCount = unchanged
            )
        }

        /**
         * Natural sort so "Chapter 2.mp3" comes before "Chapter 10.mp3".
         */
        val naturalFileNameComparator: Comparator<DiscoveredAudioFile> = Comparator { a, b ->
            compareNatural(a.fileName.lowercase(), b.fileName.lowercase())
        }

        internal fun compareNatural(a: String, b: String): Int {
            val tokenRegex = Regex("(\\d+|\\D+)")
            val ta = tokenRegex.findAll(a).map { it.value }.toList()
            val tb = tokenRegex.findAll(b).map { it.value }.toList()
            val len = minOf(ta.size, tb.size)
            for (i in 0 until len) {
                val pa = ta[i]
                val pb = tb[i]
                if (pa == pb) continue
                val na = pa.toLongOrNull()
                val nb = pb.toLongOrNull()
                val cmp = if (na != null && nb != null) na.compareTo(nb) else pa.compareTo(pb)
                if (cmp != 0) return cmp
            }
            return ta.size.compareTo(tb.size)
        }
    }
}
