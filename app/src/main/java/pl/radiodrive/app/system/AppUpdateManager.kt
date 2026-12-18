package pl.radiodrive.app.system

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.core.content.FileProvider
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import pl.radiodrive.app.BuildConfig
import java.io.File
import java.io.FileOutputStream
import java.net.HttpURLConnection
import java.net.URL

data class GitHubReleaseInfo(
    val tagName: String,
    val versionName: String,
    val releaseTitle: String,
    val changelog: String,
    val htmlUrl: String,
    val publishedAt: String,
    val apkName: String,
    val apkDownloadUrl: String,
    val apkSizeBytes: Long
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
            apkSizeBytes = bestApk?.third ?: 0L
        )
    }.getOrNull()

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
 * streams the APK with progress into cacheDir/updates, and invokes Android Package Installer via FileProvider.
 */
class AppUpdateManager(private val context: Context) {

    private val _state = MutableStateFlow<AppUpdateUiState>(AppUpdateUiState.Idle)
    val state: StateFlow<AppUpdateUiState> = _state.asStateFlow()

    val currentVersionName: String
        get() = BuildConfig.VERSION_NAME

    suspend fun checkForUpdates(): AppUpdateUiState = withContext(Dispatchers.IO) {
        _state.value = AppUpdateUiState.Checking
        val result = runCatching {
            val conn = (URL(AppUpdateVersionUtil.LATEST_RELEASE_API_URL).openConnection() as HttpURLConnection).apply {
                requestMethod = "GET"
                connectTimeout = 9_000
                readTimeout = 12_000
                setRequestProperty("Accept", "application/vnd.github+json")
                setRequestProperty("User-Agent", pl.radiodrive.app.util.AppHttp.USER_AGENT)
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
        _state.value = result
        result
    }

    suspend fun downloadUpdate(release: GitHubReleaseInfo): AppUpdateUiState = withContext(Dispatchers.IO) {
        if (release.apkDownloadUrl.isBlank()) {
            val err = AppUpdateUiState.Error("To wydanie nie zawiera załączonego pliku APK.")
            _state.value = err
            return@withContext err
        }

        val updatesDir = File(context.cacheDir, "updates").apply { mkdirs() }
        // Clean stale APKs from older versions
        updatesDir.listFiles()?.forEach { old ->
            if (old.name.endsWith(".apk") || old.name.endsWith(".part")) {
                runCatching { old.delete() }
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
                setRequestProperty("User-Agent", pl.radiodrive.app.util.AppHttp.USER_AGENT)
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
            runCatching { tempFile.delete() }
            AppUpdateUiState.Error("Błąd pobierania aktualizacji: ${err.localizedMessage ?: "przerwano"}")
        }

        _state.value = result
        result
    }

    /**
     * Launches Android's native Package Installer for the downloaded APK, or directs the user
     * to grant "Install unknown apps" permission for 3DAC Player first.
     */
    fun launchApkInstaller(apkFile: File): String {
        if (!apkFile.exists()) {
            return "Plik aktualizacji nie istnieje — pobierz go ponownie."
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O && !context.packageManager.canRequestPackageInstalls()) {
            val permIntent = Intent(
                Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,
                Uri.parse("package:${context.packageName}")
            ).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            runCatching { context.startActivity(permIntent) }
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

    fun openReleasesPageInBrowser() {
        val intent = Intent(Intent.ACTION_VIEW, Uri.parse(AppUpdateVersionUtil.RELEASES_PAGE_URL)).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        runCatching { context.startActivity(intent) }
    }

    private fun targetApkFile(versionName: String): File {
        val safeVer = versionName.replace(Regex("[^0-9A-Za-z._-]"), "_")
        val dir = File(context.cacheDir, "updates").apply { mkdirs() }
        return File(dir, "3DAC-Player-$safeVer.apk")
    }
}
