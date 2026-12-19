package pl.radiodrive.app.audio

import java.io.ByteArrayOutputStream

/** Helpers for saving one song from the radio timeshift buffer as a file. */
object RadioSongClip {
    /** Extra audio kept before and after the ICY title change, which is rarely exact. */
    const val PAD_MS = 1_500L

    /** "Artist - Title" (the usual ICY form) → artist, title. */
    fun splitTitle(streamTitle: String): Pair<String?, String> {
        val t = streamTitle.trim()
        val i = t.indexOf(" - ")
        return if (i > 0 && i < t.length - 3) t.substring(0, i).trim() to t.substring(i + 3).trim() else null to t
    }

    fun fileName(streamTitle: String, ext: String): String {
        val safe = streamTitle.replace(Regex("[\\\\/:*?\"<>|\\p{Cntrl}]"), "").replace(Regex("\\s+"), " ").trim()
            .ifBlank { "Utwór z radia" }.take(90)
        return "$safe.$ext"
    }

    /** Byte range to save for [song], padded by [PAD_MS] on both sides and clamped to the buffer. */
    fun range(song: TimeshiftSong, bytesPerMs: Double, oldest: Long, newest: Long): LongRange {
        val pad = (bytesPerMs * PAD_MS).toLong()
        val from = (song.start - pad).coerceIn(oldest, newest)
        val to = (song.end + if (song.finished) pad else 0L).coerceIn(from, newest)
        return from until to
    }

    /** Minimal ID3v2.3 tag (title, artist, album) so the saved file shows its name in players. */
    fun id3v2(title: String, artist: String?, album: String?): ByteArray {
        val frames = ByteArrayOutputStream()
        fun frame(id: String, text: String?) {
            if (text.isNullOrBlank()) return
            val body = byteArrayOf(1) + byteArrayOf(0xFF.toByte(), 0xFE.toByte()) + text.toByteArray(Charsets.UTF_16LE)
            frames.write(id.toByteArray(Charsets.US_ASCII))
            val n = body.size
            frames.write(byteArrayOf((n ushr 24).toByte(), (n ushr 16).toByte(), (n ushr 8).toByte(), n.toByte()))
            frames.write(byteArrayOf(0, 0))
            frames.write(body)
        }
        frame("TIT2", title)
        frame("TPE1", artist)
        frame("TALB", album)
        val content = frames.toByteArray()
        val size = content.size
        val header = byteArrayOf(
            'I'.code.toByte(), 'D'.code.toByte(), '3'.code.toByte(), 3, 0, 0,
            ((size ushr 21) and 0x7F).toByte(), ((size ushr 14) and 0x7F).toByte(),
            ((size ushr 7) and 0x7F).toByte(), (size and 0x7F).toByte()
        )
        return header + content
    }
}
