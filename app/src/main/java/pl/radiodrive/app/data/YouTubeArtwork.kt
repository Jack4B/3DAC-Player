package pl.radiodrive.app.data

/**
 * YouTube's feed gives a 4:3 picture (480×360) with black bars above and below the 16:9 frame.
 * Lists and widgets crop the bars away, the player asks for the sharper 16:9 picture.
 */
object YouTubeArtwork {
    private val LETTERBOXED = Regex("""^https://i\d*\.ytimg\.com/vi(?:_webp)?/([\w-]{11})/(?:hq|sd)?default(?:_live)?\.(?:jpg|webp)""")
    private val ANY_VIDEO = Regex("""^https://i\d*\.ytimg\.com/vi(?:_webp)?/([\w-]{11})/""")

    fun feedThumbnail(videoId: String): String = "https://i.ytimg.com/vi/$videoId/hqdefault.jpg"

    /** The picture has black bars above and below. */
    fun isLetterboxed(url: String): Boolean = LETTERBOXED.containsMatchIn(url)

    /** The picture is a video's thumbnail, wide by nature (not a channel's avatar). */
    fun isVideoThumbnail(url: String): Boolean = ANY_VIDEO.containsMatchIn(url)

    /** The plain 16:9 picture every video has, for the system's own surfaces (notification, Android Auto). */
    fun withoutBars(url: String): String =
        LETTERBOXED.find(url)?.groupValues?.get(1)?.let { "https://i.ytimg.com/vi/$it/mqdefault.jpg" } ?: url

    /** The 1280×720 picture; older videos may not have it, so keep the original as a fallback. */
    fun wide(url: String): String =
        ANY_VIDEO.find(url)?.groupValues?.get(1)?.let { "https://i.ytimg.com/vi/$it/hq720.jpg" } ?: url
}
