package pl.radiodrive.app.audio

import kotlin.math.log10
import kotlin.math.min

/** Loudness normalisation mode for local music (ReplayGain 2.0 / EBU R128 tags). */
enum class ReplayGainMode(val labelPl: String) {
    OFF("Wyłączone"),
    TRACK("Utwór"),
    ALBUM("Album")
}

data class ReplayGainInfo(
    val trackGainDb: Double? = null,
    val trackPeak: Double? = null,
    val albumGainDb: Double? = null,
    val albumPeak: Double? = null
) {
    val isEmpty: Boolean get() = trackGainDb == null && albumGainDb == null
}

/**
 * Pure tag parsing / gain maths so it can be unit-tested without Media3.
 *
 * Supported keys (case-insensitive): REPLAYGAIN_TRACK_GAIN / _PEAK, REPLAYGAIN_ALBUM_GAIN / _PEAK
 * (Vorbis comments, ID3 TXXX, MP4 ----:com.apple.iTunes:replaygain_*) and R128_TRACK_GAIN /
 * R128_ALBUM_GAIN (Opus: Q7.8 integer relative to -23 LUFS, converted to the ReplayGain -18 LUFS reference).
 */
object ReplayGain {
    private const val R128_TO_RG_OFFSET_DB = 5.0
    const val MAX_BOOST_DB = 12.0
    const val MAX_CUT_DB = -24.0

    fun parse(tags: List<Pair<String, String>>): ReplayGainInfo {
        var tg: Double? = null
        var tp: Double? = null
        var ag: Double? = null
        var ap: Double? = null
        var r128t: Double? = null
        var r128a: Double? = null
        for ((rawKey, rawValue) in tags) {
            val key = rawKey.trim().lowercase().substringAfterLast(':')
            when (key) {
                "replaygain_track_gain" -> tg = parseDb(rawValue) ?: tg
                "replaygain_track_peak" -> tp = parseNumber(rawValue) ?: tp
                "replaygain_album_gain" -> ag = parseDb(rawValue) ?: ag
                "replaygain_album_peak" -> ap = parseNumber(rawValue) ?: ap
                "r128_track_gain" -> r128t = rawValue.trim().toIntOrNull()?.let { it / 256.0 + R128_TO_RG_OFFSET_DB } ?: r128t
                "r128_album_gain" -> r128a = rawValue.trim().toIntOrNull()?.let { it / 256.0 + R128_TO_RG_OFFSET_DB } ?: r128a
            }
        }
        return ReplayGainInfo(
            trackGainDb = tg ?: r128t,
            trackPeak = tp?.takeIf { it > 0.0 },
            albumGainDb = ag ?: r128a,
            albumPeak = ap?.takeIf { it > 0.0 }
        )
    }

    /**
     * Gain to apply in dB. Album mode falls back to track values (and vice versa); untagged files
     * get [untaggedGainDb]. With [preventClipping] the gain is capped so that peak * gain <= 1.0.
     */
    fun computeGainDb(
        info: ReplayGainInfo,
        mode: ReplayGainMode,
        preampDb: Double = 0.0,
        untaggedGainDb: Double = 0.0,
        preventClipping: Boolean = true
    ): Double {
        if (mode == ReplayGainMode.OFF) return 0.0
        val (gain, peak) = when (mode) {
            ReplayGainMode.ALBUM -> (info.albumGainDb ?: info.trackGainDb) to (info.albumPeak ?: info.trackPeak)
            else -> (info.trackGainDb ?: info.albumGainDb) to (info.trackPeak ?: info.albumPeak)
        }
        var result = if (gain == null) untaggedGainDb else gain + preampDb
        if (preventClipping && peak != null && peak > 0.0) {
            result = min(result, -20.0 * log10(peak))
        }
        return result.coerceIn(MAX_CUT_DB, MAX_BOOST_DB)
    }

    private fun parseDb(value: String): Double? =
        value.trim().replace(',', '.').removeSuffix("dB").removeSuffix("db").removeSuffix("DB").trim().toDoubleOrNull()

    private fun parseNumber(value: String): Double? = value.trim().replace(',', '.').toDoubleOrNull()
}
