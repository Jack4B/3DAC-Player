package pl.radiodrive.app.data

import org.json.JSONArray
import org.json.JSONObject
import pl.radiodrive.app.alarm.RecordingSchedule
import pl.radiodrive.app.model.AudiobookSortOrder
import pl.radiodrive.app.model.GlassEffects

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
    val exclude: String = "",
    /** User's group ("Historia"), blank = none. */
    val group: String = "",
    /** New episodes go to "Do posłuchania" on their own: one of [PodcastAutoQueue]'s modes. */
    val autoQueue: Int = PodcastAutoQueue.OFF,
    /** When that was switched on: only later episodes are queued. */
    val autoQueueSinceMs: Long = 0L,
    /** New episodes leave the inbox after this many days; -1 = the general setting, 0 = never. */
    val autoHideDays: Int = AUTO_HIDE_GENERAL,
    /** Ends an episode this much before its end (credits, adverts); 0 = plays to the end. */
    val skipOutroSec: Int = 0,
    /** Shortens long pauses in the speech (not for YouTube, whose own player sets the pace). */
    val skipSilence: Boolean = false,
    /** When the user last changed any of these (for the sync between phones); 0 = before 3.8.2. */
    val changedAtMs: Long = 0L
) {
    fun encode(): JSONObject = JSONObject().put("s", speed.toDouble()).put("i", skipIntroSec)
        .put("n", notify).put("yv", ytVideos).put("yl", ytLive).put("ys", ytShorts)
        .put("in", include).put("ex", exclude)
        .put("gr", group).put("aq", autoQueue).put("aqs", autoQueueSinceMs)
        .put("ah", autoHideDays).put("o", skipOutroSec).put("sil", skipSilence).put("at", changedAtMs)

    companion object {
        const val AUTO_HIDE_GENERAL = -1

        fun decode(v: JSONObject?): PodcastPrefs {
            if (v == null) return PodcastPrefs()
            return PodcastPrefs(
                speed = v.optDouble("s", 1.0).toFloat().coerceIn(0.5f, 3.0f),
                skipIntroSec = v.optInt("i").coerceIn(0, 600),
                notify = v.optBoolean("n", true),
                ytVideos = v.optBoolean("yv", true),
                ytLive = v.optBoolean("yl", true),
                // 3.3.0 stored only "no Shorts" ("ns")
                ytShorts = v.optBoolean("ys", v.optBoolean("ns", true).not()),
                include = v.optString("in").take(200),
                exclude = v.optString("ex").take(200),
                group = v.optString("gr").trim().take(PodcastGroups.MAX_NAME),
                autoQueue = v.optInt("aq").coerceIn(PodcastAutoQueue.OFF, PodcastAutoQueue.AT_FRONT),
                autoQueueSinceMs = v.optLong("aqs"),
                autoHideDays = v.optInt("ah", AUTO_HIDE_GENERAL).coerceIn(AUTO_HIDE_GENERAL, 365),
                skipOutroSec = v.optInt("o").coerceIn(0, 600),
                skipSilence = v.optBoolean("sil"),
                changedAtMs = v.optLong("at")
            )
        }
    }
}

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
    /** Space for downloaded episodes in MB, one of [PodcastDownloads.LIMITS_MB]; 0 = no limit. */
    val podcastDownloadLimitMb: Int = 0,
    /** With automatic downloads: also the start of "Słuchaj dalej". */
    val podcastPrefetchNext: Boolean = true,
    /** Episodes downloaded by hand: they stay until they are finished. */
    val podcastDownloadsKept: List<String> = emptyList(),
    /** Those of them that had been finished before: downloaded to be heard once more. */
    val podcastDownloadsAgain: List<String> = emptyList(),
    val audiobookSort: AudiobookSortOrder = AudiobookSortOrder.RECENT,
    /** Audiobook series corrected by hand (book id -> series and volume). */
    val bookSeries: Map<String, SeriesChoice> = emptyMap(),
    val podcastPrefs: Map<String, PodcastPrefs> = emptyMap(),
    val podcastLastSeenMs: Map<String, Long> = emptyMap(),
    val trueCrossfade: Boolean = false,
    val autoEqByDevice: Map<String, String> = emptyMap(),
    val radioTimeshift: Boolean = false,
    val salon: SalonSettings = SalonSettings(),
    val hearing: HearingSettings = HearingSettings(),
    val recordings: List<RecordingSchedule> = emptyList(),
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
    val inboxLayout: InboxLayout = InboxLayout(),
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
    /** Episodes put on "Do posłuchania" automatically, so one removed by hand does not come back. */
    val podcastAutoQueued: List<String> = emptyList(),
    /** For the sync: when "Do posłuchania" changed, and what was taken off it when. */
    val podcastQueueAtMs: Long = 0L,
    val podcastQueueRemoved: Map<String, Long> = emptyMap(),
    /** The user's own lists of episodes, and when the deleted ones were deleted (for the sync). */
    val podcastLists: List<EpisodeList> = emptyList(),
    val podcastListsRemoved: Map<Long, Long> = emptyMap(),
    /** The part of the Podcasts tab that was open last. */
    val podcastPage: PodcastPage = PodcastPage.LISTEN,
    /** Ids of deleted episode bookmarks, so another phone does not bring them back. */
    val podcastBookmarksDeleted: Set<Long> = emptySet(),
    /** Even out quiet and loud voices in podcasts. */
    val podcastLeveling: Boolean = false,
    /** "Dla Ciebie": suggestions from what is listened to, worked out on the phone. */
    val podcastForYou: Boolean = true,
    /** Last searches, see [PodcastSearchHistory]. */
    val podcastSearches: List<String> = emptyList(),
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
    val lastSyncResult: String = "",
    val glassEffects: GlassEffects = GlassEffects.FULL,
    /** Short vibrations of buttons and gestures. */
    val haptics: Boolean = true,
    /** The background of the player moves with the music. */
    val musicBackground: Boolean = true,
    /** "Na biurko" opens on its own on the charger. */
    val deskOnCharger: Boolean = false,
    /** The hint about "Na biurko" on the start screen was closed. */
    val deskHintHidden: Boolean = false,
    /** New versions of the app: what to do with them and what is known. */
    val updates: UpdateSettings = UpdateSettings(),
    /** The phone on which the battery warning was closed (a new phone has to be set up again). */
    val batteryHintHiddenOn: String = "",
    /** The parts of the Start screen: which ones and in what order. */
    val home: HomeLayout = HomeLayout(),
    /** Places left by a long jump in a book or an episode, newest first. */
    val places: List<Place> = emptyList(),
    /** Where someone probably fell asleep, until it has been asked about. */
    val asleep: AsleepPlace? = null,
    /** Ask in the morning whether to go back there. */
    val askAfterSleep: Boolean = true,
    /** Premieres and live streams to be told about when they start. */
    val premieres: List<PremiereReminder> = emptyList(),
    /** A premiere with a reminder also goes to the front of "Do posłuchania". */
    val premiereToQueue: Boolean = false,
    /** Song (its address) -> how much later its words are shown, in ms. */
    val lyricOffsets: Map<String, Int> = emptyMap()
) {
    fun prefsFor(feedUrl: String): PodcastPrefs = podcastPrefs[feedUrl] ?: PodcastPrefs()

    /**
     * Defaults are stored only when something was set before: "back to the defaults" is a change the
     * other phones need to hear about, unlike settings dropped with the podcast itself.
     */
    fun withPrefs(feedUrl: String, prefs: PodcastPrefs): ExtrasSettings =
        if (prefs == PodcastPrefs() && feedUrl !in podcastPrefs) this else copy(podcastPrefs = podcastPrefs + (feedUrl to prefs))

    fun withLyricOffset(trackUri: String, offsetMs: Int): ExtrasSettings {
        val rest = lyricOffsets - trackUri
        val limited = offsetMs.coerceIn(-LrcParser.MAX_OFFSET_MS, LrcParser.MAX_OFFSET_MS)
        return copy(lyricOffsets = if (limited == 0) rest else (rest.entries.toList().takeLast(499).associate { it.key to it.value } + (trackUri to limited)))
    }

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
        .put("podDlMb", podcastDownloadLimitMb)
        .put("podDlNext", podcastPrefetchNext)
        .put("podDlKept", JSONArray(podcastDownloadsKept))
        .put("podDlAgain", JSONArray(podcastDownloadsAgain))
        .put("bookSort", audiobookSort.name)
        .put("bookSer", JSONObject().apply {
            bookSeries.forEach { (id, c) -> put(id, JSONObject().put("s", c.series).apply { c.number?.let { put("n", it.toDouble()) } }) }
        })
        .put("podPrefs", JSONObject().apply {
            podcastPrefs.forEach { (k, v) ->
                put(k, v.encode())
            }
        })
        .put("podSeen", JSONObject().apply { podcastLastSeenMs.forEach { (k, v) -> put(k, v) } })
        .put("xfade", trueCrossfade)
        .put("autoEq", JSONObject().apply { autoEqByDevice.forEach { (k, v) -> put(k, v) } })
        .put("tshift", radioTimeshift)
        .put("salon", salon.encode())
        .put("hear", hearing.encode())
        .put("recs", RecordingSchedule.encodeList(recordings))
        .put("podQ", PodcastQueue.encode(podcastQueue))
        .put("podSort", podcastSort)
        .put("podSubAt", JSONObject().apply { podcastSubscribedAt.forEach { (k, v) -> put(k, v) } })
        .put("podInbox", podcastInboxSinceMs)
        .put("podDismissed", JSONArray(podcastDismissed))
        .put("podVisit", podcastLastVisitMs)
        .put("podHide", podcastAutoHideDays)
        .put("podNewView", inboxLayout.encode())
        .put("podDigest", podcastDigest)
        .put("podDigestAt", podcastLastDigestMs)
        .put("sbOn", sponsorBlock)
        .put("sbCats", JSONArray(sponsorBlockCategories))
        .put("podContQ", podcastContinueQueue)
        .put("ytApiKey", youtubeApiKey)
        .put("podAutoQ", JSONArray(podcastAutoQueued))
        .put("podQAt", podcastQueueAtMs)
        .put("podQGone", PodcastSync.encodeTimes(podcastQueueRemoved))
        .put("podLists", EpisodeLists.encode(podcastLists))
        .put("podPage", podcastPage.name)
        .put("podListsGone", EpisodeLists.encodeRemoved(podcastListsRemoved))
        .put("podBmGone", JSONArray(podcastBookmarksDeleted.toList()))
        .put("podLevel", podcastLeveling)
        .put("podForYou", podcastForYou)
        .put("podSearch", JSONArray(podcastSearches))
        .put("ytConn", ytConnected)
        .put("ytKnown", JSONArray(ytKnownChannels))
        .put("ytCheck", ytLastCheckMs)
        .put("syncUri", syncUri)
        .put("syncAuto", syncAuto)
        .put("syncLast", lastSyncMs)
        .put("syncRes", lastSyncResult)
        .put("glass", glassEffects.name)
        .put("haptics", haptics)
        .put("musicBg", musicBackground)
        .put("desk", deskOnCharger)
        .put("deskHint", deskHintHidden)
        .put("upd", updates.encode())
        .put("batHint", batteryHintHiddenOn)
        .put("homeOrder", home.encodeOrder())
        .put("homeHidden", home.encodeHidden())
        .put("places", PlaceHistory.encode(places))
        .put("asleep", asleep?.encode())
        .put("askSleep", askAfterSleep)
        .put("prem", Premieres.encode(premieres))
        .put("premQ", premiereToQueue)
        .put("lrcOff", JSONObject().apply { lyricOffsets.forEach { (k, v) -> put(k, v) } })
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
                    podcastDownloadLimitMb = o.optInt("podDlMb").takeIf { it in PodcastDownloads.LIMITS_MB } ?: 0,
                    podcastPrefetchNext = o.optBoolean("podDlNext", true),
                    audiobookSort = AudiobookSortOrder.entries.firstOrNull { it.name == o.optString("bookSort") } ?: AudiobookSortOrder.RECENT,
                    podcastDownloadsAgain = o.optJSONArray("podDlAgain")?.let { a -> (0 until a.length()).map { a.optString(it) }.filter { it.isNotBlank() } }.orEmpty(),
                    podcastDownloadsKept = o.optJSONArray("podDlKept")?.let { a -> (0 until a.length()).map { a.optString(it) }.filter { it.isNotBlank() } }.orEmpty(),
                    bookSeries = o.optJSONObject("bookSer")?.let { m ->
                        m.keys().asSequence().associateWith { id ->
                            val c = m.optJSONObject(id)
                            SeriesChoice(c?.optString("s").orEmpty(), c?.optDouble("n")?.takeIf { !it.isNaN() }?.toFloat())
                        }
                    }.orEmpty(),
                    podcastPrefs = pp?.keys()?.asSequence()?.associateWith { k ->
                        PodcastPrefs.decode(pp.optJSONObject(k))
                    }.orEmpty(),
                    podcastLastSeenMs = seen?.keys()?.asSequence()?.associateWith { seen.optLong(it) }.orEmpty(),
                    trueCrossfade = o.optBoolean("xfade"),
                    autoEqByDevice = eq?.keys()?.asSequence()?.associateWith { eq.optString(it) }.orEmpty(),
                    radioTimeshift = o.optBoolean("tshift"),
                    salon = SalonSettings.decode(o.optJSONObject("salon")),
                    hearing = HearingSettings.decode(o.optJSONObject("hear")),
                    recordings = RecordingSchedule.decodeList(o.optJSONArray("recs")),
                    podcastQueue = PodcastQueue.decode(o.optJSONArray("podQ")),
                    podcastSort = o.optString("podSort").takeIf { it in PodcastLibrary.SORT_MODES } ?: PodcastLibrary.SORT_CUSTOM,
                    podcastSubscribedAt = o.optJSONObject("podSubAt")?.let { m -> m.keys().asSequence().associateWith { m.optLong(it) } }.orEmpty(),
                    podcastInboxSinceMs = o.optLong("podInbox"),
                    podcastDismissed = o.optJSONArray("podDismissed")?.let { a -> (0 until a.length()).map { a.optString(it) }.filter { it.isNotBlank() } }.orEmpty(),
                    podcastLastVisitMs = o.optLong("podVisit"),
                    podcastAutoHideDays = o.optInt("podHide", PodcastInbox.DEFAULT_AUTO_HIDE_DAYS).let { if (it in PodcastInbox.AUTO_HIDE_CHOICES) it else PodcastInbox.DEFAULT_AUTO_HIDE_DAYS },
                    inboxLayout = InboxLayout.decode(o.optJSONObject("podNewView")),
                    podcastDigest = o.optBoolean("podDigest"),
                    podcastLastDigestMs = o.optLong("podDigestAt"),
                    sponsorBlock = o.optBoolean("sbOn", true),
                    sponsorBlockCategories = o.optJSONArray("sbCats")
                        ?.let { a -> (0 until a.length()).map { a.optString(it) }.filter { k -> SponsorBlock.Category.entries.any { it.key == k } } }
                        ?: SponsorBlock.DEFAULT_CATEGORIES.toList(),
                    podcastContinueQueue = o.optBoolean("podContQ", true),
                    youtubeApiKey = o.optString("ytApiKey"),
                    podcastAutoQueued = o.optJSONArray("podAutoQ")?.let { a -> (0 until a.length()).map { a.optString(it) }.filter { it.isNotBlank() } }.orEmpty(),
                    podcastQueueAtMs = o.optLong("podQAt"),
                    podcastQueueRemoved = PodcastSync.decodeTimes(o.optJSONObject("podQGone")),
                    podcastLists = EpisodeLists.decode(o.optJSONArray("podLists")),
                    podcastPage = PodcastPage.of(o.optString("podPage")),
                    podcastListsRemoved = EpisodeLists.decodeRemoved(o.optJSONObject("podListsGone")),
                    podcastBookmarksDeleted = PodcastSync.decodeIds(o.optJSONArray("podBmGone")),
                    podcastLeveling = o.optBoolean("podLevel"),
                    podcastForYou = o.optBoolean("podForYou", true),
                    podcastSearches = o.optJSONArray("podSearch")?.let { a -> (0 until a.length()).map { a.optString(it) } }.orEmpty().take(PodcastSearchHistory.MAX),
                    ytConnected = o.optBoolean("ytConn"),
                    ytKnownChannels = o.optJSONArray("ytKnown")?.let { a -> (0 until a.length()).map { a.optString(it) }.filter { it.isNotBlank() } }.orEmpty(),
                    ytLastCheckMs = o.optLong("ytCheck"),
                    syncUri = o.optString("syncUri"),
                    syncAuto = o.optBoolean("syncAuto", true),
                    lastSyncMs = o.optLong("syncLast"),
                    lastSyncResult = o.optString("syncRes"),
                    glassEffects = GlassEffects.entries.firstOrNull { it.name == o.optString("glass") } ?: GlassEffects.FULL,
                    haptics = o.optBoolean("haptics", true),
                    musicBackground = o.optBoolean("musicBg", true),
                    deskOnCharger = o.optBoolean("desk"),
                    deskHintHidden = o.optBoolean("deskHint"),
                    updates = UpdateSettings.decode(o.optJSONObject("upd")),
                    batteryHintHiddenOn = o.optString("batHint"),
                    home = HomeLayout.decode(o.optJSONArray("homeOrder"), o.optJSONArray("homeHidden")),
                    places = PlaceHistory.decode(o.optJSONArray("places")),
                    asleep = AsleepPlace.decode(o.optJSONObject("asleep")),
                    askAfterSleep = o.optBoolean("askSleep", true),
                    premieres = Premieres.decode(o.optJSONArray("prem")),
                    premiereToQueue = o.optBoolean("premQ"),
                    lyricOffsets = o.optJSONObject("lrcOff")?.let { m -> m.keys().asSequence().associateWith { m.optInt(it) } }.orEmpty()
                )
            }.getOrDefault(ExtrasSettings())
        }
    }
}
