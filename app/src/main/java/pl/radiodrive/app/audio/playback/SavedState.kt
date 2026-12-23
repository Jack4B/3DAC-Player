package pl.radiodrive.app.audio.playback

import androidx.annotation.OptIn
import androidx.media3.common.util.UnstableApi
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import pl.radiodrive.app.audio.PlaybackEngineBridge
import pl.radiodrive.app.audio.SalonRuntime
import pl.radiodrive.app.data.EpisodeBookmark
import pl.radiodrive.app.data.ExtrasSettings
import pl.radiodrive.app.data.OfflineLibraryOrganizer
import pl.radiodrive.app.data.PodcastEpisode
import pl.radiodrive.app.data.PodcastResume
import pl.radiodrive.app.data.PodcastSubscription
import pl.radiodrive.app.data.RecentPlay
import pl.radiodrive.app.data.SmartPlaylists
import pl.radiodrive.app.data.UserPlaylist

/** What the app keeps saved, at hand for the player and Android Auto. */
@OptIn(UnstableApi::class)
internal class SavedState(parts: PlaybackParts) : PlaybackPart(parts) {
    /** User playlists mirrored from DataStore for the Android Auto browse tree. */
    @Volatile
    var cachedPlaylists: List<UserPlaylist> = emptyList()

    @Volatile
    var cachedPodcasts: List<PodcastSubscription> = emptyList()

    @Volatile
    var cachedPodcastProgress: Map<String, Long> = emptyMap()

    @Volatile
    var currentExtras: ExtrasSettings = ExtrasSettings()

    var cachedEpisodeBookmarks: List<EpisodeBookmark> = emptyList()
    var cachedRecentPlays: List<RecentPlay> = emptyList()

    fun observePlaylists() {
        serviceScope.launch {
            combine(
                app.preferencesRepository.playlistsFlow,
                PlaybackEngineBridge.cachedFolders,
                app.preferencesRepository.listeningTopsFlow,
                app.preferencesRepository.settingsFlow.map { it.favoriteTrackUris }.distinctUntilChanged()
            ) { user, folders, tops, favs ->
                // Smart playlists first, so Android Auto shows "Najczęściej grane", "Mix dnia"… on top.
                withContext(Dispatchers.Default) {
                    SmartPlaylists.build(OfflineLibraryOrganizer.allTracks(folders), tops, favs.toSet())
                } + user
            }.collect { cachedPlaylists = it }
        }
    }

    fun observePodcastsAndExtras() {
        serviceScope.launch { app.preferencesRepository.podcastsFlow.collect { cachedPodcasts = it } }
        serviceScope.launch { app.preferencesRepository.podcastProgressFlow.collect { cachedPodcastProgress = it } }
        serviceScope.launch { app.preferencesRepository.episodeBookmarksFlow.collect { cachedEpisodeBookmarks = it } }
        serviceScope.launch { app.preferencesRepository.recentPlaysFlow.collect { cachedRecentPlays = it } }
        serviceScope.launch {
            app.preferencesRepository.extrasFlow.collect { extras ->
                val before = currentExtras
                currentExtras = extras
                if (before.podcastQueue != extras.podcastQueue) mainHandler.post { queue.followListenQueue(before.podcastQueue) }
                if (before.podcastPrefs != extras.podcastPrefs) mainHandler.post { episodes.applyPodcastSpeedIfNeeded() }
                if (before.autoEqByDevice != extras.autoEqByDevice || before.salon != extras.salon || before.hearing != extras.hearing ||
                    before.podcastLeveling != extras.podcastLeveling
                ) {
                    mainHandler.post { sound.applyEffectiveDspForActiveSource() }
                }
            }
        }
        serviceScope.launch {
            SalonRuntime.dryerDetected.collect { mainHandler.post { sound.applyEffectiveDspForActiveSource() } }
        }
    }

    /** Right after a cold start (play pressed in the car) the lists may not have been read yet. */
    suspend fun loadPodcastState() {
        val prefs = app.preferencesRepository
        cachedPodcasts = prefs.podcastsFlow.first()
        cachedPodcastProgress = prefs.podcastProgressFlow.first()
        cachedRecentPlays = prefs.recentPlaysFlow.first()
        currentExtras = prefs.extrasFlow.first()
    }

    fun lastPlayedEpisodes(): Map<String, Long> = PodcastResume.lastPlayed(cachedRecentPlays)

    /** Where a started episode goes on, further back after a longer break. */
    fun episodeStartMs(feedUrl: String, ep: PodcastEpisode): Long =
        PodcastResume.startMs(
            cachedPodcastProgress[ep.audioUrl] ?: 0L, lastPlayedEpisodes()[ep.audioUrl], System.currentTimeMillis(),
            currentExtras.prefsFor(feedUrl).skipIntroSec, ep.durationMs
        )
}
