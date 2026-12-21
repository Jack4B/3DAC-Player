package pl.radiodrive.app.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class SyncDismissedTest {
    @Test
    fun skippedEpisodesTravelBetweenPhones() {
        val local = SyncSnapshot(dismissed = setOf("a", "b"))
        val remote = SyncSnapshot(dismissed = setOf("b", "c"))
        val r = ProgressSync.merge(local, remote, nowMs = 1L, device = "Telefon")
        assertEquals(setOf("a", "b", "c"), r.merged.dismissed)
        assertEquals(setOf("c"), r.changes.newDismissed)
        assertTrue(ProgressSync.summary(r.changes).contains("pominięte odcinki: 1"))
        // the file keeps them, and an old file without the field still reads
        assertEquals(r.merged.dismissed, ProgressSync.decode(ProgressSync.encode(r.merged)).dismissed)
        assertTrue(ProgressSync.decode("""{"app":"3DAC Player","v":1}""").dismissed.isEmpty())
    }

    @Test
    fun backupKeepsEverythingButDeviceBoundAndSecrets() {
        // new 3.4–3.6 data lives in the same preferences the backup exports whole
        assertTrue("recent_plays_v1" !in BackupCodec.DEVICE_BOUND_KEYS)
        assertTrue("extras_v1" !in AppPreferencesRepository.BACKUP_EXCLUDED_KEYS)
    }
}
