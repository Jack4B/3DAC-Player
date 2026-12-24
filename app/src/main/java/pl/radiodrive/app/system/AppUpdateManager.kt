package pl.radiodrive.app.system

import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageInstaller
import android.net.ConnectivityManager
import android.os.Build
import android.provider.Settings
import androidx.core.content.FileProvider
import androidx.core.content.IntentCompat
import androidx.core.content.pm.PackageInfoCompat
import androidx.core.net.toUri
import java.io.File
import java.io.FileOutputStream
import java.net.HttpURLConnection
import java.net.URL
import java.security.MessageDigest
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import pl.radiodrive.app.BuildConfig
import pl.radiodrive.app.LaunchActions
import pl.radiodrive.app.RadioDriveApp
import pl.radiodrive.app.alarm.AlarmConfig
import pl.radiodrive.app.alarm.RecordingSchedule
import pl.radiodrive.app.audio.PlaybackEngineBridge
import pl.radiodrive.app.data.SilentInstall
import pl.radiodrive.app.data.UpdateMode
import pl.radiodrive.app.data.UpdatePlan
import pl.radiodrive.app.data.UpdateSettings
import pl.radiodrive.app.util.AppHttp
import pl.radiodrive.app.util.AppLog
import pl.radiodrive.app.util.quietly
import pl.radiodrive.app.work.MaintenanceWorker

data class GitHubReleaseInfo(
    val tagName: String,
    val versionName: String,
    val releaseTitle: String,
    val changelog: String,
    val htmlUrl: String,
    val publishedAt: String,
    val apkName: String,
    val apkDownloadUrl: String,
    val apkSizeBytes: Long,
    /** Of the APK, as GitHub counted it; empty when it did not say. */
    val apkSha256: String = ""
)

sealed interface AppUpdateUiState {
    data object Idle : AppUpdateUiState
    data object Checking : AppUpdateUiState
    data class UpToDate(val currentVersion: String, val latestTag: String) : AppUpdateUiState
    data class UpdateAvailable(val currentVersion: String, val release: GitHubReleaseInfo) : AppUpdateUiState
    data class Downloading(
        val release: GitHubReleaseInfo,
        val progress: Float,
        val downloadedBytes: Long,
        val totalBytes: Long
    ) : AppUpdateUiState
    data class ReadyToInstall(val release: GitHubReleaseInfo, val apkFile: File) : AppUpdateUiState
    data class Installing(val release: GitHubReleaseInfo) : AppUpdateUiState
    data class Error(val message: String) : AppUpdateUiState
}

/**
 * Pure SemVer & GitHub Releases JSON helper (zero Android dependencies, 100% unit-testable).
 */
object AppUpdateVersionUtil {
    const val GITHUB_OWNER = "Jack4B"
    const val GITHUB_REPO = "3DAC-Player"
    const val LATEST_RELEASE_API_URL = "https://api.github.com/repos/$GITHUB_OWNER/$GITHUB_REPO/releases/latest"
    const val RELEASES_PAGE_URL = "https://github.com/$GITHUB_OWNER/$GITHUB_REPO/releases"

    private val SEMVER_REGEX = Regex("""(\d+)(?:\.(\d+))?(?:\.(\d+))?""")

    fun parseSemVer(raw: String): Triple<Int, Int, Int>? {
        val cleaned = raw.trim().removePrefix("v").removePrefix("V")
        val match = SEMVER_REGEX.find(cleaned) ?: return null
        val major = match.groupValues[1].toIntOrNull() ?: return null
        val minor = match.groupValues.getOrNull(2)?.toIntOrNull() ?: 0
        val patch = match.groupValues.getOrNull(3)?.toIntOrNull() ?: 0
        return Triple(major, minor, patch)
    }

    fun compareVersions(a: String, b: String): Int {
        val va = parseSemVer(a) ?: return 0
        val vb = parseSemVer(b) ?: return 0
        if (va.first != vb.first) return va.first.compareTo(vb.first)
        if (va.second != vb.second) return va.second.compareTo(vb.second)
        return va.third.compareTo(vb.third)
    }

    fun isNewerVersion(latestTagOrVersion: String, currentVersion: String): Boolean {
        return compareVersions(latestTagOrVersion, currentVersion) > 0
    }

    fun parseReleaseJson(rawJson: String): GitHubReleaseInfo? = runCatching {
        val root = JSONObject(rawJson)
        val tagName = root.optString("tag_name").trim()
        if (tagName.isBlank()) return null
        val versionName = tagName.removePrefix("v").removePrefix("V")
        val releaseTitle = root.optString("name").trim().ifBlank { "3DAC Player $tagName" }
        val changelog = root.optString("body").trim()
        val htmlUrl = root.optString("html_url").trim().ifBlank { RELEASES_PAGE_URL }
        val publishedAt = root.optString("published_at").trim()

        val assets = root.optJSONArray("assets") ?: JSONArray()
        val bestApk = selectBestApkAsset(assets)

        GitHubReleaseInfo(
            tagName = tagName,
            versionName = versionName,
            releaseTitle = releaseTitle,
            changelog = changelog,
            htmlUrl = htmlUrl,
            publishedAt = publishedAt,
            apkName = bestApk?.first.orEmpty(),
            apkDownloadUrl = bestApk?.second.orEmpty(),
            apkSizeBytes = bestApk?.third ?: 0L,
            apkSha256 = bestApk?.let { sha256Of(assets, it.second) }.orEmpty()
        )
    }.getOrNull()

    private fun sha256Of(assets: JSONArray, url: String): String = (0 until assets.length()).mapNotNull { assets.optJSONObject(it) }
        .firstOrNull { it.optString("browser_download_url").trim() == url }
        ?.optString("digest").orEmpty().trim().lowercase()
        .takeIf { it.startsWith("sha256:") }?.removePrefix("sha256:").orEmpty()

    fun selectBestApkAsset(assets: JSONArray): Triple<String, String, Long>? {
        var fallback: Triple<String, String, Long>? = null
        for (i in 0 until assets.length()) {
            val obj = assets.optJSONObject(i) ?: continue
            val name = obj.optString("name").trim()
            val url = obj.optString("browser_download_url").trim()
            val size = obj.optLong("size", 0L).coerceAtLeast(0L)
            if (name.endsWith(".apk", ignoreCase = true) && url.startsWith("https://")) {
                val item = Triple(name, url, size)
                if (name.contains("3DAC", ignoreCase = true)) return item
                if (fallback == null) fallback = item
            }
        }
        return fallback
    }
}

/**
 * In-app GitHub Releases updater: checks Jack4B/3DAC-Player latest release,
 * streams the APK with progress into cacheDir/updates and installs it: without a question through
 * Shizuku or (Android 12+) as an app updating itself, otherwise with the system's installer.
 */
class AppUpdateManager(private val app: RadioDriveApp) {
    private val context: Context = app
    private val prefs = app.preferencesRepository
    /** One check, download or installation at a time, from the screen or from the background. */
    private val mutex = Mutex()

    /** The app is on the screen: it must not vanish, and the system may ask its question. */
    @Volatile
    var isShown = false

    private val _state = MutableStateFlow<AppUpdateUiState>(AppUpdateUiState.Idle)
    val state: StateFlow<AppUpdateUiState> = _state.asStateFlow()

    val currentVersionName: String
        get() = BuildConfig.VERSION_NAME

    /** [quiet]: nobody asked, so "nothing new" and errors are not shown. */
    suspend fun checkForUpdates(quiet: Boolean = false): AppUpdateUiState = mutex.withLock {
        if (!quiet) _state.value = AppUpdateUiState.Checking
        val result = askGitHub()
        val release = (result as? AppUpdateUiState.UpdateAvailable)?.release ?: (result as? AppUpdateUiState.ReadyToInstall)?.release
        if (result !is AppUpdateUiState.Error) saveUpdates {
            if (release == null) it.copy(checkedAtMs = System.currentTimeMillis())
            else it.copy(checkedAtMs = System.currentTimeMillis(), found = release.versionName, notes = UpdateSettings.plainNotes(release.changelog))
        }
        if (!quiet || release != null) _state.value = result
        result
    }

    private suspend fun saveUpdates(change: (UpdateSettings) -> UpdateSettings) = prefs.updateExtras { it.copy(updates = change(it.updates)) }

    private suspend fun askGitHub(): AppUpdateUiState = withContext(Dispatchers.IO) {
        val result = runCatching {
            val conn = (URL(AppUpdateVersionUtil.LATEST_RELEASE_API_URL).openConnection() as HttpURLConnection).apply {
                requestMethod = "GET"
                connectTimeout = 9_000
                readTimeout = 12_000
                setRequestProperty("Accept", "application/vnd.github+json")
                setRequestProperty("User-Agent", AppHttp.USER_AGENT)
            }
            try {
                val code = conn.responseCode
                if (code == 404) {
                    return@runCatching AppUpdateUiState.UpToDate(currentVersionName, "v$currentVersionName")
                }
                if (code !in 200..299) {
                    return@runCatching AppUpdateUiState.Error("Serwer GitHub zwrócił błąd HTTP $code.")
                }
                val body = conn.inputStream.bufferedReader().use { it.readText() }
                val release = AppUpdateVersionUtil.parseReleaseJson(body)
                    ?: return@runCatching AppUpdateUiState.Error("Nie udało się odczytać informacji o wydaniu.")

                if (AppUpdateVersionUtil.isNewerVersion(release.tagName, currentVersionName)) {
                    val cachedApk = targetApkFile(release.versionName)
                    if (cachedApk.exists() && release.apkSizeBytes > 0L && cachedApk.length() == release.apkSizeBytes) {
                        AppUpdateUiState.ReadyToInstall(release, cachedApk)
                    } else {
                        AppUpdateUiState.UpdateAvailable(currentVersionName, release)
                    }
                } else {
                    AppUpdateUiState.UpToDate(currentVersionName, release.tagName)
                }
            } finally {
                conn.disconnect()
            }
        }.getOrElse { err ->
            AppUpdateUiState.Error("Brak połączenia z GitHub: ${err.localizedMessage ?: "sprawdź sieć"}")
        }
        result
    }

    suspend fun downloadUpdate(release: GitHubReleaseInfo): AppUpdateUiState = mutex.withLock { download(release) }

    private suspend fun download(release: GitHubReleaseInfo): AppUpdateUiState = withContext(Dispatchers.IO) {
        if (release.apkDownloadUrl.isBlank()) {
            val err = AppUpdateUiState.Error("To wydanie nie zawiera załączonego pliku APK.")
            _state.value = err
            return@withContext err
        }

        val updatesDir = File(context.cacheDir, "updates").apply { mkdirs() }
        // Clean stale APKs from older versions
        updatesDir.listFiles()?.forEach { old ->
            if (old.name.endsWith(".apk") || old.name.endsWith(".part")) {
                quietly { old.delete() }
            }
        }

        val targetFile = targetApkFile(release.versionName)
        val tempFile = File(updatesDir, "${targetFile.name}.part")
        _state.value = AppUpdateUiState.Downloading(release, 0f, 0L, release.apkSizeBytes)

        val result = runCatching {
            val conn = (URL(release.apkDownloadUrl).openConnection() as HttpURLConnection).apply {
                requestMethod = "GET"
                instanceFollowRedirects = true
                connectTimeout = 12_000
                readTimeout = 30_000
                setRequestProperty("User-Agent", AppHttp.USER_AGENT)
            }
            try {
                val code = conn.responseCode
                if (code !in 200..299) {
                    return@runCatching AppUpdateUiState.Error("Nie udało się pobrać APK (HTTP $code).")
                }
                val totalBytes = conn.contentLengthLong.takeIf { it > 0L } ?: release.apkSizeBytes
                var downloaded = 0L
                var lastEmitMs = 0L
                val buf = ByteArray(16 * 1024)

                conn.inputStream.use { input ->
                    FileOutputStream(tempFile).use { output ->
                        while (true) {
                            val read = input.read(buf)
                            if (read <= 0) break
                            output.write(buf, 0, read)
                            downloaded += read
                            val now = System.currentTimeMillis()
                            if (now - lastEmitMs >= 75L) {
                                lastEmitMs = now
                                val progress = if (totalBytes > 0L) {
                                    (downloaded.toFloat() / totalBytes.toFloat()).coerceIn(0f, 1f)
                                } else 0f
                                _state.value = AppUpdateUiState.Downloading(release, progress, downloaded, totalBytes)
                            }
                        }
                        output.flush()
                    }
                }

                // A dropped connection can end the stream early without an exception: verify the exact
                // size announced by the server / GitHub asset before handing the APK to the installer.
                if (downloaded < 512_000L || (totalBytes > 0L && downloaded != totalBytes)) {
                    tempFile.delete()
                    return@runCatching AppUpdateUiState.Error("Pobrany plik APK jest niekompletny.")
                }
                if (targetFile.exists()) targetFile.delete()
                if (!tempFile.renameTo(targetFile)) {
                    tempFile.copyTo(targetFile, overwrite = true)
                    tempFile.delete()
                }
                AppUpdateUiState.ReadyToInstall(release, targetFile)
            } finally {
                conn.disconnect()
            }
        }.getOrElse { err ->
            quietly { tempFile.delete() }
            AppUpdateUiState.Error("Błąd pobierania aktualizacji: ${err.localizedMessage ?: "przerwano"}")
        }

        _state.value = result
        result
    }

    /**
     * Launches Android's native Package Installer for the downloaded APK, or directs the user
     * to grant "Install unknown apps" permission for 3DAC Player first.
     */
    private fun launchApkInstaller(apkFile: File): String {
        if (!context.packageManager.canRequestPackageInstalls()) {
            openInstallPermission()
            return "Zezwól 3DAC Player na instalację aplikacji z tego źródła, a następnie kliknij Zainstaluj ponownie."
        }

        return runCatching {
            val uri = FileProvider.getUriForFile(
                context,
                "${context.packageName}.fileprovider",
                apkFile
            )
            val intent = Intent(Intent.ACTION_VIEW).apply {
                setDataAndType(uri, "application/vnd.android.package-archive")
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
            context.startActivity(intent)
            "Uruchomiono instalator nowej wersji 3DAC Player."
        }.getOrElse { err ->
            "Nie udało się uruchomić instalatora: ${err.localizedMessage ?: "błąd"}"
        }
    }

    /** The system's page where this app is allowed to install apps. */
    fun openInstallPermission() {
        val intent = Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, "package:${context.packageName}".toUri())
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        quietly { context.startActivity(intent) }
    }

    fun canInstallPackages(): Boolean = runCatching { context.packageManager.canRequestPackageInstalls() }.getOrDefault(false)

    private suspend fun silentWay(): SilentInstall =
        SilentInstall.of(app.shizuku.awaitReady(), Build.VERSION.SDK_INT >= Build.VERSION_CODES.S, canInstallPackages())

    /**
     * Installs a downloaded version, without the system's question when that is possible. Success closes
     * the app. Returns a message for the user, or null when there is nothing to say yet.
     */
    suspend fun install(release: GitHubReleaseInfo, apk: File): String? = mutex.withLock {
        val problem = withContext(Dispatchers.IO) { problemWith(apk, release) }
        if (problem != null) {
            quietly { apk.delete() }
            _state.value = AppUpdateUiState.Error(problem)
            return@withLock problem
        }
        if (installSilently(release, apk, relaunch = true)) return@withLock null
        _state.value = AppUpdateUiState.ReadyToInstall(release, apk)
        launchApkInstaller(apk)
    }

    /** True when it is on its way: the app closes, or [onSessionStatus] hears about it. */
    private suspend fun installSilently(release: GitHubReleaseInfo, apk: File, relaunch: Boolean): Boolean {
        val way = silentWay()
        if (!way.isReady) return false
        _state.value = AppUpdateUiState.Installing(release)
        // whatever has to be remembered is on the disk before the app is closed
        saveUpdates { it.copy(found = release.versionName, notes = UpdateSettings.plainNotes(release.changelog)) }
        if (way == SilentInstall.SHIZUKU) {
            val answer = app.shizuku.installUpdate(apk, relaunch)
            if (answer.contains("Success")) return true
            AppLog.w("update", "Shizuku ${release.versionName}: ${answer.take(200)}")
            if (SilentInstall.of(false, Build.VERSION.SDK_INT >= Build.VERSION_CODES.S, canInstallPackages()) != SilentInstall.ANDROID) return false
        }
        return withContext(Dispatchers.IO) { startSession(apk) }
    }

    /** Android 12+: an app may replace itself without a question. The system can still decide to ask. */
    private fun startSession(apk: File): Boolean {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S) return false
        val installer = context.packageManager.packageInstaller
        var id = -1
        return runCatching {
            val params = PackageInstaller.SessionParams(PackageInstaller.SessionParams.MODE_FULL_INSTALL).apply {
                setAppPackageName(context.packageName)
                setSize(apk.length())
                setRequireUserAction(PackageInstaller.SessionParams.USER_ACTION_NOT_REQUIRED)
            }
            id = installer.createSession(params)
            installer.openSession(id).use { session ->
                session.openWrite("base.apk", 0, apk.length()).use { out ->
                    apk.inputStream().use { it.copyTo(out) }
                    session.fsync(out)
                }
                // the system adds its answer to the intent, so it has to be mutable; it names our own receiver
                val answer = PendingIntent.getBroadcast(
                    context, id, Intent(context, UpdateStatusReceiver::class.java),
                    PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_MUTABLE
                )
                session.commit(answer.intentSender)
            }
            true
        }.getOrElse { e ->
            AppLog.w("update", "session: ${e.message}")
            if (id >= 0) quietly { installer.abandonSession(id) }
            false
        }
    }

    /** What the system says about an installation started by [startSession]. */
    suspend fun onSessionStatus(intent: Intent) {
        val status = intent.getIntExtra(PackageInstaller.EXTRA_STATUS, PackageInstaller.STATUS_FAILURE)
        if (status == PackageInstaller.STATUS_SUCCESS) return
        val release = (_state.value as? AppUpdateUiState.Installing)?.release
        if (status == PackageInstaller.STATUS_PENDING_USER_ACTION && isShown) {
            val question = IntentCompat.getParcelableExtra(intent, Intent.EXTRA_INTENT, Intent::class.java)
            if (question != null && runCatching { context.startActivity(question.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }.isSuccess) {
                return
            }
        }
        val reason = intent.getStringExtra(PackageInstaller.EXTRA_STATUS_MESSAGE).orEmpty()
        AppLog.w("update", "session status $status $reason")
        if (status == PackageInstaller.STATUS_PENDING_USER_ACTION) {
            // the question cannot be shown now: this session would only wait for an answer
            val id = intent.getIntExtra(PackageInstaller.EXTRA_SESSION_ID, -1)
            quietly { context.packageManager.packageInstaller.abandonSession(id) }
        }
        if (!isShown) saveUpdates { it.copy(failed = release?.versionName ?: it.found) }
        if (release == null) return
        val apk = targetApkFile(release.versionName)
        _state.value = if (apk.exists()) AppUpdateUiState.ReadyToInstall(release, apk) else AppUpdateUiState.UpdateAvailable(currentVersionName, release)
        if (!isShown) tellAbout(release)
    }

    /** Null when [apk] is what GitHub offers: this app, newer. The system checks the signature itself. */
    private fun problemWith(apk: File, release: GitHubReleaseInfo): String? {
        if (!apk.exists()) return "Plik aktualizacji zniknął. Pobierz go ponownie."
        if (release.apkSha256.isNotEmpty() && sha256(apk) != release.apkSha256) return "Pobrany plik jest uszkodzony. Pobierz go ponownie."
        val info = context.packageManager.getPackageArchiveInfo(apk.path, 0) ?: return "Pobranego pliku nie da się odczytać. Pobierz go ponownie."
        if (info.packageName != context.packageName || PackageInfoCompat.getLongVersionCode(info) <= BuildConfig.VERSION_CODE) {
            return "Pobrany plik nie jest nowszą wersją 3DAC Player."
        }
        return null
    }

    private fun sha256(file: File): String {
        val digest = MessageDigest.getInstance("SHA-256")
        file.inputStream().use { input ->
            val buffer = ByteArray(64 * 1024)
            while (true) {
                val read = input.read(buffer)
                if (read < 0) break
                digest.update(buffer, 0, read)
            }
        }
        return digest.digest().joinToString("") { "%02x".format(it) }
    }

    /** A few times a day: looks for a new version, then installs it or says that it is there. */
    suspend fun runInBackground() {
        if (updates().mode == UpdateMode.OFF || _state.value is AppUpdateUiState.Installing) return
        val found = checkForUpdates(quiet = true)
        val release = (found as? AppUpdateUiState.UpdateAvailable)?.release ?: (found as? AppUpdateUiState.ReadyToInstall)?.release ?: return
        var apk = (found as? AppUpdateUiState.ReadyToInstall)?.apkFile
        val canInstall = updates().mode == UpdateMode.AUTO && silentWay().isReady && !isBusy() && (apk != null || !isMetered())
        if (UpdatePlan.next(updates(), release.versionName, canInstall) == UpdatePlan.Step.INSTALL) {
            apk = apk ?: (downloadUpdate(release) as? AppUpdateUiState.ReadyToInstall)?.apkFile
            // somebody may have started listening in the meantime
            if (apk != null && !isBusy() && installInBackground(release, apk)) return
        }
        if (UpdatePlan.next(updates(), release.versionName, canInstall = false) == UpdatePlan.Step.NOTIFY) tellAbout(release)
    }

    private suspend fun installInBackground(release: GitHubReleaseInfo, apk: File): Boolean = mutex.withLock {
        val problem = withContext(Dispatchers.IO) { problemWith(apk, release) }
        if (problem == null && installSilently(release, apk, relaunch = false)) return@withLock true
        AppLog.w("update", "background ${release.versionName}: ${problem ?: "not installed"}")
        if (problem != null) quietly { apk.delete() }
        _state.value = if (problem == null) AppUpdateUiState.ReadyToInstall(release, apk) else AppUpdateUiState.UpdateAvailable(currentVersionName, release)
        saveUpdates { it.copy(failed = release.versionName) }
        false
    }

    private suspend fun updates(): UpdateSettings = prefs.extrasFlow.first().updates

    private suspend fun isBusy(): Boolean {
        // made on the main thread, like everything about Cast
        val onDevice = withContext(Dispatchers.Main) { app.remotePlayback.state.value.connected != null }
        val playing = PlaybackEngineBridge.snapshot.value.let { it.isPlaying || it.isBuffering }
        val now = System.currentTimeMillis()
        return UpdatePlan.isBusy(
            inUse = isShown || playing || app.radioRecorder.state.value.active || onDevice,
            lastTouchAtMs = PlaybackEngineBridge.lastTouchAtMs,
            alarms = listOf(
                AlarmConfig.nextTriggerMs(prefs.alarmFlow.first(), now),
                RecordingSchedule.nextOf(prefs.extrasFlow.first().recordings, now)?.second
            ),
            nowMs = now
        )
    }

    private fun isMetered(): Boolean = context.getSystemService(ConnectivityManager::class.java)?.isActiveNetworkMetered != false

    private suspend fun tellAbout(release: GitHubReleaseInfo) {
        val settings = updates()
        val byItself = settings.mode == UpdateMode.AUTO && settings.failed != release.versionName && silentWay().isReady
        val notes = UpdateSettings.plainNotes(release.changelog)
        saveUpdates { it.copy(notifiedOf = release.versionName) }
        notify(
            "Jest nowa wersja ${release.versionName}",
            (if (byItself) "Zainstaluje się sama przez Wi‑Fi, gdy nic nie będzie grać. Stuknij, aby zrobić to teraz." else "Stuknij, aby ją zainstalować.") +
                if (notes.isBlank()) "" else "\n\n$notes"
        )
    }

    /** Right after this app was replaced by a newer version: what has changed. */
    suspend fun onReplaced() {
        val settings = updates()
        quietly { File(context.cacheDir, "updates").listFiles()?.forEach { it.delete() } }
        if (settings.found != currentVersionName || settings.announced == currentVersionName) return
        saveUpdates { it.copy(announced = currentVersionName) }
        if (settings.mode != UpdateMode.OFF) notify("Zaktualizowano do $currentVersionName", settings.notes.ifBlank { "Masz najnowszą wersję 3DAC Player." })
    }

    private fun notify(title: String, text: String) = MaintenanceWorker.notify(
        context, NOTIFICATION_ID, title, text, open = LaunchActions.openUpdates(context),
        channelId = "updates", channelName = "Aktualizacje aplikacji"
    )

    fun openReleasesPageInBrowser() {
        val intent = Intent(Intent.ACTION_VIEW, AppUpdateVersionUtil.RELEASES_PAGE_URL.toUri()).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        quietly { context.startActivity(intent) }
    }

    private fun targetApkFile(versionName: String): File {
        val safeVer = versionName.replace(Regex("[^0-9A-Za-z._-]"), "_")
        val dir = File(context.cacheDir, "updates").apply { mkdirs() }
        return File(dir, "3DAC-Player-$safeVer.apk")
    }

    private companion object {
        const val NOTIFICATION_ID = 5310
    }
}
