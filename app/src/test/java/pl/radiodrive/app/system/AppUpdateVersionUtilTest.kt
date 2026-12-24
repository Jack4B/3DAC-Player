package pl.radiodrive.app.system

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class AppUpdateVersionUtilTest {

    @Test
    fun parseSemVerHandlesPrefixesAndShortForms() {
        assertEquals(Triple(2, 2, 0), AppUpdateVersionUtil.parseSemVer("v2.2.0"))
        assertEquals(Triple(2, 10, 4), AppUpdateVersionUtil.parseSemVer("V2.10.4-rc1"))
        assertEquals(Triple(3, 1, 0), AppUpdateVersionUtil.parseSemVer("3.1"))
        assertNull(AppUpdateVersionUtil.parseSemVer("invalid"))
    }

    @Test
    fun isNewerVersionDetectsUpgradesAndRejectsEqualOrOlder() {
        assertTrue(AppUpdateVersionUtil.isNewerVersion("v2.2.0", "2.1.0"))
        assertTrue(AppUpdateVersionUtil.isNewerVersion("v2.10.0", "2.2.0"))
        assertTrue(AppUpdateVersionUtil.isNewerVersion("v3.0.0", "2.9.9"))
        assertFalse(AppUpdateVersionUtil.isNewerVersion("v2.2.0", "2.2.0"))
        assertFalse(AppUpdateVersionUtil.isNewerVersion("v2.1.0", "2.2.0"))
    }

    @Test
    fun parseReleaseJsonSelects3DacApkAssetCleanly() {
        val sampleJson = """
            {
              "tag_name": "v2.3.0",
              "name": "3DAC Player v2.3.0",
              "body": "Nowe funkcje audio i poprawki.",
              "html_url": "https://github.com/Jack4B/3DAC-Player/releases/tag/v2.3.0",
              "published_at": "2026-12-18T10:00:00Z",
              "assets": [
                {
                  "name": "checksums.txt",
                  "browser_download_url": "https://github.com/Jack4B/3DAC-Player/releases/download/v2.3.0/checksums.txt",
                  "size": 128
                },
                {
                  "name": "3DAC Player.apk",
                  "browser_download_url": "https://github.com/Jack4B/3DAC-Player/releases/download/v2.3.0/3DAC.Player.apk",
                  "size": 24500000
                }
              ]
            }
        """.trimIndent()

        val release = AppUpdateVersionUtil.parseReleaseJson(sampleJson)
        assertNotNull(release)
        assertEquals("v2.3.0", release!!.tagName)
        assertEquals("2.3.0", release.versionName)
        assertEquals("3DAC Player.apk", release.apkName)
        assertEquals(24500000L, release.apkSizeBytes)
        assertTrue(release.apkDownloadUrl.startsWith("https://"))
    }

    @Test
    fun theChecksumOfTheChosenApkIsRead() {
        fun release(digest: String) = AppUpdateVersionUtil.parseReleaseJson(
            """{"tag_name":"v3.8.24","assets":[
                {"name":"inne.apk","browser_download_url":"https://x.pl/inne.apk","size":1,"digest":"sha256:ff"},
                {"name":"3DAC.Player.apk","browser_download_url":"https://x.pl/3DAC.Player.apk","size":2$digest}]}"""
        )!!.apkSha256
        assertEquals("ab12", release(""","digest":"sha256:AB12""""))
        assertEquals("", release(""))
        assertEquals("", release(""","digest":"md5:ab12""""))
    }
}
