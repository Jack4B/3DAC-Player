package pl.radiodrive.app.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.ByteArrayOutputStream

class EmbeddedChaptersTest {

    private fun u32(v: Long) = byteArrayOf((v shr 24).toByte(), (v shr 16).toByte(), (v shr 8).toByte(), v.toByte())
    private fun u64(v: Long) = u32(v ushr 32) + u32(v and 0xFFFFFFFFL)
    private fun box(type: String, vararg payload: ByteArray): ByteArray {
        val body = payload.fold(ByteArray(0)) { a, b -> a + b }
        return u32((body.size + 8).toLong()) + type.toByteArray(Charsets.ISO_8859_1) + body
    }

    @Test
    fun readsNeroChplChapters() {
        val entries = ByteArrayOutputStream()
        listOf(0L to "Wstęp", 60_000L to "Rozdział 1", 125_500L to "Rozdział 2").forEach { (ms, title) ->
            val t = title.toByteArray(Charsets.UTF_8)
            entries.write(u64(ms * 10_000L)); entries.write(t.size); entries.write(t)
        }
        val chpl = box("chpl", byteArrayOf(1, 0, 0, 0), u32(0), byteArrayOf(3), entries.toByteArray())
        val file = box("ftyp", "M4B ".toByteArray()) + box("moov", box("udta", chpl)) + box("mdat", ByteArray(16))
        val chapters = EmbeddedChapters.read(ByteArraySource(file), "book.m4b", 200_000L)
        assertEquals(3, chapters.size)
        assertEquals("Wstęp", chapters[0].title)
        assertEquals(60_000L, chapters[0].endMs)
        assertEquals(125_500L, chapters[2].startMs)
        assertEquals(200_000L, chapters[2].endMs)
    }

    @Test
    fun readsQuickTimeChapterTextTrack() {
        val titles = listOf("Część pierwsza", "Część druga")
        val samples = titles.map { val t = it.toByteArray(Charsets.UTF_8); byteArrayOf((t.size shr 8).toByte(), t.size.toByte()) + t }
        // Layout: ftyp | mdat(samples) | moov — compute offsets
        val ftyp = box("ftyp", "M4A ".toByteArray())
        val mdatPayloadStart = ftyp.size + 8L
        val mdat = box("mdat", samples[0], samples[1])
        val timescale = 1000L
        val textTrak = box(
            "trak",
            box("tkhd", byteArrayOf(0, 0, 0, 0), ByteArray(8), u32(2), ByteArray(60)),
            box(
                "mdia",
                box("mdhd", byteArrayOf(0, 0, 0, 0), ByteArray(8), u32(timescale), u32(300_000)),
                box(
                    "minf",
                    box(
                        "stbl",
                        box("stts", ByteArray(4), u32(2), u32(1), u32(90_000), u32(1), u32(210_000)),
                        box("stsz", ByteArray(4), u32(0), u32(2), u32(samples[0].size.toLong()), u32(samples[1].size.toLong())),
                        box("stsc", ByteArray(4), u32(1), u32(1), u32(2), u32(1)),
                        box("stco", ByteArray(4), u32(1), u32(mdatPayloadStart))
                    )
                )
            )
        )
        val audioTrak = box(
            "trak",
            box("tkhd", byteArrayOf(0, 0, 0, 0), ByteArray(8), u32(1), ByteArray(60)),
            box("tref", box("chap", u32(2)))
        )
        val file = ftyp + mdat + box("moov", audioTrak, textTrak)
        val chapters = EmbeddedChapters.read(ByteArraySource(file), "book.m4a", 300_000L)
        assertEquals(listOf("Część pierwsza", "Część druga"), chapters.map { it.title })
        assertEquals(90_000L, chapters[1].startMs)
        assertEquals(300_000L, chapters[1].endMs)
    }

    @Test
    fun readsId3v24ChapFrames() {
        fun synch(v: Int) = byteArrayOf(((v shr 21) and 0x7F).toByte(), ((v shr 14) and 0x7F).toByte(), ((v shr 7) and 0x7F).toByte(), (v and 0x7F).toByte())
        fun frame(id: String, body: ByteArray) = id.toByteArray(Charsets.ISO_8859_1) + synch(body.size) + byteArrayOf(0, 0) + body
        fun chap(id: String, start: Long, end: Long, title: String) = frame(
            "CHAP",
            id.toByteArray() + byteArrayOf(0) + u32(start) + u32(end) + u32(0xFFFFFFFFL) + u32(0xFFFFFFFFL) +
                frame("TIT2", byteArrayOf(3) + title.toByteArray(Charsets.UTF_8))
        )
        val frames = chap("ch1", 30_000, 95_000, "Druga") + chap("ch0", 0, 30_000, "Pierwsza")
        val file = "ID3".toByteArray() + byteArrayOf(4, 0, 0) + synch(frames.size) + frames + ByteArray(32)
        val chapters = EmbeddedChapters.read(ByteArraySource(file), "Książka.MP3", 95_000L)
        assertEquals(listOf("Pierwsza", "Druga"), chapters.map { it.title })
        assertEquals(30_000L, chapters[0].endMs)
    }

    @Test
    fun virtualUriRoundTripAndNoChaptersForPlainFiles() {
        val uri = EmbeddedChapters.virtualUri("content://x/book.m4b", 1000, 5000)
        assertEquals("content://x/book.m4b", EmbeddedChapters.fileUriOf(uri))
        assertEquals(1000L to 5000L, EmbeddedChapters.clipOf(uri))
        assertNull(EmbeddedChapters.clipOf("content://x/ch01.mp3"))
        assertTrue(EmbeddedChapters.read(ByteArraySource(ByteArray(64)), "ch01.mp3", 1000).isEmpty())
        assertTrue(EmbeddedChapters.read(ByteArraySource(ByteArray(64)), "ch01.flac", 1000).isEmpty())
    }
}

class EmbeddedChaptersRemapTest {
    @Test
    fun remapsWholeFileOffsetIntoEmbeddedChapter() {
        val clips = listOf(0L to 60_000L, 60_000L to 180_000L, 180_000L to 300_000L)
        assertEquals(1 to 40_000L, EmbeddedChapters.remapWholeFilePosition(clips, 0, 100_000L, 60_000L))
        // position already inside chapter 0 -> unchanged
        assertNull(EmbeddedChapters.remapWholeFilePosition(clips, 0, 30_000L, 60_000L))
        // not an embedded-chapter book -> unchanged
        assertNull(EmbeddedChapters.remapWholeFilePosition(listOf(null, null), 0, 100_000L, 60_000L))
    }
}

private class ByteArraySource(private val bytes: ByteArray) : ByteSource {
    override val size: Long get() = bytes.size.toLong()
    override fun read(position: Long, length: Int): ByteArray =
        if (position !in bytes.indices) ByteArray(0) else bytes.copyOfRange(position.toInt(), minOf(bytes.size.toLong(), position + length).toInt())
}
