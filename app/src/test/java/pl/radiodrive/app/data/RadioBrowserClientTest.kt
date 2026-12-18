package pl.radiodrive.app.data

import org.junit.Assert.assertEquals
import org.junit.Test

class RadioBrowserClientTest {

    @Test
    fun parsesValidStationsFiltersBrokenAndDeduplicatesUrls() {
        val json = """
            [
              {
                "stationuuid": "id-1",
                "name": "Chillizet",
                "url_resolved": "https://ch.cdn.eurozet.pl/chi-net.mp3",
                "countrycode": "PL",
                "tags": "chillout, jazz, lounge, polish",
                "codec": "MP3",
                "bitrate": 128,
                "favicon": "https://example.com/chi.png",
                "lastcheckok": 1,
                "votes": 500
              },
              {
                "stationuuid": "id-dup",
                "name": "Chillizet Duplicate",
                "url_resolved": "https://ch.cdn.eurozet.pl/chi-net.mp3",
                "countrycode": "PL",
                "lastcheckok": 1
              },
              {
                "stationuuid": "id-broken",
                "name": "Dead Station",
                "url_resolved": "https://dead.example.com/stream.mp3",
                "countrycode": "PL",
                "lastcheckok": 0
              }
            ]
        """.trimIndent()

        val parsed = RadioBrowserClient.parseStationsJson(json)
        assertEquals(1, parsed.size)
        assertEquals("Chillizet", parsed.first().name)
        assertEquals("chillout · jazz · lounge", parsed.first().tags)
        assertEquals(128, parsed.first().bitrate)
    }
}
