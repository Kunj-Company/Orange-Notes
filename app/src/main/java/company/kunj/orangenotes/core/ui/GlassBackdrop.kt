package company.kunj.orangenotes.core.ui

import android.os.Build
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.waitForUpOrCancellation
import androidx.compose.foundation.layout.Box
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.graphics.ClipOp
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.addOutline
import androidx.compose.ui.graphics.asAndroidPath
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import dev.chrisbanes.haze.HazeInput
import dev.chrisbanes.haze.HazeState
import dev.chrisbanes.haze.blur.HazeBlurStyle
import dev.chrisbanes.haze.blur.HazeColorEffect
import dev.chrisbanes.haze.blur.hazeBlur
import dev.chrisbanes.haze.hazeSource
import dev.chrisbanes.haze.rememberHazeState

/**
 * The backdrop that glass surfaces blur. One is provided at the root (MainActivity) by [GlassBackdropHost]; screens mark the
 * content that scrolls underneath their floating controls with [glassSource]. While at least one source is registered (and
 * the device is on Android 12+), every [GlassSurface] blurs it; otherwise glass falls back to the plain translucent tint.
 */
@Stable
class GlassBackdrop internal constructor(val hazeState: HazeState) {
    internal var sourceCount by mutableIntStateOf(0)

    /** True while some composed content is marked with [glassSource]. */
    val hasSource: Boolean get() = sourceCount > 0
}

val LocalGlassBackdrop = staticCompositionLocalOf<GlassBackdrop?> { null }

/** Real backdrop blur needs RenderEffect (Android 12). Below that glass is a translucent tint. */
val glassBlurSupported: Boolean get() = Build.VERSION.SDK_INT >= 31

/** Provides a [GlassBackdrop] to [content]. [enabled] = false turns backdrop blur off (reduced-transparency fallback). */
@Composable
fun GlassBackdropHost(enabled: Boolean = true, content: @Composable () -> Unit) {
    val state = rememberHazeState()
    val backdrop = remember(state) { GlassBackdrop(state) }
    CompositionLocalProvider(LocalGlassBackdrop provides if (enabled) backdrop else null, content = content)
}

/**
 * Marks this content (a screen's scrolling list / note body) as what glass controls blur.
 * Put it on a SIBLING of the glass controls, never on a common ancestor: `Box { LazyColumn(Modifier.glassSource()); GlassIconButton(..) }`.
 * No-op when no [GlassBackdropHost] is above.
 */
fun Modifier.glassSource(): Modifier = composed {
    val backdrop = LocalGlassBackdrop.current ?: return@composed this
    DisposableEffect(backdrop) {
        backdrop.sourceCount++
        onDispose { backdrop.sourceCount-- }
    }
    hazeSource(backdrop.hazeState)
}

/**
 * iOS "scroll edge effect": content fades out towards the top / bottom edge instead of meeting a hard bar line.
 * Apply to the scrolling container; [top] / [bottom] are the fade lengths (usually the height of the floating controls + insets).
 */
fun Modifier.scrollEdgeFade(top: Dp = 0.dp, bottom: Dp = 0.dp): Modifier =
    if (top <= 0.dp && bottom <= 0.dp) this
    else graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }.drawWithContent {
        drawContent()
        val t = top.toPx().coerceAtMost(size.height / 2)
        val b = bottom.toPx().coerceAtMost(size.height / 2)
        if (t > 0f) drawRect(
            Brush.verticalGradient(0f to Color.Transparent, 0.35f to Color.Black.copy(alpha = 0.25f), 1f to Color.Black, startY = 0f, endY = t),
            size = size.copy(height = t), blendMode = BlendMode.DstIn,
        )
        if (b > 0f) drawRect(
            Brush.verticalGradient(0f to Color.Black, 0.65f to Color.Black.copy(alpha = 0.25f), 1f to Color.Transparent, startY = size.height - b, endY = size.height),
            topLeft = androidx.compose.ui.geometry.Offset(0f, size.height - b), size = size.copy(height = b), blendMode = BlendMode.DstIn,
        )
    }

/**
 * Soft drop shadow drawn only OUTSIDE [shape]. (An elevation shadow under translucent glass shows through it as a grey
 * smudge, so the interior is clipped out.)
 */
internal fun Modifier.glassShadow(shape: Shape, dark: Boolean): Modifier =
    if (Build.VERSION.SDK_INT < 28) this // BlurMaskFilter on paths is not reliable on hardware canvases before P
    else drawWithCache {
        val path = Path().apply { addOutline(shape.createOutline(size, layoutDirection, this@drawWithCache)) }
        val blur = 14.dp.toPx()
        val dy = 5.dp.toPx()
        val paint = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG).apply {
            color = (if (dark) Color(0x73000000) else Color(0x29000000)).toArgb()
            maskFilter = android.graphics.BlurMaskFilter(blur, android.graphics.BlurMaskFilter.Blur.NORMAL)
        }
        val androidPath = path.asAndroidPath()
        onDrawBehind {
            clipPath(path, ClipOp.Difference) {
                drawIntoCanvas {
                    val nc = it.nativeCanvas
                    nc.save(); nc.translate(0f, dy); nc.drawPath(androidPath, paint); nc.restore()
                }
            }
        }
    }

/** How heavy the glass material is. */
internal enum class GlassWeight { REGULAR, THICK }

/** Tracks finger-down on a glass surface without consuming anything (children keep their own click handling). */
internal fun Modifier.glassPressTracker(enabled: Boolean, onPressed: (Boolean) -> Unit): Modifier =
    if (!enabled) this else pointerInput(Unit) {
        awaitEachGesture {
            awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
            onPressed(true)
            try { waitForUpOrCancellation(PointerEventPass.Initial) } finally { onPressed(false) }
        }
    }

/**
 * The single implementation behind every glass surface: soft shadow, backdrop blur (or tint), sheen, specular rim,
 * inner hairline and the press response (slight scale-up + brighten, spring).
 */
@Composable
internal fun GlassBody(
    modifier: Modifier,
    shape: Shape,
    tint: Color?,
    weight: GlassWeight = GlassWeight.REGULAR,
    pressable: Boolean = true,
    shadow: Boolean = true,
    contentAlignment: Alignment = Alignment.Center,
    content: @Composable () -> Unit,
) {
    val c = OrangeTheme.colors
    val backdrop = LocalGlassBackdrop.current
    val blur = backdrop != null && backdrop.hasSource && glassBlurSupported
    val filled = tint != null && tint.alpha > 0.9f

    var pressed by remember { mutableStateOf(false) }
    var size by remember { mutableStateOf(IntSize.Zero) }
    val press: State<Float> = animateFloatAsState(
        if (pressed && pressable) 1f else 0f,
        spring(dampingRatio = 0.55f, stiffness = Spring.StiffnessMedium), label = "glassPress",
    )
    val growPx = with(LocalDensity.current) { 5.dp.toPx() }
    val maxScaledPx = with(LocalDensity.current) { 132.dp.toPx() }

    // Material colours. With a real blur underneath the tint can be much lighter than the flat fallback.
    val fallback = tint ?: if (weight == GlassWeight.THICK) (if (c.isDark) Color(0xF2262628) else Color(0xF2F7F7FA)) else c.glassTint
    val blurTint = when {
        tint != null -> tint.copy(alpha = tint.alpha * if (filled) 0.86f else 1f)
        weight == GlassWeight.THICK -> if (c.isDark) Color(0xB8202022) else Color(0xC7F7F7FA)
        c.isDark -> Color(0x80242426)
        else -> Color(0x8CFFFFFF)
    }
    val rimTop = if (c.isDark) 0.34f else if (filled) 0.55f else 0.95f
    val rimMid = if (c.isDark) 0.07f else 0.22f
    val rimBottom = if (c.isDark) 0.13f else 0.5f
    val sheenTop = if (c.isDark) 0.07f else if (filled) 0.16f else 0.32f
    val pressGlow = if (c.isDark) 0.16f else if (filled) 0.2f else 0.35f

    val material = if (blur) {
        val style = remember(blurTint, fallback, weight) {
            HazeBlurStyle {
                blurRadius(if (weight == GlassWeight.THICK) 30.dp else 22.dp)
                noiseFactor(0f)
                colorEffects(listOf(HazeColorEffect.tint(blurTint)))
                fallbackColorEffect(HazeColorEffect.tint(fallback))
            }
        }
        Modifier.hazeBlur(HazeInput.Sources(backdrop!!.hazeState), style)
    } else Modifier.background(fallback)

    Box(
        modifier
            .onSizeChanged { size = it }
            .graphicsLayer {
                val maxDim = maxOf(size.width, size.height).toFloat()
                // Buttons and capsules swell by a few dp; big panels (menus, sheets) stay put.
                val grow = if (maxDim <= 0f || minOf(size.width, size.height) > maxScaledPx) 0f else (growPx / maxDim).coerceAtMost(0.12f)
                val s = 1f + grow * press.value
                scaleX = s; scaleY = s
            }
            .then(if (shadow) Modifier.glassShadow(shape, c.isDark) else Modifier)
            .clip(shape)
            .then(material)
            .drawBehind {
                // Sheen: light pooling at the top of the lens, fading out by the middle.
                drawRect(Brush.verticalGradient(0f to Color.White.copy(alpha = sheenTop), 0.55f to Color.Transparent))
                val p = press.value
                if (p > 0.001f) drawRect(Color.White.copy(alpha = (pressGlow * p).coerceIn(0f, 1f)))
            }
            // Inner hairline that separates glass from a same-coloured background (light mode only needs the dark one).
            .border(0.5.dp, if (c.isDark) Color(0x14FFFFFF) else Color(0x0F000000), shape)
            // Specular rim: bright along the top edge, almost gone at the sides, a faint bounce at the bottom.
            .border(
                1.dp,
                Brush.verticalGradient(0f to Color.White.copy(alpha = rimTop), 0.4f to Color.White.copy(alpha = rimMid), 1f to Color.White.copy(alpha = rimBottom)),
                shape,
            )
            .glassPressTracker(pressable) { pressed = it },
        contentAlignment = contentAlignment,
    ) { content() }
}
