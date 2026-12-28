package pl.radiodrive.app.audio

import androidx.media3.common.Player
import java.time.LocalDate
import java.time.LocalTime
import kotlinx.coroutines.launch
import pl.radiodrive.app.RadioDriveApp
import pl.radiodrive.app.data.LbListen
import pl.radiodrive.app.data.ListenBrainzPayload
import pl.radiodrive.app.data.Listened
import pl.radiodrive.app.data.ListeningStats
import pl.radiodrive.app.data.PodcastCodec
import pl.radiodrive.app.data.YearStats
import pl.radiodrive.app.model.Audiobook
import pl.radiodrive.app.model.OfflineTrack
import pl.radiodrive.app.model.PlaybackSource
import pl.radiodrive.app.model.RadioStation

/** Writes down what is really heard: time per source, station, book and podcast, plays of a song and scrobbles. */
internal class ListeningRecorder(
    private val app: RadioDriveApp,
    private val player: Player,
    private val skippedSilence: SkippedSilenceMeter,
    private val episodes: EpisodePlayback,
    private val queue: () -> List<OfflineTrack>
) {
    private var skippedSilenceSeenUs = 0L

    // since the last flush, as in [Listened]
    private val pendingListeningMs = mutableMapOf<String, Long>()
    private val pendingHourMs = mutableMapOf<Int, Long>()
    private val pendingTitleMs = mutableMapOf<Listened.Title, Long>()
    private val pendingPodcasts = mutableMapOf<String, Listened.PodcastTime>()
    private val pendingEpisodes = mutableMapOf<String, Listened.EpisodeTime>()
    /** Time saved by skipping silence, per podcast. */
    private val pendingSilenceUs = mutableMapOf<String, Long>()

    /** Media id of the local track being timed for the play counter, and audible ms so far. */
    private var playCountMediaId: String? = null
    private var playCountAudibleMs = 0L
    private var playCountRecorded = false

    private var scrobbleStartedAtSec = 0L
    private var scrobbleSent = false

    /** Counts a play once a track has been audible for 30 s (or half of a shorter track). */
    private fun countTrackPlayIfDue(heardMs: Long) {
        val mediaId = player.currentMediaItem?.mediaId ?: return
        val track = queue().getOrNull(player.currentMediaItemIndex)
        if (PodcastCodec.isPodcastTrack(track)) {
            episodes.savePodcastProgressIfDue()
            return
        }
        if (mediaId != playCountMediaId) {
            playCountMediaId = mediaId
            playCountAudibleMs = 0L
            playCountRecorded = false
            scrobbleSent = false
            scrobbleStartedAtSec = System.currentTimeMillis() / 1000L
            track?.let { app.listenBrainz.nowPlaying(it.toListen(scrobbleStartedAtSec)) }
        }
        if (playCountRecorded && scrobbleSent) return
        playCountAudibleMs += heardMs
        track ?: return
        if (!scrobbleSent && ListenBrainzPayload.isScrobbleDue(playCountAudibleMs, track.durationMs)) {
            scrobbleSent = true
            app.listenBrainz.scrobble(track.toListen(scrobbleStartedAtSec))
        }
        if (playCountRecorded) return
        val threshold = if (track.durationMs in 1..59_999) track.durationMs / 2 else 30_000L
        if (playCountAudibleMs < threshold) return
        playCountRecorded = true
        app.applicationScope.launch {
            app.preferencesRepository.recordTrackPlay(track.artist, track.album, track.title)
        }
    }

    private fun OfflineTrack.toListen(startedAtSec: Long) = LbListen(
        artist = artist,
        track = title,
        release = album,
        durationMs = durationMs,
        listenedAtSec = startedAtSec
    )

    /** Writes down what was gathered since the last time. */
    fun flush() {
        if (pendingListeningMs.isEmpty()) return
        val heard = Listened(
            bySourceMs = pendingListeningMs.toMap(),
            byHourMs = pendingHourMs.toMap(),
            titles = pendingTitleMs.toMap(),
            podcasts = pendingPodcasts.mapValues { (url, t) -> t.copy(silenceSavedMs = (pendingSilenceUs[url] ?: 0L) / 1000) },
            episodes = pendingEpisodes.toMap()
        )
        listOf(pendingListeningMs, pendingHourMs, pendingTitleMs, pendingPodcasts, pendingEpisodes, pendingSilenceUs).forEach { it.clear() }
        app.applicationScope.launch { app.preferencesRepository.addListened(LocalDate.now(), heard) }
    }

    /** Repeat-one replays the same media id: count it as a new play. */
    fun itemChanged() {
        playCountMediaId = null
    }

    /** Again and again while something is heard; [heardMs] is how much since the last time. */
    fun tick(src: PlaybackSource, station: RadioStation?, book: Audiobook?, heardMs: Long) {
        val heard = if (src == PlaybackSource.OFFLINE) queue().getOrNull(player.currentMediaItemIndex) else null
        val episode = PodcastCodec.isEpisode(heard)
        val k = ListeningStats.sourceKey(src, episode)
        if (episode && heard != null) {
            val url = PodcastCodec.feedUrlOf(heard).orEmpty()
            pendingEpisodes[heard.uriString] = Listened.EpisodeTime(url, (pendingEpisodes[heard.uriString]?.ms ?: 0L) + heardMs)
            pendingPodcasts[url] = Listened.PodcastTime(heard.artist, (pendingPodcasts[url]?.ms ?: 0L) + heardMs)
            // at 1.5x a skipped minute saves only 40 s of listening
            val savedUs = ((skippedSilence.totalUs - skippedSilenceSeenUs) / player.playbackParameters.speed).toLong()
            if (savedUs > 0L) pendingSilenceUs[url] = (pendingSilenceUs[url] ?: 0L) + savedUs
        }
        skippedSilenceSeenUs = skippedSilence.totalUs
        pendingListeningMs[k] = (pendingListeningMs[k] ?: 0L) + heardMs
        val hour = LocalTime.now().hour
        pendingHourMs[hour] = (pendingHourMs[hour] ?: 0L) + heardMs
        val title = when (src) {
            PlaybackSource.RADIO -> station?.name?.let { Listened.Title(YearStats.Kind.STATION, it) }
            PlaybackSource.AUDIOBOOK -> book?.let { Listened.Title(YearStats.Kind.BOOK, it.title, it.author) }
            PlaybackSource.OFFLINE -> null
        }
        if (title != null) pendingTitleMs[title] = (pendingTitleMs[title] ?: 0L) + heardMs
        if (src == PlaybackSource.OFFLINE) countTrackPlayIfDue(heardMs)
    }
}
