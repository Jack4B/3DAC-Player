package pl.radiodrive.app.ui

import android.os.Build
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import pl.radiodrive.app.RadioDriveApp
import pl.radiodrive.app.data.SilentInstall
import pl.radiodrive.app.data.UpdateMode
import pl.radiodrive.app.system.AppUpdateUiState
import pl.radiodrive.app.system.GitHubReleaseInfo
import pl.radiodrive.app.system.ShizukuConnectionState
import pl.radiodrive.app.system.ShizukuStatusSnapshot

/** The phone around the app: new versions, and Shizuku for keeping playback alive. */
class SystemController(
    app: RadioDriveApp,
    private val scope: CoroutineScope,
    private val feedback: MutableStateFlow<String?>,
    private val refreshBatteryStatus: () -> Unit
) {
    private val shizuku = app.shizuku
    private val updates = app.updates
    private val prefs = app.preferencesRepository
    private val installsAllowed = MutableStateFlow(updates.canInstallPackages())

    val shizukuStatus: StateFlow<ShizukuStatusSnapshot> = shizuku.snapshot
    val updateState: StateFlow<AppUpdateUiState> = updates.state
    /** Whether a new version can go in without a question, and how. */
    val silentInstall: StateFlow<SilentInstall> = combine(shizuku.snapshot, installsAllowed) { status, allowed ->
        SilentInstall.of(status.state == ShizukuConnectionState.READY, Build.VERSION.SDK_INT >= Build.VERSION_CODES.S, allowed)
    }.stateIn(scope, SharingStarted.WhileSubscribed(5_000), SilentInstall.NONE)

    /** The app came to the screen or left it; now and then a look at whether there is a new version. */
    fun appShown(shown: Boolean) {
        updates.isShown = shown
        if (!shown) return
        scope.launch {
            val known = prefs.extrasFlow.first().updates
            if (known.mode != UpdateMode.OFF && System.currentTimeMillis() - known.checkedAtMs !in 0 until CHECK_EVERY_MS) updates.checkForUpdates(quiet = true)
        }
    }

    fun setUpdateMode(mode: UpdateMode) {
        scope.launch { prefs.updateExtras { it.copy(updates = it.updates.copy(mode = mode, failed = "")) } }
    }

    fun hideNewVersion() {
        scope.launch { prefs.updateExtras { it.copy(updates = it.updates.copy(hidden = it.updates.found)) } }
    }

    fun allowInstalls() = updates.openInstallPermission()

    fun checkForUpdates() {
        scope.launch {
            val res = updates.checkForUpdates()
            when (res) {
                is AppUpdateUiState.UpToDate -> feedback.value = "Masz najnowszą wersję 3DAC Player (${res.currentVersion})."
                is AppUpdateUiState.UpdateAvailable -> feedback.value = "Dostępna nowa wersja ${res.release.tagName}!"
                is AppUpdateUiState.ReadyToInstall -> feedback.value = "Aktualizacja ${res.release.tagName} jest gotowa do instalacji."
                is AppUpdateUiState.Error -> feedback.value = res.message
                else -> {}
            }
        }
    }

    fun downloadUpdate(release: GitHubReleaseInfo) {
        scope.launch {
            val res = updates.downloadUpdate(release)
            when (res) {
                is AppUpdateUiState.ReadyToInstall -> updates.install(res.release, res.apkFile)?.let { feedback.value = it }
                is AppUpdateUiState.Error -> feedback.value = res.message
                else -> {}
            }
        }
    }

    fun installUpdate() {
        val ready = updates.state.value as? AppUpdateUiState.ReadyToInstall ?: return
        scope.launch { updates.install(ready.release, ready.apkFile)?.let { feedback.value = it } }
    }

    fun openReleasesPage() {
        updates.openReleasesPageInBrowser()
    }

    fun refreshShizukuStatus() {
        shizuku.refreshStatus()
        installsAllowed.value = updates.canInstallPackages()
    }

    fun requestShizukuPermission() {
        val requested = shizuku.requestPermission()
        if (!requested) {
            feedback.value = shizuku.snapshot.value.state.labelPl
        }
    }

    fun applyOemGuard() {
        scope.launch {
            val summary = shizuku.applyOemGuardViaShizuku()
            refreshBatteryStatus()
            feedback.value = summary
        }
    }

    fun inspectAudioOutput() {
        scope.launch {
            val route = shizuku.inspectAudioRoute()
            feedback.value = "Wyjście audio: ${route.toCompactBadge()}"
        }
    }

    private companion object {
        const val CHECK_EVERY_MS = 12 * 3_600_000L
    }
}
