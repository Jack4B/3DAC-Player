package pl.radiodrive.app.data

import org.junit.Assert.assertEquals
import org.junit.Test

class LrcParserTest {

    @Test
    fun parsesSyncedTimestampsMultiTagRefrainsAndSortsChronologically() {
        val sample = """
            [ar:Dawid Podsiadło]
            [ti:Małomiasteczkowy]
            [00:12.50]Pierwszy wers
            [01:05.00][00:20.25]Refren powtarzany
            [00:35.125]Trzeci wers z milisekundami
            [00:40]Wers bez ułamków
        """.trimIndent()

        val lines = LrcParser.parseLrc(sample)
        assertEquals(5, lines.size)
        assertEquals(12_500L, lines[0].timeMs)
        assertEquals("Pierwszy wers", lines[0].text)
        assertEquals(20_250L, lines[1].timeMs)
        assertEquals("Refren powtarzany", lines[1].text)
        assertEquals(35_125L, lines[2].timeMs)
        assertEquals(40_000L, lines[3].timeMs)
        assertEquals(65_000L, lines[4].timeMs)
        assertEquals("Refren powtarzany", lines[4].text)
    }

    @Test
    fun activeLineIndexFindsExactCurrentLineByBinarySearch() {
        val lines = listOf(
            LyricLine(10_000L, "A"),
            LyricLine(20_000L, "B"),
            LyricLine(35_000L, "C")
        )
        assertEquals(-1, LrcParser.activeLineIndex(lines, 5_000L))
        assertEquals(0, LrcParser.activeLineIndex(lines, 10_000L))
        assertEquals(0, LrcParser.activeLineIndex(lines, 19_999L))
        assertEquals(1, LrcParser.activeLineIndex(lines, 25_000L))
        assertEquals(2, LrcParser.activeLineIndex(lines, 99_000L))
    }

    @Test
    fun parseArtistAndTitleSplitsRadioIcyAndStripsNoiseTags() {
        val (artist, title) = LrcParser.parseArtistAndTitle("Daft Punk - Instant Crush (Radio Edit) [Official Video]")
        assertEquals("Daft Punk", artist)
        assertEquals("Instant Crush", title)

        val (artist2, title2) = LrcParser.parseArtistAndTitle("Bohemian Rhapsody (Remastered 2011)", "Queen")
        assertEquals("Queen", artist2)
        assertEquals("Bohemian Rhapsody", title2)
    }
}
