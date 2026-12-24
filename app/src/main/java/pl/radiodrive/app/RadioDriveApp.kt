package pl.radiodrive.app

import android.app.Application
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.launch
import pl.radiodrive.app.audio.PlaybackEngineBridge
import pl.radiodrive.app.audio.RadioRecorder
import pl.radiodrive.app.cast.RemotePlayback
import pl.radiodrive.app.data.AppPreferencesRepository
import pl.radiodrive.app.data.ArtworkCacheManager
import pl.radiodrive.app.data.IncrementalLibraryIndexer
import pl.radiodrive.app.data.LibraryDatabase
import pl.radiodrive.app.data.ListenBrainzScrobbler
import pl.radiodrive.app.data.RadioBrowserClient
import pl.radiodrive.app.data.RadioHistoryStore
import pl.radiodrive.app.system.AppUpdateManager
import pl.radiodrive.app.system.ShizukuBridgeManager
import pl.radiodrive.app.util.AppLog
import pl.radiodrive.app.util.quietly
import pl.radiodrive.app.widget.NewEpisodesWidgetProvider
import pl.radiodrive.app.work.MaintenanceWorker
import pl.radiodrive.app.work.PodcastWorker

class RadioDriveApp : Application() {
    /**
     * Process-wide scope for short persistence writes (session state, audiobook progress) that must
     * survive the cancellation of a Service/ViewModel scope, e.g. when RadioMediaService.onDestroy()
     * saves the final position and immediately cancels its own scope.
     */
    val applicationScope: CoroutineScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    lateinit var preferencesRepository: AppPreferencesRepository
        private set

    /** Chromecast / DLNA ("Odtwarzaj na urządzeniu"). */
    val remotePlayback: RemotePlayback by lazy {
        RemotePlayback(this, CoroutineScope(SupervisorJob() + Dispatchers.Main))
    }

    val radioRecorder: RadioRecorder by lazy {
        RadioRecorder(this, applicationScope)
    }

    val shizuku: ShizukuBridgeManager by lazy { ShizukuBridgeManager(this) }

    /** New versions of the app: for the settings, the Start screen and the work in the background. */
    val updates: AppUpdateManager by lazy { AppUpdateManager(this) }

    val listenBrainz: ListenBrainzScrobbler by lazy {
        ListenBrainzScrobbler(preferencesRepository, applicationScope)
    }
    lateinit var libraryDatabase: LibraryDatabase
        private set
    lateinit var artworkCache: ArtworkCacheManager
        private set
    lateinit var libraryIndexer: IncrementalLibraryIndexer
        private set
    lateinit var radioBrowserClient: RadioBrowserClient
        private set

    override fun onCreate() {
        super.onCreate()
        AppLog.init(this)
        preferencesRepository = AppPreferencesRepository(this)
        libraryDatabase = LibraryDatabase(this)
        artworkCache = ArtworkCacheManager(this)
        libraryIndexer = IncrementalLibraryIndexer(this, libraryDatabase, artworkCache)
        radioBrowserClient = RadioBrowserClient()
        persistRadioHistory()
        listenBrainz.flush()
        quietly { MaintenanceWorker.schedule(this) }
        quietly { PodcastWorker.schedule(this) }
        keepNewEpisodesWidgetFresh()
    }

    /** The "Nowe odcinki" widget follows subscriptions, the inbox and listening progress. */
    @OptIn(kotlinx.coroutines.FlowPreview::class)
    private fun keepNewEpisodesWidgetFresh() {
        applicationScope.launch {
            combine(
                preferencesRepository.podcastsFlow,
                preferencesRepository.extrasFlow,
                preferencesRepository.podcastProgressFlow
            ) { subs, extras, progress -> Triple(subs, extras.podcastDismissed to extras.podcastQueue, progress.keys) }
                .distinctUntilChanged()
                .drop(1)
                .debounce(2_000L)
                .collect { NewEpisodesWidgetProvider.refresh(this@RadioDriveApp) }
        }
    }

    /** Loads the saved radio history once, then writes it back (debounced) whenever it changes. */
    @OptIn(kotlinx.coroutines.FlowPreview::class)
    private fun persistRadioHistory() {
        applicationScope.launch {
            val saved = RadioHistoryStore.decode(preferencesRepository.loadRadioHistory())
            PlaybackEngineBridge.restoreRadioHistory(saved)
            PlaybackEngineBridge.radioHistory
                .drop(1)
                .debounce(3_000L)
                .collect { preferencesRepository.saveRadioHistory(RadioHistoryStore.encode(it)) }
        }
    }
}
