package pl.radiodrive.app.ui.screens

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import java.time.LocalDate
import java.time.Month
import java.time.format.DateTimeFormatter
import java.time.format.TextStyle
import java.util.Locale
import pl.radiodrive.app.data.ListeningStats
import pl.radiodrive.app.data.PodcastAdvice
import pl.radiodrive.app.data.PodcastRemoval
import pl.radiodrive.app.ui.components.rememberExpandedSheetState
import pl.radiodrive.app.ui.theme.AppShapes

data class ListeningStatsDetails(
    val days: List<ListeningStats.DayStat> = emptyList(),
    val streakDays: Int = 0,
    val topArtists: List<ListeningStats.TopEntry> = emptyList(),
    val topAlbums: List<ListeningStats.TopEntry> = emptyList(),
    val topTracks: List<ListeningStats.TopEntry> = emptyList(),
    val topPodcasts: List<ListeningStats.PodcastTime> = emptyList(),
    val podcastWeeks: List<ListeningStats.WeekStat> = emptyList(),
    val episodesFinished: Int = 0,
    val episodesAbandoned: Int = 0,
    val silenceSavedMs: Long = 0L,
    val podcastHints: List<PodcastAdvice.Hint> = emptyList(),
    val completedBooks: Int = 0,
    val booksInProgress: Int = 0,
    val goalMin: Int = 0,
    val goalDaysThisWeek: Int = 0,
    val weeklySummary: Boolean = true,
    val year: Int = LocalDate.now().year,
    val months: List<ListeningStats.MonthStat> = emptyList()
) {
    /** Today's listening against the daily goal (0..1, capped), null without a goal. */
    val goalFraction: Float? get() = if (goalMin <= 0) null else (todayMs / (goalMin * 60_000f)).coerceIn(0f, 1f)
    val yearMs: Long get() = months.sumOf { it.totalMs }
    val todayMs: Long get() = days.lastOrNull()?.totalMs ?: 0L
    val last30Ms: Long get() = days.sumOf { it.totalMs }
}

/** Series roles: categorical slots 1-4 (blue / orange / aqua / yellow), stepped per mode; validated on both surfaces. */
private data class SeriesColors(val radio: Color, val music: Color, val books: Color, val podcasts: Color)

@Composable
private fun seriesColors(): SeriesColors {
    val dark = MaterialTheme.colorScheme.background.luminance() < 0.5f
    return if (dark) SeriesColors(Color(0xFF338CED), Color(0xFFE76624), Color(0xFF00A888), Color(0xFFD28E05))
    else SeriesColors(Color(0xFF257DE0), Color(0xFFF47230), Color(0xFF00B894), Color(0xFFF2A600))
}

private val dayLabelFormat = DateTimeFormatter.ofPattern("d MMM", Locale.forLanguageTag("pl"))

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun StatsSheet(
    details: ListeningStatsDetails,
    onDismiss: () -> Unit,
    onSetGoal: (Int) -> Unit = {},
    onSetWeeklySummary: (Boolean) -> Unit = {},
    onUnsubscribePodcast: (String) -> Unit = {},
    /** Podcasts removed a moment ago ("Cofnij" is offered). */
    removal: PodcastRemoval? = null,
    onUndoRemoval: () -> Unit = {},
    /** "Podsumowanie roku"; null when there is nothing to show yet. */
    onOpenYearSummary: (() -> Unit)? = null
) {
    val sheetState = rememberExpandedSheetState()
    val colors = seriesColors()
    var selected by remember(details.days.size) { mutableIntStateOf(details.days.lastIndex) }
    var showTable by remember { mutableStateOf(false) }

    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = sheetState) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            Text("Statystyki słuchania", style = MaterialTheme.typography.titleLarge)

            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                StatTile("Dziś", ListeningStats.fmt(details.todayMs), Modifier.weight(1f))
                StatTile("30 dni", ListeningStats.fmt(details.last30Ms), Modifier.weight(1f))
                StatTile("Seria", if (details.streakDays == 1) "1 dzień" else "${details.streakDays} dni", Modifier.weight(1f))
            }

            Surface(shape = AppShapes.large, color = MaterialTheme.colorScheme.surfaceContainerLow) {
                Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text("Ostatnie 30 dni", style = MaterialTheme.typography.titleMedium)
                    val day = details.days.getOrNull(selected)
                    if (day != null) {
                        Text(
                            text = "${day.date.format(dayLabelFormat)}: ${ListeningStats.fmt(day.totalMs)}",
                            style = MaterialTheme.typography.bodyLarge,
                            fontWeight = FontWeight.Medium
                        )
                        Text(
                            text = "radio ${ListeningStats.fmt(day.radioMs)} · muzyka ${ListeningStats.fmt(day.musicMs)} · audiobooki ${ListeningStats.fmt(day.booksMs)} · podcasty ${ListeningStats.fmt(day.podcastsMs)}",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    StackedDayBars(
                        days = details.days,
                        colors = colors,
                        selectedIndex = selected,
                        onSelect = { selected = it }
                    )
                    if (details.days.isNotEmpty()) {
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                            Text(details.days.first().date.format(dayLabelFormat), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            Text("dziś", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                    // Legend with totals: identity never depends on colour alone (and relieves the light-mode contrast).
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        LegendItem(colors.radio, "Radio", details.days.sumOf { it.radioMs })
                        LegendItem(colors.music, "Muzyka", details.days.sumOf { it.musicMs })
                        LegendItem(colors.books, "Audiobooki", details.days.sumOf { it.booksMs })
                        LegendItem(colors.podcasts, "Podcasty", details.days.sumOf { it.podcastsMs })
                    }
                    TextButton(onClick = { showTable = !showTable }) {
                        Text(if (showTable) "Ukryj tabelę" else "Pokaż jako tabelę")
                    }
                    if (showTable) {
                        details.days.asReversed().filter { it.totalMs > 0 }.forEach { d ->
                            Row(Modifier.fillMaxWidth()) {
                                Text(d.date.format(dayLabelFormat), Modifier.width(64.dp), style = MaterialTheme.typography.bodySmall)
                                Text(
                                    "${ListeningStats.fmt(d.totalMs)}  (R ${ListeningStats.fmt(d.radioMs)} · M ${ListeningStats.fmt(d.musicMs)} · A ${ListeningStats.fmt(d.booksMs)} · P ${ListeningStats.fmt(d.podcastsMs)})",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                    }
                }
            }

            GoalCard(details, onSetGoal, onSetWeeklySummary)

            PodcastStatsCard(details, colors.podcasts)
            PodcastTimeList(details.topPodcasts)
            PodcastHints(details.podcastHints, onUnsubscribePodcast)
            if (removal != null) UndoBar(removal, onUndoRemoval)
            TopList("Najczęściej słuchani wykonawcy", details.topArtists)
            TopList("Najczęściej słuchane albumy", details.topAlbums)
            TopList("Najczęściej słuchane utwory", details.topTracks)

            Surface(shape = AppShapes.large, color = MaterialTheme.colorScheme.surfaceContainerLow, modifier = Modifier.fillMaxWidth()) {
                Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text("Audiobooki", style = MaterialTheme.typography.titleMedium)
                    Text("Ukończone: ${details.completedBooks} · w trakcie: ${details.booksInProgress}", style = MaterialTheme.typography.bodyMedium)
                }
            }
            if (onOpenYearSummary != null) YearSummaryRow(onOpenYearSummary)
            YearCard(details, colors)

            Text(
                "Czas liczony od wersji 2.6.0, odtworzenia utworów od 2.7.0 (utwór liczy się po 30 s słuchania), miesiące od 2.9.0.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Spacer(Modifier.height(8.dp))
        }
    }
}

private val goalOptions = listOf(0, 15, 30, 60, 90, 120)

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun GoalCard(details: ListeningStatsDetails, onSetGoal: (Int) -> Unit, onSetWeeklySummary: (Boolean) -> Unit) {
    Surface(shape = AppShapes.large, color = MaterialTheme.colorScheme.surfaceContainerLow, modifier = Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text("Cel dzienny", style = MaterialTheme.typography.titleMedium)
            val fraction = details.goalFraction
            if (fraction != null) {
                Text(
                    text = if (fraction >= 1f) "Cel osiągnięty: ${ListeningStats.fmt(details.todayMs)} z ${details.goalMin} min"
                    else "Dziś ${ListeningStats.fmt(details.todayMs)} z ${details.goalMin} min",
                    style = MaterialTheme.typography.bodyLarge
                )
                LinearProgressIndicator(
                    progress = { fraction },
                    modifier = Modifier.fillMaxWidth().height(8.dp),
                    strokeCap = StrokeCap.Round
                )
                Text(
                    "W ostatnich 7 dniach: ${details.goalDaysThisWeek}/7 dni z celem",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            } else {
                Text(
                    "Ustaw, ile minut dziennie chcesz słuchać. Postęp zobaczysz tutaj i w podsumowaniu tygodnia.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                goalOptions.forEach { m ->
                    FilterChip(
                        selected = details.goalMin == m,
                        onClick = { onSetGoal(m) },
                        label = { Text(if (m == 0) "Bez celu" else "$m min") }
                    )
                }
            }
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text("Podsumowanie tygodnia", style = MaterialTheme.typography.bodyLarge)
                    Text(
                        "Powiadomienie w niedzielę wieczorem: czas słuchania, seria, cel.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                Switch(checked = details.weeklySummary, onCheckedChange = onSetWeeklySummary)
            }
        }
    }
}

@Composable
private fun YearSummaryRow(onOpen: () -> Unit) {
    Surface(
        onClick = onOpen,
        shape = AppShapes.large,
        color = MaterialTheme.colorScheme.primaryContainer,
        contentColor = MaterialTheme.colorScheme.onPrimaryContainer,
        modifier = Modifier.fillMaxWidth()
    ) {
        Row(Modifier.padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text("Podsumowanie roku", style = MaterialTheme.typography.titleMedium)
                Text("Karty z Twoimi wykonawcami, stacjami i książkami, do wysłania jako obraz", style = MaterialTheme.typography.bodySmall)
            }
            Icon(Icons.AutoMirrored.Rounded.KeyboardArrowRight, contentDescription = null)
        }
    }
}

private val monthLetters = listOf("S", "L", "M", "K", "M", "C", "L", "S", "W", "P", "L", "G")

@Composable
private fun YearCard(details: ListeningStatsDetails, colors: SeriesColors) {
    if (details.months.none { it.totalMs > 0 }) return
    Surface(shape = AppShapes.large, color = MaterialTheme.colorScheme.surfaceContainerLow, modifier = Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text("Rok ${details.year}: ${ListeningStats.fmt(details.yearMs)}", style = MaterialTheme.typography.titleMedium)
            val best = details.months.maxByOrNull { it.totalMs }
            if (best != null && best.totalMs > 0) {
                val name = Month.of(best.month).getDisplayName(TextStyle.FULL_STANDALONE, Locale.forLanguageTag("pl"))
                Text(
                    "Najwięcej w miesiącu: $name (${ListeningStats.fmt(best.totalMs)}) · radio ${ListeningStats.fmt(details.months.sumOf { it.radioMs })}, " +
                        "muzyka ${ListeningStats.fmt(details.months.sumOf { it.musicMs })}, audiobooki ${ListeningStats.fmt(details.months.sumOf { it.booksMs })}, podcasty ${ListeningStats.fmt(details.months.sumOf { it.podcastsMs })}",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            val max = (details.months.maxOfOrNull { it.totalMs } ?: 0L).coerceAtLeast(1L)
            Row(
                modifier = Modifier.fillMaxWidth().height(96.dp),
                horizontalArrangement = Arrangement.spacedBy(4.dp),
                verticalAlignment = Alignment.Bottom
            ) {
                details.months.forEach { m ->
                    Column(Modifier.weight(1f), horizontalAlignment = Alignment.CenterHorizontally) {
                        Column(
                            Modifier
                                .fillMaxWidth()
                                .height((72f * m.totalMs / max).coerceAtLeast(if (m.totalMs > 0) 2f else 0f).dp)
                                .semantics { contentDescription = "Miesiąc ${m.month}: ${ListeningStats.fmt(m.totalMs)}" }
                        ) {
                            listOf(m.podcastsMs to colors.podcasts, m.booksMs to colors.books, m.musicMs to colors.music, m.radioMs to colors.radio).forEach { (v, c) ->
                                if (v > 0 && m.totalMs > 0) {
                                    Box(Modifier.fillMaxWidth().weight(v.toFloat() / m.totalMs).background(c))
                                }
                            }
                        }
                        Text(monthLetters[m.month - 1], style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
            }
        }
    }
}

@Composable
private fun StatTile(label: String, value: String, modifier: Modifier = Modifier) {
    Surface(shape = AppShapes.medium, color = MaterialTheme.colorScheme.surfaceContainerLow, modifier = modifier) {
        Column(Modifier.padding(horizontal = 12.dp, vertical = 10.dp)) {
            Text(label, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Text(value, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
    }
}

@Composable
private fun LegendItem(color: Color, label: String, totalMs: Long) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.size(10.dp).background(color, AppShapes.bar))
        Spacer(Modifier.width(6.dp))
        Column {
            Text(label, style = MaterialTheme.typography.labelMedium)
            Text(ListeningStats.fmt(totalMs), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

@Composable
private fun TopList(title: String, entries: List<ListeningStats.TopEntry>) {
    if (entries.isEmpty()) return
    Surface(shape = AppShapes.large, color = MaterialTheme.colorScheme.surfaceContainerLow, modifier = Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text(title, style = MaterialTheme.typography.titleMedium)
            entries.forEachIndexed { i, e ->
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("${i + 1}.", Modifier.width(24.dp), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Column(Modifier.weight(1f)) {
                        Text(e.title, style = MaterialTheme.typography.bodyMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        if (e.subtitle.isNotBlank()) {
                            Text(e.subtitle, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                    }
                    Text(if (e.plays == 1) "1 raz" else "${e.plays}×", style = MaterialTheme.typography.labelLarge)
                }
            }
        }
    }
}

/** Podcasts week by week, episodes heard to the end or left, and time won on silence. */
@Composable
internal fun PodcastStatsCard(details: ListeningStatsDetails, barColor: Color) {
    val weeks = details.podcastWeeks
    if (weeks.none { it.podcastsMs > 0L }) return
    var selected by remember(weeks.size) { mutableIntStateOf(weeks.lastIndex) }
    Surface(shape = AppShapes.large, color = MaterialTheme.colorScheme.surfaceContainerLow, modifier = Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Text("Podcasty tydzień po tygodniu", style = MaterialTheme.typography.titleMedium)
            weeks.getOrNull(selected)?.let { w ->
                val name = if (selected == weeks.lastIndex) "Ten tydzień" else "${w.monday.format(dayLabelFormat)} – ${w.monday.plusDays(6).format(dayLabelFormat)}"
                Text("$name: ${ListeningStats.fmt(w.podcastsMs)}", style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.Medium)
            }
            val max = weeks.maxOf { it.podcastsMs }.coerceAtLeast(60_000L)
            Row(Modifier.fillMaxWidth().height(110.dp), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.Bottom) {
                weeks.forEachIndexed { i, w ->
                    Column(
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxHeight()
                            .background(if (i == selected) MaterialTheme.colorScheme.onSurface.copy(alpha = 0.08f) else Color.Transparent, AppShapes.bar)
                            .clickable { selected = i }
                            .semantics { contentDescription = "Tydzień od ${w.monday.format(dayLabelFormat)}: ${ListeningStats.fmt(w.podcastsMs)}" },
                        verticalArrangement = Arrangement.Bottom,
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        Box(
                            Modifier
                                .fillMaxWidth(0.6f)
                                .height((88f * w.podcastsMs / max).coerceAtLeast(if (w.podcastsMs > 0L) 2f else 0f).dp)
                                .background(barColor, RoundedCornerShape(topStart = 4.dp, topEnd = 4.dp))
                        )
                        Text("${w.monday.dayOfMonth}.${w.monday.monthValue}", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, softWrap = false)
                    }
                }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                StatTile("Skończone", "${details.episodesFinished}", Modifier.weight(1f))
                StatTile("Porzucone", "${details.episodesAbandoned}", Modifier.weight(1f))
                StatTile("Zysk na ciszy", ListeningStats.fmt(details.silenceSavedMs), Modifier.weight(1f))
            }
            Text(
                "Odcinki liczone od wersji 3.8.5. Porzucony: słuchany co najmniej minutę i nietknięty przez ${ListeningStats.ABANDONED_DAYS} dni.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}

/** Podcasts that may not be worth following any more; "Cofnij" brings one back. */
@Composable
internal fun PodcastHints(hints: List<PodcastAdvice.Hint>, onUnsubscribe: (String) -> Unit) {
    if (hints.isEmpty()) return
    Surface(shape = AppShapes.large, color = MaterialTheme.colorScheme.surfaceContainerLow, modifier = Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text("Może warto odpuścić", style = MaterialTheme.typography.titleMedium)
            hints.forEach { h ->
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text(h.title, style = MaterialTheme.typography.bodyMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Text(h.reason, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    TextButton(onClick = { onUnsubscribe(h.feedUrl) }) { Text("Usuń") }
                }
            }
        }
    }
}

/** Podcasts by listening time (plays say little when one episode lasts two hours). */
@Composable
private fun PodcastTimeList(entries: List<ListeningStats.PodcastTime>) {
    if (entries.isEmpty()) return
    Surface(shape = AppShapes.large, color = MaterialTheme.colorScheme.surfaceContainerLow, modifier = Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text("Najdłużej słuchane podcasty", style = MaterialTheme.typography.titleMedium)
            entries.forEachIndexed { i, e ->
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("${i + 1}.", Modifier.width(24.dp), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Text(e.title, Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text(ListeningStats.fmt(e.ms), style = MaterialTheme.typography.labelLarge)
                }
            }
            Text(
                "Podcasty mają osobną pozycję od wersji 3.8.1. Wcześniejszy czas został doliczony do muzyki.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}

/** 30 stacked day bars: 2dp gaps between bars and segments, 4dp rounded tops anchored to the baseline. */
@Composable
private fun StackedDayBars(
    days: List<ListeningStats.DayStat>,
    colors: SeriesColors,
    selectedIndex: Int,
    onSelect: (Int) -> Unit
) {
    val maxMs = (days.maxOfOrNull { it.totalMs } ?: 0L).coerceAtLeast(60_000L)
    val gridColor = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f)
    val selectionColor = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.08f)
    Column {
        Text("maks. ${ListeningStats.fmt(maxMs)}", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Canvas(
            modifier = Modifier
                .fillMaxWidth()
                .height(140.dp)
                .semantics { contentDescription = "Wykres słupkowy czasu słuchania z ostatnich ${days.size} dni. Dotknij słupka, aby zobaczyć dzień." }
                .pointerInput(days.size) {
                    detectTapGestures { offset ->
                        if (days.isNotEmpty()) {
                            val idx = (offset.x / (size.width / days.size)).toInt().coerceIn(0, days.lastIndex)
                            onSelect(idx)
                        }
                    }
                }
        ) {
            if (days.isEmpty()) return@Canvas
            val gap = 2.dp.toPx()
            val slot = size.width / days.size
            val barWidth = (slot - gap).coerceAtLeast(1f)
            val radius = 4.dp.toPx()
            // recessive baseline + max gridline
            drawLine(gridColor, Offset(0f, size.height), Offset(size.width, size.height), strokeWidth = 1f)
            drawLine(gridColor, Offset(0f, 0f), Offset(size.width, 0f), strokeWidth = 1f)
            days.forEachIndexed { i, d ->
                val x = i * slot + gap / 2
                if (i == selectedIndex) {
                    drawRect(selectionColor, topLeft = Offset(i * slot, 0f), size = Size(slot, size.height))
                }
                val segments = listOf(d.radioMs to colors.radio, d.musicMs to colors.music, d.booksMs to colors.books, d.podcastsMs to colors.podcasts)
                    .filter { it.first > 0L }
                var bottom = size.height
                segments.forEachIndexed { s, (ms, color) ->
                    val h = (ms.toFloat() / maxMs * size.height).coerceAtLeast(1.5f)
                    val top = (bottom - h).coerceAtLeast(0f)
                    if (s == segments.lastIndex) {
                        val path = Path().apply {
                            addRoundRect(
                                RoundRect(
                                    left = x, top = top, right = x + barWidth, bottom = bottom,
                                    topLeftCornerRadius = CornerRadius(radius, radius),
                                    topRightCornerRadius = CornerRadius(radius, radius),
                                    bottomLeftCornerRadius = CornerRadius.Zero,
                                    bottomRightCornerRadius = CornerRadius.Zero
                                )
                            )
                        }
                        drawPath(path, color)
                    } else {
                        drawRect(color, topLeft = Offset(x, top), size = Size(barWidth, bottom - top))
                    }
                    bottom = top - gap
                }
            }
        }
    }
}
