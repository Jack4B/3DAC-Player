package pl.radiodrive.app.audio

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import pl.radiodrive.app.model.AppSettings
import pl.radiodrive.app.model.CarTileItem
import pl.radiodrive.app.model.CarTileType
import pl.radiodrive.app.model.EqPreset
import pl.radiodrive.app.model.PlaybackSource

class AudioDspAndHistoryTest {

    @Before
    fun resetHistory() {
        PlaybackEngineBridge.clearRadioHistory()
    }

    @Test
    fun mapBandGainDbDirectFiveBandMapping() {
        val gains = listOf(4f, 2f, 0f, -1f, 3f)
        for (i in 0 until 5) {
            assertEquals(gains[i], AudioDspController.mapBandGainDb(i, 5, gains), 0.001f)
        }
    }

    @Test
    fun mapBandGainDbHandlesNonFiveBandHardwareAndEdgeCases() {
        val gains = listOf(4f, 2f, 0f, -1f, 3f)
        // 3-band hardware maps endpoints and center
        assertEquals(4f, AudioDspController.mapBandGainDb(0, 3, gains), 0.001f)
        assertEquals(0f, AudioDspController.mapBandGainDb(1, 3, gains), 0.001f)
        assertEquals(3f, AudioDspController.mapBandGainDb(2, 3, gains), 0.001f)
        // Empty / invalid guards
        assertEquals(0f, AudioDspController.mapBandGainDb(0, 5, emptyList()), 0.001f)
        assertEquals(0f, AudioDspController.mapBandGainDb(0, 0, gains), 0.001f)
    }

    @Test
    fun recordRadioHistoryDeduplicatesIgnoresNoiseAndCapsAtMax() {
        PlaybackEngineBridge.recordRadioHistory("Radio 357", "Radio 357")
        PlaybackEngineBridge.recordRadioHistory("Radio 357", "AD")
        assertEquals(0, PlaybackEngineBridge.radioHistory.value.size)

        PlaybackEngineBridge.recordRadioHistory("Radio 357", "Dawid Podsiadło - Małomiasteczkowy")
        PlaybackEngineBridge.recordRadioHistory("Radio 357", "dawid podsiadło - małomiasteczkowy")
        assertEquals(1, PlaybackEngineBridge.radioHistory.value.size)

        for (i in 1..(pl.radiodrive.app.data.RadioHistoryStore.MAX_ENTRIES + 10)) {
            PlaybackEngineBridge.recordRadioHistory("Radio 357", "Artysta $i - Utwór $i")
        }
        val history = PlaybackEngineBridge.radioHistory.value
        assertEquals(pl.radiodrive.app.data.RadioHistoryStore.MAX_ENTRIES, history.size)
        assertEquals("Artysta ${pl.radiodrive.app.data.RadioHistoryStore.MAX_ENTRIES + 10} - Utwór ${pl.radiodrive.app.data.RadioHistoryStore.MAX_ENTRIES + 10}", history.first().trackTitle)
    }

    @Test
    fun smartPerSourceAutoEqAdaptsBetweenAudiobookTalkRadioAndFlacMusic() {
        val settings = AppSettings(
            eqEnabled = true,
            autoSourceEqEnabled = true,
            eqPreset = EqPreset.BASS_BOOST,
            eqBandGainsDb = EqPreset.BASS_BOOST.bandGainsDb,
            bassBoostStrength = 700
        )

        val bookProfile = AudioDspController.resolveEffectiveProfile(PlaybackSource.AUDIOBOOK, false, settings)
        assertTrue(bookProfile.eqEnabled)
        assertEquals(EqPreset.VOCAL.bandGainsDb, bookProfile.bandGainsDb)
        assertEquals(0, bookProfile.bassBoostStrength)

        val talkRadio = AudioDspController.resolveEffectiveProfile(PlaybackSource.RADIO, true, settings)
        assertTrue(talkRadio.eqEnabled)
        assertTrue(talkRadio.bassBoostStrength <= 150)

        val flacMusic = AudioDspController.resolveEffectiveProfile(PlaybackSource.OFFLINE, false, settings)
        assertEquals(EqPreset.BASS_BOOST.bandGainsDb, flacMusic.bandGainsDb)
        assertEquals(700, flacMusic.bassBoostStrength)
    }

    @Test
    fun carTilesSerializeAndParseRoundTripCleanly() {
        val tiles = listOf(
            CarTileItem(CarTileType.STATION, "radio_357", "Radio 357"),
            CarTileItem(CarTileType.AUDIOBOOK, "book_1", "Wiedźmin"),
            CarTileItem(CarTileType.ALBUM, "album:discovery", "Discovery"),
            CarTileItem(CarTileType.FAVORITES_MUSIC, "favorites", "Ulubione")
        )
        val raw = CarTileItem.serializeList(tiles)
        assertEquals(tiles, CarTileItem.parseList(raw))
        assertEquals(emptyList<CarTileItem>(), CarTileItem.parseList(""))
    }
}
