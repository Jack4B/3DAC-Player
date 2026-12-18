package pl.radiodrive.app.audio

import pl.radiodrive.app.model.CarCabinProfile
import kotlin.math.pow

/**
 * Real-time psychoacoustic road-noise compensation offsets computed from vehicle speed (km/h)
 * and cabin noise profile. Applied smoothly in 64-bit Float inside [SonoraAudiophileDspCore]
 * without altering the user's saved EQ preset.
 */
data class RoadNoiseCompensation(
    val speedKmh: Float = 0f,
    val subBassBoostDb: Double = 0.0,       // 62 Hz low-shelf recovering tire-rumble masking
    val vocalPresenceBoostDb: Double = 0.0, // 2.8 kHz peaking filter restoring speech & radio clarity
    val airDetailBoostDb: Double = 0.0      // 10 kHz high-shelf recovering wind-hiss detail loss
) {
    val isActive: Boolean
        get() = subBassBoostDb >= 0.05 || vocalPresenceBoostDb >= 0.05 || airDetailBoostDb >= 0.05
}

/**
 * Pure psychoacoustic car-cabin road-noise compensation engine (zero Android dependencies).
 *
 * Physics basis:
 * - Rolling tire & engine cabin noise rises nonlinearly above ~35 km/h (roughly +3..4 dB per
 *   doubling of speed, peaking in 40..120 Hz and broadband wind hiss above 2 kHz).
 * - Below 35 km/h (idle / city traffic): 0.0 dB compensation -> 100% pure studio linearity.
 * - 35 .. 140 km/h: smooth monotonic power curve (t^1.35) tailored by [CarCabinProfile]
 *   (Quiet EV vs Standard Sedan vs Loud SUV/Highway) and source type (Music vs Audiobook/Talk).
 */
object RoadNoiseAcousticEngine {

    private const val THRESHOLD_KMH = 35.0
    private const val MAX_SPEED_KMH = 140.0

    fun computeCompensation(
        speedKmh: Double,
        profile: CarCabinProfile,
        isSpeechSource: Boolean
    ): RoadNoiseCompensation {
        val clampedSpeed = speedKmh.coerceIn(0.0, 220.0)
        if (clampedSpeed <= THRESHOLD_KMH) {
            return RoadNoiseCompensation(speedKmh = clampedSpeed.toFloat())
        }

        val normalized = ((clampedSpeed - THRESHOLD_KMH) / (MAX_SPEED_KMH - THRESHOLD_KMH))
            .coerceIn(0.0, 1.0)
        val curve = normalized.pow(1.35)
        val scale = profile.intensityScale

        // Audiobooks/Talk need crisp vocal presence without boomy sub-bass;
        // Music benefits from full sub-bass masking recovery + gentle presence & air.
        val rawSub = if (isSpeechSource) curve * 1.4 * scale else curve * 4.2 * scale
        val rawPresence = if (isSpeechSource) curve * 3.4 * scale else curve * 2.4 * scale
        val rawAir = if (isSpeechSource) curve * 1.0 * scale else curve * 1.6 * scale

        return RoadNoiseCompensation(
            speedKmh = clampedSpeed.toFloat(),
            subBassBoostDb = rawSub.coerceIn(0.0, 5.5),
            vocalPresenceBoostDb = rawPresence.coerceIn(0.0, 4.2),
            airDetailBoostDb = rawAir.coerceIn(0.0, 2.5)
        )
    }

    /**
     * Exponential Moving Average (EMA) smoother for raw GPS speed readings
     * so tunnel glitches or satellite jitter never cause audible EQ pumping.
     */
    fun smoothSpeedKmh(previousKmh: Double, rawSpeedKmh: Double, alpha: Double = 0.28): Double {
        val safeRaw = rawSpeedKmh.coerceIn(0.0, 240.0)
        val safePrev = previousKmh.coerceIn(0.0, 240.0)
        val a = alpha.coerceIn(0.05, 0.95)
        // Quick drop to 0 when stopped cleanly (< 2.5 km/h)
        if (safeRaw < 2.5 && safePrev < 6.0) return 0.0
        return safePrev + a * (safeRaw - safePrev)
    }
}
