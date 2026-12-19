package pl.radiodrive.app.data

import org.json.JSONObject

/** Per-podcast playback preferences. */
data class PodcastPrefs(val speed: Float = 1.0f, val skipIntroSec: Int = 0)

/**
 * Settings added in 2.9 (automatic backup, goals, weekly summary, podcast automation, AutoEQ),
 * stored as one JSON value so they travel with backups without touching the large AppSettings.
 */
data class ExtrasSettings(
    val autoBackupEnabled: Boolean = false,
    val autoBackupTreeUri: String = "",
    val lastAutoBackupMs: Long = 0L,
    val lastAutoBackupResult: String = "",
    val dailyGoalMin: Int = 0,
    val weeklySummary: Boolean = true,
    val lastWeeklySummaryKey: String = "",
    val podcastNotify: Boolean = true,
    val podcastAutoDownload: Boolean = false,
    val podcastAutoDownloadCount: Int = 2,
    val podcastPrefs: Map<String, PodcastPrefs> = emptyMap(),
    val podcastLastSeenMs: Map<String, Long> = emptyMap(),
    val trueCrossfade: Boolean = false,
    val autoEqByDevice: Map<String, String> = emptyMap(),
    val radioTimeshift: Boolean = false,
    val salon: SalonSettings = SalonSettings(),
    val hearing: HearingSettings = HearingSettings(),
    val recordings: List<pl.radiodrive.app.alarm.RecordingSchedule> = emptyList(),
    val podcastQueue: List<QueuedEpisode> = emptyList(),
    /** Shared progress file (a document the user picked, e.g. in Google Drive). */
    val syncUri: String = "",
    val syncAuto: Boolean = true,
    val lastSyncMs: Long = 0L,
    val lastSyncResult: String = ""
) {
    fun prefsFor(feedUrl: String): PodcastPrefs = podcastPrefs[feedUrl] ?: PodcastPrefs()

    fun encode(): String = JSONObject()
        .put("abOn", autoBackupEnabled)
        .put("abUri", autoBackupTreeUri)
        .put("abLast", lastAutoBackupMs)
        .put("abRes", lastAutoBackupResult)
        .put("goal", dailyGoalMin)
        .put("weekly", weeklySummary)
        .put("weeklyKey", lastWeeklySummaryKey)
        .put("podNotify", podcastNotify)
        .put("podDl", podcastAutoDownload)
        .put("podDlN", podcastAutoDownloadCount)
        .put("podPrefs", JSONObject().apply {
            podcastPrefs.forEach { (k, v) -> put(k, JSONObject().put("s", v.speed.toDouble()).put("i", v.skipIntroSec)) }
        })
        .put("podSeen", JSONObject().apply { podcastLastSeenMs.forEach { (k, v) -> put(k, v) } })
        .put("xfade", trueCrossfade)
        .put("autoEq", JSONObject().apply { autoEqByDevice.forEach { (k, v) -> put(k, v) } })
        .put("tshift", radioTimeshift)
        .put("salon", salon.encode())
        .put("hear", hearing.encode())
        .put("recs", pl.radiodrive.app.alarm.RecordingSchedule.encodeList(recordings))
        .put("podQ", PodcastQueue.encode(podcastQueue))
        .put("syncUri", syncUri)
        .put("syncAuto", syncAuto)
        .put("syncLast", lastSyncMs)
        .put("syncRes", lastSyncResult)
        .toString()

    companion object {
        fun decode(raw: String?): ExtrasSettings {
            if (raw.isNullOrBlank()) return ExtrasSettings()
            return runCatching {
                val o = JSONObject(raw)
                val pp = o.optJSONObject("podPrefs")
                val seen = o.optJSONObject("podSeen")
                val eq = o.optJSONObject("autoEq")
                ExtrasSettings(
                    autoBackupEnabled = o.optBoolean("abOn"),
                    autoBackupTreeUri = o.optString("abUri"),
                    lastAutoBackupMs = o.optLong("abLast"),
                    lastAutoBackupResult = o.optString("abRes"),
                    dailyGoalMin = o.optInt("goal").coerceIn(0, 600),
                    weeklySummary = o.optBoolean("weekly", true),
                    lastWeeklySummaryKey = o.optString("weeklyKey"),
                    podcastNotify = o.optBoolean("podNotify", true),
                    podcastAutoDownload = o.optBoolean("podDl"),
                    podcastAutoDownloadCount = o.optInt("podDlN", 2).coerceIn(1, 10),
                    podcastPrefs = pp?.keys()?.asSequence()?.associateWith { k ->
                        val v = pp.optJSONObject(k)
                        PodcastPrefs(
                            (v?.optDouble("s", 1.0) ?: 1.0).toFloat().coerceIn(0.5f, 3.0f),
                            (v?.optInt("i") ?: 0).coerceIn(0, 600)
                        )
                    }.orEmpty(),
                    podcastLastSeenMs = seen?.keys()?.asSequence()?.associateWith { seen.optLong(it) }.orEmpty(),
                    trueCrossfade = o.optBoolean("xfade"),
                    autoEqByDevice = eq?.keys()?.asSequence()?.associateWith { eq.optString(it) }.orEmpty(),
                    radioTimeshift = o.optBoolean("tshift"),
                    salon = SalonSettings.decode(o.optJSONObject("salon")),
                    hearing = HearingSettings.decode(o.optJSONObject("hear")),
                    recordings = pl.radiodrive.app.alarm.RecordingSchedule.decodeList(o.optJSONArray("recs")),
                    podcastQueue = PodcastQueue.decode(o.optJSONArray("podQ")),
                    syncUri = o.optString("syncUri"),
                    syncAuto = o.optBoolean("syncAuto", true),
                    lastSyncMs = o.optLong("syncLast"),
                    lastSyncResult = o.optString("syncRes")
                )
            }.getOrDefault(ExtrasSettings())
        }
    }
}
