package pl.radiodrive.app.data

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.core.handlers.ReplaceFileCorruptionHandler
import androidx.datastore.preferences.core.MutablePreferences
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.doublePreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.emptyPreferences
import androidx.datastore.preferences.core.floatPreferencesKey
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.core.stringSetPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import java.time.LocalDate
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import org.json.JSONObject
import pl.radiodrive.app.alarm.AlarmConfig
import pl.radiodrive.app.audio.ReplayGainMode
import pl.radiodrive.app.model.AdSkipAction
import pl.radiodrive.app.model.AppColorPalette
import pl.radiodrive.app.model.AppSettings
import pl.radiodrive.app.model.AppThemeMode
import pl.radiodrive.app.model.AudiobookFilter
import pl.radiodrive.app.model.CarCabinProfile
import pl.radiodrive.app.model.CarTileItem
import pl.radiodrive.app.model.DeviceAudioProfile
import pl.radiodrive.app.model.EqPreset
import pl.radiodrive.app.model.LastSessionState
import pl.radiodrive.app.model.MainTab
import pl.radiodrive.app.model.OfflineCategory
import pl.radiodrive.app.model.PlaybackSource
import pl.radiodrive.app.model.RadioStation
import pl.radiodrive.app.model.RepeatModeOption
import pl.radiodrive.app.model.SavedRadioTrack
import pl.radiodrive.app.model.StartupTabChoice
import pl.radiodrive.app.util.AppLog

private val Context.radioDriveDataStore: DataStore<Preferences> by preferencesDataStore(
    name = "radiodrive_prefs",
    // A damaged file (storage full, battery pulled) would crash every start: begin with the defaults
    // instead; the library and audiobook progress are kept elsewhere.
    corruptionHandler = ReplaceFileCorruptionHandler { e ->
        AppLog.w("Ustawienia", "plik ustawień był uszkodzony – wczytano domyślne", e)
        emptyPreferences()
    }
)

class AppPreferencesRepository(private val context: Context) {

    private object Keys {
        val DEFAULT_STATION_ID = stringPreferencesKey("default_station_id")
        val PATRON_357_URL = stringPreferencesKey("patron_357_url")
        val AD_SKIP_ENABLED = booleanPreferencesKey("ad_skip_enabled")
        val ACOUSTIC_AD_DETECTION = booleanPreferencesKey("acoustic_ad_detection")
        val AD_SKIP_ACTION = stringPreferencesKey("ad_skip_action")
        val AD_MANUAL_SKIP_SECONDS = intPreferencesKey("ad_manual_skip_seconds")
        val AD_KEYWORDS = stringPreferencesKey("ad_keywords")
        val FALLBACK_FOLDER_URI = stringPreferencesKey("fallback_folder_uri")

        // Personalization & Appearance
        val SHOW_STARTUP_INTRO = booleanPreferencesKey("show_startup_intro")
        val THEME_MODE = stringPreferencesKey("theme_mode")
        val COLOR_PALETTE = stringPreferencesKey("color_palette")
        val AMOLED_PURE_BLACK = booleanPreferencesKey("amoled_pure_black")
        val TAB_ORDER = stringPreferencesKey("tab_order")
        val STARTUP_TAB = stringPreferencesKey("startup_tab")
        val DEFAULT_MUSIC_CATEGORY = stringPreferencesKey("default_music_category")
        val DEFAULT_BOOK_FILTER = stringPreferencesKey("default_book_filter")
        val GRID_COLUMNS = intPreferencesKey("grid_columns")

        // Audiophile DSP / EQ (Sonora 64-bit Float Engine)
        val BIT_PERFECT_DIRECT = booleanPreferencesKey("bit_perfect_direct")
        val EQ_ENABLED = booleanPreferencesKey("eq_enabled")
        val AUTO_SOURCE_EQ = booleanPreferencesKey("auto_source_eq_enabled")
        val AUTO_HEADROOM_ENABLED = booleanPreferencesKey("auto_headroom_enabled")
        val PSYCHOACOUSTIC_CONTOUR = booleanPreferencesKey("psychoacoustic_contour_enabled")
        val PER_DEVICE_PROFILES = booleanPreferencesKey("per_device_audio_profiles_enabled")
        val ROAD_NOISE_DSP_ENABLED = booleanPreferencesKey("road_noise_dsp_enabled")
        val CAR_CABIN_PROFILE = stringPreferencesKey("car_cabin_profile")
        val SIMULATED_SPEED_KMH = intPreferencesKey("simulated_speed_kmh")
        val DEVICE_PROFILES_JSON = stringPreferencesKey("device_audio_profiles_json")
        val STEREO_WIDTH_PERCENT = intPreferencesKey("stereo_width_percent")
        val CROSSFEED_ENABLED = booleanPreferencesKey("crossfeed_enabled")
        val TUBE_WARMTH_PERCENT = intPreferencesKey("tube_warmth_percent")
        val CAR_COMPRESSOR_ENABLED = booleanPreferencesKey("car_compressor_enabled")
        val LIMITER_ENABLED = booleanPreferencesKey("limiter_enabled")
        val CROSSFADE_SECONDS = intPreferencesKey("crossfade_seconds")
        val EQ_PRESET = stringPreferencesKey("eq_preset")
        val EQ_BANDS_CSV = stringPreferencesKey("eq_bands_csv")
        val BASS_BOOST = intPreferencesKey("bass_boost_strength")
        val REPEAT_MODE = stringPreferencesKey("repeat_mode")
        val REPLAY_GAIN_MODE = stringPreferencesKey("replay_gain_mode")
        val REPLAY_GAIN_PREAMP_DB = intPreferencesKey("replay_gain_preamp_db")

        // Session Resume
        val RESUME_LAST_SESSION = booleanPreferencesKey("resume_last_session_on_start")
        val AUTO_PLAY_ON_STARTUP = booleanPreferencesKey("auto_play_on_startup")
        val LAST_SESSION_JSON = stringPreferencesKey("last_session_state_json")

        // Car & Playback
        val CAR_MODE_KEEP_SCREEN_ON = booleanPreferencesKey("car_mode_keep_screen_on")
        val CAR_NIGHT_DIMMER = booleanPreferencesKey("car_night_dimmer")
        val AUTO_PARKING_BOOKMARK = booleanPreferencesKey("auto_parking_bookmark_enabled")
        val SLEEP_SHAKE_EXTEND = booleanPreferencesKey("sleep_shake_extend")
        val CAR_TILES_SERIALIZED = stringPreferencesKey("car_tiles_serialized")
        val SAVED_RADIO_TRACKS = stringSetPreferencesKey("saved_radio_tracks_v1")
        val BLUETOOTH_AUTO_PLAY = booleanPreferencesKey("bluetooth_auto_play")
        val SHUFFLE_OFFLINE = booleanPreferencesKey("shuffle_offline")
        val FETCH_COVERS_ONLINE = booleanPreferencesKey("fetch_covers_online")
        val AUDIOBOOK_AUTO_REWIND_SEC = intPreferencesKey("audiobook_auto_rewind_sec")
        val FOLDER_URIS = stringSetPreferencesKey("offline_folder_uris")
        val AUDIOBOOK_FOLDER_URIS = stringSetPreferencesKey("audiobook_folder_uris")
        val CUSTOM_STATIONS = stringSetPreferencesKey("custom_stations_serialized")
        val FAVORITE_STATION_IDS = stringSetPreferencesKey("favorite_station_ids")
        val FAVORITE_TRACK_URIS = stringSetPreferencesKey("favorite_track_uris")
        val HIDDEN_DEFAULT_STATION_IDS = stringSetPreferencesKey("hidden_default_station_ids")
    }

    val settingsFlow: Flow<AppSettings> = context.radioDriveDataStore.data.map { prefs ->
        val preset = prefs[Keys.EQ_PRESET]
            ?.let { runCatching { EqPreset.valueOf(it) }.getOrNull() }
            ?: EqPreset.CAR
        val parsedBands = prefs[Keys.EQ_BANDS_CSV]
            ?.split(',')
            ?.mapNotNull { it.toFloatOrNull() }
            ?.takeIf { it.size == 5 }
            ?: preset.bandGainsDb

        AppSettings(
            defaultStationId = prefs[Keys.DEFAULT_STATION_ID] ?: DefaultStations.RADIO_357_ID,
            patron357Url = prefs[Keys.PATRON_357_URL] ?: "",
            adSkipEnabled = prefs[Keys.AD_SKIP_ENABLED] ?: true,
            acousticAdDetectionEnabled = prefs[Keys.ACOUSTIC_AD_DETECTION] ?: true,
            adSkipAction = prefs[Keys.AD_SKIP_ACTION]
                ?.let { runCatching { AdSkipAction.valueOf(it) }.getOrNull() }
                ?: AdSkipAction.SWITCH_TO_OFFLINE,
            adManualSkipSeconds = prefs[Keys.AD_MANUAL_SKIP_SECONDS] ?: 180,
            adKeywords = prefs[Keys.AD_KEYWORDS]
                ?: "ad,reklama,reklamy,blok reklamowy,autopromocja,ogloszenie,sponsor,spot,komunikat,promocja",
            fallbackFolderUri = prefs[Keys.FALLBACK_FOLDER_URI] ?: "",
            showStartupIntro = prefs[Keys.SHOW_STARTUP_INTRO] ?: true,
            themeMode = prefs[Keys.THEME_MODE]
                ?.let { runCatching { AppThemeMode.valueOf(it) }.getOrNull() }
                ?: AppThemeMode.SYSTEM,
            colorPalette = prefs[Keys.COLOR_PALETTE]
                ?.let { runCatching { AppColorPalette.valueOf(it) }.getOrNull() }
                ?: AppColorPalette.TEAL,
            amoledPureBlack = prefs[Keys.AMOLED_PURE_BLACK] ?: false,
            tabOrder = prefs[Keys.TAB_ORDER]?.let { MainTab.parseOrder(it) } ?: MainTab.defaultOrder,
            startupTab = prefs[Keys.STARTUP_TAB]
                ?.let { runCatching { StartupTabChoice.valueOf(it) }.getOrNull() }
                ?: StartupTabChoice.FIRST_IN_ORDER,
            defaultMusicCategory = prefs[Keys.DEFAULT_MUSIC_CATEGORY]
                ?.let { runCatching { OfflineCategory.valueOf(it) }.getOrNull() }
                ?: OfflineCategory.ALBUMS,
            defaultAudiobookFilter = prefs[Keys.DEFAULT_BOOK_FILTER]
                ?.let { runCatching { AudiobookFilter.valueOf(it) }.getOrNull() }
                ?: AudiobookFilter.ALL,
            gridColumns = (prefs[Keys.GRID_COLUMNS] ?: 2).coerceIn(2, 3),
            bitPerfectDirect = prefs[Keys.BIT_PERFECT_DIRECT] ?: false,
            eqEnabled = prefs[Keys.EQ_ENABLED] ?: false,
            autoSourceEqEnabled = prefs[Keys.AUTO_SOURCE_EQ] ?: true,
            autoHeadroomEnabled = prefs[Keys.AUTO_HEADROOM_ENABLED] ?: true,
            psychoacousticContourEnabled = prefs[Keys.PSYCHOACOUSTIC_CONTOUR] ?: false,
            perDeviceAudioProfilesEnabled = prefs[Keys.PER_DEVICE_PROFILES] ?: true,
            roadNoiseDspEnabled = prefs[Keys.ROAD_NOISE_DSP_ENABLED] ?: false,
            carCabinProfile = prefs[Keys.CAR_CABIN_PROFILE]
                ?.let { runCatching { CarCabinProfile.valueOf(it) }.getOrNull() }
                ?: CarCabinProfile.STANDARD_SEDAN,
            simulatedSpeedKmh = (prefs[Keys.SIMULATED_SPEED_KMH] ?: 0).coerceIn(0, 160),
            stereoWidthPercent = (prefs[Keys.STEREO_WIDTH_PERCENT] ?: 100).coerceIn(60, 160),
            crossfeedEnabled = prefs[Keys.CROSSFEED_ENABLED] ?: false,
            tubeWarmthPercent = (prefs[Keys.TUBE_WARMTH_PERCENT] ?: 0).coerceIn(0, 100),
            carCompressorEnabled = prefs[Keys.CAR_COMPRESSOR_ENABLED] ?: false,
            limiterEnabled = prefs[Keys.LIMITER_ENABLED] ?: true,
            crossfadeSeconds = (prefs[Keys.CROSSFADE_SECONDS] ?: 0).coerceIn(0, 10),
            eqPreset = preset,
            eqBandGainsDb = parsedBands,
            bassBoostStrength = (prefs[Keys.BASS_BOOST] ?: preset.defaultBassBoost).coerceIn(0, 1000),
            resumeLastSessionOnStart = prefs[Keys.RESUME_LAST_SESSION] ?: true,
            autoPlayOnStartup = prefs[Keys.AUTO_PLAY_ON_STARTUP] ?: false,
            repeatMode = prefs[Keys.REPEAT_MODE]
                ?.let { runCatching { RepeatModeOption.valueOf(it) }.getOrNull() }
                ?: RepeatModeOption.OFF,
            replayGainMode = prefs[Keys.REPLAY_GAIN_MODE]
                ?.let { runCatching { ReplayGainMode.valueOf(it) }.getOrNull() }
                ?: ReplayGainMode.OFF,
            replayGainPreampDb = (prefs[Keys.REPLAY_GAIN_PREAMP_DB] ?: 0).coerceIn(-6, 6),
            carModeKeepScreenOn = prefs[Keys.CAR_MODE_KEEP_SCREEN_ON] ?: true,
            carNightDimmer = prefs[Keys.CAR_NIGHT_DIMMER] ?: false,
            autoParkingBookmarkEnabled = prefs[Keys.AUTO_PARKING_BOOKMARK] ?: true,
            sleepShakeExtend = prefs[Keys.SLEEP_SHAKE_EXTEND] ?: true,
            carTiles = prefs[Keys.CAR_TILES_SERIALIZED]?.let { CarTileItem.parseList(it) } ?: emptyList(),
            bluetoothAutoPlay = prefs[Keys.BLUETOOTH_AUTO_PLAY] ?: false,
            shuffleOffline = prefs[Keys.SHUFFLE_OFFLINE] ?: false,
            fetchCoversOnline = prefs[Keys.FETCH_COVERS_ONLINE] ?: true,
            audiobookAutoRewindSec = prefs[Keys.AUDIOBOOK_AUTO_REWIND_SEC] ?: 5,
            favoriteStationIds = prefs[Keys.FAVORITE_STATION_IDS] ?: setOf(DefaultStations.RADIO_357_ID),
            favoriteTrackUris = prefs[Keys.FAVORITE_TRACK_URIS] ?: emptySet(),
            hiddenDefaultStationIds = prefs[Keys.HIDDEN_DEFAULT_STATION_IDS] ?: emptySet()
        )
    }

    val folderUrisFlow: Flow<Set<String>> = context.radioDriveDataStore.data
        .map { prefs -> prefs[Keys.FOLDER_URIS] ?: emptySet() }
        .distinctUntilChanged()

    val audiobookFolderUrisFlow: Flow<Set<String>> = context.radioDriveDataStore.data
        .map { prefs -> prefs[Keys.AUDIOBOOK_FOLDER_URIS] ?: emptySet() }
        .distinctUntilChanged()

    val customStationsFlow: Flow<List<RadioStation>> = context.radioDriveDataStore.data
        .map { prefs ->
            val raw = prefs[Keys.CUSTOM_STATIONS] ?: emptySet()
            raw.mapNotNull { deserializeStation(it) }.sortedBy { it.name.lowercase() }
        }
        .distinctUntilChanged()

    val savedRadioTracksFlow: Flow<List<SavedRadioTrack>> = context.radioDriveDataStore.data
        .map { prefs ->
            val raw = prefs[Keys.SAVED_RADIO_TRACKS] ?: emptySet()
            raw.mapNotNull { deserializeSavedRadioTrack(it) }.sortedByDescending { it.savedAtMs }
        }
        .distinctUntilChanged()

    suspend fun setShowStartupIntro(enabled: Boolean) {
        context.radioDriveDataStore.edit { it[Keys.SHOW_STARTUP_INTRO] = enabled }
    }

    suspend fun setRoadNoiseDspEnabled(enabled: Boolean) {
        context.radioDriveDataStore.edit { it[Keys.ROAD_NOISE_DSP_ENABLED] = enabled }
    }

    suspend fun setCarCabinProfile(profile: CarCabinProfile) {
        context.radioDriveDataStore.edit { it[Keys.CAR_CABIN_PROFILE] = profile.name }
    }

    suspend fun setSimulatedSpeedKmh(speedKmh: Int) {
        context.radioDriveDataStore.edit { it[Keys.SIMULATED_SPEED_KMH] = speedKmh.coerceIn(0, 160) }
    }

    suspend fun setThemeMode(mode: AppThemeMode) {
        context.radioDriveDataStore.edit { it[Keys.THEME_MODE] = mode.name }
    }

    suspend fun setColorPalette(palette: AppColorPalette) {
        context.radioDriveDataStore.edit { it[Keys.COLOR_PALETTE] = palette.name }
    }

    suspend fun setAmoledPureBlack(enabled: Boolean) {
        context.radioDriveDataStore.edit { it[Keys.AMOLED_PURE_BLACK] = enabled }
    }

    suspend fun setTabOrder(order: List<MainTab>) {
        context.radioDriveDataStore.edit { it[Keys.TAB_ORDER] = MainTab.serializeOrder(order) }
    }

    suspend fun setStartupTab(choice: StartupTabChoice) {
        context.radioDriveDataStore.edit { it[Keys.STARTUP_TAB] = choice.name }
    }

    suspend fun setDefaultMusicCategory(cat: OfflineCategory) {
        context.radioDriveDataStore.edit { it[Keys.DEFAULT_MUSIC_CATEGORY] = cat.name }
    }

    suspend fun setDefaultAudiobookFilter(filter: AudiobookFilter) {
        context.radioDriveDataStore.edit { it[Keys.DEFAULT_BOOK_FILTER] = filter.name }
    }

    suspend fun setGridColumns(columns: Int) {
        context.radioDriveDataStore.edit { it[Keys.GRID_COLUMNS] = columns.coerceIn(2, 3) }
    }

    suspend fun toggleFavoriteStation(stationId: String) {
        context.radioDriveDataStore.edit { prefs ->
            val current = prefs[Keys.FAVORITE_STATION_IDS] ?: setOf(DefaultStations.RADIO_357_ID)
            prefs[Keys.FAVORITE_STATION_IDS] = if (stationId in current) current - stationId else current + stationId
        }
    }

    suspend fun addFavoriteStations(stationIds: Set<String>) {
        context.radioDriveDataStore.edit { prefs ->
            val current = prefs[Keys.FAVORITE_STATION_IDS] ?: setOf(DefaultStations.RADIO_357_ID)
            prefs[Keys.FAVORITE_STATION_IDS] = current + stationIds
        }
    }

    suspend fun toggleFavoriteTrack(trackUri: String) {
        context.radioDriveDataStore.edit { prefs ->
            val current = prefs[Keys.FAVORITE_TRACK_URIS] ?: emptySet()
            prefs[Keys.FAVORITE_TRACK_URIS] = if (trackUri in current) current - trackUri else current + trackUri
        }
    }

    suspend fun hideDefaultStation(stationId: String) {
        context.radioDriveDataStore.edit { prefs ->
            val hidden = prefs[Keys.HIDDEN_DEFAULT_STATION_IDS] ?: emptySet()
            prefs[Keys.HIDDEN_DEFAULT_STATION_IDS] = hidden + stationId
            val favs = prefs[Keys.FAVORITE_STATION_IDS] ?: setOf(DefaultStations.RADIO_357_ID)
            if (stationId in favs) {
                prefs[Keys.FAVORITE_STATION_IDS] = favs - stationId
            }
        }
    }

    suspend fun restoreDefaultStations() {
        context.radioDriveDataStore.edit { prefs ->
            prefs[Keys.HIDDEN_DEFAULT_STATION_IDS] = emptySet()
        }
    }

    suspend fun setEqEnabled(enabled: Boolean) {
        context.radioDriveDataStore.edit { it[Keys.EQ_ENABLED] = enabled }
    }

    val lastSessionFlow: Flow<LastSessionState?> = context.radioDriveDataStore.data
        .map { prefs -> prefs[Keys.LAST_SESSION_JSON]?.let { parseLastSessionJson(it) } }
        .distinctUntilChanged()

    val deviceProfilesFlow: Flow<Map<String, DeviceAudioProfile>> = context.radioDriveDataStore.data
        .map { prefs -> parseDeviceProfilesJson(prefs[Keys.DEVICE_PROFILES_JSON].orEmpty()) }
        .distinctUntilChanged()

    suspend fun saveLastSession(session: LastSessionState) {
        context.radioDriveDataStore.edit {
            it[Keys.LAST_SESSION_JSON] = serializeLastSessionJson(session)
        }
    }

    suspend fun setResumeLastSessionOnStart(enabled: Boolean) {
        context.radioDriveDataStore.edit { it[Keys.RESUME_LAST_SESSION] = enabled }
    }

    suspend fun setAutoPlayOnStartup(enabled: Boolean) {
        context.radioDriveDataStore.edit { it[Keys.AUTO_PLAY_ON_STARTUP] = enabled }
    }

    suspend fun setPsychoacousticContourEnabled(enabled: Boolean) {
        context.radioDriveDataStore.edit { it[Keys.PSYCHOACOUSTIC_CONTOUR] = enabled }
    }

    suspend fun setPerDeviceAudioProfilesEnabled(enabled: Boolean) {
        context.radioDriveDataStore.edit { it[Keys.PER_DEVICE_PROFILES] = enabled }
    }

    suspend fun saveDeviceAudioProfile(profile: DeviceAudioProfile) {
        context.radioDriveDataStore.edit { prefs ->
            val current = parseDeviceProfilesJson(prefs[Keys.DEVICE_PROFILES_JSON].orEmpty()).toMutableMap()
            current[profile.deviceKey] = profile
            prefs[Keys.DEVICE_PROFILES_JSON] = serializeDeviceProfilesJson(current)
        }
    }

    suspend fun applyDeviceAudioProfileToSettings(profile: DeviceAudioProfile) {
        context.radioDriveDataStore.edit { prefs ->
            prefs[Keys.BIT_PERFECT_DIRECT] = profile.bitPerfectDirect
            prefs[Keys.EQ_ENABLED] = profile.eqEnabled
            prefs[Keys.EQ_PRESET] = profile.eqPreset.name
            if (profile.eqBandGainsDb.size == 5) {
                prefs[Keys.EQ_BANDS_CSV] = profile.eqBandGainsDb.joinToString(",")
            }
            prefs[Keys.BASS_BOOST] = profile.bassBoostStrength.coerceIn(0, 1000)
            prefs[Keys.STEREO_WIDTH_PERCENT] = profile.stereoWidthPercent.coerceIn(60, 160)
            prefs[Keys.CROSSFEED_ENABLED] = profile.crossfeedEnabled
            prefs[Keys.TUBE_WARMTH_PERCENT] = profile.tubeWarmthPercent.coerceIn(0, 100)
            prefs[Keys.CAR_COMPRESSOR_ENABLED] = profile.carCompressorEnabled
            prefs[Keys.LIMITER_ENABLED] = profile.limiterEnabled
            prefs[Keys.PSYCHOACOUSTIC_CONTOUR] = profile.psychoacousticContourEnabled
        }
    }

    suspend fun setBitPerfectDirect(enabled: Boolean) {
        context.radioDriveDataStore.edit { it[Keys.BIT_PERFECT_DIRECT] = enabled }
    }

    suspend fun setAutoHeadroomEnabled(enabled: Boolean) {
        context.radioDriveDataStore.edit { it[Keys.AUTO_HEADROOM_ENABLED] = enabled }
    }

    suspend fun setStereoWidthPercent(percent: Int) {
        context.radioDriveDataStore.edit { it[Keys.STEREO_WIDTH_PERCENT] = percent.coerceIn(60, 160) }
    }

    suspend fun setReplayGainMode(mode: ReplayGainMode) {
        context.radioDriveDataStore.edit { it[Keys.REPLAY_GAIN_MODE] = mode.name }
    }

    suspend fun setReplayGainPreampDb(db: Int) {
        context.radioDriveDataStore.edit { it[Keys.REPLAY_GAIN_PREAMP_DB] = db.coerceIn(-6, 6) }
    }

    suspend fun setCrossfeedEnabled(enabled: Boolean) {
        context.radioDriveDataStore.edit { it[Keys.CROSSFEED_ENABLED] = enabled }
    }

    suspend fun setTubeWarmthPercent(percent: Int) {
        context.radioDriveDataStore.edit { it[Keys.TUBE_WARMTH_PERCENT] = percent.coerceIn(0, 100) }
    }

    suspend fun setAutoSourceEqEnabled(enabled: Boolean) {
        context.radioDriveDataStore.edit { it[Keys.AUTO_SOURCE_EQ] = enabled }
    }

    suspend fun setCarCompressorEnabled(enabled: Boolean) {
        context.radioDriveDataStore.edit { it[Keys.CAR_COMPRESSOR_ENABLED] = enabled }
    }

    suspend fun setLimiterEnabled(enabled: Boolean) {
        context.radioDriveDataStore.edit { it[Keys.LIMITER_ENABLED] = enabled }
    }

    suspend fun setSleepShakeExtend(enabled: Boolean) {
        context.radioDriveDataStore.edit { it[Keys.SLEEP_SHAKE_EXTEND] = enabled }
    }

    suspend fun setAutoParkingBookmarkEnabled(enabled: Boolean) {
        context.radioDriveDataStore.edit { it[Keys.AUTO_PARKING_BOOKMARK] = enabled }
    }

    suspend fun setCrossfadeSeconds(seconds: Int) {
        context.radioDriveDataStore.edit { it[Keys.CROSSFADE_SECONDS] = seconds.coerceIn(0, 10) }
    }

    suspend fun setCarNightDimmer(enabled: Boolean) {
        context.radioDriveDataStore.edit { it[Keys.CAR_NIGHT_DIMMER] = enabled }
    }

    suspend fun setCarTiles(tiles: List<CarTileItem>) {
        context.radioDriveDataStore.edit {
            it[Keys.CAR_TILES_SERIALIZED] = CarTileItem.serializeList(tiles)
        }
    }

    suspend fun saveRadioTrack(stationName: String, trackTitle: String): Boolean {
        val cleanTitle = trackTitle.trim()
        if (cleanTitle.length < 4) return false
        var added = false
        context.radioDriveDataStore.edit { prefs ->
            val current = prefs[Keys.SAVED_RADIO_TRACKS] ?: emptySet()
            val already = current.any { deserializeSavedRadioTrack(it)?.trackTitle.equals(cleanTitle, ignoreCase = true) }
            if (!already) {
                val id = "rt_${System.currentTimeMillis()}_${cleanTitle.hashCode()}"
                val entry = SavedRadioTrack(id, stationName.trim(), cleanTitle, System.currentTimeMillis())
                prefs[Keys.SAVED_RADIO_TRACKS] = current + serializeSavedRadioTrack(entry)
                added = true
            }
        }
        return added
    }

    suspend fun removeSavedRadioTrack(trackId: String) {
        context.radioDriveDataStore.edit { prefs ->
            val current = prefs[Keys.SAVED_RADIO_TRACKS] ?: emptySet()
            prefs[Keys.SAVED_RADIO_TRACKS] = current.filterNot {
                deserializeSavedRadioTrack(it)?.id == trackId
            }.toSet()
        }
    }

    private fun serializeSavedRadioTrack(entry: SavedRadioTrack): String {
        val sep = "\u001F"
        return listOf(entry.id, entry.stationName, entry.trackTitle, entry.savedAtMs.toString()).joinToString(sep)
    }

    private fun deserializeSavedRadioTrack(raw: String): SavedRadioTrack? {
        val parts = raw.split("\u001F")
        if (parts.size < 4) return null
        return SavedRadioTrack(
            id = parts[0],
            stationName = parts[1],
            trackTitle = parts[2],
            savedAtMs = parts[3].toLongOrNull() ?: 0L
        )
    }

    suspend fun applyEqPreset(preset: EqPreset) {
        context.radioDriveDataStore.edit { prefs ->
            prefs[Keys.EQ_PRESET] = preset.name
            prefs[Keys.EQ_BANDS_CSV] = preset.bandGainsDb.joinToString(",")
            prefs[Keys.BASS_BOOST] = preset.defaultBassBoost
            prefs[Keys.EQ_ENABLED] = preset != EqPreset.FLAT
        }
    }

    suspend fun setEqCustomBands(bands: List<Float>) {
        context.radioDriveDataStore.edit { prefs ->
            prefs[Keys.EQ_PRESET] = EqPreset.CUSTOM.name
            prefs[Keys.EQ_BANDS_CSV] = bands.take(5).joinToString(",")
            prefs[Keys.EQ_ENABLED] = true
        }
    }

    suspend fun setBassBoostStrength(strength: Int) {
        context.radioDriveDataStore.edit { prefs ->
            prefs[Keys.BASS_BOOST] = strength.coerceIn(0, 1000)
            if (strength > 0) prefs[Keys.EQ_ENABLED] = true
        }
    }

    suspend fun setRepeatMode(mode: RepeatModeOption) {
        context.radioDriveDataStore.edit { it[Keys.REPEAT_MODE] = mode.name }
    }

    suspend fun setAdSkipEnabled(enabled: Boolean) {
        context.radioDriveDataStore.edit { it[Keys.AD_SKIP_ENABLED] = enabled }
    }

    suspend fun setAcousticAdDetectionEnabled(enabled: Boolean) {
        context.radioDriveDataStore.edit { it[Keys.ACOUSTIC_AD_DETECTION] = enabled }
    }

    suspend fun setAdSkipAction(action: AdSkipAction) {
        context.radioDriveDataStore.edit { it[Keys.AD_SKIP_ACTION] = action.name }
    }

    suspend fun setAdManualSkipSeconds(seconds: Int) {
        context.radioDriveDataStore.edit { it[Keys.AD_MANUAL_SKIP_SECONDS] = seconds.coerceIn(30, 600) }
    }

    suspend fun setAdKeywords(keywords: String) {
        context.radioDriveDataStore.edit { it[Keys.AD_KEYWORDS] = keywords }
    }

    suspend fun setPatron357Url(url: String) {
        context.radioDriveDataStore.edit { it[Keys.PATRON_357_URL] = url.trim() }
    }

    suspend fun setFallbackFolderUri(uri: String) {
        context.radioDriveDataStore.edit { it[Keys.FALLBACK_FOLDER_URI] = uri }
    }

    suspend fun setCarModeKeepScreenOn(keepOn: Boolean) {
        context.radioDriveDataStore.edit { it[Keys.CAR_MODE_KEEP_SCREEN_ON] = keepOn }
    }

    suspend fun setBluetoothAutoPlay(enabled: Boolean) {
        context.radioDriveDataStore.edit { it[Keys.BLUETOOTH_AUTO_PLAY] = enabled }
    }

    suspend fun setShuffleOffline(shuffle: Boolean) {
        context.radioDriveDataStore.edit { it[Keys.SHUFFLE_OFFLINE] = shuffle }
    }

    suspend fun setFetchCoversOnline(enabled: Boolean) {
        context.radioDriveDataStore.edit { it[Keys.FETCH_COVERS_ONLINE] = enabled }
    }

    suspend fun setAudiobookAutoRewindSec(sec: Int) {
        context.radioDriveDataStore.edit { it[Keys.AUDIOBOOK_AUTO_REWIND_SEC] = sec.coerceIn(0, 30) }
    }

    suspend fun addFolderUri(uriString: String) {
        context.radioDriveDataStore.edit { prefs ->
            val current = prefs[Keys.FOLDER_URIS]?.toMutableSet() ?: mutableSetOf()
            current.add(uriString)
            prefs[Keys.FOLDER_URIS] = current
            if (prefs[Keys.FALLBACK_FOLDER_URI].isNullOrBlank()) {
                prefs[Keys.FALLBACK_FOLDER_URI] = uriString
            }
        }
    }

    suspend fun removeFolderUri(uriString: String) {
        context.radioDriveDataStore.edit { prefs ->
            val current = prefs[Keys.FOLDER_URIS]?.toMutableSet() ?: mutableSetOf()
            current.remove(uriString)
            prefs[Keys.FOLDER_URIS] = current
            if (prefs[Keys.FALLBACK_FOLDER_URI] == uriString) {
                prefs[Keys.FALLBACK_FOLDER_URI] = current.firstOrNull() ?: ""
            }
        }
    }

    suspend fun addAudiobookFolderUri(uriString: String) {
        context.radioDriveDataStore.edit { prefs ->
            val current = prefs[Keys.AUDIOBOOK_FOLDER_URIS]?.toMutableSet() ?: mutableSetOf()
            current.add(uriString)
            prefs[Keys.AUDIOBOOK_FOLDER_URIS] = current
        }
    }

    suspend fun removeAudiobookFolderUri(uriString: String) {
        context.radioDriveDataStore.edit { prefs ->
            val current = prefs[Keys.AUDIOBOOK_FOLDER_URIS]?.toMutableSet() ?: mutableSetOf()
            current.remove(uriString)
            prefs[Keys.AUDIOBOOK_FOLDER_URIS] = current
        }
    }

    suspend fun addCustomStation(
        name: String,
        code: String,
        url: String,
        isAdFree: Boolean,
        faviconUrl: String = ""
    ) {
        val cleanName = name.trim().replace("|", "")
        val cleanCode = code.trim().uppercase().take(5).ifBlank { cleanName.take(4).uppercase() }
        val cleanUrl = url.trim().replace("|", "")
        val cleanIcon = faviconUrl.trim().replace("|", "")
        if (cleanName.isBlank() || cleanUrl.isBlank()) return
        val id = "custom_${System.currentTimeMillis()}_${cleanUrl.hashCode()}"
        val entry = "$id|$cleanCode|$cleanName|$cleanUrl|$isAdFree|$cleanIcon"
        context.radioDriveDataStore.edit { prefs ->
            val current = prefs[Keys.CUSTOM_STATIONS]?.toMutableSet() ?: mutableSetOf()
            if (current.none { it.split("|").getOrNull(3).equals(cleanUrl, ignoreCase = true) }) {
                current.add(entry)
                prefs[Keys.CUSTOM_STATIONS] = current
            }
        }
    }

    suspend fun removeCustomStation(stationId: String) {
        context.radioDriveDataStore.edit { prefs ->
            val current = prefs[Keys.CUSTOM_STATIONS]?.toMutableSet() ?: mutableSetOf()
            current.removeAll { it.startsWith("$stationId|") }
            prefs[Keys.CUSTOM_STATIONS] = current
        }
    }

    private fun deserializeStation(raw: String): RadioStation? {
        val parts = raw.split("|")
        if (parts.size < 4) return null
        return RadioStation(
            id = parts[0],
            code = parts[1],
            name = parts[2],
            streamUrl = parts[3],
            subtitle = if (parts.getOrNull(4)?.toBooleanStrictOrNull() == true) {
                "Własna · Bez reklam"
            } else {
                "Własna · Filtr reklam"
            },
            isAdFree = parts.getOrNull(4)?.toBooleanStrictOrNull() ?: false,
            isCustom = true,
            faviconUrl = parts.getOrNull(5) ?: ""
        )
    }

    companion object {
        const val LB_TOKEN_KEY = "listenbrainz_token"
        const val LB_QUEUE_KEY = "listenbrainz_queue_v1"
        val BACKUP_EXCLUDED_KEYS = setOf(LB_TOKEN_KEY, LB_QUEUE_KEY, "listenbrainz_user", "listenbrainz_error")

        internal fun serializeLastSessionJson(state: LastSessionState): String =
            JSONObject().apply {
                put("source", state.source.name)
                put("stationId", state.stationId)
                put("queueTitle", state.queueTitle)
                put("trackUri", state.trackUri)
                put("audiobookId", state.audiobookId)
                put("chapterIndex", state.chapterIndex)
                put("positionMs", state.positionMs.coerceAtLeast(0L))
            }.toString()

        internal fun parseLastSessionJson(raw: String): LastSessionState? = runCatching {
            if (raw.isBlank()) return null
            val o = JSONObject(raw)
            val src = runCatching { PlaybackSource.valueOf(o.optString("source")) }.getOrNull()
                ?: return null
            LastSessionState(
                source = src,
                stationId = o.optString("stationId"),
                queueTitle = o.optString("queueTitle"),
                trackUri = o.optString("trackUri"),
                audiobookId = o.optString("audiobookId"),
                chapterIndex = o.optInt("chapterIndex", 0).coerceAtLeast(0),
                positionMs = o.optLong("positionMs", 0L).coerceAtLeast(0L)
            )
        }.getOrNull()

        internal fun serializeDeviceProfilesJson(profiles: Map<String, DeviceAudioProfile>): String {
            val root = JSONObject()
            for ((key, p) in profiles) {
                root.put(
                    key,
                    JSONObject().apply {
                        put("label", p.deviceLabel)
                        put("bitPerfect", p.bitPerfectDirect)
                        put("eqEnabled", p.eqEnabled)
                        put("eqPreset", p.eqPreset.name)
                        put("bands", p.eqBandGainsDb.joinToString(","))
                        put("bass", p.bassBoostStrength)
                        put("width", p.stereoWidthPercent)
                        put("crossfeed", p.crossfeedEnabled)
                        put("warmth", p.tubeWarmthPercent)
                        put("compressor", p.carCompressorEnabled)
                        put("limiter", p.limiterEnabled)
                        put("contour", p.psychoacousticContourEnabled)
                    }
                )
            }
            return root.toString()
        }

        internal fun parseDeviceProfilesJson(raw: String): Map<String, DeviceAudioProfile> {
            if (raw.isBlank()) return emptyMap()
            return runCatching {
                val root = JSONObject(raw)
                val out = linkedMapOf<String, DeviceAudioProfile>()
                val keys = root.keys()
                while (keys.hasNext()) {
                    val key = keys.next()
                    val o = root.optJSONObject(key) ?: continue
                    val preset = runCatching { EqPreset.valueOf(o.optString("eqPreset")) }.getOrNull() ?: EqPreset.CAR
                    val bands = o.optString("bands")
                        .split(',')
                        .mapNotNull { it.toFloatOrNull() }
                        .takeIf { it.size == 5 } ?: preset.bandGainsDb
                    out[key] = DeviceAudioProfile(
                        deviceKey = key,
                        deviceLabel = o.optString("label").ifBlank { key },
                        bitPerfectDirect = o.optBoolean("bitPerfect", false),
                        eqEnabled = o.optBoolean("eqEnabled", false),
                        eqPreset = preset,
                        eqBandGainsDb = bands,
                        bassBoostStrength = o.optInt("bass", preset.defaultBassBoost).coerceIn(0, 1000),
                        stereoWidthPercent = o.optInt("width", 100).coerceIn(60, 160),
                        crossfeedEnabled = o.optBoolean("crossfeed", false),
                        tubeWarmthPercent = o.optInt("warmth", 0).coerceIn(0, 100),
                        carCompressorEnabled = o.optBoolean("compressor", false),
                        limiterEnabled = o.optBoolean("limiter", true),
                        psychoacousticContourEnabled = o.optBoolean("contour", false)
                    )
                }
                out
            }.getOrDefault(emptyMap())
        }
    }

    // ==================== USER PLAYLISTS ====================

    private val playlistsKey = stringPreferencesKey("user_playlists_v1")

    val playlistsFlow: Flow<List<UserPlaylist>> = context.radioDriveDataStore.data
        .map { it[playlistsKey].orEmpty() }
        .distinctUntilChanged()
        .map { PlaylistCodec.decode(it) }

    /** Atomically transforms the stored playlists (read-modify-write inside one DataStore edit). */
    suspend fun updatePlaylists(transform: (List<UserPlaylist>) -> List<UserPlaylist>) {
        context.radioDriveDataStore.edit { prefs ->
            val current = PlaylistCodec.decode(prefs[playlistsKey].orEmpty())
            prefs[playlistsKey] = PlaylistCodec.encode(transform(current))
        }
    }

    // ==================== LISTENING STATS ====================

    private val listeningStatsKey = stringPreferencesKey("listening_stats_v1")

    val listeningStatsFlow: Flow<String> = context.radioDriveDataStore.data
        .map { it[listeningStatsKey].orEmpty() }
        .distinctUntilChanged()

    private val lbEnabledKey = booleanPreferencesKey("listenbrainz_enabled")
    private val lbTokenKey = stringPreferencesKey(LB_TOKEN_KEY)
    private val lbUserKey = stringPreferencesKey("listenbrainz_user")
    private val lbQueueKey = stringPreferencesKey(LB_QUEUE_KEY)
    private val lbErrorKey = stringPreferencesKey("listenbrainz_error")

    val listenBrainzFlow: Flow<ListenBrainzState> = context.radioDriveDataStore.data
        .map { p ->
            ListenBrainzState(
                enabled = p[lbEnabledKey] ?: false,
                token = p[lbTokenKey].orEmpty(),
                userName = p[lbUserKey].orEmpty(),
                queued = ListenBrainzPayload.decodeQueue(p[lbQueueKey].orEmpty()).size,
                lastError = p[lbErrorKey].orEmpty()
            )
        }
        .distinctUntilChanged()

    suspend fun setListenBrainzAccount(token: String, userName: String) {
        context.radioDriveDataStore.edit {
            it[lbTokenKey] = token.trim()
            it[lbUserKey] = userName
            it[lbEnabledKey] = token.isNotBlank()
            it[lbErrorKey] = ""
        }
    }

    suspend fun setListenBrainzEnabled(enabled: Boolean) {
        context.radioDriveDataStore.edit { it[lbEnabledKey] = enabled }
    }

    suspend fun setListenBrainzError(message: String) {
        context.radioDriveDataStore.edit { it[lbErrorKey] = message }
    }

    suspend fun listenBrainzQueue(): List<LbListen> =
        ListenBrainzPayload.decodeQueue(context.radioDriveDataStore.data.first()[lbQueueKey].orEmpty())

    suspend fun updateListenBrainzQueue(transform: (List<LbListen>) -> List<LbListen>) {
        context.radioDriveDataStore.edit { p ->
            p[lbQueueKey] = ListenBrainzPayload.encodeQueue(transform(ListenBrainzPayload.decodeQueue(p[lbQueueKey].orEmpty())))
        }
    }

    private val extrasKey = stringPreferencesKey("extras_v1")

    val extrasFlow: Flow<ExtrasSettings> = context.radioDriveDataStore.data
        .map { ExtrasSettings.decode(it[extrasKey]) }
        .distinctUntilChanged()

    suspend fun updateExtras(transform: (ExtrasSettings) -> ExtrasSettings) {
        context.radioDriveDataStore.edit { p ->
            val old = ExtrasSettings.decode(p[extrasKey])
            p[extrasKey] = PodcastSync.stamp(old, transform(old), System.currentTimeMillis()).encode()
        }
    }

    private val recentPlaysKey = stringPreferencesKey("recent_plays_v1")

    /** "Ostatnio odtwarzane" on the Start tab, newest first. */
    val recentPlaysFlow: Flow<List<RecentPlay>> = context.radioDriveDataStore.data
        .map { RecentPlays.decode(it[recentPlaysKey]) }
        .distinctUntilChanged()

    suspend fun upsertRecentPlay(entry: RecentPlay) {
        context.radioDriveDataStore.edit { p -> p[recentPlaysKey] = RecentPlays.encode(RecentPlays.upsert(RecentPlays.decode(p[recentPlaysKey]), entry)) }
    }

    suspend fun removeRecentPlay(id: String) {
        context.radioDriveDataStore.edit { p -> p[recentPlaysKey] = RecentPlays.encode(RecentPlays.remove(RecentPlays.decode(p[recentPlaysKey]), id)) }
    }

    suspend fun clearRecentPlays() {
        context.radioDriveDataStore.edit { p -> p.remove(recentPlaysKey) }
    }

    private val podcastsKey = stringPreferencesKey("podcasts_v1")
    private val podcastProgressKey = stringPreferencesKey("podcast_progress_v1")

    val podcastsFlow: Flow<List<PodcastSubscription>> = context.radioDriveDataStore.data
        .map { PodcastCodec.decodeSubs(it[podcastsKey].orEmpty()) }
        .distinctUntilChanged()

    val podcastProgressFlow: Flow<Map<String, Long>> = context.radioDriveDataStore.data
        .map { PodcastCodec.decodeProgress(it[podcastProgressKey].orEmpty()) }
        .distinctUntilChanged()

    private val podcastHeardAtKey = stringPreferencesKey("podcast_heard_at_v1")

    /** When the started episodes were last listened to (since 3.8.20). */
    val podcastHeardAtFlow: Flow<Map<String, Long>> = context.radioDriveDataStore.data
        .map { PodcastCodec.decodeProgress(it[podcastHeardAtKey].orEmpty()) }
        .distinctUntilChanged()

    private fun noteHeard(p: MutablePreferences, audioUrls: Collection<String>) {
        if (audioUrls.isEmpty()) return
        val now = System.currentTimeMillis()
        p[podcastHeardAtKey] = PodcastCodec.encodeProgress(StartedEpisodes.heard(PodcastCodec.decodeProgress(p[podcastHeardAtKey].orEmpty()), audioUrls, now))
    }

    suspend fun updatePodcasts(transform: (List<PodcastSubscription>) -> List<PodcastSubscription>) {
        context.radioDriveDataStore.edit { p ->
            p[podcastsKey] = PodcastCodec.encodeSubs(transform(PodcastCodec.decodeSubs(p[podcastsKey].orEmpty())))
        }
    }

    /** Episode position by audio url; [PodcastCodec.FINISHED] marks a played episode. */
    suspend fun setPodcastProgress(audioUrl: String, positionMs: Long) {
        context.radioDriveDataStore.edit { p ->
            val map = PodcastCodec.decodeProgress(p[podcastProgressKey].orEmpty()).toMutableMap()
            map.remove(audioUrl)
            map[audioUrl] = positionMs
            p[podcastProgressKey] = PodcastCodec.encodeProgress(map)
            if (positionMs > 0L) noteHeard(p, listOf(audioUrl))
        }
    }

    /** Several episode positions at once (progress sync). */
    suspend fun setPodcastProgressAll(updates: Map<String, Long>) {
        if (updates.isEmpty()) return
        context.radioDriveDataStore.edit { p ->
            val map = PodcastCodec.decodeProgress(p[podcastProgressKey].orEmpty()).toMutableMap()
            updates.forEach { (url, pos) -> map.remove(url); map[url] = pos }
            p[podcastProgressKey] = PodcastCodec.encodeProgress(map)
            noteHeard(p, updates.filterValues { it > 0L }.keys)
        }
    }

    /** Changes positions by hand: nothing was listened to, so each episode keeps its turn in "W trakcie". */
    suspend fun correctPodcastProgress(updates: Map<String, Long>) {
        if (updates.isEmpty()) return
        context.radioDriveDataStore.edit { p ->
            p[podcastProgressKey] = PodcastCodec.encodeProgress(PodcastCodec.decodeProgress(p[podcastProgressKey].orEmpty()) + updates)
        }
    }

    /** Forgets the positions of these episodes (a podcast removed together with its data). */
    suspend fun removePodcastProgress(audioUrls: Collection<String>) {
        if (audioUrls.isEmpty()) return
        val drop = audioUrls.toSet()
        context.radioDriveDataStore.edit { p ->
            val map = PodcastCodec.decodeProgress(p[podcastProgressKey].orEmpty()).filterKeys { it !in drop }
            p[podcastProgressKey] = PodcastCodec.encodeProgress(map)
        }
    }

    /** Marks an episode finished and takes it off the "Do posłuchania" list in one write. */
    suspend fun finishPodcastEpisode(audioUrl: String) {
        context.radioDriveDataStore.edit { p ->
            val map = PodcastCodec.decodeProgress(p[podcastProgressKey].orEmpty()).toMutableMap()
            map.remove(audioUrl)
            map[audioUrl] = PodcastCodec.FINISHED
            p[podcastProgressKey] = PodcastCodec.encodeProgress(map)
            p[listeningTopsKey]?.let { p[listeningTopsKey] = ListeningStats.recordEpisodeFinished(it, audioUrl) }
            val extras = ExtrasSettings.decode(p[extrasKey])
            if (PodcastQueue.contains(extras.podcastQueue, audioUrl)) {
                val without = extras.copy(podcastQueue = PodcastQueue.remove(extras.podcastQueue, audioUrl))
                p[extrasKey] = PodcastSync.stamp(extras, without, System.currentTimeMillis()).encode()
            }
        }
    }

    private val alarmKey = stringPreferencesKey("alarm_v1")

    val alarmFlow: Flow<AlarmConfig> = context.radioDriveDataStore.data
        .map { AlarmConfig.decode(it[alarmKey]) }
        .distinctUntilChanged()

    suspend fun setAlarm(config: AlarmConfig) {
        context.radioDriveDataStore.edit { it[alarmKey] = config.encode() }
    }

    private val radioHistoryKey = stringPreferencesKey("radio_history_v1")

    suspend fun loadRadioHistory(): String = context.radioDriveDataStore.data.first()[radioHistoryKey].orEmpty()

    suspend fun saveRadioHistory(json: String) {
        context.radioDriveDataStore.edit { it[radioHistoryKey] = json }
    }

    private val listeningTopsKey = stringPreferencesKey("listening_tops_v1")

    val listeningTopsFlow: Flow<String> = context.radioDriveDataStore.data
        .map { it[listeningTopsKey].orEmpty() }
        .distinctUntilChanged()

    suspend fun recordTrackPlay(artist: String, album: String, title: String) {
        context.radioDriveDataStore.edit { prefs ->
            // first: what was counted before 3.8.9 must not include this play twice
            val years = yearStatsOf(prefs)
            prefs[listeningTopsKey] = ListeningStats.recordPlay(prefs[listeningTopsKey].orEmpty(), artist, album, title)
            prefs[yearStatsKey] = YearStats.recordPlay(years, LocalDate.now().year, artist, title)
        }
    }

    // ---------- "Podsumowanie roku" ----------

    private val yearStatsKey = stringPreferencesKey("listening_years_v1")

    private fun yearStatsOf(p: Preferences): String =
        YearStats.startFrom(p[yearStatsKey].orEmpty(), p[listeningStatsKey].orEmpty(), p[listeningTopsKey].orEmpty())

    val yearStatsFlow: Flow<String> = context.radioDriveDataStore.data.map(::yearStatsOf).distinctUntilChanged()

    /** Listening time of one station, book ([subtitle]: its author) or podcast, in the year of [day]. */
    suspend fun addYearTime(day: LocalDate, kind: YearStats.Kind, title: String, subtitle: String, ms: Long) {
        context.radioDriveDataStore.edit { it[yearStatsKey] = YearStats.recordTime(yearStatsOf(it), day.year, kind, title, subtitle, ms) }
    }

    /** Listening time of one podcast (for the statistics and "Dla Ciebie"). */
    suspend fun addPodcastTime(feedUrl: String, title: String, ms: Long, silenceSavedMs: Long = 0L) {
        context.radioDriveDataStore.edit { prefs ->
            prefs[yearStatsKey] = YearStats.recordTime(yearStatsOf(prefs), LocalDate.now().year, YearStats.Kind.PODCAST, title, "", ms)
            val withTime = ListeningStats.recordPodcastTime(prefs[listeningTopsKey].orEmpty(), feedUrl, title, ms)
            prefs[listeningTopsKey] = ListeningStats.recordSilenceSaved(withTime, feedUrl, silenceSavedMs)
        }
    }

    /** Which episodes were listened to ([heardMs]: audio url -> feed url and time), for "finished" and "given up". */
    suspend fun addEpisodeTimes(heardMs: Map<String, Pair<String, Long>>, day: LocalDate) {
        if (heardMs.isEmpty()) return
        context.radioDriveDataStore.edit { p ->
            val progress = PodcastCodec.decodeProgress(p[podcastProgressKey].orEmpty())
            var tops = p[listeningTopsKey].orEmpty()
            heardMs.forEach { (url, t) ->
                // the last seconds of an episode already counted as finished
                if (progress[url] != PodcastCodec.FINISHED) tops = ListeningStats.recordEpisodeTime(tops, url, t.first, t.second, day)
            }
            p[listeningTopsKey] = ListeningStats.settleEpisodes(tops, day) { progress[it] == PodcastCodec.FINISHED }
        }
    }

    private val episodeBookmarksKey = stringPreferencesKey("episode_bookmarks_v1")

    val episodeBookmarksFlow: Flow<List<EpisodeBookmark>> = context.radioDriveDataStore.data
        .map { EpisodeBookmarks.decode(it[episodeBookmarksKey]) }
        .distinctUntilChanged()

    suspend fun updateEpisodeBookmarks(transform: (List<EpisodeBookmark>) -> List<EpisodeBookmark>) {
        context.radioDriveDataStore.edit { p ->
            val old = EpisodeBookmarks.decode(p[episodeBookmarksKey])
            val new = transform(old)
            p[episodeBookmarksKey] = EpisodeBookmarks.encode(new)
            val deleted = old.map { it.createdAtMs } - new.map { it.createdAtMs }.toSet()
            if (deleted.isNotEmpty()) {
                val extras = ExtrasSettings.decode(p[extrasKey])
                val all = (extras.podcastBookmarksDeleted + deleted).sortedDescending().take(PodcastSync.MAX_REMEMBERED).toSet()
                p[extrasKey] = extras.copy(podcastBookmarksDeleted = all).encode()
            }
        }
    }

    suspend fun addListeningTime(day: LocalDate, deltasMs: Map<String, Long>, hoursMs: Map<Int, Long> = emptyMap()) {
        if (deltasMs.values.all { it <= 0L }) return
        context.radioDriveDataStore.edit { prefs ->
            prefs[listeningStatsKey] = ListeningStats.merge(prefs[listeningStatsKey].orEmpty(), day, deltasMs, hoursMs)
        }
    }

    // ==================== USER BACKUP (export / import JSON) ====================

    /** Snapshot of every stored preference keyed by name (values keep their DataStore type). */
    /** Everything except secrets and transient queues (the ListenBrainz token never leaves the device). */
    suspend fun exportRawPreferences(): Map<String, Any> =
        context.radioDriveDataStore.data.first().asMap().mapKeys { it.key.name }
            .filterKeys { it !in BACKUP_EXCLUDED_KEYS }

    /** Writes typed values back; unknown types are skipped, existing keys not in [values] stay. */
    suspend fun importRawPreferences(values: Map<String, Any>) {
        context.radioDriveDataStore.edit { prefs ->
            values.filterKeys { it !in BACKUP_EXCLUDED_KEYS }.forEach { (name, value) ->
                @Suppress("UNCHECKED_CAST")
                when (value) {
                    is Boolean -> prefs[booleanPreferencesKey(name)] = value
                    is Int -> prefs[intPreferencesKey(name)] = value
                    is Long -> prefs[longPreferencesKey(name)] = value
                    is Float -> prefs[floatPreferencesKey(name)] = value
                    is Double -> prefs[doublePreferencesKey(name)] = value
                    is String -> prefs[stringPreferencesKey(name)] = value
                    is Set<*> -> prefs[stringSetPreferencesKey(name)] = value.filterIsInstance<String>().toSet()
                }
            }
        }
    }

}
