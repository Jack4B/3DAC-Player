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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import java.time.Month
import java.time.format.TextStyle
import java.util.Locale
import pl.radiodrive.app.data.ListeningStats
import pl.radiodrive.app.ui.theme.AppShapes

internal enum class StatsPeriod(val label: String, val days: Int) {
    WEEK("7 dni", 7), MONTH("30 dni", 30), YEAR("Rok", 0)
}

/** How long and what was listened to in the chosen period, against the one before, and at what time of the day. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun StatsPeriodCard(details: ListeningStatsDetails, colors: SeriesColors) {
    var period by rememberSaveable { mutableStateOf(StatsPeriod.WEEK) }
    SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
        StatsPeriod.entries.forEachIndexed { i, p ->
            SegmentedButton(
                selected = period == p,
                onClick = { period = p },
                shape = SegmentedButtonDefaults.itemShape(i, StatsPeriod.entries.size),
                label = { Text(p.label) }
            )
        }
    }
    val year = period == StatsPeriod.YEAR
    val days = details.days.takeLast(period.days)
    val sums = if (year) details.months.let { m -> listOf(m.sumOf { it.radioMs }, m.sumOf { it.musicMs }, m.sumOf { it.booksMs }, m.sumOf { it.podcastsMs }) }
    else listOf(days.sumOf { it.radioMs }, days.sumOf { it.musicMs }, days.sumOf { it.booksMs }, days.sumOf { it.podcastsMs })
    Surface(shape = AppShapes.large, color = MaterialTheme.colorScheme.surfaceContainerLow, modifier = Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Column {
                Text(if (year) "Rok ${details.year}" else "Ostatnie ${period.days} dni", style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Text(ListeningStats.fmt(sums.sum()), style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.SemiBold)
                details.comparisons[period.days]?.let { Text(it, style = MaterialTheme.typography.bodyMedium) }
            }
            if (year) YearBars(details, colors) else DayBars(days, colors)
            // Legend with totals: identity never depends on colour alone (and relieves the light-mode contrast).
            FlowRow(horizontalArrangement = Arrangement.spacedBy(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                LegendItem(colors.radio, "Radio", sums[0])
                LegendItem(colors.music, "Muzyka", sums[1])
                LegendItem(colors.books, "Audiobooki", sums[2])
                LegendItem(colors.podcasts, "Podcasty", sums[3])
            }
            if (!year) DaysTable(days)
        }
    }
    details.hours[period.days]?.let { HoursCard(it) }
}

@Composable
private fun DayBars(days: List<ListeningStats.DayStat>, colors: SeriesColors) {
    var selected by remember(days.size) { mutableIntStateOf(days.lastIndex) }
    val day = days.getOrNull(selected) ?: return
    val parts = listOf("radio" to day.radioMs, "muzyka" to day.musicMs, "audiobooki" to day.booksMs, "podcasty" to day.podcastsMs).filter { it.second > 0L }
    Column {
        Text(
            text = "${if (selected == days.lastIndex) "Dziś" else day.date.format(dayLabelFormat)}: ${ListeningStats.fmt(day.totalMs)}",
            style = MaterialTheme.typography.bodyLarge,
            fontWeight = FontWeight.Medium
        )
        Text(
            text = parts.joinToString(" · ") { (name, ms) -> "$name ${ListeningStats.fmt(ms)}" }.ifBlank { "nic nie grało" },
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
    StackedDayBars(days = days, colors = colors, selectedIndex = selected, onSelect = { selected = it })
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
        Text(days.first().date.format(dayLabelFormat), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Text("dziś", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

@Composable
private fun DaysTable(days: List<ListeningStats.DayStat>) {
    var open by remember { mutableStateOf(false) }
    TextButton(onClick = { open = !open }) { Text(if (open) "Ukryj tabelę" else "Pokaż jako tabelę") }
    if (open) days.asReversed().filter { it.totalMs > 0 }.forEach { d ->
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

/** "22–23", the last one of the day "23–0". */
private fun hourRange(hour: Int, length: Int = 1): String = "$hour–${(hour + length) % 24}"

/** At what time of the day: 24 bars of one colour, a tapped one says how much. */
@Composable
internal fun HoursCard(hours: List<Long>) {
    if (hours.size != 24) return
    val favourite = ListeningStats.favouriteHour(hours)
    var selected by remember(hours.size) { mutableIntStateOf(-1) }
    Surface(shape = AppShapes.large, color = MaterialTheme.colorScheme.surfaceContainerLow, modifier = Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Text("Pora dnia", style = MaterialTheme.typography.titleMedium)
            if (favourite == null) {
                Text(
                    "Wykres pojawi się po pierwszych minutach słuchania. Pora dnia jest zapisywana od wersji 3.8.14.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                return@Column
            }
            Text(
                if (selected in 0..23) "Godzina ${hourRange(selected)}: ${ListeningStats.fmt(hours[selected])}"
                else "Najwięcej słuchasz w godzinach ${hourRange(favourite, 3)}",
                style = MaterialTheme.typography.bodyLarge,
                fontWeight = FontWeight.Medium
            )
            val max = hours.max().coerceAtLeast(60_000L)
            val barColor = MaterialTheme.colorScheme.primary
            Row(Modifier.fillMaxWidth().height(84.dp), horizontalArrangement = Arrangement.spacedBy(2.dp), verticalAlignment = Alignment.Bottom) {
                hours.forEachIndexed { h, ms ->
                    Box(
                        contentAlignment = Alignment.BottomCenter,
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxHeight()
                            .background(if (h == selected) MaterialTheme.colorScheme.onSurface.copy(alpha = 0.08f) else Color.Transparent, AppShapes.bar)
                            .clickable { selected = if (selected == h) -1 else h }
                            .semantics { contentDescription = "Godzina ${hourRange(h)}: ${ListeningStats.fmt(ms)}" }
                    ) {
                        Box(
                            Modifier
                                .fillMaxWidth()
                                .height((84f * ms / max).coerceAtLeast(if (ms > 0L) 2f else 0f).dp)
                                .background(barColor, RoundedCornerShape(topStart = 4.dp, topEnd = 4.dp))
                        )
                    }
                }
            }
            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))
            Row(Modifier.fillMaxWidth()) {
                listOf(0, 6, 12, 18).forEach {
                    Text("$it:00", Modifier.weight(1f), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
        }
    }
}

private val monthLetters = listOf("S", "L", "M", "K", "M", "C", "L", "S", "W", "P", "L", "G")

/** Twelve stacked months; a tapped one says how much. */
@Composable
private fun YearBars(details: ListeningStatsDetails, colors: SeriesColors) {
    val best = details.months.maxByOrNull { it.totalMs }?.takeIf { it.totalMs > 0L } ?: return
    var selected by remember { mutableIntStateOf(0) }
    val shown = details.months.firstOrNull { it.month == selected } ?: best
    val name = Month.of(shown.month).getDisplayName(TextStyle.FULL_STANDALONE, Locale.forLanguageTag("pl"))
    Text(
        (if (shown == best) "Najwięcej: " else "") + "$name, ${ListeningStats.fmt(shown.totalMs)}",
        style = MaterialTheme.typography.bodyLarge,
        fontWeight = FontWeight.Medium
    )
    val max = (details.months.maxOfOrNull { it.totalMs } ?: 0L).coerceAtLeast(1L)
    Row(
        modifier = Modifier.fillMaxWidth().height(96.dp),
        horizontalArrangement = Arrangement.spacedBy(4.dp),
        verticalAlignment = Alignment.Bottom
    ) {
        details.months.forEach { m ->
            Column(Modifier.weight(1f).clickable { selected = m.month }, horizontalAlignment = Alignment.CenterHorizontally) {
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

/** Stacked day bars: 2dp gaps between bars and segments, 4dp rounded tops anchored to the baseline. */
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
