package pl.radiodrive.app.ui.screens

import android.content.Intent
import android.content.res.Configuration
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.MenuBook
import androidx.compose.material.icons.rounded.Bookmark
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.ExpandLess
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.OpenInFull
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Schedule
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex
import coil3.compose.AsyncImage
import java.io.File
import java.util.Locale
import kotlin.math.abs
import pl.radiodrive.app.data.AudiobookLibraryOrganizer
import pl.radiodrive.app.data.BookRichInfo
import pl.radiodrive.app.data.BookSeries
import pl.radiodrive.app.data.BookmarkExport
import pl.radiodrive.app.model.Audiobook
import pl.radiodrive.app.model.AudiobookBookmark
import pl.radiodrive.app.model.PlaybackSource
import pl.radiodrive.app.model.PlayerUiState
import pl.radiodrive.app.ui.components.AnimatedAudioBars
import pl.radiodrive.app.ui.components.CoverArtworkBox
import pl.radiodrive.app.ui.components.heroFade
import pl.radiodrive.app.ui.components.heroTarget
import pl.radiodrive.app.ui.theme.AppShapes
import pl.radiodrive.app.ui.theme.Corners
import pl.radiodrive.app.util.TimeFormatters
import pl.radiodrive.app.util.formatSpeed

/**
 * Full-screen Audioteka / Audible-inspired Audiobook Detail View.
 * Shows blurred glass cover hero, reading progress, book description/synopsis (from Apple Books,
 * Wikipedia PL, OpenLibrary), bookmarks, and complete chapter list with exact H:MM:SS durations.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun AudiobookDetailScreen(
    book: Audiobook,
    bookInfo: BookRichInfo?,
    isLoadingInfo: Boolean,
    state: PlayerUiState,
    onBack: () -> Unit,
    onPlayOrResume: () -> Unit,
    onPlayChapter: (chapterIndex: Int, positionMs: Long) -> Unit,
    onOpenFullPlayer: () -> Unit,
    onOpenBookOptions: () -> Unit,
    onSaveBookmarkNote: (bookmarkId: Long, note: String) -> Unit = { _, _ -> },
    onDeleteBookmark: (bookmarkId: Long) -> Unit = {},
    /** The series this book is in, if any. */
    series: BookSeries? = null,
    onOpenBook: (Audiobook) -> Unit = {}
) {
    val context = LocalContext.current
    var editingBookmark by remember { mutableStateOf<AudiobookBookmark?>(null) }
    editingBookmark?.let { bm ->
        var note by remember(bm.id) { mutableStateOf(bm.note) }
        AlertDialog(
            onDismissRequest = { editingBookmark = null },
            title = { Text("Zakładka") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        "${bm.chapterTitle} · ${TimeFormatters.formatTimestamp(bm.positionMs)}",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    OutlinedTextField(
                        value = note,
                        onValueChange = { note = it.take(500) },
                        label = { Text("Notatka") },
                        minLines = 2,
                        maxLines = 5,
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            },
            confirmButton = {
                TextButton(onClick = { onSaveBookmarkNote(bm.id, note); editingBookmark = null }) { Text("Zapisz") }
            },
            dismissButton = {
                Row {
                    TextButton(onClick = { onDeleteBookmark(bm.id); editingBookmark = null }) {
                        Text("Usuń", color = MaterialTheme.colorScheme.error)
                    }
                    TextButton(onClick = { editingBookmark = null }) { Text("Anuluj") }
                }
            }
        )
    }

    val bgColor = MaterialTheme.colorScheme.background
    val isDark = bgColor.luminance() < 0.5f
    val hasArt = book.artworkPath.isNotBlank() && (
        book.artworkPath.startsWith("http") || File(book.artworkPath).exists()
    )
    val isCurrentBook = state.activeSource == PlaybackSource.AUDIOBOOK && state.currentAudiobook?.id == book.id
    val isThisPlaying = isCurrentBook && state.isPlaying
    val pct = (book.progressFraction * 100).toInt()
    val authorLabel = AudiobookLibraryOrganizer.normalizeAuthor(book.author)

    var expandDescription by remember(book.id) { mutableStateOf(false) }

    Surface(color = bgColor, modifier = Modifier.fillMaxSize()) {
        Box(modifier = Modifier.fillMaxSize()) {
            // Ambient blurred book cover backdrop
            if (hasArt) {
                val model: Any = if (book.artworkPath.startsWith("http")) book.artworkPath else File(book.artworkPath)
                AsyncImage(
                    model = model,
                    contentDescription = null,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(390.dp)
                        .blur(36.dp)
                        .alpha(if (isDark) 0.34f else 0.22f)
                )
            }
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(410.dp)
                    .background(
                        Brush.verticalGradient(
                            listOf(
                                bgColor.copy(alpha = 0.24f),
                                bgColor.copy(alpha = 0.78f),
                                bgColor
                            )
                        )
                    )
            )

            val isLandscape = LocalConfiguration.current.orientation == Configuration.ORIENTATION_LANDSCAPE

            val bookTopBar: @Composable () -> Unit = {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Surface(
                        onClick = onBack,
                        shape = CircleShape,
                        color = if (isDark) Color.White.copy(alpha = 0.12f)
                        else MaterialTheme.colorScheme.surface.copy(alpha = 0.85f),
                        border = BorderStroke(1.dp, Color.White.copy(alpha = if (isDark) 0.18f else 0.6f)),
                        modifier = Modifier.size(40.dp)
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "Wróć")
                        }
                    }

                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Surface(
                            onClick = onOpenFullPlayer,
                            shape = AppShapes.pill,
                            color = if (isDark) Color.White.copy(alpha = 0.10f)
                            else MaterialTheme.colorScheme.surface.copy(alpha = 0.85f),
                            border = BorderStroke(1.dp, Color.White.copy(alpha = if (isDark) 0.16f else 0.6f))
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 7.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(5.dp)
                            ) {
                                Icon(Icons.Rounded.OpenInFull, contentDescription = null, modifier = Modifier.size(15.dp))
                                Text("Odtwarzacz", style = MaterialTheme.typography.labelMedium)
                            }
                        }

                        Surface(
                            onClick = onOpenBookOptions,
                            shape = CircleShape,
                            color = if (isDark) Color.White.copy(alpha = 0.12f)
                            else MaterialTheme.colorScheme.surface.copy(alpha = 0.85f),
                            border = BorderStroke(1.dp, Color.White.copy(alpha = if (isDark) 0.18f else 0.6f)),
                            modifier = Modifier.size(40.dp)
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                Icon(Icons.Rounded.MoreVert, contentDescription = "Opcje książki")
                            }
                        }
                    }
                }
            }

            val bookHero: @Composable () -> Unit = {
                val coverDp = if (isLandscape) 136.dp else 204.dp
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 4.dp)
                ) {
                    Box(
                        modifier = Modifier
                            // on its way from the library it passes over the texts below
                            .zIndex(1f)
                            .size(coverDp)
                            .heroTarget(if (isLandscape) Corners.large else Corners.extraLarge)
                            .clip((if (isLandscape) AppShapes.large else AppShapes.extraLarge))
                            .border(
                                1.5.dp,
                                Brush.linearGradient(
                                    listOf(
                                        Color.White.copy(alpha = if (isDark) 0.32f else 0.9f),
                                        MaterialTheme.colorScheme.primary.copy(alpha = 0.35f),
                                        Color.White.copy(alpha = 0.08f)
                                    )
                                ),
                                (if (isLandscape) AppShapes.large else AppShapes.extraLarge)
                            )
                            .clickable(onClick = onOpenBookOptions)
                    ) {
                        CoverArtworkBox(
                            artworkPathOrUrl = book.artworkPath,
                            fallbackLabel = book.title,
                            fallbackIcon = Icons.AutoMirrored.Rounded.MenuBook,
                            cornerRadius = if (isLandscape) Corners.large else Corners.extraLarge,
                            modifier = Modifier.fillMaxSize()
                        )
                    }

                    Column(Modifier.fillMaxWidth().heroFade(), horizontalAlignment = Alignment.CenterHorizontally) {
                    Spacer(modifier = Modifier.height(if (isLandscape) 10.dp else 14.dp))

                    Text(
                        text = book.title,
                        style = if (isLandscape) MaterialTheme.typography.titleLarge else MaterialTheme.typography.headlineMedium,
                        fontWeight = FontWeight.Bold,
                        textAlign = TextAlign.Center,
                        maxLines = if (isLandscape) 2 else 3,
                        overflow = TextOverflow.Ellipsis
                    )
                    Spacer(modifier = Modifier.height(3.dp))
                    Text(
                        text = authorLabel,
                        style = if (isLandscape) MaterialTheme.typography.titleSmall else MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.primary,
                        textAlign = TextAlign.Center,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )

                    Spacer(modifier = Modifier.height(8.dp))

                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(6.dp, Alignment.CenterHorizontally),
                        verticalArrangement = Arrangement.spacedBy(5.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        BookMetaPill("Czas: ${TimeFormatters.formatRemainingHms(book.totalDurationMs, book.playbackSpeed)}")
                        BookMetaPill("${book.chapters.size} rozdz.")
                        if (book.isCompleted) {
                            BookMetaPill("✓ Przeczytana", highlight = true)
                        } else if (pct > 0) {
                            BookMetaPill("Postęp $pct%", highlight = true)
                        }
                        if (abs(book.playbackSpeed - 1.0f) > 0.03f) {
                            BookMetaPill("Tempo ${formatSpeed(book.playbackSpeed)}")
                        }
                        bookInfo?.publishYear?.takeIf { it.isNotBlank() }?.let { BookMetaPill(it) }
                        bookInfo?.genre?.takeIf { it.isNotBlank() }?.let { BookMetaPill(it) }
                    }

                    if (!book.isCompleted && book.totalDurationMs > 0L) {
                        Spacer(modifier = Modifier.height(10.dp))
                        Column(modifier = Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            LinearProgressIndicator(
                                progress = { book.progressFraction.coerceIn(0f, 1f) },
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(6.dp)
                                    .clip(AppShapes.bar),
                                color = MaterialTheme.colorScheme.primary,
                                trackColor = MaterialTheme.colorScheme.surfaceContainerHigh
                            )
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    text = "Przesłuchano: ${TimeFormatters.formatTimestamp(book.elapsedTotalMs)}",
                                    style = MaterialTheme.typography.labelMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.weight(1f)
                                )
                                Text(
                                    text = "Zostało: ${TimeFormatters.formatRemainingHms(book.remainingMs, book.playbackSpeed)}",
                                    style = MaterialTheme.typography.labelMedium,
                                    color = MaterialTheme.colorScheme.primary,
                                    maxLines = 1,
                                    softWrap = false
                                )
                            }
                        }
                    }

                    Spacer(modifier = Modifier.height(if (isLandscape) 10.dp else 14.dp))

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Button(
                            onClick = onPlayOrResume,
                            shape = AppShapes.medium,
                            contentPadding = PaddingValues(horizontal = 10.dp),
                            modifier = Modifier
                                .weight(1f)
                                .height(if (isLandscape) 44.dp else 52.dp)
                        ) {
                            Icon(
                                imageVector = if (isThisPlaying) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                                contentDescription = null
                            )
                            Spacer(modifier = Modifier.width(5.dp))
                            Text(
                                text = when {
                                    isThisPlaying -> "Pauza"
                                    book.isStarted -> "Wznów"
                                    book.isCompleted -> "Od nowa"
                                    else -> "Słuchaj"
                                },
                                style = MaterialTheme.typography.labelLarge,
                                maxLines = 1,
                                softWrap = false,
                                overflow = TextOverflow.Ellipsis
                            )
                        }

                        FilledTonalButton(
                            onClick = onOpenBookOptions,
                            shape = AppShapes.medium,
                            contentPadding = PaddingValues(horizontal = 12.dp),
                            modifier = Modifier.height(if (isLandscape) 44.dp else 52.dp)
                        ) {
                            Text(if (isLandscape) "Opcje" else "Okładka / Opcje", style = MaterialTheme.typography.labelLarge, maxLines = 1, softWrap = false)
                        }
                    }
                    }
                }
            }

            val bookDescriptionCard: @Composable () -> Unit = {
                Surface(
                    shape = AppShapes.large,
                    color = if (isDark) MaterialTheme.colorScheme.surfaceContainer.copy(alpha = 0.88f)
                    else MaterialTheme.colorScheme.surfaceContainer,
                    border = BorderStroke(
                        1.dp,
                        if (isDark) Color.White.copy(alpha = 0.12f)
                        else MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f)
                    ),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { expandDescription = !expandDescription }
                            .padding(13.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.Info,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.size(18.dp)
                                )
                                Text("Opis książki", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                            }
                            if (isLoadingInfo) {
                                CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp)
                            } else {
                                Icon(
                                    imageVector = if (expandDescription) Icons.Rounded.ExpandLess else Icons.Rounded.ExpandMore,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }

                        if (!bookInfo?.description.isNullOrBlank()) {
                            Text(
                                text = bookInfo.description,
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.9f),
                                maxLines = if (expandDescription) 24 else 4,
                                overflow = TextOverflow.Ellipsis
                            )
                        } else if (!isLoadingInfo) {
                            Text(
                                text = "Brak opisu online dla „${book.title}”. Dotknij „Opcje” → „Zmień tytuł / autora”, aby poprawić nazwę i pobrać opis ponownie.",
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }

                        AnimatedVisibility(visible = expandDescription) {
                            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                if (book.rootFolderName.isNotBlank()) {
                                    Text(
                                        text = "Katalog źródłowy: ${book.rootFolderName}",
                                        style = MaterialTheme.typography.labelMedium,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                                if (!bookInfo?.publisher.isNullOrBlank()) {
                                    Text(
                                        text = "Wydawnictwo: ${bookInfo.publisher}",
                                        style = MaterialTheme.typography.labelMedium,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                                if (!bookInfo?.sourceLabel.isNullOrBlank()) {
                                    Text(
                                        text = "Źródło opisu: ${bookInfo.sourceLabel}",
                                        style = MaterialTheme.typography.labelMedium,
                                        color = MaterialTheme.colorScheme.primary
                                    )
                                }
                            }
                        }
                    }
                }
            }

            val addBookmarksAndChapters: LazyListScope.() -> Unit = {
                if (book.bookmarks.isNotEmpty()) {
                    item(key = "book_bookmarks_header") {
                        Row(
                            modifier = Modifier.heroFade().fillMaxWidth().padding(horizontal = 4.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = "Twoje zakładki (${book.bookmarks.size})",
                                style = MaterialTheme.typography.labelLarge,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            TextButton(onClick = {
                                val send = Intent(Intent.ACTION_SEND).apply {
                                    type = "text/plain"
                                    putExtra(Intent.EXTRA_SUBJECT, "Zakładki: ${book.title}")
                                    putExtra(Intent.EXTRA_TEXT, BookmarkExport.toText(book))
                                }
                                context.startActivity(Intent.createChooser(send, "Eksportuj zakładki"))
                            }) {
                                Icon(Icons.Rounded.Share, contentDescription = null, modifier = Modifier.size(16.dp))
                                Text("  Eksportuj", style = MaterialTheme.typography.labelLarge)
                            }
                        }
                    }
                    items(book.bookmarks, key = { "bm_${it.id}" }) { bm ->
                        Surface(
                            onClick = { onPlayChapter(bm.chapterIndex, bm.positionMs) },
                            shape = AppShapes.medium,
                            color = MaterialTheme.colorScheme.surfaceContainer,
                            modifier = Modifier.animateItem().heroFade().fillMaxWidth()
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                Icon(
                                    Icons.Rounded.Bookmark,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.size(18.dp)
                                )
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = bm.note.ifBlank { bm.chapterTitle },
                                        style = MaterialTheme.typography.titleMedium,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    Text(
                                        text = "${bm.chapterTitle} · ${TimeFormatters.formatTimestamp(bm.positionMs)}",
                                        style = MaterialTheme.typography.bodyMedium,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                                IconButton(onClick = { editingBookmark = bm }) {
                                    Icon(Icons.Rounded.Edit, contentDescription = "Edytuj notatkę lub usuń zakładkę")
                                }
                            }
                        }
                    }
                }

                if (series != null) {
                    item(key = "book_series") { Box(Modifier.heroFade()) { BookSeriesCard(series, book.id, onOpenBook) } }
                }

                item(key = "book_chapters_header") {
                    Row(
                        modifier = Modifier
                            .heroFade()
                            .fillMaxWidth()
                            .padding(horizontal = 4.dp, vertical = 2.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "Spis rozdziałów (${book.chapters.size})",
                            style = MaterialTheme.typography.labelLarge,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            Icon(
                                Icons.Rounded.Schedule,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.size(14.dp)
                            )
                            Text(
                                text = TimeFormatters.formatTimestamp(book.totalDurationMs),
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }

                itemsIndexed(book.chapters, key = { idx, ch -> "${idx}_${ch.uriString}" }) { idx, chapter ->
                    val isActiveChapter = idx == book.currentChapterIndex
                    val isDoneChapter = book.isCompleted || idx < book.currentChapterIndex

                    Surface(
                        onClick = {
                            val startPos = if (isActiveChapter) book.currentPositionMs else 0L
                            onPlayChapter(idx, startPos)
                        },
                        shape = AppShapes.medium,
                        color = if (isActiveChapter) MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.6f)
                        else MaterialTheme.colorScheme.surfaceContainer,
                        border = if (isActiveChapter) BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.45f)) else null,
                        modifier = Modifier.heroFade().fillMaxWidth()
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 14.dp, vertical = 11.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            Box(
                                modifier = Modifier.width(28.dp),
                                contentAlignment = Alignment.Center
                            ) {
                                when {
                                    isActiveChapter && isThisPlaying -> AnimatedAudioBars(
                                        isPlaying = true,
                                        color = MaterialTheme.colorScheme.primary,
                                        maxHeight = 14.dp
                                    )
                                    isDoneChapter -> Icon(
                                        Icons.Rounded.CheckCircle,
                                        contentDescription = null,
                                        tint = MaterialTheme.colorScheme.primary.copy(alpha = 0.7f),
                                        modifier = Modifier.size(18.dp)
                                    )
                                    else -> Text(
                                        text = "${idx + 1}",
                                        style = MaterialTheme.typography.labelLarge,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                            }

                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = chapter.title,
                                    style = MaterialTheme.typography.titleMedium,
                                    fontWeight = if (isActiveChapter) FontWeight.Bold else FontWeight.Medium,
                                    color = if (isActiveChapter) MaterialTheme.colorScheme.primary
                                    else MaterialTheme.colorScheme.onSurface,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                if (isActiveChapter && book.currentPositionMs > 0L) {
                                    Text(
                                        text = "Zatrzymano na ${TimeFormatters.formatTimestamp(book.currentPositionMs)}",
                                        style = MaterialTheme.typography.labelMedium,
                                        color = MaterialTheme.colorScheme.primary
                                    )
                                }
                            }

                            if (chapter.durationMs > 0L) {
                                Text(
                                    text = TimeFormatters.formatTimestamp(chapter.durationMs),
                                    style = MaterialTheme.typography.labelMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                    }
                }
            }

            if (isLandscape) {
                Row(
                    modifier = Modifier
                        .fillMaxSize()
                        .statusBarsPadding()
                        .navigationBarsPadding()
                        .displayCutoutPadding()
                        .padding(horizontal = 14.dp, vertical = 6.dp),
                    horizontalArrangement = Arrangement.spacedBy(16.dp)
                ) {
                    Column(
                        modifier = Modifier
                            .weight(0.38f)
                            .fillMaxHeight()
                            .verticalScroll(rememberScrollState()),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        bookTopBar()
                        bookHero()
                        bookDescriptionCard()
                        Spacer(modifier = Modifier.height(8.dp))
                    }
                    LazyColumn(
                        modifier = Modifier
                            .weight(0.62f)
                            .fillMaxHeight(),
                        contentPadding = PaddingValues(top = 4.dp, bottom = 20.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        addBookmarksAndChapters()
                    }
                }
            } else {
                LazyColumn(
                    // another volume opens from its top
                    state = remember(book.id) { LazyListState() },
                    modifier = Modifier
                        .fillMaxSize()
                        .statusBarsPadding()
                        .navigationBarsPadding(),
                    contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 28.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    item(key = "book_top_bar") { Box(Modifier.heroFade()) { bookTopBar() } }
                    item(key = "book_hero") { Box(Modifier.zIndex(1f)) { bookHero() } }
                    item(key = "book_description_card") { Box(Modifier.heroFade()) { bookDescriptionCard() } }
                    addBookmarksAndChapters()
                }
            }
        }
    }
}

@Composable
private fun BookMetaPill(text: String, highlight: Boolean = false) {
    val isDark = MaterialTheme.colorScheme.background.luminance() < 0.5f
    Surface(
        shape = AppShapes.pill,
        color = if (highlight) MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.85f)
        else if (isDark) Color.White.copy(alpha = 0.08f)
        else MaterialTheme.colorScheme.surfaceContainerHigh,
        border = BorderStroke(
            1.dp,
            if (highlight) MaterialTheme.colorScheme.primary.copy(alpha = 0.4f)
            else Color.White.copy(alpha = if (isDark) 0.12f else 0.5f)
        )
    ) {
        Text(
            text = text,
            style = MaterialTheme.typography.labelMedium,
            color = if (highlight) MaterialTheme.colorScheme.onPrimaryContainer
            else MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
        )
    }
}
