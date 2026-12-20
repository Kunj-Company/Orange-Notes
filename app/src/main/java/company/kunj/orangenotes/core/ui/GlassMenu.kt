package company.kunj.orangenotes.core.ui

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.SizeTransform
import androidx.compose.animation.core.MutableTransitionState
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.rememberTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.ChevronLeft
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntRect
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Popup
import androidx.compose.ui.window.PopupPositionProvider
import androidx.compose.ui.window.PopupProperties

/** One entry of a [GlassMenu]. */
@Immutable
sealed interface GlassMenuEntry

/**
 * A menu row: label on the left, glyph on the right (iOS pull-down menu).
 * [destructive] rows are red. [checked] shows a leading checkmark (for pickers like Sort By).
 * Non-empty [children] make the row open a submenu instead of calling [onClick].
 */
@Immutable
data class GlassMenuItem(
    val label: String,
    val icon: ImageVector? = null,
    val destructive: Boolean = false,
    val enabled: Boolean = true,
    val checked: Boolean = false,
    val subtitle: String? = null,
    val children: List<GlassMenuEntry> = emptyList(),
    val onClick: () -> Unit = {},
) : GlassMenuEntry

/** Thick divider between groups of rows (iOS menu sections). Rows inside a group get hairline separators automatically. */
data object GlassMenuDivider : GlassMenuEntry

/** Small grey caption row heading a group (e.g. "Sort By"). */
@Immutable
data class GlassMenuHeader(val title: String) : GlassMenuEntry

/**
 * iOS-style pull-down / context menu: a rounded glass panel that grows out of its anchor and shrinks back into it.
 * Use it like DropdownMenu — place it inside the same Box as the button that opens it:
 * ```
 * Box { GlassIconButton(Icons.Rounded.MoreHoriz, "More", { open = true }); GlassMenu(open, { open = false }, items) }
 * ```
 * The panel is placed under the anchor (above when there is no room), aligned to the anchor's nearer screen edge.
 */
@Composable
fun GlassMenu(
    expanded: Boolean,
    onDismiss: () -> Unit,
    items: List<GlassMenuEntry>,
    modifier: Modifier = Modifier,
    width: Dp = 250.dp,
) {
    val visibility = remember { MutableTransitionState(false) }
    visibility.targetState = expanded
    if (!visibility.currentState && !visibility.targetState) return

    val density = LocalDensity.current
    val insets = WindowInsets.safeDrawing.asPaddingValues()
    val ld = LocalLayoutDirection.current
    var origin by remember { mutableStateOf(TransformOrigin(1f, 0f)) }
    val provider = remember(density, insets, ld) {
        with(density) {
            GlassMenuPositionProvider(
                gap = 8.dp.roundToPx(), marginH = 16.dp.roundToPx(),
                marginTop = maxOf(insets.calculateTopPadding().roundToPx() + 8.dp.roundToPx(), MenuShadowPad.roundToPx()),
                marginBottom = maxOf(insets.calculateBottomPadding().roundToPx() + 8.dp.roundToPx(), MenuShadowPad.roundToPx()),
                pad = MenuShadowPad.roundToPx(),
            ) { origin = it }
        }
    }

    Popup(popupPositionProvider = provider, onDismissRequest = onDismiss, properties = PopupProperties(focusable = true)) {
        val transition = rememberTransition(visibility, "glassMenu")
        val scale by transition.animateFloat({ if (targetState) spring(0.74f, Spring.StiffnessMediumLow) else tween(160) }, "scale") { if (it) 1f else 0.2f }
        val alpha by transition.animateFloat({ if (targetState) tween(120) else tween(160) }, "alpha") { if (it) 1f else 0f }
        // MenuShadowPad of extra room so the shadow and the spring overshoot are not clipped by the popup window.
        Box(Modifier.padding(MenuShadowPad).graphicsLayer {
            scaleX = scale; scaleY = scale; this.alpha = alpha.coerceIn(0f, 1f); transformOrigin = origin
        }) {
            GlassMenuPanel(items, onDismiss, modifier.width(width))
        }
    }
}

/** The menu panel on its own (no popup) — for hosting a menu inside a context-menu preview or a sheet. */
@Composable
fun GlassMenuPanel(items: List<GlassMenuEntry>, onDismiss: () -> Unit, modifier: Modifier = Modifier) {
    // Submenu navigation: the panel swaps its rows for the children, with a back row on top.
    var path by remember { mutableStateOf(listOf<GlassMenuItem>()) }
    LaunchedEffect(items) { path = emptyList() }
    GlassBody(modifier, RoundedCornerShape(24.dp), tint = null, weight = GlassWeight.THICK, pressable = false, contentAlignment = Alignment.TopStart) {
        AnimatedContent(
            targetState = path,
            transitionSpec = { (fadeIn(tween(160, delayMillis = 60)) togetherWith fadeOut(tween(100))) using SizeTransform(clip = false) },
            label = "glassSubmenu",
        ) { stack ->
            val entries = stack.lastOrNull()?.children ?: items
            Column(Modifier.heightIn(max = 520.dp).verticalScroll(rememberScrollState()).padding(vertical = 6.dp)) {
                if (stack.isNotEmpty()) {
                    GlassMenuBackRow(stack.last().label) { path = stack.dropLast(1) }
                    GlassMenuThickDivider()
                }
                entries.forEachIndexed { i, e ->
                    when (e) {
                        is GlassMenuItem -> {
                            GlassMenuRow(e) {
                                if (e.children.isNotEmpty()) path = stack + e
                                else { onDismiss(); e.onClick() }
                            }
                            if (entries.getOrNull(i + 1) is GlassMenuItem) RowSeparator(16.dp)
                        }
                        GlassMenuDivider -> GlassMenuThickDivider()
                        is GlassMenuHeader -> Text(
                            e.title, style = OrangeType.footnote, color = OrangeTheme.colors.secondaryLabel,
                            modifier = Modifier.padding(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 4.dp),
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun GlassMenuRow(item: GlassMenuItem, onClick: () -> Unit) {
    val c = OrangeTheme.colors
    val color = (if (item.destructive) c.red else c.label).copy(alpha = if (item.enabled) 1f else 0.35f)
    Row(
        Modifier.fillMaxWidth().heightIn(min = 44.dp).clickable(enabled = item.enabled, role = Role.Button, onClick = onClick).padding(horizontal = 16.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (item.checked) {
            Icon(Icons.Rounded.Check, "Selected", tint = color, modifier = Modifier.size(18.dp))
            Spacer(Modifier.width(8.dp))
        }
        Column(Modifier.weight(1f)) {
            Text(item.label, style = OrangeType.body, color = color, maxLines = 1, overflow = TextOverflow.Ellipsis)
            if (item.subtitle != null) Text(item.subtitle, style = OrangeType.footnote, color = c.secondaryLabel, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        when {
            item.children.isNotEmpty() -> Icon(Icons.Rounded.ChevronRight, null, tint = c.secondaryLabel, modifier = Modifier.size(20.dp))
            item.icon != null -> Icon(item.icon, null, tint = color, modifier = Modifier.padding(start = 12.dp).size(21.dp))
        }
    }
}

@Composable
private fun GlassMenuBackRow(title: String, onBack: () -> Unit) {
    val c = OrangeTheme.colors
    Row(Modifier.fillMaxWidth().height(44.dp).clickable(role = Role.Button, onClick = onBack).padding(horizontal = 10.dp), verticalAlignment = Alignment.CenterVertically) {
        Icon(Icons.Rounded.ChevronLeft, "Back", tint = c.secondaryLabel, modifier = Modifier.size(22.dp))
        Text(title, style = OrangeType.headline, color = c.label, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(start = 4.dp))
    }
}

@Composable
private fun GlassMenuThickDivider() {
    Box(Modifier.fillMaxWidth().padding(vertical = 6.dp).height(1.dp).background(OrangeTheme.colors.separator.copy(alpha = OrangeTheme.colors.separator.alpha * 0.9f)))
}

private val MenuShadowPad = 16.dp

/** Pure placement maths for [GlassMenu] (unit-testable). */
internal class GlassMenuPositionProvider(
    private val gap: Int,
    private val marginH: Int,
    private val marginTop: Int,
    private val marginBottom: Int,
    /** Transparent padding around the panel inside the popup (room for the shadow); positions are computed for the panel. */
    private val pad: Int = 0,
    private val onOrigin: (TransformOrigin) -> Unit = {},
) : PopupPositionProvider {
    override fun calculatePosition(anchorBounds: IntRect, windowSize: IntSize, layoutDirection: LayoutDirection, popupContentSize: IntSize): IntOffset {
        val w = popupContentSize.width - 2 * pad
        val h = popupContentSize.height - 2 * pad
        val anchorCx = (anchorBounds.left + anchorBounds.right) / 2
        val anchorCy = (anchorBounds.top + anchorBounds.bottom) / 2
        // Hug the screen edge the anchor is nearer to.
        val rawX = if (anchorCx > windowSize.width / 2) anchorBounds.right - w else anchorBounds.left
        val x = rawX.coerceIn(marginH, maxOf(marginH, windowSize.width - w - marginH))
        val below = anchorBounds.bottom + gap
        val above = anchorBounds.top - gap - h
        val maxY = maxOf(marginTop, windowSize.height - marginBottom - h)
        val y = when {
            below + h <= windowSize.height - marginBottom -> below
            above >= marginTop -> above
            else -> if (anchorCy < windowSize.height / 2) below.coerceAtMost(maxY) else above.coerceAtLeast(marginTop)
        }
        val ox = if (w <= 0) 0.5f else ((anchorCx - x).toFloat() / w).coerceIn(0f, 1f)
        val oy = if (y >= anchorCy) 0f else if (y + h <= anchorCy) 1f else if (h <= 0) 0.5f else ((anchorCy - y).toFloat() / h).coerceIn(0f, 1f)
        onOrigin(TransformOrigin(ox, oy))
        return IntOffset(x - pad, y - pad)
    }
}
