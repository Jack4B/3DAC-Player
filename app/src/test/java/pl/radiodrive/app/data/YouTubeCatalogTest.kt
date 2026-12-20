package pl.radiodrive.app.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

class YouTubeCatalogTest {

    @Test
    fun bundledListIsValid() {
        // the file the app ships with and the one it downloads from GitHub's main branch
        val catalog = YouTubeCatalog.parse(File("src/main/assets/youtube_channels.json").readText())!!
        assertTrue(catalog.version >= 1)
        assertTrue(catalog.channels.size >= 5)
        assertTrue(catalog.channels.all { it.title.isNotBlank() && it.imageUrl.startsWith("https://") })
        assertEquals(catalog.channels.size, catalog.channels.map { it.channelId }.distinct().size)
        // the official Kanał Zero Extra, not the look-alike @KanalZeroExtra
        assertTrue(catalog.channels.any { it.channelId == "UCNbQpy2EqkiK0AUdyyr35vA" })
        assertFalse(catalog.channels.any { it.channelId == "UCY1E-KoAGHp8fiNuLl_yOzg" })
    }

    @Test
    fun badEntriesAreSkipped() {
        val json = """{"version":3,"youtubeLogin":true,"channels":[
            {"channelId":"UClhEl4bMD8_escGCCTmRAYg","title":"Kanał Zero","imageUrl":"https://i"},
            {"channelId":"bad","title":"X"},
            {"channelId":"UClhEl4bMD8_escGCCTmRAYg","title":"dup"},
            {"channelId":"UCjm6FscF7zdV37gnxNoF6DQ","title":"Kanał Sportowy","imageUrl":"http://insecure"}]}"""
        val c = YouTubeCatalog.parse(json)!!
        assertEquals(3, c.version)
        assertTrue(c.youtubeLogin)
        assertEquals(listOf("Kanał Zero", "Kanał Sportowy"), c.channels.map { it.title })
        assertEquals("", c.channels[1].imageUrl)
        assertEquals(YouTubeChannels.feedUrlFor("UClhEl4bMD8_escGCCTmRAYg"), c.channels[0].toSubscription().feedUrl)
        assertNull(YouTubeCatalog.parse("not json"))
    }

    @Test
    fun subscriptionsApiPage() {
        val json = """{"nextPageToken":"CDIQAA","items":[
            {"snippet":{"title":"Kanał Zero","resourceId":{"kind":"youtube#channel","channelId":"UClhEl4bMD8_escGCCTmRAYg"},
              "thumbnails":{"default":{"url":"https://d"},"medium":{"url":"https://m"}}}},
            {"snippet":{"title":"bez id","resourceId":{}}}]}"""
        val page = YouTubeApi.parsePage(json)
        assertEquals("CDIQAA", page.nextPageToken)
        assertEquals(listOf(YouTubeChannelRow("UClhEl4bMD8_escGCCTmRAYg", "Kanał Zero", "https://m")), page.rows)
        assertNull(YouTubeApi.parsePage("""{"items":[]}""").nextPageToken)
    }

    @Test
    fun accountStateSurvivesEncoding() {
        val e = ExtrasSettings(ytConnected = true, ytKnownChannels = listOf("UClhEl4bMD8_escGCCTmRAYg"), ytLastCheckMs = 42L)
        val back = ExtrasSettings.decode(e.encode())
        assertTrue(back.ytConnected)
        assertEquals(e.ytKnownChannels, back.ytKnownChannels)
        assertEquals(42L, back.ytLastCheckMs)
        assertFalse(ExtrasSettings.decode("{}").ytConnected)
    }
}
