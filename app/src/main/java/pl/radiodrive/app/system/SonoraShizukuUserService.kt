package pl.radiodrive.app.system

import androidx.annotation.Keep
import java.io.BufferedReader
import java.io.InputStreamReader
import kotlin.system.exitProcess
import pl.radiodrive.app.BuildConfig
import pl.radiodrive.app.MainActivity

/**
 * Shizuku UserService running with ADB shell (UID 2000) privileges when enabled by the user.
 * Strictly whitelists only OEM background-guard commands, read-only audio hardware diagnostics
 * and installing a new version of this app (the system still checks that it has the same signature).
 */
@Keep
class SonoraShizukuUserService : ISonoraShizukuService.Stub() {

    private val safePkgRegex = Regex("^[a-zA-Z0-9._]{3,128}$")

    override fun applyOemBackgroundGuard(packageName: String?): String {
        val pkg = packageName?.trim().orEmpty()
        if (!safePkgRegex.matches(pkg)) return "ERR:Nieprawidłowa nazwa pakietu"

        val results = mutableListOf<String>()
        val commands = listOf(
            "Doze whitelist" to arrayOf("dumpsys", "deviceidle", "whitelist", "+$pkg"),
            "RUN_IN_BACKGROUND" to arrayOf("cmd", "appops", "set", pkg, "RUN_IN_BACKGROUND", "allow"),
            "RUN_ANY_IN_BACKGROUND" to arrayOf("cmd", "appops", "set", pkg, "RUN_ANY_IN_BACKGROUND", "allow"),
            "START_FOREGROUND" to arrayOf("cmd", "appops", "set", pkg, "START_FOREGROUND", "allow"),
            "WAKE_LOCK" to arrayOf("cmd", "appops", "set", pkg, "WAKE_LOCK", "allow")
        )

        var okCount = 0
        for ((label, cmd) in commands) {
            val code = runShellExitCode(cmd)
            if (code == 0) {
                okCount++
                results.add("✓ $label")
            } else {
                results.add("• $label (kod $code)")
            }
        }
        return "OK:$okCount/${commands.size}\n${results.joinToString("\n")}"
    }

    override fun inspectAudioHardwareDump(): String {
        val btOut = runShellOutput(arrayOf("dumpsys", "bluetooth_manager"), maxLines = 600)
        val afOut = runShellOutput(arrayOf("dumpsys", "media.audio_flinger"), maxLines = 350)
        return "===BT===\n$btOut\n===AF===\n$afOut"
    }

    private var update: Process? = null

    override fun beginUpdate(size: Long, userId: Int, installer: String?, relaunch: Boolean): String {
        val by = installer?.trim().orEmpty()
        if (size <= 0L || userId < 0 || !safePkgRegex.matches(by)) return "Nieprawidłowe dane aktualizacji"
        update?.destroy()
        return runCatching {
            update = ProcessBuilder("sh", "-c", updateScript(size, userId, by, relaunch)).redirectErrorStream(true).start()
            ""
        }.getOrElse { it.message ?: "Nie można uruchomić instalacji" }
    }

    override fun writeUpdate(chunk: ByteArray?): Boolean = runCatching {
        update!!.outputStream.write(chunk!!)
        true
    }.getOrDefault(false)

    override fun finishUpdate(): String = runCatching {
        val proc = update ?: return "Instalacja nie została rozpoczęta"
        proc.outputStream.close()
        proc.inputStream.bufferedReader().use { it.readText() }.trim()
    }.getOrElse { it.message.orEmpty() }

    override fun destroy() {
        exitProcess(0)
    }

    private fun runShellExitCode(cmd: Array<String>): Int {
        return runCatching {
            val proc = ProcessBuilder(*cmd).redirectErrorStream(true).start()
            // Drain the output so the process cannot block on a full pipe; only the exit code matters.
            proc.inputStream.use { input ->
                val buffer = ByteArray(4096)
                while (input.read(buffer) != -1) {
                    // Discard.
                }
            }
            proc.waitFor()
        }.getOrDefault(-1)
    }

    private fun runShellOutput(cmd: Array<String>, maxLines: Int): String {
        return runCatching {
            val proc = ProcessBuilder(*cmd).redirectErrorStream(true).start()
            val sb = StringBuilder()
            BufferedReader(InputStreamReader(proc.inputStream)).use { reader ->
                var lines = 0
                while (lines < maxLines) {
                    val line = reader.readLine() ?: break
                    if (isRelevantAudioLine(line)) {
                        sb.append(line).append('\n')
                        lines++
                    }
                }
            }
            proc.destroy()
            sb.toString()
        }.getOrDefault("")
    }

    private fun isRelevantAudioLine(line: String): Boolean {
        val l = line.lowercase()
        return "codec" in l || "a2dp" in l || "ldac" in l || "aptx" in l ||
            "lhdc" in l || "aac" in l || "sbc" in l || "sample rate" in l ||
            "bits per sample" in l || "bitrate" in l || "output thread" in l ||
            "hal format" in l || "device:" in l || "mcurrentcodec" in l
    }

    internal companion object {
        /** Installs what comes on its input; at the end it writes the system's answer. */
        fun updateScript(size: Long, userId: Int, installer: String, relaunch: Boolean): String {
            val app = BuildConfig.APPLICATION_ID
            val open = "case \"\$out\" in *Success*) am start --user $userId -n $app/${MainActivity::class.java.name} >/dev/null 2>&1;; esac; "
            // The service ends together with the app it updates; the shell does the rest on its own.
            return "trap '' PIPE HUP; out=\$(cmd package install -r --user $userId -i $installer -S $size 2>&1); " +
                (if (relaunch) open else "") + "echo \"\$out\""
        }
    }
}
