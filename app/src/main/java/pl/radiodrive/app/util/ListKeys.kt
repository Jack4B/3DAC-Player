package pl.radiodrive.app.util

/**
 * Keys for a list on the screen that stay with their items when the order changes, so the rows move
 * instead of jumping. The same item twice gets "id", "id#2"…, because keys have to be unique.
 */
inline fun <T> List<T>.stableKeys(prefix: String = "", id: (T) -> String): List<String> {
    val seen = HashMap<String, Int>(size)
    return map { item ->
        val key = prefix + id(item)
        val n = (seen[key] ?: 0) + 1
        seen[key] = n
        if (n == 1) key else "$key#$n"
    }
}
