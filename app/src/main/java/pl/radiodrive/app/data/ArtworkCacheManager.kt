package pl.radiodrive.app.data

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import android.util.Base64
import androidx.documentfile.provider.DocumentFile
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.withContext
import org.json.JSONObject
import pl.radiodrive.app.model.CoverImageCandidate
import java.io.File
import java.io.FileOutputStream
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import java.security.MessageDigest
import java.util.concurrent.ConcurrentHashMap

/**
 * Local disk artwork cache + embedded/folder extractor + multi-source direct-image cover searcher
 * (Bing Direct Image URLs, OpenLibrary, iTunes Audiobook/Ebook/Album, Google Books fallback)
 * + Base64 data-URI decoder (for Google Grafika WebView) + square bitmap cropper.
 */
class ArtworkCacheManager(private val context: Context) {

    private val cacheDir: File by lazy {
        File(context.filesDir, "artwork_cache").apply { mkdirs() }
    }

    private val missCacheFile: File by lazy {
        File(cacheDir, MISS_CACHE_FILE_NAME)
    }

    private val negativeOnlineLookups: ConcurrentHashMap<String, Long> by lazy {
        loadMissCacheFromDisk()
    }

    fun saveEmbeddedBytes(cacheKey: String, bytes: ByteArray?): String {
        if (bytes == null || bytes.isEmpty()) return ""
        val outFile = fileForKey(cacheKey)
        if (outFile.exists() && outFile.length() > 0L) return outFile.absolutePath
        return saveResizedBitmap(bytes, outFile)
    }

    fun getCachedCoverPathIfExists(cacheKey: String): String {
        val outFile = fileForKey(cacheKey)
        return if (outFile.exists() && outFile.length() > 0L) outFile.absolutePath else ""
    }

    fun saveFolderCoverUriIfUncached(uri: Uri, cacheKey: String): String {
        val outFile = fileForKey(cacheKey)
        if (outFile.exists() && outFile.length() > 0L) return outFile.absolutePath
        return saveUriImage(uri, outFile)
    }

    fun extractFolderCover(dir: DocumentFile, cacheKey: String): String {
        val outFile = fileForKey(cacheKey)
        if (outFile.exists() && outFile.length() > 0L) return outFile.absolutePath

        val files = dir.listFiles()
        val coverDoc = files.firstOrNull { f ->
            f.isFile && isPreferredCoverFileName(f.name.orEmpty())
        } ?: files.firstOrNull { f ->
            f.isFile && isImageFileName(f.name.orEmpty())
        } ?: return ""

        return saveUriImage(coverDoc.uri, outFile)
    }

    private fun saveUriImage(uri: Uri, outFile: File): String {
        return runCatching {
            val bytes = context.contentResolver.openInputStream(uri)?.use { it.readBytes() }
                ?: return ""
            saveResizedBitmap(bytes, outFile)
        }.getOrDefault("")
    }

    suspend fun fetchOnlineAlbumCover(
        artist: String,
        album: String,
        isCompilation: Boolean = false
    ): String = withContext(Dispatchers.IO) {
        val cleanAlbum = album.trim()
        val cleanArtist = if (isCompilation) "" else artist.trim()
        if (cleanAlbum.isBlank() || isGenericOrBareYearAlbumName(cleanAlbum)) return@withContext ""

        val key = "online_album_${cleanArtist.lowercase()}_${cleanAlbum.lowercase()}"
        val outFile = fileForKey(key)
        if (outFile.exists() && outFile.length() > 0L) return@withContext outFile.absolutePath
        if (isRecordedMiss(key)) return@withContext ""

        val query = listOf(cleanArtist, cleanAlbum)
            .filter { it.isNotBlank() && !it.equals("Nieznany wykonawca", ignoreCase = true) }
            .joinToString(" ")

        // Verify returned iTunes album actually matches our requested album title so compilations
        // (e.g. "25 lat Listy Przebojów Trójki") never receive an unrelated artist's cover!
        val itunesMatch = searchItunesImages(query, entity = "album", limit = 6)
            .firstOrNull { isRelevantAlbumMatch(cleanAlbum, it.titleHint) }
            ?.url
        val imageUrl = itunesMatch
            ?: searchBingDirectImages("\"$cleanAlbum\" $cleanArtist okładka album cover".trim(), limit = 4)
                .firstOrNull { cand ->
                    cand.titleHint.isBlank() || isRelevantAlbumMatch(cleanAlbum, cand.titleHint)
                }?.url
        if (imageUrl != null) {
            val saved = downloadAndCacheImage(imageUrl, outFile)
            if (saved.isNotBlank()) return@withContext saved
        }
        recordMiss(key)
        ""
    }

    suspend fun fetchOnlineAudiobookCover(author: String, title: String): String = withContext(Dispatchers.IO) {
        val cleanTitle = title.trim()
        val cleanAuthor = author.trim()
        if (cleanTitle.isBlank()) return@withContext ""

        val key = "online_book_${cleanAuthor.lowercase()}_${cleanTitle.lowercase()}"
        val outFile = fileForKey(key)
        if (outFile.exists() && outFile.length() > 0L) return@withContext outFile.absolutePath
        if (isRecordedMiss(key)) return@withContext ""

        val query = listOf(cleanTitle, cleanAuthor)
            .filter { it.isNotBlank() && !it.equals("Autor nieznany", ignoreCase = true) }
            .joinToString(" ")

        // 1. Direct Polish book cover images (Bing direct murl -> Woblink/Empik/Audioteka CDN images)
        val bingCandidate = searchBingDirectImages("$query okładka audiobook", limit = 4)
        for (cand in bingCandidate) {
            val saved = downloadAndCacheImage(cand.url, outFile)
            if (saved.isNotBlank()) return@withContext saved
        }

        // 2. iTunes Audiobook API
        val itunesUrl = searchItunesImages(query, entity = "audiobook", limit = 2).firstOrNull()?.url
        if (itunesUrl != null) {
            val saved = downloadAndCacheImage(itunesUrl, outFile)
            if (saved.isNotBlank()) return@withContext saved
        }

        // 3. OpenLibrary
        val olUrl = searchOpenLibraryImages(cleanTitle, cleanAuthor, limit = 2).firstOrNull()?.url
        if (olUrl != null) {
            val saved = downloadAndCacheImage(olUrl, outFile)
            if (saved.isNotBlank()) return@withContext saved
        }

        recordMiss(key)
        ""
    }

    /**
     * Multi-source direct-image cover search for MUSIC albums (Bing Direct HD + iTunes Albums).
     */
    suspend fun searchWebAlbumCoverImages(query: String): List<CoverImageCandidate> = withContext(Dispatchers.IO) {
        val clean = query.trim()
        if (clean.isBlank()) return@withContext emptyList()

        coroutineScope {
            val itunesAlbums = async { searchItunesImages(clean, entity = "album", limit = 12) }
            val bingCovers = async { searchBingDirectImages("$clean okładka płyty album cover", limit = 18) }

            val combined = buildList {
                addAll(itunesAlbums.await())
                addAll(bingCovers.await())
            }
            val seen = HashSet<String>()
            combined.filter { seen.add(it.url) }
        }
    }

    /**
     * Multi-source direct-image cover search for the native 3-column picker grid (Audiobooks).
     * Every returned CoverImageCandidate points directly to an image file (NEVER a store webpage).
     */
    suspend fun searchWebCoverImages(query: String): List<CoverImageCandidate> = withContext(Dispatchers.IO) {
        val clean = query.trim()
        if (clean.isBlank()) return@withContext emptyList()

        coroutineScope {
            val bingCovers = async { searchBingDirectImages("$clean okładka książki", limit = 16) }
            val openLibrary = async { searchOpenLibraryImages(clean, "", limit = 8) }
            val itunesBooks = async { searchItunesImages(clean, entity = "audiobook", limit = 6) }
            val itunesEbooks = async { searchItunesImages(clean, entity = "ebook", limit = 6) }
            val googleBooks = async { searchGoogleBooksImages(clean, limit = 6) }

            val combined = buildList {
                addAll(bingCovers.await())
                addAll(itunesBooks.await())
                addAll(openLibrary.await())
                addAll(itunesEbooks.await())
                addAll(googleBooks.await())
            }
            val seen = HashSet<String>()
            combined.filter { seen.add(it.url) }
        }
    }

    /**
     * Loads a bitmap for the interactive square cropper from either an HTTP(S) direct image URL
     * or an inline Base64 `data:image/...;base64,...` URI (commonly used by Google Images).
     */
    suspend fun downloadBitmapForCrop(imageUrlOrDataUri: String): Bitmap? = withContext(Dispatchers.IO) {
        val trimmed = imageUrlOrDataUri.trim()
        if (trimmed.startsWith("data:image/", ignoreCase = true)) {
            return@withContext decodeDataUriBitmap(trimmed, maxDim = 1200)
        }
        runCatching {
            val conn = (URL(trimmed).openConnection() as HttpURLConnection).apply {
                connectTimeout = 7_000
                readTimeout = 10_000
                instanceFollowRedirects = true
                setRequestProperty("User-Agent", "Mozilla/5.0 (Linux; Android 14) AppleWebKit/537.36 Chrome/126.0 Mobile Safari/537.36")
                setRequestProperty("Accept", "image/avif,image/webp,image/apng,image/*,*/*;q=0.8")
            }
            try {
                if (conn.responseCode in 200..299) {
                    val ct = conn.contentType.orEmpty().lowercase()
                    if (ct.contains("text/html")) return@withContext null // Reject HTML store pages!
                    val bytes = conn.inputStream.use { it.readBytes() }
                    decodeSampledBitmap(bytes, maxDim = 1200)
                } else null
            } finally {
                conn.disconnect()
            }
        }.getOrNull()
    }

    internal fun decodeDataUriBitmap(dataUri: String, maxDim: Int = 1200): Bitmap? {
        return runCatching {
            val comma = dataUri.indexOf(',')
            if (comma < 0) return null
            val base64Part = dataUri.substring(comma + 1)
            val bytes = Base64.decode(base64Part, Base64.DEFAULT)
            decodeSampledBitmap(bytes, maxDim)
        }.getOrNull()
    }

    suspend fun decodeUriBitmapForCrop(uri: Uri): Bitmap? = withContext(Dispatchers.IO) {
        runCatching {
            val bytes = context.contentResolver.openInputStream(uri)?.use { it.readBytes() }
                ?: return@withContext null
            decodeSampledBitmap(bytes, maxDim = 1200)
        }.getOrNull()
    }

    suspend fun saveCroppedCover(
        cacheKey: String,
        source: Bitmap,
        leftNorm: Float,
        topNorm: Float,
        widthNorm: Float,
        heightNorm: Float
    ): String = withContext(Dispatchers.IO) {
        runCatching {
            val x = (leftNorm * source.width).toInt().coerceIn(0, (source.width - 1).coerceAtLeast(0))
            val y = (topNorm * source.height).toInt().coerceIn(0, (source.height - 1).coerceAtLeast(0))
            val w = (widthNorm * source.width).toInt().coerceIn(1, source.width - x)
            val h = (heightNorm * source.height).toInt().coerceIn(1, source.height - y)

            val cropped = Bitmap.createBitmap(source, x, y, w, h)
            val scaled = Bitmap.createScaledBitmap(cropped, 600, 600, true)
            if (scaled !== cropped) cropped.recycle()

            val outFile = fileForKey("${cacheKey}_${System.currentTimeMillis()}")
            FileOutputStream(outFile).use { fos ->
                scaled.compress(Bitmap.CompressFormat.JPEG, 90, fos)
            }
            scaled.recycle()
            outFile.absolutePath
        }.getOrDefault("")
    }

    fun pruneOrphanArtwork(referencedPaths: Set<String>) {
        val files = cacheDir.listFiles() ?: return
        for (f in files) {
            if (f.name.startsWith(".")) continue
            if (f.absolutePath !in referencedPaths) {
                runCatching { f.delete() }
            }
        }
    }

    fun clearNegativeLookupCache() {
        negativeOnlineLookups.clear()
        runCatching { missCacheFile.delete() }
    }

    private fun isRecordedMiss(key: String): Boolean {
        val recorded = negativeOnlineLookups[key] ?: return false
        val now = System.currentTimeMillis()
        return if (isMissStillFresh(recorded, now)) {
            true
        } else {
            negativeOnlineLookups.remove(key)
            false
        }
    }

    private fun recordMiss(key: String) {
        negativeOnlineLookups[key] = System.currentTimeMillis()
        persistMissCacheToDisk()
    }

    private fun loadMissCacheFromDisk(): ConcurrentHashMap<String, Long> {
        val map = ConcurrentHashMap<String, Long>()
        runCatching {
            if (!missCacheFile.exists()) return@runCatching
            val json = JSONObject(missCacheFile.readText())
            val now = System.currentTimeMillis()
            val keys = json.keys()
            while (keys.hasNext()) {
                val k = keys.next()
                val ts = json.optLong(k, 0L)
                if (isMissStillFresh(ts, now)) {
                    map[k] = ts
                }
            }
        }
        return map
    }

    @Synchronized
    private fun persistMissCacheToDisk() {
        runCatching {
            val now = System.currentTimeMillis()
            val obj = JSONObject()
            for ((k, ts) in negativeOnlineLookups) {
                if (isMissStillFresh(ts, now)) {
                    obj.put(k, ts)
                }
            }
            val tmp = File(cacheDir, "$MISS_CACHE_FILE_NAME.tmp")
            tmp.writeText(obj.toString())
            if (!tmp.renameTo(missCacheFile)) {
                missCacheFile.writeText(obj.toString())
                tmp.delete()
            }
        }
    }

    private fun searchBingDirectImages(query: String, limit: Int): List<CoverImageCandidate> {
        return runCatching {
            val encoded = URLEncoder.encode(query, "UTF-8")
            val url = "https://www.bing.com/images/async?q=$encoded&first=0&count=$limit&adlt=moderate"
            val html = httpGetString(url) ?: return emptyList()
            parseBingDirectImageCandidates(html, limit)
        }.getOrDefault(emptyList())
    }

    private fun searchGoogleBooksImages(query: String, limit: Int): List<CoverImageCandidate> {
        return runCatching {
            val encoded = URLEncoder.encode(query, "UTF-8")
            val url = "https://www.googleapis.com/books/v1/volumes?q=$encoded&maxResults=$limit"
            val body = httpGetString(url) ?: return emptyList()
            val items = JSONObject(body).optJSONArray("items") ?: return emptyList()
            buildList {
                for (i in 0 until items.length()) {
                    val info = items.optJSONObject(i)?.optJSONObject("volumeInfo") ?: continue
                    val links = info.optJSONObject("imageLinks") ?: continue
                    val thumb = (links.optString("thumbnail").ifBlank { links.optString("smallThumbnail") })
                        .replace("http://", "https://")
                    if (thumb.isBlank()) continue
                    val hiRes = thumb.replace("zoom=1", "zoom=3").replace("&edge=curl", "")
                    add(
                        CoverImageCandidate(
                            url = hiRes,
                            thumbnailUrl = thumb,
                            sourceLabel = "Google Books",
                            titleHint = info.optString("title")
                        )
                    )
                }
            }
        }.getOrDefault(emptyList())
    }

    private fun searchItunesImages(query: String, entity: String, limit: Int): List<CoverImageCandidate> {
        return runCatching {
            val encoded = URLEncoder.encode(query, "UTF-8")
            val url = "https://itunes.apple.com/search?term=$encoded&entity=$entity&limit=$limit"
            val body = httpGetString(url) ?: return emptyList()
            val results = JSONObject(body).optJSONArray("results") ?: return emptyList()
            buildList {
                for (i in 0 until results.length()) {
                    val item = results.optJSONObject(i) ?: continue
                    val raw = item.optString("artworkUrl100").ifBlank { item.optString("artworkUrl60") }
                    if (raw.isBlank()) continue
                    val hiRes = raw.replace("100x100bb", "600x600bb").replace("60x60bb", "600x600bb")
                    add(
                        CoverImageCandidate(
                            url = hiRes,
                            thumbnailUrl = raw.replace("100x100bb", "300x300bb"),
                            sourceLabel = "iTunes",
                            titleHint = item.optString("collectionName").ifBlank { item.optString("trackName") }
                        )
                    )
                }
            }
        }.getOrDefault(emptyList())
    }

    private fun searchOpenLibraryImages(title: String, author: String, limit: Int): List<CoverImageCandidate> {
        return runCatching {
            val tEnc = URLEncoder.encode(title, "UTF-8")
            val aPart = if (author.isNotBlank() && !author.equals("Autor nieznany", ignoreCase = true)) {
                "&author=${URLEncoder.encode(author, "UTF-8")}"
            } else ""
            val url = "https://openlibrary.org/search.json?title=$tEnc$aPart&limit=$limit"
            val body = httpGetString(url) ?: return emptyList()
            val docs = JSONObject(body).optJSONArray("docs") ?: return emptyList()
            buildList {
                for (i in 0 until docs.length()) {
                    val doc = docs.optJSONObject(i) ?: continue
                    val coverId = doc.optInt("cover_i", -1)
                    if (coverId > 0) {
                        add(
                            CoverImageCandidate(
                                url = "https://covers.openlibrary.org/b/id/$coverId-L.jpg",
                                thumbnailUrl = "https://covers.openlibrary.org/b/id/$coverId-M.jpg",
                                sourceLabel = "OpenLibrary",
                                titleHint = doc.optString("title")
                            )
                        )
                    }
                }
            }
        }.getOrDefault(emptyList())
    }

    private fun downloadAndCacheImage(imageUrl: String, outFile: File): String {
        return runCatching {
            val conn = (URL(imageUrl).openConnection() as HttpURLConnection).apply {
                connectTimeout = 6_000
                readTimeout = 8_000
                instanceFollowRedirects = true
                setRequestProperty("User-Agent", "Mozilla/5.0 (Linux; Android 14) AppleWebKit/537.36 Chrome/126.0 Mobile Safari/537.36")
            }
            try {
                if (conn.responseCode in 200..299) {
                    val ct = conn.contentType.orEmpty().lowercase()
                    if (ct.contains("text/html")) return ""
                    val bytes = conn.inputStream.use { it.readBytes() }
                    saveResizedBitmap(bytes, outFile)
                } else ""
            } finally {
                conn.disconnect()
            }
        }.getOrDefault("")
    }

    private fun httpGetString(urlStr: String): String? {
        val conn = (URL(urlStr).openConnection() as HttpURLConnection).apply {
            connectTimeout = 5_000
            readTimeout = 7_000
            instanceFollowRedirects = true
            setRequestProperty("User-Agent", "Mozilla/5.0 (Linux; Android 14) AppleWebKit/537.36 Chrome/126.0 Mobile Safari/537.36")
        }
        return try {
            if (conn.responseCode in 200..299) {
                conn.inputStream.bufferedReader().use { it.readText() }
            } else null
        } finally {
            conn.disconnect()
        }
    }

    private fun decodeSampledBitmap(bytes: ByteArray, maxDim: Int): Bitmap? {
        val opts = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeByteArray(bytes, 0, bytes.size, opts)
        if (opts.outWidth <= 0 || opts.outHeight <= 0) return null

        var sample = 1
        while (opts.outWidth / sample > maxDim * 2 || opts.outHeight / sample > maxDim * 2) {
            sample *= 2
        }
        return BitmapFactory.decodeByteArray(bytes, 0, bytes.size, BitmapFactory.Options().apply {
            inSampleSize = sample
        })
    }

    private fun saveResizedBitmap(bytes: ByteArray, outFile: File): String {
        return runCatching {
            val decoded = decodeSampledBitmap(bytes, MAX_DIM_PX) ?: return ""
            val scale = minOf(1f, MAX_DIM_PX.toFloat() / maxOf(decoded.width, decoded.height).toFloat())
            val finalBmp = if (scale < 0.99f) {
                Bitmap.createScaledBitmap(
                    decoded,
                    (decoded.width * scale).toInt().coerceAtLeast(1),
                    (decoded.height * scale).toInt().coerceAtLeast(1),
                    true
                ).also { if (it !== decoded) decoded.recycle() }
            } else {
                decoded
            }

            FileOutputStream(outFile).use { fos ->
                finalBmp.compress(Bitmap.CompressFormat.JPEG, 88, fos)
            }
            finalBmp.recycle()
            outFile.absolutePath
        }.getOrDefault("")
    }

    private fun fileForKey(key: String): File {
        val md = MessageDigest.getInstance("SHA-256").digest(key.toByteArray())
        val hex = md.take(12).joinToString("") { "%02x".format(it) }
        return File(cacheDir, "$hex.jpg")
    }

    companion object {
        private const val MAX_DIM_PX = 512
        private const val MISS_CACHE_FILE_NAME = ".miss_cache.json"
        internal const val NEGATIVE_CACHE_TTL_MS = 7L * 24 * 60 * 60 * 1000L

        private val PREFERRED_FOLDER_COVER_NAMES = setOf(
            "cover.jpg", "cover.jpeg", "cover.png", "cover.webp",
            "folder.jpg", "folder.jpeg", "folder.png",
            "front.jpg", "front.jpeg", "front.png",
            "album.jpg", "albumart.jpg", "artwork.jpg", "artwork.png"
        )

        internal fun isPreferredCoverFileName(name: String): Boolean =
            name.lowercase() in PREFERRED_FOLDER_COVER_NAMES

        internal fun isImageFileName(name: String): Boolean {
            val lower = name.lowercase()
            return lower.endsWith(".jpg") || lower.endsWith(".jpeg") ||
                lower.endsWith(".png") || lower.endsWith(".webp")
        }

        internal fun isMissStillFresh(
            recordedAtMs: Long,
            nowMs: Long,
            ttlMs: Long = NEGATIVE_CACHE_TTL_MS
        ): Boolean = recordedAtMs > 0L && (nowMs - recordedAtMs) in 0L until ttlMs

        private val BARE_YEAR_OR_DISC_REGEX = Regex(
            """^((19|20)\d{2}|cd\s*\d+|disc\s*\d+|disk\s*\d+|p[łl]yta\s*\d+|vol\.?\s*\d+|cz\.?\s*\d+)$""",
            RegexOption.IGNORE_CASE
        )
        private val MULTI_DISC_DIR_REGEX = Regex(
            """^(cd\s*\d+|disc\s*\d+|disk\s*\d+|p[łl]yta\s*\d+)$""",
            RegexOption.IGNORE_CASE
        )

        internal fun isMultiDiscSubFolder(dirName: String): Boolean =
            MULTI_DISC_DIR_REGEX.matches(dirName.trim())

        internal fun isGenericOrBareYearAlbumName(albumName: String): Boolean {
            val clean = albumName.trim()
            if (clean.length < 3) return true
            if (BARE_YEAR_OR_DISC_REGEX.matches(clean)) return true
            val lower = clean.lowercase()
            return lower in setOf("music", "muzyka", "download", "downloads", "pobrane", "unknown", "unknown album", "various", "various artists")
        }

        /**
         * Strict bidirectional relevance check ensuring an online album cover or Wikipedia article
         * genuinely matches the requested album name:
         * - Requires at least 1 alphabetic word match (>= 3 letters) so pure numbers ("25", "1985")
         *   NEVER match unrelated albums/tours like "25 Live" (George Michael) or "25" (Adele).
         * - Enforces both recall (>= 60% of requested tokens) AND precision (>= 50% of candidate's
         *   core title tokens before parentheses) so partial 1-word hits are rejected.
         */
        internal fun isRelevantAlbumMatch(requestedAlbum: String, candidateTitle: String): Boolean {
            val reqTokens = tokenizeTitle(requestedAlbum)
            // Strip parenthetical edition/disambiguation tags like "(album)" or "(50th Anniversary)" for precision
            val cleanCandCore = candidateTitle.replace(Regex("""\([^)]*\)"""), " ").trim().ifBlank { candidateTitle }
            val candTokens = tokenizeTitle(cleanCandCore)
            if (reqTokens.isEmpty() || candTokens.isEmpty()) return false

            val matchedReq = reqTokens.filter { rt ->
                candTokens.any { ct -> tokensMatch(rt, ct) }
            }
            val matchedAlphaCount = matchedReq.count { token -> token.any { it.isLetter() } && token.length >= 3 }
            if (matchedAlphaCount == 0) return false

            val requiredRecall = when {
                reqTokens.size <= 2 -> reqTokens.size
                else -> kotlin.math.ceil(reqTokens.size * 0.60).toInt().coerceAtLeast(2)
            }
            if (matchedReq.size < requiredRecall) return false

            val matchedCandCount = candTokens.count { ct ->
                reqTokens.any { rt -> tokensMatch(rt, ct) }
            }
            val precision = matchedCandCount.toDouble() / candTokens.size.toDouble()
            return precision >= 0.50
        }

        private fun tokensMatch(a: String, b: String): Boolean {
            if (a == b) return true
            if (a.length >= 5 && b.length >= 5) {
                val prefixLen = minOf(a.length, b.length)
                if (prefixLen >= 5 && (a.startsWith(b.take(5)) && b.startsWith(a.take(5)))) return true
            }
            return false
        }

        private fun tokenizeTitle(raw: String): List<String> {
            val normalized = java.text.Normalizer.normalize(raw.lowercase(), java.text.Normalizer.Form.NFD)
                .replace(Regex("\\p{InCombiningDiacriticalMarks}+"), "")
                .replace('ł', 'l')
            return normalized
                .split(Regex("[^a-z0-9]+"))
                .filter { it.length >= 2 && it !in setOf("the", "and", "vol", "cd", "ost", "remastered", "deluxe", "edition", "album") }
                .distinct()
        }

        private val BING_MURL_REGEX = Regex("murl&quot;:&quot;(https?://[^&]+?)&quot;")
        private val BING_TURL_REGEX = Regex("turl&quot;:&quot;(https?://[^&]+?)&quot;")

        /**
         * Extracts direct image URLs (`murl` full-res + `turl` fast thumbnail) from Bing Images async HTML.
         * Never returns webpage/store links (`purl`).
         */
        internal fun parseBingDirectImageCandidates(html: String, limit: Int): List<CoverImageCandidate> {
            val murls = BING_MURL_REGEX.findAll(html).map { it.groupValues[1] }.toList()
            val turls = BING_TURL_REGEX.findAll(html).map { it.groupValues[1] }.toList()
            val seen = HashSet<String>()
            val out = mutableListOf<CoverImageCandidate>()

            for (i in murls.indices) {
                if (out.size >= limit) break
                val rawUrl = murls[i].replace("\\u0026", "&").trim()
                if (!rawUrl.startsWith("https://")) continue
                if (!seen.add(rawUrl)) continue
                val thumb = turls.getOrNull(i)?.replace("\\u0026", "&")?.trim()
                    ?.takeIf { it.startsWith("https://") } ?: rawUrl
                out.add(
                    CoverImageCandidate(
                        url = rawUrl,
                        thumbnailUrl = thumb,
                        sourceLabel = "Obraz HD"
                    )
                )
            }
            return out
        }
    }
}
