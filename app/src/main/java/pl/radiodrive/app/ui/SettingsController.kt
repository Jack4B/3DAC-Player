package pl.radiodrive.app.ui

import android.net.Uri
import android.os.Build
import android.provider.OpenableColumns
import java.io.ByteArrayOutputStream
import java.io.InputStream
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import pl.radiodrive.app.RadioDriveApp
import pl.radiodrive.app.audio.ReplayGainMode
import pl.radiodrive.app.data.AppPreferencesRepository
import pl.radiodrive.app.data.AutoEq
import pl.radiodrive.app.data.HomeLayout
import pl.radiodrive.app.data.SeriesChoice
import pl.radiodrive.app.model.AdSkipAction
import pl.radiodrive.app.model.AppColorPalette
import pl.radiodrive.app.model.AppThemeMode
import pl.radiodrive.app.model.AudiobookFilter
import pl.radiodrive.app.model.AudiobookSortOrder
import pl.radiodrive.app.model.CarCabinProfile
import pl.radiodrive.app.model.CarTileItem
import pl.radiodrive.app.model.EqPreset
import pl.radiodrive.app.model.GlassEffects
import pl.radiodrive.app.model.MainTab
import pl.radiodrive.app.model.OfflineCategory
import pl.radiodrive.app.model.StartupTabChoice

/** Changes of the settings, one function for each. */
class SettingsController(
    private val app: RadioDriveApp,
    private val prefs: AppPreferencesRepository,
    private val scope: CoroutineScope,
    private val feedback: MutableStateFlow<String?>
) {
    fun setGlassEffects(choice: GlassEffects) {
        scope.launch { prefs.updateExtras { it.copy(glassEffects = choice) } }
    }

    fun setHaptics(enabled: Boolean) {
        scope.launch { prefs.updateExtras { it.copy(haptics = enabled) } }
    }

    fun setMusicBackground(enabled: Boolean) {
        scope.launch { prefs.updateExtras { it.copy(musicBackground = enabled) } }
    }

    fun setDeskOnCharger(enabled: Boolean) {
        scope.launch { prefs.updateExtras { it.copy(deskOnCharger = enabled) } }
    }

    fun setHomeLayout(layout: HomeLayout) {
        scope.launch { prefs.updateExtras { it.copy(home = layout) } }
    }

    fun hideDeskHint() {
        scope.launch { prefs.updateExtras { it.copy(deskHintHidden = true) } }
    }

    fun hideBatteryHint() {
        scope.launch { prefs.updateExtras { it.copy(batteryHintHiddenOn = Build.MODEL) } }
    }

    fun setAudiobookSort(order: AudiobookSortOrder) {
        scope.launch { prefs.updateExtras { it.copy(audiobookSort = order) } }
    }

    /** Null [choice]: worked out from the title and folder again. */
    fun setBookSeries(bookId: String, choice: SeriesChoice?) {
        scope.launch {
            prefs.updateExtras { it.copy(bookSeries = if (choice == null) it.bookSeries - bookId else it.bookSeries + (bookId to choice)) }
        }
    }

    fun setAutoBackupEnabled(enabled: Boolean) {
        scope.launch { prefs.updateExtras { it.copy(autoBackupEnabled = enabled) } }
    }

    /** Imports an AutoEQ ParametricEQ.txt and assigns it to [deviceKey] (the output playing now). */
    fun importAutoEq(uri: Uri, deviceKey: String) {
        scope.launch {
            val (text, fileName) = withContext(Dispatchers.IO) {
                runCatching {
                    val name = app.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)
                        ?.use { c -> if (c.moveToFirst()) c.getString(0) else null }
                    val body = app.contentResolver.openInputStream(uri)?.use { input ->
                        val bytes = input.readNBytesCompat(128 * 1024)
                        String(bytes, Charsets.UTF_8)
                    }
                    body to name
                }.getOrDefault(null to null)
            }
            if (text == null) {
                feedback.value = "Nie udało się odczytać pliku."
                return@launch
            }
            when (val r = AutoEq.parse(text, AutoEq.nameFromFile(fileName))) {
                is AutoEq.ParseResult.Error -> feedback.value = r.message
                is AutoEq.ParseResult.Ok -> {
                    prefs.updateExtras { it.copy(autoEqByDevice = it.autoEqByDevice + (deviceKey to AutoEq.encode(r.eq))) }
                    feedback.value = "AutoEQ „${r.eq.name}” dla ${AutoEq.deviceLabel(deviceKey)}: " +
                        "${r.eq.filters.size} filtrów" + if (r.skipped > 0) " (pominięto ${r.skipped})." else "."
                }
            }
        }
    }

    fun removeAutoEq(deviceKey: String) {
        scope.launch { prefs.updateExtras { it.copy(autoEqByDevice = it.autoEqByDevice - deviceKey) } }
    }

    private fun InputStream.readNBytesCompat(limit: Int): ByteArray {
        val out = ByteArrayOutputStream()
        val buf = ByteArray(8 * 1024)
        while (out.size() < limit) {
            val n = read(buf, 0, minOf(buf.size, limit - out.size()))
            if (n < 0) break
            out.write(buf, 0, n)
        }
        return out.toByteArray()
    }

    fun setTrueCrossfade(enabled: Boolean) {
        scope.launch {
            prefs.updateExtras { it.copy(trueCrossfade = enabled) }
            if (enabled && prefs.settingsFlow.first().crossfadeSeconds == 0) prefs.setCrossfadeSeconds(6)
        }
    }

    fun setRadioTimeshift(enabled: Boolean) {
        scope.launch { prefs.updateExtras { it.copy(radioTimeshift = enabled) } }
    }

    fun setDailyGoal(minutes: Int) {
        scope.launch { prefs.updateExtras { it.copy(dailyGoalMin = minutes.coerceIn(0, 600)) } }
    }

    fun setWeeklySummary(enabled: Boolean) {
        scope.launch { prefs.updateExtras { it.copy(weeklySummary = enabled) } }
    }

    fun setThemeMode(mode: AppThemeMode) { scope.launch { prefs.setThemeMode(mode) } }
    fun setColorPalette(palette: AppColorPalette) { scope.launch { prefs.setColorPalette(palette) } }
    fun setAmoledPureBlack(enabled: Boolean) { scope.launch { prefs.setAmoledPureBlack(enabled) } }
    fun setTabOrder(order: List<MainTab>) { scope.launch { prefs.setTabOrder(order) } }
    fun setStartupTab(choice: StartupTabChoice) { scope.launch { prefs.setStartupTab(choice) } }
    fun setDefaultMusicCategory(cat: OfflineCategory) { scope.launch { prefs.setDefaultMusicCategory(cat) } }
    fun setDefaultAudiobookFilter(filter: AudiobookFilter) { scope.launch { prefs.setDefaultAudiobookFilter(filter) } }
    fun setGridColumns(columns: Int) { scope.launch { prefs.setGridColumns(columns) } }

    fun setBitPerfectDirect(enabled: Boolean) { scope.launch { prefs.setBitPerfectDirect(enabled) } }
    fun setAutoHeadroomEnabled(enabled: Boolean) { scope.launch { prefs.setAutoHeadroomEnabled(enabled) } }
    fun setPsychoacousticContourEnabled(enabled: Boolean) { scope.launch { prefs.setPsychoacousticContourEnabled(enabled) } }
    fun setPerDeviceAudioProfilesEnabled(enabled: Boolean) { scope.launch { prefs.setPerDeviceAudioProfilesEnabled(enabled) } }
    fun setResumeLastSessionOnStart(enabled: Boolean) { scope.launch { prefs.setResumeLastSessionOnStart(enabled) } }
    fun setAutoPlayOnStartup(enabled: Boolean) { scope.launch { prefs.setAutoPlayOnStartup(enabled) } }
    fun setStereoWidthPercent(percent: Int) { scope.launch { prefs.setStereoWidthPercent(percent) } }
    fun setReplayGainMode(mode: ReplayGainMode) { scope.launch { prefs.setReplayGainMode(mode) } }
    fun setReplayGainPreampDb(db: Int) { scope.launch { prefs.setReplayGainPreampDb(db) } }
    fun setCrossfeedEnabled(enabled: Boolean) { scope.launch { prefs.setCrossfeedEnabled(enabled) } }
    fun setTubeWarmthPercent(percent: Int) { scope.launch { prefs.setTubeWarmthPercent(percent) } }

    fun setEqEnabled(enabled: Boolean) { scope.launch { prefs.setEqEnabled(enabled) } }
    fun setAutoSourceEqEnabled(enabled: Boolean) { scope.launch { prefs.setAutoSourceEqEnabled(enabled) } }
    fun setCarCompressorEnabled(enabled: Boolean) { scope.launch { prefs.setCarCompressorEnabled(enabled) } }
    fun setLimiterEnabled(enabled: Boolean) { scope.launch { prefs.setLimiterEnabled(enabled) } }
    fun setSleepShakeExtend(enabled: Boolean) { scope.launch { prefs.setSleepShakeExtend(enabled) } }
    fun setAskAfterSleep(enabled: Boolean) { scope.launch { prefs.updateExtras { it.copy(askAfterSleep = enabled, asleep = if (enabled) it.asleep else null) } } }
    fun setAutoParkingBookmarkEnabled(enabled: Boolean) { scope.launch { prefs.setAutoParkingBookmarkEnabled(enabled) } }
    fun setCrossfadeSeconds(seconds: Int) { scope.launch { prefs.setCrossfadeSeconds(seconds) } }
    fun applyEqPreset(preset: EqPreset) { scope.launch { prefs.applyEqPreset(preset) } }
    fun setEqCustomBands(bands: List<Float>) { scope.launch { prefs.setEqCustomBands(bands) } }
    fun setBassBoostStrength(strength: Int) { scope.launch { prefs.setBassBoostStrength(strength) } }
    fun setCarNightDimmer(enabled: Boolean) { scope.launch { prefs.setCarNightDimmer(enabled) } }
    fun setCarTiles(tiles: List<CarTileItem>) {
        scope.launch {
            prefs.setCarTiles(tiles)
            feedback.value = if (tiles.isEmpty()) "Przywrócono domyślne kafle Trybu Auta." else "Zapisano układ kafli Trybu Auta."
        }
    }

    fun setBluetoothAutoPlay(enabled: Boolean) { scope.launch { prefs.setBluetoothAutoPlay(enabled) } }
    fun setAdSkipEnabled(enabled: Boolean) { scope.launch { prefs.setAdSkipEnabled(enabled) } }
    fun setAcousticAdDetectionEnabled(enabled: Boolean) { scope.launch { prefs.setAcousticAdDetectionEnabled(enabled) } }
    fun setAdSkipAction(action: AdSkipAction) { scope.launch { prefs.setAdSkipAction(action) } }
    fun setAdManualSkipSeconds(seconds: Int) { scope.launch { prefs.setAdManualSkipSeconds(seconds) } }
    fun setAdKeywords(keywords: String) { scope.launch { prefs.setAdKeywords(keywords) } }
    fun setPatron357Url(url: String) { scope.launch { prefs.setPatron357Url(url) } }
    fun setFallbackFolderUri(uri: String) { scope.launch { prefs.setFallbackFolderUri(uri) } }
    fun setCarModeKeepScreenOn(keepOn: Boolean) { scope.launch { prefs.setCarModeKeepScreenOn(keepOn) } }
    fun setFetchCoversOnline(enabled: Boolean) { scope.launch { prefs.setFetchCoversOnline(enabled) } }
    fun setAudiobookAutoRewindSec(sec: Int) { scope.launch { prefs.setAudiobookAutoRewindSec(sec) } }

    fun setShowStartupIntro(enabled: Boolean) {
        scope.launch { prefs.setShowStartupIntro(enabled) }
    }

    fun setCarCabinProfile(profile: CarCabinProfile) {
        scope.launch { prefs.setCarCabinProfile(profile) }
    }

    fun setSimulatedSpeedKmh(speedKmh: Int) {
        scope.launch { prefs.setSimulatedSpeedKmh(speedKmh) }
    }
}
