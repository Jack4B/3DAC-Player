package pl.radiodrive.app.data

import android.content.ContentProvider
import android.content.ContentValues
import android.content.Context
import android.database.Cursor
import android.net.Uri
import android.os.ParcelFileDescriptor
import androidx.core.net.toUri
import java.io.File
import java.io.FileNotFoundException

/**
 * Read-only access to the app's artwork cache (filesDir/artwork_cache/<hash>.jpg) for media
 * controllers in other processes: Android Auto, system UI, Bluetooth/AVRCP cover art.
 * Only plain file names inside that directory are served; nothing else in the app is reachable.
 */
class ArtworkProvider : ContentProvider() {

    override fun onCreate(): Boolean = true

    override fun openFile(uri: Uri, mode: String): ParcelFileDescriptor {
        if (mode != "r") throw SecurityException("Artwork is read-only")
        val ctx = context ?: throw FileNotFoundException()
        val file = resolve(ctx, uri) ?: throw FileNotFoundException(uri.toString())
        return ParcelFileDescriptor.open(file, ParcelFileDescriptor.MODE_READ_ONLY)
    }

    override fun getType(uri: Uri): String = "image/jpeg"

    override fun query(uri: Uri, projection: Array<out String>?, selection: String?, selectionArgs: Array<out String>?, sortOrder: String?): Cursor? = null
    override fun insert(uri: Uri, values: ContentValues?): Uri? = null
    override fun delete(uri: Uri, selection: String?, selectionArgs: Array<out String>?): Int = 0
    override fun update(uri: Uri, values: ContentValues?, selection: String?, selectionArgs: Array<out String>?): Int = 0

    companion object {
        private const val DIR = "artwork_cache"
        private val SAFE_NAME = Regex("^[A-Za-z0-9_\\-]+\\.(jpg|jpeg|png|webp)$")

        fun authority(context: Context) = "${context.packageName}.artwork"

        /** Cache file for a provider uri, or null when the name is not a plain cached artwork file. */
        internal fun resolve(context: Context, uri: Uri): File? {
            val name = uri.lastPathSegment ?: return null
            if (uri.pathSegments.size != 1 || !SAFE_NAME.matches(name)) return null
            val dir = File(context.filesDir, DIR).canonicalFile
            val file = File(dir, name).canonicalFile
            if (file.parentFile != dir || !file.isFile) return null
            return file
        }

        /**
         * Artwork uri for a stored artwork value: http(s) urls pass through, files in the artwork
         * cache become content:// uris (readable by Android Auto), other local files a file:// uri
         * (usable in-process by the notification bitmap loader). Blank -> null.
         */
        fun uriFor(context: Context, artwork: String?): Uri? {
            if (artwork.isNullOrBlank()) return null
            if (artwork.startsWith("http://") || artwork.startsWith("https://") || artwork.startsWith("content://")) {
                return YouTubeArtwork.withoutBars(artwork).toUri()
            }
            val file = File(artwork.removePrefix("file://"))
            val dir = File(context.filesDir, DIR)
            return if (file.parentFile?.absolutePath == dir.absolutePath && SAFE_NAME.matches(file.name)) {
                Uri.Builder().scheme("content").authority(authority(context)).appendPath(file.name).build()
            } else if (file.isAbsolute) {
                Uri.fromFile(file)
            } else null
        }
    }
}
