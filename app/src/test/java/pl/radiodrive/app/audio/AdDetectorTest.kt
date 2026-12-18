package pl.radiodrive.app.audio

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class AdDetectorTest {

    private val defaultKeywords =
        "ad,reklama,reklamy,blok reklamowy,autopromocja,ogloszenie,sponsor,spot,komunikat,promocja"

    @Test
    fun detectsRevmaRadio357PreRollEvenOnAdFreeStation() {
        val detector = AdDetector()
        val raw = "StreamTitle='AD';"
        val result = detector.evaluate(
            stationName = "Radio 357",
            isStationAdFree = true,
            rawTitle = "AD",
            rawArtist = null,
            keywordsCsv = defaultKeywords,
            rawIcyMetadata = raw
        )
        assertTrue(result.isAd)
        assertTrue(result.isExplicitMarker)
    }

    @Test
    fun allowsRadio357CleanBroadcastTitleAfterPreRoll() {
        val detector = AdDetector()
        val raw = "StreamTitle='Radio 357 - Najlepszy radiowy adres na świecie!';"
        val result = detector.evaluate(
            stationName = "Radio 357",
            isStationAdFree = true,
            rawTitle = "Radio 357 - Najlepszy radiowy adres na świecie!",
            rawArtist = null,
            keywordsCsv = defaultKeywords,
            rawIcyMetadata = raw
        )
        assertFalse(result.isAd)
    }

    @Test
    fun detectsRmfClassicAdswizzPreRollAndExtractsDuration() {
        val raw = "StreamTitle='';StreamUrl='';adw_ad='true';durationMilliseconds='30046';adId='40494';insertionType='preroll';"
        val result = AdDetector.detectExplicitStreamAd(rawIcyMetadata = raw, streamTitle = "")
        assertTrue(result.isAd)
        assertTrue(result.isPreRoll)
        assertEquals(30046L, result.durationMs)
    }

    @Test
    fun detectsRmfInteriaStartAndStopAdBreakSignals() {
        val detector = AdDetector()
        val start = detector.evaluate(
            stationName = "RMF Classic",
            isStationAdFree = false,
            rawTitle = "START_AD_BREAK",
            rawArtist = null,
            keywordsCsv = defaultKeywords,
            rawIcyMetadata = "StreamTitle='START_AD_BREAK';"
        )
        assertTrue(start.isAd)
        assertEquals(AdSignal.AD_START, start.signal)

        val stop = detector.evaluate(
            stationName = "RMF Classic",
            isStationAdFree = false,
            rawTitle = "STOP_AD_BREAK",
            rawArtist = null,
            keywordsCsv = defaultKeywords,
            rawIcyMetadata = "StreamTitle='STOP_AD_BREAK';"
        )
        assertFalse(stop.isAd)
        assertEquals(AdSignal.AD_END, stop.signal)
    }

    @Test
    fun doesNotFalseTriggerAdKeywordInsidePolishWords() {
        val detector = AdDetector()
        val result = detector.evaluate(
            stationName = "RMF Classic",
            isStationAdFree = false,
            rawTitle = "Radiohead - Paranoid Android",
            rawArtist = null,
            keywordsCsv = defaultKeywords
        )
        assertFalse(result.isAd)
    }

    @Test
    fun detectsPolishAdKeywordWithDiacritics() {
        val detector = AdDetector()
        val result = detector.evaluate(
            stationName = "RMF Classic",
            isStationAdFree = false,
            rawTitle = "Ogłoszenie nadawcy - Blok reklamowy",
            rawArtist = null,
            keywordsCsv = defaultKeywords
        )
        assertTrue(result.isAd)
    }

    @Test
    fun detectsCommercialTransitionWhenMetadataDropsToStationNameAfterSong() {
        val detector = AdDetector()
        val song = detector.evaluate(
            stationName = "Radio ZET",
            isStationAdFree = false,
            rawTitle = "Dawid Podsiadło - Małomiasteczkowy",
            rawArtist = null,
            keywordsCsv = defaultKeywords
        )
        assertFalse(song.isAd)

        val adBreak = detector.evaluate(
            stationName = "Radio ZET",
            isStationAdFree = false,
            rawTitle = "Radio ZET",
            rawArtist = null,
            keywordsCsv = defaultKeywords
        )
        assertTrue(adBreak.isAd)
    }

    @Test
    fun findsAdtsAudioFrameSyncOffsetAfterPreRollDrain() {
        val bytes = byteArrayOf(0x12, 0x34, 0x56, 0xFF.toByte(), 0xF1.toByte(), 0x50, 0x80.toByte())
        assertEquals(3, AdStrippingIcyDataSource.findAudioFrameSyncOffset(bytes, bytes.size))
    }
}
