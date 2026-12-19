package pl.radiodrive.app.cast

import org.w3c.dom.Element
import java.io.ByteArrayInputStream
import java.net.DatagramPacket
import java.net.DatagramSocket
import java.net.HttpURLConnection
import java.net.InetAddress
import java.net.SocketTimeoutException
import java.net.URL
import javax.xml.parsers.DocumentBuilderFactory
import pl.radiodrive.app.util.quietly

/** A DLNA / UPnP media renderer (smart TV, AV receiver, network speaker). */
data class DlnaRenderer(
    val id: String,
    val name: String,
    val avTransportUrl: String,
    val renderingControlUrl: String = ""
)

/** UPnP AVTransport control without any library: SSDP discovery, device description, SOAP actions. */
object Dlna {
    private const val SSDP_ADDR = "239.255.255.250"
    private const val SSDP_PORT = 1900
    const val AV_TRANSPORT = "urn:schemas-upnp-org:service:AVTransport:1"
    const val RENDERING_CONTROL = "urn:schemas-upnp-org:service:RenderingControl:1"

    fun searchRequest(mx: Int = 2): String =
        "M-SEARCH * HTTP/1.1\r\n" +
            "HOST: $SSDP_ADDR:$SSDP_PORT\r\n" +
            "MAN: \"ssdp:discover\"\r\n" +
            "MX: $mx\r\n" +
            "ST: urn:schemas-upnp-org:device:MediaRenderer:1\r\n" +
            "USER-AGENT: Android UPnP/1.1 3DACPlayer/3\r\n\r\n"

    /** LOCATION header of an SSDP reply (case-insensitive), or null. */
    fun parseLocation(response: String): String? =
        response.lineSequence()
            .map { it.trim() }
            .firstOrNull { it.startsWith("location:", ignoreCase = true) }
            ?.substringAfter(':')?.trim()
            ?.takeIf { it.startsWith("http://") }

    /** Reads the device description: name and control urls, resolved against the description url. */
    fun parseDescription(xml: ByteArray, location: String): DlnaRenderer? = runCatching {
        val factory = DocumentBuilderFactory.newInstance().apply {
            isNamespaceAware = false
            isExpandEntityReferences = false
            quietly { setFeature("http://apache.org/xml/features/disallow-doctype-decl", true) }
        }
        val doc = factory.newDocumentBuilder().parse(ByteArrayInputStream(xml))
        val base = doc.getElementsByTagName("URLBase").item(0)?.textContent?.trim()?.takeIf { it.startsWith("http") } ?: location
        val device = doc.getElementsByTagName("device").item(0) as? Element ?: return null
        val name = text(device, "friendlyName").ifBlank { "Urządzenie DLNA" }
        val udn = text(device, "UDN").ifBlank { location }
        var av = ""
        var rc = ""
        val services = doc.getElementsByTagName("service")
        for (i in 0 until services.length) {
            val s = services.item(i) as? Element ?: continue
            val type = text(s, "serviceType")
            val control = text(s, "controlURL")
            if (control.isBlank()) continue
            val url = URL(URL(base), control).toString()
            if (type.startsWith("urn:schemas-upnp-org:service:AVTransport:")) av = url
            if (type.startsWith("urn:schemas-upnp-org:service:RenderingControl:")) rc = url
        }
        if (av.isBlank()) null else DlnaRenderer(udn, name, av, rc)
    }.getOrNull()

    private fun text(parent: Element, tag: String): String =
        parent.getElementsByTagName(tag).item(0)?.textContent?.trim().orEmpty()

    fun escapeXml(s: String): String = buildString(s.length) {
        for (c in s) when (c) {
            '&' -> append("&amp;")
            '<' -> append("&lt;")
            '>' -> append("&gt;")
            '"' -> append("&quot;")
            '\'' -> append("&apos;")
            else -> append(c)
        }
    }

    /** DIDL-Lite metadata so the TV shows the title instead of a file name. */
    fun didl(media: RemoteMedia, url: String): String {
        val cls = if (media.isLive) "object.item.audioItem.audioBroadcast" else "object.item.audioItem.musicTrack"
        return "<DIDL-Lite xmlns=\"urn:schemas-upnp-org:metadata-1-0/DIDL-Lite/\" xmlns:dc=\"http://purl.org/dc/elements/1.1/\" " +
            "xmlns:upnp=\"urn:schemas-upnp-org:metadata-1-0/upnp/\">" +
            "<item id=\"0\" parentID=\"-1\" restricted=\"1\">" +
            "<dc:title>${escapeXml(media.title)}</dc:title>" +
            (if (media.subtitle.isNotBlank()) "<upnp:artist>${escapeXml(media.subtitle)}</upnp:artist>" else "") +
            (if (media.artworkUrl.isNotBlank()) "<upnp:albumArtURI>${escapeXml(media.artworkUrl)}</upnp:albumArtURI>" else "") +
            "<upnp:class>$cls</upnp:class>" +
            "<res protocolInfo=\"http-get:*:${media.mimeType}:*\">${escapeXml(url)}</res>" +
            "</item></DIDL-Lite>"
    }

    fun envelope(service: String, action: String, args: List<Pair<String, String>>): String =
        "<?xml version=\"1.0\" encoding=\"utf-8\"?>" +
            "<s:Envelope xmlns:s=\"http://schemas.xmlsoap.org/soap/envelope/\" s:encodingStyle=\"http://schemas.xmlsoap.org/soap/encoding/\">" +
            "<s:Body><u:$action xmlns:u=\"$service\">" +
            args.joinToString("") { (k, v) -> "<$k>${escapeXml(v)}</$k>" } +
            "</u:$action></s:Body></s:Envelope>"

    /** "H:MM:SS" as AVTransport Seek expects. */
    fun relTime(ms: Long): String {
        val total = (ms / 1000).coerceAtLeast(0)
        return "%d:%02d:%02d".format(total / 3600, (total / 60) % 60, total % 60)
    }

    // ---------- network ----------

    /** Looks for renderers for [timeoutMs]. Needs a Wi‑Fi multicast lock held by the caller. */
    fun discover(timeoutMs: Int = 3_000): List<DlnaRenderer> {
        val locations = linkedSetOf<String>()
        DatagramSocket().use { socket ->
            socket.soTimeout = 400
            val req = searchRequest().toByteArray()
            val group = InetAddress.getByName(SSDP_ADDR)
            repeat(2) { socket.send(DatagramPacket(req, req.size, group, SSDP_PORT)) }
            val end = System.currentTimeMillis() + timeoutMs
            val buf = ByteArray(4096)
            while (System.currentTimeMillis() < end) {
                val packet = DatagramPacket(buf, buf.size)
                try {
                    socket.receive(packet)
                } catch (e: SocketTimeoutException) {
                    continue
                }
                parseLocation(String(packet.data, 0, packet.length, Charsets.UTF_8))?.let { locations += it }
            }
        }
        return locations.mapNotNull { loc ->
            runCatching {
                val conn = (URL(loc).openConnection() as HttpURLConnection).apply { connectTimeout = 2_000; readTimeout = 3_000 }
                try {
                    if (conn.responseCode != 200) null else parseDescription(conn.inputStream.use { it.readBytes() }, loc)
                } finally {
                    conn.disconnect()
                }
            }.getOrNull()
        }.distinctBy { it.id }
    }

    fun soap(controlUrl: String, service: String, action: String, args: List<Pair<String, String>>): String {
        val body = envelope(service, action, args).toByteArray()
        val conn = (URL(controlUrl).openConnection() as HttpURLConnection).apply {
            connectTimeout = 3_000
            readTimeout = 6_000
            requestMethod = "POST"
            doOutput = true
            setRequestProperty("Content-Type", "text/xml; charset=\"utf-8\"")
            setRequestProperty("SOAPAction", "\"$service#$action\"")
        }
        try {
            conn.outputStream.use { it.write(body) }
            val code = conn.responseCode
            val text = (if (code in 200..299) conn.inputStream else conn.errorStream)?.use { String(it.readBytes()) }.orEmpty()
            if (code !in 200..299) throw IllegalStateException("$action: HTTP $code")
            return text
        } finally {
            conn.disconnect()
        }
    }

    fun play(r: DlnaRenderer, media: RemoteMedia, url: String) {
        quietly { soap(r.avTransportUrl, AV_TRANSPORT, "Stop", listOf("InstanceID" to "0")) }
        soap(r.avTransportUrl, AV_TRANSPORT, "SetAVTransportURI", listOf("InstanceID" to "0", "CurrentURI" to url, "CurrentURIMetaData" to didl(media, url)))
        soap(r.avTransportUrl, AV_TRANSPORT, "Play", listOf("InstanceID" to "0", "Speed" to "1"))
        if (media.startPositionMs > 2_000 && !media.isLive) {
            // Some renderers refuse to seek until playback really started.
            Thread.sleep(1_500)
            quietly { seek(r, media.startPositionMs) }
        }
    }

    fun pause(r: DlnaRenderer) { soap(r.avTransportUrl, AV_TRANSPORT, "Pause", listOf("InstanceID" to "0")) }
    fun resume(r: DlnaRenderer) { soap(r.avTransportUrl, AV_TRANSPORT, "Play", listOf("InstanceID" to "0", "Speed" to "1")) }
    fun stop(r: DlnaRenderer) { soap(r.avTransportUrl, AV_TRANSPORT, "Stop", listOf("InstanceID" to "0")) }
    fun seek(r: DlnaRenderer, ms: Long) {
        soap(r.avTransportUrl, AV_TRANSPORT, "Seek", listOf("InstanceID" to "0", "Unit" to "REL_TIME", "Target" to relTime(ms)))
    }

    fun volume(r: DlnaRenderer): Int? {
        if (r.renderingControlUrl.isBlank()) return null
        val xml = soap(r.renderingControlUrl, RENDERING_CONTROL, "GetVolume", listOf("InstanceID" to "0", "Channel" to "Master"))
        return Regex("<CurrentVolume>(\\d+)</CurrentVolume>").find(xml)?.groupValues?.get(1)?.toIntOrNull()
    }

    fun setVolume(r: DlnaRenderer, volume: Int) {
        if (r.renderingControlUrl.isBlank()) return
        soap(r.renderingControlUrl, RENDERING_CONTROL, "SetVolume", listOf("InstanceID" to "0", "Channel" to "Master", "DesiredVolume" to volume.coerceIn(0, 100).toString()))
    }
}
