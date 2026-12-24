package pl.radiodrive.app.ui.host

import android.provider.Settings
import pl.radiodrive.app.ui.podcast.PodcastController
import pl.radiodrive.app.ui.screens.EpisodeListActions
import pl.radiodrive.app.ui.screens.EpisodeSelectionActions
import pl.radiodrive.app.ui.screens.INBOX_LAYOUT_TITLE
import pl.radiodrive.app.ui.screens.InboxDayActions
import pl.radiodrive.app.ui.screens.PodcastActions

/** What the Podcasts tab can do, connected to the parts of [PodcastController]. */
internal fun podcastActions(center: PodcastController, windows: PodcastWindowsState, onOpenSettings: (target: String?) -> Unit) =
    PodcastActions(
        search = center.search::searchPodcasts,
        addByUrl = center::addPodcastByUrl,
        open = { center.openPodcast(it) },
        closeFeed = center::closePodcastFeed,
        subscribe = center::subscribePodcast,
        unsubscribe = center.manage::unsubscribePodcast,
        play = center.play::playPodcastEpisode,
        markPlayed = center.episodes::markPodcastEpisodePlayed,
        setPrefs = center::setPodcastPrefs,
        setNotify = center.settings::setPodcastNotify,
        setAutoDownload = center.settings::setPodcastAutoDownload,
        loadChapters = center.details::loadPodcastChapters,
        playAt = center.play::playPodcastEpisodeAt,
        browseCategory = center::browsePodcastCategory,
        closeDirectory = center::closePodcastDirectory,
        toggleQueue = center.episodes::togglePodcastQueue,
        placeInQueue = center.episodes::placeInPodcastQueue,
        toggleReminder = center.episodes::togglePremiereReminder,
        removeFromQueue = center.episodes::removeFromPodcastQueue,
        forgetStarted = center.episodes::forgetStarted,
        forgetStartedMany = center.episodes::forgetStartedMany,
        playQueue = center.play::playPodcastQueue,
        clearSearch = center.search::clearPodcastSearch,
        loadLibrary = center::loadPodcastLibrary,
        refreshLibrary = center::refreshPodcastLibrary,
        followYouTubeChannel = center::followYouTubeChannel,
        openManage = { windows.manage = true },
        undoRemoval = center.manage::undoPodcastRemoval,
        reviewNewYouTube = {
            center.youTube.reviewNewYouTubeChannels()
            windows.youTubeSubs = true
        },
        dismissNewYouTube = center.youTube::dismissNewYouTubeChannels,
        openPage = center::openPage,
        setInboxView = center::setPodcastInboxView,
        setInboxFilter = center::setPodcastInboxFilter,
        day = InboxDayActions(open = center::openInboxDay, close = center::closeInboxDay, pick = center::pickInInboxDay),
        markPlayedMany = center.episodes::markPodcastEpisodesPlayed,
        dismissMany = center.episodes::dismissPodcastEpisodes,
        queueMany = center.episodes::queuePodcastEpisodes,
        download = center.episodes::downloadPodcastEpisode,
        setAutoHideDays = center.settings::setPodcastAutoHideDays,
        setInboxLayout = center.settings::setInboxLayout,
        setDigest = center.settings::setPodcastDigest,
        setSponsorBlock = center.settings::setSponsorBlock,
        playSet = center.play::playPodcastSet,
        openSettings = { onOpenSettings(null) },
        openInboxSettings = { onOpenSettings(INBOX_LAYOUT_TITLE) },
        searchYouTube = center.search::searchYouTube,
        searchEpisodes = center.search::searchMyEpisodes,
        filterFeed = center.search::filterOpenPodcast,
        playListenNext = center.play::playListenNext,
        setGroup = center::setPodcastGroupFilter,
        assignGroup = center.manage::setPodcastGroup,
        clearSearches = center.search::clearPodcastSearches,
        openBookmarks = { windows.bookmarks = true },
        showInfo = center.details::openEpisodeInfo,
        pickLists = center.lists::pickEpisodeLists,
        lists = EpisodeListActions(
            open = center.lists::openEpisodeList,
            close = center.lists::closeEpisodeList,
            play = center.lists::playEpisodeList,
            rename = center.lists::askEpisodeListName,
            delete = center.lists::deleteEpisodeList,
            place = center.lists::placeOnEpisodeList,
            remove = center.lists::removeFromEpisodeList,
            dropFinished = center.lists::dropFinishedFromEpisodeList,
            queueAll = center.lists::queueEpisodeList,
            showOnStart = center.lists::showListOnStart,
            edit = center.lists::editEpisodeList,
            hide = center.lists::hideOnEpisodeList
        ),
        select = center::select,
        selection = EpisodeSelectionActions(
            clear = center::clearSelection,
            queue = center.episodes::queueSelected,
            pickLists = center.lists::pickListsForSelected,
            markPlayed = center.episodes::markSelectedPlayed
        )
    )

/** Only what Settings → Podcasty i YouTube uses. */
internal fun podcastSettingsActions(center: PodcastController) =
    PodcastActions(
        search = {}, addByUrl = {}, open = {}, closeFeed = {}, subscribe = {}, unsubscribe = {},
        play = { _, _ -> }, markPlayed = { _, _ -> },
        setNotify = center.settings::setPodcastNotify,
        setAutoDownload = center.settings::setPodcastAutoDownload,
        setDownloadLimit = center.settings::setPodcastDownloadLimit,
        setPrefetchNext = center.settings::setPodcastPrefetchNext,
        downloadsUsed = center.manage::podcastDownloadsUsed,
        clearDownloads = center.manage::clearPodcastDownloads,
        setAutoHideDays = center.settings::setPodcastAutoHideDays,
        setInboxLayout = center.settings::setInboxLayout,
        setDigest = center.settings::setPodcastDigest,
        setPremiereToQueue = center.settings::setPremiereToQueue,
        setSponsorBlock = center.settings::setSponsorBlock,
        setContinueQueue = center.settings::setPodcastContinueQueue,
        setYouTubeApiKey = center.settings::setYouTubeApiKey,
        setLeveling = center.settings::setPodcastLeveling,
        setForYou = center.settings::setPodcastForYou
    )
