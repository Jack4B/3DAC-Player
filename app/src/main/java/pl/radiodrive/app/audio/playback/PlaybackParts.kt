package pl.radiodrive.app.audio.playback

import android.os.Handler
import androidx.annotation.OptIn
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.session.MediaLibraryService.MediaLibrarySession
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.cancel
import pl.radiodrive.app.RadioDriveApp
import pl.radiodrive.app.audio.AlarmPlayback
import pl.radiodrive.app.audio.EpisodePlayback
import pl.radiodrive.app.audio.EpisodeTime
import pl.radiodrive.app.audio.EpisodeTimePlayer
import pl.radiodrive.app.audio.LibraryBrowser
import pl.radiodrive.app.audio.LibraryMediaItems
import pl.radiodrive.app.audio.LibrarySessionCallback
import pl.radiodrive.app.audio.ListeningRecorder
import pl.radiodrive.app.audio.PlaceTracker
import pl.radiodrive.app.audio.PlaybackEngineBridge
import pl.radiodrive.app.audio.RadioMediaService
import pl.radiodrive.app.audio.RadioPlayback
import pl.radiodrive.app.audio.SkippedSilenceMeter
import pl.radiodrive.app.audio.SleepTimerControl
import pl.radiodrive.app.audio.TrueCrossfadeController
import pl.radiodrive.app.audio.readSystemMusicVolumeFraction
import pl.radiodrive.app.model.AppSettings
import pl.radiodrive.app.model.OfflineTrack
import pl.radiodrive.app.model.PlaybackSource
import pl.radiodrive.app.model.RadioStation

/**
 * Everything the playback service is made of. [RadioMediaService] creates it and passes on what
 * Android and the app ask for; each part does one job and reaches the others through here.
 */
@OptIn(UnstableApi::class)
internal class PlaybackParts(val service: RadioMediaService, val app: RadioDriveApp, val handler: Handler, val scope: CoroutineScope) {
    var settings: AppSettings = AppSettings()
    var mediaSession: MediaLibrarySession? = null

    val saved = SavedState(this)
    val sound = SoundSettings(this)
    val queue = QueuePlayback(this)
    val books = BookPlayback(this)
    val transport = Transport(this)
    val abLoop = AbLoop(this)
    val lastSession = LastSession(this)
    val starter = PlaybackStarter(this)
    val outside = OutsideControls(this)
    val ticker = ProgressTicker(this)
    val wifi = WifiHold(service)

    val mediaItems = LibraryMediaItems(service)
    private val skippedSilence = SkippedSilenceMeter()

    val radio: RadioPlayback by lazy { RadioPlayback(service, LocalPlayers.audioAttributes, sound.radioAudiophileProcessor, radioHost) }

    private val localEvents = LocalPlayerEvents(this)

    /** Music, episodes and audiobooks. */
    val localPlayer: ExoPlayer by lazy {
        LocalPlayers.main(service, sound.audiophileProcessor, skippedSilence) { episodes.youTubeBuffering }.apply {
            addListener(localEvents)
            addAnalyticsListener(LocalPlayers.underrunLog { episodes.isYouTubeTrack(queue.currentOfflineQueue.getOrNull(currentMediaItemIndex)) })
        }
    }

    val trueCrossfade: TrueCrossfadeController by lazy {
        TrueCrossfadeController(
            localPlayer, LocalPlayers.crossfadeTail(service, sound.crossfadeTailProcessor), handler,
            sound.audiophileProcessor, sound.crossfadeTailProcessor
        )
    }

    /** [localPlayer] for the media session. */
    val sessionLocalPlayer: Player by lazy {
        EpisodeTimePlayer(localPlayer, object : EpisodeTime {
            private val track: OfflineTrack?
                get() = if (PlaybackEngineBridge.snapshot.value.activeSource != PlaybackSource.OFFLINE) null
                else queue.currentOfflineQueue.getOrNull(localPlayer.currentMediaItemIndex)
            override fun positionMs(): Long? = episodes.shownPositionMs(track)
            override fun durationMs(): Long? = episodes.shownDurationMs(track)
            override fun seekTo(positionMs: Long) = transport.seekTo(positionMs)
        })
    }

    val places by lazy {
        PlaceTracker(app, { saved.currentExtras }, { readSystemMusicVolumeFraction(sound.audioManager) }, { sound.activeDeviceKey })
    }

    val listening: ListeningRecorder by lazy { ListeningRecorder(app, localPlayer, skippedSilence, episodes) { queue.currentOfflineQueue } }

    val sleepTimer: SleepTimerControl = SleepTimerControl(service, scope, object : SleepTimerControl.Host {
        override val player get() = localPlayer
        override val radio get() = this@PlaybackParts.radio
        override val episodes get() = this@PlaybackParts.episodes
        override val settings get() = this@PlaybackParts.settings
        override fun saveBookProgress() = books.persistCurrentAudiobookProgress(force = true)
        override fun beforeStop() = places.stoppedByApp()
    })

    /** Episode playback: speed, skipping and the episode's own time. */
    val episodes: EpisodePlayback by lazy {
        EpisodePlayback(object : EpisodePlayback.Host {
            override val app get() = this@PlaybackParts.app
            override val player get() = localPlayer
            override val queue get() = this@PlaybackParts.queue.currentOfflineQueue
            override val extras get() = saved.currentExtras
            override val progress get() = saved.cachedPodcastProgress
            override val lastPlayed get() = saved.lastPlayedEpisodes()
            override val handler get() = this@PlaybackParts.handler
            override val scope get() = this@PlaybackParts.scope
            override var sleepAtEnd by sleepTimer::atEndOfItem
            override val places get() = this@PlaybackParts.places
        })
    }

    /** What Android Auto browses and finds. */
    val library: LibraryBrowser by lazy {
        LibraryBrowser(service, mediaItems, object : LibraryBrowser.Host {
            override val stations get() = radio.stations
            override val station get() = radio.current
            override val playlists get() = saved.cachedPlaylists
            override val podcasts get() = saved.cachedPodcasts
            override val progress get() = saved.cachedPodcastProgress
            override val bookmarks get() = saved.cachedEpisodeBookmarks
            override val recent get() = saved.cachedRecentPlays
            override val extras get() = saved.currentExtras
        })
    }

    /** The wake-up alarm: what it plays, its notification and the fade-in. */
    val alarm: AlarmPlayback by lazy {
        AlarmPlayback(
            service = service,
            app = app,
            scope = scope,
            player = service,
            stations = { radio.stations },
            lastStation = lastSession::lastStation,
            resume = lastSession::resumeLastSession,
            isAnythingPlaying = transport::isAnythingPlaying,
            isWanted = {
                if (PlaybackEngineBridge.snapshot.value.activeSource == PlaybackSource.RADIO) radio.player.playWhenReady else localPlayer.playWhenReady
            },
            setVolume = transport::setAllPlayersVolume
        )
    }

    val sessionCallback: LibrarySessionCallback = LibrarySessionCallback(object : LibrarySessionCallback.Host {
        override val library get() = this@PlaybackParts.library
        override val buttons get() = outside.currentSessionButtons
        override val handler get() = this@PlaybackParts.handler
        override fun pressButton(action: String) = outside.handleSessionButton(action)
        override fun resumePlayback() = lastSession.resumePlayback()
        override fun resumeIfSilent() = transport.resumeIfSilent()
        override fun play(mediaId: String) = starter.startPlaybackForMediaId(mediaId)
    })

    private val radioHost = object : RadioPlayback.Host {
        override val app get() = this@PlaybackParts.app
        override val scope get() = this@PlaybackParts.scope
        override val handler get() = this@PlaybackParts.handler
        override val settings get() = this@PlaybackParts.settings
        override val extras get() = saved.currentExtras
        override fun playStation(station: RadioStation) = transport.playStation(station)
        override fun applyDsp() = sound.applyEffectiveDspForActiveSource()
        override fun attachEffects(audioSessionId: Int) = sound.radioDsp.attachToSession(audioSessionId)
        override fun holdWifi(hold: Boolean) = wifi.hold(hold)
        override val startVolume get() = transport.startVolume

        override fun onStationStarting() {
            if (PlaybackEngineBridge.snapshot.value.activeSource == PlaybackSource.AUDIOBOOK) {
                books.persistCurrentAudiobookProgress(force = true)
            }
            localPlayer.stop()
            books.applyLoudnessGain(0)
            mediaSession?.player = radio.player
        }
    }

    /** In the order they were always made in: the radio first. */
    fun createPlayers() {
        radio
        localPlayer
        trueCrossfade
    }

    fun wantsToPlay() = radio.player.playWhenReady || localPlayer.playWhenReady

    /** Before the app or the service goes: the place in the book, and what was playing. */
    fun savePlace() {
        if (PlaybackEngineBridge.snapshot.value.activeSource == PlaybackSource.AUDIOBOOK) {
            books.persistCurrentAudiobookProgress(force = true)
        }
        lastSession.persistLastSessionSnapshot(force = true)
    }

    fun release() {
        sound.release()
        sleepTimer.release()
        alarm.release()
        ticker.stop()
        scope.cancel()
        mediaSession?.release()
        mediaSession = null
        localPlayer.removeListener(localEvents)
        radio.release()
        trueCrossfade.release()
        localPlayer.release()
    }
}
