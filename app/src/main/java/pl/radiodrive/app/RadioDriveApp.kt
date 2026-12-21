package pl.radiodrive.app

import android.app.Application
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.launch
import pl.radiodrive.app.data.AppPreferencesRepository
import pl.radiodrive.app.data.ArtworkCacheManager
import pl.radiodrive.app.data.IncrementalLibraryIndexer
import pl.radiodrive.app.data.LibraryDatabase
import pl.radiodrive.app.data.RadioBrowserClient
import pl.radiodrive.app.util.quietly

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
    val remotePlayback: pl.radiodrive.app.cast.RemotePlayback by lazy {
        pl.radiodrive.app.cast.RemotePlayback(this, kotlinx.coroutines.CoroutineScope(SupervisorJob() + Dispatchers.Main))
    }

    val radioRecorder: pl.radiodrive.app.audio.RadioRecorder by lazy {
        pl.radiodrive.app.audio.RadioRecorder(this, applicationScope)
    }

    val listenBrainz: pl.radiodrive.app.data.ListenBrainzScrobbler by lazy {
        pl.radiodrive.app.data.ListenBrainzScrobbler(preferencesRepository, applicationScope)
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
        pl.radiodrive.app.util.AppLog.init(this)
        preferencesRepository = AppPreferencesRepository(this)
        libraryDatabase = LibraryDatabase(this)
        artworkCache = ArtworkCacheManager(this)
        libraryIndexer = IncrementalLibraryIndexer(this, libraryDatabase, artworkCache)
        radioBrowserClient = RadioBrowserClient()
        persistRadioHistory()
        listenBrainz.flush()
        quietly { pl.radiodrive.app.work.MaintenanceWorker.schedule(this) }
        quietly { pl.radiodrive.app.work.PodcastWorker.schedule(this) }
        keepNewEpisodesWidgetFresh()
    }

    /** The "Nowe odcinki" widget follows subscriptions, the inbox and listening progress. */
    @OptIn(kotlinx.coroutines.FlowPreview::class)
    private fun keepNewEpisodesWidgetFresh() {
        applicationScope.launch {
            kotlinx.coroutines.flow.combine(
                preferencesRepository.podcastsFlow,
                preferencesRepository.extrasFlow,
                preferencesRepository.podcastProgressFlow
            ) { subs, extras, progress -> Triple(subs, extras.podcastDismissed to extras.podcastQueue, progress.keys) }
                .distinctUntilChanged()
                .drop(1)
                .debounce(2_000L)
                .collect { pl.radiodrive.app.widget.NewEpisodesWidgetProvider.refresh(this@RadioDriveApp) }
        }
    }

    /** Loads the saved radio history once, then writes it back (debounced) whenever it changes. */
    @OptIn(kotlinx.coroutines.FlowPreview::class)
    private fun persistRadioHistory() {
        applicationScope.launch {
            val saved = pl.radiodrive.app.data.RadioHistoryStore.decode(preferencesRepository.loadRadioHistory())
            pl.radiodrive.app.audio.PlaybackEngineBridge.restoreRadioHistory(saved)
            pl.radiodrive.app.audio.PlaybackEngineBridge.radioHistory
                .drop(1)
                .debounce(3_000L)
                .collect { preferencesRepository.saveRadioHistory(pl.radiodrive.app.data.RadioHistoryStore.encode(it)) }
        }
    }
}
