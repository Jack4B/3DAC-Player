package pl.radiodrive.app.audio

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class RadioRecorderTest {
    @Test
    fun extensionsFromContentType() {
        assertEquals("mp3", RadioRecorder.extensionFor("audio/mpeg"))
        assertEquals("aac", RadioRecorder.extensionFor("audio/aacp"))
        assertEquals("ogg", RadioRecorder.extensionFor("application/ogg"))
        assertEquals("mp3", RadioRecorder.extensionFor(null))
    }

    @Test
    fun fileNameIsSafe() {
        val name = RadioRecorder.recordingFileName("Radio 357 / Live: \"Nocą\"", 0L, "mp3")
        assertTrue(name, name.startsWith("Radio 357 Live Nocą 19"))
        assertTrue(name.endsWith(".mp3"))
        assertTrue(!name.contains('/') && !name.contains(':') && !name.contains('"'))
    }
}
