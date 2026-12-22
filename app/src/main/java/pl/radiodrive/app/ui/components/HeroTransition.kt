package pl.radiodrive.app.ui.components

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.EnterExitState
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.State
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.geometry.lerp
import androidx.compose.ui.geometry.toRect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Outline
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.onPlaced
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.toSize
import androidx.compose.ui.util.lerp

/** How to draw a cover that is on its way: scaled and moved, and cut to [clip] (in its own pixels). */
data class HeroFrame(val scale: Float, val translation: Offset, val clip: Rect, val radius: Float)

/** The arithmetic of a screen that grows out of a tile or a bar. [progress] is 0 there and 1 when open. */
object HeroMath {
    /**
     * The cover laid out at [to], drawn between [from] and [to]. It keeps its proportions: when the
     * two differ (a wide video picture and a square miniature) the middle shows, as with a crop.
     */
    fun cover(from: Rect, to: Rect, progress: Float, fromRadius: Float, toRadius: Float): HeroFrame {
        val now = lerp(from, to, progress)
        val scale = maxOf(now.width / to.width, now.height / to.height)
        val clip = Rect(Offset((to.width - now.width / scale) / 2f, (to.height - now.height / scale) / 2f), Size(now.width / scale, now.height / scale))
        return HeroFrame(
            scale = scale,
            translation = Offset(now.left - to.left - clip.left * scale, now.top - to.top - clip.top * scale),
            clip = clip,
            radius = lerp(fromRadius, toRadius, progress) / scale
        )
    }

    /** The part of the opened screen that is shown on the way. */
    fun window(from: Rect, screen: Size, progress: Float, fromRadius: Float): RoundRect =
        RoundRect(lerp(from, screen.toRect(), progress), CornerRadius(lerp(fromRadius, 0f, progress)))

    /** Whether at least half of [rect] is inside [area]: a tile scrolled away is no place to come from. */
    fun isOnScreen(rect: Rect, area: Rect): Boolean {
        if (rect.width <= 0f || rect.height <= 0f || !rect.overlaps(area)) return false
        val seen = rect.intersect(area)
        return seen.width * seen.height >= rect.width * rect.height * 0.5f
    }

    /** Fades in while the progress goes from [start] to [end]. */
    fun fade(progress: Float, start: Float, end: Float): Float = ((progress - start) / (end - start)).coerceIn(0f, 1f)
}

/** Places on the screen that other screens grow out of, by key ("player", "album:…", "book:…"). */
@Stable
class HeroState {
    internal class Place(val key: String, val radius: Float, val isCover: Boolean) {
        var coordinates: LayoutCoordinates? = null

        fun rect(): Rect? = coordinates?.takeIf { it.isAttached }?.let { Rect(it.positionInRoot(), it.size.toSize()) }
    }

    internal class Source(val cover: Rect, val coverRadius: Float, val window: Rect, val windowRadius: Float)

    private val places = mutableListOf<Place>()

    /** The transitions under way: while a cover travels (or is open), its place is empty. */
    internal val open = mutableStateMapOf<String, State<Float>>()

    internal fun add(place: Place) { places += place }
    internal fun remove(place: Place) { places -= place }

    internal fun find(key: String?, area: Rect): Source? {
        if (key == null) return null
        fun last(isCover: Boolean) = places.lastOrNull { p -> p.key == key && p.isCover == isCover && p.rect()?.let { HeroMath.isOnScreen(it, area) } == true }
        val cover = last(isCover = true) ?: return null
        val window = last(isCover = false) ?: cover
        return Source(cover.rect()!!, cover.radius, window.rect()!!, window.radius)
    }

    internal fun isAway(key: String): Boolean = (open[key]?.value ?: 0f) > 0.001f
}

/** Null where nothing grows out of anything (previews, the car mode): the modifiers below then do nothing. */
val LocalHeroState = staticCompositionLocalOf<HeroState?> { null }

@Composable
private fun rememberPlace(state: HeroState, key: String, radius: Dp, isCover: Boolean): HeroState.Place {
    val radiusPx = with(LocalDensity.current) { radius.toPx() }
    val place = remember(state, key, radiusPx) { HeroState.Place(key, radiusPx, isCover) }
    DisposableEffect(place) {
        state.add(place)
        onDispose { state.remove(place) }
    }
    return place
}

/** The cover the screen [key] grows out of. */
@Composable
fun Modifier.heroSource(key: String?, radius: Dp): Modifier {
    val state = LocalHeroState.current
    if (key == null || state == null) return this
    val place = rememberPlace(state, key, radius, isCover = true)
    return onGloballyPositioned { place.coordinates = it }.drawWithContent { if (!state.isAway(key)) drawContent() }
}

/** The card or bar around that cover: the screen's window starts with its size. */
@Composable
fun Modifier.heroSourceWindow(key: String?, radius: Dp): Modifier {
    val state = LocalHeroState.current
    if (key == null || state == null) return this
    val place = rememberPlace(state, key, radius, isCover = false)
    return onGloballyPositioned { place.coordinates = it }
}

@Stable
internal class HeroTransition(val progress: State<Float>) {
    var source: HeroState.Source? = null
    var screen: LayoutCoordinates? = null
    var cover: LayoutCoordinates? = null

    /** Where the opened screen shows its cover, in the screen's own pixels. */
    fun coverRect(): Rect? {
        val outer = screen?.takeIf { it.isAttached } ?: return null
        val inner = cover?.takeIf { it.isAttached } ?: return null
        return outer.localBoundingBoxOf(inner, clipBounds = false)
    }
}

internal val LocalHeroTransition = compositionLocalOf<HeroTransition?> { null }

/** The cover on the opened screen: it travels here from its [heroSource]. */
@Composable
fun Modifier.heroTarget(radius: Dp): Modifier {
    val transition = LocalHeroTransition.current ?: return this
    return onPlaced { transition.cover = it }.graphicsLayer {
        val progress = transition.progress.value
        val source = transition.source
        if (progress < 1f && source != null) {
            val to = transition.coverRect()
            if (to == null || to.isEmpty) {
                alpha = 0f
            } else {
                val frame = HeroMath.cover(source.cover, to, progress, source.coverRadius, radius.toPx())
                transformOrigin = TransformOrigin(0f, 0f)
                scaleX = frame.scale
                scaleY = frame.scale
                translationX = frame.translation.x
                translationY = frame.translation.y
                clip = true
                shape = WindowShape(RoundRect(frame.clip, CornerRadius(frame.radius)))
            }
        }
    }
}

/** What appears around the travelling cover. */
@Composable
fun Modifier.heroFade(start: Float = 0.3f, end: Float = 0.85f): Modifier {
    val transition = LocalHeroTransition.current ?: return this
    return graphicsLayer { if (transition.source != null) alpha = HeroMath.fade(transition.progress.value, start, end) }
}

/** 1 when the screen is open, going to 0 as it closes. */
@Composable
internal fun heroProgress(): () -> Float {
    val transition = LocalHeroTransition.current
    return { transition?.progress?.value ?: 1f }
}

private class WindowShape(private val rect: RoundRect) : Shape {
    override fun createOutline(size: Size, layoutDirection: LayoutDirection, density: Density): Outline = Outline.Rounded(rect)
}

/** Where a screen comes from when there is no cover to grow out of. */
enum class ScreenEdge { SIDE, FAR_SIDE, BOTTOM }

/**
 * A full screen over the app. It grows out of the cover with the same key ([heroSource]), or slides
 * in from [edge] when that is not on the screen. The system's back gesture shows what is behind it.
 * Only drawing changes on the way: nothing is measured again, so long lists do not slow it down.
 */
@Composable
fun HeroScreen(
    visible: Boolean,
    heroKey: String?,
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
    edge: ScreenEdge = ScreenEdge.SIDE,
    content: @Composable () -> Unit
) {
    AnimatedVisibility(visible = visible, modifier = modifier, enter = EnterTransition.None, exit = ExitTransition.None) {
        val state = LocalHeroState.current
        val progress = transition.animateFloat(
            transitionSpec = { tween(if (targetState == EnterExitState.Visible) 340 else 280, easing = FastOutSlowInEasing) },
            label = "hero"
        ) { if (it == EnterExitState.Visible) 1f else 0f }
        val hero = remember { HeroTransition(progress) }
        val target = transition.targetState
        val area = areaOf(LocalDensity.current)
        remember(target, heroKey) {
            // closing: only when the cover is still in view (its page may be scrolled down)
            val canFly = target != EnterExitState.PostExit || hero.coverRect()?.let { HeroMath.isOnScreen(it, area) } == true
            hero.source = if (canFly) state?.find(heroKey, area) else null
            target
        }
        val away = heroKey != null && hero.source != null
        if (away) DisposableEffect(state, heroKey) {
            state?.open?.put(heroKey, progress)
            onDispose { state?.open?.remove(heroKey) }
        }
        val back = rememberBackPreview(enabled = visible, onBack = onBack)
        Box(
            Modifier
                .fillMaxSize()
                .drawBehind { drawRect(Color.Black, alpha = 0.4f * progress.value) }
                .graphicsLayer {
                    val p = progress.value
                    val source = hero.source
                    if (p < 1f && source != null) {
                        clip = true
                        shape = WindowShape(HeroMath.window(source.window, size, p, source.windowRadius))
                    } else if (p < 1f) {
                        alpha = HeroMath.fade(p, 0f, 0.8f)
                        when (edge) {
                            ScreenEdge.SIDE -> translationX = (1f - p) * size.width / 3f
                            ScreenEdge.FAR_SIDE -> translationX = (1f - p) * size.width
                            ScreenEdge.BOTTOM -> translationY = (1f - p) * size.height / 2f
                        }
                    }
                }
                .backPreview(back, progress)
                .onPlaced { hero.screen = it }
        ) {
            CompositionLocalProvider(LocalHeroTransition provides hero) { content() }
        }
    }
}

@Composable
private fun areaOf(density: Density): Rect {
    val window = LocalWindowInfo.current.containerSize
    return remember(window, density) { Rect(Offset.Zero, window.toSize()) }
}

/** The last thing that was there: a closing screen still has to show it. */
@Composable
fun <T : Any> rememberLast(value: T?): T? {
    val last = remember { arrayOfNulls<Any>(1) }
    if (value != null) last[0] = value
    @Suppress("UNCHECKED_CAST")
    return last[0] as T?
}
