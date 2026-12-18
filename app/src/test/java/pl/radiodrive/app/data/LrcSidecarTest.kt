package pl.radiodrive.app.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class LrcSidecarTest {

    @Test
    fun siblingBaseIdStripsOnlyTheFileExtension() {
        assertEquals("primary:Music/Album/01 Song", LrcSidecar.siblingBaseId("primary:Music/Album/01 Song.flac"))
        assertEquals("primary:Music/My.Band/Track", LrcSidecar.siblingBaseId("primary:Music/My.Band/Track.mp3"))
        assertNull(LrcSidecar.siblingBaseId("primary:Music/Album/README"))
        assertNull(LrcSidecar.siblingBaseId("primary:Music/.hidden"))
    }

    @Test
    fun decodeHandlesUtf8BomAndWindows1250() {
        val utf8 = byteArrayOf(0xEF.toByte(), 0xBB.toByte(), 0xBF.toByte()) + "Zażółć".toByteArray(Charsets.UTF_8)
        assertEquals("Zażółć", LrcSidecar.decode(utf8))
        val cp1250 = "Gęślą jaźń".toByteArray(charset("windows-1250"))
        assertEquals("Gęślą jaźń", LrcSidecar.decode(cp1250))
    }

    @Test
    fun syncedLrcBecomesSyncedResultAndPlainTextKeepsLyrics() {
        val synced = LrcSidecar.toResult("[ar:Artist]\n[00:01.00]Pierwsza\n[00:05.50]Druga", "T", "A", "")
        assertEquals(2, synced!!.syncedLines.size)
        assertEquals("Plik .lrc z folderu", synced.sourceLabel)

        val plain = LrcSidecar.toResult("[ti:Tytuł]\nLinia 1\nLinia 2", "T", "A", "")
        assertTrue(plain!!.syncedLines.isEmpty())
        assertEquals("Linia 1\nLinia 2", plain.plainLyrics)

        assertNull(LrcSidecar.toResult("   ", "T", "A", ""))
    }
}
