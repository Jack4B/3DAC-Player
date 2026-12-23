package pl.radiodrive.app.audio

import android.content.Context
import androidx.media3.common.Player
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import pl.radiodrive.app.data.SmartLibraryEngine
import pl.radiodrive.app.model.AppSettings
import pl.radiodrive.app.model.PlaybackSource
import pl.radiodrive.app.system.ShakeListener

/** The sleep timer: counts down, fades out in the last half a minute and stops; a shake adds 10 minutes. */
internal class SleepTimerControl(
    private val context: Context,
    private val scope: CoroutineScope,
    private val host: Host
) {
    interface Host {
        val player: Player
        val radio: RadioPlayback
        val episodes: EpisodePlayback
        val settings: AppSettings
        fun saveBookProgress()
        /** The sound is about to stop although nobody pressed pause. */
        fun beforeStop()
    }

    private var sleepTimerJob: Job? = null

    /** Stop when the chapter or song that plays now ends. */
    var atEndOfItem = false
    @Volatile private var sleepExtendRequested = false
    private val sleepShakeListener by lazy {
        ShakeListener(context) { sleepExtendRequested = true }
    }

    /** Minutes, [SleepTimer.END_OF_ITEM], or 0 to switch it off. */
    fun set(minutes: Int) {
        sleepTimerJob?.cancel()
        sleepShakeListener.unregister()
        sleepExtendRequested = false
        atEndOfItem = false
        host.episodes.cancelSleepAtChapterEnd()
        // Always restore full volume if cancelling/changing an active fade-out
        host.player.volume = 1f
        host.radio.setVolume(1f)

        if (minutes == SleepTimer.END_OF_ITEM) {
            // "End of chapter" (audiobooks) / "end of track" (music) sleep timer, -1 in UI state
            atEndOfItem = true
            PlaybackEngineBridge.updateSnapshot { it.copy(sleepTimerRemainingSec = SleepTimer.END_OF_ITEM) }
            return
        }
        if (minutes <= 0) {
            PlaybackEngineBridge.updateSnapshot { it.copy(sleepTimerRemainingSec = 0) }
            return
        }
        sleepTimerJob = scope.launch {
            var remaining = minutes * 60
            val fadeWindowSec = 30
            while (remaining > 0 && isActive) {
                // Last minute: a shake adds 10 minutes and cancels the fade-out.
                if (remaining <= 60 && host.settings.sleepShakeExtend) sleepShakeListener.register()
                if (sleepExtendRequested) {
                    sleepExtendRequested = false
                    sleepShakeListener.unregister()
                    remaining += 10 * 60
                    host.player.volume = 1f
                    host.radio.setVolume(1f)
                }
                PlaybackEngineBridge.updateSnapshot { it.copy(sleepTimerRemainingSec = remaining) }
                if (remaining <= fadeWindowSec) {
                    val vol = SmartLibraryEngine.computeSleepFadeVolume(remaining, fadeWindowSec)
                    val src = PlaybackEngineBridge.snapshot.value.activeSource
                    if (src == PlaybackSource.RADIO) {
                        host.radio.setVolume(vol)
                    } else {
                        host.player.volume = vol
                    }
                }
                delay(1000L)
                remaining--
            }
            sleepShakeListener.unregister()
            if (isActive) {
                PlaybackEngineBridge.updateSnapshot { it.copy(sleepTimerRemainingSec = 0) }
                host.beforeStop()
                val src = PlaybackEngineBridge.snapshot.value.activeSource
                if (src == PlaybackSource.AUDIOBOOK) {
                    // Gently rewind 15s so the listener resumes right before drifting off
                    val rewound = (host.player.currentPosition - 15_000L).coerceAtLeast(0L)
                    host.player.seekTo(rewound)
                    host.saveBookProgress()
                    host.player.pause()
                    host.player.volume = 1f
                } else if (src == PlaybackSource.OFFLINE) {
                    host.player.pause()
                    host.player.volume = 1f
                } else {
                    host.radio.player.pause()
                    host.radio.setVolume(1f)
                }
            }
        }
    }

    fun release() {
        sleepTimerJob?.cancel()
        sleepShakeListener.unregister()
    }
}
