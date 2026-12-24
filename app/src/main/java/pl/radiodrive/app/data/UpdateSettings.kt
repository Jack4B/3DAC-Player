package pl.radiodrive.app.data

import org.json.JSONObject
import pl.radiodrive.app.system.AppUpdateVersionUtil

/** What happens when a new version of the app comes out. */
enum class UpdateMode(val labelPl: String) {
    AUTO("Instaluj w tle"),
    NOTIFY("Tylko powiadom"),
    OFF("Nie sprawdzaj")
}

data class UpdateSettings(
    val mode: UpdateMode = UpdateMode.NOTIFY,
    val checkedAtMs: Long = 0L,
    /** The newest version found, also after it has been installed, and what it changes. */
    val found: String = "",
    val notes: String = "",
    /** Versions the user has been told about: that it is there, and that it has been installed. */
    val notifiedOf: String = "",
    val announced: String = "",
    /** The version whose bar on the Start screen was closed. */
    val hidden: String = "",
    /** A version that did not install in the background: it is not tried again on its own. */
    val failed: String = ""
) {
    /** For the Start screen: a found version newer than the [current] one. */
    fun toOffer(current: String): String? = found.takeIf { mode != UpdateMode.OFF && it != hidden && isNewer(current) }

    fun isNewer(current: String): Boolean = AppUpdateVersionUtil.isNewerVersion(found, current)

    /** What the [current] version changed, when it came through the app. */
    fun notesOf(current: String): String = if (found == current) notes else ""

    fun encode(): JSONObject = JSONObject().put("mode", mode.name).put("at", checkedAtMs).put("ver", found).put("notes", notes)
        .put("told", notifiedOf).put("done", announced).put("hid", hidden).put("bad", failed)

    companion object {
        private const val MAX_NOTES = 4_000

        fun decode(o: JSONObject?): UpdateSettings = if (o == null) UpdateSettings() else UpdateSettings(
            mode = UpdateMode.entries.firstOrNull { it.name == o.optString("mode") } ?: UpdateMode.NOTIFY,
            checkedAtMs = o.optLong("at"),
            found = o.optString("ver"),
            notes = o.optString("notes").take(MAX_NOTES),
            notifiedOf = o.optString("told"),
            announced = o.optString("done"),
            hidden = o.optString("hid"),
            failed = o.optString("bad")
        )

        /** Release notes written for GitHub as plain text. */
        fun plainNotes(markdown: String): String = markdown.lines().map { line ->
            line.trim()
                .replace(Regex("^#+\\s*"), "")
                .replace(Regex("^[-*]\\s+"), "• ")
                .replace("**", "").replace("`", "")
        }.joinToString("\n").replace(Regex("\n{3,}"), "\n\n").trim().take(MAX_NOTES)
    }
}

/** What to do in the background about a version. */
object UpdatePlan {
    enum class Step { NOTHING, NOTIFY, INSTALL }

    /** Somebody listened or touched the player this recently: the paused player should not disappear. */
    const val QUIET_MS = 30 * 60_000L
    /** An alarm or a recording this close must not meet an update. */
    const val BEFORE_ALARM_MS = 20 * 60_000L

    /** [newer]: a version newer than this one, or null. [canInstall]: without asking, and right now. */
    fun next(settings: UpdateSettings, newer: String?, canInstall: Boolean): Step = when {
        newer == null || settings.mode == UpdateMode.OFF -> Step.NOTHING
        settings.mode == UpdateMode.AUTO && canInstall && settings.failed != newer -> Step.INSTALL
        settings.notifiedOf != newer -> Step.NOTIFY
        else -> Step.NOTHING
    }

    /** Whether closing the app for a moment would be noticed. [alarms]: when the next ones start. */
    fun isBusy(inUse: Boolean, lastTouchAtMs: Long, alarms: List<Long?>, nowMs: Long): Boolean =
        inUse || nowMs - lastTouchAtMs in 0 until QUIET_MS || alarms.any { it != null && it - nowMs in 0 until BEFORE_ALARM_MS }
}

/** How a new version can be installed without the system's question. */
enum class SilentInstall {
    SHIZUKU,
    /** Android 12 and newer lets an app update itself. */
    ANDROID,
    /** The same, once the user allows this app to install apps. */
    ANDROID_NOT_ALLOWED,
    NONE;

    val isReady: Boolean get() = this == SHIZUKU || this == ANDROID

    companion object {
        fun of(shizukuReady: Boolean, selfUpdates: Boolean, installsAllowed: Boolean): SilentInstall = when {
            shizukuReady -> SHIZUKU
            !selfUpdates -> NONE
            installsAllowed -> ANDROID
            else -> ANDROID_NOT_ALLOWED
        }
    }
}
