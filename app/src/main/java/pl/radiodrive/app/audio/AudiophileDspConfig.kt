package pl.radiodrive.app.audio

import kotlin.math.abs
import pl.radiodrive.app.data.HearingDspTarget
import pl.radiodrive.app.data.ParametricEq

/**
 * Immutable DSP parameter snapshot read lock-free on the real-time audio rendering thread.
 */
data class AudiophileDspConfig(
    val bitPerfectDirect: Boolean = false,
    val eqEnabled: Boolean = false,
    val tenBandGainsDb: DoubleArray = DoubleArray(10),
    val subBassShelfDb: Double = 0.0,
    val autoHeadroomEnabled: Boolean = true,
    val stereoWidth: Double = 1.0,         // 0.60 .. 1.60 (1.0 = neutral)
    val crossfeedEnabled: Boolean = false, // Bauer BS2B headphone crossfeed
    val tubeWarmth: Double = 0.0,          // 0.0 .. 1.0 (Class-A 2nd-order harmonic warmth)
    val psychoacousticContourEnabled: Boolean = false, // ISO-226 Fletcher-Munson low-volume contour
    val systemVolumeFraction: Double = 1.0,            // 0.0 .. 1.0 (STREAM_MUSIC ratio)
    val roadSubBassBoostDb: Double = 0.0,              // GPS Speed-Adaptive 62 Hz road-noise recovery
    val roadVocalPresenceBoostDb: Double = 0.0,        // GPS Speed-Adaptive 2.8 kHz vocal clarity
    val roadAirDetailBoostDb: Double = 0.0,            // GPS Speed-Adaptive 10 kHz wind-hiss detail recovery
    val truePeakLimiterEnabled: Boolean = true,
    val replayGainDb: Double = 0.0,                    // ReplayGain / R128 normalisation (per track)
    /** Per-device AutoEQ correction (headphones), applied before the user's EQ. */
    val parametricEq: ParametricEq? = null,
    /** Salon mode (dryer noise) band boosts, [SalonMode.BANDS_HZ] order; null = off. */
    val salonFilterGainsDb: DoubleArray? = null,
    val salonTrimDb: Double = 0.0,
    /** Salon mode speech compressor (audiobooks / podcasts). */
    val salonSpeech: Boolean = false,
    /** Personal hearing correction (per ear), from the quiet hearing test. */
    val hearing: HearingDspTarget? = null,
    /** Podcasts: quiet and loud voices closer together ([VoiceLevelStage]). */
    val voiceLevel: Boolean = false
) {

    override fun equals(other: Any?): Boolean {
        if (this === other) return true
        if (other !is AudiophileDspConfig) return false
        return bitPerfectDirect == other.bitPerfectDirect &&
            eqEnabled == other.eqEnabled &&
            tenBandGainsDb.contentEquals(other.tenBandGainsDb) &&
            subBassShelfDb == other.subBassShelfDb &&
            autoHeadroomEnabled == other.autoHeadroomEnabled &&
            stereoWidth == other.stereoWidth &&
            crossfeedEnabled == other.crossfeedEnabled &&
            tubeWarmth == other.tubeWarmth &&
            psychoacousticContourEnabled == other.psychoacousticContourEnabled &&
            abs(systemVolumeFraction - other.systemVolumeFraction) < 0.01 &&
            abs(roadSubBassBoostDb - other.roadSubBassBoostDb) < 0.05 &&
            abs(roadVocalPresenceBoostDb - other.roadVocalPresenceBoostDb) < 0.05 &&
            abs(roadAirDetailBoostDb - other.roadAirDetailBoostDb) < 0.05 &&
            truePeakLimiterEnabled == other.truePeakLimiterEnabled &&
            abs(replayGainDb - other.replayGainDb) < 0.01 &&
            parametricEq == other.parametricEq &&
            salonFilterGainsDb.contentEquals(other.salonFilterGainsDb) &&
            salonTrimDb == other.salonTrimDb &&
            salonSpeech == other.salonSpeech &&
            hearing == other.hearing &&
            voiceLevel == other.voiceLevel
    }

    override fun hashCode(): Int {
        var r = bitPerfectDirect.hashCode()
        r = 31 * r + eqEnabled.hashCode()
        r = 31 * r + tenBandGainsDb.contentHashCode()
        r = 31 * r + subBassShelfDb.hashCode()
        r = 31 * r + autoHeadroomEnabled.hashCode()
        r = 31 * r + stereoWidth.hashCode()
        r = 31 * r + crossfeedEnabled.hashCode()
        r = 31 * r + tubeWarmth.hashCode()
        r = 31 * r + psychoacousticContourEnabled.hashCode()
        r = 31 * r + (systemVolumeFraction * 100).toInt()
        r = 31 * r + (roadSubBassBoostDb * 20).toInt()
        r = 31 * r + (roadVocalPresenceBoostDb * 20).toInt()
        r = 31 * r + (roadAirDetailBoostDb * 20).toInt()
        r = 31 * r + truePeakLimiterEnabled.hashCode()
        r = 31 * r + (replayGainDb * 100).toInt()
        r = 31 * r + (parametricEq?.hashCode() ?: 0)
        r = 31 * r + (salonFilterGainsDb?.contentHashCode() ?: 0)
        r = 31 * r + salonTrimDb.hashCode()
        r = 31 * r + salonSpeech.hashCode()
        r = 31 * r + (hearing?.hashCode() ?: 0)
        r = 31 * r + voiceLevel.hashCode()
        return r
    }
}
