package pl.radiodrive.app.audio

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import pl.radiodrive.app.model.OfflineTrack

class GaplessPolicyTest {
    private fun t(no: Int, album: String = "Live", folder: String = "f") =
        OfflineTrack(uriString = "u$no", title = "T$no", artist = "A", album = album, trackNumber = no, folderUriString = folder, folderName = "F")

    @Test
    fun consecutiveSameAlbumIsContinuous() {
        assertTrue(GaplessPolicy.isContinuous(t(3), t(4)))
    }

    @Test
    fun otherCasesAreNot() {
        assertFalse(GaplessPolicy.isContinuous(t(3), t(5)))
        assertFalse(GaplessPolicy.isContinuous(t(3), t(4, album = "Other")))
        assertFalse(GaplessPolicy.isContinuous(t(3), t(4, folder = "g")))
        assertFalse(GaplessPolicy.isContinuous(t(0), t(1)))
        assertFalse(GaplessPolicy.isContinuous(t(3, album = ""), t(4, album = "")))
        assertFalse(GaplessPolicy.isContinuous(t(3), null))
    }
}
