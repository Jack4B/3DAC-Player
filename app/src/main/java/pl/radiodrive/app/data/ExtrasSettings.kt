package pl.radiodrive.app.data

import org.json.JSONObject

/** Per-podcast preferences: playback, notifications and which episodes to show. */
data class PodcastPrefs(
    val speed: Float = 1.0f,
    val skipIntroSec: Int = 0,
    /** New-episode notifications for this podcast (the global switch still applies). */
    val notify: Boolean = true,
    /** YouTube channels: which of the channel's lists to follow (at least one is on). */
    val ytVideos: Boolean = true,
    /** Past live streams (shows like "Godzina Zero" are published only this way). */
    val ytLive: Boolean = true,
    val ytShorts: Boolean = false,
    /** Comma-separated words: when set, only episodes whose title has one of them. */
    val include: String = "",
    /** Comma-separated words: episodes whose title has one of them are hidden. */
    val exclude: String = ""
)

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
    /** "Nowe" inbox: when each podcast was followed (its episodes after that are new). */
    val podcastSubscribedAt: Map<String, Long> = emptyMap(),
    /** When the inbox started (first run of 3.5); 0 until then. */
    val podcastInboxSinceMs: Long = 0L,
    /** Episodes skipped from the inbox (audio urls, newest last). */
    val podcastDismissed: List<String> = emptyList(),
    /** Last time the "Nowe odcinki" page was opened, for the "since your last visit" line. */
    val podcastLastVisitMs: Long = 0L,
    /** New episodes older than this many days leave the inbox on their own; 0 = never. */
    val podcastAutoHideDays: Int = PodcastInbox.DEFAULT_AUTO_HIDE_DAYS,
    /** One daily summary notification instead of one per podcast. */
    val podcastDigest: Boolean = false,
    val podcastLastDigestMs: Long = 0L,
    /** Skip community-marked parts (sponsor reads…) of YouTube episodes. */
    val sponsorBlock: Boolean = true,
    val sponsorBlockCategories: List<String> = SponsorBlock.DEFAULT_CATEGORIES.toList(),
    /** After an episode started anywhere, play on with "Do posłuchania" (not the podcast's older episodes). */
    val podcastContinueQueue: Boolean = true,
    /** YouTube Data API key for search (optional; without one the public results page is read). */
    val youtubeApiKey: String = "",
    /** Signed in to YouTube (Google) for the subscriptions list; the token itself is not stored. */
    val ytConnected: Boolean = false,
    /** Channel ids seen in the last subscriptions check, to point out new ones. */
    val ytKnownChannels: List<String> = emptyList(),
    val ytLastCheckMs: Long = 0L,
    /** How "Twoje podcasty" is ordered: one of [PodcastLibrary.SORT_MODES]. */
    val podcastSort: String = PodcastLibrary.SORT_CUSTOM,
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
            podcastPrefs.forEach { (k, v) ->
                put(
                    k,
                    JSONObject().put("s", v.speed.toDouble()).put("i", v.skipIntroSec)
                        .put("n", v.notify).put("yv", v.ytVideos).put("yl", v.ytLive).put("ys", v.ytShorts)
                        .put("in", v.include).put("ex", v.exclude)
                )
            }
        })
        .put("podSeen", JSONObject().apply { podcastLastSeenMs.forEach { (k, v) -> put(k, v) } })
        .put("xfade", trueCrossfade)
        .put("autoEq", JSONObject().apply { autoEqByDevice.forEach { (k, v) -> put(k, v) } })
        .put("tshift", radioTimeshift)
        .put("salon", salon.encode())
        .put("hear", hearing.encode())
        .put("recs", pl.radiodrive.app.alarm.RecordingSchedule.encodeList(recordings))
        .put("podQ", PodcastQueue.encode(podcastQueue))
        .put("podSort", podcastSort)
        .put("podSubAt", JSONObject().apply { podcastSubscribedAt.forEach { (k, v) -> put(k, v) } })
        .put("podInbox", podcastInboxSinceMs)
        .put("podDismissed", org.json.JSONArray(podcastDismissed))
        .put("podVisit", podcastLastVisitMs)
        .put("podHide", podcastAutoHideDays)
        .put("podDigest", podcastDigest)
        .put("podDigestAt", podcastLastDigestMs)
        .put("sbOn", sponsorBlock)
        .put("sbCats", org.json.JSONArray(sponsorBlockCategories))
        .put("podContQ", podcastContinueQueue)
        .put("ytApiKey", youtubeApiKey)
        .put("ytConn", ytConnected)
        .put("ytKnown", org.json.JSONArray(ytKnownChannels))
        .put("ytCheck", ytLastCheckMs)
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
                            speed = (v?.optDouble("s", 1.0) ?: 1.0).toFloat().coerceIn(0.5f, 3.0f),
                            skipIntroSec = (v?.optInt("i") ?: 0).coerceIn(0, 600),
                            notify = v?.optBoolean("n", true) ?: true,
                            ytVideos = v?.optBoolean("yv", true) ?: true,
                            ytLive = v?.optBoolean("yl", true) ?: true,
                            // 3.3.0 stored only "no Shorts" ("ns")
                            ytShorts = v?.optBoolean("ys", v.optBoolean("ns", true).not()) ?: false,
                            include = v?.optString("in").orEmpty().take(200),
                            exclude = v?.optString("ex").orEmpty().take(200)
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
                    podcastSort = o.optString("podSort").takeIf { it in PodcastLibrary.SORT_MODES } ?: PodcastLibrary.SORT_CUSTOM,
                    podcastSubscribedAt = o.optJSONObject("podSubAt")?.let { m -> m.keys().asSequence().associateWith { m.optLong(it) } }.orEmpty(),
                    podcastInboxSinceMs = o.optLong("podInbox"),
                    podcastDismissed = o.optJSONArray("podDismissed")?.let { a -> (0 until a.length()).map { a.optString(it) }.filter { it.isNotBlank() } }.orEmpty(),
                    podcastLastVisitMs = o.optLong("podVisit"),
                    podcastAutoHideDays = o.optInt("podHide", PodcastInbox.DEFAULT_AUTO_HIDE_DAYS).let { if (it in PodcastInbox.AUTO_HIDE_CHOICES) it else PodcastInbox.DEFAULT_AUTO_HIDE_DAYS },
                    podcastDigest = o.optBoolean("podDigest"),
                    podcastLastDigestMs = o.optLong("podDigestAt"),
                    sponsorBlock = o.optBoolean("sbOn", true),
                    sponsorBlockCategories = o.optJSONArray("sbCats")
                        ?.let { a -> (0 until a.length()).map { a.optString(it) }.filter { k -> SponsorBlock.Category.entries.any { it.key == k } } }
                        ?: SponsorBlock.DEFAULT_CATEGORIES.toList(),
                    podcastContinueQueue = o.optBoolean("podContQ", true),
                    youtubeApiKey = o.optString("ytApiKey"),
                    ytConnected = o.optBoolean("ytConn"),
                    ytKnownChannels = o.optJSONArray("ytKnown")?.let { a -> (0 until a.length()).map { a.optString(it) }.filter { it.isNotBlank() } }.orEmpty(),
                    ytLastCheckMs = o.optLong("ytCheck"),
                    syncUri = o.optString("syncUri"),
                    syncAuto = o.optBoolean("syncAuto", true),
                    lastSyncMs = o.optLong("syncLast"),
                    lastSyncResult = o.optString("syncRes")
                )
            }.getOrDefault(ExtrasSettings())
        }
    }
}
