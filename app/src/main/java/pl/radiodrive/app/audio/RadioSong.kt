package pl.radiodrive.app.audio

import pl.radiodrive.app.model.RadioStation

/** What a station says it plays now. */
object RadioSong {
    /**
     * The song from what the player shows, or null when the station gives none: its name is in the
     * [title] then, and the [line] below holds the song or only the station's own description.
     * While an advert is skipped ([replaced]) they tell what plays instead of the station.
     */
    fun playing(station: RadioStation?, title: String, line: String, replaced: Boolean = false): String? {
        if (replaced) return null
        val name = station?.name.orEmpty()
        val own = setOf(name, station?.subtitle.orEmpty()).map { it.trim().lowercase() }
        return listOf(line, title).map { it.trim() }.firstOrNull { it.length >= 4 && it.lowercase() !in own }
    }
}
