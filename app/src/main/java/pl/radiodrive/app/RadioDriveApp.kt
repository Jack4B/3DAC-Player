package pl.radiodrive.app

import android.app.Application
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import pl.radiodrive.app.data.AppPreferencesRepository
import pl.radiodrive.app.data.ArtworkCacheManager
import pl.radiodrive.app.data.IncrementalLibraryIndexer
import pl.radiodrive.app.data.LibraryDatabase
import pl.radiodrive.app.data.RadioBrowserClient

class RadioDriveApp : Application() {
    /**
     * Process-wide scope for short persistence writes (session state, audiobook progress) that must
     * survive the cancellation of a Service/ViewModel scope, e.g. when RadioMediaService.onDestroy()
     * saves the final position and immediately cancels its own scope.
     */
    val applicationScope: CoroutineScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    lateinit var preferencesRepository: AppPreferencesRepository
        private set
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
        preferencesRepository = AppPreferencesRepository(this)
        libraryDatabase = LibraryDatabase(this)
        artworkCache = ArtworkCacheManager(this)
        libraryIndexer = IncrementalLibraryIndexer(this, libraryDatabase, artworkCache)
        radioBrowserClient = RadioBrowserClient()
    }
}
