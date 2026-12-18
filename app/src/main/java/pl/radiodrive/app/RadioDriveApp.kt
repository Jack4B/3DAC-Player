package pl.radiodrive.app

import android.app.Application
import pl.radiodrive.app.data.AppPreferencesRepository
import pl.radiodrive.app.data.ArtworkCacheManager
import pl.radiodrive.app.data.IncrementalLibraryIndexer
import pl.radiodrive.app.data.LibraryDatabase
import pl.radiodrive.app.data.RadioBrowserClient

class RadioDriveApp : Application() {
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
