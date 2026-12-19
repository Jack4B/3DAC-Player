package pl.radiodrive.app.data

import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ListenBrainzPayloadTest {
    private val listen = LbListen("Kult", "Arahja", "Kaseta", 245_000, 1_700_000_000)

    @Test
    fun scrobbleThreshold() {
        assertFalse(ListenBrainzPayload.isScrobbleDue(100_000, 245_000))
        assertTrue(ListenBrainzPayload.isScrobbleDue(122_500, 245_000))
        assertTrue(ListenBrainzPayload.isScrobbleDue(240_000, 900_000)) // 4 minutes cap
        assertFalse(ListenBrainzPayload.isScrobbleDue(20_000, 25_000)) // too short
    }

    @Test
    fun payloadShapes() {
        val now = JSONObject(ListenBrainzPayload.playingNow(listen))
        assertEquals("playing_now", now.getString("listen_type"))
        assertFalse(now.getJSONArray("payload").getJSONObject(0).has("listened_at"))
        val single = JSONObject(ListenBrainzPayload.listens(listOf(listen)))
        assertEquals("single", single.getString("listen_type"))
        val item = single.getJSONArray("payload").getJSONObject(0)
        assertEquals(1_700_000_000L, item.getLong("listened_at"))
        assertEquals("Arahja", item.getJSONObject("track_metadata").getString("track_name"))
        assertEquals("import", JSONObject(ListenBrainzPayload.listens(listOf(listen, listen))).getString("listen_type"))
    }

    @Test
    fun queueRoundTrip() {
        assertEquals(listOf(listen), ListenBrainzPayload.decodeQueue(ListenBrainzPayload.encodeQueue(listOf(listen))))
        assertEquals(emptyList<LbListen>(), ListenBrainzPayload.decodeQueue("[{\"a\":\"\",\"t\":\"x\",\"at\":1}]"))
    }
}
