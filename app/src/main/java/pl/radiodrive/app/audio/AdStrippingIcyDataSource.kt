package pl.radiodrive.app.audio

import android.net.Uri
import android.os.SystemClock
import androidx.annotation.OptIn
import androidx.core.net.toUri
import androidx.media3.common.C
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.BaseDataSource
import androidx.media3.datasource.DataSource
import androidx.media3.datasource.DataSpec
import java.io.EOFException
import java.io.IOException
import java.io.InputStream
import java.net.HttpURLConnection
import java.net.URL
import pl.radiodrive.app.util.AppHttp

interface IcyStreamEventListener {
    fun onPreRollSkipState(isSkipping: Boolean, reason: String?, estimatedDurationMs: Long?)
    fun onIcyMetadataReceived(rawMetadata: String, streamTitle: String?)
}

/**
 * Custom Media3 HTTP DataSource that parses Shoutcast/Icecast ICY frames inline.
 *
 * Key anti-ad behavior:
 * - Requests `Icy-MetaData: 1` from the radio server.
 * - On connection start, inspects the very first ICY metadata block BEFORE handing any bytes
 *   to ExoPlayer. If the server is injecting a pre-roll ad (e.g. Revma Radio 357 `StreamTitle='AD';`
 *   or RMF `adw_ad='true';insertionType='preroll'`), it drains and discards the pre-roll audio
 *   bytes at full network speed (typically 4-6s on Revma instead of playing a 30s ad!),
 *   re-syncs to the next ADTS/MPEG audio frame boundary, and delivers only clean live broadcast.
 * - During playback, strips ICY metadata bytes cleanly and forwards raw metadata blocks
 *   (including Adswizz `adw_ad` tags) to the service for instant mid-roll ad switching.
 */
@OptIn(UnstableApi::class)
class AdStrippingIcyDataSource(
    private val stripPreRoll: () -> Boolean,
    private val listener: IcyStreamEventListener
) : BaseDataSource(/* isNetwork = */ true) {

    class Factory(
        private val stripPreRoll: () -> Boolean,
        private val listener: IcyStreamEventListener
    ) : DataSource.Factory {
        override fun createDataSource(): DataSource = AdStrippingIcyDataSource(stripPreRoll, listener)
    }

    private var connection: HttpURLConnection? = null
    private var inputStream: InputStream? = null
    private var currentUri: Uri? = null
    private var responseHeaders: Map<String, List<String>> = emptyMap()

    private var metaInt: Int = 0
    private var chunkBuffer: ByteArray = ByteArray(0)
    private var chunkOffset: Int = 0
    private var chunkLength: Int = 0
    private var hasDeliveredCleanAudio: Boolean = false
    private var transferOpen: Boolean = false
    @Volatile
    private var closed: Boolean = false

    override fun open(dataSpec: DataSpec): Long {
        closed = false
        hasDeliveredCleanAudio = false
        transferOpen = false
        chunkOffset = 0
        chunkLength = 0
        currentUri = dataSpec.uri
        transferInitializing(dataSpec)

        try {
            val conn = openWithRedirects(dataSpec.uri.toString())
            connection = conn
            inputStream = conn.inputStream
            currentUri = conn.url.toString().toUri()

            metaInt = conn.getHeaderField("icy-metaint")?.toIntOrNull() ?: 0

            val filteredHeaders = mutableMapOf<String, List<String>>()
            conn.headerFields.forEach { (key, value) ->
                if (key != null && !key.equals("icy-metaint", ignoreCase = true)) {
                    filteredHeaders[key] = value
                }
            }
            responseHeaders = filteredHeaders

            if (metaInt > 0) {
                chunkBuffer = ByteArray(metaInt)
                prepareFirstCleanChunk()
            }

            transferStarted(dataSpec)
            transferOpen = true
            return C.LENGTH_UNSET.toLong()
        } catch (e: Exception) {
            close()
            throw e
        }
    }

    private fun prepareFirstCleanChunk() {
        val stream = inputStream ?: return
        val startElapsed = SystemClock.elapsedRealtime()
        var skippingPreRoll = false
        var expectedDurationMs: Long? = null

        while (!closed && !Thread.currentThread().isInterrupted) {
            val readBytes = readFully(stream, chunkBuffer, metaInt)
            if (readBytes <= 0) {
                throw EOFException("Radio stream closed during startup")
            }
            val meta = readIcyMetadataBlock(stream)

            if (!meta.isNullOrBlank()) {
                val title = AdDetector.extractStreamTitle(meta)
                val adVerdict = AdDetector.detectExplicitStreamAd(meta, title)

                if (stripPreRoll() && adVerdict.isAd) {
                    if (!skippingPreRoll) {
                        skippingPreRoll = true
                        expectedDurationMs = adVerdict.durationMs
                        listener.onPreRollSkipState(
                            isSkipping = true,
                            reason = adVerdict.reason ?: "Pomijam reklamę startową (pre-roll)",
                            estimatedDurationMs = expectedDurationMs
                        )
                    }
                    // Continue draining ad bytes unless safety cap exceeded
                    if (SystemClock.elapsedRealtime() - startElapsed < MAX_PREROLL_DRAIN_MS) {
                        continue
                    }
                } else {
                    // Clean broadcast metadata arrived!
                    if (skippingPreRoll) {
                        skippingPreRoll = false
                        listener.onPreRollSkipState(false, null, null)
                    }
                    listener.onIcyMetadataReceived(meta, title)
                    val syncStart = findAudioFrameSyncOffset(chunkBuffer, readBytes)
                    chunkOffset = syncStart
                    chunkLength = readBytes
                    hasDeliveredCleanAudio = true
                    return
                }
            } else {
                // No new metadata on this chunk (lenByte == 0)
                if (skippingPreRoll && SystemClock.elapsedRealtime() - startElapsed < MAX_PREROLL_DRAIN_MS) {
                    // Still inside the pre-roll ad block; keep draining at full network speed
                    continue
                }
                // Station started with no ad marker -> deliver immediately
                if (skippingPreRoll) {
                    listener.onPreRollSkipState(false, null, null)
                }
                chunkOffset = 0
                chunkLength = readBytes
                hasDeliveredCleanAudio = true
                return
            }

            // Safety cap reached -> release audio cleanly
            if (skippingPreRoll) {
                listener.onPreRollSkipState(false, null, null)
            }
            chunkOffset = findAudioFrameSyncOffset(chunkBuffer, readBytes)
            chunkLength = readBytes
            hasDeliveredCleanAudio = true
            return
        }
    }

    override fun read(buffer: ByteArray, offset: Int, length: Int): Int {
        if (length == 0) return 0
        if (closed) return C.RESULT_END_OF_INPUT

        val stream = inputStream ?: return C.RESULT_END_OF_INPUT

        // Non-ICY stream: direct pass-through
        if (metaInt <= 0) {
            val bytesRead = stream.read(buffer, offset, length)
            if (bytesRead == -1) return C.RESULT_END_OF_INPUT
            bytesTransferred(bytesRead)
            return bytesRead
        }

        // Refill next ICY audio chunk when current chunk is consumed
        if (chunkOffset >= chunkLength) {
            val readBytes = readFully(stream, chunkBuffer, metaInt)
            if (readBytes <= 0) return C.RESULT_END_OF_INPUT

            val meta = readIcyMetadataBlock(stream)
            if (!meta.isNullOrBlank()) {
                val title = AdDetector.extractStreamTitle(meta)
                listener.onIcyMetadataReceived(meta, title)
            }

            chunkOffset = 0
            chunkLength = readBytes
        }

        val available = chunkLength - chunkOffset
        val toCopy = minOf(length, available)
        System.arraycopy(chunkBuffer, chunkOffset, buffer, offset, toCopy)
        chunkOffset += toCopy
        bytesTransferred(toCopy)
        return toCopy
    }

    override fun getUri(): Uri? = currentUri

    override fun getResponseHeaders(): Map<String, List<String>> = responseHeaders

    override fun close() {
        closed = true
        listener.onPreRollSkipState(false, null, null)
        try {
            inputStream?.close()
        } catch (_: IOException) {
        } finally {
            inputStream = null
            connection?.disconnect()
            connection = null
            if (transferOpen) {
                transferOpen = false
                transferEnded()
            }
        }
    }

    private fun openWithRedirects(initialUrl: String): HttpURLConnection {
        var current = initialUrl
        for (hop in 0 until MAX_REDIRECTS) {
            val conn = (URL(current).openConnection() as HttpURLConnection).apply {
                connectTimeout = 10_000
                readTimeout = 12_000
                instanceFollowRedirects = false
                setRequestProperty("User-Agent", AppHttp.STREAM_USER_AGENT)
                setRequestProperty("Icy-MetaData", "1")
                setRequestProperty("Accept", "*/*")
            }
            val code = conn.responseCode
            if (code in listOf(301, 302, 303, 307, 308)) {
                val location = conn.getHeaderField("Location")
                conn.disconnect()
                if (location.isNullOrBlank()) {
                    throw IOException("Redirect without Location header ($code)")
                }
                current = URL(URL(current), location).toString()
            } else if (code in 200..299) {
                return conn
            } else {
                conn.disconnect()
                throw IOException("HTTP $code for $current")
            }
        }
        throw IOException("Too many redirects for $initialUrl")
    }

    private fun readFully(stream: InputStream, dest: ByteArray, targetBytes: Int): Int {
        var total = 0
        while (total < targetBytes && !closed) {
            val n = stream.read(dest, total, targetBytes - total)
            if (n == -1) break
            total += n
        }
        return total
    }

    private fun readIcyMetadataBlock(stream: InputStream): String? {
        val lenByte = stream.read()
        if (lenByte <= 0) return null
        val metaLen = lenByte * 16
        val metaBytes = ByteArray(metaLen)
        val got = readFully(stream, metaBytes, metaLen)
        if (got <= 0) return null
        return String(metaBytes, 0, got, Charsets.UTF_8).trimEnd('\u0000').trim()
    }

    companion object {
        private const val MAX_REDIRECTS = 6
        private const val MAX_PREROLL_DRAIN_MS = 15_000L

        /**
         * Locates the first MPEG / AAC ADTS frame sync word (11 consecutive 1-bits: 0xFF followed by >= 0xE0)
         * so ExoPlayer's AdtsExtractor / Mp3Extractor locks immediately after pre-roll stripping.
         */
        internal fun findAudioFrameSyncOffset(buffer: ByteArray, length: Int): Int {
            val limit = (length - 2).coerceAtLeast(0)
            for (i in 0 until limit) {
                val b0 = buffer[i].toInt() and 0xFF
                val b1 = buffer[i + 1].toInt() and 0xFF
                if (b0 == 0xFF && (b1 and 0xE0) == 0xE0 && b1 != 0xFF) {
                    return i
                }
            }
            return 0
        }
    }
}
