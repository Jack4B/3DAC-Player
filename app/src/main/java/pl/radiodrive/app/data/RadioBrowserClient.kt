package pl.radiodrive.app.data

import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import pl.radiodrive.app.model.RemoteStationResult
import pl.radiodrive.app.util.AppHttp

/**
 * Client for the open, community-maintained Radio Browser API (radio-browser.info).
 * Lets the user search and selectively add individual Polish or international stations.
 */
class RadioBrowserClient {

    private val mirrors = listOf(
        "https://de1.api.radio-browser.info",
        "https://at1.api.radio-browser.info",
        "https://nl1.api.radio-browser.info"
    )

    suspend fun searchStations(
        query: String,
        countryCode: String? = "PL",
        tag: String? = null,
        limit: Int = 35
    ): Result<List<RemoteStationResult>> = withContext(Dispatchers.IO) {
        val params = buildList {
            add("hidebroken=true")
            add("order=clickcount")
            add("reverse=true")
            add("limit=$limit")
            if (!countryCode.isNullOrBlank() && !countryCode.equals("ALL", ignoreCase = true)) {
                add("countrycode=${URLEncoder.encode(countryCode.uppercase(), "UTF-8")}")
            }
            if (query.isNotBlank()) {
                add("name=${URLEncoder.encode(query.trim(), "UTF-8")}")
            }
            if (!tag.isNullOrBlank()) {
                add("tag=${URLEncoder.encode(tag.trim().lowercase(), "UTF-8")}")
            }
        }.joinToString("&")

        var lastError: Throwable? = null
        for (base in mirrors) {
            val url = "$base/json/stations/search?$params"
            val attempt = runCatching {
                val body = httpGet(url)
                parseStationsJson(body)
            }
            if (attempt.isSuccess) {
                return@withContext attempt
            } else {
                lastError = attempt.exceptionOrNull()
            }
        }
        Result.failure(lastError ?: IllegalStateException("Nie udało się połączyć z katalogiem stacji."))
    }

    private fun httpGet(urlStr: String): String {
        val conn = (URL(urlStr).openConnection() as HttpURLConnection).apply {
            connectTimeout = 6_000
            readTimeout = 8_000
            requestMethod = "GET"
            setRequestProperty("User-Agent", AppHttp.USER_AGENT)
            setRequestProperty("Accept", "application/json")
        }
        return try {
            val code = conn.responseCode
            if (code in 200..299) {
                conn.inputStream.bufferedReader().use { it.readText() }
            } else {
                throw IllegalStateException("HTTP $code")
            }
        } finally {
            conn.disconnect()
        }
    }

    companion object {
        internal fun parseStationsJson(jsonText: String): List<RemoteStationResult> {
            val array = JSONArray(jsonText)
            val seenUrls = HashSet<String>()
            val out = mutableListOf<RemoteStationResult>()

            for (i in 0 until array.length()) {
                val obj = array.optJSONObject(i) ?: continue
                val lastCheckOk = obj.optInt("lastcheckok", 1)
                if (lastCheckOk == 0) continue

                val url = obj.optString("url_resolved").ifBlank { obj.optString("url") }.trim()
                val name = obj.optString("name").trim()
                if (url.isBlank() || name.isBlank() || !url.startsWith("http")) continue
                if (!seenUrls.add(url.lowercase())) continue

                out.add(
                    RemoteStationResult(
                        stationUuid = obj.optString("stationuuid").ifBlank { "${name.hashCode()}_$i" },
                        name = name,
                        streamUrl = url,
                        countryCode = obj.optString("countrycode").uppercase(),
                        tags = obj.optString("tags")
                            .split(',')
                            .map { it.trim() }
                            .filter { it.isNotEmpty() }
                            .take(3)
                            .joinToString(" · "),
                        codec = obj.optString("codec").uppercase().ifBlank { "STREAM" },
                        bitrate = obj.optInt("bitrate", 0),
                        faviconUrl = obj.optString("favicon").trim(),
                        votes = obj.optInt("votes", 0)
                    )
                )
            }
            return out
        }
    }
}
