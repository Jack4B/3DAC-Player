package pl.radiodrive.app.audio.playback

import android.content.Context
import android.media.AudioDeviceCallback
import android.media.AudioDeviceInfo
import android.media.AudioManager
import androidx.annotation.OptIn
import androidx.media3.common.util.UnstableApi
import kotlin.math.abs
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import pl.radiodrive.app.audio.AudioDspController
import pl.radiodrive.app.audio.AudiophileDspConfig
import pl.radiodrive.app.audio.PlaybackEngineBridge
import pl.radiodrive.app.audio.ReplayGain
import pl.radiodrive.app.audio.ReplayGainInfo
import pl.radiodrive.app.audio.RoadNoiseAcousticEngine
import pl.radiodrive.app.audio.RoadNoiseCompensation
import pl.radiodrive.app.audio.RoadSpeedTracker
import pl.radiodrive.app.audio.SalonRuntime
import pl.radiodrive.app.audio.SalonWatch
import pl.radiodrive.app.audio.SonoraAudiophileDspCore
import pl.radiodrive.app.audio.SonoraAudiophileProcessor
import pl.radiodrive.app.audio.SpectrumPacer
import pl.radiodrive.app.audio.buildDeviceProfileFromSettings
import pl.radiodrive.app.audio.detectActiveAudioDeviceIdentity
import pl.radiodrive.app.audio.hasDspSettingsChanged
import pl.radiodrive.app.audio.readSystemMusicVolumeFraction
import pl.radiodrive.app.data.AutoEq
import pl.radiodrive.app.data.HearingCorrection
import pl.radiodrive.app.data.ParametricEq
import pl.radiodrive.app.data.PodcastCodec
import pl.radiodrive.app.data.SalonMode
import pl.radiodrive.app.model.AppSettings
import pl.radiodrive.app.model.DeviceAudioProfile
import pl.radiodrive.app.model.MasteringTelemetrySnapshot
import pl.radiodrive.app.model.PlaybackSource
import pl.radiodrive.app.util.quietly

/**
 * What the sound goes through for the source and the output playing now: equaliser, ReplayGain,
 * Salon mode, hearing, road noise, and the sound profile of each device.
 */
@OptIn(UnstableApi::class)
internal class SoundSettings(parts: PlaybackParts) : PlaybackPart(parts) {
    val audiophileProcessor = SonoraAudiophileProcessor()

    /** Mirrors [audiophileProcessor] for the tail player of a true crossfade, so the fade-out sounds the same. */
    val crossfadeTailProcessor = SonoraAudiophileProcessor()

    val radioAudiophileProcessor = SonoraAudiophileProcessor()
    val radioDsp = AudioDspController()
    val localDsp = AudioDspController()
    var audioManager: AudioManager? = null
    var activeDeviceKey: String = "SPEAKER"
    var activeDeviceLabel: String = "Głośnik telefonu"
    private var savedDeviceProfiles: Map<String, DeviceAudioProfile> = emptyMap()
    private var isApplyingDeviceProfile = false
    var lastSystemVolumeFraction: Double = 1.0
    val roadSpeed by lazy { RoadSpeedTracker(service) { applyEffectiveDspForActiveSource() } }
    val salonWatch = SalonWatch(service) { audioManager }

    /** ReplayGain / R128 tags of the currently playing local track. */
    var currentReplayGainInfo = ReplayGainInfo()

    private var autoEqRaw: String? = null
    private var autoEqDecoded: ParametricEq? = null

    private val audioDeviceCallback = object : AudioDeviceCallback() {
        override fun onAudioDevicesAdded(addedDevices: Array<out AudioDeviceInfo>?) {
            mainHandler.post { handleAudioOutputDeviceChanged() }
        }

        override fun onAudioDevicesRemoved(removedDevices: Array<out AudioDeviceInfo>?) {
            mainHandler.post { handleAudioOutputDeviceChanged() }
        }
    }

    private fun handleAudioOutputDeviceChanged() {
        val (newKey, newLabel) = detectActiveAudioDeviceIdentity(audioManager)
        if (newKey == activeDeviceKey) return
        activeDeviceKey = newKey
        activeDeviceLabel = newLabel
        PlaybackEngineBridge.updateSnapshot { it.copy(activeDeviceProfileLabel = newLabel, activeDeviceKey = newKey) }
        // The AutoEQ correction follows the headphones that are actually playing.
        if (saved.currentExtras.autoEqByDevice.isNotEmpty() || saved.currentExtras.salon.enabled) applyEffectiveDspForActiveSource()

        if (!currentSettings.perDeviceAudioProfilesEnabled) return
        val profile = savedDeviceProfiles[newKey] ?: return
        serviceScope.launch {
            isApplyingDeviceProfile = true
            try {
                app.preferencesRepository.applyDeviceAudioProfileToSettings(profile)
            } finally {
                delay(250L)
                isApplyingDeviceProfile = false
            }
        }
    }

    fun updateGpsRoadNoiseTracker() =
        roadSpeed.update(shouldListen = currentSettings.roadNoiseDspEnabled && !currentSettings.bitPerfectDirect)

    fun refreshGpsRoadNoiseTracker() {
        updateGpsRoadNoiseTracker()
        applyEffectiveDspForActiveSource()
    }

    private fun currentReplayGainDb(): Double = ReplayGain.computeGainDb(
        info = currentReplayGainInfo,
        mode = currentSettings.replayGainMode,
        preampDb = currentSettings.replayGainPreampDb.toDouble()
    )

    private fun autoEqFor(raw: String?): ParametricEq? {
        if (raw != autoEqRaw) {
            autoEqRaw = raw
            autoEqDecoded = AutoEq.decode(raw)
        }
        return autoEqDecoded
    }

    fun applyEffectiveDspForActiveSource() {
        val pureDirect = currentSettings.bitPerfectDirect
        // Headphone correction for the current output (none in Bit-Perfect Direct).
        val autoEq = if (pureDirect) null else autoEqFor(saved.currentExtras.autoEqByDevice[activeDeviceKey])
        val radioProfile = AudioDspController.resolveEffectiveProfile(
            source = PlaybackSource.RADIO,
            isTalkHeavyStation = radio.current?.isTalkHeavy == true,
            settings = currentSettings
        )
        val radioSubBassShelfDb = if (pureDirect || !radioProfile.eqEnabled) {
            0.0
        } else {
            (radioProfile.bassBoostStrength / 1000.0) * 5.0
        }
        val activeSrc = PlaybackEngineBridge.snapshot.value.activeSource
        val localSource = if (activeSrc == PlaybackSource.AUDIOBOOK) PlaybackSource.AUDIOBOOK else PlaybackSource.OFFLINE
        val localProfile = AudioDspController.resolveEffectiveProfile(
            source = localSource,
            isTalkHeavyStation = false,
            settings = currentSettings
        )

        // Feed our custom 64-bit Float Audiophile DSP processor directly on BOTH localPlayer AND radioPlayer!
        val isAudiobook = localSource == PlaybackSource.AUDIOBOOK
        val subBassShelfDb = if (pureDirect || !localProfile.eqEnabled || isAudiobook) {
            0.0
        } else {
            (localProfile.bassBoostStrength / 1000.0) * 5.0
        }
        val effectiveSpeedKmh = if (currentSettings.roadNoiseDspEnabled && !pureDirect) {
            maxOf(roadSpeed.kmh, currentSettings.simulatedSpeedKmh.toDouble())
        } else 0.0
        val roadComp = if (currentSettings.roadNoiseDspEnabled && !pureDirect) {
            RoadNoiseAcousticEngine.computeCompensation(
                speedKmh = effectiveSpeedKmh,
                profile = currentSettings.carCabinProfile,
                isSpeechSource = isAudiobook || (activeSrc == PlaybackSource.RADIO && radio.current?.isTalkHeavy == true)
            )
        } else RoadNoiseCompensation()

        // Salon mode: masking compensation while the dryer runs (never in Bit-Perfect Direct).
        val salon = saved.currentExtras.salon
        val salonProfile = if (salon.enabled && !pureDirect) salon.profileFor(activeDeviceKey) else null
        val salonOn = salonProfile != null && (salon.manualActive || (salon.autoDetect && SalonRuntime.dryerDetected.value))
        val radioSpeech = salonOn && salon.speechClarity && radio.current?.isTalkHeavy == true
        val localSpeech = salonOn && salon.speechClarity && (isAudiobook ||
            (activeSrc == PlaybackSource.OFFLINE && PodcastCodec.isPodcastTrack(queue.currentOfflineQueue.getOrNull(localPlayer.currentMediaItemIndex))))
        val radioSalon = if (salonOn) SalonMode.dspTarget(salonProfile, salon.strengthPercent, radioSpeech) else null
        val localSalon = if (salonOn) SalonMode.dspTarget(salonProfile, salon.strengthPercent, localSpeech) else null
        salonWatch.active = salonOn
        // Hearing correction for these headphones (never in Bit-Perfect Direct).
        val hearing = saved.currentExtras.hearing
        val hearingTarget = if (hearing.enabled && !pureDirect) {
            hearing.profileFor(activeDeviceKey)?.let { HearingCorrection.dspTarget(it, hearing.strengthPercent) }
        } else null

        PlaybackEngineBridge.updateSnapshot { snap ->
            snap.copy(
                salonAvailable = salonProfile != null,
                salonActive = salonOn,
                activeVehicleSpeedKmh = roadComp.speedKmh,
                roadSubBassBoostDb = roadComp.subBassBoostDb.toFloat(),
                roadVocalBoostDb = roadComp.vocalPresenceBoostDb.toFloat()
            )
        }

        lastSystemVolumeFraction = readSystemMusicVolumeFraction(audioManager)
        radioAudiophileProcessor.updateConfig(
            AudiophileDspConfig(
                bitPerfectDirect = pureDirect,
                eqEnabled = !pureDirect && radioProfile.eqEnabled,
                tenBandGainsDb = SonoraAudiophileDspCore.expandFiveBandsToTen(radioProfile.bandGainsDb),
                subBassShelfDb = radioSubBassShelfDb,
                autoHeadroomEnabled = currentSettings.autoHeadroomEnabled,
                stereoWidth = currentSettings.stereoWidthPercent / 100.0,
                crossfeedEnabled = currentSettings.crossfeedEnabled,
                tubeWarmth = currentSettings.tubeWarmthPercent / 100.0,
                psychoacousticContourEnabled = currentSettings.psychoacousticContourEnabled,
                systemVolumeFraction = lastSystemVolumeFraction,
                roadSubBassBoostDb = roadComp.subBassBoostDb,
                roadVocalPresenceBoostDb = roadComp.vocalPresenceBoostDb,
                roadAirDetailBoostDb = roadComp.airDetailBoostDb,
                truePeakLimiterEnabled = currentSettings.limiterEnabled,
                parametricEq = autoEq,
                salonFilterGainsDb = radioSalon?.filterGainsDb,
                salonTrimDb = radioSalon?.trimDb ?: 0.0,
                salonSpeech = radioSpeech,
                hearing = hearingTarget
            )
        )
        radioDsp.updateEqualizer(enabled = false, gainsDb = listOf(0f, 0f, 0f, 0f, 0f), bassBoostStrength = 0)
        radioDsp.updateDynamics(
            carCompressor = !pureDirect && currentSettings.carCompressorEnabled,
            antiClipLimiter = false
        )

        audiophileProcessor.updateConfig(
            AudiophileDspConfig(
                bitPerfectDirect = pureDirect,
                eqEnabled = !pureDirect && localProfile.eqEnabled,
                tenBandGainsDb = SonoraAudiophileDspCore.expandFiveBandsToTen(localProfile.bandGainsDb),
                subBassShelfDb = subBassShelfDb,
                autoHeadroomEnabled = currentSettings.autoHeadroomEnabled,
                stereoWidth = if (isAudiobook) 1.0 else currentSettings.stereoWidthPercent / 100.0,
                crossfeedEnabled = !isAudiobook && currentSettings.crossfeedEnabled,
                tubeWarmth = if (isAudiobook) 0.0 else currentSettings.tubeWarmthPercent / 100.0,
                psychoacousticContourEnabled = !isAudiobook && currentSettings.psychoacousticContourEnabled,
                systemVolumeFraction = lastSystemVolumeFraction,
                roadSubBassBoostDb = roadComp.subBassBoostDb,
                roadVocalPresenceBoostDb = roadComp.vocalPresenceBoostDb,
                roadAirDetailBoostDb = roadComp.airDetailBoostDb,
                truePeakLimiterEnabled = currentSettings.limiterEnabled,
                replayGainDb = if (isAudiobook) 0.0 else currentReplayGainDb(),
                parametricEq = autoEq,
                salonFilterGainsDb = localSalon?.filterGainsDb,
                salonTrimDb = localSalon?.trimDb ?: 0.0,
                salonSpeech = localSpeech,
                hearing = hearingTarget,
                voiceLevel = !pureDirect && saved.currentExtras.podcastLeveling && !isAudiobook &&
                    PodcastCodec.isEpisode(queue.currentOfflineQueue.getOrNull(localPlayer.currentMediaItemIndex))
            )
        )

        // Disable Android's 16-bit OEM Equalizer/BassBoost on localPlayer so our 64-bit Float engine
        // stays 100% pure with zero double-EQ coloration! Keep only optional Car Cabin Compressor + Audiobook Gain.
        localDsp.updateEqualizer(enabled = false, gainsDb = listOf(0f, 0f, 0f, 0f, 0f), bassBoostStrength = 0)
        localDsp.updateDynamics(
            carCompressor = !pureDirect && currentSettings.carCompressorEnabled,
            antiClipLimiter = false // Handled with superior 64-bit tanh true-peak precision inside SonoraAudiophileProcessor
        )
    }

    /** Cover bars: frames measured in bursts are shown at the pace of the sound. */
    val spectrumPacer by lazy {
        SpectrumPacer({ r, delay -> mainHandler.postDelayed(r, delay) }, { PlaybackEngineBridge.updateLiveSpectrum(it) })
    }

    /** Quiet listening gets fuller lows and highs: they follow the volume of the phone. */
    fun followVolume() {
        if (!currentSettings.psychoacousticContourEnabled || currentSettings.bitPerfectDirect) return
        if (abs(readSystemMusicVolumeFraction(audioManager) - lastSystemVolumeFraction) > 0.02) applyEffectiveDspForActiveSource()
    }

    fun clearSpectrum() {
        spectrumPacer.clear()
        PlaybackEngineBridge.clearLiveSpectrum()
    }

    private var measuring: Job? = null

    /** The bars on the cover are worked out only while somebody can see them. */
    private fun measureSpectrum(on: Boolean) {
        fun of(radio: Boolean): ((FloatArray) -> Unit)? = if (!on) null else { bands ->
            if ((PlaybackEngineBridge.snapshot.value.activeSource == PlaybackSource.RADIO) == radio) spectrumPacer.offer(bands)
        }
        audiophileProcessor.dspCore.onSpectrumFrame = of(radio = false)
        radioAudiophileProcessor.dspCore.onSpectrumFrame = of(radio = true)
        if (!on) clearSpectrum()
    }

    /** The same for the loudness and quality figures in the equaliser. */
    private fun measureLoudness(on: Boolean) {
        fun of(radio: Boolean): ((MasteringTelemetrySnapshot) -> Unit)? = if (!on) null else { telemetry ->
            if ((PlaybackEngineBridge.snapshot.value.activeSource == PlaybackSource.RADIO) == radio) PlaybackEngineBridge.updateMasteringTelemetry(telemetry)
        }
        audiophileProcessor.dspCore.onMasteringTelemetry = of(radio = false)
        radioAudiophileProcessor.dspCore.onMasteringTelemetry = of(radio = true)
        if (!on) PlaybackEngineBridge.clearMasteringTelemetry()
    }

    fun start() {
        measuring = serviceScope.launch {
            launch { PlaybackEngineBridge.spectrumWatched.collect(::measureSpectrum) }
            launch { PlaybackEngineBridge.telemetryWatched.collect(::measureLoudness) }
        }

        audioManager = service.getSystemService(Context.AUDIO_SERVICE) as? AudioManager
        val (initKey, initLabel) = detectActiveAudioDeviceIdentity(audioManager)
        activeDeviceKey = initKey
        activeDeviceLabel = initLabel
        PlaybackEngineBridge.updateSnapshot { it.copy(activeDeviceProfileLabel = initLabel, activeDeviceKey = initKey) }
        quietly { audioManager?.registerAudioDeviceCallback(audioDeviceCallback, mainHandler) }
    }

    fun observeDeviceProfiles() {
        serviceScope.launch {
            app.preferencesRepository.deviceProfilesFlow.collect { map ->
                savedDeviceProfiles = map
            }
        }
    }

    /** The settings changed from [prevSettings] to [settings], already in use. */
    fun settingsChanged(prevSettings: AppSettings, settings: AppSettings) {
        applyEffectiveDspForActiveSource()
        updateGpsRoadNoiseTracker()

        // Auto-save DSP profile for the active output device when user tweaks DSP settings
        if (settings.perDeviceAudioProfilesEnabled && !isApplyingDeviceProfile && hasDspSettingsChanged(prevSettings, settings)) {
            val profile = buildDeviceProfileFromSettings(activeDeviceKey, activeDeviceLabel, settings)
            serviceScope.launch(Dispatchers.IO) {
                app.preferencesRepository.saveDeviceAudioProfile(profile)
            }
        }
    }

    /** Nothing more is measured or followed; the players may still be playing out. */
    fun stop() {
        measuring?.cancel()
        measureSpectrum(false)
        measureLoudness(false)
        roadSpeed.stop()
        quietly { audioManager?.unregisterAudioDeviceCallback(audioDeviceCallback) }
    }

    fun release() {
        radioDsp.release()
        localDsp.release()
    }
}
