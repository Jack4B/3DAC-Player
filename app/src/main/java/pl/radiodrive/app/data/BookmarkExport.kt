package pl.radiodrive.app.data

import pl.radiodrive.app.model.Audiobook
import pl.radiodrive.app.model.AudiobookBookmark
import pl.radiodrive.app.util.TimeFormatters

/** Bookmark export (plain text to share) and the Android Auto "bookmark:" media id format. */
object BookmarkExport {
    fun toText(book: Audiobook): String = buildString {
        append(book.title)
        if (book.author.isNotBlank()) append(" — ").append(book.author)
        append("\nZakładki (").append(book.bookmarks.size).append(")\n")
        book.bookmarks.sortedWith(compareBy({ it.chapterIndex }, { it.positionMs })).forEach { bm ->
            append("\n• ").append(bm.chapterTitle).append(" · ").append(TimeFormatters.formatTimestamp(bm.positionMs))
            if (bm.note.isNotBlank()) append("\n  ").append(bm.note)
        }
        append('\n')
    }

    fun mediaId(bm: AudiobookBookmark): String = "bookmark:${bm.chapterIndex}:${bm.positionMs}:${bm.audiobookId}"

    /** (audiobookId, chapterIndex, positionMs) or null. */
    fun parseMediaId(mediaId: String): Triple<String, Int, Long>? {
        val parts = mediaId.removePrefix("bookmark:").split(':', limit = 3)
        if (!mediaId.startsWith("bookmark:") || parts.size != 3) return null
        val ch = parts[0].toIntOrNull() ?: return null
        val pos = parts[1].toLongOrNull() ?: return null
        return Triple(parts[2].ifBlank { return null }, ch, pos)
    }
}
