package pl.radiodrive.app.data

import org.junit.Assert.assertEquals
import org.junit.Test
import pl.radiodrive.app.model.OfflineTrack

class PlaylistCodecTest {
    private fun track(uri: String, title: String, artist: String, file: String) = OfflineTrack(
        uriString = uri, title = title, artist = artist, album = "Album",
        folderUriString = "content://root", folderName = "Muzyka", fileName = file, durationMs = 185_000L
    )

    private val library = listOf(
        track("content://t/1", "Wehikuł czasu", "Dżem", "01 Wehikul czasu.flac"),
        track("content://t/2", "Kocham wolność", "Chłopcy z Placu Broni", "02 Kocham wolnosc.mp3"),
        track("content://t/3", "Autobiografia", "Perfect", "03 Autobiografia.flac")
    )

    @Test
    fun jsonRoundTrip() {
        val p = UserPlaylist("p1", "Na trasę", library.map { PlaylistCodec.entryOf(it) }, 1L, 2L)
        val decoded = PlaylistCodec.decode(PlaylistCodec.encode(listOf(p)))
        assertEquals(listOf(p), decoded)
        assertEquals(emptyList<UserPlaylist>(), PlaylistCodec.decode("not json"))
    }

    @Test
    fun resolvesByUriThenFileNameThenArtistTitle() {
        val entries = listOf(
            PlaylistEntry("content://t/3"),
            PlaylistEntry("/sdcard/Music/02 Kocham wolnosc.mp3"),
            PlaylistEntry("content://other-phone/x", title = "wehikul czasu", artist = "DZEM"),
            PlaylistEntry("content://missing", title = "Nie ma", artist = "Nikt")
        )
        val resolved = PlaylistCodec.resolve(entries, library)
        assertEquals(listOf("content://t/3", "content://t/2", "content://t/1"), resolved.map { it.uriString })
    }

    @Test
    fun m3uExportImportRoundTrip() {
        val m3u = PlaylistCodec.toM3u("Ulubione 80s", library)
        val parsed = PlaylistCodec.parseM3u(m3u, "plik")
        assertEquals("Ulubione 80s", parsed.name)
        assertEquals(3, parsed.entries.size)
        assertEquals("Dżem", parsed.entries[0].artist)
        assertEquals(185_000L, parsed.entries[0].durationMs)
        assertEquals(library.map { it.uriString }, PlaylistCodec.resolve(parsed.entries, library).map { it.uriString })
    }

    @Test
    fun importsForeignM3uWithRelativePaths() {
        val text = "\uFEFF#EXTM3U\r\n#EXTINF:240,Perfect - Autobiografia\r\nRock\\03 Autobiografia.flac\r\nmusic/01 Wehikul czasu.flac\r\n"
        val parsed = PlaylistCodec.parseM3u(text, "Import")
        assertEquals("Import", parsed.name)
        assertEquals(listOf("content://t/3", "content://t/1"), PlaylistCodec.resolve(parsed.entries, library).map { it.uriString })
    }
}
