package pl.radiodrive.app.cast

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import pl.radiodrive.app.audio.ServicePlaybackSnapshot
import pl.radiodrive.app.model.Audiobook
import pl.radiodrive.app.model.AudiobookChapter
import pl.radiodrive.app.model.OfflineTrack
import pl.radiodrive.app.model.PlaybackSource
import pl.radiodrive.app.model.RadioStation

class RemotePlaybackTest {

    @Test
    fun rangeHeaders() {
        assertNull(MediaShareServer.parseRange(null, 1000))
        assertEquals(0L..999L, MediaShareServer.parseRange("bytes=0-", 1000))
        assertEquals(100L..199L, MediaShareServer.parseRange("bytes=100-199", 1000))
        assertEquals(900L..999L, MediaShareServer.parseRange("bytes=-100", 1000))
        assertEquals(500L..999L, MediaShareServer.parseRange("bytes=500-5000", 1000))
        assertEquals(MediaShareServer.INVALID, MediaShareServer.parseRange("bytes=1000-", 1000))
        assertEquals(MediaShareServer.INVALID, MediaShareServer.parseRange("bytes=20-10", 1000))
        assertNull(MediaShareServer.parseRange("items=0-1", 1000))
        // Unknown size: from the start = everything, otherwise an open range.
        assertNull(MediaShareServer.parseRange("bytes=0-", -1))
        assertEquals(10L, MediaShareServer.parseRange("bytes=10-", -1)!!.first)
        assertEquals(32, MediaShareServer.newToken().length)
    }

    @Test
    fun ssdpAndDescription() {
        val reply = "HTTP/1.1 200 OK\r\nCACHE-CONTROL: max-age=1800\r\nLocation: http://192.168.1.20:52235/dmr.xml\r\nST: urn:schemas-upnp-org:device:MediaRenderer:1\r\n\r\n"
        assertEquals("http://192.168.1.20:52235/dmr.xml", Dlna.parseLocation(reply))
        assertNull(Dlna.parseLocation("HTTP/1.1 200 OK\r\n\r\n"))
        assertTrue(Dlna.searchRequest().startsWith("M-SEARCH * HTTP/1.1\r\n"))

        val xml = """<?xml version="1.0"?>
<root xmlns="urn:schemas-upnp-org:device-1-0">
  <device>
    <deviceType>urn:schemas-upnp-org:device:MediaRenderer:1</deviceType>
    <friendlyName>[TV] Salon</friendlyName>
    <UDN>uuid:1234</UDN>
    <serviceList>
      <service><serviceType>urn:schemas-upnp-org:service:RenderingControl:1</serviceType><controlURL>/upnp/control/RenderingControl1</controlURL></service>
      <service><serviceType>urn:schemas-upnp-org:service:AVTransport:1</serviceType><controlURL>upnp/control/AVTransport1</controlURL></service>
    </serviceList>
  </device>
</root>"""
        val r = Dlna.parseDescription(xml.toByteArray(), "http://192.168.1.20:52235/dmr/desc.xml")!!
        assertEquals("[TV] Salon", r.name)
        assertEquals("uuid:1234", r.id)
        assertEquals("http://192.168.1.20:52235/dmr/upnp/control/AVTransport1", r.avTransportUrl)
        assertEquals("http://192.168.1.20:52235/upnp/control/RenderingControl1", r.renderingControlUrl)
        assertNull(Dlna.parseDescription("<root><device><friendlyName>X</friendlyName></device></root>".toByteArray(), "http://a/b"))
    }

    @Test
    fun soapAndMetadataAreEscaped() {
        val media = RemoteMedia("http://x/a.mp3", "Rock & <Roll>", "AC/DC \"live\"", "audio/mpeg")
        val didl = Dlna.didl(media, "http://x/a.mp3?a=1&b=2")
        assertTrue(didl.contains("Rock &amp; &lt;Roll&gt;"))
        assertTrue(didl.contains("http://x/a.mp3?a=1&amp;b=2"))
        assertTrue(didl.contains("http-get:*:audio/mpeg:*"))
        val env = Dlna.envelope(Dlna.AV_TRANSPORT, "SetAVTransportURI", listOf("InstanceID" to "0", "CurrentURIMetaData" to didl))
        // The DIDL document travels escaped once more inside the SOAP body.
        assertTrue(env.contains("&lt;DIDL-Lite"))
        assertTrue(env.contains("<u:SetAVTransportURI xmlns:u=\"urn:schemas-upnp-org:service:AVTransport:1\">"))
        assertEquals("1:02:03", Dlna.relTime(3_723_400))
        assertEquals("0:00:00", Dlna.relTime(-5))
    }

    @Test
    fun mediaFromWhatPlaysNow() {
        val station = RadioStation("357", "357", "Radio 357", "https://stream.radio357.pl/", subtitle = "Radio", faviconUrl = "https://a/f.png")
        val radio = RemoteMedia.fromSnapshot(ServicePlaybackSnapshot(activeSource = PlaybackSource.RADIO, currentStation = station, liveTitle = "Utwór"))!!
        assertTrue(radio.isLive)
        assertTrue(!radio.isLocal)
        assertEquals("Utwór", radio.subtitle)

        val track = OfflineTrack("content://media/1", "Tytuł", "Artysta", folderUriString = "f", folderName = "F", fileName = "a.flac")
        val local = RemoteMedia.fromSnapshot(ServicePlaybackSnapshot(activeSource = PlaybackSource.OFFLINE, currentTrack = track, positionMs = 42_000))!!
        assertTrue(local.isLocal)
        assertEquals("audio/flac", local.mimeType)
        assertEquals(42_000L, local.startPositionMs)

        val ch = AudiobookChapter("content://b/book.m4b#chapter=60000-120000", "b", "Rozdział 2", 1, 60_000)
        val book = Audiobook("b", "Lalka", "Prus", "r", "R", chapters = listOf(ch))
        val bookMedia = RemoteMedia.fromSnapshot(ServicePlaybackSnapshot(activeSource = PlaybackSource.AUDIOBOOK, currentAudiobook = book, positionMs = 5_000))
        assertNotNull(bookMedia)
        assertEquals("audio/mp4", bookMedia!!.mimeType)
        assertEquals(ch.fileUri, bookMedia.uri)
        assertEquals((ch.clipRange?.first ?: 0L) + 5_000L, bookMedia.startPositionMs)

        assertNull(RemoteMedia.fromSnapshot(ServicePlaybackSnapshot(activeSource = PlaybackSource.OFFLINE)))
        assertEquals("application/x-mpegURL", RemoteMedia.mimeFor("https://x/live.m3u8?t=1", live = true))
        assertEquals("audio/aac", RemoteMedia.mimeFor("https://x/stream.aac", live = true))
    }
}
