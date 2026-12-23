package pl.radiodrive.app.audio

import androidx.annotation.OptIn
import androidx.media3.common.C
import androidx.media3.common.MimeTypes
import androidx.media3.common.Tracks
import androidx.media3.common.util.UnstableApi
import androidx.media3.container.MdtaMetadataEntry
import androidx.media3.extractor.metadata.id3.InternalFrame
import androidx.media3.extractor.metadata.id3.TextInformationFrame
import androidx.media3.extractor.metadata.vorbis.VorbisComment
import java.util.Locale
import pl.radiodrive.app.model.AudioFormatBadge
import pl.radiodrive.app.model.OfflineTrack

/** Reads what the selected audio track is: the format badge and its ReplayGain tags. */
@OptIn(UnstableApi::class)
object TrackInspection {
    fun formatBadge(tracks: Tracks): AudioFormatBadge {
        for (group in tracks.groups) {
            if (group.type == C.TRACK_TYPE_AUDIO && group.isSelected) {
                for (i in 0 until group.length) {
                    val fmt = group.getTrackFormat(i)
                    val codec = when (fmt.sampleMimeType) {
                        MimeTypes.AUDIO_FLAC -> "FLAC"
                        MimeTypes.AUDIO_ALAC -> "ALAC"
                        MimeTypes.AUDIO_MPEG -> "MP3"
                        MimeTypes.AUDIO_AAC -> "AAC"
                        MimeTypes.AUDIO_OPUS -> "OPUS"
                        MimeTypes.AUDIO_VORBIS -> "OGG"
                        MimeTypes.AUDIO_RAW -> "WAV/PCM"
                        else -> fmt.sampleMimeType?.substringAfter('/')?.uppercase() ?: "AUDIO"
                    }
                    val bitrateKbps = if (fmt.bitrate > 0) fmt.bitrate / 1000 else 0
                    val sr = if (fmt.sampleRate > 0) fmt.sampleRate else 0
                    val ch = if (fmt.channelCount > 0) fmt.channelCount else 0
                    val bitDepth = when (fmt.pcmEncoding) {
                        C.ENCODING_PCM_8BIT -> 8
                        C.ENCODING_PCM_16BIT -> 16
                        C.ENCODING_PCM_24BIT, C.ENCODING_PCM_24BIT_BIG_ENDIAN -> 24
                        C.ENCODING_PCM_32BIT, C.ENCODING_PCM_32BIT_BIG_ENDIAN, C.ENCODING_PCM_FLOAT -> 32
                        else -> {
                            // Infer lossless bit-depth cleanly for FLAC/ALAC when container omits pcmEncoding
                            if (codec in setOf("FLAC", "ALAC") && sr > 0 && ch > 0 && bitrateKbps > 0) {
                                val rawBitrate16 = (sr * ch * 16) / 1000
                                if (sr > 48_000 || bitrateKbps > (rawBitrate16 * 0.92).toInt()) 24 else 16
                            } else 0
                        }
                    }
                    return AudioFormatBadge(
                        codec = codec,
                        sampleRateHz = sr,
                        bitrateKbps = bitrateKbps,
                        channelCount = ch,
                        bitDepth = bitDepth
                    )
                }
            }
        }
        return AudioFormatBadge()
    }

    /** ReplayGain / R128 tags from Vorbis comments, ID3 TXXX/COMM-style frames and MP4 mdta atoms. */
    fun replayGain(tracks: Tracks): ReplayGainInfo {
        val tags = mutableListOf<Pair<String, String>>()
        for (group in tracks.groups) {
            if (group.type != C.TRACK_TYPE_AUDIO) continue
            for (i in 0 until group.length) {
                if (!group.isTrackSelected(i)) continue
                val metadata = group.getTrackFormat(i).metadata ?: continue
                for (j in 0 until metadata.length()) {
                    when (val entry = metadata.get(j)) {
                        is VorbisComment -> tags += entry.key to entry.value
                        is TextInformationFrame ->
                            if (entry.description != null) tags += entry.description!! to entry.values.firstOrNull().orEmpty()
                        is InternalFrame -> tags += entry.description to entry.text
                        is MdtaMetadataEntry ->
                            if (entry.typeIndicator == MdtaMetadataEntry.TYPE_INDICATOR_STRING) {
                                tags += entry.key to String(entry.value, Charsets.UTF_8)
                            }
                    }
                }
            }
        }
        return ReplayGain.parse(tags)
    }

    /** By the name of the file, before its codec is known. */
    fun isLosslessTrackFilename(track: OfflineTrack?): Boolean {
        val name = (track?.fileName?.ifBlank { track.uriString } ?: "").lowercase(Locale.US)
        return name.endsWith(".flac") || name.endsWith(".wav") || name.endsWith(".alac") ||
            name.endsWith(".aiff") || name.endsWith(".aif") || name.endsWith(".wv") || name.endsWith(".ape")
    }
}
