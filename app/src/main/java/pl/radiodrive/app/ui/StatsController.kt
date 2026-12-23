package pl.radiodrive.app.ui

import java.time.LocalDate
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.withContext
import pl.radiodrive.app.data.AppPreferencesRepository
import pl.radiodrive.app.data.ListeningStats
import pl.radiodrive.app.data.PodcastAdvice
import pl.radiodrive.app.data.YearStats
import pl.radiodrive.app.model.Audiobook
import pl.radiodrive.app.ui.screens.ListeningStatsDetails

/** Listening statistics and "Podsumowanie roku". */
class StatsController(
    private val prefs: AppPreferencesRepository,
    scope: CoroutineScope,
    audiobooks: Flow<List<Audiobook>>
) {
    val label: StateFlow<String> = prefs.listeningStatsFlow
        .map { ListeningStats.summaryPl(it, LocalDate.now()) }
        .stateIn(scope, SharingStarted.WhileSubscribed(5_000), "")

    val details: StateFlow<ListeningStatsDetails> = combine(
        prefs.listeningStatsFlow,
        prefs.listeningTopsFlow,
        audiobooks,
        prefs.extrasFlow,
        combine(prefs.podcastsFlow, prefs.recentPlaysFlow) { subs, recent -> subs to recent }
    ) { daily, tops, books, extras, (podcasts, recent) ->
        val today = LocalDate.now()
        val podcastTimes = ListeningStats.podcastTimes(tops)
        val episodesSince = ListeningStats.episodesSince(tops)
        ListeningStatsDetails(
            goalMin = extras.dailyGoalMin,
            goalDaysThisWeek = ListeningStats.goalDaysThisWeek(daily, today, extras.dailyGoalMin),
            weeklySummary = extras.weeklySummary,
            year = today.year,
            months = ListeningStats.monthlySeries(daily, today.year),
            days = ListeningStats.dailySeries(daily, today, 30),
            comparisons = listOf(7, 30).mapNotNull { d -> ListeningStats.comparisonPl(daily, today, d)?.let { d to it } }.toMap(),
            hours = listOf(7, 30).associateWith { ListeningStats.hours(daily, today, it) },
            streakDays = ListeningStats.streakDays(daily, today),
            topArtists = ListeningStats.top(tops, "a"),
            topAlbums = ListeningStats.top(tops, "l"),
            topTracks = ListeningStats.top(tops, "t"),
            topPodcasts = podcastTimes.filter { it.ms >= 60_000L }.take(5),
            podcastWeeks = ListeningStats.podcastWeeks(daily, today),
            episodesFinished = podcastTimes.sumOf { it.finished },
            episodesAbandoned = podcastTimes.sumOf { it.abandoned },
            silenceSavedMs = podcastTimes.sumOf { it.silenceSavedMs },
            podcastHints = PodcastAdvice.hints(podcasts, podcastTimes, extras, recent, episodesSince, today),
            completedBooks = books.count { it.isCompleted },
            booksInProgress = books.count { it.isStarted && !it.isCompleted }
        )
    }.stateIn(scope, SharingStarted.WhileSubscribed(5_000), ListeningStatsDetails())

    /** Years with anything to show in "Podsumowanie roku", the latest first. */
    val years: StateFlow<List<YearStats.Summary>> =
        combine(prefs.yearStatsFlow, prefs.listeningStatsFlow) { years, daily ->
            withContext(Dispatchers.Default) {
                YearStats.years(years, daily).map { YearStats.summary(years, daily, it) }
            }
        }.stateIn(scope, SharingStarted.WhileSubscribed(5_000), emptyList())
}
