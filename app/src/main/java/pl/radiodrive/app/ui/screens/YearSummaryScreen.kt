package pl.radiodrive.app.ui.screens

import android.content.ClipData
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.displayCutoutPadding
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.graphics.layer.GraphicsLayer
import androidx.compose.ui.graphics.layer.drawLayer
import androidx.compose.ui.graphics.rememberGraphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.FileProvider
import java.io.File
import java.time.Month
import java.time.format.TextStyle
import java.util.Locale
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import pl.radiodrive.app.data.YearStats
import pl.radiodrive.app.ui.theme.AppShapes
import pl.radiodrive.app.util.plural

/** Width to height of a card, also of the shared picture. */
private const val CARD_RATIO = 4f / 5f
/** Cards are laid out as if they were this wide (dp), so the picture looks the same on every phone. */
private const val CARD_WIDTH = 360f

private val ink = Color.White
private val inkSoft = Color.White.copy(alpha = 0.78f)

/** "Podsumowanie roku": a card for artists, stations, books and so on, each to be shared as a picture. */
@Composable
fun YearSummaryScreen(years: List<YearStats.Summary>, onClose: () -> Unit, onError: (String) -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var year by rememberSaveable { mutableIntStateOf(years.firstOrNull()?.year ?: 0) }
    val summary = years.firstOrNull { it.year == year } ?: years.firstOrNull() ?: return
    var sharing by remember { mutableStateOf(false) }

    Surface(color = MaterialTheme.colorScheme.background, modifier = Modifier.fillMaxSize()) {
        Column(
            Modifier.fillMaxSize().statusBarsPadding().navigationBarsPadding().displayCutoutPadding(),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Row(Modifier.fillMaxWidth().padding(start = 20.dp, end = 8.dp, top = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                Text("Podsumowanie roku", style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
                IconButton(onClick = onClose) { Icon(Icons.Rounded.Close, contentDescription = "Zamknij podsumowanie") }
            }
            if (years.size > 1) {
                Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = 20.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    years.forEach { y -> FilterChip(selected = y.year == summary.year, onClick = { year = y.year }, label = { Text("${y.year}") }) }
                }
            }
            key(summary.year) {
                val cards = YearStats.cards(summary)
                val pager = rememberPagerState { cards.size }
                val layers = cards.map { rememberGraphicsLayer() }
                BoxWithConstraints(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
                    val cardWidth = minOf(maxWidth - 48.dp, (maxHeight - 16.dp) * CARD_RATIO)
                    HorizontalPager(
                        state = pager,
                        contentPadding = PaddingValues(horizontal = (maxWidth - cardWidth) / 2),
                        pageSpacing = 14.dp,
                        modifier = Modifier.fillMaxWidth()
                    ) { page ->
                        YearCard(
                            card = cards[page],
                            summary = summary,
                            layer = layers[page],
                            modifier = Modifier.width(cardWidth).height(cardWidth / CARD_RATIO).clip(AppShapes.extraLarge)
                        )
                    }
                }
                Row(Modifier.padding(vertical = 10.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    cards.indices.forEach { i ->
                        val on = i == pager.currentPage
                        Box(Modifier.size(if (on) 9.dp else 7.dp).background(if (on) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant, CircleShape))
                    }
                }
                if (summary.year == YearStats.FIRST_YEAR) {
                    Text(
                        "Stacje i książki są liczone od wersji 3.8.9, reszta od początku statystyk.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        textAlign = TextAlign.Center,
                        modifier = Modifier.padding(horizontal = 24.dp)
                    )
                }
                Button(
                    enabled = !sharing,
                    onClick = {
                        val page = pager.currentPage.coerceIn(cards.indices)
                        sharing = true
                        scope.launch {
                            val sent = runCatching { shareCard(context, layers[page], "3dac-${summary.year}-${cards[page].name.lowercase()}.png") }
                            if (sent.isFailure) onError("Nie udało się przygotować obrazu.")
                            sharing = false
                        }
                    },
                    modifier = Modifier.padding(horizontal = 24.dp, vertical = 12.dp).fillMaxWidth().height(52.dp)
                ) {
                    Icon(Icons.Rounded.Share, contentDescription = null, modifier = Modifier.size(20.dp))
                    Spacer(Modifier.width(8.dp))
                    Text("Udostępnij tę kartę jako obraz")
                }
            }
        }
    }
}

private suspend fun shareCard(context: Context, layer: GraphicsLayer, name: String) {
    val picture = layer.toImageBitmap().asAndroidBitmap()
    val file = withContext(Dispatchers.IO) {
        val dir = File(context.cacheDir, "share").apply { mkdirs() }
        // the last picture is enough
        dir.listFiles()?.forEach { it.delete() }
        // on the phone it may live in the graphics memory, from where it cannot be written to a file
        val plain = if (picture.config == Bitmap.Config.ARGB_8888) picture else picture.copy(Bitmap.Config.ARGB_8888, false)
        File(dir, name).also { f -> f.outputStream().use { plain.compress(Bitmap.CompressFormat.PNG, 100, it) } }
    }
    val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)
    val send = Intent(Intent.ACTION_SEND).setType("image/png")
        .putExtra(Intent.EXTRA_STREAM, uri)
        .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        // the picture in the system's share sheet
        .apply { clipData = ClipData.newRawUri(null, uri) }
    context.startActivity(Intent.createChooser(send, "Udostępnij kartę"))
}

private data class CardLook(val top: Color, val bottom: Color, val glow: Color)

/** Deep enough for white text everywhere. */
private fun lookOf(card: YearStats.Card) = when (card) {
    YearStats.Card.OVERVIEW -> CardLook(Color(0xFF47239E), Color(0xFF150A36), Color(0xFF8B5CF6))
    YearStats.Card.ARTISTS -> CardLook(Color(0xFF8F1D4E), Color(0xFF2B0618), Color(0xFFF472B6))
    YearStats.Card.TRACKS -> CardLook(Color(0xFF0B5A74), Color(0xFF04202B), Color(0xFF22D3EE))
    YearStats.Card.STATIONS -> CardLook(Color(0xFF1D4FA8), Color(0xFF081A3D), Color(0xFF60A5FA))
    YearStats.Card.BOOKS -> CardLook(Color(0xFF0E6B4A), Color(0xFF042418), Color(0xFF34D399))
    YearStats.Card.PODCASTS -> CardLook(Color(0xFF8A4309), Color(0xFF2C1402), Color(0xFFFBBF24))
    YearStats.Card.POSTER -> CardLook(Color(0xFF4A1D8F), Color(0xFF3B0A2A), Color(0xFFF472B6))
}

@Composable
internal fun YearCard(card: YearStats.Card, summary: YearStats.Summary, layer: GraphicsLayer?, modifier: Modifier = Modifier) {
    val look = lookOf(card)
    BoxWithConstraints(modifier) {
        val density = with(LocalDensity.current) { Density(maxWidth.toPx() / CARD_WIDTH, fontScale = 1f) }
        CompositionLocalProvider(LocalDensity provides density) {
            Box(
                Modifier.fillMaxSize()
                    .clipToBounds()
                    // what is shared is what is drawn here, without the round corners cut outside
                    .drawWithContent {
                        if (layer == null) drawContent() else {
                            layer.record { this@drawWithContent.drawContent() }
                            drawLayer(layer)
                        }
                    }
                    .background(Brush.linearGradient(listOf(look.top, look.bottom)))
                    .drawBehind {
                        fun glow(x: Float, y: Float, r: Float, strength: Float) {
                            val center = Offset(size.width * x, size.height * y)
                            drawCircle(Brush.radialGradient(listOf(look.glow.copy(alpha = strength), Color.Transparent), center, size.width * r), size.width * r, center)
                        }
                        glow(1f, 0.02f, 0.75f, 0.42f)
                        glow(0f, 0.95f, 0.6f, 0.22f)
                    }
                    .padding(24.dp)
            ) {
                Column(Modifier.fillMaxSize()) {
                    when (card) {
                        YearStats.Card.OVERVIEW -> Overview(summary)
                        YearStats.Card.ARTISTS -> TopCard("Najczęściej słuchani", summary.artists, look.glow, ::playsLabel)
                        YearStats.Card.TRACKS -> TopCard("Najczęściej grane utwory", summary.tracks, look.glow, ::playsLabel)
                        YearStats.Card.STATIONS -> TopCard("Moje stacje radiowe", summary.stations, look.glow, ::timeLabel)
                        YearStats.Card.BOOKS -> TopCard("Moje audiobooki", summary.books, look.glow, ::timeLabel)
                        YearStats.Card.PODCASTS -> TopCard("Moje podcasty", summary.podcasts, look.glow, ::timeLabel)
                        YearStats.Card.POSTER -> Poster(summary)
                    }
                    Spacer(Modifier.weight(1f))
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                        CardText("3DAC Player", 12.sp, color = inkSoft, weight = FontWeight.Bold)
                        CardText("Podsumowanie ${summary.year}", 12.sp, color = inkSoft)
                    }
                }
            }
        }
    }
}

/** "41 h", "7 h 20 min": from ten hours on the minutes only get in the way. */
internal fun timeLabel(ms: Long): String {
    val minutes = ms / 60_000L
    return when {
        minutes < 60 -> "$minutes min"
        minutes >= 600 || minutes % 60 == 0L -> "${minutes / 60} h"
        else -> "${minutes / 60} h ${minutes % 60} min"
    }
}

private fun playsLabel(plays: Long) = plural(plays.toInt(), "raz", "razy", "razy")

@Composable
private fun CardText(text: String, size: TextUnit, modifier: Modifier = Modifier, color: Color = ink, weight: FontWeight = FontWeight.Medium, lines: Int = 1) {
    Text(
        text, modifier = modifier, fontSize = size, lineHeight = size * 1.15f, letterSpacing = 0.sp,
        color = color, fontWeight = weight, maxLines = lines, overflow = TextOverflow.Ellipsis
    )
}

private fun hoursLabel(ms: Long): String = if (ms >= 3_600_000L) plural((ms / 3_600_000L).toInt(), "godzina", "godziny", "godzin") else plural((ms / 60_000L).toInt(), "minuta", "minuty", "minut")

@Composable
private fun ColumnScope.Overview(s: YearStats.Summary) {
    CardText("Mój ${s.year} w dźwiękach", 18.sp, color = inkSoft, weight = FontWeight.Bold)
    Spacer(Modifier.height(10.dp))
    val label = hoursLabel(s.totalMs)
    CardText(label.substringBefore(' '), 84.sp, weight = FontWeight.Black)
    CardText(label.substringAfter(' ') + " słuchania", 22.sp, weight = FontWeight.Bold)
    val days = s.totalMs / 86_400_000L
    if (days >= 1) CardText("to ${plural(days.toInt(), "cała doba", "całe doby", "całych dób")} bez przerwy", 14.sp, color = inkSoft)
    Spacer(Modifier.height(18.dp))
    listOf("Radio" to s.radioMs, "Muzyka" to s.musicMs, "Audiobooki" to s.booksMs, "Podcasty" to s.podcastsMs)
        .filter { it.second >= 60_000L }.sortedByDescending { it.second }
        .let { parts -> parts.forEach { (name, ms) -> AmountRow(name, timeLabel(ms), ms.toFloat() / parts.first().second) } }
    Spacer(Modifier.weight(1f))
    MonthBars(s)
}

@Composable
private fun AmountRow(name: String, amount: String, share: Float) {
    Column(Modifier.padding(vertical = 3.dp)) {
        Row(Modifier.fillMaxWidth()) {
            CardText(name, 13.sp, modifier = Modifier.weight(1f))
            CardText(amount, 13.sp, color = inkSoft)
        }
        Box(Modifier.padding(top = 2.dp).fillMaxWidth(share.coerceIn(0.02f, 1f)).height(4.dp).background(ink, AppShapes.bar))
    }
}

@Composable
private fun MonthBars(s: YearStats.Summary) {
    val best = s.bestMonth ?: return
    // one month of listening makes no chart
    if (s.months.count { it.totalMs > 0 } < 2) return
    val name = Month.of(best.month).getDisplayName(TextStyle.FULL_STANDALONE, Locale.forLanguageTag("pl"))
    CardText("Najwięcej: $name, ${timeLabel(best.totalMs)}", 12.sp, color = inkSoft)
    Row(Modifier.fillMaxWidth().padding(top = 6.dp, bottom = 12.dp).height(34.dp), horizontalArrangement = Arrangement.spacedBy(4.dp), verticalAlignment = Alignment.Bottom) {
        s.months.forEach { m ->
            Box(
                Modifier.weight(1f).fillMaxHeight((m.totalMs.toFloat() / best.totalMs).coerceIn(0.05f, 1f))
                    .background(if (m.month == best.month) ink else ink.copy(alpha = 0.42f), AppShapes.bar)
            )
        }
    }
}

@Composable
private fun TopCard(title: String, entries: List<YearStats.Entry>, accent: Color, amount: (Long) -> String) {
    val first = entries.firstOrNull() ?: return
    CardText(title, 18.sp, color = inkSoft, weight = FontWeight.Bold)
    Spacer(Modifier.height(18.dp))
    CardText("1", 64.sp, color = accent, weight = FontWeight.Black)
    CardText(first.title, 32.sp, weight = FontWeight.Black, lines = 2)
    CardText(listOf(first.subtitle, amount(first.amount)).filter { it.isNotBlank() }.joinToString(" · "), 15.sp, color = inkSoft)
    Spacer(Modifier.height(18.dp))
    entries.drop(1).forEachIndexed { i, e ->
        Row(Modifier.fillMaxWidth().padding(vertical = 5.dp), verticalAlignment = Alignment.CenterVertically) {
            CardText("${i + 2}", 18.sp, color = accent, weight = FontWeight.Black, modifier = Modifier.width(26.dp))
            Column(Modifier.weight(1f)) {
                CardText(e.title, 16.sp, weight = FontWeight.Bold)
                if (e.subtitle.isNotBlank()) CardText(e.subtitle, 12.sp, color = inkSoft)
            }
            CardText(amount(e.amount), 13.sp, color = inkSoft, modifier = Modifier.padding(start = 8.dp))
        }
    }
}

/** The first of everything on one card. */
@Composable
private fun Poster(s: YearStats.Summary) {
    CardText("Mój ${s.year}", 34.sp, weight = FontWeight.Black)
    CardText(hoursLabel(s.totalMs) + " słuchania", 17.sp, color = inkSoft, weight = FontWeight.Bold)
    Spacer(Modifier.height(16.dp))
    listOf(
        "Wykonawca" to s.artists.firstOrNull(),
        "Utwór" to s.tracks.firstOrNull(),
        "Stacja" to s.stations.firstOrNull(),
        "Książka" to s.books.firstOrNull(),
        "Podcast" to s.podcasts.firstOrNull()
    ).forEach { (kind, e) ->
        if (e != null) Column(Modifier.padding(vertical = 5.dp)) {
            CardText(kind, 12.sp, color = inkSoft)
            CardText(e.title, 20.sp, weight = FontWeight.Bold)
            if (kind != "Wykonawca" && e.subtitle.isNotBlank()) CardText(e.subtitle, 12.sp, color = inkSoft)
        }
    }
}
