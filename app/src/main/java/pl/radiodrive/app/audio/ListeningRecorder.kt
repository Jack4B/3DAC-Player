package pl.radiodrive.app.audio

import androidx.media3.common.Player
import java.time.LocalDate
import java.time.LocalTime
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import pl.radiodrive.app.RadioDriveApp
import pl.radiodrive.app.data.LbListen
import pl.radiodrive.app.data.ListenBrainzPayload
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

    /** Listening time accumulated since the last flush, keyed by ListeningStats.sourceKey(). */
    private val pendingListeningMs = mutableMapOf<String, Long>()
    /** The same by hour of the day. */
    private val pendingHourMs = mutableMapOf<Int, Long>()
    /** The same per station and book (kind, title, author), for "Podsumowanie roku". */
    private val pendingYearMs = mutableMapOf<Triple<YearStats.Kind, String, String>, Long>()
    /** The same per podcast: feed url -> title and ms. */
    private val pendingPodcastMs = mutableMapOf<String, Pair<String, Long>>()
    /** And per episode: audio url -> feed url and ms. */
    private val pendingEpisodeMs = mutableMapOf<String, Pair<String, Long>>()
    /** Time saved by skipping silence, per podcast. */
    private val pendingSilenceUs = mutableMapOf<String, Long>()

    /** Media id of the local track being timed for the play counter, and audible ms so far. */
    private var playCountMediaId: String? = null
    private var playCountAudibleMs = 0L
    private var playCountRecorded = false

    private var scrobbleStartedAtSec = 0L
    private var scrobbleSent = false

    /** Counts a play once a track has been audible for 30 s (or half of a shorter track). */
    private fun countTrackPlayIfDue() {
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
        playCountAudibleMs += 250L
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
        val deltas = pendingListeningMs.toMap()
        pendingListeningMs.clear()
        val hours = pendingHourMs.toMap()
        pendingHourMs.clear()
        val yearly = pendingYearMs.toMap()
        pendingYearMs.clear()
        val podcasts = pendingPodcastMs.toMap()
        pendingPodcastMs.clear()
        val heardEpisodes = pendingEpisodeMs.toMap()
        pendingEpisodeMs.clear()
        val saved = pendingSilenceUs.toMap()
        pendingSilenceUs.clear()
        app.applicationScope.launch {
            app.preferencesRepository.addListeningTime(LocalDate.now(), deltas, hours)
            yearly.forEach { (what, ms) -> app.preferencesRepository.addYearTime(LocalDate.now(), what.first, what.second, what.third, ms) }
            podcasts.forEach { (url, t) -> app.preferencesRepository.addPodcastTime(url, t.first, t.second, (saved[url] ?: 0L) / 1000) }
            app.preferencesRepository.addEpisodeTimes(heardEpisodes, LocalDate.now())
        }
    }

    /** Repeat-one replays the same media id: count it as a new play. */
    fun itemChanged() {
        playCountMediaId = null
    }

    /** Every 250 ms while something is heard. */
    fun tick(src: PlaybackSource, station: RadioStation?, book: Audiobook?) {
        val heard = if (src == PlaybackSource.OFFLINE) queue().getOrNull(player.currentMediaItemIndex) else null
        val episode = PodcastCodec.isEpisode(heard)
        val k = ListeningStats.sourceKey(src, episode)
        if (episode && heard != null) {
            val url = PodcastCodec.feedUrlOf(heard).orEmpty()
            pendingEpisodeMs[heard.uriString] = url to ((pendingEpisodeMs[heard.uriString]?.second ?: 0L) + 250L)
            pendingPodcastMs[url] = heard.artist to ((pendingPodcastMs[url]?.second ?: 0L) + 250L)
            // at 1.5x a skipped minute saves only 40 s of listening
            val savedUs = ((skippedSilence.totalUs - skippedSilenceSeenUs) / player.playbackParameters.speed).toLong()
            if (savedUs > 0L) pendingSilenceUs[url] = (pendingSilenceUs[url] ?: 0L) + savedUs
        }
        skippedSilenceSeenUs = skippedSilence.totalUs
        pendingListeningMs[k] = (pendingListeningMs[k] ?: 0L) + 250L
        val hour = LocalTime.now().hour
        pendingHourMs[hour] = (pendingHourMs[hour] ?: 0L) + 250L
        val yearly = when (src) {
            PlaybackSource.RADIO -> station?.name?.let { Triple(YearStats.Kind.STATION, it, "") }
            PlaybackSource.AUDIOBOOK -> book?.let { Triple(YearStats.Kind.BOOK, it.title, it.author) }
            PlaybackSource.OFFLINE -> null
        }
        if (yearly != null) pendingYearMs[yearly] = (pendingYearMs[yearly] ?: 0L) + 250L
        if (src == PlaybackSource.OFFLINE) countTrackPlayIfDue()
    }
}
