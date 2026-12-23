package pl.radiodrive.app.ui.host

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import kotlinx.coroutines.launch
import pl.radiodrive.app.data.ExtrasSettings
import pl.radiodrive.app.data.PodcastSubscription
import pl.radiodrive.app.data.RecentPlay
import pl.radiodrive.app.data.YouTubeChannels
import pl.radiodrive.app.ui.podcast.PodcastController
import pl.radiodrive.app.ui.screens.EpisodeAboutSheet
import pl.radiodrive.app.ui.screens.EpisodeBookmarksSheet
import pl.radiodrive.app.ui.screens.EpisodeListEditor
import pl.radiodrive.app.ui.screens.EpisodeListPicker
import pl.radiodrive.app.ui.screens.PlaylistNameDialog
import pl.radiodrive.app.ui.screens.PodcastActions
import pl.radiodrive.app.ui.screens.PodcastManageActions
import pl.radiodrive.app.ui.screens.PodcastManageSheet
import pl.radiodrive.app.ui.screens.PodcastTabModel
import pl.radiodrive.app.ui.screens.SharedYouTubeDialog
import pl.radiodrive.app.ui.screens.YouTubeSubscriptionsSheet

/** Which windows of the Podcasts tab are open. */
@Stable
internal class PodcastWindowsState(manage: MutableState<Boolean>, bookmarks: MutableState<Boolean>, youTubeSubs: MutableState<Boolean>) {
    /** "Zarządzaj": order, groups, OPML. */
    var manage by manage
    var bookmarks by bookmarks
    /** Channels from the YouTube account or a Takeout file. */
    var youTubeSubs by youTubeSubs

    fun closeAll() {
        manage = false
        bookmarks = false
        youTubeSubs = false
    }
}

@Composable
internal fun rememberPodcastWindows(): PodcastWindowsState {
    val manage = rememberSaveable { mutableStateOf(false) }
    val bookmarks = rememberSaveable { mutableStateOf(false) }
    val youTubeSubs = rememberSaveable { mutableStateOf(false) }
    return remember(manage, bookmarks, youTubeSubs) { PodcastWindowsState(manage, bookmarks, youTubeSubs) }
}

@Composable
internal fun rememberPodcastTabModel(center: PodcastController, extras: ExtrasSettings, recentPlays: List<RecentPlay>, actions: PodcastActions): PodcastTabModel {
    val subscriptions by center.podcasts.collectAsStateWithLifecycle()
    val podcastProgress by center.podcastProgress.collectAsStateWithLifecycle()
    val podcastBrowse by center.podcastBrowse.collectAsStateWithLifecycle()
    val podcastLibrary by center.podcastLibrary.collectAsStateWithLifecycle()
    val podcastListened by center.podcastListened.collectAsStateWithLifecycle()
    val heardAt by center.podcastHeardAt.collectAsStateWithLifecycle()
    val silenceSaved by center.silenceSaved.collectAsStateWithLifecycle()
    val removal by center.manage.podcastRemoval.collectAsStateWithLifecycle()
    val catalog by center.youTube.youTubeCatalog.collectAsStateWithLifecycle()
    val newChannels by center.youTube.ytNewChannels.collectAsStateWithLifecycle()
    val bookmarks by center.episodeBookmarks.collectAsStateWithLifecycle()
    return PodcastTabModel(
        subscriptions = subscriptions,
        progress = podcastProgress,
        browse = podcastBrowse,
        library = podcastLibrary,
        extras = extras,
        actions = actions,
        removal = removal,
        catalog = catalog,
        ytNewChannels = newChannels,
        listenedMs = podcastListened,
        silenceSavedMs = silenceSaved,
        bookmarkCount = bookmarks.size,
        recentPlays = recentPlays,
        heardAt = heardAt
    )
}

/** Everything of the podcasts that opens over the tab. [tabRequest] grows each time the tab is asked for. */
@Composable
internal fun PodcastWindows(center: PodcastController, windows: PodcastWindowsState, extras: ExtrasSettings, tabRequest: Int, onShowTab: () -> Unit) {
    val subscriptions by center.podcasts.collectAsStateWithLifecycle()
    val progress by center.podcastProgress.collectAsStateWithLifecycle()
    val requestYouTubeAccess = rememberYouTubeAccess(center.youTube)
    val sharedYouTube by center.youTube.sharedYouTube.collectAsStateWithLifecycle()
    sharedYouTube?.let { shared ->
        SharedYouTubeDialog(
            state = shared,
            onFollow = { channel ->
                center.youTube.dismissSharedYouTube()
                onShowTab()
                center.openPodcast(channel, subscribeOnSuccess = true)
            },
            onOpenChannel = { channel ->
                center.youTube.dismissSharedYouTube()
                onShowTab()
                center.openPodcast(channel)
            },
            onPlayVideo = { meta, id ->
                center.youTube.dismissSharedYouTube()
                center.play.playPodcastEpisode(YouTubeChannels.singleVideoFeed(meta, id), 0)
            },
            onDismiss = center.youTube::dismissSharedYouTube
        )
    }
    val bookmarks by center.episodeBookmarks.collectAsStateWithLifecycle()
    if (windows.bookmarks) {
        EpisodeBookmarksSheet(
            bookmarks = bookmarks,
            onPlay = { windows.bookmarks = false; center.play.playEpisodeBookmark(it) },
            onDelete = center::deleteEpisodeBookmark,
            onDismiss = { windows.bookmarks = false }
        )
    }
    val episodeInfo by center.details.episodeInfo.collectAsStateWithLifecycle()
    episodeInfo?.let { info ->
        EpisodeAboutSheet(
            info = info,
            stored = progress[info.episode.audioUrl],
            onPlay = { at -> center.details.closeEpisodeInfo(); center.play.playEpisodeOf(info.subscription, info.episode, at) },
            onPickLists = { center.lists.pickEpisodeLists(info.subscription, info.episode) },
            onOpenPodcast = {
                center.details.closeEpisodeInfo()
                center.openPodcast(info.subscription)
            },
            onDismiss = center.details::closeEpisodeInfo
        )
    }
    val listPick by center.lists.listPick.collectAsStateWithLifecycle()
    if (listPick.isNotEmpty()) {
        EpisodeListPicker(
            items = listPick,
            queue = extras.podcastQueue,
            // the others choose their episodes themselves
            lists = extras.podcastLists.filter { it.rule == null },
            onToggleQueue = { center.episodes.toggleQueue(listPick) },
            onToggle = { id -> center.lists.toggleOnEpisodeList(id, listPick) },
            onCreate = { name -> center.lists.createEpisodeList(name, listPick) },
            onDismiss = center.lists::closeListPick
        )
    }
    val listRenamed by center.lists.listRenamed.collectAsStateWithLifecycle()
    extras.podcastLists.firstOrNull { it.id == listRenamed }?.let { list ->
        PlaylistNameDialog(
            title = "Zmień nazwę",
            initial = list.name,
            confirmLabel = "Zapisz",
            onConfirm = { name ->
                center.lists.renameEpisodeList(list.id, name)
                center.lists.askEpisodeListName(null)
            },
            onDismiss = { center.lists.askEpisodeListName(null) },
            label = "Nazwa listy"
        )
    }
    val listEdited by center.lists.listEdited.collectAsStateWithLifecycle()
    listEdited?.let { edit ->
        val library by center.podcastLibrary.collectAsStateWithLifecycle()
        EpisodeListEditor(
            list = edit.list,
            subscriptions = subscriptions,
            feeds = library.feeds,
            extras = extras,
            progress = progress,
            onSave = center.lists::saveEpisodeList,
            onDismiss = center.lists::closeListEdit
        )
    }
    if (windows.manage) ManageWindow(center, windows, subscriptions, progress, extras, onShowTab)
    // Weekly, while the Podcasts tab is in use: new YouTube subscriptions (signed-in users only).
    LaunchedEffect(tabRequest, subscriptions.size, extras.ytConnected) {
        if (center.youTube.youTubeCheckDue()) requestYouTubeAccess(false)
    }
    if (windows.youTubeSubs) YouTubeSubscriptionsWindow(center, windows, subscriptions, extras, onSignIn = { requestYouTubeAccess(true) })
}

@Composable
private fun ManageWindow(
    center: PodcastController,
    windows: PodcastWindowsState,
    subscriptions: List<PodcastSubscription>,
    progress: Map<String, Long>,
    extras: ExtrasSettings,
    onShowTab: () -> Unit
) {
    val library by center.podcastLibrary.collectAsStateWithLifecycle()
    val removal by center.manage.podcastRemoval.collectAsStateWithLifecycle()
    val opmlExportLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("text/x-opml")
    ) { uri -> if (uri != null) center.manage.exportOpml(uri) }
    val opmlImportLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri -> if (uri != null) center.manage.importOpml(uri) }
    val manageActions = remember(center) {
        PodcastManageActions(
            open = { sub ->
                windows.manage = false
                onShowTab()
                center.openPodcast(sub)
            },
            setSort = center.manage::setPodcastSort,
            assignGroup = center.manage::setPodcastGroup,
            move = center.manage::movePodcast,
            unsubscribe = center.manage::unsubscribePodcasts,
            undo = center.manage::undoPodcastRemoval,
            markAllPlayed = center.episodes::markPodcastPlayed,
            deleteDownloads = center.manage::deletePodcastDownloads,
            refresh = center::refreshPodcast,
            exportOpml = { opmlExportLauncher.launch("3DAC-podcasty.opml") },
            importOpml = { opmlImportLauncher.launch(arrayOf("text/x-opml", "text/xml", "application/xml", "application/octet-stream", "*/*")) },
            importYouTube = {
                windows.manage = false
                windows.youTubeSubs = true
            },
            downloadSizes = center.manage::podcastDownloadSizes
        )
    }
    PodcastManageSheet(
        subscriptions = subscriptions,
        library = library,
        progress = progress,
        extras = extras,
        sortMode = extras.podcastSort,
        removal = removal,
        actions = manageActions,
        onDismiss = { windows.manage = false }
    )
}

@Composable
private fun YouTubeSubscriptionsWindow(
    center: PodcastController,
    windows: PodcastWindowsState,
    subscriptions: List<PodcastSubscription>,
    extras: ExtrasSettings,
    onSignIn: () -> Unit
) {
    val state by center.youTube.youTubeSubs.collectAsStateWithLifecycle()
    val catalog by center.youTube.youTubeCatalog.collectAsStateWithLifecycle()
    val youTubeSubsLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri -> if (uri != null) center.youTube.loadYouTubeSubscriptions(uri) }
    YouTubeSubscriptionsSheet(
        state = state,
        subscribed = subscriptions,
        loginOpen = catalog.youtubeLogin,
        connected = extras.ytConnected,
        onSignIn = onSignIn,
        onDisconnect = center.youTube::disconnectYouTube,
        onPickCsv = { youTubeSubsLauncher.launch(arrayOf("text/csv", "text/comma-separated-values", "text/plain", "application/octet-stream")) },
        onCheckRss = center.youTube::checkYouTubeSubscriptionsRss,
        onAdd = { selected, preferRss ->
            center.youTube.addYouTubeChannels(selected, preferRss)
            windows.youTubeSubs = false
        },
        onReset = center.youTube::clearYouTubeSubscriptions,
        onDismiss = { windows.youTubeSubs = false }
    )
}
