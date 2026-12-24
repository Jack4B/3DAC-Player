package pl.radiodrive.app.system

import android.content.ComponentName
import android.content.Context
import android.content.ServiceConnection
import android.content.pm.PackageManager
import android.media.AudioDeviceInfo
import android.media.AudioManager
import android.os.Build
import android.os.IBinder
import android.os.Process
import java.io.File
import java.util.Locale
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import pl.radiodrive.app.BuildConfig
import pl.radiodrive.app.util.quietly
import rikka.shizuku.Shizuku

enum class ShizukuConnectionState(val labelPl: String) {
    NOT_INSTALLED("Shizuku niezainstalowane"),
    SERVICE_STOPPED("Shizuku zatrzymane (uruchom w aplikacji Shizuku)"),
    PERMISSION_REQUIRED("Wymagane zezwolenie Shizuku"),
    READY("Połączono z Shizuku (ADB Shell)")
}

data class AudioOutputRouteInfo(
    val routeName: String = "Głośnik telefonu",
    val deviceTypeLabel: String = "Wbudowany",
    val bluetoothCodec: String = "",
    val sampleRateLabel: String = "",
    val bitDepthLabel: String = "",
    val sourceLabel: String = "Android AudioManager"
) {
    fun toCompactBadge(): String {
        val parts = mutableListOf<String>()
        if (bluetoothCodec.isNotBlank()) parts.add(bluetoothCodec) else parts.add(deviceTypeLabel)
        if (sampleRateLabel.isNotBlank()) parts.add(sampleRateLabel)
        if (bitDepthLabel.isNotBlank()) parts.add(bitDepthLabel)
        return parts.joinToString(" · ")
    }
}

data class ShizukuStatusSnapshot(
    val state: ShizukuConnectionState = ShizukuConnectionState.NOT_INSTALLED,
    val shizukuVersion: String = "",
    val lastGuardSummary: String = "",
    val outputRoute: AudioOutputRouteInfo = AudioOutputRouteInfo()
)

/**
 * Optional Shizuku Pro Bridge for Sonora:
 * - Zero hard dependency: gracefully falls back to Android AudioManager when Shizuku isn't installed.
 * - When Shizuku is granted, enables 1-click OEM Anti-Kill Guard (Realme/Xiaomi/OPPO/Samsung)
 *   and live Bluetooth Hi-Fi codec (LDAC / aptX HD / AAC / SBC) + AudioFlinger route inspection.
 */
class ShizukuBridgeManager(private val context: Context) {

    private val _snapshot = MutableStateFlow(
        ShizukuStatusSnapshot(outputRoute = detectNativeAudioOutputRoute(context))
    )
    val snapshot: StateFlow<ShizukuStatusSnapshot> = _snapshot.asStateFlow()

    private val binderReceivedListener = Shizuku.OnBinderReceivedListener { refreshStatus() }
    private val binderDeadListener = Shizuku.OnBinderDeadListener { refreshStatus() }
    private val permissionResultListener = Shizuku.OnRequestPermissionResultListener { requestCode, _ ->
        if (requestCode == SHIZUKU_PERMISSION_REQ_CODE) {
            refreshStatus()
        }
    }

    init {
        quietly {
            Shizuku.addBinderReceivedListenerSticky(binderReceivedListener)
            Shizuku.addBinderDeadListener(binderDeadListener)
            Shizuku.addRequestPermissionResultListener(permissionResultListener)
        }
        refreshStatus()
    }

    fun refreshStatus() {
        val installed = isShizukuAppInstalled(context)
        val nativeRoute = detectNativeAudioOutputRoute(context)
        val binderAlive = runCatching { Shizuku.pingBinder() }.getOrDefault(false)

        val state = when {
            !installed && !binderAlive -> ShizukuConnectionState.NOT_INSTALLED
            !binderAlive -> ShizukuConnectionState.SERVICE_STOPPED
            runCatching { Shizuku.isPreV11() }.getOrDefault(true) -> ShizukuConnectionState.SERVICE_STOPPED
            runCatching { Shizuku.checkSelfPermission() == PackageManager.PERMISSION_GRANTED }.getOrDefault(false) ->
                ShizukuConnectionState.READY
            else -> ShizukuConnectionState.PERMISSION_REQUIRED
        }

        val ver = if (binderAlive) {
            runCatching { "v${Shizuku.getVersion()} (UID ${Shizuku.getUid()})" }.getOrDefault("")
        } else ""

        _snapshot.value = _snapshot.value.copy(
            state = state,
            shizukuVersion = ver,
            outputRoute = if (state == ShizukuConnectionState.READY && _snapshot.value.outputRoute.bluetoothCodec.isNotBlank()) {
                _snapshot.value.outputRoute
            } else {
                nativeRoute
            }
        )
    }

    fun requestPermission(): Boolean {
        refreshStatus()
        if (_snapshot.value.state != ShizukuConnectionState.PERMISSION_REQUIRED) return false
        return runCatching {
            Shizuku.requestPermission(SHIZUKU_PERMISSION_REQ_CODE)
            true
        }.getOrDefault(false)
    }

    suspend fun applyOemGuardViaShizuku(): String = withContext(Dispatchers.IO) {
        refreshStatus()
        if (_snapshot.value.state != ShizukuConnectionState.READY) {
            return@withContext "Shizuku nie jest połączone (${_snapshot.value.state.labelPl})."
        }
        val raw = runWithUserService { service ->
            service.applyOemBackgroundGuard(context.packageName)
        } ?: return@withContext "Nie udało się połączyć z usługą Shizuku UserService."

        val summary = if (raw.startsWith("OK:")) {
            val countPart = raw.substringAfter("OK:").substringBefore("\n")
            "Zastosowano ochronę OEM w tle ($countPart reguł aktywnych)"
        } else {
            raw
        }
        _snapshot.value = _snapshot.value.copy(lastGuardSummary = summary)
        summary
    }

    suspend fun inspectAudioRoute(): AudioOutputRouteInfo = withContext(Dispatchers.IO) {
        val nativeRoute = detectNativeAudioOutputRoute(context)
        refreshStatus()
        if (_snapshot.value.state != ShizukuConnectionState.READY) {
            _snapshot.value = _snapshot.value.copy(outputRoute = nativeRoute)
            return@withContext nativeRoute
        }

        val dump = runWithUserService { service ->
            service.inspectAudioHardwareDump()
        }.orEmpty()

        val parsed = parseAudioHardwareDump(dump, fallback = nativeRoute)
        _snapshot.value = _snapshot.value.copy(outputRoute = parsed)
        parsed
    }

    /** Shizuku greets a freshly started app a moment later; false when it is not there or not allowed. */
    suspend fun awaitReady(): Boolean {
        refreshStatus()
        if (_snapshot.value.state == ShizukuConnectionState.NOT_INSTALLED) return false
        return withTimeoutOrNull(BINDER_WAIT_MS) { snapshot.first { it.state == ShizukuConnectionState.READY } } != null
    }

    /**
     * Installs [apk], a new version of this app, without any question. When it works the app is closed
     * before this returns; otherwise the reason comes back.
     */
    suspend fun installUpdate(apk: File, relaunch: Boolean): String = withContext(Dispatchers.IO) {
        runWithUserService { service ->
            val problem = service.beginUpdate(apk.length(), Process.myUid() / UIDS_PER_USER, installerOf(context), relaunch)
            if (problem.isNotEmpty()) return@runWithUserService problem
            apk.inputStream().use { input ->
                val buffer = ByteArray(CHUNK_BYTES)
                while (true) {
                    val read = input.read(buffer)
                    if (read < 0) break
                    if (!service.writeUpdate(if (read == buffer.size) buffer else buffer.copyOf(read))) break
                }
            }
            service.finishUpdate()
        } ?: "Brak połączenia z Shizuku"
    }

    private suspend fun <T> runWithUserService(block: (ISonoraShizukuService) -> T): T? {
        val deferred = CompletableDeferred<ISonoraShizukuService?>()
        val args = Shizuku.UserServiceArgs(
            ComponentName(context.packageName, SonoraShizukuUserService::class.java.name)
        )
            .daemon(false)
            .processNameSuffix("shizuku_audio")
            .debuggable(BuildConfig.DEBUG)
            .version(BuildConfig.VERSION_CODE)

        val connection = object : ServiceConnection {
            override fun onServiceConnected(name: ComponentName?, binder: IBinder?) {
                val svc = if (binder != null && binder.pingBinder()) {
                    ISonoraShizukuService.Stub.asInterface(binder)
                } else null
                deferred.complete(svc)
            }

            override fun onServiceDisconnected(name: ComponentName?) {
                if (!deferred.isCompleted) deferred.complete(null)
            }
        }

        return try {
            Shizuku.bindUserService(args, connection)
            val svc = withTimeoutOrNull(5_000L) { deferred.await() } ?: return null
            runCatching { block(svc) }.getOrNull()
        } catch (_: Throwable) {
            null
        } finally {
            quietly { Shizuku.unbindUserService(args, connection, true) }
        }
    }

    companion object {
        private const val SHIZUKU_PERMISSION_REQ_CODE = 35701
        private const val SHIZUKU_PACKAGE = "moe.shizuku.privileged.api"
        private const val BINDER_WAIT_MS = 3_000L
        /** Well below what one call between processes may carry (1 MB). */
        private const val CHUNK_BYTES = 256 * 1024
        private const val UIDS_PER_USER = 100_000

        /** Who installed this app: an update keeps it, since Android Auto may look at it. */
        private fun installerOf(context: Context): String = runCatching {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                context.packageManager.getInstallSourceInfo(context.packageName).installingPackageName
            } else {
                @Suppress("DEPRECATION")
                context.packageManager.getInstallerPackageName(context.packageName)
            }
        }.getOrNull().orEmpty().ifBlank { context.packageName }

        fun isShizukuAppInstalled(context: Context): Boolean {
            return runCatching {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                    context.packageManager.getPackageInfo(
                        SHIZUKU_PACKAGE,
                        PackageManager.PackageInfoFlags.of(0)
                    )
                } else {
                    @Suppress("DEPRECATION")
                    context.packageManager.getPackageInfo(SHIZUKU_PACKAGE, 0)
                }
                true
            }.getOrDefault(false)
        }

        fun detectNativeAudioOutputRoute(context: Context): AudioOutputRouteInfo {
            val am = context.getSystemService(Context.AUDIO_SERVICE) as? AudioManager
                ?: return AudioOutputRouteInfo()
            val outputs = am.getDevices(AudioManager.GET_DEVICES_OUTPUTS)

            val preferred = outputs.firstOrNull {
                it.type == AudioDeviceInfo.TYPE_USB_DEVICE ||
                    it.type == AudioDeviceInfo.TYPE_USB_HEADSET ||
                    it.type == AudioDeviceInfo.TYPE_USB_ACCESSORY
            } ?: outputs.firstOrNull {
                it.type == AudioDeviceInfo.TYPE_BLUETOOTH_A2DP ||
                    (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S && it.type == AudioDeviceInfo.TYPE_BLE_HEADSET)
            } ?: outputs.firstOrNull {
                it.type == AudioDeviceInfo.TYPE_WIRED_HEADPHONES ||
                    it.type == AudioDeviceInfo.TYPE_WIRED_HEADSET
            } ?: outputs.firstOrNull {
                it.type == AudioDeviceInfo.TYPE_BUILTIN_SPEAKER
            }

            if (preferred == null) return AudioOutputRouteInfo()

            val typeLabel = when (preferred.type) {
                AudioDeviceInfo.TYPE_USB_DEVICE,
                AudioDeviceInfo.TYPE_USB_HEADSET,
                AudioDeviceInfo.TYPE_USB_ACCESSORY -> "USB DAC / Audio"
                AudioDeviceInfo.TYPE_BLUETOOTH_A2DP -> "Bluetooth A2DP"
                AudioDeviceInfo.TYPE_WIRED_HEADPHONES,
                AudioDeviceInfo.TYPE_WIRED_HEADSET -> "Słuchawki przewodowe"
                else -> if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S &&
                    preferred.type == AudioDeviceInfo.TYPE_BLE_HEADSET
                ) "Bluetooth LE Audio" else "Głośnik telefonu"
            }

            val maxRate = preferred.sampleRates.maxOrNull() ?: 0
            val rateLabel = if (maxRate > 0) {
                val khz = maxRate / 1000.0
                if (khz % 1.0 == 0.0) "${khz.toInt()} kHz" else String.format(Locale.US, "%.1f kHz", khz)
            } else ""

            val name = preferred.productName?.toString()?.trim().orEmpty().ifBlank { typeLabel }
            return AudioOutputRouteInfo(
                routeName = name,
                deviceTypeLabel = typeLabel,
                sampleRateLabel = rateLabel,
                sourceLabel = "Android AudioManager"
            )
        }

        /**
         * Pure testable parser for Shizuku `dumpsys bluetooth_manager` + `dumpsys media.audio_flinger`.
         */
        internal fun parseAudioHardwareDump(
            dump: String,
            fallback: AudioOutputRouteInfo = AudioOutputRouteInfo()
        ): AudioOutputRouteInfo {
            if (dump.isBlank()) return fallback
            val btSection = dump.substringAfter("===BT===", "").substringBefore("===AF===")
            val afSection = dump.substringAfter("===AF===", "")

            val codecLine = btSection.lines().firstOrNull { line ->
                val l = line.lowercase()
                ("mcurrentcodec" in l || "codec:" in l || "codec type" in l) &&
                    listOf("ldac", "aptx", "lhdc", "aac", "sbc", "lc3").any { it in l }
            } ?: btSection.lines().firstOrNull { line ->
                val l = line.lowercase()
                listOf("ldac", "aptx adaptive", "aptx hd", "lhdc").any { it in l }
            }

            val detectedCodec = when {
                codecLine == null -> ""
                codecLine.contains("LDAC", ignoreCase = true) -> "LDAC Hi-Res"
                codecLine.contains("aptX Adaptive", ignoreCase = true) ||
                    codecLine.contains("APTX_ADAPTIVE", ignoreCase = true) -> "aptX Adaptive"
                codecLine.contains("aptX HD", ignoreCase = true) ||
                    codecLine.contains("APTX_HD", ignoreCase = true) -> "aptX HD"
                codecLine.contains("aptX", ignoreCase = true) -> "aptX"
                codecLine.contains("LHDC", ignoreCase = true) -> "LHDC Hi-Res"
                codecLine.contains("LC3", ignoreCase = true) -> "LC3 (LE Audio)"
                codecLine.contains("AAC", ignoreCase = true) -> "AAC"
                codecLine.contains("SBC", ignoreCase = true) -> "SBC"
                else -> ""
            }

            val rateMatch = Regex("""(\d{2,3}(?:\.\d)?)\s*kHz|SAMPLE_RATE_(\d+)|sampleRate[=:\s]+(\d{4,6})""", RegexOption.IGNORE_CASE)
                .find(btSection.ifBlank { afSection })
                ?: Regex("""sampleRate[=:\s]+(\d{4,6})|(\d{5,6})\s*Hz""", RegexOption.IGNORE_CASE).find(afSection)

            val parsedRateHz = rateMatch?.let { m ->
                val khzGroup = m.groupValues.getOrNull(1)?.toDoubleOrNull()
                if (khzGroup != null && khzGroup < 1000.0) {
                    (khzGroup * 1000).toInt()
                } else {
                    m.groupValues.drop(1).firstNotNullOfOrNull { it.toIntOrNull() } ?: 0
                }
            } ?: 0

            val rateLabel = if (parsedRateHz >= 8000) {
                val khz = parsedRateHz / 1000.0
                if (khz % 1.0 == 0.0) "${khz.toInt()} kHz" else String.format(Locale.US, "%.1f kHz", khz)
            } else fallback.sampleRateLabel

            val bitMatch = Regex("""BITS_PER_SAMPLE_(\d+)|(\d{2})\s*-?\s*bit|PCM_(\d{2})_BIT""", RegexOption.IGNORE_CASE)
                .find(btSection + "\n" + afSection)
            val bits = bitMatch?.groupValues?.drop(1)?.firstNotNullOfOrNull { it.toIntOrNull() }
            val bitLabel = if (bits != null && bits in setOf(16, 24, 32)) "$bits-bit" else fallback.bitDepthLabel

            return fallback.copy(
                bluetoothCodec = detectedCodec.ifBlank { fallback.bluetoothCodec },
                sampleRateLabel = rateLabel,
                bitDepthLabel = bitLabel,
                sourceLabel = if (detectedCodec.isNotBlank() || parsedRateHz > 0) "Shizuku · Hardware Inspector" else fallback.sourceLabel
            )
        }
    }
}
