package pl.radiodrive.app.audio

import androidx.annotation.OptIn
import androidx.media3.common.C
import androidx.media3.common.util.UnstableApi
import java.nio.ByteBuffer

/**
 * Pure helper decoding high-resolution PCM byte buffers (24-bit, 32-bit, Float, little/big-endian)
 * into 64-bit Double [-1.0 .. 1.0] samples for [AudiophileHiResAudioSink].
 */
@OptIn(UnstableApi::class)
internal object HiResPcmDecoder {
    fun bytesPerSample(encoding: Int): Int = when (encoding) {
        C.ENCODING_PCM_16BIT -> 2
        C.ENCODING_PCM_24BIT, C.ENCODING_PCM_24BIT_BIG_ENDIAN -> 3
        C.ENCODING_PCM_32BIT, C.ENCODING_PCM_32BIT_BIG_ENDIAN, C.ENCODING_PCM_FLOAT -> 4
        else -> 0
    }

    fun decodeToDouble(
        source: ByteBuffer,
        encoding: Int,
        sampleCount: Int,
        dest: DoubleArray
    ) {
        when (encoding) {
            C.ENCODING_PCM_16BIT -> {
                for (i in 0 until sampleCount) {
                    dest[i] = source.short.toDouble() / 32768.0
                }
            }
            C.ENCODING_PCM_24BIT -> {
                for (i in 0 until sampleCount) {
                    val b0 = source.get().toInt() and 0xFF
                    val b1 = source.get().toInt() and 0xFF
                    val b2 = source.get().toInt() // signed high byte
                    val sample24 = (b2 shl 16) or (b1 shl 8) or b0
                    dest[i] = sample24.toDouble() / 8388608.0
                }
            }
            C.ENCODING_PCM_24BIT_BIG_ENDIAN -> {
                for (i in 0 until sampleCount) {
                    val b2 = source.get().toInt() // signed high byte
                    val b1 = source.get().toInt() and 0xFF
                    val b0 = source.get().toInt() and 0xFF
                    val sample24 = (b2 shl 16) or (b1 shl 8) or b0
                    dest[i] = sample24.toDouble() / 8388608.0
                }
            }
            C.ENCODING_PCM_32BIT -> {
                for (i in 0 until sampleCount) {
                    dest[i] = source.int.toDouble() / 2147483648.0
                }
            }
            C.ENCODING_PCM_32BIT_BIG_ENDIAN -> {
                for (i in 0 until sampleCount) {
                    val b3 = source.get().toInt()
                    val b2 = source.get().toInt() and 0xFF
                    val b1 = source.get().toInt() and 0xFF
                    val b0 = source.get().toInt() and 0xFF
                    val sample32 = (b3 shl 24) or (b2 shl 16) or (b1 shl 8) or b0
                    dest[i] = sample32.toDouble() / 2147483648.0
                }
            }
            C.ENCODING_PCM_FLOAT -> {
                for (i in 0 until sampleCount) {
                    dest[i] = source.float.toDouble()
                }
            }
        }
    }
}
