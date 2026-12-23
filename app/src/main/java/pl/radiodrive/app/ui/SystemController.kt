package pl.radiodrive.app.ui

import java.io.File
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import pl.radiodrive.app.RadioDriveApp
import pl.radiodrive.app.system.AppUpdateManager
import pl.radiodrive.app.system.AppUpdateUiState
import pl.radiodrive.app.system.GitHubReleaseInfo
import pl.radiodrive.app.system.ShizukuBridgeManager
import pl.radiodrive.app.system.ShizukuStatusSnapshot

/** The phone around the app: new versions, and Shizuku for keeping playback alive. */
class SystemController(
    app: RadioDriveApp,
    private val scope: CoroutineScope,
    private val feedback: MutableStateFlow<String?>,
    private val refreshBatteryStatus: () -> Unit
) {
    private val shizuku = ShizukuBridgeManager(app)
    private val updates = AppUpdateManager(app)

    val shizukuStatus: StateFlow<ShizukuStatusSnapshot> = shizuku.snapshot
    val updateState: StateFlow<AppUpdateUiState> = updates.state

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
                is AppUpdateUiState.ReadyToInstall -> {
                    val msg = updates.launchApkInstaller(res.apkFile)
                    feedback.value = msg
                }
                is AppUpdateUiState.Error -> feedback.value = res.message
                else -> {}
            }
        }
    }

    fun installUpdate(apkFile: File) {
        val msg = updates.launchApkInstaller(apkFile)
        feedback.value = msg
    }

    fun openReleasesPage() {
        updates.openReleasesPageInBrowser()
    }

    fun refreshShizukuStatus() {
        shizuku.refreshStatus()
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

    fun release() = shizuku.release()
}
