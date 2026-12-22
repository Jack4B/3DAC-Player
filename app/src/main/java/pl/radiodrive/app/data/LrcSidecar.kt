package pl.radiodrive.app.data

import java.nio.ByteBuffer
import java.nio.charset.CharacterCodingException
import java.nio.charset.Charset
import java.nio.charset.CodingErrorAction

/** Pure helpers for local ".lrc" sidecar files (unit-testable, no Android dependencies). */
object LrcSidecar {

    /** "primary:Music/Album/01 Song.flac" -> "primary:Music/Album/01 Song"; null when there is no extension. */
    fun siblingBaseId(documentId: String): String? {
        val slash = documentId.lastIndexOf('/')
        val dot = documentId.lastIndexOf('.')
        return if (dot > slash + 1) documentId.substring(0, dot) else null
    }

    /** UTF-8 (with/without BOM) first, falling back to Windows-1250, common for Polish .lrc files. */
    fun decode(bytes: ByteArray): String {
        val body = if (bytes.size >= 3 && bytes[0] == 0xEF.toByte() && bytes[1] == 0xBB.toByte() && bytes[2] == 0xBF.toByte()) {
            bytes.copyOfRange(3, bytes.size)
        } else bytes
        return try {
            Charsets.UTF_8.newDecoder()
                .onMalformedInput(CodingErrorAction.REPORT)
                .onUnmappableCharacter(CodingErrorAction.REPORT)
                .decode(ByteBuffer.wrap(body))
                .toString()
        } catch (_: CharacterCodingException) {
            String(body, Charset.forName("windows-1250"))
        }
    }

    fun toResult(text: String, title: String, artist: String, album: String): LyricsResult? {
        if (text.isBlank()) return null
        val synced = LrcParser.parseLrc(text)
        val plain = if (synced.isNotEmpty()) "" else text
            .lines()
            .filterNot { it.trim().matches(Regex("""^\[[a-zA-Z]+:.*]$""")) } // drop [ar:], [ti:] tags
            .joinToString("\n")
            .trim()
        if (synced.isEmpty() && plain.isBlank()) return null
        return LyricsResult(
            trackTitle = title,
            artistName = artist,
            albumName = album,
            syncedLines = synced,
            plainLyrics = plain,
            sourceLabel = "Plik .lrc z folderu"
        )
    }
}
