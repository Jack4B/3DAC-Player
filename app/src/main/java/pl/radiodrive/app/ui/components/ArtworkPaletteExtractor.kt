package pl.radiodrive.app.ui.components

import android.content.Context
import android.graphics.BitmapFactory
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.platform.LocalContext
import androidx.palette.graphics.Palette
import coil3.SingletonImageLoader
import coil3.request.ImageRequest
import coil3.request.SuccessResult
import coil3.request.allowHardware
import coil3.toBitmap
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

data class DynamicArtworkColors(
    val primaryGlow: Color,
    val secondaryGlow: Color,
    val deepTint: Color
)

private object PaletteMemoryCache {
    private val cache = LinkedHashMap<String, DynamicArtworkColors>(64, 0.75f, true)

    @Synchronized
    fun get(key: String): DynamicArtworkColors? = cache[key]

    @Synchronized
    fun put(key: String, value: DynamicArtworkColors) {
        if (cache.size > 60) {
            cache.keys.firstOrNull()?.let { cache.remove(it) }
        }
        cache[key] = value
    }
}

/** The colours of a cover; null until they are known and for a picture that cannot be read. */
@Composable
fun rememberExtractedColors(artworkPathOrUrl: String): DynamicArtworkColors? {
    val context = LocalContext.current
    var colors by remember(artworkPathOrUrl) { mutableStateOf(PaletteMemoryCache.get(artworkPathOrUrl)) }
    LaunchedEffect(artworkPathOrUrl) {
        if (colors != null || artworkPathOrUrl.isBlank()) return@LaunchedEffect
        val extracted = withContext(Dispatchers.IO) { runCatching { extractColors(context, artworkPathOrUrl) }.getOrNull() } ?: return@LaunchedEffect
        PaletteMemoryCache.put(artworkPathOrUrl, extracted)
        colors = extracted
    }
    return colors
}

private suspend fun extractColors(context: Context, artworkPathOrUrl: String): DynamicArtworkColors? {
    val bmp = if (artworkPathOrUrl.startsWith("http")) {
        // the app's own loader: the cover on the screen is already in its cache
        val request = ImageRequest.Builder(context).data(artworkPathOrUrl).size(128).allowHardware(false).build()
        (SingletonImageLoader.get(context).execute(request) as? SuccessResult)?.image?.toBitmap()
    } else {
        BitmapFactory.decodeFile(artworkPathOrUrl, BitmapFactory.Options().apply { inSampleSize = 4 })
    } ?: return null

    val palette = Palette.from(bmp).maximumColorCount(12).generate()
    val primary = palette.vibrantSwatch?.rgb ?: palette.lightVibrantSwatch?.rgb ?: palette.dominantSwatch?.rgb ?: return null
    val secondary = palette.mutedSwatch?.rgb ?: palette.darkVibrantSwatch?.rgb ?: palette.lightMutedSwatch?.rgb ?: primary
    val deep = palette.darkVibrantSwatch?.rgb ?: palette.darkMutedSwatch?.rgb ?: primary
    return DynamicArtworkColors(Color(primary), Color(secondary), Color(deep))
}

/**
 * [rememberExtractedColors] for backgrounds: the station's colour or [defaultPrimary] until the
 * cover is read, and a slow change from one cover to the next.
 */
@Composable
fun rememberDynamicArtworkColors(
    artworkPathOrUrl: String,
    brandColorHex: Long? = null,
    defaultPrimary: Color = MaterialTheme.colorScheme.primary
): DynamicArtworkColors {
    val target = rememberExtractedColors(artworkPathOrUrl) ?: remember(brandColorHex, defaultPrimary) {
        val base = brandColorHex?.let { Color(it) } ?: defaultPrimary
        DynamicArtworkColors(primaryGlow = base, secondaryGlow = base.copy(alpha = 0.7f), deepTint = base)
    }
    val primary by animateColorAsState(target.primaryGlow, tween(650), label = "pal_primary")
    val secondary by animateColorAsState(target.secondaryGlow, tween(650), label = "pal_secondary")
    val deep by animateColorAsState(target.deepTint, tween(650), label = "pal_deep")
    return DynamicArtworkColors(primary, secondary, deep)
}

/**
 * YumaPlayer / Apple Music-inspired living multi-orb ambient mesh gradient backdrop
 * driven by extracted cover artwork palette colors.
 */
@Composable
fun DynamicAmbientMeshBackground(
    colors: DynamicArtworkColors,
    isPlaying: Boolean,
    modifier: Modifier = Modifier
) {
    val bgColor = MaterialTheme.colorScheme.background
    val isDark = bgColor.luminance() < 0.5f
    val infinite = rememberInfiniteTransition(label = "mesh_orb")
    val drift by infinite.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(tween(9000, easing = FastOutSlowInEasing), RepeatMode.Reverse),
        label = "orb_drift"
    )
    val phase = if (isPlaying) drift else 0.35f

    Canvas(modifier = modifier.fillMaxSize()) {
        drawRect(color = bgColor)

        val alphaPrimary = if (isDark) 0.34f else 0.20f
        val alphaSecondary = if (isDark) 0.24f else 0.14f

        val orb1Center = Offset(
            x = size.width * (0.22f + phase * 0.24f),
            y = size.height * (0.18f + phase * 0.08f)
        )
        drawCircle(
            brush = Brush.radialGradient(
                colors = listOf(colors.primaryGlow.copy(alpha = alphaPrimary), Color.Transparent),
                center = orb1Center,
                radius = size.maxDimension * 0.65f
            ),
            radius = size.maxDimension * 0.65f,
            center = orb1Center
        )

        val orb2Center = Offset(
            x = size.width * (0.82f - phase * 0.20f),
            y = size.height * (0.42f - phase * 0.06f)
        )
        drawCircle(
            brush = Brush.radialGradient(
                colors = listOf(colors.secondaryGlow.copy(alpha = alphaSecondary), Color.Transparent),
                center = orb2Center,
                radius = size.maxDimension * 0.58f
            ),
            radius = size.maxDimension * 0.58f,
            center = orb2Center
        )

        val orb3Center = Offset(
            x = size.width * (0.48f + phase * 0.12f),
            y = size.height * 0.82f
        )
        drawCircle(
            brush = Brush.radialGradient(
                colors = listOf(colors.deepTint.copy(alpha = alphaSecondary * 0.7f), Color.Transparent),
                center = orb3Center,
                radius = size.maxDimension * 0.50f
            ),
            radius = size.maxDimension * 0.50f,
            center = orb3Center
        )
    }
}
