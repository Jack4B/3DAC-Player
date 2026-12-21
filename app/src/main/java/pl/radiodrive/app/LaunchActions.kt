package pl.radiodrive.app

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
    /** "Słuchaj dalej" tile when the player is not running yet. */
    const val LISTEN_NEXT = "pl.radiodrive.app.action.LISTEN_NEXT"
    const val EXTRA_FEED_URL = "feedUrl"
    const val EXTRA_AUDIO_URL = "audioUrl"
}
