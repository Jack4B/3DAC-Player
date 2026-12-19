package pl.radiodrive.app.util

/**
 * Best-effort call whose failure does not matter (releasing a codec, unregistering a receiver…).
 * Same semantics as a `runCatching { }` statement, without a discarded [Result].
 */
inline fun quietly(block: () -> Unit) {
    try {
        block()
    } catch (_: Throwable) {
        // Intentionally ignored.
    }
}
