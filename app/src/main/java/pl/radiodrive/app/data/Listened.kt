package pl.radiodrive.app.data

/** What was listened to since it was last written down; times in milliseconds. */
data class Listened(
    /** By [ListeningStats.sourceKey]. */
    val bySourceMs: Map<String, Long> = emptyMap(),
    /** By hour of the day. */
    val byHourMs: Map<Int, Long> = emptyMap(),
    /** Stations and books, for "Podsumowanie roku". */
    val titles: Map<Title, Long> = emptyMap(),
    /** By feed url. */
    val podcasts: Map<String, PodcastTime> = emptyMap(),
    /** By audio url. */
    val episodes: Map<String, EpisodeTime> = emptyMap()
) {
    data class Title(val kind: YearStats.Kind, val title: String, val author: String = "")
    data class PodcastTime(val title: String, val ms: Long = 0L, val silenceSavedMs: Long = 0L)
    data class EpisodeTime(val feedUrl: String, val ms: Long = 0L)

    val isEmpty: Boolean get() = bySourceMs.values.none { it > 0L }
}
