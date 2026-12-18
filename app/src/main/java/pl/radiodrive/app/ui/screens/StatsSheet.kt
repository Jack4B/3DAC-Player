package pl.radiodrive.app.ui.screens

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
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
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import pl.radiodrive.app.data.ListeningStats
import java.time.format.DateTimeFormatter
import java.util.Locale

data class ListeningStatsDetails(
    val days: List<ListeningStats.DayStat> = emptyList(),
    val streakDays: Int = 0,
    val topArtists: List<ListeningStats.TopEntry> = emptyList(),
    val topAlbums: List<ListeningStats.TopEntry> = emptyList(),
    val topTracks: List<ListeningStats.TopEntry> = emptyList(),
    val completedBooks: Int = 0,
    val booksInProgress: Int = 0
) {
    val todayMs: Long get() = days.lastOrNull()?.totalMs ?: 0L
    val last30Ms: Long get() = days.sumOf { it.totalMs }
}

/** Series roles: categorical slots 1-3 (blue / orange / aqua), stepped per mode; validated on both surfaces. */
private data class SeriesColors(val radio: Color, val music: Color, val books: Color)

@Composable
private fun seriesColors(): SeriesColors {
    val dark = MaterialTheme.colorScheme.background.luminance() < 0.5f
    return if (dark) SeriesColors(Color(0xFF338CED), Color(0xFFE76624), Color(0xFF00A888))
    else SeriesColors(Color(0xFF257DE0), Color(0xFFF47230), Color(0xFF00B894))
}

private val dayLabelFormat = DateTimeFormatter.ofPattern("d MMM", Locale.forLanguageTag("pl"))

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun StatsSheet(details: ListeningStatsDetails, onDismiss: () -> Unit) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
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

            Surface(shape = RoundedCornerShape(20.dp), color = MaterialTheme.colorScheme.surfaceContainerLow) {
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
                            text = "radio ${ListeningStats.fmt(day.radioMs)} · muzyka ${ListeningStats.fmt(day.musicMs)} · audiobooki ${ListeningStats.fmt(day.booksMs)}",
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
                    Row(horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                        LegendItem(colors.radio, "Radio", details.days.sumOf { it.radioMs })
                        LegendItem(colors.music, "Muzyka", details.days.sumOf { it.musicMs })
                        LegendItem(colors.books, "Audiobooki", details.days.sumOf { it.booksMs })
                    }
                    TextButton(onClick = { showTable = !showTable }) {
                        Text(if (showTable) "Ukryj tabelę" else "Pokaż jako tabelę")
                    }
                    if (showTable) {
                        details.days.asReversed().filter { it.totalMs > 0 }.forEach { d ->
                            Row(Modifier.fillMaxWidth()) {
                                Text(d.date.format(dayLabelFormat), Modifier.width(64.dp), style = MaterialTheme.typography.bodySmall)
                                Text(
                                    "${ListeningStats.fmt(d.totalMs)}  (R ${ListeningStats.fmt(d.radioMs)} · M ${ListeningStats.fmt(d.musicMs)} · A ${ListeningStats.fmt(d.booksMs)})",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                    }
                }
            }

            TopList("Najczęściej słuchani wykonawcy", details.topArtists)
            TopList("Najczęściej słuchane albumy", details.topAlbums)
            TopList("Najczęściej słuchane utwory", details.topTracks)

            Surface(shape = RoundedCornerShape(20.dp), color = MaterialTheme.colorScheme.surfaceContainerLow, modifier = Modifier.fillMaxWidth()) {
                Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text("Audiobooki", style = MaterialTheme.typography.titleMedium)
                    Text("Ukończone: ${details.completedBooks} · w trakcie: ${details.booksInProgress}", style = MaterialTheme.typography.bodyMedium)
                }
            }
            Text(
                "Czas liczony od wersji 2.6.0, odtworzenia utworów od 2.7.0 (utwór liczy się po 30 s słuchania).",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Spacer(Modifier.height(8.dp))
        }
    }
}

@Composable
private fun StatTile(label: String, value: String, modifier: Modifier = Modifier) {
    Surface(shape = RoundedCornerShape(18.dp), color = MaterialTheme.colorScheme.surfaceContainerLow, modifier = modifier) {
        Column(Modifier.padding(horizontal = 12.dp, vertical = 10.dp)) {
            Text(label, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Text(value, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
    }
}

@Composable
private fun LegendItem(color: Color, label: String, totalMs: Long) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.size(10.dp).background(color, RoundedCornerShape(2.dp)))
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
    Surface(shape = RoundedCornerShape(20.dp), color = MaterialTheme.colorScheme.surfaceContainerLow, modifier = Modifier.fillMaxWidth()) {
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
                val segments = listOf(d.radioMs to colors.radio, d.musicMs to colors.music, d.booksMs to colors.books)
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
