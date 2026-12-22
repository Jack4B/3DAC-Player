package pl.radiodrive.app.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import pl.radiodrive.app.model.Audiobook
import pl.radiodrive.app.model.AudiobookChapter

class SilenceChaptersTest {
    private val min = 60_000L

    /** Speech at about -20 dB with short gaps between sentences, and the given (start, length) pauses. */
    private fun levels(totalMs: Long, pauses: List<Pair<Long, Long>>, quiet: Float = -65f): FloatArray {
        val out = FloatArray((totalMs / SilenceChapters.WINDOW_MS).toInt()) { i -> if (i % 100 in 0..8) quiet else -20f - i % 7 }
        for ((start, length) in pauses) {
            for (i in (start / 50).toInt() until ((start + length) / 50).toInt()) out[i] = quiet
        }
        return out
    }

    private fun chapter(durationMs: Long) = AudiobookChapter("content://b/1.mp3", "b", "Plik", 0, durationMs, 5L, 9L)

    @Test
    fun aBookIsDividedAtItsLongPauses() {
        val total = 60 * min
        val parts = SilenceChapters.split(chapter(total), levels(total, listOf(12 * min to 3_000L, 31 * min to 3_500L, 47 * min to 2_800L)))
        assertEquals(listOf("Część 1", "Część 2", "Część 3", "Część 4"), parts.map { it.title })
        assertEquals(total, parts.sumOf { it.durationMs })
        // just before the speech after the pause
        assertEquals(12 * min + 2_700L, parts[0].clipRange!!.second)
        assertEquals(parts[0].clipRange!!.second, parts[1].clipRange!!.first)
        assertEquals("content://b/1.mp3", parts[2].fileUri)
        assertEquals(9L, parts[3].fileSize)
    }

    @Test
    fun aClickInsideAPauseDoesNotBreakItAndShortGapsAreNotPauses() {
        val loud = levels(30 * min, listOf(15 * min to 2_000L))
        loud[(15 * min / 50 + 20).toInt()] = -15f
        val found = SilenceChapters.pauses(loud)
        assertEquals(1, found.size)
        assertEquals(2_000L, found[0].lengthMs)
    }

    @Test
    fun partsAreNeitherTinyNorHuge() {
        val total = 100 * min
        // two chapter pauses, one of them right after another, and weaker ones in the long rest
        val pauses = listOf(20 * min to 5_000L, 21 * min to 4_800L, 45 * min to 1_700L, 70 * min to 1_900L)
        val cuts = SilenceChapters.cuts(SilenceChapters.pauses(levels(total, pauses)), total)
        assertTrue((listOf(0L) + cuts + total).zipWithNext().all { (a, b) -> b - a >= 3 * min })
        assertTrue(cuts.any { it in 70 * min..71 * min })
        assertFalse(cuts.any { it in 21 * min..22 * min })
    }

    @Test
    fun noClearPausesMeanNoChapters() {
        val music = FloatArray(40_000) { -18f - it % 5 }
        assertNull(SilenceChapters.threshold(music))
        assertTrue(SilenceChapters.split(chapter(40 * min), music).isEmpty())
        assertTrue(SilenceChapters.split(chapter(40 * min), FloatArray(0)).isEmpty())
        assertTrue(SilenceChapters.split(chapter(40 * min), levels(40 * min, emptyList())).isEmpty())
    }

    @Test
    fun onlyOneLongFileCanBeDividedAndOnlyOurPartsJoined() {
        val whole = Audiobook("b", "Lalka", "Prus", "root", "Książki", chapters = listOf(chapter(60 * min)))
        assertTrue(SilenceChapters.canSplit(whole))
        assertFalse(SilenceChapters.canSplit(whole.copy(chapters = listOf(chapter(10 * min)))))
        val parts = SilenceChapters.split(chapter(60 * min), levels(60 * min, listOf(30 * min to 3_000L)))
        val split = whole.copy(chapters = parts)
        assertTrue(SilenceChapters.isSplit(split))
        assertFalse(SilenceChapters.canSplit(split))
        assertFalse(SilenceChapters.isSplit(whole.copy(chapters = parts.map { it.copy(title = "Rozdział") })))
        val joined = SilenceChapters.join(split).single()
        assertEquals("content://b/1.mp3", joined.uriString)
        assertEquals(60 * min, joined.durationMs)
        assertTrue(SilenceChapters.canSplit(whole.copy(chapters = listOf(joined))))
    }

    @Test
    fun aPlaceInTheBookSurvivesAnotherDivision() {
        val one = listOf(chapter(60 * min))
        val parts = SilenceChapters.split(one[0], levels(60 * min, listOf(30 * min to 3_000L)))
        val at = BookPosition.whole(one, 0, 40 * min)
        val (chapter, position) = BookPosition.locate(parts, at)
        assertEquals(1, chapter)
        assertEquals(at, BookPosition.whole(parts, chapter, position))
        assertEquals(0 to 40 * min, BookPosition.locate(one, BookPosition.whole(parts, chapter, position)))
        // past the end: the end of the last part
        assertEquals(1 to parts[1].durationMs, BookPosition.locate(parts, 99 * min))
        assertEquals(0 to 0L, BookPosition.locate(emptyList(), 5L))
    }

    @Test
    fun positionsFromAnotherPhoneAreFittedToTheChaptersHere() {
        val parts = listOf(10L, 20L, 30L).mapIndexed { i, m -> chapter(m * min).copy(chapterIndex = i) }
        // the same number of chapters: as it was
        assertEquals(1 to 5L, BookPosition.fromElsewhere(parts, 1, 5L, 3, 0L))
        // one long chapter there
        assertEquals(2 to 5 * min, BookPosition.fromElsewhere(parts, 0, 35 * min, 1, 35 * min))
        // written by an older version, without the number of chapters
        assertEquals(2 to 5 * min, BookPosition.fromElsewhere(parts, 0, 35 * min, 0, 0L))
        assertEquals(1 to 5L, BookPosition.fromElsewhere(parts, 1, 5L, 0, 0L))
        // divided there, whole here
        assertEquals(0 to 35 * min, BookPosition.fromElsewhere(listOf(chapter(60 * min)), 2, 5 * min, 3, 35 * min))
    }
}
