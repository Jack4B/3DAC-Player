package pl.radiodrive.app.audio

import pl.radiodrive.app.model.OfflineTrack

/**
 * Decides when the crossfade envelope must stay off so ExoPlayer's native gapless playback is kept:
 * consecutive tracks of the same album (live albums, DJ mixes, classical movements) flow into each other.
 */
object GaplessPolicy {
    fun isContinuous(current: OfflineTrack?, next: OfflineTrack?): Boolean {
        if (current == null || next == null) return false
        if (current.album.isBlank() || !current.album.equals(next.album, ignoreCase = true)) return false
        if (current.folderUriString != next.folderUriString) return false
        return current.trackNumber > 0 && next.trackNumber == current.trackNumber + 1
    }
}
