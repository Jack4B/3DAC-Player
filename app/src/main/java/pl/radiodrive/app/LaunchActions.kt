package pl.radiodrive.app

/** Intent actions used by launcher shortcuts (res/xml/shortcuts.xml) and the Quick Settings tile. */
object LaunchActions {
    const val RESUME = "pl.radiodrive.app.action.RESUME"
    const val PLAY_RADIO = "pl.radiodrive.app.action.PLAY_RADIO"
    const val RESUME_AUDIOBOOK = "pl.radiodrive.app.action.RESUME_AUDIOBOOK"
    const val CAR_MODE = "pl.radiodrive.app.action.CAR_MODE"
    /** Opens Settings → Salon mode (quick tile tap before the module is set up). */
    const val SALON_SETTINGS = "pl.radiodrive.app.action.SALON_SETTINGS"
}
