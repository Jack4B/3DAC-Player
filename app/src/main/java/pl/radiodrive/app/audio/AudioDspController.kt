package pl.radiodrive.app.audio

import android.media.audiofx.BassBoost
import android.media.audiofx.DynamicsProcessing
import android.media.audiofx.Equalizer
import android.media.audiofx.LoudnessEnhancer
import android.os.Build
import androidx.annotation.OptIn
import androidx.annotation.RequiresApi
import androidx.media3.common.C
import androidx.media3.common.util.UnstableApi

/**
 * Audiophile Studio DSP 2.0 processor managing Android's native 5-band Equalizer,
 * BassBoost, LoudnessEnhancer, AND Android 9+ DynamicsProcessing
 * (Multi-Band Car Cabin Leveler/Compressor + Anti-Clip Studio Limiter)
 * per active ExoPlayer audioSessionId.
 */
@OptIn(UnstableApi::class)
class AudioDspController {

    private var attachedSessionId: Int = C.AUDIO_SESSION_ID_UNSET
    private var equalizer: Equalizer? = null
    private var bassBoost: BassBoost? = null
    private var loudnessEnhancer: LoudnessEnhancer? = null
    private var dynamicsProcessing: DynamicsProcessing? = null

    private var eqEnabled: Boolean = false
    private var bandGainsDb: List<Float> = listOf(0f, 0f, 0f, 0f, 0f)
    private var bassStrength: Int = 0
    private var loudnessGainDb: Int = 0
    private var carCompressorEnabled: Boolean = false
    private var limiterEnabled: Boolean = true

    fun attachToSession(sessionId: Int) {
        if (sessionId == C.AUDIO_SESSION_ID_UNSET || sessionId <= 0) return
        if (sessionId != attachedSessionId) {
            release()
            attachedSessionId = sessionId
            runCatching { equalizer = Equalizer(0, sessionId) }
            runCatching { bassBoost = BassBoost(0, sessionId) }
            runCatching { loudnessEnhancer = LoudnessEnhancer(sessionId) }
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                initDynamicsProcessing(sessionId)
            }
        }
        applyAll()
    }

    fun updateEqualizer(enabled: Boolean, gainsDb: List<Float>, bassBoostStrength: Int) {
        eqEnabled = enabled
        if (gainsDb.size == 5) {
            bandGainsDb = gainsDb
        }
        bassStrength = bassBoostStrength.coerceIn(0, 1000)
        applyAll()
    }

    fun updateDynamics(carCompressor: Boolean, antiClipLimiter: Boolean) {
        carCompressorEnabled = carCompressor
        limiterEnabled = antiClipLimiter
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            applyDynamicsProcessing()
        }
    }

    fun updateLoudnessGain(gainDb: Int) {
        loudnessGainDb = gainDb.coerceIn(0, 9)
        applyLoudness()
    }

    private fun applyAll() {
        applyEqualizer()
        applyBassBoost()
        applyLoudness()
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            applyDynamicsProcessing()
        }
    }

    @RequiresApi(Build.VERSION_CODES.P)
    private fun initDynamicsProcessing(sessionId: Int) {
        runCatching {
            val config = DynamicsProcessing.Config.Builder(
                DynamicsProcessing.VARIANT_FAVOR_FREQUENCY_RESOLUTION,
                2,
                false, 0, // Pre-EQ handled cleanly by Equalizer
                true, 3,  // 3-band Multi-Band Compressor (Low / Vocal Mid / High) for Car Cabin Leveling
                false, 0, // Post-EQ off
                true      // Studio Anti-Clip Limiter enabled
            ).build()
            dynamicsProcessing = DynamicsProcessing(0, sessionId, config)
        }
    }

    @RequiresApi(Build.VERSION_CODES.P)
    private fun applyDynamicsProcessing() {
        val dp = dynamicsProcessing ?: return
        runCatching {
            val shouldEnable = carCompressorEnabled || (limiterEnabled && (eqEnabled || loudnessGainDb > 0))
            dp.enabled = shouldEnable
            if (!shouldEnable) return

            // 3-band Car Cabin Leveler: gently boosts quiet vocal/mid passages above highway noise
            // while keeping bass/highs controlled and natural.
            val mbc = DynamicsProcessing.Mbc(carCompressorEnabled, carCompressorEnabled, 3)
            val cutoffs = floatArrayOf(220f, 3800f, 20000f)
            val preGains = floatArrayOf(1.5f, 3.5f, 1.5f)
            val postGains = floatArrayOf(0.5f, 2.0f, 0.5f)
            for (b in 0 until 3) {
                val band = DynamicsProcessing.MbcBand(
                    carCompressorEnabled,
                    cutoffs[b],
                    20f,   // attack ms
                    180f,  // release ms
                    2.8f,  // compression ratio 2.8:1
                    -22f,  // threshold dB
                    6f,    // soft knee width dB
                    -65f,  // noise gate threshold dB
                    1.0f,  // expander ratio
                    preGains[b],
                    postGains[b]
                )
                mbc.setBand(b, band)
            }
            dp.setMbcAllChannelsTo(mbc)

            // Studio Anti-Clip Limiter: prevents speaker distortion when Car EQ / Bass Boost is high
            val limiter = DynamicsProcessing.Limiter(
                true,
                limiterEnabled,
                0,
                2.0f,   // fast 2ms attack
                60.0f,  // smooth 60ms release
                10.0f,  // 10:1 brickwall-style ratio
                -1.0f,  // -1 dBFS ceiling
                0.0f    // 0 dB post gain
            )
            dp.setLimiterAllChannelsTo(limiter)
        }
    }

    private fun applyEqualizer() {
        val eq = equalizer ?: return
        runCatching {
            eq.enabled = eqEnabled
            if (!eqEnabled) return
            val bandCount = eq.numberOfBands.toInt()
            val range = eq.bandLevelRange
            val minMb = range[0].toInt()
            val maxMb = range[1].toInt()

            for (i in 0 until bandCount) {
                val gainDb = mapBandGainDb(i, bandCount, bandGainsDb)
                val targetMb = (gainDb * 100f).toInt().coerceIn(minMb, maxMb).toShort()
                eq.setBandLevel(i.toShort(), targetMb)
            }
        }
    }

    private fun applyBassBoost() {
        val bb = bassBoost ?: return
        runCatching {
            val active = eqEnabled && bassStrength > 0
            bb.enabled = active
            if (active && bb.strengthSupported) {
                bb.setStrength(bassStrength.toShort())
            }
        }
    }

    private fun applyLoudness() {
        val le = loudnessEnhancer ?: return
        runCatching {
            val active = loudnessGainDb > 0
            le.enabled = active
            if (active) {
                le.setTargetGain(loudnessGainDb * 100) // 1 dB = 100 mB
            }
        }
    }

    fun release() {
        runCatching { equalizer?.release() }
        runCatching { bassBoost?.release() }
        runCatching { loudnessEnhancer?.release() }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            runCatching { dynamicsProcessing?.release() }
        }
        equalizer = null
        bassBoost = null
        loudnessEnhancer = null
        dynamicsProcessing = null
        attachedSessionId = C.AUDIO_SESSION_ID_UNSET
    }

    companion object {
        data class EffectiveDspProfile(
            val eqEnabled: Boolean,
            val bandGainsDb: List<Float>,
            val bassBoostStrength: Int,
            val activeProfileLabel: String
        )

        /**
         * Unique 3-in-1 Smart Per-Source Audio Profile:
         * - Audiobooks automatically get crystal-clear vocal clarity (removes muddy bass boom in car)
         * - Talk-heavy Polish stations (Radio 357, RNŚ, TOK FM) get warm voice presence when EQ is on
         * - Offline FLAC/MP3 Music & Music Radio get the user's full audiophile/car EQ + Bass Boost.
         */
        fun resolveEffectiveProfile(
            source: pl.radiodrive.app.model.PlaybackSource,
            isTalkHeavyStation: Boolean,
            settings: pl.radiodrive.app.model.AppSettings
        ): EffectiveDspProfile {
            if (!settings.autoSourceEqEnabled) {
                return EffectiveDspProfile(
                    eqEnabled = settings.eqEnabled,
                    bandGainsDb = settings.eqBandGainsDb,
                    bassBoostStrength = settings.bassBoostStrength,
                    activeProfileLabel = if (settings.eqEnabled) settings.eqPreset.labelPl else "Flat"
                )
            }
            return when (source) {
                pl.radiodrive.app.model.PlaybackSource.AUDIOBOOK -> EffectiveDspProfile(
                    eqEnabled = true,
                    bandGainsDb = pl.radiodrive.app.model.EqPreset.VOCAL.bandGainsDb,
                    bassBoostStrength = 0,
                    activeProfileLabel = "Auto · Wokal / Książka"
                )
                pl.radiodrive.app.model.PlaybackSource.RADIO -> {
                    if (isTalkHeavyStation && settings.eqEnabled) {
                        EffectiveDspProfile(
                            eqEnabled = true,
                            bandGainsDb = listOf(0.5f, 1.0f, 2.0f, 2.0f, 1.0f),
                            bassBoostStrength = (settings.bassBoostStrength / 3).coerceIn(0, 150),
                            activeProfileLabel = "Auto · Radio Mowa + Muzyka"
                        )
                    } else {
                        EffectiveDspProfile(
                            eqEnabled = settings.eqEnabled,
                            bandGainsDb = settings.eqBandGainsDb,
                            bassBoostStrength = settings.bassBoostStrength,
                            activeProfileLabel = if (settings.eqEnabled) settings.eqPreset.labelPl else "Flat"
                        )
                    }
                }
                pl.radiodrive.app.model.PlaybackSource.OFFLINE -> EffectiveDspProfile(
                    eqEnabled = settings.eqEnabled,
                    bandGainsDb = settings.eqBandGainsDb,
                    bassBoostStrength = settings.bassBoostStrength,
                    activeProfileLabel = if (settings.eqEnabled) settings.eqPreset.labelPl else "Flat"
                )
            }
        }

        internal fun mapBandGainDb(bandIndex: Int, totalBands: Int, fiveBandGains: List<Float>): Float {
            if (fiveBandGains.isEmpty() || totalBands <= 0) return 0f
            if (totalBands == fiveBandGains.size) return fiveBandGains[bandIndex]
            val ratio = bandIndex.toFloat() / (totalBands - 1).coerceAtLeast(1).toFloat()
            val mappedIdx = (ratio * (fiveBandGains.size - 1)).toInt().coerceIn(0, fiveBandGains.lastIndex)
            return fiveBandGains[mappedIdx]
        }
    }
}
