package pl.radiodrive.app.ui

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import pl.radiodrive.app.audio.PlaybackEngineBridge
import pl.radiodrive.app.audio.SalonTonePlayer
import pl.radiodrive.app.data.HearingCorrection
import pl.radiodrive.app.data.HearingProfile
import pl.radiodrive.app.data.SalonMode
import pl.radiodrive.app.data.ThresholdStaircase

enum class HearingTestStep { INTRO, TONES, RESULT }

data class HearingTestState(
    val step: HearingTestStep = HearingTestStep.INTRO,
    val deviceKey: String = "",
    val deviceLabel: String = "",
    /** false = left ear, true = right ear. */
    val rightEar: Boolean = false,
    val band: Int = 0,
    val levelDb: Double = HearingCorrection.TONE_START_DB,
    val playing: Boolean = false,
    val left: List<Double> = emptyList(),
    val right: List<Double> = emptyList()
) {
    /** 0..1 over both ears. */
    val progress: Float get() = (left.size + right.size).toFloat() / (2 * SalonMode.BAND_COUNT)

    fun profile(nowMs: Long): HearingProfile? =
        HearingProfile(left, right, nowMs).takeIf { it.isValid }
}

/**
 * Drives the quiet hearing test: for each ear and band, tone bursts in that ear only get quieter
 * while they are heard, until the quietest audible level is found (the Salon staircase).
 */
class HearingTestController(private val scope: CoroutineScope) {
    private val _state = MutableStateFlow<HearingTestState?>(null)
    val state: StateFlow<HearingTestState?> = _state.asStateFlow()

    private var staircase = newStaircase()
    private var toneJob: Job? = null

    private fun newStaircase() = ThresholdStaircase(
        start = HearingCorrection.TONE_START_DB,
        minDb = HearingCorrection.TONE_MIN_DB,
        maxDb = HearingCorrection.TONE_MAX_DB
    )

    fun open(deviceKey: String, deviceLabel: String) {
        close()
        _state.value = HearingTestState(deviceKey = deviceKey, deviceLabel = deviceLabel)
    }

    fun begin() {
        val s = _state.value ?: return
        PlaybackEngineBridge.commandReceiver?.let { if (PlaybackEngineBridge.snapshot.value.isPlaying) it.togglePlayPause() }
        staircase = newStaircase()
        _state.value = s.copy(step = HearingTestStep.TONES, rightEar = false, band = 0, levelDb = staircase.level, left = emptyList(), right = emptyList())
        playCurrent()
    }

    fun playCurrent() {
        val s = _state.value ?: return
        if (s.step != HearingTestStep.TONES) return
        toneJob?.cancel()
        toneJob = scope.launch {
            _state.update { it?.copy(playing = true) }
            try {
                SalonTonePlayer.play(
                    SalonMode.BANDS_HZ[s.band],
                    staircase.level,
                    if (s.rightEar) SalonTonePlayer.RIGHT else SalonTonePlayer.LEFT
                )
            } finally {
                _state.update { it?.copy(playing = false) }
            }
        }
    }

    fun answer(heard: Boolean) {
        val s = _state.value ?: return
        if (s.step != HearingTestStep.TONES || s.playing) return
        staircase.answer(heard)
        val threshold = staircase.threshold
        if (threshold == null) {
            _state.value = s.copy(levelDb = staircase.level)
            playCurrent()
            return
        }
        val next = advance(s, threshold)
        _state.value = next
        if (next.step == HearingTestStep.TONES) {
            staircase = newStaircase()
            _state.value = next.copy(levelDb = staircase.level)
            playCurrent()
        }
    }

    fun close() {
        toneJob?.cancel()
        toneJob = null
        _state.value = null
    }

    companion object {
        /** Records a finished band and moves to the next band, the right ear, or the result. */
        fun advance(s: HearingTestState, threshold: Double): HearingTestState {
            val bands = SalonMode.BAND_COUNT
            return if (!s.rightEar) {
                val left = s.left + threshold
                if (left.size < bands) s.copy(left = left, band = s.band + 1)
                else s.copy(left = left, rightEar = true, band = 0)
            } else {
                val right = s.right + threshold
                if (right.size < bands) s.copy(right = right, band = s.band + 1)
                else s.copy(right = right, step = HearingTestStep.RESULT)
            }
        }
    }
}
