package pl.radiodrive.app.system

import java.io.File
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

/** The installation through Shizuku, run in a shell where "cmd" and "am" only write down what they were asked for. */
class UpdateScriptTest {
    @get:Rule
    val folder = TemporaryFolder()

    private val apk = ByteArray(700_000) { (it % 251).toByte() }
    private val received by lazy { File(folder.root, "received") }
    private val asked by lazy { File(folder.root, "asked") }
    private val opened by lazy { File(folder.root, "opened") }

    private fun tool(name: String, body: String) = File(folder.root, name).apply {
        writeText("#!/bin/sh\n$body\n")
        setExecutable(true)
    }

    private fun install(answer: String, relaunch: Boolean): String {
        tool("cmd", "echo \"\$@\" > '$asked'; cat > '$received'; echo '$answer'")
        tool("am", "echo \"\$@\" > '$opened'")
        val script = SonoraShizukuUserService.updateScript(apk.size.toLong(), 0, "com.android.vending", relaunch)
        val process = ProcessBuilder("sh", "-c", script).redirectErrorStream(true)
            .apply { environment()["PATH"] = "${folder.root}:${environment()["PATH"]}" }.start()
        process.outputStream.use { it.write(apk) }
        return process.inputStream.bufferedReader().readText().trim()
    }

    @Test
    fun theWholeFileGoesToTheSystemAndTheAppOpensAgain() {
        assertEquals("Success", install("Success", relaunch = true))
        assertArrayEquals(apk, received.readBytes())
        assertEquals("package install -r --user 0 -i com.android.vending -S 700000", asked.readText().trim())
        assertEquals("start --user 0 -n pl.radiodrive.app/pl.radiodrive.app.MainActivity", opened.readText().trim())
    }

    @Test
    fun inTheBackgroundNothingOpens() {
        assertEquals("Success", install("Success", relaunch = false))
        assertFalse(opened.exists())
    }

    @Test
    fun aRefusalComesBackAsItIs() {
        val refusal = "Failure [INSTALL_FAILED_UPDATE_INCOMPATIBLE]"
        assertEquals(refusal, install(refusal, relaunch = true))
        assertFalse(opened.exists())
    }
}
