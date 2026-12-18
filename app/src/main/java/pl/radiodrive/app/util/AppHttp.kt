package pl.radiodrive.app.util

import pl.radiodrive.app.BuildConfig

/** Single source of truth for the HTTP identity of the app (kept in sync with versionName). */
object AppHttp {
    const val PROJECT_URL = "https://github.com/Jack4B/3DAC-Player"

    /** Identifies the app to public APIs (LRCLIB, Radio Browser, Open Library, iTunes, GitHub). */
    val USER_AGENT: String = "3DACPlayer/${BuildConfig.VERSION_NAME} (Android; $PROJECT_URL)"

    /** Some Icecast/Shoutcast servers reject non-browser agents, so streams keep a Mozilla prefix. */
    val STREAM_USER_AGENT: String = "Mozilla/5.0 (Android) 3DACPlayer/${BuildConfig.VERSION_NAME}"
}
