package pl.radiodrive.app.system

import androidx.core.net.toUri
import android.annotation.SuppressLint
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.PowerManager
import android.provider.Settings

enum class DeviceBrand(val displayName: String, val tipsPl: List<String>) {
    XIAOMI(
        displayName = "Xiaomi / Redmi / POCO (HyperOS / MIUI)",
        tipsPl = listOf(
            "Oszczędzanie baterii -> ustaw „Bez ograniczeń”.",
            "Autostart w tle -> włącz dla 3DAC Player.",
            "Na ekranie ostatnich aplikacji przytrzymaj kartę aplikacji i stuknij kłódkę."
        )
    ),
    REALME_OPPO(
        displayName = "Realme / OPPO / OnePlus (Realme UI / ColorOS)",
        tipsPl = listOf(
            "Zużycie baterii -> włącz „Zezwalaj na aktywność w tle” oraz „Zezwalaj na autostart”.",
            "Wyłącz „Zatrzymuj aktywność aplikacji, jeśli nie jest używana”.",
            "Zablokuj aplikację kłódką w menedżerze ostatnich aplikacji."
        )
    ),
    SAMSUNG(
        displayName = "Samsung (One UI)",
        tipsPl = listOf(
            "Bateria aplikacji -> wybierz „Nieograniczone”.",
            "Upewnij się, że aplikacja nie jest na liście „Głęboko uśpione aplikacje”."
        )
    ),
    HUAWEI_HONOR(
        displayName = "Huawei / Honor (EMUI / MagicOS)",
        tipsPl = listOf(
            "Uruchamianie aplikacji -> przełącz na „Zarządzaj ręcznie” (włącz wszystkie 3 opcje: autostart, uruchamianie pośrednie, działanie w tle)."
        )
    ),
    VIVO(
        displayName = "Vivo / iQOO (Funtouch / OriginOS)",
        tipsPl = listOf(
            "Bateria -> Wysokie zużycie energii w tle -> włącz dla 3DAC Player.",
            "Zezwól na autostart w Menedżerze telefonu."
        )
    ),
    GENERIC(
        displayName = "Android (standardowy)",
        tipsPl = listOf(
            "Wyłącz optymalizację baterii dla 3DAC Player, aby Android nie przerywał strumienia przy wyłączonym ekranie."
        )
    )
}

object BatteryGuardHelper {

    fun detectBrand(manufacturer: String = Build.MANUFACTURER, brand: String = Build.BRAND): DeviceBrand {
        val m = "$manufacturer $brand".lowercase()
        return when {
            listOf("xiaomi", "redmi", "poco", "blackshark").any { it in m } -> DeviceBrand.XIAOMI
            listOf("realme", "oppo", "oneplus").any { it in m } -> DeviceBrand.REALME_OPPO
            "samsung" in m -> DeviceBrand.SAMSUNG
            listOf("huawei", "honor").any { it in m } -> DeviceBrand.HUAWEI_HONOR
            listOf("vivo", "iqoo").any { it in m } -> DeviceBrand.VIVO
            else -> DeviceBrand.GENERIC
        }
    }

    fun isIgnoringBatteryOptimizations(context: Context): Boolean {
        val pm = context.getSystemService(Context.POWER_SERVICE) as? PowerManager ?: return false
        return pm.isIgnoringBatteryOptimizations(context.packageName)
    }

    @SuppressLint("BatteryLife")
    fun openIgnoreBatteryOptimizationDialog(context: Context): Boolean {
        val direct = Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS).apply {
            data = "package:${context.packageName}".toUri()
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        return tryStartActivity(context, direct) || openAppDetailsSettings(context)
    }

    /**
     * Attempts OEM-specific hidden Autostart / Background Startup screens used by
     * Xiaomi HyperOS/MIUI, Realme UI, ColorOS, OxygenOS, Huawei, and Vivo.
     */
    fun openOemAutostartSettings(context: Context): Boolean {
        val candidates = when (detectBrand()) {
            DeviceBrand.XIAOMI -> listOf(
                componentIntent("com.miui.securitycenter", "com.miui.permcenter.autostart.AutoStartManagementActivity"),
                componentIntent("com.miui.securitycenter", "com.miui.powercenter.PowerSettings")
            )
            DeviceBrand.REALME_OPPO -> listOf(
                componentIntent("com.coloros.safecenter", "com.coloros.safecenter.permission.startup.StartupAppListActivity"),
                componentIntent("com.coloros.safecenter", "com.coloros.safecenter.startupapp.StartupAppListActivity"),
                componentIntent("com.oplus.battery", "com.oplus.powermanager.fuelgaue.PowerUsageModelActivity"),
                componentIntent("com.oppo.safe", "com.oppo.safe.permission.startup.StartupAppListActivity"),
                componentIntent("com.oneplus.security", "com.oneplus.security.chainlaunch.view.ChainLaunchAppListActivity")
            )
            DeviceBrand.HUAWEI_HONOR -> listOf(
                componentIntent("com.huawei.systemmanager", "com.huawei.systemmanager.startupmgr.ui.StartupNormalAppListActivity"),
                componentIntent("com.huawei.systemmanager", "com.huawei.systemmanager.optimize.process.ProtectActivity")
            )
            DeviceBrand.VIVO -> listOf(
                componentIntent("com.iqoo.secure", "com.iqoo.secure.ui.phoneoptimize.AddWhiteListActivity"),
                componentIntent("com.vivo.permissionmanager", "com.vivo.permissionmanager.activity.BgStartUpManagerActivity")
            )
            DeviceBrand.SAMSUNG -> listOf(
                componentIntent("com.samsung.android.lool", "com.samsung.android.sm.battery.ui.BatteryActivity")
            )
            DeviceBrand.GENERIC -> emptyList()
        }

        for (intent in candidates) {
            if (tryStartActivity(context, intent)) return true
        }
        return openAppDetailsSettings(context)
    }

    fun openOemBatterySettings(context: Context): Boolean {
        val candidates = when (detectBrand()) {
            DeviceBrand.XIAOMI -> listOf(
                componentIntent("com.miui.powerkeeper", "com.miui.powerkeeper.ui.HiddenAppsConfigActivity").apply {
                    putExtra("package_name", context.packageName)
                    putExtra("package_label", "3DAC Player")
                },
                componentIntent("com.miui.securitycenter", "com.miui.powercenter.PowerSettings")
            )
            DeviceBrand.REALME_OPPO -> listOf(
                componentIntent("com.oplus.battery", "com.oplus.powermanager.fuelgaue.PowerControlActivity"),
                componentIntent("com.coloros.oppoguardelf", "com.coloros.powermanager.fuelgaue.PowerUsageModelActivity")
            )
            else -> emptyList()
        }
        for (intent in candidates) {
            if (tryStartActivity(context, intent)) return true
        }
        return openAppDetailsSettings(context)
    }

    fun openAppDetailsSettings(context: Context): Boolean {
        val intent = Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS).apply {
            data = "package:${context.packageName}".toUri()
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        return tryStartActivity(context, intent)
    }

    private fun componentIntent(pkg: String, cls: String): Intent =
        Intent().apply {
            component = ComponentName(pkg, cls)
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }

    private fun tryStartActivity(context: Context, intent: Intent): Boolean {
        return runCatching {
            val resolved = context.packageManager.resolveActivity(intent, 0)
            if (resolved != null) {
                context.startActivity(intent)
                true
            } else {
                false
            }
        }.getOrDefault(false)
    }
}
