package pl.radiodrive.app.audio.youtube

import android.net.Uri
import androidx.media3.common.C
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.BaseDataSource
import androidx.media3.datasource.DataSource
import androidx.media3.datasource.DataSpec
import androidx.media3.datasource.TransferListener
import java.io.IOException
import pl.radiodrive.app.data.YouTubeChannels

/**
 * `ytaudio://<videoId>` as a WAV stream for ExoPlayer: a 44-byte header, then the PCM the YouTube
 * player produces (see [YouTubeAudioEngine]). Byte offsets map to the video's time, so ExoPlayer's
 * own seeking (notification, Android Auto, ±30 s) becomes a seek of the YouTube player.
 */
@UnstableApi
class YouTubeAudioDataSource : BaseDataSource(/* isNetwork = */ true) {
    private var uri: Uri? = null
    private var videoId: String? = null
    private var header: ByteArray? = null
    private var headerPos = 0
    private var remaining = C.LENGTH_UNSET.toLong()
    private var opened = false
    /** Bytes of the stream up to here, and how many make a second. */
    private var position = 0L
    private var bytesPerSec = 1L
    /** True when a header-only probe reused loaded [YouTubeAudioEngine.StreamInfo] without seeking yet. */
    private var deferredStartSec: Double? = null

    override fun open(dataSpec: DataSpec): Long {
        val id = YouTubeChannels.videoIdOf(dataSpec.uri.toString()) ?: throw IOException("Nieprawidłowy adres YouTube")
        transferInitializing(dataSpec)
        uri = dataSpec.uri
        videoId = id
        deferredStartSec = null
        // The tap asks the page for 48 kHz; the rate of an already loaded video is known exactly.
        val knownRate = YouTubeAudioEngine.loadedSampleRate(id) ?: 48_000
        // At a faster speed each second of stream carries [speed] seconds of video.
        val speed = YouTubeAudioEngine.speed.toDouble()
        val startSec = WavHeader.secondsAt(dataSpec.position, knownRate, YouTubeAudioEngine.CHANNELS) * speed
        val cachedInfo = if (dataSpec.position < WavHeader.SIZE) YouTubeAudioEngine.loadedInfo(id) else null
        val info = if (cachedInfo != null) {
            // Delay seek-to-0 until PCM past the 44-byte WAV header is actually read, so re-probing
            // the header after a speed change never double-seeks YouTube to 0:00 and back.
            deferredStartSec = startSec
            cachedInfo
        } else {
            YouTubeAudioEngine.open(id, startSec)
        }
        val bps = WavHeader.bytesPerSecond(info.sampleRate, YouTubeAudioEngine.CHANNELS).toLong()
        val frame = (YouTubeAudioEngine.CHANNELS * 2).toLong()
        // Wall-clock slack past the scaled duration so YouTube ads (which play at 1x) never cut off the ending.
        val rawDataBytes = if (info.isLive) WavHeader.MAX_DATA_BYTES
        else (streamSecondsFor(info.durationSec, speed) * bps).toLong().coerceAtMost(WavHeader.MAX_DATA_BYTES)
        val dataBytes = rawDataBytes / frame * frame
        val total = WavHeader.SIZE + dataBytes
        header = if (dataSpec.position < WavHeader.SIZE) {
            WavHeader.build(info.sampleRate, YouTubeAudioEngine.CHANNELS, dataBytes).copyOfRange(dataSpec.position.toInt(), WavHeader.SIZE)
        } else null
        headerPos = 0
        position = dataSpec.position
        bytesPerSec = bps
        remaining = if (dataSpec.length != C.LENGTH_UNSET.toLong()) dataSpec.length else (total - dataSpec.position).coerceAtLeast(0)
        opened = true
        transferStarted(dataSpec)
        return remaining
    }

    override fun read(buffer: ByteArray, offset: Int, length: Int): Int {
        if (length == 0) return 0
        if (remaining == 0L) return C.RESULT_END_OF_INPUT
        val want = if (remaining > 0) minOf(length.toLong(), remaining).toInt() else length
        val h = header
        val n = if (h != null && headerPos < h.size) {
            val c = minOf(want, h.size - headerPos)
            System.arraycopy(h, headerPos, buffer, offset, c)
            headerPos += c
            c
        } else {
            val id = videoId ?: return C.RESULT_END_OF_INPUT
            deferredStartSec?.let { startSec ->
                deferredStartSec = null
                YouTubeAudioEngine.open(id, startSec)
            }
            YouTubeAudioEngine.read(id, buffer, offset, want).also {
                if (it < 0) YouTubeAudioEngine.noteStreamEnd(id, (position - WavHeader.SIZE).coerceAtLeast(0L) * 1000 / bytesPerSec)
            }
        }
        if (n < 0) return C.RESULT_END_OF_INPUT
        if (remaining > 0) remaining -= n
        position += n
        bytesTransferred(n)
        return n
    }

    override fun getUri(): Uri? = uri

    override fun close() {
        uri = null
        header = null
        val wasHeaderOnlyProbe = deferredStartSec != null
        deferredStartSec = null
        if (opened) {
            opened = false
            if (!wasHeaderOnlyProbe) {
                videoId?.let { YouTubeAudioEngine.release(it) }
            }
            transferEnded()
        }
    }

    companion object {
        /**
         * Adverts play inside the stream (at 1x), so it must be longer than the video: a long
         * episode can carry several breaks. The stream really ends when the video does; ExoPlayer would
         * wait in silence for the declared end, so the service goes on by [YouTubeAudioEngine.streamEndMs].
         */
        private const val SLACK_FIXED_SEC = 120.0
        private const val SLACK_SHARE = 0.15

        /** Declared stream length (s) for a video of [videoSec] played at [speed]. */
        fun streamSecondsFor(videoSec: Double, speed: Double): Double {
            val played = videoSec / speed.coerceAtLeast(0.1)
            return played * (1 + SLACK_SHARE) + SLACK_FIXED_SEC
        }

        /** The video length (s) behind a declared stream of [streamSec]: the inverse of [streamSecondsFor]. */
        fun videoSecondsFor(streamSec: Double, speed: Double): Double =
            ((streamSec - SLACK_FIXED_SEC) / (1 + SLACK_SHARE)).coerceAtLeast(0.0) * speed
    }

    class Factory : DataSource.Factory {
        override fun createDataSource(): DataSource = YouTubeAudioDataSource()
    }
}

/** Sends `ytaudio://` to [YouTubeAudioDataSource] and everything else to the usual data source. */
@UnstableApi
class SchemeRoutingDataSource(
    private val fallback: DataSource,
    private val youTube: DataSource
) : DataSource {
    private var active: DataSource? = null

    override fun addTransferListener(transferListener: TransferListener) {
        fallback.addTransferListener(transferListener)
        youTube.addTransferListener(transferListener)
    }

    override fun open(dataSpec: DataSpec): Long {
        val target = if (dataSpec.uri.scheme == YouTubeChannels.SCHEME) youTube else fallback
        active = target
        return target.open(dataSpec)
    }

    override fun read(buffer: ByteArray, offset: Int, length: Int): Int =
        active?.read(buffer, offset, length) ?: throw IOException("źródło nie jest otwarte")

    override fun getUri(): Uri? = active?.uri

    override fun getResponseHeaders(): Map<String, List<String>> = active?.responseHeaders ?: emptyMap()

    override fun close() {
        try {
            active?.close()
        } finally {
            active = null
        }
    }

    class Factory(private val fallback: DataSource.Factory) : DataSource.Factory {
        override fun createDataSource(): DataSource =
            SchemeRoutingDataSource(fallback.createDataSource(), YouTubeAudioDataSource())
    }
}
