package pl.radiodrive.app.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

class TagEditorTest {
    private fun copyOf(name: String): File {
        val src = requireNotNull(javaClass.classLoader?.getResource("tags/$name")) { "missing $name" }
        val ext = name.substringAfterLast('.')
        return File.createTempFile("tag", ".$ext").also { f -> src.openStream().use { i -> f.outputStream().use { i.copyTo(it) } } }
    }

    private fun roundTrip(name: String) {
        val file = copyOf(name)
        try {
            assertEquals("Old", TagEditor.readFile(file).title)
            val tags = TrackTags("Nowy tytuł ąę", "Wykonawca", "Album", "Album Artist", "7", "2026", "Rock")
            TagEditor.writeFile(file, tags)
            assertEquals(tags, TagEditor.readFile(file))
            // Clearing a field removes it.
            TagEditor.writeFile(file, tags.copy(genre = ""))
            assertEquals("", TagEditor.readFile(file).genre)
        } finally {
            file.delete()
        }
    }

    @Test fun flac() = roundTrip("tone.flac")
    @Test fun mp3() = roundTrip("tone.mp3")
    @Test fun m4a() = roundTrip("tone.m4a")

    @Test
    fun supportedFormats() {
        assertTrue(TagEditor.isSupported("Song.FLAC"))
        assertTrue(TagEditor.isSupported("a.b.m4a"))
        assertFalse(TagEditor.isSupported("cover.jpg"))
        assertFalse(TagEditor.isSupported("noext"))
    }
}
