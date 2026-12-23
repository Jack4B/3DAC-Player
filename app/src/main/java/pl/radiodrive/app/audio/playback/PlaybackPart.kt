package pl.radiodrive.app.audio.playback

import android.os.Handler
import androidx.annotation.OptIn
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.session.MediaLibraryService.MediaLibrarySession
import kotlinx.coroutines.CoroutineScope
import pl.radiodrive.app.RadioDriveApp
import pl.radiodrive.app.audio.AlarmPlayback
import pl.radiodrive.app.audio.EpisodePlayback
import pl.radiodrive.app.audio.LibraryBrowser
import pl.radiodrive.app.audio.LibraryMediaItems
import pl.radiodrive.app.audio.ListeningRecorder
import pl.radiodrive.app.audio.PlaceTracker
import pl.radiodrive.app.audio.RadioMediaService
import pl.radiodrive.app.audio.RadioPlayback
import pl.radiodrive.app.audio.SleepTimerControl
import pl.radiodrive.app.audio.TrueCrossfadeController
import pl.radiodrive.app.model.AppSettings

/**
 * One part of the playback service. What the parts share is under the same names in all of them;
 * it is read each time, because it changes while the service runs. Everything is on the main thread,
 * unless a part says otherwise.
 */
@OptIn(UnstableApi::class)
internal abstract class PlaybackPart(protected val parts: PlaybackParts) {
    protected val service: RadioMediaService get() = parts.service
    protected val app: RadioDriveApp get() = parts.app
    protected val serviceScope: CoroutineScope get() = parts.scope
    protected val mainHandler: Handler get() = parts.handler
    protected val currentSettings: AppSettings get() = parts.settings

    protected val radio: RadioPlayback get() = parts.radio
    protected val radioPlayer: ExoPlayer get() = parts.radio.player
    protected val localPlayer: ExoPlayer get() = parts.localPlayer
    protected val sessionLocalPlayer: Player get() = parts.sessionLocalPlayer
    protected val trueCrossfade: TrueCrossfadeController get() = parts.trueCrossfade
    protected val mediaLibrarySession: MediaLibrarySession? get() = parts.mediaSession

    protected val queue: QueuePlayback get() = parts.queue
    protected val books: BookPlayback get() = parts.books
    protected val episodes: EpisodePlayback get() = parts.episodes
    protected val sound: SoundSettings get() = parts.sound
    protected val lastSession: LastSession get() = parts.lastSession
    protected val saved: SavedState get() = parts.saved
    protected val starter: PlaybackStarter get() = parts.starter
    protected val transport: Transport get() = parts.transport
    protected val abLoop: AbLoop get() = parts.abLoop
    protected val ticker: ProgressTicker get() = parts.ticker

    protected val library: LibraryBrowser get() = parts.library
    protected val mediaItems: LibraryMediaItems get() = parts.mediaItems
    protected val places: PlaceTracker get() = parts.places
    protected val listening: ListeningRecorder get() = parts.listening
    protected val sleepTimer: SleepTimerControl get() = parts.sleepTimer
    protected val alarm: AlarmPlayback get() = parts.alarm
}
