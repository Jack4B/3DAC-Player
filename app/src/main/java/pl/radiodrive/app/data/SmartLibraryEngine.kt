package pl.radiodrive.app.data

import java.text.Normalizer
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.abs
import kotlin.math.pow
import pl.radiodrive.app.model.Audiobook
import pl.radiodrive.app.model.OfflineGroup
import pl.radiodrive.app.model.OfflineTrack
import pl.radiodrive.app.model.SavedRadioTrack
import pl.radiodrive.app.util.plural

data class CommuteBookMatch(
    val book: Audiobook,
    val badgeLabel: String,
    val chaptersToFinish: Int,
    val estimatedMinutes: Int
)

data class CommuteAlbumMatch(
    val group: OfflineGroup,
    val badgeLabel: String,
    val durationMinutes: Int
)

data class CommutePlanResult(
    val targetMinutes: Int,
    val books: List<CommuteBookMatch>,
    val albums: List<CommuteAlbumMatch>
)

data class RadioLibraryMatch(
    val track: OfflineTrack,
    val isLossless: Boolean,
    val formatTag: String
)

/**
 * Pure domain intelligence engine powering Sonora's flagship features:
 * 1. Smart Commute "Dojazd" Matcher (matches drive duration to exact audiobook chapters & full albums)
 * 2. Radio -> Offline Library Hi-Fi Cross-Matcher (spot songs from Radio 357 already owned in FLAC/MP3)
 * 3. Acoustic Exponential Sleep Fade-Out curve
 * 4. Shareable Radar playlist formatter
 */
object SmartLibraryEngine {

    private val NOISE_PARENS = Regex("\\s*[(\\[](?:live|remaster(?:ed)?|radio edit|edit|feat\\.?[^)\\]]*|official[^)\\]]*|\\d{4})[^)\\]]*[)\\]]", RegexOption.IGNORE_CASE)
    private val NON_ALNUM = Regex("[^a-z0-9\\s]+")
    private val MULTI_SPACE = Regex("\\s+")
    private val LOSSLESS_EXTENSIONS = setOf("flac", "wav", "alac", "aiff", "ape")

    /**
     * Recommends audiobooks (exact remaining chapters or book finish) and full offline albums
     * that fit cleanly into the user's [driveMinutes] trip.
     */
    fun matchForDriveMinutes(
        driveMinutes: Int,
        audiobooks: List<Audiobook>,
        albumGroups: List<OfflineGroup>
    ): CommutePlanResult {
        val targetMin = driveMinutes.coerceIn(5, 300)
        val targetMs = targetMin * 60_000L

        val matchedBooks = audiobooks
            .filter { !it.isCompleted && it.chapters.isNotEmpty() }
            .mapNotNull { book ->
                val speed = book.playbackSpeed.coerceIn(0.5f, 3.0f)
                val remainingEffectiveMs = (book.remainingMs / speed).toLong()
                if (remainingEffectiveMs <= 0L) return@mapNotNull null

                // Case A: Entire remaining book finishes within the drive
                if (remainingEffectiveMs <= (targetMs * 1.15).toLong()) {
                    val mins = ((remainingEffectiveMs + 30_000L) / 60_000L).toInt().coerceAtLeast(1)
                    val delta = abs(mins - targetMin)
                    return@mapNotNull (delta to CommuteBookMatch(
                        book = book,
                        badgeLabel = "Dokończysz książkę · $mins min",
                        chaptersToFinish = (book.chapters.size - book.currentChapterIndex).coerceAtLeast(1),
                        estimatedMinutes = mins
                    ))
                }

                // Case B: Accumulate consecutive chapters starting from current position to fit targetMs
                val startIdx = book.currentChapterIndex.coerceIn(0, book.chapters.lastIndex)
                var accumEffectiveMs = 0L
                var count = 0
                for (i in startIdx until book.chapters.size) {
                    val rawDur = book.chapters[i].durationMs.coerceAtLeast(0L)
                    val remainingInCh = if (i == startIdx) (rawDur - book.currentPositionMs).coerceAtLeast(0L) else rawDur
                    val effDur = (remainingInCh / speed).toLong()
                    if (effDur <= 0L) continue
                    if (count > 0 && accumEffectiveMs + effDur > (targetMs * 1.18).toLong()) break
                    accumEffectiveMs += effDur
                    count++
                    if (accumEffectiveMs >= (targetMs * 0.78).toLong()) break
                }

                if (count == 0 || accumEffectiveMs <= 0L) return@mapNotNull null
                val mins = ((accumEffectiveMs + 30_000L) / 60_000L).toInt().coerceAtLeast(1)
                if (mins > (targetMin * 1.35).toInt()) {
                    // Single chapter longer than drive — still usable if user wants a slice
                    return@mapNotNull (abs(mins - targetMin) + 40 to CommuteBookMatch(
                        book = book,
                        badgeLabel = "Odcinek $targetMin min z rozdz. ${startIdx + 1}",
                        chaptersToFinish = 1,
                        estimatedMinutes = targetMin
                    ))
                }
                val chWord = when {
                    count == 1 -> "1 rozdział"
                    count in 2..4 -> "$count rozdziały"
                    else -> "$count rozdziałów"
                }
                val delta = abs(mins - targetMin)
                delta to CommuteBookMatch(
                    book = book,
                    badgeLabel = "$chWord · ok. $mins min",
                    chaptersToFinish = count,
                    estimatedMinutes = mins
                )
            }
            .sortedWith(compareBy<Pair<Int, CommuteBookMatch>> { !it.second.book.isStarted }.thenBy { it.first })
            .take(4)
            .map { it.second }

        val minAlbumMs = (targetMs * 0.45).toLong()
        val maxAlbumMs = (targetMs * 1.15).toLong()
        val matchedAlbums = albumGroups
            .mapNotNull { group ->
                val durMs = group.tracks.sumOf { it.durationMs.coerceAtLeast(0L) }
                if (durMs !in minAlbumMs..maxAlbumMs) return@mapNotNull null
                val mins = ((durMs + 30_000L) / 60_000L).toInt().coerceAtLeast(1)
                abs(mins - targetMin) to CommuteAlbumMatch(
                    group = group,
                    badgeLabel = "Cała płyta · $mins min",
                    durationMinutes = mins
                )
            }
            .sortedBy { it.first }
            .take(4)
            .map { it.second }

        return CommutePlanResult(
            targetMinutes = targetMin,
            books = matchedBooks,
            albums = matchedAlbums
        )
    }

    /**
     * Matches live Radio ICY subtitle ("Artist - Title" or "Artist · Title") against the user's
     * offline library so they can 1-tap switch from 128 kbps radio to their own local FLAC/MP3.
     */
    fun findOfflineMatchForRadioTrack(
        rawRadioLine: String,
        allTracks: List<OfflineTrack>
    ): RadioLibraryMatch? {
        if (rawRadioLine.isBlank() || allTracks.isEmpty()) return null
        val cleaned = rawRadioLine.trim()
        val parts = when {
            " - " in cleaned -> cleaned.split(" - ", limit = 2)
            " – " in cleaned -> cleaned.split(" – ", limit = 2)
            " · " in cleaned -> cleaned.split(" · ", limit = 2)
            else -> listOf("", cleaned)
        }
        val queryArtist = normalizeToken(parts.getOrNull(0).orEmpty())
        val queryTitle = normalizeToken(parts.getOrNull(1).orEmpty())
        if (queryTitle.length < 3) return null

        var bestTrack: OfflineTrack? = null
        var bestScore = 0

        for (track in allTracks) {
            val tTitle = normalizeToken(track.title)
            if (tTitle.isBlank()) continue
            val tArtist = normalizeToken(track.artist)

            val titleExact = tTitle == queryTitle
            val titleContains = !titleExact && queryTitle.length >= 5 &&
                (tTitle.contains(queryTitle) || queryTitle.contains(tTitle))
            if (!titleExact && !titleContains) continue

            val artistMatches = queryArtist.isNotBlank() && tArtist.isNotBlank() &&
                (tArtist == queryArtist || tArtist.contains(queryArtist) || queryArtist.contains(tArtist))

            // Require artist match unless exact title is distinctive (>= 8 chars)
            if (!artistMatches && !(titleExact && queryTitle.length >= 8 && queryArtist.isBlank())) {
                continue
            }

            val ext = track.fileName.substringAfterLast('.', "").lowercase()
            val losslessBonus = if (ext in LOSSLESS_EXTENSIONS) 15 else 0
            val score = (if (titleExact) 100 else 60) + (if (artistMatches) 50 else 0) + losslessBonus

            if (score > bestScore) {
                bestScore = score
                bestTrack = track
            }
        }

        val winner = bestTrack ?: return null
        val ext = winner.fileName.substringAfterLast('.', "").lowercase()
        val isLossless = ext in LOSSLESS_EXTENSIONS
        val formatTag = when {
            ext == "flac" -> "FLAC"
            ext == "wav" -> "WAV"
            ext == "alac" -> "ALAC"
            ext.isNotBlank() -> ext.uppercase(Locale.US)
            else -> "PLIK"
        }
        return RadioLibraryMatch(track = winner, isLossless = isLossless, formatTag = formatTag)
    }

    /**
     * Smooth acoustic exponential fade-out curve for the final [fadeDurationSec] seconds
     * of the sleep timer. Returns 1.0f outside the fade window and ramps gently down to 0.0f.
     */
    fun computeSleepFadeVolume(remainingSec: Int, fadeDurationSec: Int = 30): Float {
        if (fadeDurationSec <= 0 || remainingSec >= fadeDurationSec) return 1f
        if (remainingSec <= 0) return 0f
        val linear = remainingSec.toFloat() / fadeDurationSec.toFloat()
        return linear.toDouble().pow(1.8).toFloat().coerceIn(0.02f, 1f)
    }

    /**
     * Formats saved Radar songs into a clean shareable playlist text.
     */
    fun formatRadarPlaylistText(savedTracks: List<SavedRadioTrack>): String {
        if (savedTracks.isEmpty()) return ""
        val fmt = SimpleDateFormat("dd.MM.yyyy", Locale.getDefault())
        return buildString {
            appendLine("3DAC Player · Zapisane z radia (${plural(savedTracks.size, "utwór", "utwory", "utworów")})")
            appendLine()
            savedTracks.forEachIndexed { idx, item ->
                val date = fmt.format(Date(item.savedAtMs))
                appendLine("${idx + 1}. ${item.trackTitle} — [${item.stationName}, $date]")
            }
        }.trim()
    }

    internal fun normalizeToken(raw: String): String {
        val noNoise = NOISE_PARENS.replace(raw, " ")
        val decomposed = Normalizer.normalize(noNoise, Normalizer.Form.NFD)
        val ascii = decomposed.replace(Regex("\\p{InCombiningDiacriticalMarks}+"), "")
            .replace('ł', 'l')
            .replace('Ł', 'l')
            .lowercase(Locale.US)
        return MULTI_SPACE.replace(NON_ALNUM.replace(ascii, " "), " ").trim()
    }
}
