package pl.radiodrive.app.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import pl.radiodrive.app.model.Audiobook
import pl.radiodrive.app.model.AudiobookChapter
import pl.radiodrive.app.model.OfflineGroup
import pl.radiodrive.app.model.OfflineTrack
import pl.radiodrive.app.model.SavedRadioTrack
import pl.radiodrive.app.system.AudioOutputRouteInfo
import pl.radiodrive.app.system.ShizukuBridgeManager

class SmartFeaturesAndShizukuTest {

    @Test
    fun smartCommuteMatchesAudiobookChaptersAccountingForSpeedAndFullAlbums() {
        val book = Audiobook(
            id = "b1",
            title = "Diuna",
            author = "Frank Herbert",
            rootFolderUri = "u://books",
            rootFolderName = "Książki",
            chapters = listOf(
                AudiobookChapter("c0", "b1", "Rozdział 1", 0, 15 * 60_000L),
                AudiobookChapter("c1", "b1", "Rozdział 2", 1, 15 * 60_000L),
                AudiobookChapter("c2", "b1", "Rozdział 3", 2, 30 * 60_000L)
            ),
            currentChapterIndex = 0,
            currentPositionMs = 0L,
            playbackSpeed = 1.5f
        )
        // At 1.5x speed, ch0 + ch1 (30m raw) = 20m effective; ch0 + ch1 + ch2 (60m raw) = 40m effective
        val fittingAlbum = OfflineGroup(
            id = "alb1",
            title = "Dark Side of the Moon",
            subtitle = "Pink Floyd",
            tracks = listOf(
                OfflineTrack("t1", "Time", "Pink Floyd", "Dark Side of the Moon", 1, "f", "Music", durationMs = 42 * 60_000L, fileName = "01.flac")
            )
        )
        val tooLongAlbum = OfflineGroup(
            id = "alb2",
            title = "Mega Compilation",
            subtitle = "Various",
            tracks = listOf(
                OfflineTrack("t2", "Long", "Various", "Mega Compilation", 1, "f", "Music", durationMs = 180 * 60_000L, fileName = "02.mp3")
            )
        )

        val plan45 = SmartLibraryEngine.matchForDriveMinutes(
            driveMinutes = 45,
            audiobooks = listOf(book),
            albumGroups = listOf(fittingAlbum, tooLongAlbum)
        )

        assertEquals(1, plan45.books.size)
        assertEquals(40, plan45.books.first().estimatedMinutes)
        assertTrue(plan45.books.first().badgeLabel.contains("Dokończysz"))

        assertEquals(1, plan45.albums.size)
        assertEquals("Dark Side of the Moon", plan45.albums.first().group.title)
        assertEquals(42, plan45.albums.first().durationMinutes)
    }

    @Test
    fun radioToOfflineCrossMatcherNormalizesDiacriticsAndPrefersFlacOverMp3() {
        val tracks = listOf(
            OfflineTrack("u_mp3", "Długość dźwięku samotności", "Myslovitz", "Miłość w czasach popkultury", 1, "f", "Music", fileName = "01.mp3"),
            OfflineTrack("u_flac", "Długość dźwięku samotności (Remastered)", "Myslovitz", "Miłość w czasach popkultury", 1, "f", "Music", fileName = "01.flac"),
            OfflineTrack("u_other", "Bohemian Rhapsody", "Queen", "A Night at the Opera", 1, "f", "Music", fileName = "02.flac")
        )

        val match = SmartLibraryEngine.findOfflineMatchForRadioTrack(
            rawRadioLine = "Myslovitz - Dlugosc dzwieku samotnosci (Radio Edit)",
            allTracks = tracks
        )
        assertNotNull(match)
        assertEquals("u_flac", match?.track?.uriString)
        assertTrue(match?.isLossless == true)
        assertEquals("FLAC", match?.formatTag)

        val noMatch = SmartLibraryEngine.findOfflineMatchForRadioTrack(
            rawRadioLine = "Nieznany Artysta - Zupełnie Inny Utwór",
            allTracks = tracks
        )
        assertNull(noMatch)
    }

    @Test
    fun sleepFadeVolumeRampsSmoothlyAndMonotonicallyDownToZero() {
        assertEquals(1f, SmartLibraryEngine.computeSleepFadeVolume(60, 30), 0.0001f)
        assertEquals(1f, SmartLibraryEngine.computeSleepFadeVolume(30, 30), 0.0001f)
        val v20 = SmartLibraryEngine.computeSleepFadeVolume(20, 30)
        val v10 = SmartLibraryEngine.computeSleepFadeVolume(10, 30)
        val v1 = SmartLibraryEngine.computeSleepFadeVolume(1, 30)
        val v0 = SmartLibraryEngine.computeSleepFadeVolume(0, 30)

        assertTrue(v20 < 1f && v20 > v10)
        assertTrue(v10 > v1 && v1 > 0f)
        assertEquals(0f, v0, 0.0001f)
    }

    @Test
    fun radarPlaylistFormatterBuildsNumberedExport() {
        val text = SmartLibraryEngine.formatRadarPlaylistText(
            listOf(
                SavedRadioTrack("1", "Radio 357", "Daria Zawiałow - Złamane serce", 1_750_000_000_000L),
                SavedRadioTrack("2", "Radio Nowy Świat", "Dawid Podsiadło - Małomiasteczkowy", 1_750_000_000_000L)
            )
        )
        assertTrue(text.contains("3DAC Player · Zapisane z radia (2 utwory)"))
        assertTrue(text.contains("1. Daria Zawiałow - Złamane serce"))
        assertTrue(text.contains("2. Dawid Podsiadło - Małomiasteczkowy"))
    }

    @Test
    fun shizukuAudioDumpParserExtractsLdacAndAptxHdMetadata() {
        val ldacDump = """
            ===BT===
              mCurrentCodecConfig: {codecName:LDAC, mCodecType:4, mSampleRate:SAMPLE_RATE_96000, mBitsPerSample:BITS_PER_SAMPLE_24}
            ===AF===
              HAL format: PCM_24_BIT, sampleRate=96000
        """.trimIndent()

        val ldacRoute = ShizukuBridgeManager.parseAudioHardwareDump(
            ldacDump,
            fallback = AudioOutputRouteInfo(routeName = "Sony WH-1000XM5", deviceTypeLabel = "Bluetooth A2DP")
        )
        assertEquals("LDAC Hi-Res", ldacRoute.bluetoothCodec)
        assertEquals("96 kHz", ldacRoute.sampleRateLabel)
        assertEquals("24-bit", ldacRoute.bitDepthLabel)
        assertEquals("LDAC Hi-Res · 96 kHz · 24-bit", ldacRoute.toCompactBadge())

        val aptxDump = """
            ===BT===
              Codec: aptX HD (48 kHz, 24-bit)
            ===AF===
        """.trimIndent()
        val aptxRoute = ShizukuBridgeManager.parseAudioHardwareDump(aptxDump)
        assertEquals("aptX HD", aptxRoute.bluetoothCodec)
        assertEquals("48 kHz", aptxRoute.sampleRateLabel)
        assertEquals("24-bit", aptxRoute.bitDepthLabel)
    }
}
