package pl.radiodrive.app.audio.playback

import androidx.annotation.OptIn
import androidx.media3.common.util.UnstableApi
import pl.radiodrive.app.audio.PlaybackEngineBridge
import pl.radiodrive.app.model.PlaybackSource

/** Repeats a fragment chosen by hand, from A to B. */
@OptIn(UnstableApi::class)
internal class AbLoop(parts: PlaybackParts) : PlaybackPart(parts) {
    var abLoopStartMs: Long? = null
    var abLoopEndMs: Long? = null

    fun cycleAbLoop() {
        val src = PlaybackEngineBridge.snapshot.value.activeSource
        if (src != PlaybackSource.OFFLINE && src != PlaybackSource.AUDIOBOOK) return
        val pos = localPlayer.currentPosition.coerceAtLeast(0L)
        val curA = abLoopStartMs
        val curB = abLoopEndMs
        when {
            curA == null -> {
                abLoopStartMs = pos
                abLoopEndMs = null
            }
            curB == null -> {
                if (pos > curA + 1000L) {
                    abLoopEndMs = pos
                    localPlayer.seekTo(curA)
                } else {
                    // Too close to A: shift A forward or clear
                    abLoopStartMs = null
                    abLoopEndMs = null
                }
            }
            else -> {
                abLoopStartMs = null
                abLoopEndMs = null
            }
        }
        PlaybackEngineBridge.updateSnapshot {
            it.copy(abLoopStartMs = abLoopStartMs, abLoopEndMs = abLoopEndMs)
        }
    }

    fun clearAbLoop() {
        if (abLoopStartMs == null && abLoopEndMs == null) return
        abLoopStartMs = null
        abLoopEndMs = null
        PlaybackEngineBridge.updateSnapshot {
            it.copy(abLoopStartMs = null, abLoopEndMs = null)
        }
    }
}
