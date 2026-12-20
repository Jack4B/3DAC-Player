package pl.radiodrive.app.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import pl.radiodrive.app.model.OfflineTrack

class YouTubeTrackImportTest {
    private fun track(artist: String, title: String) =
        OfflineTrack(uriString = "content://$artist/$title", title = title, artist = artist, folderUriString = "f", folderName = "F")

    @Test
    fun cleansVideoTitlesAndChannels() {
        assertEquals("Dawid Podsiadło - Małomiasteczkowy", YouTubeTrackImport.cleanVideoTitle("Dawid Podsiadło - Małomiasteczkowy (Official Video) [4K]"))
        assertEquals("Song", YouTubeTrackImport.cleanVideoTitle("Song | Album 2020 | Label"))
        assertEquals("Song (Live at Wembley)", YouTubeTrackImport.cleanVideoTitle("Song (Live at Wembley) - Official Audio"))
        assertEquals("Adele", YouTubeTrackImport.cleanChannelName("AdeleVEVO"))
        assertEquals("Sanah", YouTubeTrackImport.cleanChannelName("Sanah - Topic"))
        assertEquals(WantedTrack("Sanah", "Szampan", "abcdefghijk"), YouTubeTrackImport.fromVideo("Szampan (Official Video)", "sanah - Topic", "abcdefghijk").copy(artist = "Sanah"))
        assertEquals(WantedTrack("Queen", "Bohemian Rhapsody"), YouTubeTrackImport.fromVideo("Queen – Bohemian Rhapsody (Official Video Remastered)", "Queen Official"))
    }

    @Test
    fun parsesPastedListAndLinks() {
        val parsed = YouTubeTrackImport.parseText(
            """
            1. Queen - Bohemian Rhapsody
            02) Kult – Arahja (Official Audio)
            https://youtu.be/dQw4w9WgXcQ
            https://music.youtube.com/playlist?list=PLabcdefghijklmnop
            https://www.youtube.com/watch?v=dQw4w9WgXcQ&list=RDdQw4w9WgXcQ
            https://example.com/whatever
            Samotny tytuł
            """.trimIndent()
        )
        assertEquals(
            listOf(
                WantedTrack("Queen", "Bohemian Rhapsody"),
                WantedTrack("Kult", "Arahja"),
                WantedTrack("", "", "dQw4w9WgXcQ"),
                WantedTrack("", "", "dQw4w9WgXcQ"),
                WantedTrack("", "Samotny tytuł")
            ),
            parsed.tracks
        )
        assertEquals(listOf("PLabcdefghijklmnop"), parsed.playlistIds)
    }

    @Test
    fun readsTakeoutPlaylistCsvOldAndNew() {
        val old = "Playlist Id,Channel Id,Time Created,Time Updated,Title,Description,Visibility\r\n" +
            "PLx,UCx,2020-01-01,2020-01-02,Do auta,,Private\r\n\r\n" +
            "Video Id,Time Added\r\n" +
            "dQw4w9WgXcQ,2020-01-01 10:00:00 UTC\r\n" +
            "abcdefghijk,2020-01-01 10:00:00 UTC\r\n"
        val a = YouTubeTrackImport.parseCsv(old, "plik")
        assertEquals("Do auta", a.name)
        assertEquals(listOf("dQw4w9WgXcQ", "abcdefghijk"), a.tracks.map { it.videoId })

        val new = "Video ID,Playlist Video Creation Timestamp\ndQw4w9WgXcQ,2024-01-01T10:00:00+00:00\n"
        val b = YouTubeTrackImport.parseCsv(new, "Ulubione-videos")
        assertEquals("Ulubione-videos", b.name)
        assertEquals(1, b.tracks.size)
    }

    @Test
    fun readsMusicLibraryCsvWithQuotes() {
        val csv = "Video ID,Song Title,Album Title,Artist Name 1,Artist Name 2\n" +
            "dQw4w9WgXcQ,\"Boogie Wonderland\",\"I Am\",\"Earth, Wind & Fire\",The Emotions\n" +
            "abcdefghijk,\"Say \"\"Hi\"\"\",,Someone,\n"
        val parsed = YouTubeTrackImport.parseCsv(csv, "music library songs")
        assertEquals(WantedTrack("Earth, Wind & Fire", "Boogie Wonderland", "dQw4w9WgXcQ"), parsed.tracks[0])
        assertEquals("Say \"Hi\"", parsed.tracks[1].title)
    }

    @Test
    fun parsesPlaylistFeed() {
        val xml = """<?xml version="1.0" encoding="UTF-8"?>
<feed xmlns:yt="http://www.youtube.com/xml/schemas/2015" xmlns="http://www.w3.org/2005/Atom">
 <title>Moja lista</title>
 <author><name>Właściciel</name></author>
 <entry>
  <yt:videoId>dQw4w9WgXcQ</yt:videoId>
  <title>Kult - Arahja (Official Video)</title>
  <author><name>KultVEVO</name></author>
 </entry>
 <entry>
  <yt:videoId>abcdefghijk</yt:videoId>
  <title>Szampan</title>
  <author><name>sanah - Topic</name></author>
 </entry>
</feed>"""
        val parsed = YouTubeTrackImport.parsePlaylistFeed(xml.toByteArray())!!
        assertEquals("Moja lista", parsed.name)
        assertEquals(listOf(WantedTrack("Kult", "Arahja", "dQw4w9WgXcQ"), WantedTrack("sanah", "Szampan", "abcdefghijk")), parsed.tracks)
        assertNull(YouTubeTrackImport.parsePlaylistFeed("<!DOCTYPE x [<!ENTITY a 'b'>]><feed/>".toByteArray()))
    }

    @Test
    fun matchesAgainstLibrary() {
        val library = listOf(
            track("Queen", "Bohemian Rhapsody (Remastered 2011)"),
            track("Kult", "Arahja"),
            track("sanah", "Szampan"),
            track("Dawid Podsiadło", "Małomiasteczkowy"),
            track("Artist A", "Intro"),
            track("Artist B", "Intro")
        )
        val wanted = listOf(
            WantedTrack("Queen", "Bohemian Rhapsody"),
            WantedTrack("Arahja", "Kult"), // swapped
            WantedTrack("Universal Music Polska", "Szampan"), // label channel, unique exact title
            WantedTrack("Dawid Podsiadlo", "Malomiasteczkowy"), // no diacritics
            WantedTrack("Label", "Intro"), // ambiguous title, wrong artist
            WantedTrack("Metallica", "One"),
            WantedTrack("", "", "dQw4w9WgXcQ")
        )
        val result = YouTubeTrackImport.match(wanted, library)
        assertEquals("Bohemian Rhapsody (Remastered 2011)", result[0].track?.title)
        assertEquals("Arahja", result[1].track?.title)
        assertEquals("Szampan", result[2].track?.title)
        assertEquals("Małomiasteczkowy", result[3].track?.title)
        assertNull(result[4].track)
        assertNull(result[5].track)
        assertNull(result[6].track)
        assertTrue(result[0].confidence >= 90)
    }

    @Test
    fun recognisesSharedPlaylists() {
        assertTrue(YouTubeTrackImport.isPlaylistShare("https://music.youtube.com/playlist?list=PLabcdefghijklmnop&si=x"))
        assertTrue(YouTubeTrackImport.isPlaylistShare("https://www.youtube.com/playlist?list=OLAK5uy_abcdefghijk"))
        assertTrue(!YouTubeTrackImport.isPlaylistShare("https://www.youtube.com/watch?v=dQw4w9WgXcQ&list=PLabcdefghijklmnop"))
        assertTrue(!YouTubeTrackImport.isPlaylistShare("https://www.youtube.com/playlist?list=RDdQw4w9WgXcQ"))
        assertTrue(!YouTubeTrackImport.isPlaylistShare("https://example.com/playlist?list=PLabcdefghijklmnop"))
    }

    @Test
    fun emptyLibraryMatchesNothing() {
        assertTrue(YouTubeTrackImport.match(listOf(WantedTrack("A", "B")), emptyList()).none { it.found })
    }
}
