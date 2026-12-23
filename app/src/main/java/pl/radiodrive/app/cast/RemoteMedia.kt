package pl.radiodrive.app.cast

import pl.radiodrive.app.audio.RadioSong
import pl.radiodrive.app.audio.ServicePlaybackSnapshot
import pl.radiodrive.app.model.PlaybackSource

/** What is sent to a TV / speaker: either a public http(s) url, or a file on the phone served over Wi‑Fi. */
data class RemoteMedia(
    /** http(s) url, or a content:// / file:// uri that [MediaShareServer] has to serve. */
    val uri: String,
    val title: String,
    val subtitle: String = "",
    val mimeType: String = "audio/mpeg",
    val startPositionMs: Long = 0L,
    val isLive: Boolean = false,
    val artworkUrl: String = ""
) {
    val isLocal: Boolean get() = !uri.startsWith("http://") && !uri.startsWith("https://")

    companion object {
        /** The item playing now, as a remote device can take it over. */
        fun fromSnapshot(s: ServicePlaybackSnapshot): RemoteMedia? = when (s.activeSource) {
            PlaybackSource.RADIO -> s.currentStation?.let { st ->
                RemoteMedia(
                    uri = st.streamUrl,
                    title = st.name,
                    subtitle = RadioSong.playing(st, s.liveTitle, s.liveSubtitle, s.adGuard.isSkippingAd) ?: st.subtitle,
                    mimeType = mimeFor(st.streamUrl, live = true),
                    isLive = true,
                    artworkUrl = st.faviconUrl.takeIf { it.startsWith("http") }.orEmpty()
                )
            }
            PlaybackSource.OFFLINE -> s.currentTrack?.let { t ->
                RemoteMedia(
                    uri = t.uriString,
                    title = t.title.ifBlank { t.fileName },
                    subtitle = t.artist,
                    mimeType = mimeFor(t.fileName.ifBlank { t.uriString }),
                    startPositionMs = s.positionMs.coerceAtLeast(0L),
                    artworkUrl = t.artworkPath.takeIf { it.startsWith("http") }.orEmpty()
                )
            }
            PlaybackSource.AUDIOBOOK -> s.currentAudiobook?.let { b ->
                val ch = b.chapters.getOrNull(s.currentChapterIndex) ?: return@let null
                // A chapter inside one big file starts at its clip offset.
                val offset = ch.clipRange?.first ?: 0L
                RemoteMedia(
                    uri = ch.fileUri,
                    title = ch.title,
                    subtitle = listOf(b.title, b.author).filter { it.isNotBlank() }.joinToString(" · "),
                    mimeType = mimeFor(ch.fileUri),
                    startPositionMs = offset + s.positionMs.coerceAtLeast(0L)
                )
            }
        }

        fun mimeFor(nameOrUrl: String, live: Boolean = false): String {
            val path = nameOrUrl.substringBefore('?').substringBefore('#').lowercase()
            val ext = path.substringAfterLast('.', "")
            return when {
                ext == "m3u8" -> "application/x-mpegURL"
                ext == "flac" -> "audio/flac"
                ext in setOf("m4a", "m4b", "mp4", "aac") && !live -> "audio/mp4"
                ext == "aac" -> "audio/aac"
                ext == "ogg" || ext == "oga" -> "audio/ogg"
                ext == "opus" -> "audio/ogg"
                ext == "wav" -> "audio/wav"
                else -> "audio/mpeg"
            }
        }
    }
}
