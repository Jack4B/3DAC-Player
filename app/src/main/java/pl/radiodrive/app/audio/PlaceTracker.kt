package pl.radiodrive.app.audio

import android.os.SystemClock
import java.util.Calendar
import kotlin.math.abs
import kotlinx.coroutines.launch
import pl.radiodrive.app.RadioDriveApp
import pl.radiodrive.app.data.AsleepPlace
import pl.radiodrive.app.data.BookPosition
import pl.radiodrive.app.data.JumpWatch
import pl.radiodrive.app.data.Place
import pl.radiodrive.app.data.PlaceHistory
import pl.radiodrive.app.data.PodcastCodec
import pl.radiodrive.app.data.SleepWatch
import pl.radiodrive.app.model.Audiobook
import pl.radiodrive.app.data.ExtrasSettings
import pl.radiodrive.app.model.OfflineTrack

/** Where a book or an episode is now; null for a book without chapters and for music. */
internal object PlaceNow {
    fun of(book: Audiobook, chapterIndex: Int, positionMs: Long): Place? {
        val chapter = book.chapters.getOrNull(chapterIndex) ?: return null
        return Place(
            id = book.id,
            isBook = true,
            title = book.title,
            positionMs = positionMs,
            wholeMs = BookPosition.whole(book.chapters, chapterIndex, positionMs),
            durationMs = book.chapters.sumOf { it.durationMs.coerceAtLeast(0L) },
            chapterIndex = chapterIndex,
            chapter = if (book.chapters.size > 1) chapter.title else "",
            image = book.artworkPath
        )
    }

    fun of(track: OfflineTrack, mediaPositionMs: Long, mediaDurationMs: Long): Place? {
        val feedUrl = PodcastCodec.feedUrlOf(track) ?: return null
        return Place(
            id = track.uriString,
            isBook = false,
            title = track.title,
            positionMs = mediaPositionMs,
            wholeMs = mediaPositionMs,
            durationMs = mediaDurationMs,
            feedUrl = feedUrl,
            podcast = track.artist,
            image = track.artworkPath
        )
    }
}

/** Follows the place in the book or episode: long jumps to go back from, and where someone fell asleep. */
internal class PlaceTracker(
    private val app: RadioDriveApp,
    private val extras: () -> ExtrasSettings,
    private val volume: () -> Double,
    /** Read together with the volume: another output has its own. */
    private val outputKey: () -> String
) {
    private val jumps = JumpWatch()
    private val sleep = SleepWatch { atMs -> Calendar.getInstance().apply { timeInMillis = atMs }.get(Calendar.HOUR_OF_DAY) }
    private var ownMoveAtMs = -OWN_MS
    private var ownStopAtMs = -OWN_MS
    private var ticks = 0
    private var knownVolume = -1.0
    private var knownOutput = ""
    private var volumeMovedAtMs = 0L

    /** The app itself moves on in the episode: an advert, an intro, a repeated fragment. */
    fun movedByApp() {
        ownMoveAtMs = SystemClock.elapsedRealtime()
    }

    /** The sleep timer stops the sound: nobody touched anything. */
    fun stoppedByApp() {
        ownStopAtMs = SystemClock.elapsedRealtime()
    }

    /** Play or pause; from the screen, a headset or the notification, unless the app did it. */
    fun playPressed() {
        if (SystemClock.elapsedRealtime() - ownStopAtMs > OWN_MS) PlaybackEngineBridge.touched()
    }

    /** About once a second. [byHand] false: the alarm is changing the volume. */
    fun tick(place: Place?, playing: Boolean, byHand: Boolean) {
        val now = SystemClock.elapsedRealtime()
        val left = jumps.seen(place, now, own = now - ownMoveAtMs < OWN_MS)
        if (left != null) {
            PlaybackEngineBridge.touched()
            remember(left.copy(atMs = System.currentTimeMillis()))
        }
        val offer = jumps.offer(now)
        if (PlaybackEngineBridge.snapshot.value.jumpBack != offer) PlaybackEngineBridge.updateSnapshot { it.copy(jumpBack = offer) }

        if (ticks++ % VOLUME_EVERY == 0) followVolume(byHand)
        val settings = extras()
        val wallNow = System.currentTimeMillis()
        val found = sleep.tick(wallNow, place, playing, PlaybackEngineBridge.lastTouchAtMs)
        if (found != null && settings.askAfterSleep) keep(found)
        else if (sleep.takenBack && settings.asleep != null) update { it.copy(asleep = null) }
    }

    private fun followVolume(byHand: Boolean) {
        val volumeNow = volume()
        val output = outputKey()
        if (output != knownOutput || !byHand) {
            // other headphones, or a flat battery in them, change it too
            volumeMovedAtMs = 0L
        } else {
            if (volumeMovedAtMs > 0L) PlaybackEngineBridge.touched(volumeMovedAtMs)
            volumeMovedAtMs = if (abs(volumeNow - knownVolume) > 0.01) System.currentTimeMillis() else 0L
        }
        knownVolume = volumeNow
        knownOutput = output
    }

    private fun keep(found: AsleepPlace) = update {
        it.copy(asleep = found, places = PlaceHistory.add(it.places, found.place.copy(atMs = found.touchedAtMs)))
    }

    private fun remember(place: Place) = update { it.copy(places = PlaceHistory.add(it.places, place)) }

    private fun update(change: (ExtrasSettings) -> ExtrasSettings) {
        app.applicationScope.launch { app.preferencesRepository.updateExtras(change) }
    }

    private companion object {
        const val OWN_MS = 2_500L
        /** The volume is read once in so many ticks. */
        const val VOLUME_EVERY = 5
    }
}
