package pl.radiodrive.app.audio.playback

import androidx.annotation.OptIn
import androidx.media3.common.PlaybackParameters
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import kotlin.math.abs
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import pl.radiodrive.app.audio.PlaybackEngineBridge
import pl.radiodrive.app.data.AudiobookSeries
import pl.radiodrive.app.data.BookPosition
import pl.radiodrive.app.model.Audiobook
import pl.radiodrive.app.model.PlaybackSource

/** Audiobooks: chapters in the local player, speed, gain, bookmarks and the saved position. */
@OptIn(UnstableApi::class)
internal class BookPlayback(parts: PlaybackParts) : PlaybackPart(parts) {
    var currentAudiobook: Audiobook? = null
    var currentAudiobookSpeed: Float = 1.0f
    var currentSkipSilence: Boolean = false
    var currentLoudnessGainDb: Int = 0
    private var lastPersistedBookPosMs = -1L
    private var lastPersistedBookChapter = -1
    private var lastAutoParkingBookmarkMs: Long = 0L

    fun playAudiobook(
        audiobook: Audiobook,
        chapterIndex: Int = audiobook.currentChapterIndex,
        positionMs: Long = audiobook.currentPositionMs,
        applyAutoRewind: Boolean = true
    ) {
        lastSession.hasUserInitiatedPlayback = true
        trueCrossfade.cancel()
        abLoop.clearAbLoop()
        if (audiobook.chapters.isEmpty()) {
            PlaybackEngineBridge.updateSnapshot {
                it.copy(errorMessage = "Audiobook „${audiobook.title}” nie ma rozdziałów audio.")
            }
            return
        }
        if (PlaybackEngineBridge.snapshot.value.activeSource == PlaybackSource.AUDIOBOOK &&
            currentAudiobook?.id != audiobook.id
        ) {
            persistCurrentAudiobookProgress(force = true)
        }

        radio.stop()
        mediaLibrarySession?.player = sessionLocalPlayer

        var safeIdx = chapterIndex.coerceIn(0, audiobook.chapters.lastIndex)
        val rewindMs = if (applyAutoRewind && positionMs > 3000L) {
            currentSettings.audiobookAutoRewindSec * 1000L
        } else 0L
        var startPos = (positionMs - rewindMs).coerceAtLeast(0L)

        // If book was completed or parked at the very end of the final chapter, cleanly restart from 0:00
        val lastChapterDur = audiobook.chapters[safeIdx].durationMs
        val isAtEndOfBook = audiobook.isCompleted ||
            (safeIdx == audiobook.chapters.lastIndex && lastChapterDur > 2_000L && startPos >= lastChapterDur - 2_000L)
        val effectiveBook = if (isAtEndOfBook) {
            safeIdx = 0
            startPos = 0L
            serviceScope.launch(Dispatchers.IO) {
                app.libraryDatabase.setAudiobookCompleted(audiobook.id, false)
            }
            audiobook.copy(isCompleted = false, currentChapterIndex = 0, currentPositionMs = 0L)
        } else {
            audiobook
        }

        currentAudiobook = effectiveBook
        currentAudiobookSpeed = effectiveBook.playbackSpeed.coerceIn(0.6f, 2.5f)
        currentSkipSilence = effectiveBook.skipSilence
        currentLoudnessGainDb = effectiveBook.loudnessGainDb
        lastPersistedBookChapter = -1
        lastPersistedBookPosMs = -1L

        val activeChapter = effectiveBook.chapters[safeIdx]
        // Publish activeSource = AUDIOBOOK BEFORE prepare()/play() so localPlayerListener never ignores early callbacks!
        PlaybackEngineBridge.updateSnapshot { snap ->
            snap.copy(
                activeSource = PlaybackSource.AUDIOBOOK,
                currentAudiobook = effectiveBook,
                currentChapterIndex = safeIdx,
                playbackSpeed = currentAudiobookSpeed,
                skipSilence = currentSkipSilence,
                loudnessGainDb = currentLoudnessGainDb,
                liveTitle = effectiveBook.title,
                liveSubtitle = "${effectiveBook.author} · ${activeChapter.title}",
                liveArtworkPath = effectiveBook.artworkPath,
                positionMs = startPos,
                durationMs = activeChapter.durationMs,
                errorMessage = null,
                adGuard = snap.adGuard.copy(
                    isStrippingPreRoll = false,
                    isSkippingAd = false,
                    reason = null,
                    secondsRemaining = 0,
                    returnStationName = null
                )
            )
        }
        sound.applyEffectiveDspForActiveSource()

        localPlayer.volume = transport.startVolume
        localPlayer.shuffleModeEnabled = false
        localPlayer.repeatMode = Player.REPEAT_MODE_OFF
        localPlayer.skipSilenceEnabled = currentSkipSilence
        localPlayer.playbackParameters = PlaybackParameters(currentAudiobookSpeed)

        val items = effectiveBook.chapters.map { ch -> mediaItems.chapter(effectiveBook, ch) }

        localPlayer.setMediaItems(items, safeIdx, startPos)
        localPlayer.prepare()
        localPlayer.play()
        applyLoudnessGain(currentLoudnessGainDb)
        persistCurrentAudiobookProgress(force = true)
        lastSession.persistLastSessionSnapshot(force = true)
    }

    fun reloadAudiobookChapters(updated: Audiobook) {
        val old = currentAudiobook?.takeIf { it.id == updated.id } ?: return
        if (updated.chapters.isEmpty()) return
        val loaded = PlaybackEngineBridge.snapshot.value.activeSource == PlaybackSource.AUDIOBOOK && localPlayer.mediaItemCount > 0
        val at = if (loaded) {
            BookPosition.whole(old.chapters, localPlayer.currentMediaItemIndex, localPlayer.currentPosition)
        } else {
            BookPosition.whole(old.chapters, old.currentChapterIndex, old.currentPositionMs)
        }
        val (chapter, position) = BookPosition.locate(updated.chapters, at)
        val book = old.copy(chapters = updated.chapters, bookmarks = updated.bookmarks, currentChapterIndex = chapter, currentPositionMs = position)
        currentAudiobook = book
        lastPersistedBookChapter = -1
        if (!loaded) return
        abLoop.clearAbLoop()
        // play / pause stays as it was
        localPlayer.setMediaItems(book.chapters.map { mediaItems.chapter(book, it) }, chapter, position)
        PlaybackEngineBridge.updateSnapshot {
            it.copy(
                currentAudiobook = book,
                currentChapterIndex = chapter,
                liveSubtitle = "${book.author} · ${book.chapters[chapter].title}",
                positionMs = position,
                durationMs = book.chapters[chapter].durationMs
            )
        }
        persistCurrentAudiobookProgress(force = true)
        lastSession.persistLastSessionSnapshot(force = true)
    }

    fun resumeLatestAudiobook() {
        serviceScope.launch {
            val current = currentAudiobook
            if (current?.isCompleted == true) {
                val next = nextVolumeAfter(current, PlaybackEngineBridge.cachedAudiobooks.value)
                if (next != null) {
                    playAudiobook(next)
                    return@launch
                }
            }
            if (current != null && current.chapters.isNotEmpty()) {
                if (PlaybackEngineBridge.snapshot.value.activeSource == PlaybackSource.AUDIOBOOK) {
                    transport.resumeIfSilent()
                } else {
                    playAudiobook(current)
                }
                return@launch
            }
            val books = withTimeoutOrNull(5_000L) {
                PlaybackEngineBridge.cachedAudiobooks.first { it.isNotEmpty() }
            }.orEmpty()
            val last = books.filter { it.lastPlayedAtMs > 0L }.maxByOrNull { it.lastPlayedAtMs }
            val book = last?.takeIf { it.isCompleted }?.let { nextVolumeAfter(it, books) } ?: books
                .filter { it.chapters.isNotEmpty() && !it.isCompleted && it.lastPlayedAtMs > 0L }
                .maxByOrNull { it.lastPlayedAtMs }
                ?: return@launch
            playAudiobook(book)
        }
    }

    /** The next volume of the series a finished book belongs to. */
    private fun nextVolumeAfter(book: Audiobook, books: List<Audiobook>): Audiobook? =
        AudiobookSeries.next(book.id, AudiobookSeries.all(books, saved.currentExtras.bookSeries))?.book

    fun persistCurrentAudiobookProgress(force: Boolean) {
        val book = currentAudiobook ?: return
        val chapterIdx = localPlayer.currentMediaItemIndex.coerceIn(0, book.chapters.lastIndex.coerceAtLeast(0))
        val posMs = localPlayer.currentPosition.coerceAtLeast(0L)
        if (!force && chapterIdx == lastPersistedBookChapter && abs(posMs - lastPersistedBookPosMs) < 1500L) {
            return
        }
        lastPersistedBookChapter = chapterIdx
        lastPersistedBookPosMs = posMs

        val now = System.currentTimeMillis()
        val updatedBook = book.copy(
            currentChapterIndex = chapterIdx,
            currentPositionMs = posMs,
            playbackSpeed = currentAudiobookSpeed,
            skipSilence = currentSkipSilence,
            loudnessGainDb = currentLoudnessGainDb,
            lastPlayedAtMs = now
        )
        currentAudiobook = updatedBook

        val list = PlaybackEngineBridge.cachedAudiobooks.value.map {
            if (it.id == updatedBook.id) updatedBook else it
        }
        PlaybackEngineBridge.updateCachedAudiobooks(list)
        PlaybackEngineBridge.updateSnapshot { it.copy(currentAudiobook = updatedBook) }

        app.applicationScope.launch {
            app.libraryDatabase.updateAudiobookProgress(
                audiobookId = updatedBook.id,
                chapterIndex = chapterIdx,
                positionMs = posMs,
                playbackSpeed = currentAudiobookSpeed,
                lastPlayedAtMs = now
            )
        }
    }

    fun setAudiobookPlaybackSpeed(speed: Float) {
        val clamped = speed.coerceIn(0.6f, 2.5f)
        currentAudiobookSpeed = clamped
        if (PlaybackEngineBridge.snapshot.value.activeSource == PlaybackSource.AUDIOBOOK) {
            localPlayer.playbackParameters = PlaybackParameters(clamped)
            PlaybackEngineBridge.updateSnapshot { it.copy(playbackSpeed = clamped) }
            persistCurrentAudiobookProgress(force = true)
        }
    }

    fun setAudiobookAudioFx(skipSilence: Boolean, loudnessGainDb: Int) {
        currentSkipSilence = skipSilence
        currentLoudnessGainDb = loudnessGainDb.coerceIn(0, 9)
        if (PlaybackEngineBridge.snapshot.value.activeSource == PlaybackSource.AUDIOBOOK) {
            localPlayer.skipSilenceEnabled = skipSilence
            applyLoudnessGain(currentLoudnessGainDb)
            PlaybackEngineBridge.updateSnapshot {
                it.copy(skipSilence = skipSilence, loudnessGainDb = currentLoudnessGainDb)
            }
            val book = currentAudiobook
            if (book != null) {
                serviceScope.launch(Dispatchers.IO) {
                    app.libraryDatabase.updateAudiobookAudioFx(book.id, skipSilence, currentLoudnessGainDb)
                }
            }
        }
    }

    fun applyLoudnessGain(gainDb: Int) {
        currentLoudnessGainDb = gainDb.coerceIn(0, 9)
        sound.localDsp.attachToSession(localPlayer.audioSessionId)
        sound.localDsp.updateLoudnessGain(currentLoudnessGainDb)
    }

    fun saveAutoParkingSnapshotIfAudiobook() {
        if (!currentSettings.autoParkingBookmarkEnabled) return
        if (PlaybackEngineBridge.snapshot.value.activeSource != PlaybackSource.AUDIOBOOK) return
        val now = System.currentTimeMillis()
        if (now - lastAutoParkingBookmarkMs < 60_000L) return
        lastAutoParkingBookmarkMs = now
        addBookmarkAtCurrentPosition("Postój (Bluetooth)")
    }

    /** Adds a bookmark at the current audiobook position (notification / car button, parking). */
    fun addBookmarkAtCurrentPosition(note: String) {
        if (PlaybackEngineBridge.snapshot.value.activeSource != PlaybackSource.AUDIOBOOK) return
        val book = currentAudiobook ?: return
        val chIdx = localPlayer.currentMediaItemIndex.coerceIn(0, book.chapters.lastIndex.coerceAtLeast(0))
        val posMs = localPlayer.currentPosition.coerceAtLeast(0L)
        val chTitle = book.chapters.getOrNull(chIdx)?.title ?: "Rozdział ${chIdx + 1}"
        persistCurrentAudiobookProgress(force = true)

        serviceScope.launch(Dispatchers.IO) {
            app.libraryDatabase.addAudiobookBookmark(
                audiobookId = book.id,
                chapterIndex = chIdx,
                chapterTitle = chTitle,
                positionMs = posMs,
                note = note
            )
            val refreshed = app.libraryDatabase.loadAudiobooks(
                app.preferencesRepository.audiobookFolderUrisFlow.first()
            )
            PlaybackEngineBridge.updateCachedAudiobooks(refreshed)
            val bookmarks = refreshed.firstOrNull { it.id == book.id }?.bookmarks ?: return@launch
            withContext(Dispatchers.Main) {
                // another book may be playing by now, and this one has moved on
                val now = currentAudiobook?.takeIf { it.id == book.id }?.copy(bookmarks = bookmarks) ?: return@withContext
                currentAudiobook = now
                PlaybackEngineBridge.updateSnapshot { it.copy(currentAudiobook = now) }
            }
        }
    }
}
