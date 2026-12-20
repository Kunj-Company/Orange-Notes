package company.kunj.orangenotes.core.ui

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.draggable
import androidx.compose.foundation.gestures.rememberDraggableState
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.lerp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.compose.ui.window.DialogWindowProvider
import kotlinx.coroutines.launch

/** Resting heights of a [GlassSheet] (iOS sheet detents). */
sealed interface GlassSheetDetent {
    /** As tall as its content (never taller than the screen). Use on its own: `listOf(Content)`. */
    data object Content : GlassSheetDetent
    /** Half of the screen. */
    data object Medium : GlassSheetDetent
    /** Almost the whole screen; the sheet loses its side insets and becomes opaque, like an expanded iOS sheet. */
    data object Large : GlassSheetDetent
    /** A custom share (0..1) of the usable screen height. */
    data class Fraction(val fraction: Float) : GlassSheetDetent
}

internal fun GlassSheetDetent.fractionOrNull(): Float? = when (this) {
    GlassSheetDetent.Content -> null
    GlassSheetDetent.Medium -> 0.5f
    GlassSheetDetent.Large -> 1f
    is GlassSheetDetent.Fraction -> fraction.coerceIn(0.1f, 1f)
}

/** Which detent a sheet released at [current] (fraction of height) with [velocity] (fractions/second, + = growing) settles on; null = dismiss. */
internal fun settleSheetDetent(detents: List<Float>, current: Float, velocity: Float): Float? {
    val sorted = detents.sorted()
    if (sorted.isEmpty()) return null
    val projected = current + velocity * 0.18f
    if (projected < sorted.first() * 0.6f) return null
    return sorted.minBy { kotlin.math.abs(it - projected) }
}

/**
 * iOS 26-style bottom sheet: floats inset from the screen edges with a large corner radius and a drag handle, on a dimmed
 * backdrop. Drag between [detents]; drag down past the lowest one (or tap outside / press back) to dismiss.
 *
 * `GlassSheet(visible = show, onDismiss = { show = false }, detents = listOf(GlassSheetDetent.Medium, GlassSheetDetent.Large)) { ... }`
 *
 * Content is a Column; system-bar and keyboard insets are already applied.
 */
@Composable
fun GlassSheet(
    visible: Boolean,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier,
    detents: List<GlassSheetDetent> = listOf(GlassSheetDetent.Content),
    showDragHandle: Boolean = true,
    dismissOnOutsideTap: Boolean = true,
    content: @Composable ColumnScope.() -> Unit,
) {
    var render by remember { mutableStateOf(false) }
    // 0 = fully shown, 1 = fully off-screen.
    val hidden = remember { Animatable(1f) }
    LaunchedEffect(visible) {
        if (visible) { render = true; hidden.animateTo(0f, spring(dampingRatio = 0.86f, stiffness = Spring.StiffnessMediumLow)) }
        else if (render) { hidden.animateTo(1f, tween(220)); render = false }
    }
    if (!render) return

    val dismiss by rememberUpdatedState(onDismiss)
    Dialog(onDismissRequest = { dismiss() }, properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false)) {
        val window = (LocalView.current.parent as? DialogWindowProvider)?.window
        SideEffect { window?.setDimAmount(0f) }
        val c = OrangeTheme.colors
        val scope = rememberCoroutineScope()
        val fractions = remember(detents) { detents.mapNotNull { it.fractionOrNull() }.sorted() }
        val wrap = fractions.isEmpty()
        val density = LocalDensity.current
        val bars = WindowInsets.statusBars.union(WindowInsets.navigationBars).asPaddingValues()
        val imeBottom = WindowInsets.ime.asPaddingValues().calculateBottomPadding()

        BoxWithConstraints(Modifier.fillMaxSize()) {
            val topGap = bars.calculateTopPadding() + 10.dp
            val usable = (maxHeight - topGap).coerceAtLeast(120.dp)
            val usablePx = with(density) { usable.toPx() }
            // Current height as a fraction of the usable height (fraction detents only).
            val height = remember(fractions) { Animatable(fractions.firstOrNull() ?: 0f) }
            var panelPx by remember { mutableFloatStateOf(usablePx) }
            // Extra downward drag below the lowest detent, in px.
            val pull = remember { Animatable(0f) }

            fun release(velocityPx: Float) {
                scope.launch {
                    val shownPx = (if (wrap) panelPx else height.value * usablePx) - pull.value
                    val base = if (wrap) panelPx else usablePx
                    val target = settleSheetDetent(if (wrap) listOf(1f) else fractions, shownPx / base, -velocityPx / base)
                    if (target == null) dismiss()
                    else {
                        launch { pull.animateTo(0f, spring(dampingRatio = 0.8f, stiffness = Spring.StiffnessMediumLow)) }
                        if (!wrap) height.animateTo(target, spring(dampingRatio = 0.8f, stiffness = Spring.StiffnessMediumLow))
                    }
                }
            }
            val drag = rememberDraggableState { dy ->
                scope.launch {
                    if (!wrap && (dy < 0 && pull.value <= 0f || dy > 0 && height.value > fractions.first())) {
                        height.snapTo((height.value - dy / usablePx).coerceIn(fractions.first(), fractions.last()))
                    } else {
                        // Rubber-band upwards, free downwards.
                        pull.snapTo((pull.value + dy).coerceAtLeast(if (wrap) -24f else 0f))
                    }
                }
            }

            val shownFraction = if (wrap) 0f else height.value
            // Approaching the Large detent the sheet docks: no side insets, square-ish bottom, opaque.
            val dock = ((shownFraction - 0.8f) / 0.2f).coerceIn(0f, 1f)
            val inset = lerp(8.dp, 0.dp, dock)
            val bottomRadius = lerp(34.dp, 0.dp, dock)
            val navBottom = bars.calculateBottomPadding()
            val bottomGap = if (dock > 0f) 0.dp else if (imeBottom > 0.dp) imeBottom + 8.dp else maxOf(navBottom, 8.dp)

            Box(
                Modifier.fillMaxSize()
                    .background(Color.Black.copy(alpha = (if (c.isDark) 0.5f else 0.28f) * (1f - hidden.value).coerceIn(0f, 1f)))
                    .clickable(remember { MutableInteractionSource() }, indication = null, enabled = dismissOnOutsideTap) { dismiss() },
            )
            GlassBody(
                modifier
                    .align(Alignment.BottomCenter)
                    .padding(start = inset, end = inset, bottom = bottomGap)
                    .fillMaxWidth()
                    .then(if (wrap) Modifier else Modifier.height(usable * shownFraction - bottomGap))
                    .onSizeChanged { panelPx = it.height.toFloat() }
                    .graphicsLayer { translationY = hidden.value * (panelPx + 200f) + pull.value }
                    .draggable(drag, Orientation.Vertical, onDragStopped = { v -> release(v) })
                    // Swallow taps so they do not fall through to the scrim.
                    .clickable(remember { MutableInteractionSource() }, indication = null) {},
                shape = RoundedCornerShape(topStart = 34.dp, topEnd = 34.dp, bottomStart = bottomRadius, bottomEnd = bottomRadius),
                tint = if (dock >= 1f) c.groupedBackground else null,
                weight = GlassWeight.THICK, pressable = false, contentAlignment = Alignment.TopCenter,
            ) {
                Column(
                    Modifier.fillMaxWidth().then(if (wrap) Modifier else Modifier.fillMaxHeight()).padding(bottom = if (dock > 0f) maxOf(navBottom, imeBottom) else 0.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    if (showDragHandle) Box(
                        Modifier.padding(top = 6.dp, bottom = 6.dp).width(36.dp).height(5.dp)
                            .background(c.gray3, RoundedCornerShape(50)).semantics { contentDescription = "Drag handle" },
                    )
                    Column(if (wrap) Modifier.fillMaxWidth() else Modifier.fillMaxWidth().weight(1f), content = content)
                }
            }
        }
    }
}
