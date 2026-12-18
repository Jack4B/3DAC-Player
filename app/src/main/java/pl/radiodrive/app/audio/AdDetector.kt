package pl.radiodrive.app.audio

import java.text.Normalizer

enum class AdSignal {
    AD_START,
    AD_END,
    NEUTRAL
}

data class AdDetectionResult(
    val isAd: Boolean,
    val signal: AdSignal = if (isAd) AdSignal.AD_START else AdSignal.NEUTRAL,
    val isExplicitMarker: Boolean = false,
    val isPreRoll: Boolean = false,
    val durationMs: Long? = null,
    val reason: String? = null
)

/**
 * Multi-layer radio stream metadata classifier for Polish & international stations.
 * Layer 1: Deterministic CDN & broadcast markers:
 *   - RMF / Interia: `START_AD_BREAK` / `STOP_AD_BREAK`
 *   - Revma (Radio 357): `StreamTitle='AD';`
 *   - Adswizz: `adw_ad='true'`, `insertionType='preroll'|'midroll'`, `durationMilliseconds='...'`
 * Layer 2: Normalized Polish commercial keywords in ICY metadata.
 * Layer 3: Commercial-break metadata clearing heuristic (music stations only).
 */
class AdDetector {

    private var lastConfirmedMusicTitle: String? = null
    private var emptyTransitionCount: Int = 0

    fun reset() {
        lastConfirmedMusicTitle = null
        emptyTransitionCount = 0
    }

    fun evaluate(
        stationName: String,
        isStationAdFree: Boolean,
        rawTitle: String?,
        rawArtist: String?,
        keywordsCsv: String,
        rawIcyMetadata: String? = null
    ): AdDetectionResult {
        val explicit = detectExplicitStreamAd(rawIcyMetadata = rawIcyMetadata, streamTitle = rawTitle)
        if (explicit.signal == AdSignal.AD_START || explicit.signal == AdSignal.AD_END) {
            emptyTransitionCount = 0
            return explicit
        }

        if (isStationAdFree) {
            return AdDetectionResult(isAd = false, signal = AdSignal.NEUTRAL)
        }

        val combined = listOfNotNull(rawArtist, rawTitle)
            .map { it.trim() }
            .filter { it.isNotEmpty() }
            .joinToString(" - ")

        val normalized = normalizePolish(combined)
        val normalizedStation = normalizePolish(stationName)

        val keywords = keywordsCsv.split(',')
            .map { normalizePolish(it) }
            .filter { it.length >= 2 }

        for (kw in keywords) {
            val regex = Regex("\\b${Regex.escape(kw)}\\b")
            if (regex.containsMatchIn(normalized)) {
                emptyTransitionCount = 0
                return AdDetectionResult(
                    isAd = true,
                    signal = AdSignal.AD_START,
                    isExplicitMarker = false,
                    reason = "Wykryto słowo kluczowe: $kw"
                )
            }
        }

        val looksLikeTrack = combined.contains(" - ") && combined.length >= 7
        if (looksLikeTrack && normalized != normalizedStation) {
            lastConfirmedMusicTitle = combined
            emptyTransitionCount = 0
            return AdDetectionResult(isAd = false, signal = AdSignal.AD_END)
        }

        val isStationOnlyOrBlank = normalized.isBlank() ||
            normalized == normalizedStation ||
            normalized.startsWith("sluchasz $normalizedStation") ||
            normalized.startsWith("teraz $normalizedStation")

        if (isStationOnlyOrBlank && lastConfirmedMusicTitle != null) {
            emptyTransitionCount++
            if (normalized.isNotBlank() || emptyTransitionCount >= 2) {
                return AdDetectionResult(
                    isAd = true,
                    signal = AdSignal.AD_START,
                    isExplicitMarker = false,
                    reason = "Przerwa w metadanych utworu (blok reklamowy)"
                )
            }
        }

        return AdDetectionResult(isAd = false, signal = AdSignal.NEUTRAL)
    }

    companion object {
        private val STREAM_TITLE_REGEX = Regex("StreamTitle='(.*?)';", RegexOption.IGNORE_CASE)
        private val DURATION_MS_REGEX = Regex("durationMilliseconds='(\\d+)'", RegexOption.IGNORE_CASE)

        private val EXPLICIT_AD_START_TITLES = setOf(
            "ad",
            "ads",
            "advert",
            "advertisement",
            "adbreak",
            "ad break",
            "start ad break",
            "start_ad_break",
            "ad_break",
            "begin_ad",
            "commercial",
            "commercial break",
            "preroll",
            "pre-roll",
            "midroll",
            "mid-roll",
            "reklama",
            "reklamy",
            "blok reklamowy"
        )

        private val EXPLICIT_AD_END_TITLES = setOf(
            "stop_ad_break",
            "stop ad break",
            "end_ad_break",
            "end ad break",
            "end_ad",
            "ad_end"
        )

        fun extractStreamTitle(rawIcyMetadata: String): String? {
            return STREAM_TITLE_REGEX.find(rawIcyMetadata)?.groupValues?.getOrNull(1)?.trim()
        }

        fun extractAdDurationMs(rawIcyMetadata: String): Long? {
            return DURATION_MS_REGEX.find(rawIcyMetadata)?.groupValues?.getOrNull(1)?.toLongOrNull()
        }

        fun detectExplicitStreamAd(
            rawIcyMetadata: String?,
            streamTitle: String?
        ): AdDetectionResult {
            val raw = rawIcyMetadata.orEmpty()
            val rawLower = raw.lowercase()
            val title = (streamTitle ?: extractStreamTitle(raw)).orEmpty().trim()
            val titleLower = title.lowercase()
            val normalizedTitle = normalizePolish(title)
            val durationMs = extractAdDurationMs(raw)

            // Explicit END-of-ad markers (RMF/Interia emits STOP_AD_BREAK!)
            if (titleLower in EXPLICIT_AD_END_TITLES || normalizedTitle in EXPLICIT_AD_END_TITLES) {
                return AdDetectionResult(
                    isAd = false,
                    signal = AdSignal.AD_END,
                    isExplicitMarker = true,
                    reason = "Koniec bloku reklamowego ($title)"
                )
            }

            // Explicit START-of-ad markers (RMF START_AD_BREAK, Adswizz, Revma AD)
            val isPreRollTag = rawLower.contains("insertiontype='preroll'") ||
                rawLower.contains("insertiontype=\"preroll\"") ||
                normalizedTitle == "preroll" ||
                normalizedTitle == "pre-roll"

            val isAdswizz = rawLower.contains("adw_ad='true'") ||
                rawLower.contains("adw_ad=\"true\"") ||
                rawLower.contains("insertiontype='midroll'") ||
                rawLower.contains("adid='")

            if (isPreRollTag || isAdswizz) {
                return AdDetectionResult(
                    isAd = true,
                    signal = AdSignal.AD_START,
                    isExplicitMarker = true,
                    isPreRoll = isPreRollTag,
                    durationMs = durationMs,
                    reason = if (isPreRollTag) {
                        "Reklama startowa (pre-roll Adswizz)"
                    } else {
                        "Znacznik reklamy (adw_ad)"
                    }
                )
            }

            if (titleLower in EXPLICIT_AD_START_TITLES || normalizedTitle in EXPLICIT_AD_START_TITLES) {
                return AdDetectionResult(
                    isAd = true,
                    signal = AdSignal.AD_START,
                    isExplicitMarker = true,
                    isPreRoll = titleLower == "ad" || titleLower == "preroll",
                    durationMs = durationMs,
                    reason = "Znacznik reklamy ($title)"
                )
            }

            return AdDetectionResult(isAd = false, signal = AdSignal.NEUTRAL)
        }

        fun normalizePolish(input: String): String {
            val mapped = input.lowercase()
                .replace('ł', 'l')
                .replace('ą', 'a')
                .replace('ć', 'c')
                .replace('ę', 'e')
                .replace('ń', 'n')
                .replace('ó', 'o')
                .replace('ś', 's')
                .replace('ź', 'z')
                .replace('ż', 'z')
            val decomposed = Normalizer.normalize(mapped, Normalizer.Form.NFD)
            return decomposed.replace(Regex("\\p{InCombiningDiacriticalMarks}+"), "")
                .replace(Regex("[^a-z0-9\\s_-]"), " ")
                .replace(Regex("\\s+"), " ")
                .trim()
        }
    }
}
