package pl.radiodrive.app.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import pl.radiodrive.app.data.UpdatePlan.Step

class UpdateSettingsTest {
    private val auto = UpdateSettings(mode = UpdateMode.AUTO)

    @Test
    fun aVersionIsInstalledOnlyWhenAskedForAndPossible() {
        assertEquals(Step.INSTALL, UpdatePlan.next(auto, "3.8.24", canInstall = true))
        assertEquals(Step.NOTIFY, UpdatePlan.next(auto, "3.8.24", canInstall = false))
        assertEquals(Step.NOTIFY, UpdatePlan.next(UpdateSettings(), "3.8.24", canInstall = true))
        assertEquals(Step.NOTHING, UpdatePlan.next(auto, null, canInstall = true))
        assertEquals(Step.NOTHING, UpdatePlan.next(UpdateSettings(mode = UpdateMode.OFF), "3.8.24", canInstall = true))
    }

    @Test
    fun oneVersionIsToldAboutOnceAndDoesNotFailInCircles() {
        val told = auto.copy(notifiedOf = "3.8.24")
        assertEquals(Step.NOTHING, UpdatePlan.next(told, "3.8.24", canInstall = false))
        assertEquals(Step.INSTALL, UpdatePlan.next(told, "3.8.24", canInstall = true))
        assertEquals(Step.NOTHING, UpdatePlan.next(told.copy(failed = "3.8.24"), "3.8.24", canInstall = true))
        assertEquals(Step.INSTALL, UpdatePlan.next(told.copy(failed = "3.8.24"), "3.8.25", canInstall = true))
    }

    @Test
    fun nothingIsInterrupted() {
        val now = 1_000_000_000L
        val minute = 60_000L
        fun busy(inUse: Boolean = false, touched: Long = 0L, vararg alarms: Long?) = UpdatePlan.isBusy(inUse, touched, alarms.toList(), now)
        assertFalse(busy())
        assertTrue(busy(inUse = true))
        assertTrue(busy(touched = now - 10 * minute))
        assertFalse(busy(touched = now - 40 * minute))
        assertTrue(busy(alarms = longArrayOf(now + 5 * minute).toTypedArray()))
        assertFalse(busy(alarms = arrayOf(null, now + 60 * minute)))
    }

    @Test
    fun theOfferLastsUntilClosedOrInstalled() {
        val found = UpdateSettings(found = "3.8.24", notes = "Nowości")
        assertEquals("3.8.24", found.toOffer("3.8.23"))
        assertNull(found.toOffer("3.8.24"))
        assertNull(found.copy(hidden = "3.8.24").toOffer("3.8.23"))
        assertEquals("3.8.25", found.copy(hidden = "3.8.24", found = "3.8.25").toOffer("3.8.23"))
        assertNull(UpdateSettings().toOffer("3.8.23"))
        assertEquals("", found.notesOf("3.8.23"))
        assertEquals("Nowości", found.notesOf("3.8.24"))
    }

    @Test
    fun settingsAreKept() {
        val mine = UpdateSettings(UpdateMode.AUTO, 5L, "3.8.24", "Nowości", "3.8.24", "3.8.23", "3.8.22", "3.8.21")
        assertEquals(mine, ExtrasSettings.decode(ExtrasSettings(updates = mine).encode()).updates)
        assertEquals(UpdateSettings(), ExtrasSettings.decode(null).updates)
        assertEquals(UpdateMode.NOTIFY, UpdateSettings().mode)
    }

    @Test
    fun releaseNotesReadAsPlainText() {
        assertEquals(
            "Nowości\n• „Nowe” dzień po dniu: krócej\n\nPoprawki\n• Lista",
            UpdateSettings.plainNotes("## Nowości\r\n- **„Nowe” dzień po dniu**: krócej\r\n\r\n\r\n\r\n## Poprawki\r\n* `Lista`\r\n")
        )
    }

    @Test
    fun theWayWithoutAQuestion() {
        assertEquals(SilentInstall.SHIZUKU, SilentInstall.of(shizukuReady = true, selfUpdates = false, installsAllowed = false))
        assertEquals(SilentInstall.ANDROID, SilentInstall.of(shizukuReady = false, selfUpdates = true, installsAllowed = true))
        assertEquals(SilentInstall.ANDROID_NOT_ALLOWED, SilentInstall.of(shizukuReady = false, selfUpdates = true, installsAllowed = false))
        assertEquals(SilentInstall.NONE, SilentInstall.of(shizukuReady = false, selfUpdates = false, installsAllowed = true))
    }
}
