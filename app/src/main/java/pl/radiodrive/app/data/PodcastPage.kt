package pl.radiodrive.app.data

/** The three parts of the Podcasts tab; the last one used is remembered. */
enum class PodcastPage(val titlePl: String) {
    /** "Do posłuchania", own lists, what was started. */
    LISTEN("Do słuchania"),
    /** Everything new from the followed podcasts. */
    NEW("Nowe"),
    /** The podcasts themselves and where to find more. */
    SHOWS("Podcasty");

    companion object {
        fun of(name: String): PodcastPage = entries.firstOrNull { it.name == name } ?: LISTEN
    }
}
