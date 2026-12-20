package pl.radiodrive.app.ui.screens

import pl.radiodrive.app.util.quietly
import android.annotation.SuppressLint
import android.graphics.Bitmap
import android.net.Uri
import android.os.Handler
import android.os.Looper
import android.webkit.JavascriptInterface
import android.webkit.WebResourceRequest
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CenterFocusStrong
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.PhotoLibrary
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.ZoomIn
import androidx.compose.material.icons.rounded.ZoomOut
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import coil.compose.AsyncImage
import pl.radiodrive.app.model.Audiobook
import pl.radiodrive.app.model.CoverImageCandidate
import pl.radiodrive.app.ui.CoverSearchUiState
import java.net.URLDecoder

data class NormalizedCropRect(
    val left: Float,
    val top: Float,
    val width: Float,
    val height: Float
)

/**
 * Pure URL helper for Google Images WebView:
 * - Extracts direct full-resolution image URLs from `/imgres?imgurl=...` links.
 * - Blocks all navigation to external store/publisher pages (Empik, Allegro, Amazon, etc.).
 */
internal object GoogleImagesUrlGuard {
    private val IMGRURL_REGEX = Regex("[?&]imgurl=([^&]+)")
    private val DIRECT_IMAGE_EXT = Regex("\\.(jpe?g|png|webp)(\\?.*)?$", RegexOption.IGNORE_CASE)

    fun extractDirectImageUrl(url: String): String? {
        val m = IMGRURL_REGEX.find(url)
        if (m != null) {
            return runCatching { URLDecoder.decode(m.groupValues[1], "UTF-8") }
                .getOrNull()
                ?.takeIf { it.startsWith("http") }
        }
        if (url.startsWith("http") && DIRECT_IMAGE_EXT.containsMatchIn(url)) {
            return url
        }
        return null
    }

    /**
     * Allows ONLY Google Search / Consent navigation inside the WebView.
     * Blocks all store/publisher/external links so tapping a cover never opens a shop page.
     */
    fun isAllowedSearchNavigation(url: String): Boolean {
        val lower = url.lowercase()
        if (lower.contains("/imgres?")) return false
        val host = runCatching { java.net.URI(url).host?.lowercase().orEmpty() }.getOrDefault("")
        return host == "google.com" ||
            host.endsWith(".google.com") ||
            host == "google.pl" ||
            host.endsWith(".google.pl") ||
            host == "gstatic.com" ||
            host.endsWith(".gstatic.com")
    }
}

/**
 * Pure math helper for ContentScale.Crop square viewport -> normalized source bitmap coordinates.
 */
internal object SquareCropMath {
    fun maxPanOffsets(
        bitmapWidth: Int,
        bitmapHeight: Int,
        viewportSize: Int,
        scale: Float
    ): Pair<Float, Float> {
        val vp = viewportSize.coerceAtLeast(1).toFloat()
        val bw = bitmapWidth.coerceAtLeast(1).toFloat()
        val bh = bitmapHeight.coerceAtLeast(1).toFloat()
        val baseScale = maxOf(vp / bw, vp / bh)
        val totalScale = baseScale * scale.coerceAtLeast(1f)
        val dispW = bw * totalScale
        val dispH = bh * totalScale
        val maxX = ((dispW - vp) / 2f).coerceAtLeast(0f)
        val maxY = ((dispH - vp) / 2f).coerceAtLeast(0f)
        return maxX to maxY
    }

    fun computeCropRect(
        bitmapWidth: Int,
        bitmapHeight: Int,
        viewportSize: Int,
        scale: Float,
        offsetX: Float,
        offsetY: Float
    ): NormalizedCropRect {
        val vp = viewportSize.coerceAtLeast(1).toFloat()
        val bw = bitmapWidth.coerceAtLeast(1).toFloat()
        val bh = bitmapHeight.coerceAtLeast(1).toFloat()
        val baseScale = maxOf(vp / bw, vp / bh)
        val totalScale = baseScale * scale.coerceAtLeast(1f)

        val (maxX, maxY) = maxPanOffsets(bitmapWidth, bitmapHeight, viewportSize, scale)
        val clampedX = offsetX.coerceIn(-maxX, maxX)
        val clampedY = offsetY.coerceIn(-maxY, maxY)

        val centerBmpX = bw / 2f - (clampedX / totalScale)
        val centerBmpY = bh / 2f - (clampedY / totalScale)
        val cropSizeBmp = vp / totalScale

        val widthNorm = (cropSizeBmp / bw).coerceIn(0.05f, 1f)
        val heightNorm = (cropSizeBmp / bh).coerceIn(0.05f, 1f)
        val leftNorm = ((centerBmpX - cropSizeBmp / 2f) / bw).coerceIn(0f, (1f - widthNorm).coerceAtLeast(0f))
        val topNorm = ((centerBmpY - cropSizeBmp / 2f) / bh).coerceIn(0f, (1f - heightNorm).coerceAtLeast(0f))

        return NormalizedCropRect(
            left = leftNorm,
            top = topNorm,
            width = widthNorm,
            height = heightNorm
        )
    }
}

/**
 * Direct-Image Cover Picker + Google Grafika (store-link-blocked) + Interactive Square Cropper
 * for Audiobooks.
 */
@Composable
fun CoverSearchAndCropDialog(
    book: Audiobook,
    searchState: CoverSearchUiState,
    pendingCropBitmap: Bitmap?,
    isLoadingBitmap: Boolean,
    onSearch: (String) -> Unit,
    onPickGallery: () -> Unit,
    onSelectCandidate: (CoverImageCandidate) -> Unit,
    onSelectRawImageUrl: (String) -> Unit,
    onBackToSearch: () -> Unit,
    onSaveCropped: (bitmap: Bitmap, leftNorm: Float, topNorm: Float, widthNorm: Float, heightNorm: Float) -> Unit,
    onDismiss: () -> Unit
) {
    val initialQuery = remember(book.id) {
        listOf(book.author.takeUnless { it == "Autor nieznany" }.orEmpty(), book.title)
            .filter { it.isNotBlank() }
            .joinToString(" ")
    }
    CoverSearchAndCropDialog(
        targetKey = "book:${book.id}",
        initialQuery = initialQuery,
        searchPlaceholder = "Tytuł i autor książki...",
        searchState = searchState,
        pendingCropBitmap = pendingCropBitmap,
        isLoadingBitmap = isLoadingBitmap,
        onSearch = onSearch,
        onPickGallery = onPickGallery,
        onSelectCandidate = onSelectCandidate,
        onSelectRawImageUrl = onSelectRawImageUrl,
        onBackToSearch = onBackToSearch,
        onSaveCropped = onSaveCropped,
        onDismiss = onDismiss
    )
}

/**
 * Unified Direct-Image Cover Picker + Google Grafika (store-link-blocked) + Interactive Square Cropper
 * shared by both Audiobooks and Music Albums.
 */
@Composable
fun CoverSearchAndCropDialog(
    targetKey: String,
    initialQuery: String,
    searchPlaceholder: String,
    searchState: CoverSearchUiState,
    pendingCropBitmap: Bitmap?,
    isLoadingBitmap: Boolean,
    onSearch: (String) -> Unit,
    onPickGallery: () -> Unit,
    onSelectCandidate: (CoverImageCandidate) -> Unit,
    onSelectRawImageUrl: (String) -> Unit,
    onBackToSearch: () -> Unit,
    onSaveCropped: (bitmap: Bitmap, leftNorm: Float, topNorm: Float, widthNorm: Float, heightNorm: Float) -> Unit,
    onDismiss: () -> Unit
) {
    var query by remember(targetKey) { mutableStateOf(initialQuery) }
    // Default to Tab 0 = Direct Images Grid (100% direct HD cover URLs, zero store pages!),
    // Tab 1 = Google Grafika WebView (store links blocked, clicking image opens cropper directly!)
    var sourceTab by remember(targetKey) { mutableIntStateOf(0) }
    var submittedGoogleQuery by remember(targetKey) { mutableStateOf(query) }

    LaunchedEffect(targetKey) {
        if (pendingCropBitmap == null && searchState.candidates.isEmpty() && !searchState.isLoading) {
            onSearch(query)
        }
    }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Surface(
            shape = RoundedCornerShape(26.dp),
            color = MaterialTheme.colorScheme.surface,
            modifier = Modifier
                .fillMaxWidth(0.95f)
                .padding(vertical = 16.dp)
        ) {
            Column(
                modifier = Modifier.padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = if (pendingCropBitmap != null) "Przytnij okładkę (1:1)" else "Wybierz obraz okładki",
                        style = MaterialTheme.typography.titleLarge,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f)
                    )
                    IconButton(onClick = onDismiss) {
                        Icon(Icons.Rounded.Close, contentDescription = "Zamknij")
                    }
                }

                if (!searchState.errorMessage.isNullOrBlank()) {
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = MaterialTheme.colorScheme.error.copy(alpha = 0.14f),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(
                            text = searchState.errorMessage,
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.error,
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp)
                        )
                    }
                }

                when {
                    isLoadingBitmap -> {
                        Box(
                            modifier = Modifier.fillMaxWidth().height(360.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                CircularProgressIndicator()
                                Spacer(modifier = Modifier.height(10.dp))
                                Text("Pobieram obraz do przycięcia...", style = MaterialTheme.typography.bodyMedium)
                            }
                        }
                    }

                    pendingCropBitmap != null -> {
                        SquareCoverCropperView(
                            bitmap = pendingCropBitmap,
                            onBack = onBackToSearch,
                            onConfirm = { rect ->
                                onSaveCropped(pendingCropBitmap, rect.left, rect.top, rect.width, rect.height)
                            }
                        )
                    }

                    else -> {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            FilterChip(
                                selected = sourceTab == 0,
                                onClick = { sourceTab = 0 },
                                label = { Text("Obrazy HD") }
                            )
                            FilterChip(
                                selected = sourceTab == 1,
                                onClick = {
                                    sourceTab = 1
                                    submittedGoogleQuery = query
                                },
                                label = { Text("Google Grafika") }
                            )
                            FilledTonalButton(
                                onClick = onPickGallery,
                                contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp),
                                shape = RoundedCornerShape(12.dp)
                            ) {
                                Icon(Icons.Rounded.PhotoLibrary, contentDescription = null, modifier = Modifier.width(16.dp))
                                Spacer(modifier = Modifier.width(4.dp))
                                Text("Galeria", style = MaterialTheme.typography.labelMedium)
                            }
                        }

                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            OutlinedTextField(
                                value = query,
                                onValueChange = { query = it },
                                placeholder = { Text(searchPlaceholder) },
                                leadingIcon = { Icon(Icons.Rounded.Search, contentDescription = null) },
                                singleLine = true,
                                shape = RoundedCornerShape(16.dp),
                                modifier = Modifier.weight(1f)
                            )
                            Button(
                                onClick = {
                                    if (sourceTab == 0) {
                                        onSearch(query)
                                    } else {
                                        submittedGoogleQuery = query
                                    }
                                },
                                shape = RoundedCornerShape(16.dp),
                                modifier = Modifier.height(54.dp)
                            ) {
                                Text("Szukaj")
                            }
                        }

                        if (sourceTab == 0) {
                            ApiCoverGrid(
                                searchState = searchState,
                                onSelectCandidate = onSelectCandidate
                            )
                        } else {
                            GoogleImagesWebViewPicker(
                                query = submittedGoogleQuery,
                                onImagePicked = onSelectRawImageUrl
                            )
                        }
                    }
                }
            }
        }
    }
}

/**
 * Embedded Google Images picker that strictly blocks store/website links
 * and intercepts tapped cover images directly into the Square Cropper.
 */
@SuppressLint("SetJavaScriptEnabled")
@Composable
private fun GoogleImagesWebViewPicker(
    query: String,
    onImagePicked: (String) -> Unit
) {
    val mainHandler = remember { Handler(Looper.getMainLooper()) }
    var webViewRef by remember { mutableStateOf<WebView?>(null) }

    val targetUrl = remember(query) {
        val q = Uri.encode("${query.trim()} okładka")
        "https://www.google.com/search?udm=2&tbm=isch&q=$q"
    }

    DisposableEffect(Unit) {
        onDispose {
            webViewRef?.stopLoading()
            webViewRef?.destroy()
            webViewRef = null
        }
    }

    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(
            text = "Kliknij dowolną okładkę poniżej — linki do sklepów są zablokowane, obraz trafi od razu do przycinania.",
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )

        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(410.dp)
                .clip(RoundedCornerShape(16.dp))
                .background(MaterialTheme.colorScheme.surfaceContainerHigh)
        ) {
            AndroidView(
                factory = { ctx ->
                    WebView(ctx).apply {
                        settings.javaScriptEnabled = true
                        settings.domStorageEnabled = true
                        settings.loadsImagesAutomatically = true
                        settings.useWideViewPort = true
                        settings.loadWithOverviewMode = true

                        addJavascriptInterface(
                            object {
                                @JavascriptInterface
                                fun onCoverSelected(src: String?) {
                                    if (!src.isNullOrBlank()) {
                                        mainHandler.post { onImagePicked(src) }
                                    }
                                }
                            },
                            "RadioDriveBridge"
                        )

                        webViewClient = object : WebViewClient() {
                            // A crashed or killed page renderer must not take the app down with it.
                            override fun onRenderProcessGone(view: WebView?, detail: android.webkit.RenderProcessGoneDetail?): Boolean {
                                quietly { view?.destroy() }
                                return true
                            }

                            override fun shouldOverrideUrlLoading(
                                view: WebView?,
                                request: WebResourceRequest?
                            ): Boolean {
                                val url = request?.url?.toString().orEmpty()
                                // 1. If Google /imgres?imgurl=... or direct .jpg/.png -> extract & crop immediately!
                                val directImg = GoogleImagesUrlGuard.extractDirectImageUrl(url)
                                if (directImg != null) {
                                    mainHandler.post { onImagePicked(directImg) }
                                    return true
                                }
                                // 2. Allow ONLY Google search/consent; BLOCK all external shop/site links!
                                return !GoogleImagesUrlGuard.isAllowedSearchNavigation(url)
                            }

                            override fun onPageFinished(view: WebView?, url: String?) {
                                super.onPageFinished(view, url)
                                // Intercept taps on image thumbnails BEFORE anchor navigation fires
                                view?.evaluateJavascript(
                                    """
                                    (function() {
                                      if (window.__rdImgGuard) return;
                                      window.__rdImgGuard = true;
                                      document.addEventListener('click', function(e) {
                                        var target = e.target;
                                        var img = null;
                                        var anchor = target.closest ? target.closest('a') : null;
                                        if (target && target.tagName === 'IMG') {
                                          img = target;
                                        } else if (anchor && anchor.querySelector) {
                                          var inner = anchor.querySelector('img');
                                          if (inner) img = inner;
                                        }
                                        if (!img) return;

                                        var w = img.naturalWidth || img.width || 0;
                                        var h = img.naturalHeight || img.height || 0;
                                        var src = img.currentSrc || img.src || '';
                                        if (w < 65 || h < 65) return;
                                        if (src.indexOf('google.com/images/branding') !== -1 || src.indexOf('gstatic.com/gb') !== -1) return;

                                        // Check if anchor contains Google full-res imgurl parameter
                                        var chosen = src;
                                        if (anchor && anchor.href && anchor.href.indexOf('imgurl=') !== -1) {
                                          try {
                                            var u = new URL(anchor.href);
                                            var raw = u.searchParams.get('imgurl');
                                            if (raw && raw.startsWith('http')) chosen = raw;
                                          } catch(err) {}
                                        }

                                        if (chosen && (chosen.startsWith('http') || chosen.startsWith('data:image/'))) {
                                          e.preventDefault();
                                          e.stopPropagation();
                                          RadioDriveBridge.onCoverSelected(chosen);
                                        }
                                      }, true);
                                    })();
                                    """.trimIndent(),
                                    null
                                )
                            }
                        }
                        loadUrl(targetUrl)
                        webViewRef = this
                    }
                },
                update = { wv ->
                    if (wv.tag != targetUrl) {
                        wv.tag = targetUrl
                        wv.loadUrl(targetUrl)
                    }
                },
                modifier = Modifier.fillMaxSize()
            )
        }
    }
}

@Composable
private fun ApiCoverGrid(
    searchState: CoverSearchUiState,
    onSelectCandidate: (CoverImageCandidate) -> Unit
) {
    when {
        searchState.isLoading -> {
            Box(
                modifier = Modifier.fillMaxWidth().height(360.dp),
                contentAlignment = Alignment.Center
            ) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    CircularProgressIndicator()
                    Spacer(modifier = Modifier.height(8.dp))
                    Text(
                        "Wyszukuję bezpośrednie obrazy okładek...",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }

        searchState.candidates.isEmpty() -> {
            Box(
                modifier = Modifier.fillMaxWidth().height(260.dp),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    "Brak wyników — spróbuj skrócić zapytanie albo przełącz na „Google Grafika”.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }

        else -> {
            Text(
                text = "Bezpośrednie obrazy (${searchState.candidates.size}) — dotknij okładki, aby ją przyciąć:",
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            LazyVerticalGrid(
                columns = GridCells.Fixed(3),
                modifier = Modifier.fillMaxWidth().height(390.dp),
                contentPadding = PaddingValues(bottom = 8.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                items(searchState.candidates, key = { it.url }) { candidate ->
                    Surface(
                        onClick = { onSelectCandidate(candidate) },
                        shape = RoundedCornerShape(14.dp),
                        color = MaterialTheme.colorScheme.surfaceContainerHigh,
                        modifier = Modifier.aspectRatio(0.75f)
                    ) {
                        Box(modifier = Modifier.fillMaxSize()) {
                            AsyncImage(
                                model = candidate.thumbnailUrl,
                                contentDescription = candidate.titleHint,
                                contentScale = ContentScale.Crop,
                                modifier = Modifier.fillMaxSize()
                            )
                            Surface(
                                shape = RoundedCornerShape(6.dp),
                                color = Color.Black.copy(alpha = 0.68f),
                                modifier = Modifier
                                    .align(Alignment.BottomStart)
                                    .padding(4.dp)
                            ) {
                                Text(
                                    text = candidate.sourceLabel,
                                    style = MaterialTheme.typography.labelMedium,
                                    color = Color.White,
                                    maxLines = 1,
                                    modifier = Modifier.padding(horizontal = 5.dp, vertical = 2.dp)
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun SquareCoverCropperView(
    bitmap: Bitmap,
    onBack: () -> Unit,
    onConfirm: (NormalizedCropRect) -> Unit
) {
    val imageBitmap = remember(bitmap) { bitmap.asImageBitmap() }
    var scale by remember(bitmap) { mutableFloatStateOf(1f) }
    var offsetX by remember(bitmap) { mutableFloatStateOf(0f) }
    var offsetY by remember(bitmap) { mutableFloatStateOf(0f) }
    var viewportSize by remember { mutableStateOf(IntSize(1, 1)) }

    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(12.dp),
        modifier = Modifier.fillMaxWidth()
    ) {
        Text(
            text = "Przesuwaj i powiększaj obraz palcami (${bitmap.width}×${bitmap.height} px -> 600×600 px):",
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )

        Box(
            modifier = Modifier
                .fillMaxWidth()
                .aspectRatio(1f)
                .clip(RoundedCornerShape(18.dp))
                .background(Color.Black)
                .clipToBounds()
                .onSizeChanged { viewportSize = it }
                .pointerInput(bitmap) {
                    detectTransformGestures { _, pan, zoom, _ ->
                        val newScale = (scale * zoom).coerceIn(1f, 4f)
                        scale = newScale
                        val (maxX, maxY) = SquareCropMath.maxPanOffsets(
                            bitmap.width, bitmap.height, viewportSize.width, newScale
                        )
                        offsetX = (offsetX + pan.x).coerceIn(-maxX, maxX)
                        offsetY = (offsetY + pan.y).coerceIn(-maxY, maxY)
                    }
                },
            contentAlignment = Alignment.Center
        ) {
            Image(
                bitmap = imageBitmap,
                contentDescription = "Podgląd przycinania okładki",
                contentScale = ContentScale.Crop,
                modifier = Modifier
                    .fillMaxSize()
                    .graphicsLayer {
                        scaleX = scale
                        scaleY = scale
                        translationX = offsetX
                        translationY = offsetY
                    }
            )

            Canvas(modifier = Modifier.fillMaxSize()) {
                val w = size.width
                val h = size.height
                val lineColor = Color.White.copy(alpha = 0.5f)
                drawLine(lineColor, Offset(w / 3f, 0f), Offset(w / 3f, h), strokeWidth = 1.5f)
                drawLine(lineColor, Offset(2f * w / 3f, 0f), Offset(2f * w / 3f, h), strokeWidth = 1.5f)
                drawLine(lineColor, Offset(0f, h / 3f), Offset(w, h / 3f), strokeWidth = 1.5f)
                drawLine(lineColor, Offset(0f, 2f * h / 3f), Offset(w, 2f * h / 3f), strokeWidth = 1.5f)
            }
        }

        Row(
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            FilledTonalIconButton(onClick = {
                val nextScale = (scale - 0.25f).coerceAtLeast(1f)
                scale = nextScale
                val (maxX, maxY) = SquareCropMath.maxPanOffsets(bitmap.width, bitmap.height, viewportSize.width, nextScale)
                offsetX = offsetX.coerceIn(-maxX, maxX)
                offsetY = offsetY.coerceIn(-maxY, maxY)
            }) {
                Icon(Icons.Rounded.ZoomOut, contentDescription = "Oddal")
            }
            FilledTonalIconButton(onClick = {
                scale = 1f
                offsetX = 0f
                offsetY = 0f
            }) {
                Icon(Icons.Rounded.CenterFocusStrong, contentDescription = "Wyśrodkuj")
            }
            FilledTonalIconButton(onClick = {
                scale = (scale + 0.25f).coerceAtMost(4f)
            }) {
                Icon(Icons.Rounded.ZoomIn, contentDescription = "Przybliż")
            }
        }

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            OutlinedButton(
                onClick = onBack,
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier.weight(1f)
            ) {
                Text("Inny obraz")
            }
            Button(
                onClick = {
                    val rect = SquareCropMath.computeCropRect(
                        bitmapWidth = bitmap.width,
                        bitmapHeight = bitmap.height,
                        viewportSize = viewportSize.width,
                        scale = scale,
                        offsetX = offsetX,
                        offsetY = offsetY
                    )
                    onConfirm(rect)
                },
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier.weight(1.4f)
            ) {
                Icon(Icons.Rounded.Check, contentDescription = null)
                Spacer(modifier = Modifier.width(6.dp))
                Text("Zapisz okładkę")
            }
        }
    }
}
