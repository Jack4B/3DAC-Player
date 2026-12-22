package pl.radiodrive.app.data

import org.json.JSONArray
import org.json.JSONObject

/** Audiobook progress entry stored in a backup; matched back by id, then by title + author. */
data class AudiobookProgressBackup(
    val id: String,
    val title: String,
    val author: String,
    val chapterIndex: Int,
    val positionMs: Long,
    val playbackSpeed: Float,
    val isCompleted: Boolean,
    val lastPlayedAtMs: Long,
    val bookmarks: List<BookmarkBackup>,
    /** How many chapters the book had (0 = not known) and the position counted from its start. */
    val chapterCount: Int = 0,
    val wholeMs: Long = 0L
)

data class BookmarkBackup(
    val chapterIndex: Int,
    val chapterTitle: String,
    val positionMs: Long,
    val note: String,
    val wholeMs: Long = 0L
)

data class AppBackup(
    val appVersion: String,
    val createdAtMs: Long,
    /** Raw DataStore values: Boolean, Int, Long, Float, Double, String or Set<String>. */
    val preferences: Map<String, Any>,
    val audiobooks: List<AudiobookProgressBackup>
)

/**
 * JSON (de)serializer for the user backup file. Pure Kotlin + org.json so it is unit-testable.
 * Device-bound values (SAF folder grants, last session) are never written: persisted URI permissions
 * do not survive a reinstall, so those folders must be picked again after restoring.
 */
object BackupCodec {
    const val FORMAT = "3dac-player-backup"
    const val FORMAT_VERSION = 1

    val DEVICE_BOUND_KEYS = setOf(
        "offline_folder_uris",
        "audiobook_folder_uris",
        "fallback_folder_uri",
        "last_session_state_json"
    )

    fun encode(backup: AppBackup): String {
        val prefs = JSONObject()
        backup.preferences
            .filterKeys { it !in DEVICE_BOUND_KEYS }
            .toSortedMap()
            .forEach { (key, value) -> encodeValue(value)?.let { prefs.put(key, it) } }

        val books = JSONArray()
        backup.audiobooks.forEach { b ->
            books.put(JSONObject().apply {
                put("id", b.id)
                put("title", b.title)
                put("author", b.author)
                put("chapterIndex", b.chapterIndex)
                put("positionMs", b.positionMs)
                put("playbackSpeed", b.playbackSpeed.toDouble())
                put("isCompleted", b.isCompleted)
                put("lastPlayedAtMs", b.lastPlayedAtMs)
                put("chapterCount", b.chapterCount)
                put("wholeMs", b.wholeMs)
                put("bookmarks", JSONArray().apply {
                    b.bookmarks.forEach { bm ->
                        put(JSONObject().apply {
                            put("chapterIndex", bm.chapterIndex)
                            put("chapterTitle", bm.chapterTitle)
                            put("positionMs", bm.positionMs)
                            put("note", bm.note)
                            put("wholeMs", bm.wholeMs)
                        })
                    }
                })
            })
        }

        return JSONObject().apply {
            put("format", FORMAT)
            put("formatVersion", FORMAT_VERSION)
            put("appVersion", backup.appVersion)
            put("createdAtMs", backup.createdAtMs)
            put("preferences", prefs)
            put("audiobooks", books)
        }.toString(2)
    }

    /** @throws IllegalArgumentException when the file is not a 3DAC Player backup. */
    fun decode(json: String): AppBackup {
        val root = runCatching { JSONObject(json) }.getOrElse { throw IllegalArgumentException("To nie jest plik JSON.") }
        require(root.optString("format") == FORMAT) { "To nie jest kopia zapasowa 3DAC Player." }
        require(root.optInt("formatVersion", 0) in 1..FORMAT_VERSION) { "Kopia pochodzi z nowszej wersji aplikacji." }

        val prefs = mutableMapOf<String, Any>()
        root.optJSONObject("preferences")?.let { obj ->
            obj.keys().forEach { key ->
                if (key in DEVICE_BOUND_KEYS) return@forEach
                obj.optJSONObject(key)?.let { decodeValue(it) }?.let { prefs[key] = it }
            }
        }

        val books = mutableListOf<AudiobookProgressBackup>()
        root.optJSONArray("audiobooks")?.let { arr ->
            for (i in 0 until arr.length()) {
                val o = arr.optJSONObject(i) ?: continue
                val bms = mutableListOf<BookmarkBackup>()
                o.optJSONArray("bookmarks")?.let { ba ->
                    for (j in 0 until ba.length()) {
                        val bo = ba.optJSONObject(j) ?: continue
                        bms += BookmarkBackup(
                            chapterIndex = bo.optInt("chapterIndex"),
                            chapterTitle = bo.optString("chapterTitle"),
                            positionMs = bo.optLong("positionMs"),
                            note = bo.optString("note"),
                            wholeMs = bo.optLong("wholeMs")
                        )
                    }
                }
                books += AudiobookProgressBackup(
                    id = o.optString("id"),
                    title = o.optString("title"),
                    author = o.optString("author"),
                    chapterIndex = o.optInt("chapterIndex"),
                    positionMs = o.optLong("positionMs"),
                    playbackSpeed = o.optDouble("playbackSpeed", 1.0).toFloat(),
                    isCompleted = o.optBoolean("isCompleted"),
                    lastPlayedAtMs = o.optLong("lastPlayedAtMs"),
                    bookmarks = bms,
                    chapterCount = o.optInt("chapterCount"),
                    wholeMs = o.optLong("wholeMs")
                )
            }
        }
        return AppBackup(
            appVersion = root.optString("appVersion"),
            createdAtMs = root.optLong("createdAtMs"),
            preferences = prefs,
            audiobooks = books
        )
    }

    /** Index of the matching library book: same id first, otherwise same normalized title + author. */
    fun findMatchingBookIndex(entry: AudiobookProgressBackup, ids: List<String>, titlesAuthors: List<Pair<String, String>>): Int {
        val byId = ids.indexOf(entry.id)
        if (byId >= 0) return byId
        val t = norm(entry.title)
        val a = norm(entry.author)
        return titlesAuthors.indexOfFirst { (title, author) -> norm(title) == t && norm(author) == a }
    }

    private fun norm(s: String) = s.trim().lowercase().replace(Regex("\\s+"), " ")

    private fun encodeValue(value: Any): JSONObject? = when (value) {
        is Boolean -> JSONObject().put("t", "bool").put("v", value)
        is Int -> JSONObject().put("t", "int").put("v", value)
        is Long -> JSONObject().put("t", "long").put("v", value)
        is Float -> JSONObject().put("t", "float").put("v", value.toDouble())
        is Double -> JSONObject().put("t", "double").put("v", value)
        is String -> JSONObject().put("t", "string").put("v", value)
        is Set<*> -> JSONObject().put("t", "set").put("v", JSONArray(value.filterIsInstance<String>().sorted()))
        else -> null
    }

    private fun decodeValue(o: JSONObject): Any? = when (o.optString("t")) {
        "bool" -> o.optBoolean("v")
        "int" -> o.optInt("v")
        "long" -> o.optLong("v")
        "float" -> o.optDouble("v").toFloat()
        "double" -> o.optDouble("v")
        "string" -> o.optString("v")
        "set" -> o.optJSONArray("v")?.let { a -> (0 until a.length()).map { a.optString(it) }.toSet() }
        else -> null
    }
}
