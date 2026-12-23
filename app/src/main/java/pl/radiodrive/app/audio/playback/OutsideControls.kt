package pl.radiodrive.app.audio.playback

import android.util.Log
import androidx.annotation.OptIn
import androidx.media3.common.util.UnstableApi
import androidx.media3.session.CommandButton
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import pl.radiodrive.app.audio.PlaybackEngineBridge
import pl.radiodrive.app.audio.SessionButtons
import pl.radiodrive.app.data.PodcastCodec
import pl.radiodrive.app.model.PlaybackSource
import pl.radiodrive.app.widget.ListenNextTileService
import pl.radiodrive.app.widget.PlaybackTileService
import pl.radiodrive.app.widget.PlayerWidgetProvider
import pl.radiodrive.app.widget.SalonTileService
import pl.radiodrive.app.widget.WidgetArtwork

/** The notification, Android Auto, widgets and tiles: their buttons and what they show. */
@OptIn(UnstableApi::class)
internal class OutsideControls(parts: PlaybackParts) : PlaybackPart(parts) {
    var currentSessionButtons: List<CommandButton> =
        SessionButtons.build(SessionButtons.State(PlaybackSource.RADIO))
        private set

    /** Keeps the notification / Android Auto custom buttons in step with the source and favorites. */
    fun observeSessionButtons() {
        serviceScope.launch {
            combine(
                PlaybackEngineBridge.snapshot,
                app.preferencesRepository.settingsFlow
            ) { snap, settings ->
                SessionButtons.State(
                    source = snap.activeSource,
                    favorite = when (snap.activeSource) {
                        PlaybackSource.RADIO -> snap.currentStation?.id?.let { it in settings.favoriteStationIds } ?: false
                        PlaybackSource.OFFLINE -> snap.currentTrack?.uriString?.let { it in settings.favoriteTrackUris } ?: false
                        PlaybackSource.AUDIOBOOK -> false
                    },
                    shuffle = settings.shuffleOffline,
                    podcast = snap.activeSource == PlaybackSource.OFFLINE && PodcastCodec.isEpisode(snap.currentTrack),
                    speed = if (snap.activeSource == PlaybackSource.RADIO) 1.0f else snap.playbackSpeed,
                    adOverrideActive = snap.adGuard.isSkippingAd,
                    timeshift = snap.activeSource == PlaybackSource.RADIO && snap.radioBehindLiveMs >= 0L,
                    // Rounded to whole seconds so the buttons do not rebuild on every tick.
                    behindLive = snap.radioBehindLiveMs >= 1_000L,
                    salonAvailable = snap.salonAvailable,
                    salonActive = snap.salonActive
                )
            }.distinctUntilChanged().collect { state ->
                runCatching {
                    currentSessionButtons = SessionButtons.build(state)
                    mediaLibrarySession?.setMediaButtonPreferences(currentSessionButtons)
                }.onFailure { Log.w(TAG, "Session buttons update failed", it) }
            }
        }
    }

    fun handleSessionButton(action: String) {
        val snap = PlaybackEngineBridge.snapshot.value
        when (action) {
            SessionButtons.BACK_30 -> transport.seekByDelta(-30_000L)
            SessionButtons.FWD_30 -> transport.seekByDelta(30_000L)
            SessionButtons.SPEED -> if (snap.activeSource == PlaybackSource.OFFLINE) episodes.cyclePodcastSpeed()
            else books.setAudiobookPlaybackSpeed(SessionButtons.nextSpeed(books.currentAudiobookSpeed))
            SessionButtons.BOOKMARK -> if (snap.activeSource == PlaybackSource.OFFLINE) episodes.addBookmark("")
            else books.addBookmarkAtCurrentPosition("Zakładka z przycisku")
            SessionButtons.SKIP_AD -> radio.toggleAdSkip()
            SessionButtons.FAV_TRACK -> snap.currentTrack?.uriString?.let { uri ->
                app.applicationScope.launch { app.preferencesRepository.toggleFavoriteTrack(uri) }
            }
            SessionButtons.FAV_STATION -> (snap.currentStation ?: radio.current)?.id?.let { id ->
                app.applicationScope.launch { app.preferencesRepository.toggleFavoriteStation(id) }
            }
            SessionButtons.GO_LIVE -> radio.goLive()
            SessionButtons.SAVE_SONG -> radio.saveSong()
            SessionButtons.SALON -> app.applicationScope.launch {
                app.preferencesRepository.updateExtras { it.copy(salon = it.salon.copy(manualActive = !snap.salonActive)) }
            }
            SessionButtons.SHUFFLE -> {
                val enabled = !currentSettings.shuffleOffline
                queue.setShuffle(enabled)
                app.applicationScope.launch { app.preferencesRepository.setShuffleOffline(enabled) }
            }
        }
    }

    fun observeWidgetState() {
        serviceScope.launch {
            PlaybackEngineBridge.snapshot
                .map { snap ->
                    val isRadio = snap.activeSource == PlaybackSource.RADIO
                    PlayerWidgetProvider.WidgetState(
                        title = snap.liveTitle.ifBlank { snap.currentStation?.name.orEmpty() },
                        subtitle = snap.liveSubtitle,
                        isPlaying = snap.isPlaying,
                        serviceAlive = true,
                        artworkPath = snap.liveArtworkPath.ifBlank { if (isRadio) snap.currentStation?.faviconUrl.orEmpty() else "" },
                        progressPermille = if (isRadio) -1 else PlayerWidgetProvider.progressPermille(snap.positionMs, snap.durationMs),
                        isRadio = isRadio,
                        salonShown = snap.salonAvailable,
                        salonOn = snap.salonActive
                    )
                }
                .distinctUntilChanged()
                .collect { state ->
                    // Artwork is decoded (or downloaded) only when a 2x2 widget is on the home screen.
                    val art = if (PlayerWidgetProvider.hasLargeWidget(service.applicationContext)) {
                        withContext(Dispatchers.IO) { WidgetArtwork.load(service.applicationContext, state.artworkPath) }
                    } else null
                    PlayerWidgetProvider.update(service.applicationContext, state, art)
                    PlaybackTileService.requestRefresh(service.applicationContext)
                    ListenNextTileService.requestRefresh(service.applicationContext)
                    SalonTileService.requestRefresh(service.applicationContext)
                }
        }
    }

    /** The widget with the service gone. */
    fun showStopped() {
        val lastSnap = PlaybackEngineBridge.snapshot.value
        PlayerWidgetProvider.update(
            service.applicationContext,
            PlayerWidgetProvider.WidgetState(
                title = lastSnap.liveTitle.ifBlank { lastSnap.currentStation?.name.orEmpty() },
                serviceAlive = false
            )
        )
    }

    private companion object {
        const val TAG = "OutsideControls"
    }
}
