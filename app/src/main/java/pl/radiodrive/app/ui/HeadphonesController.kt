package pl.radiodrive.app.ui

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch
import pl.radiodrive.app.RadioDriveApp
import pl.radiodrive.app.data.AppPreferencesRepository
import pl.radiodrive.app.data.HearingSettings
import pl.radiodrive.app.data.SalonSettings
import pl.radiodrive.app.model.PlayerUiState

/** What is measured for each pair of headphones: Tryb Salon (dryer noise) and the hearing test. */
class HeadphonesController(
    private val app: RadioDriveApp,
    private val prefs: AppPreferencesRepository,
    private val scope: CoroutineScope,
    private val feedback: MutableStateFlow<String?>,
    private val state: () -> PlayerUiState
) {
    // ---- Salon mode (Tryb Salon) ----

    val salonCalibration = SalonCalibrationController(scope, app)

    fun updateSalon(transform: (SalonSettings) -> SalonSettings) {
        scope.launch { prefs.updateExtras { it.copy(salon = transform(it.salon)) } }
    }

    fun openSalonCalibration() {
        val snap = state()
        salonCalibration.open(snap.activeDeviceKey, snap.activeDeviceProfileLabel.ifBlank { snap.activeDeviceKey })
    }

    /** Saves the finished calibration for the headphones it was made with. */
    fun saveSalonCalibration() {
        val st = salonCalibration.state.value ?: return
        val profile = st.profile(System.currentTimeMillis()) ?: return
        salonCalibration.close()
        updateSalon { it.copy(enabled = true, profiles = it.profiles + (st.deviceKey to profile)) }
        feedback.value = "Tryb Salon: zapisano kalibrację dla ${st.deviceLabel}"
    }

    fun deleteSalonProfile(deviceKey: String) {
        updateSalon { it.copy(profiles = it.profiles - deviceKey) }
    }

    // ---- Hearing test & per-ear correction ----

    val hearingTest = HearingTestController(scope)

    fun updateHearing(transform: (HearingSettings) -> HearingSettings) {
        scope.launch { prefs.updateExtras { it.copy(hearing = transform(it.hearing)) } }
    }

    fun openHearingTest() {
        val snap = state()
        hearingTest.open(snap.activeDeviceKey, snap.activeDeviceProfileLabel.ifBlank { snap.activeDeviceKey })
    }

    fun saveHearingTest() {
        val st = hearingTest.state.value ?: return
        val profile = st.profile(System.currentTimeMillis()) ?: return
        hearingTest.close()
        updateHearing { it.copy(enabled = true, profiles = it.profiles + (st.deviceKey to profile)) }
        feedback.value = "Korekcja słuchu: zapisano test dla ${st.deviceLabel}"
    }

    fun deleteHearingProfile(deviceKey: String) {
        updateHearing { it.copy(profiles = it.profiles - deviceKey) }
    }
}
