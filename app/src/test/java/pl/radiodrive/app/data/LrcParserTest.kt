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

    @Test
    fun readsTheTimesOfWords() {
        val lines = LrcParser.parseLrc("[00:12.00] <00:12.00> Arahja <00:12.80> kraj <00:13.50> podzielony <00:14.20>\n[00:15.00]Bez słów")
        assertEquals("Arahja kraj podzielony", lines[0].text)
        assertEquals(listOf(LyricWord(12_000L, 0), LyricWord(12_800L, 7), LyricWord(13_500L, 12)), lines[0].words)
        assertEquals("Arahja ", lines[0].text.take(LrcParser.sungChars(lines[0], 12_500L)))
        assertEquals(lines[0].text.length, LrcParser.sungChars(lines[0], 13_600L))
        assertEquals(0, LrcParser.sungChars(lines[0], 11_000L))
        assertEquals("Bez słów", lines[1].text)
        assertEquals(8, LrcParser.sungChars(lines[1], 0L))
    }

    @Test
    fun theWordsCanBeMoved() {
        val lines = LrcParser.parseLrc("[00:01.00]<00:01.00>Raz <00:01.50>dwa\n[00:05.00]Trzy")
        val later = LrcParser.shift(lines, 500)
        assertEquals(listOf(1_500L, 5_500L), later.map { it.timeMs })
        assertEquals(listOf(1_500L, 2_000L), later.first().words.map { it.timeMs })
        assertEquals(0L, LrcParser.shift(lines, -2_000).first().timeMs)
        var extras = ExtrasSettings().withLyricOffset("a", 500).withLyricOffset("b", -99_000)
        assertEquals(mapOf("a" to 500, "b" to -LrcParser.MAX_OFFSET_MS), extras.lyricOffsets)
        extras = ExtrasSettings.decode(extras.encode())
        assertEquals(mapOf("b" to -LrcParser.MAX_OFFSET_MS), extras.withLyricOffset("a", 0).lyricOffsets)
    }

    @Test
    fun wordsWithoutSpacesBetweenTags() {
        val line = LrcParser.parseLrc("[00:01.00]<00:01.00>Raz <00:01.50>dwa<00:02.00> trzy").single()
        assertEquals("Raz dwa trzy", line.text)
        assertEquals(listOf(0, 4, 8), line.words.map { it.start })
    }
}
