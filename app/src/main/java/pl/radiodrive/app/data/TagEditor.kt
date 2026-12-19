package pl.radiodrive.app.data

import android.content.Context
import android.net.Uri
import org.jaudiotagger.audio.AudioFileIO
import org.jaudiotagger.tag.FieldKey
import org.jaudiotagger.tag.TagOptionSingleton
import java.io.File
import java.util.logging.Level
import java.util.logging.Logger
import pl.radiodrive.app.util.quietly

/** The tags the editor shows. Empty strings mean "not set". */
data class TrackTags(
    val title: String = "",
    val artist: String = "",
    val album: String = "",
    val albumArtist: String = "",
    val trackNumber: String = "",
    val year: String = "",
    val genre: String = ""
)

/**
 * Reads and writes tags inside audio files (FLAC, MP3, M4A, OGG, OPUS, WAV). Library folders are
 * SAF documents, so the file is copied to the cache, edited there and written back in place.
 */
object TagEditor {
    val SUPPORTED = setOf("flac", "mp3", "m4a", "m4b", "mp4", "aac", "ogg", "opus", "wav", "aif", "aiff", "wma", "dsf")

    init {
        TagOptionSingleton.getInstance().isAndroid = true
        Logger.getLogger("org.jaudiotagger").level = Level.OFF
    }

    fun extensionOf(fileName: String): String = fileName.substringAfterLast('.', "").lowercase()

    fun isSupported(fileName: String): Boolean = extensionOf(fileName) in SUPPORTED

    /** Reads tags straight from a local file (pure JVM, used by tests too). */
    fun readFile(file: File): TrackTags {
        val tag = AudioFileIO.read(file).tag ?: return TrackTags()
        fun f(key: FieldKey) = runCatching { tag.getFirst(key) }.getOrNull().orEmpty().trim()
        return TrackTags(
            title = f(FieldKey.TITLE),
            artist = f(FieldKey.ARTIST),
            album = f(FieldKey.ALBUM),
            albumArtist = f(FieldKey.ALBUM_ARTIST),
            trackNumber = f(FieldKey.TRACK),
            year = f(FieldKey.YEAR),
            genre = f(FieldKey.GENRE)
        )
    }

    /** Writes [tags] into a local file; blank values remove the field. */
    fun writeFile(file: File, tags: TrackTags) {
        val audio = AudioFileIO.read(file)
        val tag = audio.tagOrCreateAndSetDefault
        fun set(key: FieldKey, value: String) {
            val v = value.trim()
            if (v.isEmpty()) quietly { tag.deleteField(key) } else tag.setField(key, v)
        }
        set(FieldKey.TITLE, tags.title)
        set(FieldKey.ARTIST, tags.artist)
        set(FieldKey.ALBUM, tags.album)
        set(FieldKey.ALBUM_ARTIST, tags.albumArtist)
        set(FieldKey.TRACK, tags.trackNumber.filter { it.isDigit() })
        set(FieldKey.YEAR, tags.year)
        set(FieldKey.GENRE, tags.genre)
        audio.commit()
    }

    private fun cacheCopy(context: Context, uri: Uri, fileName: String): File {
        val dir = File(context.cacheDir, "tag_edit").apply { mkdirs() }
        dir.listFiles()?.forEach { it.delete() }
        val file = File(dir, "edit.${extensionOf(fileName).ifBlank { "bin" }}")
        context.contentResolver.openInputStream(uri)?.use { input -> file.outputStream().use { input.copyTo(it) } }
            ?: throw IllegalStateException("Nie można otworzyć pliku")
        return file
    }

    /** Reads the tags of a library file. Call off the main thread. */
    fun read(context: Context, uri: Uri, fileName: String): TrackTags {
        val file = cacheCopy(context, uri, fileName)
        try {
            return readFile(file)
        } finally {
            file.delete()
        }
    }

    /**
     * Writes the tags into a library file. The edited copy is checked (it must read back) before it
     * replaces the original. Call off the main thread.
     */
    fun write(context: Context, uri: Uri, fileName: String, tags: TrackTags) {
        require(isSupported(fileName)) { "Ten format nie obsługuje edycji tagów" }
        val file = cacheCopy(context, uri, fileName)
        try {
            writeFile(file, tags)
            check(readFile(file).title == tags.title.trim()) { "Zapis tagów nie powiódł się" }
            context.contentResolver.openOutputStream(uri, "wt")?.use { out -> file.inputStream().use { it.copyTo(out) } }
                ?: throw IllegalStateException("Brak uprawnień do zapisu w tym folderze")
        } finally {
            file.delete()
        }
    }
}
