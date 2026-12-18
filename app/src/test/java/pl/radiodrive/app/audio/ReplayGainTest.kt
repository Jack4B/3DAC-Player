package pl.radiodrive.app.audio

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ReplayGainTest {

    @Test
    fun parsesVorbisId3AndItunesKeys() {
        val info = ReplayGain.parse(
            listOf(
                "REPLAYGAIN_TRACK_GAIN" to "-7.35 dB",
                "replaygain_track_peak" to "0.988",
                "----:com.apple.iTunes:replaygain_album_gain" to "-6,10 dB",
                "REPLAYGAIN_ALBUM_PEAK" to "1.000000"
            )
        )
        assertEquals(-7.35, info.trackGainDb!!, 1e-9)
        assertEquals(0.988, info.trackPeak!!, 1e-9)
        assertEquals(-6.10, info.albumGainDb!!, 1e-9)
        assertEquals(1.0, info.albumPeak!!, 1e-9)
    }

    @Test
    fun convertsOpusR128ToReplayGainReference() {
        // -1280 / 256 = -5 dB relative to -23 LUFS -> 0 dB relative to -18 LUFS
        val info = ReplayGain.parse(listOf("R128_TRACK_GAIN" to "-1280"))
        assertEquals(0.0, info.trackGainDb!!, 1e-9)
        assertNull(info.albumGainDb)
    }

    @Test
    fun albumModeFallsBackAndClipProtectionCapsBoost() {
        val info = ReplayGainInfo(trackGainDb = 4.0, trackPeak = 0.8)
        // album mode, no album tags -> track values; peak 0.8 allows at most +1.94 dB
        val gain = ReplayGain.computeGainDb(info, ReplayGainMode.ALBUM)
        assertEquals(1.938, gain, 1e-3)
        assertEquals(0.0, ReplayGain.computeGainDb(info, ReplayGainMode.OFF), 0.0)
        val noClip = ReplayGain.computeGainDb(info, ReplayGainMode.TRACK, preventClipping = false)
        assertEquals(4.0, noClip, 1e-9)
    }

    @Test
    fun untaggedFilesUseFallbackAndPreampApplies() {
        assertEquals(-6.0, ReplayGain.computeGainDb(ReplayGainInfo(), ReplayGainMode.TRACK, untaggedGainDb = -6.0), 1e-9)
        val g = ReplayGain.computeGainDb(ReplayGainInfo(trackGainDb = -8.0), ReplayGainMode.TRACK, preampDb = 3.0)
        assertEquals(-5.0, g, 1e-9)
        assertTrue(ReplayGainInfo().isEmpty)
    }
}
