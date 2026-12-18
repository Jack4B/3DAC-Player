package pl.radiodrive.app.ui.components

import android.graphics.BitmapFactory
import android.graphics.drawable.BitmapDrawable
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
import coil.ImageLoader
import coil.request.ImageRequest
import coil.request.SuccessResult
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File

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

/**
 * Extracts vibrant & dominant palette colors asynchronously from the active cover artwork
 * or station logo (YumaPlayer / Apple Music style), with LRU memory caching and silky
 * 650ms animated color transitions between tracks/stations/books.
 */
@Composable
fun rememberDynamicArtworkColors(
    artworkPathOrUrl: String,
    brandColorHex: Long? = null,
    defaultPrimary: Color = MaterialTheme.colorScheme.primary
): DynamicArtworkColors {
    val context = LocalContext.current
    val fallback = remember(brandColorHex, defaultPrimary) {
        val base = brandColorHex?.let { Color(it) } ?: defaultPrimary
        DynamicArtworkColors(
            primaryGlow = base,
            secondaryGlow = base.copy(alpha = 0.7f),
            deepTint = base
        )
    }

    var targetColors by remember(artworkPathOrUrl, brandColorHex) {
        mutableStateOf(PaletteMemoryCache.get(artworkPathOrUrl) ?: fallback)
    }

    LaunchedEffect(artworkPathOrUrl, brandColorHex) {
        if (artworkPathOrUrl.isBlank()) {
            targetColors = fallback
            return@LaunchedEffect
        }
        PaletteMemoryCache.get(artworkPathOrUrl)?.let {
            targetColors = it
            return@LaunchedEffect
        }

        val extracted = withContext(Dispatchers.IO) {
            runCatching {
                val bmp = if (artworkPathOrUrl.startsWith("http")) {
                    val loader = ImageLoader(context)
                    val req = ImageRequest.Builder(context)
                        .data(artworkPathOrUrl)
                        .size(128)
                        .allowHardware(false)
                        .build()
                    val result = loader.execute(req)
                    ((result as? SuccessResult)?.drawable as? BitmapDrawable)?.bitmap
                } else {
                    val file = File(artworkPathOrUrl)
                    if (!file.exists()) null
                    else {
                        val opts = BitmapFactory.Options().apply { inSampleSize = 4 }
                        BitmapFactory.decodeFile(file.absolutePath, opts)
                    }
                } ?: return@runCatching null

                val palette = Palette.from(bmp).maximumColorCount(12).generate()
                val primaryInt = palette.vibrantSwatch?.rgb
                    ?: palette.lightVibrantSwatch?.rgb
                    ?: palette.dominantSwatch?.rgb
                val secondaryInt = palette.mutedSwatch?.rgb
                    ?: palette.darkVibrantSwatch?.rgb
                    ?: palette.lightMutedSwatch?.rgb
                    ?: primaryInt
                val deepInt = palette.darkVibrantSwatch?.rgb
                    ?: palette.darkMutedSwatch?.rgb
                    ?: primaryInt

                if (primaryInt != null) {
                    DynamicArtworkColors(
                        primaryGlow = Color(primaryInt),
                        secondaryGlow = Color(secondaryInt ?: primaryInt),
                        deepTint = Color(deepInt ?: primaryInt)
                    )
                } else null
            }.getOrNull()
        }

        if (extracted != null) {
            PaletteMemoryCache.put(artworkPathOrUrl, extracted)
            targetColors = extracted
        } else {
            targetColors = fallback
        }
    }

    val animPrimary by animateColorAsState(targetColors.primaryGlow, tween(650), label = "pal_primary")
    val animSecondary by animateColorAsState(targetColors.secondaryGlow, tween(650), label = "pal_secondary")
    val animDeep by animateColorAsState(targetColors.deepTint, tween(650), label = "pal_deep")

    return DynamicArtworkColors(animPrimary, animSecondary, animDeep)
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
