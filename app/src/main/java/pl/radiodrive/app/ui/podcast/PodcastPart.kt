package pl.radiodrive.app.ui.podcast

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import pl.radiodrive.app.RadioDriveApp
import pl.radiodrive.app.data.AppPreferencesRepository
import pl.radiodrive.app.data.ExtrasSettings
import pl.radiodrive.app.data.PodcastLibraryState
import pl.radiodrive.app.data.PodcastSubscription
import pl.radiodrive.app.model.OfflineTrack
import pl.radiodrive.app.ui.screens.PodcastBrowseState
import pl.radiodrive.app.util.plural

/** One area of [PodcastController]; all of them work on its shared state. */
abstract class PodcastPart(protected val center: PodcastController) {
    protected val app: RadioDriveApp get() = center.app
    protected val prefs: AppPreferencesRepository get() = center.prefs
    protected val scope: CoroutineScope get() = center.scope
    protected val extras: StateFlow<ExtrasSettings> get() = center.extras
    protected val podcasts: StateFlow<List<PodcastSubscription>> get() = center.podcasts
    protected val podcastProgress: StateFlow<Map<String, Long>> get() = center.podcastProgress
    protected val browse: MutableStateFlow<PodcastBrowseState> get() = center.browse
    protected val library: MutableStateFlow<PodcastLibraryState> get() = center.library

    protected fun playQueue(title: String, tracks: List<OfflineTrack>, start: Int, positionMs: Long) = center.playQueue(title, tracks, start, positionMs)

    protected fun showFeedback(message: String) = center.showFeedback(message)
}

internal fun countLabel(n: Int, one: String, few: String, many: String): String = plural(n, one, few, many)
