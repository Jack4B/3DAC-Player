package pl.radiodrive.app.model

import java.util.Locale
import pl.radiodrive.app.audio.ReplayGainMode
import pl.radiodrive.app.data.EmbeddedChapters
import pl.radiodrive.app.data.Place

enum class PlaybackSource {
    RADIO,
    OFFLINE,
    AUDIOBOOK
}

enum class MainTab(val id: String, val labelPl: String) {
    HOME("home", "Start"),
    RADIO("radio", "Radio"),
    MUSIC("music", "Muzyka"),
    AUDIOBOOKS("audiobooks", "Książki"),
    PODCASTS("podcasts", "Podcasty");

    companion object {
        val defaultOrder: List<MainTab> = listOf(HOME, RADIO, MUSIC, AUDIOBOOKS, PODCASTS)

        fun parseOrder(csv: String): List<MainTab> {
            val parsed = csv.split(',')
                .mapNotNull { token -> entries.firstOrNull { it.id == token.trim() } }
                .distinct()
            val missing = defaultOrder.filter { it !in parsed }
            return parsed + missing
        }

        fun serializeOrder(order: List<MainTab>): String =
            order.distinct().joinToString(",") { it.id }
    }
}

enum class StartupTabChoice(val labelPl: String) {
    FIRST_IN_ORDER("Pierwsza w menu"),
    HOME("Start"),
    RADIO("Radio"),
    MUSIC("Muzyka"),
    AUDIOBOOKS("Książki"),
    PODCASTS("Podcasty")
}

enum class AppColorPalette(val labelPl: String, val previewHex: Long) {
    TEAL("Szmaragd", 0xFF0D9488),
    RADIO_357("Bursztyn 357", 0xFFEA580C),
    TIDAL_BLUE("Hi-Fi Błękit", 0xFF2563EB),
    VINYL_RED("Winyl", 0xFFDC2626),
    DYNAMIC("Material You", 0xFF7C3AED)
}

enum class RepeatModeOption(val labelPl: String) {
    OFF("Wyłączone"),
    ALL("Powtarzaj listę"),
    ONE("Powtarzaj utwór")
}

enum class EqPreset(
    val labelPl: String,
    // 5-band relative gain in dB (-6..+6) for ~60Hz, 230Hz, 910Hz, 3.6kHz, 14kHz
    val bandGainsDb: List<Float>,
    val defaultBassBoost: Int
) {
    FLAT("Bez korekcji", listOf(0f, 0f, 0f, 0f, 0f), 0),
    CAR("Samochód", listOf(3.5f, 1.0f, 1.5f, 2.5f, 2.0f), 350),
    HIFI_FLAC("Hi-Fi", listOf(2.0f, 0.5f, -0.5f, 1.5f, 3.0f), 200),
    VOCAL("Wokal / Książka", listOf(-2.0f, 0.5f, 3.5f, 3.0f, 0.5f), 0),
    ROCK("Rock", listOf(3.5f, 1.5f, -1.0f, 2.5f, 3.5f), 400),
    JAZZ("Jazz", listOf(1.5f, 2.0f, 0.5f, 2.0f, 1.5f), 150),
    CLASSICAL("Klasyka", listOf(1.0f, 0.0f, 0.0f, 1.5f, 2.5f), 0),
    BASS_BOOST("Mocny bas", listOf(5.5f, 3.5f, 0.0f, 0.5f, 1.0f), 700),
    CUSTOM("Własny", listOf(0f, 0f, 0f, 0f, 0f), 0)
}

enum class AdSkipAction(val labelPl: String, val shortPl: String) {
    SWITCH_TO_OFFLINE("Graj muzykę z telefonu", "Muzyka z telefonu"),
    SWITCH_TO_RADIO_357("Przełącz na Radio 357", "Radio 357"),
    MUTE("Wycisz na czas reklamy", "Wycisz")
}

enum class AppThemeMode(val labelPl: String) {
    SYSTEM("Systemowy"),
    DARK("Ciemny"),
    LIGHT("Jasny")
}

/** How the floating bars look: glass that bends light, a plain blur, or a solid colour. */
enum class GlassEffects(val labelPl: String) {
    FULL("Pełne"),
    LIGHT("Lekkie"),
    OFF("Wyłączone")
}

enum class OfflineCategory(val labelPl: String) {
    ALBUMS("Albumy"),
    ARTISTS("Artyści"),
    FOLDERS("Foldery"),
    FAVORITES("Ulubione"),
    PLAYLISTS("Playlisty"),
    SINGLES("Single"),
    TRACKS("Utwory")
}

enum class OfflineSortOrder(val labelPl: String) {
    NAME_ASC("A–Z"),
    NAME_DESC("Z–A"),
    COUNT_DESC("Najwięcej utworów"),
    ARTIST_ASC("Artysta"),
    ALBUM_ASC("Album"),
    DURATION_DESC("Najdłuższe")
}

enum class AudiobookFilter(val labelPl: String) {
    ALL("Wszystkie"),
    CURRENT("W trakcie"),
    NOT_STARTED("Nowe"),
    COMPLETED("Przeczytane")
}

enum class AudiobookSortOrder(val labelPl: String) {
    RECENT("Ostatnio słuchane"),
    AUTHOR_ASC("Autor (A–Z)"),
    SERIES("Cykle"),
    TITLE_ASC("Tytuł (A–Z)"),
    TITLE_DESC("Tytuł (Z–A)"),
    DURATION_DESC("Najdłuższe"),
    PROGRESS_DESC("Postęp (%)")
}

data class AudioFormatBadge(
    val codec: String = "",
    val sampleRateHz: Int = 0,
    val bitrateKbps: Int = 0,
    val channelCount: Int = 0,
    val bitDepth: Int = 0
) {
    val isLossless: Boolean
        get() = codec.uppercase(Locale.US) in setOf("FLAC", "ALAC", "WAV/PCM", "WAV", "AIFF")

    val isHiRes: Boolean
        get() = isLossless && (sampleRateHz > 48_000 || bitDepth >= 24)

    fun toDisplayString(): String {
        val parts = mutableListOf<String>()
        if (codec.isNotBlank()) parts.add(codec)
        if (bitDepth > 0 && sampleRateHz > 0) {
            val khz = sampleRateHz / 1000.0
            val sr = if (khz % 1.0 == 0.0) "${khz.toInt()} kHz" else String.format(Locale.US, "%.1f kHz", khz)
            parts.add("${bitDepth}-bit / $sr")
        } else if (sampleRateHz > 0) {
            val khz = sampleRateHz / 1000.0
            parts.add(if (khz % 1.0 == 0.0) "${khz.toInt()} kHz" else String.format(Locale.US, "%.1f kHz", khz))
        }
        if (bitrateKbps > 0) parts.add("$bitrateKbps kbps")
        if (isHiRes) parts.add("HI-RES")
        return parts.joinToString(" · ")
    }

    fun toCompactBadgeString(): String {
        val parts = mutableListOf<String>()
        if (codec.isNotBlank()) parts.add(codec)
        if (bitDepth > 0 && sampleRateHz > 0) {
            val khz = sampleRateHz / 1000.0
            val sr = if (khz % 1.0 == 0.0) "${khz.toInt()}" else String.format(Locale.US, "%.1f", khz)
            parts.add("$bitDepth/$sr")
        } else if (bitrateKbps > 0) {
            parts.add("${bitrateKbps}k")
        }
        if (isHiRes) parts.add("HI-RES")
        return parts.joinToString(" · ")
    }
}

data class RadioHistoryEntry(
    val stationName: String,
    val trackTitle: String,
    val timestampMs: Long
)

data class SavedRadioTrack(
    val id: String,
    val stationName: String,
    val trackTitle: String,
    val savedAtMs: Long
)

enum class CarTileType(val id: String, val labelPl: String) {
    STATION("station", "Stacja radiowa"),
    AUDIOBOOK("audiobook", "Audiobook"),
    FOLDER("folder", "Folder muzyki"),
    ALBUM("album", "Album"),
    FAVORITES_MUSIC("favorites", "Ulubione utwory");

    companion object {
        fun fromId(raw: String): CarTileType? = entries.firstOrNull { it.id == raw }
    }
}

data class CarTileItem(
    val type: CarTileType,
    val targetId: String,
    val label: String
) {
    companion object {
        private const val FIELD_SEP = "\u001F"
        private const val ITEM_SEP = "\u001E"

        fun serializeList(items: List<CarTileItem>): String =
            items.joinToString(ITEM_SEP) { "${it.type.id}$FIELD_SEP${it.targetId}$FIELD_SEP${it.label}" }

        fun parseList(raw: String): List<CarTileItem> {
            if (raw.isBlank()) return emptyList()
            return raw.split(ITEM_SEP).mapNotNull { chunk ->
                val parts = chunk.split(FIELD_SEP)
                if (parts.size < 3) return@mapNotNull null
                val type = CarTileType.fromId(parts[0]) ?: return@mapNotNull null
                val targetId = parts[1]
                val label = parts[2].trim()
                if (label.isBlank()) null else CarTileItem(type, targetId, label)
            }
        }
    }
}

data class RadioStation(
    val id: String,
    val code: String,
    val name: String,
    val streamUrl: String,
    val backupStreamUrl: String = "",
    val subtitle: String,
    val isAdFree: Boolean = false,
    val isTalkHeavy: Boolean = false,
    val isCustom: Boolean = false,
    val faviconUrl: String = "",
    val brandColorHex: Long = 0xFF0F766E
)

data class RemoteStationResult(
    val stationUuid: String,
    val name: String,
    val streamUrl: String,
    val countryCode: String,
    val tags: String,
    val codec: String,
    val bitrate: Int,
    val faviconUrl: String,
    val votes: Int
)

data class CoverImageCandidate(
    val url: String,
    val thumbnailUrl: String,
    val sourceLabel: String,
    val titleHint: String = ""
)

data class OfflineFolder(
    val uriString: String,
    val displayName: String,
    val tracks: List<OfflineTrack> = emptyList(),
    val artworkPath: String = ""
) {
    val trackCount: Int get() = tracks.size
}

data class OfflineTrack(
    val uriString: String,
    val title: String,
    val artist: String,
    val album: String = "",
    val trackNumber: Int = 0,
    val folderUriString: String,
    val folderName: String,
    val subFolderName: String = "",
    val durationMs: Long = 0L,
    val fileName: String = "",
    val artworkPath: String = "",
    val lastModified: Long = 0L,
    val fileSize: Long = 0L
)

data class OfflineGroup(
    val id: String,
    val title: String,
    val subtitle: String,
    val tracks: List<OfflineTrack>,
    val artworkPath: String = "",
    val subGroups: List<OfflineGroup> = emptyList()
) {
    val trackCount: Int get() = tracks.size
    val isCollection: Boolean get() = subGroups.isNotEmpty()
}

data class AudiobookChapter(
    val uriString: String,
    val audiobookId: String,
    val title: String,
    val chapterIndex: Int,
    val durationMs: Long,
    val lastModified: Long = 0L,
    val fileSize: Long = 0L
) {
    /** The real file behind this chapter (differs from [uriString] for chapters embedded in one file). */
    val fileUri: String get() = EmbeddedChapters.fileUriOf(uriString)

    /** (startMs, endMs) inside [fileUri] for an embedded chapter, null when the chapter is the whole file. */
    val clipRange: Pair<Long, Long>? get() = EmbeddedChapters.clipOf(uriString)
}

data class AudiobookBookmark(
    val id: Long,
    val audiobookId: String,
    val chapterIndex: Int,
    val chapterTitle: String,
    val positionMs: Long,
    val note: String,
    val createdAtMs: Long
)

data class Audiobook(
    val id: String,
    val title: String,
    val author: String,
    val rootFolderUri: String,
    val rootFolderName: String,
    val artworkPath: String = "",
    val chapters: List<AudiobookChapter> = emptyList(),
    val currentChapterIndex: Int = 0,
    val currentPositionMs: Long = 0L,
    val playbackSpeed: Float = 1.0f,
    val isCompleted: Boolean = false,
    val skipSilence: Boolean = false,
    val loudnessGainDb: Int = 0,
    val lastPlayedAtMs: Long = 0L,
    val bookmarks: List<AudiobookBookmark> = emptyList()
) {
    val totalDurationMs: Long
        get() = chapters.sumOf { it.durationMs.coerceAtLeast(0L) }

    val elapsedTotalMs: Long
        get() {
            if (isCompleted) return totalDurationMs
            val before = chapters.take(currentChapterIndex.coerceAtLeast(0))
                .sumOf { it.durationMs.coerceAtLeast(0L) }
            return (before + currentPositionMs.coerceAtLeast(0L)).coerceAtMost(totalDurationMs.coerceAtLeast(1L))
        }

    val progressFraction: Float
        get() {
            if (isCompleted) return 1f
            val total = totalDurationMs
            if (total <= 0L) return 0f
            return (elapsedTotalMs.toFloat() / total.toFloat()).coerceIn(0f, 1f)
        }

    val remainingMs: Long
        get() = if (isCompleted) 0L else (totalDurationMs - elapsedTotalMs).coerceAtLeast(0L)

    val isStarted: Boolean
        get() = !isCompleted && (currentChapterIndex > 0 || currentPositionMs > 3_000L)
}

data class AdGuardStatus(
    val enabled: Boolean = true,
    val action: AdSkipAction = AdSkipAction.SWITCH_TO_OFFLINE,
    val isStrippingPreRoll: Boolean = false,
    val isSkippingAd: Boolean = false,
    val reason: String? = null,
    val secondsRemaining: Int = 0,
    val returnStationName: String? = null
)

data class LibrarySyncSummary(
    val isSyncing: Boolean = false,
    val lastMessage: String = ""
)

enum class CarCabinProfile(val labelPl: String, val intensityScale: Double) {
    QUIET_EV("Ciche auto / EV", 0.65),
    STANDARD_SEDAN("Standard / Sedan", 1.0),
    HIGHWAY_LOUD("Głośne / Autostrada", 1.35)
}

enum class LosslessAuditVerdict(val labelPl: String, val shortPl: String) {
    ANALYZING("Analizuję spektrum 64-bit...", "Analiza..."),
    VERIFIED_LOSSLESS("Zweryfikowany Prawdziwy Lossless", "Prawdziwy FLAC"),
    POSSIBLE_TRANSCODE_320K("Możliwy transkod (~19–20 kHz, jak MP3 320k)", "Półka ~20 kHz"),
    SUSPECT_FAKE_FLAC_128K("Podejrzenie Fake-FLAC (odcięcie ~16 kHz!)", "Podejrzany FLAC"),
    LOSSY_SOURCE("Strumień stratny (MP3 / AAC / Radio)", "Strumień stratny")
}

data class MasteringTelemetrySnapshot(
    val momentaryLufs: Float = -60f,
    val truePeakDbfs: Float = -60f,
    val crestFactorDb: Float = 0f,
    val dynamicRangeDr: Int = 0,
    val phaseCorrelation: Float = 1f,
    val detectedCutoffKhz: Float = 0f,
    val auditVerdict: LosslessAuditVerdict = LosslessAuditVerdict.ANALYZING,
    val analyzedFrames: Int = 0,
    val sampleRateHz: Int = 0,
    val isClippingRisk: Boolean = false
) {
    fun dynamicRangeGradePl(): String = when {
        dynamicRangeDr <= 0 -> "Cisza"
        dynamicRangeDr >= 12 -> "DR$dynamicRangeDr · Audiofilski Master"
        dynamicRangeDr >= 8 -> "DR$dynamicRangeDr · Dobra dynamika"
        else -> "DR$dynamicRangeDr · Loudness War"
    }
}

data class LastSessionState(
    val source: PlaybackSource = PlaybackSource.RADIO,
    val stationId: String = "",
    val queueTitle: String = "",
    val trackUri: String = "",
    val audiobookId: String = "",
    val chapterIndex: Int = 0,
    val positionMs: Long = 0L
)

data class DeviceAudioProfile(
    val deviceKey: String,
    val deviceLabel: String,
    val bitPerfectDirect: Boolean = false,
    val eqEnabled: Boolean = false,
    val eqPreset: EqPreset = EqPreset.CAR,
    val eqBandGainsDb: List<Float> = EqPreset.CAR.bandGainsDb,
    val bassBoostStrength: Int = EqPreset.CAR.defaultBassBoost,
    val stereoWidthPercent: Int = 100,
    val crossfeedEnabled: Boolean = false,
    val tubeWarmthPercent: Int = 0,
    val carCompressorEnabled: Boolean = false,
    val limiterEnabled: Boolean = true,
    val psychoacousticContourEnabled: Boolean = false
)

data class AppSettings(
    val defaultStationId: String = "radio_357",
    val patron357Url: String = "",
    val adSkipEnabled: Boolean = true,
    val acousticAdDetectionEnabled: Boolean = true,
    val adSkipAction: AdSkipAction = AdSkipAction.SWITCH_TO_OFFLINE,
    val adManualSkipSeconds: Int = 180,
    val adKeywords: String = "ad,reklama,reklamy,blok reklamowy,autopromocja,ogloszenie,sponsor,spot,komunikat,promocja",
    val fallbackFolderUri: String = "",
    // Personalization & UI
    val showStartupIntro: Boolean = true,
    val themeMode: AppThemeMode = AppThemeMode.SYSTEM,
    val colorPalette: AppColorPalette = AppColorPalette.TEAL,
    val amoledPureBlack: Boolean = false,
    val tabOrder: List<MainTab> = MainTab.defaultOrder,
    val startupTab: StartupTabChoice = StartupTabChoice.FIRST_IN_ORDER,
    val defaultMusicCategory: OfflineCategory = OfflineCategory.ALBUMS,
    val defaultAudiobookFilter: AudiobookFilter = AudiobookFilter.ALL,
    val gridColumns: Int = 2,
    // Audiophile DSP / Equalizer (Sonora 64-bit Float Engine)
    val bitPerfectDirect: Boolean = false,
    val eqEnabled: Boolean = false,
    val autoSourceEqEnabled: Boolean = true,
    val autoHeadroomEnabled: Boolean = true,
    val psychoacousticContourEnabled: Boolean = false,
    val perDeviceAudioProfilesEnabled: Boolean = true,
    val roadNoiseDspEnabled: Boolean = false,
    val carCabinProfile: CarCabinProfile = CarCabinProfile.STANDARD_SEDAN,
    val simulatedSpeedKmh: Int = 0,
    val stereoWidthPercent: Int = 100,
    val crossfeedEnabled: Boolean = false,
    val tubeWarmthPercent: Int = 0,
    val carCompressorEnabled: Boolean = false,
    val limiterEnabled: Boolean = true,
    val crossfadeSeconds: Int = 0,
    val replayGainMode: ReplayGainMode = ReplayGainMode.OFF,
    val replayGainPreampDb: Int = 0,
    val eqPreset: EqPreset = EqPreset.CAR,
    val eqBandGainsDb: List<Float> = EqPreset.CAR.bandGainsDb,
    val bassBoostStrength: Int = EqPreset.CAR.defaultBassBoost,
    // Playback & Car
    val resumeLastSessionOnStart: Boolean = true,
    val autoPlayOnStartup: Boolean = false,
    val repeatMode: RepeatModeOption = RepeatModeOption.OFF,
    val carModeKeepScreenOn: Boolean = true,
    val carNightDimmer: Boolean = false,
    val autoParkingBookmarkEnabled: Boolean = true,
    val sleepShakeExtend: Boolean = true,
    val carTiles: List<CarTileItem> = emptyList(),
    val bluetoothAutoPlay: Boolean = false,
    val shuffleOffline: Boolean = false,
    val fetchCoversOnline: Boolean = true,
    val audiobookAutoRewindSec: Int = 5,
    val favoriteStationIds: Set<String> = setOf("radio_357"),
    val favoriteTrackUris: Set<String> = emptySet(),
    val hiddenDefaultStationIds: Set<String> = emptySet()
)

data class PlayerUiState(
    val stations: List<RadioStation> = emptyList(),
    val offlineFolders: List<OfflineFolder> = emptyList(),
    val audiobooks: List<Audiobook> = emptyList(),
    val audiobookFolderUris: Set<String> = emptySet(),
    val radioHistory: List<RadioHistoryEntry> = emptyList(),
    val savedRadioTracks: List<SavedRadioTrack> = emptyList(),
    val activeSource: PlaybackSource = PlaybackSource.RADIO,
    val currentStation: RadioStation? = null,
    val currentQueueTitle: String = "",
    val currentQueueTracks: List<OfflineTrack> = emptyList(),
    val currentQueueIndex: Int = 0,
    val nextQueueIndex: Int = -1,
    val previousQueueIndex: Int = -1,
    /** Shuffled: places of the tracks in the order they play; empty = the order of the queue itself. */
    val queuePlayOrder: List<Int> = emptyList(),
    val currentFolder: OfflineFolder? = null,
    val currentTrack: OfflineTrack? = null,
    val currentAudiobook: Audiobook? = null,
    val currentChapterIndex: Int = 0,
    val playbackSpeed: Float = 1.0f,
    val skipSilence: Boolean = false,
    val loudnessGainDb: Int = 0,
    val audioFormat: AudioFormatBadge = AudioFormatBadge(),
    val liveTitle: String = "",
    val liveSubtitle: String = "",
    val liveArtworkPath: String = "",
    val isPlaying: Boolean = false,
    val isBuffering: Boolean = false,
    val musicSync: LibrarySyncSummary = LibrarySyncSummary(),
    val audiobookSync: LibrarySyncSummary = LibrarySyncSummary(),
    val durationMs: Long = 0L,
    val abLoopStartMs: Long? = null,
    val abLoopEndMs: Long? = null,
    val activeDeviceProfileLabel: String = "",
    val activeDeviceKey: String = "SPEAKER",
    val radioBehindLiveMs: Long = -1L,
    val radioTimeshiftMaxMs: Long = 0L,
    val salonAvailable: Boolean = false,
    val salonActive: Boolean = false,
    val activeVehicleSpeedKmh: Float = 0f,
    val roadSubBassBoostDb: Float = 0f,
    val roadVocalBoostDb: Float = 0f,
    val sleepTimerRemainingSec: Int = 0,
    /** After a long jump, for a while: the place it started from. */
    val jumpBack: Place? = null,
    val errorMessage: String? = null,
    val adGuard: AdGuardStatus = AdGuardStatus(),
    val settings: AppSettings = AppSettings(),
    val isCarMode: Boolean = false,
    val isBatteryUnrestricted: Boolean = false
) {
    /** "Pomiń reklamę" on the screen: not for a station without ads, unless one is being skipped. */
    val offersAdSkip: Boolean
        get() = adGuard.isSkippingAd || adGuard.isStrippingPreRoll || currentStation?.isAdFree != true
}
