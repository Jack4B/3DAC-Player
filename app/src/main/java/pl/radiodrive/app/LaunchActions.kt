package pl.radiodrive.app

import android.content.Context
import android.content.Intent
import pl.radiodrive.app.data.PodcastEpisode
import pl.radiodrive.app.data.PodcastSubscription

/** Intent actions used by launcher shortcuts (res/xml/shortcuts.xml) and the Quick Settings tile. */
object LaunchActions {
    const val RESUME = "pl.radiodrive.app.action.RESUME"
    const val PLAY_RADIO = "pl.radiodrive.app.action.PLAY_RADIO"
    const val RESUME_AUDIOBOOK = "pl.radiodrive.app.action.RESUME_AUDIOBOOK"
    const val CAR_MODE = "pl.radiodrive.app.action.CAR_MODE"
    /** Opens Settings → Salon mode (quick tile tap before the module is set up). */
    const val SALON_SETTINGS = "pl.radiodrive.app.action.SALON_SETTINGS"
    /** "Nowe odcinki" widget: header opens the inbox, a row plays that episode. */
    const val OPEN_NEW_EPISODES = "pl.radiodrive.app.action.OPEN_NEW_EPISODES"
    const val PLAY_NEW_EPISODE = "pl.radiodrive.app.action.PLAY_NEW_EPISODE"
    /** A notification about new episodes: that podcast's page. */
    const val OPEN_PODCAST = "pl.radiodrive.app.action.OPEN_PODCAST"
    /** The player's own notification: the full player. */
    const val OPEN_PLAYER = "pl.radiodrive.app.action.OPEN_PLAYER"
    /** A notification about a new version: Settings → Aktualizacje. */
    const val OPEN_UPDATES = "pl.radiodrive.app.action.OPEN_UPDATES"
    const val OPEN_STATS = "pl.radiodrive.app.action.OPEN_STATS"
    /** "Słuchaj dalej" tile when the player is not running yet. */
    const val LISTEN_NEXT = "pl.radiodrive.app.action.LISTEN_NEXT"
    const val EXTRA_FEED_URL = "feedUrl"
    const val EXTRA_AUDIO_URL = "audioUrl"
    /** Enough to play an episode that is no longer in the saved feed. */
    const val EXTRA_TITLE = "title"
    const val EXTRA_PODCAST = "podcast"
    const val EXTRA_IMAGE = "image"
    /** The notification whose button was tapped (a button does not close it). */
    const val EXTRA_NOTIFICATION_ID = "notificationId"

    private fun intent(context: Context, action: String): Intent = Intent(context, MainActivity::class.java)
        .setAction(action)
        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP)

    fun openPlayer(context: Context): Intent = intent(context, OPEN_PLAYER)

    fun openStats(context: Context): Intent = intent(context, OPEN_STATS)

    fun openUpdates(context: Context): Intent = intent(context, OPEN_UPDATES)

    fun openNewEpisodes(context: Context): Intent = intent(context, OPEN_NEW_EPISODES)

    fun openPodcast(context: Context, feedUrl: String): Intent = intent(context, OPEN_PODCAST).putExtra(EXTRA_FEED_URL, feedUrl)

    fun playEpisode(context: Context, sub: PodcastSubscription, ep: PodcastEpisode, notificationId: Int): Intent =
        intent(context, PLAY_NEW_EPISODE)
            .putExtra(EXTRA_FEED_URL, sub.feedUrl)
            .putExtra(EXTRA_AUDIO_URL, ep.audioUrl)
            .putExtra(EXTRA_TITLE, ep.title)
            .putExtra(EXTRA_PODCAST, sub.title)
            .putExtra(EXTRA_IMAGE, ep.imageUrl)
            .putExtra(EXTRA_NOTIFICATION_ID, notificationId)
}
