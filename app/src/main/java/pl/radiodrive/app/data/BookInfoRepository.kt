package pl.radiodrive.app.data

import android.content.Context
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import java.security.MessageDigest
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import pl.radiodrive.app.model.Audiobook
import pl.radiodrive.app.util.AppHttp
import pl.radiodrive.app.util.quietly

data class BookRichInfo(
    val title: String,
    val author: String,
    val publishYear: String = "",
    val genre: String = "",
    val publisher: String = "",
    val description: String = "",
    val sourceLabel: String = ""
)

/**
 * Fetches & caches Polish/English audiobook descriptions, publish year, and genre
 * using zero-API-key public sources: Polish Wikipedia, OpenLibrary Works, iTunes Books/Audiobooks,
 * and English Wikipedia fallback.
 */
class BookInfoRepository(context: Context) {

    private val cacheDir = File(context.cacheDir, "book_info_cache").apply { mkdirs() }
    private val memoryCache = LinkedHashMap<String, BookRichInfo>(40, 0.75f, true)

    fun buildLocalInfo(book: Audiobook): BookRichInfo = BookRichInfo(
        title = book.title,
        author = AudiobookLibraryOrganizer.normalizeAuthor(book.author)
    )

    suspend fun fetchEnrichedInfo(book: Audiobook): BookRichInfo = withContext(Dispatchers.IO) {
        val local = buildLocalInfo(book)
        val key = cacheKey(local.author, local.title)

        synchronized(memoryCache) {
            memoryCache[key]?.let { return@withContext it }
        }

        val cacheFile = File(cacheDir, "$key.json")
        if (cacheFile.exists()) {
            parseCache(cacheFile, local)?.let { cached ->
                synchronized(memoryCache) { memoryCache[key] = cached }
                return@withContext cached
            }
        }

        val cleanTitle = cleanBookTitleForSearch(local.title)
        val cleanAuthor = local.author.takeUnless { it.equals("Nieznany autor", ignoreCase = true) }.orEmpty()

        var description = ""
        var sourceLabel = ""
        var year = ""
        var genre = ""
        var publisher = ""

        // 1. iTunes Audiobook / Ebook metadata (often has Polish blurbs + year + genre)
        val itunes = fetchItunesBookMeta(cleanTitle, cleanAuthor)
        if (itunes != null) {
            year = itunes.publishYear
            genre = itunes.genre
            publisher = itunes.publisher
            if (itunes.description.length >= 60) {
                description = itunes.description
                sourceLabel = itunes.sourceLabel
            }
        }

        // 2. Polish Wikipedia (great for Polish books & well-known novels)
        if (description.isBlank()) {
            val wikiPl = fetchWikiSummary("pl", cleanTitle, cleanAuthor)
            if (wikiPl != null) {
                description = wikiPl
                sourceLabel = "Wikipedia PL"
            }
        }

        // 3. OpenLibrary Search + Works description (global catalog, year & subjects)
        val ol = fetchOpenLibraryInfo(cleanTitle, cleanAuthor)
        if (ol != null) {
            if (year.isBlank()) year = ol.publishYear
            if (genre.isBlank()) genre = ol.genre
            if (description.isBlank() && ol.description.length >= 40) {
                description = ol.description
                sourceLabel = "OpenLibrary"
            }
        }

        // 4. English Wikipedia fallback
        if (description.isBlank()) {
            val wikiEn = fetchWikiSummary("en", cleanTitle, cleanAuthor)
            if (wikiEn != null) {
                description = wikiEn
                sourceLabel = "Wikipedia EN"
            }
        }

        val enriched = local.copy(
            publishYear = year,
            genre = genre,
            publisher = publisher,
            description = description,
            sourceLabel = sourceLabel
        )

        if (enriched.description.isNotBlank() || enriched.publishYear.isNotBlank() || enriched.genre.isNotBlank()) {
            writeCache(cacheFile, enriched)
            synchronized(memoryCache) { memoryCache[key] = enriched }
        }
        enriched
    }

    private fun fetchItunesBookMeta(title: String, author: String): BookRichInfo? = runCatching {
        val term = if (author.isNotBlank()) "$title $author" else title
        val entities = listOf("audiobook" to "Apple Books Audio", "ebook" to "Apple Books")
        for ((entity, label) in entities) {
            val url = "https://itunes.apple.com/search?term=${encode(term)}&country=pl&entity=$entity&limit=5"
            val body = httpGet(url) ?: continue
            val results = JSONObject(body).optJSONArray("results") ?: continue
            if (results.length() == 0) continue

            val targetLower = title.lowercase()
            var best = results.optJSONObject(0)
            for (i in 0 until results.length()) {
                val obj = results.optJSONObject(i) ?: continue
                val name = obj.optString("collectionName", obj.optString("trackName", "")).lowercase()
                if (name == targetLower || name.contains(targetLower)) {
                    best = obj
                    break
                }
            }
            val obj = best ?: continue
            val rawDesc = obj.optString("description", "")
            val cleanDesc = stripHtml(rawDesc)
            val year = obj.optString("releaseDate", "").take(4)
            val genre = obj.optString("primaryGenreName", "")
            val pub = obj.optString("copyright", "")
            if (cleanDesc.isNotBlank() || year.isNotBlank()) {
                return BookRichInfo(
                    title = title,
                    author = author,
                    publishYear = year,
                    genre = genre,
                    publisher = pub,
                    description = cleanDesc,
                    sourceLabel = label
                )
            }
        }
        null
    }.getOrNull()

    private fun fetchOpenLibraryInfo(title: String, author: String): BookRichInfo? = runCatching {
        val params = buildList {
            add("title=${encode(title)}")
            if (author.isNotBlank()) add("author=${encode(author)}")
            add("limit=3")
        }.joinToString("&")
        val body = httpGet("https://openlibrary.org/search.json?$params") ?: return null
        val docs = JSONObject(body).optJSONArray("docs") ?: return null
        if (docs.length() == 0) return null
        val doc = docs.optJSONObject(0) ?: return null

        val year = doc.optInt("first_publish_year", 0).takeIf { it > 0 }?.toString().orEmpty()
        val subjects = doc.optJSONArray("subject")
        val genre = if (subjects != null && subjects.length() > 0) subjects.optString(0, "") else ""
        val workKey = doc.optString("key", "")
        var desc = ""
        if (workKey.startsWith("/works/")) {
            val workBody = httpGet("https://openlibrary.org$workKey.json")
            if (workBody != null) {
                val workObj = JSONObject(workBody)
                val descAny = workObj.opt("description")
                desc = when (descAny) {
                    is String -> descAny.trim()
                    is JSONObject -> descAny.optString("value", "").trim()
                    else -> ""
                }
            }
        }
        BookRichInfo(
            title = title,
            author = author,
            publishYear = year,
            genre = genre,
            description = stripHtml(desc),
            sourceLabel = "OpenLibrary"
        )
    }.getOrNull()

    private fun fetchWikiSummary(lang: String, title: String, author: String): String? {
        val queries = listOfNotNull(
            if (author.isNotBlank()) "$title $author" else null,
            "$title (powieść)",
            title
        ).distinct()

        for (q in queries) {
            val res = queryWiki(lang, q)
            if (!res.isNullOrBlank() && res.length >= 60) return res
        }
        return null
    }

    private fun queryWiki(lang: String, query: String): String? = runCatching {
        val searchUrl = "https://$lang.wikipedia.org/w/api.php?action=opensearch&search=${encode(query)}&limit=3&namespace=0&format=json"
        val body = httpGet(searchUrl) ?: return null
        val titles = JSONArray(body).optJSONArray(1) ?: return null
        if (titles.length() == 0) return null
        val pageTitle = titles.optString(0, "").trim()
        if (pageTitle.isBlank()) return null

        val encodedTitle = URLEncoder.encode(pageTitle.replace(' ', '_'), "UTF-8").replace("+", "%20")
        val summaryBody = httpGet("https://$lang.wikipedia.org/api/rest_v1/page/summary/$encodedTitle") ?: return null
        val obj = JSONObject(summaryBody)
        if (obj.optString("type") == "disambiguation") return null
        obj.optString("extract", "").trim().takeIf { it.isNotBlank() }
    }.getOrNull()

    private fun writeCache(file: File, info: BookRichInfo) {
        quietly {
            val obj = JSONObject().apply {
                put("year", info.publishYear)
                put("genre", info.genre)
                put("publisher", info.publisher)
                put("desc", info.description)
                put("source", info.sourceLabel)
            }
            file.writeText(obj.toString())
        }
    }

    private fun parseCache(file: File, local: BookRichInfo): BookRichInfo? = runCatching {
        val obj = JSONObject(file.readText())
        local.copy(
            publishYear = obj.optString("year", ""),
            genre = obj.optString("genre", ""),
            publisher = obj.optString("publisher", ""),
            description = obj.optString("desc", ""),
            sourceLabel = obj.optString("source", "")
        )
    }.getOrNull()

    private fun httpGet(urlStr: String): String? {
        val conn = (URL(urlStr).openConnection() as HttpURLConnection).apply {
            connectTimeout = 5_000
            readTimeout = 6_000
            requestMethod = "GET"
            setRequestProperty("User-Agent", AppHttp.USER_AGENT)
            setRequestProperty("Accept", "application/json")
        }
        return try {
            if (conn.responseCode in 200..299) {
                conn.inputStream.bufferedReader().use { it.readText() }
            } else null
        } finally {
            conn.disconnect()
        }
    }

    private fun encode(s: String): String = URLEncoder.encode(s, "UTF-8")

    private fun cacheKey(author: String, title: String): String {
        val md = MessageDigest.getInstance("SHA-256")
        val bytes = md.digest("${author.lowercase()}|${title.lowercase()}".toByteArray())
        return bytes.take(12).joinToString("") { "%02x".format(it) }
    }

    companion object {
        private val HTML_TAG_REGEX = Regex("<[^>]+>")
        private val BOOK_NOISE_REGEX = Regex(
            """\s*[\(\[](?:audiobook[^)\]]*|mp3[^)\]]*|m4b[^)\]]*|czyta[^)\]]*|lektor[^)\]]*|pl|polski|\d{4})[\)\]]""",
            RegexOption.IGNORE_CASE
        )

        internal fun cleanBookTitleForSearch(raw: String): String =
            BOOK_NOISE_REGEX.replace(raw.trim(), "").replace('_', ' ').trim()

        internal fun stripHtml(raw: String): String =
            HTML_TAG_REGEX.replace(raw, " ")
                .replace("&nbsp;", " ")
                .replace("&quot;", "\"")
                .replace("&amp;", "&")
                .replace(Regex("\\s+"), " ")
                .trim()
    }
}
