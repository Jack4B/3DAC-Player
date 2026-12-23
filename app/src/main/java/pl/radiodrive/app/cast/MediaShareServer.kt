package pl.radiodrive.app.cast

import android.content.Context
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.net.Uri
import java.io.BufferedInputStream
import java.io.BufferedOutputStream
import java.io.IOException
import java.io.InputStream
import java.net.Inet4Address
import java.net.ServerSocket
import java.net.Socket
import java.net.SocketException
import java.security.SecureRandom
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.ExecutorService
import java.util.concurrent.Executors
import pl.radiodrive.app.util.quietly

/**
 * A tiny HTTP server on the phone's Wi‑Fi address, so a TV or speaker can fetch a file from the
 * library (Chromecast and DLNA devices only take urls). Only files registered for the current
 * playback are served, each under an unguessable random path; Range requests allow seeking.
 */
class MediaShareServer(context: Context) {
    private val appContext = context.applicationContext
    private val shared = ConcurrentHashMap<String, Shared>()
    private var server: ServerSocket? = null
    private var pool: ExecutorService? = null

    private data class Shared(val uri: Uri, val mime: String)

    /** Returns the url the device should load, or null when there is no Wi‑Fi address. */
    @Synchronized
    fun share(uri: Uri, mime: String): String? {
        val ip = wifiAddress(appContext) ?: return null
        val socket = server ?: ServerSocket(0).also { s ->
            server = s
            val executor = Executors.newCachedThreadPool()
            pool = executor
            executor.execute { acceptLoop(s, executor) }
        }
        val token = newToken()
        shared[token] = Shared(uri, mime)
        val ext = RANGE_EXT[mime] ?: "bin"
        return "http://$ip:${socket.localPort}/m/$token.$ext"
    }

    @Synchronized
    fun stop() {
        shared.clear()
        quietly { server?.close() }
        server = null
        pool?.shutdownNow()
        pool = null
    }

    private fun acceptLoop(s: ServerSocket, executor: ExecutorService) {
        while (!s.isClosed) {
            val client = try { s.accept() } catch (e: SocketException) { break } catch (e: IOException) { continue }
            // a device that hangs up or stays silent ends only its own request
            runCatching { executor.execute { quietly { handle(client) } } }.onFailure { quietly { client.close() } }
        }
    }

    private fun handle(client: Socket) {
        client.use { sock ->
            sock.soTimeout = 30_000
            val input = BufferedInputStream(sock.getInputStream())
            val out = BufferedOutputStream(sock.getOutputStream(), 64 * 1024)
            val requestLine = readLine(input) ?: return
            val headers = mutableMapOf<String, String>()
            while (true) {
                val line = readLine(input) ?: break
                if (line.isEmpty()) break
                val i = line.indexOf(':')
                if (i > 0) headers[line.substring(0, i).trim().lowercase()] = line.substring(i + 1).trim()
            }
            val parts = requestLine.split(' ')
            val method = parts.getOrNull(0).orEmpty()
            val token = parts.getOrNull(1).orEmpty().removePrefix("/m/").substringBefore('.').substringBefore('?')
            val item = shared[token]
            if (item == null || (method != "GET" && method != "HEAD")) {
                out.write(statusOnly(404, "Not Found").toByteArray())
                out.flush()
                return
            }
            val length = contentLength(item.uri)
            val range = parseRange(headers["range"], length)
            if (range == INVALID) {
                out.write(("HTTP/1.1 416 Range Not Satisfiable\r\nContent-Range: bytes */$length\r\nContent-Length: 0\r\nConnection: close\r\n\r\n").toByteArray())
                out.flush()
                return
            }
            val head = buildString {
                if (range != null) append("HTTP/1.1 206 Partial Content\r\n") else append("HTTP/1.1 200 OK\r\n")
                append("Content-Type: ").append(item.mime).append("\r\n")
                append("Accept-Ranges: bytes\r\n")
                if (range != null) {
                    append("Content-Range: bytes ${range.first}-${range.last}/$length\r\n")
                    append("Content-Length: ${range.last - range.first + 1}\r\n")
                } else if (length >= 0) {
                    append("Content-Length: $length\r\n")
                }
                // DLNA renderers want to know they may seek in the file.
                append("transferMode.dlna.org: Streaming\r\n")
                append("contentFeatures.dlna.org: DLNA.ORG_OP=01;DLNA.ORG_FLAGS=01700000000000000000000000000000\r\n")
                append("Connection: close\r\n\r\n")
            }
            out.write(head.toByteArray())
            if (method == "HEAD") {
                out.flush()
                return
            }
            val stream: InputStream = appContext.contentResolver.openInputStream(item.uri) ?: return
            stream.use { src ->
                val start = range?.first ?: 0L
                var skipped = 0L
                while (skipped < start) {
                    val n = src.skip(start - skipped)
                    if (n <= 0) break
                    skipped += n
                }
                var remaining = if (range != null) range.last - range.first + 1 else Long.MAX_VALUE
                val buf = ByteArray(64 * 1024)
                try {
                    while (remaining > 0) {
                        val n = src.read(buf, 0, minOf(buf.size.toLong(), remaining).toInt())
                        if (n < 0) break
                        out.write(buf, 0, n)
                        remaining -= n
                    }
                    out.flush()
                } catch (e: IOException) {
                    // The device closed the connection (seek or stop): normal.
                }
            }
        }
    }

    private fun contentLength(uri: Uri): Long = runCatching {
        appContext.contentResolver.openAssetFileDescriptor(uri, "r")?.use { it.length }
    }.getOrNull() ?: -1L

    private fun readLine(input: InputStream): String? {
        val sb = StringBuilder()
        while (true) {
            val c = input.read()
            if (c < 0) return if (sb.isEmpty()) null else sb.toString()
            if (c == '\n'.code) return sb.toString().trimEnd('\r')
            if (sb.length > 8192) return null
            sb.append(c.toChar())
        }
    }

    private fun statusOnly(code: Int, text: String) = "HTTP/1.1 $code $text\r\nContent-Length: 0\r\nConnection: close\r\n\r\n"

    companion object {
        /** Marker for an unsatisfiable range. */
        val INVALID = LongRange(-1, -2)

        private val RANGE_EXT = mapOf(
            "audio/mpeg" to "mp3", "audio/flac" to "flac", "audio/mp4" to "m4a", "audio/aac" to "aac",
            "audio/ogg" to "ogg", "audio/wav" to "wav"
        )

        private val random = SecureRandom()

        fun newToken(): String = ByteArray(16).also { random.nextBytes(it) }.joinToString("") { "%02x".format(it) }

        /**
         * "bytes=100-", "bytes=100-199" or "bytes=-500" against a file of [length] bytes (-1 = unknown).
         * null = no range (send everything), [INVALID] = cannot be satisfied.
         */
        fun parseRange(header: String?, length: Long): LongRange? {
            if (header.isNullOrBlank()) return null
            val spec = header.trim()
            if (!spec.startsWith("bytes=")) return null
            val first = spec.removePrefix("bytes=").substringBefore(',').trim()
            val dash = first.indexOf('-')
            if (dash < 0) return null
            val a = first.substring(0, dash).trim()
            val b = first.substring(dash + 1).trim()
            if (length < 0) {
                // Unknown size: only an open range from a start can be served.
                val s = a.toLongOrNull() ?: return null
                return if (b.isEmpty() && s == 0L) null else if (b.isEmpty()) LongRange(s, Long.MAX_VALUE - 1) else LongRange(s, b.toLongOrNull() ?: return null)
            }
            if (a.isEmpty()) {
                val suffix = b.toLongOrNull() ?: return INVALID
                if (suffix <= 0) return INVALID
                return LongRange((length - suffix).coerceAtLeast(0), length - 1)
            }
            val start = a.toLongOrNull() ?: return INVALID
            if (start >= length) return INVALID
            val end = if (b.isEmpty()) length - 1 else (b.toLongOrNull() ?: return INVALID).coerceAtMost(length - 1)
            if (end < start) return INVALID
            return LongRange(start, end)
        }

        /** IPv4 address of the Wi‑Fi (or Ethernet) network, where TVs and speakers live. */
        fun wifiAddress(context: Context): String? {
            val cm = context.getSystemService(ConnectivityManager::class.java) ?: return null
            val networks = listOfNotNull(cm.activeNetwork) + cm.allNetworksCompat()
            for (n in networks.distinct()) {
                val caps = cm.getNetworkCapabilities(n) ?: continue
                if (!caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) && !caps.hasTransport(NetworkCapabilities.TRANSPORT_ETHERNET)) continue
                val addr = cm.getLinkProperties(n)?.linkAddresses?.map { it.address }?.firstOrNull { it is Inet4Address && !it.isLoopbackAddress }
                if (addr != null) return addr.hostAddress
            }
            return null
        }

        @Suppress("DEPRECATION")
        private fun ConnectivityManager.allNetworksCompat() = runCatching { allNetworks.toList() }.getOrDefault(emptyList())
    }
}
