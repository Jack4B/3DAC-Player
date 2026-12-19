package pl.radiodrive.app.ui

import android.content.Context
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import pl.radiodrive.app.audio.PlaybackEngineBridge
import pl.radiodrive.app.audio.SalonMic
import pl.radiodrive.app.audio.SalonRuntime
import pl.radiodrive.app.audio.SalonTonePlayer
import pl.radiodrive.app.data.SalonMode
import pl.radiodrive.app.data.SalonProfile
import pl.radiodrive.app.data.ThresholdStaircase

enum class SalonCalibrationStep { INTRO, BANDS, QUIET, RESULT }

data class SalonCalibrationState(
    val step: SalonCalibrationStep = SalonCalibrationStep.INTRO,
    val deviceKey: String = "",
    val deviceLabel: String = "",
    val band: Int = 0,
    val levelDb: Double = SalonMode.TONE_START_DB,
    val playing: Boolean = false,
    val answersInBand: Int = 0,
    val thresholds: List<Double> = emptyList(),
    val micOpen: Boolean = false,
    val micDryerDb: Double? = null,
    val micQuietDb: Double? = null,
    val measuringQuiet: Boolean = false
) {
    val progress: Float get() = (band + if (step == SalonCalibrationStep.BANDS) 0f else 1f) / SalonMode.BAND_COUNT

    fun profile(nowMs: Long): SalonProfile? =
        if (thresholds.size == SalonMode.BAND_COUNT) SalonProfile(thresholds, micDryerDb, micQuietDb, nowMs) else null
}

/**
 * Drives the Salon mode calibration: one band at a time, tone bursts get quieter while they are
 * heard over the running dryer, until the quietest audible level is found. The microphone (when
 * allowed) measures how loud the dryer is, for automatic detection later.
 */
class SalonCalibrationController(private val scope: CoroutineScope, private val context: Context) {
    private val _state = MutableStateFlow<SalonCalibrationState?>(null)
    val state: StateFlow<SalonCalibrationState?> = _state.asStateFlow()

    private var staircase = ThresholdStaircase()
    private var toneJob: Job? = null
    private var micJob: Job? = null
    private val dryerReadings = mutableListOf<Double>()

    fun open(deviceKey: String, deviceLabel: String) {
        close()
        _state.value = SalonCalibrationState(deviceKey = deviceKey, deviceLabel = deviceLabel)
    }

    fun begin() {
        val s = _state.value ?: return
        // Calibrate in silence: pause whatever is playing.
        PlaybackEngineBridge.commandReceiver?.let { if (PlaybackEngineBridge.snapshot.value.isPlaying) it.togglePlayPause() }
        val micOpen = SalonMic.acquire(context, HOLDER)
        dryerReadings.clear()
        if (micOpen) {
            micJob = scope.launch {
                SalonRuntime.micLevelDb.collect { level ->
                    val st = _state.value ?: return@collect
                    if (level != null && st.step == SalonCalibrationStep.BANDS) dryerReadings += level
                }
            }
        }
        staircase = ThresholdStaircase()
        _state.value = s.copy(step = SalonCalibrationStep.BANDS, band = 0, levelDb = staircase.level, thresholds = emptyList(), micOpen = micOpen)
        playCurrent()
    }

    fun playCurrent() {
        val s = _state.value ?: return
        if (s.step != SalonCalibrationStep.BANDS) return
        toneJob?.cancel()
        toneJob = scope.launch {
            _state.update { it?.copy(playing = true) }
            try {
                SalonTonePlayer.play(SalonMode.BANDS_HZ[s.band], staircase.level)
            } finally {
                _state.update { it?.copy(playing = false) }
            }
        }
    }

    fun answer(heard: Boolean) {
        val s = _state.value ?: return
        if (s.step != SalonCalibrationStep.BANDS || s.playing) return
        staircase.answer(heard)
        val threshold = staircase.threshold
        if (threshold == null) {
            _state.value = s.copy(levelDb = staircase.level, answersInBand = staircase.answers)
            playCurrent()
            return
        }
        val thresholds = s.thresholds + threshold
        if (thresholds.size < SalonMode.BAND_COUNT) {
            staircase = ThresholdStaircase()
            _state.value = s.copy(band = s.band + 1, levelDb = staircase.level, answersInBand = 0, thresholds = thresholds)
            playCurrent()
        } else {
            val dryer = median(dryerReadings)
            _state.value = s.copy(
                thresholds = thresholds,
                micDryerDb = dryer,
                step = if (s.micOpen) SalonCalibrationStep.QUIET else SalonCalibrationStep.RESULT
            )
            if (!s.micOpen) releaseMic()
        }
    }

    /** Dryer switched off: 4 seconds of room level, so detection knows "quiet" for this salon. */
    fun measureQuiet() {
        val s = _state.value ?: return
        if (s.step != SalonCalibrationStep.QUIET || s.measuringQuiet) return
        _state.value = s.copy(measuringQuiet = true)
        scope.launch {
            val readings = mutableListOf<Double>()
            val collector = launch { SalonRuntime.micLevelDb.collect { if (it != null) readings += it } }
            delay(4_000)
            collector.cancel()
            releaseMic()
            _state.update { it?.copy(micQuietDb = median(readings), measuringQuiet = false, step = SalonCalibrationStep.RESULT) }
        }
    }

    fun skipQuiet() {
        releaseMic()
        _state.update { it?.copy(step = SalonCalibrationStep.RESULT) }
    }

    fun close() {
        toneJob?.cancel()
        toneJob = null
        releaseMic()
        _state.value = null
    }

    private fun releaseMic() {
        micJob?.cancel()
        micJob = null
        SalonMic.release(HOLDER)
    }

    private fun median(values: List<Double>): Double? {
        if (values.isEmpty()) return null
        val sorted = values.sorted()
        return sorted[sorted.size / 2]
    }

    private companion object {
        const val HOLDER = "calibration"
    }
}
