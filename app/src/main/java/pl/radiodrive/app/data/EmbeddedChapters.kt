package pl.radiodrive.app.data

import java.nio.charset.Charset

/** One chapter embedded inside a single audio file (M4B/M4A/MP4 or MP3). */
data class EmbeddedChapter(val title: String, val startMs: Long, val endMs: Long)

/** Random-access byte source, so the parsers work on SAF file channels and on test byte arrays. */
interface ByteSource {
    val size: Long
    /** Reads up to [length] bytes at [position]; returns fewer only at end of source. */
    fun read(position: Long, length: Int): ByteArray
}

class ByteArraySource(private val bytes: ByteArray) : ByteSource {
    override val size: Long get() = bytes.size.toLong()
    override fun read(position: Long, length: Int): ByteArray {
        if (position >= bytes.size || position < 0) return ByteArray(0)
        val end = minOf(bytes.size.toLong(), position + length).toInt()
        return bytes.copyOfRange(position.toInt(), end)
    }
}

/**
 * Embedded chapter readers:
 *  - MP4: Nero `moov/udta/chpl` and the QuickTime chapter text track (`tref/chap`)
 *  - MP3: ID3v2.3 / v2.4 `CHAP` frames (title from an embedded `TIT2`)
 *
 * Chapter virtual URIs: `<file uri>#chapter=<startMs>-<endMs>` so they fit the existing
 * one-row-per-chapter schema (uri_string is the primary key) without a migration.
 */
object EmbeddedChapters {
    const val URI_MARK = "#chapter="
    private const val MAX_CHAPTERS = 2000
    private const val MAX_BOX_READ = 8 * 1024 * 1024

    fun virtualUri(fileUri: String, startMs: Long, endMs: Long) = "$fileUri$URI_MARK$startMs-$endMs"

    fun fileUriOf(uri: String): String = uri.substringBefore(URI_MARK)

    /** (startMs, endMs) of a virtual chapter URI, or null for a whole-file chapter. */
    fun clipOf(uri: String): Pair<Long, Long>? {
        if (!uri.contains(URI_MARK)) return null
        val range = uri.substringAfter(URI_MARK)
        val start = range.substringBefore('-').toLongOrNull() ?: return null
        val end = range.substringAfter('-').toLongOrNull() ?: return null
        return start to end
    }

    /**
     * When a whole-file position (chapter 0, offset beyond that chapter's length) meets a list of
     * embedded chapters, returns the (chapterIndex, positionInChapter) holding that offset.
     */
    fun remapWholeFilePosition(
        clips: List<Pair<Long, Long>?>,
        chapterIndex: Int,
        positionMs: Long,
        chapterDurationMs: Long
    ): Pair<Int, Long>? {
        if (chapterIndex != 0 || clips.size < 2 || clips.any { it == null }) return null
        if (chapterDurationMs <= 0L || positionMs <= chapterDurationMs + 1_000L) return null
        val idx = clips.indexOfFirst { val (s, e) = it!!; positionMs in s until e }
        if (idx < 0) return (clips.lastIndex) to 0L
        return idx to (positionMs - clips[idx]!!.first)
    }

    /** Reads chapters for [fileName] (by extension). Returns an empty list when none / unparsable. */
    fun read(source: ByteSource, fileName: String, fileDurationMs: Long): List<EmbeddedChapter> {
        val ext = fileName.substringAfterLast('.', "").lowercase()
        val raw = runCatching {
            when (ext) {
                "m4b", "m4a", "mp4", "aac", "m4p" -> readMp4(source)
                "mp3" -> readId3(source)
                else -> emptyList()
            }
        }.getOrDefault(emptyList())
        return normalize(raw, fileDurationMs)
    }

    /** Sorts, fills end times from the next start / file end, drops empty and duplicate entries. */
    fun normalize(raw: List<EmbeddedChapter>, fileDurationMs: Long): List<EmbeddedChapter> {
        val sorted = raw.filter { it.startMs >= 0 }.distinctBy { it.startMs }.sortedBy { it.startMs }
        if (sorted.size < 2) return emptyList()
        val result = ArrayList<EmbeddedChapter>(sorted.size)
        for ((i, ch) in sorted.withIndex()) {
            val nextStart = sorted.getOrNull(i + 1)?.startMs
            val end = when {
                nextStart != null -> nextStart
                ch.endMs > ch.startMs -> ch.endMs
                fileDurationMs > ch.startMs -> fileDurationMs
                else -> continue
            }
            if (end - ch.startMs < 500L) continue
            result += ch.copy(title = ch.title.trim().ifBlank { "Rozdział ${result.size + 1}" }, endMs = end)
        }
        return if (result.size >= 2) result.take(MAX_CHAPTERS) else emptyList()
    }

    // ---------------------------------------------------------------- MP4

    private class Box(val type: String, val start: Long, val headerSize: Int, val size: Long) {
        val payloadStart: Long get() = start + headerSize
        val end: Long get() = start + size
    }

    private fun readBoxes(src: ByteSource, from: Long, to: Long): List<Box> {
        val boxes = ArrayList<Box>()
        var pos = from
        while (pos + 8 <= to) {
            val h = src.read(pos, 16)
            if (h.size < 8) break
            var size = u32(h, 0)
            val type = String(h, 4, 4, Charsets.ISO_8859_1)
            var header = 8
            if (size == 1L) {
                if (h.size < 16) break
                size = u64(h, 8)
                header = 16
            } else if (size == 0L) {
                size = to - pos
            }
            if (size < header || pos + size > to + 8) break
            boxes += Box(type, pos, header, size)
            pos += size
        }
        return boxes
    }

    private fun child(src: ByteSource, parent: Box, type: String, skip: Int = 0): Box? =
        readBoxes(src, parent.payloadStart + skip, parent.end).firstOrNull { it.type == type }

    private fun readMp4(src: ByteSource): List<EmbeddedChapter> {
        val moov = readBoxes(src, 0, src.size).firstOrNull { it.type == "moov" } ?: return emptyList()
        val fromChpl = readChpl(src, moov)
        if (fromChpl.size >= 2) return fromChpl
        return readQuickTimeChapterTrack(src, moov)
    }

    private fun readChpl(src: ByteSource, moov: Box): List<EmbeddedChapter> {
        val udta = child(src, moov, "udta") ?: return emptyList()
        val chpl = child(src, udta, "chpl") ?: return emptyList()
        val data = src.read(chpl.payloadStart, minOf(chpl.size - chpl.headerSize, MAX_BOX_READ.toLong()).toInt())
        if (data.size < 5) return emptyList()
        val version = data[0].toInt() and 0xFF
        var p = 4
        if (version > 0) p += 4
        if (p >= data.size) return emptyList()
        val count = data[p].toInt() and 0xFF
        p += 1
        val out = ArrayList<EmbeddedChapter>(count)
        repeat(count) {
            if (p + 9 > data.size) return out
            val start100ns = u64(data, p)
            val len = data[p + 8].toInt() and 0xFF
            p += 9
            if (p + len > data.size) return out
            val title = String(data, p, len, Charsets.UTF_8)
            p += len
            out += EmbeddedChapter(title, start100ns / 10_000L, 0L)
        }
        return out
    }

    private fun readQuickTimeChapterTrack(src: ByteSource, moov: Box): List<EmbeddedChapter> {
        val traks = readBoxes(src, moov.payloadStart, moov.end).filter { it.type == "trak" }
        // Track IDs referenced as chapters by any track's tref/chap
        val chapterIds = HashSet<Long>()
        val trackById = HashMap<Long, Box>()
        for (trak in traks) {
            val tkhd = child(src, trak, "tkhd") ?: continue
            val th = src.read(tkhd.payloadStart, 24)
            if (th.isEmpty()) continue
            val id = if ((th[0].toInt() and 0xFF) == 1) u32(th, 20) else u32(th, 12)
            trackById[id] = trak
            val tref = child(src, trak, "tref") ?: continue
            val chap = child(src, tref, "chap") ?: continue
            val ids = src.read(chap.payloadStart, (chap.size - chap.headerSize).toInt().coerceAtMost(4096))
            var i = 0
            while (i + 4 <= ids.size) { chapterIds += u32(ids, i); i += 4 }
        }
        for (id in chapterIds) {
            val trak = trackById[id] ?: continue
            val chapters = readTextTrack(src, trak)
            if (chapters.size >= 2) return chapters
        }
        return emptyList()
    }

    private fun readTextTrack(src: ByteSource, trak: Box): List<EmbeddedChapter> {
        val mdia = child(src, trak, "mdia") ?: return emptyList()
        val mdhd = child(src, mdia, "mdhd") ?: return emptyList()
        val mh = src.read(mdhd.payloadStart, 32)
        val timescale = if ((mh[0].toInt() and 0xFF) == 1) u32(mh, 20) else u32(mh, 12)
        if (timescale <= 0) return emptyList()
        val minf = child(src, mdia, "minf") ?: return emptyList()
        val stbl = child(src, minf, "stbl") ?: return emptyList()
        fun payload(type: String): ByteArray? = child(src, stbl, type)?.let {
            src.read(it.payloadStart, minOf(it.size - it.headerSize, MAX_BOX_READ.toLong()).toInt())
        }
        val stts = payload("stts") ?: return emptyList()
        val stsz = payload("stsz") ?: return emptyList()
        val stsc = payload("stsc") ?: return emptyList()
        val stco = payload("stco")
        val co64 = payload("co64")

        // Sample start times
        val starts = ArrayList<Long>()
        var t = 0L
        val sttsCount = u32(stts, 4).toInt()
        for (e in 0 until sttsCount) {
            val o = 8 + e * 8
            if (o + 8 > stts.size) break
            val n = u32(stts, o)
            val d = u32(stts, o + 4)
            for (k in 0 until n) {
                if (starts.size >= MAX_CHAPTERS) break
                starts += t
                t += d
            }
        }
        // Sample sizes
        val uniform = u32(stsz, 4)
        val sampleCount = u32(stsz, 8).toInt().coerceAtMost(MAX_CHAPTERS)
        val sizes = LongArray(sampleCount) { i -> if (uniform != 0L) uniform else if (12 + i * 4 + 4 <= stsz.size) u32(stsz, 12 + i * 4) else 0L }
        // Chunk offsets
        val offsets = ArrayList<Long>()
        if (stco != null) {
            val n = u32(stco, 4).toInt()
            for (i in 0 until n) { val o = 8 + i * 4; if (o + 4 > stco.size) break; offsets += u32(stco, o) }
        } else if (co64 != null) {
            val n = u32(co64, 4).toInt()
            for (i in 0 until n) { val o = 8 + i * 8; if (o + 8 > co64.size) break; offsets += u64(co64, o) }
        } else return emptyList()
        // Sample -> chunk mapping (stsc) to get each sample's file offset
        val stscCount = u32(stsc, 4).toInt()
        val sampleOffsets = LongArray(sampleCount)
        var sample = 0
        for (e in 0 until stscCount) {
            val o = 8 + e * 12
            if (o + 12 > stsc.size) break
            val firstChunk = u32(stsc, o).toInt()
            val perChunk = u32(stsc, o + 4).toInt()
            val nextFirst = if (e + 1 < stscCount && 8 + (e + 1) * 12 + 4 <= stsc.size) u32(stsc, 8 + (e + 1) * 12).toInt() else offsets.size + 1
            for (chunk in firstChunk until nextFirst) {
                var off = offsets.getOrNull(chunk - 1) ?: break
                repeat(perChunk) {
                    if (sample < sampleCount) {
                        sampleOffsets[sample] = off
                        off += sizes[sample]
                        sample++
                    }
                }
            }
        }
        val out = ArrayList<EmbeddedChapter>()
        for (i in 0 until minOf(sample, starts.size)) {
            val bytes = src.read(sampleOffsets[i], sizes[i].toInt().coerceIn(0, 4096))
            val title = if (bytes.size >= 2) {
                val len = ((bytes[0].toInt() and 0xFF) shl 8) or (bytes[1].toInt() and 0xFF)
                decodeText(bytes, 2, minOf(len, bytes.size - 2))
            } else ""
            out += EmbeddedChapter(title, starts[i] * 1000L / timescale, 0L)
        }
        return out
    }

    private fun decodeText(b: ByteArray, off: Int, len: Int): String {
        if (len <= 0) return ""
        if (len >= 2 && (b[off].toInt() and 0xFF) == 0xFE && (b[off + 1].toInt() and 0xFF) == 0xFF) {
            return String(b, off + 2, len - 2, Charsets.UTF_16BE)
        }
        return String(b, off, len, Charsets.UTF_8)
    }

    // ---------------------------------------------------------------- ID3

    private fun readId3(src: ByteSource): List<EmbeddedChapter> {
        val header = src.read(0, 10)
        if (header.size < 10 || String(header, 0, 3, Charsets.ISO_8859_1) != "ID3") return emptyList()
        val major = header[3].toInt() and 0xFF
        if (major != 3 && major != 4) return emptyList()
        val flags = header[5].toInt() and 0xFF
        if (flags and 0x80 != 0) return emptyList() // whole-tag unsynchronisation: not supported
        val tagEnd = 10L + synchsafe(header, 6)
        var p = 10L
        if (flags and 0x40 != 0) { // extended header
            val ext = src.read(p, 4)
            if (ext.size < 4) return emptyList()
            p += if (major == 4) synchsafe(ext, 0) else u32(ext, 0) + 4
        }
        // Walk frame headers only; read bodies of CHAP frames (skips large APIC covers).
        val out = ArrayList<EmbeddedChapter>()
        while (p + 10 <= tagEnd && out.size < MAX_CHAPTERS) {
            val fh = src.read(p, 10)
            if (fh.size < 10 || fh[0].toInt() == 0) break
            val id = String(fh, 0, 4, Charsets.ISO_8859_1)
            val size = if (major == 4) synchsafe(fh, 4) else u32(fh, 4)
            if (size < 0 || p + 10 + size > tagEnd) break
            if (id == "CHAP" && size in 17..65_536) {
                val body = src.read(p + 10, size.toInt())
                parseChap(body, 0, body.size, major)?.let { out += it }
            }
            p += 10 + size
        }
        return out
    }

    private fun parseChap(b: ByteArray, from: Int, to: Int, major: Int): EmbeddedChapter? {
        var p = from
        while (p < to && b[p].toInt() != 0) p++ // element ID
        p++
        if (p + 16 > to) return null
        val start = u32(b, p)
        val end = u32(b, p + 4)
        p += 16
        var title = ""
        var q = p
        while (q + 10 <= to) {
            val id = String(b, q, 4, Charsets.ISO_8859_1)
            val size = (if (major == 4) synchsafe(b, q + 4) else u32(b, q + 4)).toInt()
            val body = q + 10
            if (size <= 0 || body + size > to) break
            if (id == "TIT2") title = decodeId3Text(b, body, size)
            q = body + size
        }
        return EmbeddedChapter(title, start, if (end == 0xFFFFFFFFL) 0L else end)
    }

    private fun decodeId3Text(b: ByteArray, off: Int, len: Int): String {
        if (len < 1) return ""
        val charset: Charset = when (b[off].toInt()) {
            1 -> Charsets.UTF_16
            2 -> Charsets.UTF_16BE
            3 -> Charsets.UTF_8
            else -> Charsets.ISO_8859_1
        }
        return String(b, off + 1, len - 1, charset).trimEnd('\u0000').trim()
    }

    // ---------------------------------------------------------------- utils

    private fun u32(b: ByteArray, o: Int): Long =
        ((b[o].toLong() and 0xFF) shl 24) or ((b[o + 1].toLong() and 0xFF) shl 16) or
            ((b[o + 2].toLong() and 0xFF) shl 8) or (b[o + 3].toLong() and 0xFF)

    private fun u64(b: ByteArray, o: Int): Long = (u32(b, o) shl 32) or u32(b, o + 4)

    private fun synchsafe(b: ByteArray, o: Int): Long =
        ((b[o].toLong() and 0x7F) shl 21) or ((b[o + 1].toLong() and 0x7F) shl 14) or
            ((b[o + 2].toLong() and 0x7F) shl 7) or (b[o + 3].toLong() and 0x7F)
}
