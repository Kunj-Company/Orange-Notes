package company.kunj.orangenotes.features.noteslist.ui

import androidx.compose.animation.animateContentSize
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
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
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import company.kunj.orangenotes.core.ui.OrangeTheme
import company.kunj.orangenotes.core.ui.OrangeType
import kotlin.math.roundToInt

sealed interface MenuEntry

/**
 * One menu row. [checked] non-null draws a leading checkmark column (iOS pick-one menus); [value] is a secondary
 * trailing label; [submenu] replaces the menu's content in place when tapped.
 */
data class MenuAction(
    val label: String,
    val icon: ImageVector? = null,
    val destructive: Boolean = false,
    val checked: Boolean? = null,
    val enabled: Boolean = true,
    val value: String? = null,
    val submenu: List<MenuEntry>? = null,
    val onClick: () -> Unit = {},
) : MenuEntry

/** Thick divider between groups of actions. */
data object MenuSeparator : MenuEntry

/**
 * @param anchor bounds (window coordinates) of the control the menu grows out of; null = centred context menu.
 * @param preview the lifted row shown above a context menu.
 */
class MenuSpec(
    val items: List<MenuEntry>,
    val anchor: Rect? = null,
    val title: String? = null,
    val preview: (@Composable () -> Unit)? = null,
)

/** Remembers a control's window bounds to anchor a menu to: `Modifier.menuAnchor(holder)` then `holder.value`. */
class AnchorHolder { var value: Rect? = null }

@Composable fun rememberAnchor(): AnchorHolder = remember { AnchorHolder() }

fun Modifier.menuAnchor(holder: AnchorHolder): Modifier = onGloballyPositioned { holder.value = it.boundsInWindow() }

/** iOS-style pull-down / context menu. Show by passing a non-null [spec]; it animates out when it becomes null. */
@Composable
fun IosMenu(spec: MenuSpec?, onDismiss: () -> Unit) {
    val shown = rememberLast(spec)
    AnimatedOverlay(visible = spec != null, onBack = onDismiss) { progress ->
        val s = shown ?: return@AnimatedOverlay
        val host = LocalOverlayHost.current
        Scrim(progress, if (s.preview != null) 0.38f else 0.14f, onDismiss)
        val anchor = s.anchor?.let { a -> host?.origin?.let { o -> a.translate(-o.x, -o.y) } ?: a }
        if (anchor == null) {
            Column(
                Modifier.fillMaxSize().windowInsetsPadding(WindowInsets.safeDrawing).padding(16.dp)
                    .pointerInput(Unit) { detectTapGestures { onDismiss() } },
                verticalArrangement = Arrangement.Center,
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                s.preview?.let { p ->
                    Box(
                        Modifier.graphicsLayer { val v = progress(); alpha = v.coerceIn(0f, 1f); scaleX = 0.94f + 0.06f * v; scaleY = scaleX }
                            .pointerInput(Unit) { detectTapGestures { } }
                    ) { p() }
                    Spacer(Modifier.height(12.dp))
                }
                MenuCard(s, progress, TransformOrigin(0.5f, 0f), onDismiss)
            }
        } else {
            val density = LocalDensity.current
            val safeTop = WindowInsets.safeDrawing.getTop(density)
            val safeBottom = WindowInsets.safeDrawing.getBottom(density)
            // Grow out of the anchor: pivot at the corner nearest to it.
            val screenWidth = with(density) { LocalConfiguration.current.screenWidthDp.dp.toPx() }
            val pivotX = if (anchor.center.x > screenWidth / 2f) 1f else 0f
            Layout(content = { MenuCard(s, progress, TransformOrigin(pivotX, 0f), onDismiss) }, modifier = Modifier.fillMaxSize()) { measurables, constraints ->
                val p = measurables.first().measure(constraints.copy(minWidth = 0, minHeight = 0))
                val margin = 12.dp.roundToPx()
                val gap = 8.dp.roundToPx()
                val maxX = (constraints.maxWidth - p.width - margin).coerceAtLeast(margin)
                val x = (if (pivotX == 1f) anchor.right - p.width else anchor.left).roundToInt().coerceIn(margin, maxX)
                val minY = safeTop + margin
                val maxY = (constraints.maxHeight - safeBottom - margin - p.height).coerceAtLeast(minY)
                val below = anchor.bottom.roundToInt() + gap
                val above = anchor.top.roundToInt() - gap - p.height
                val y = (if (below <= maxY || above < minY) below else above).coerceIn(minY, maxY)
                layout(constraints.maxWidth, constraints.maxHeight) { p.place(x, y) }
            }
        }
    }
}

@Composable
private fun MenuCard(spec: MenuSpec, progress: () -> Float, origin: TransformOrigin, onDismiss: () -> Unit) {
    val c = OrangeTheme.colors
    var sub by remember(spec) { mutableStateOf<MenuAction?>(null) }
    val shape = RoundedCornerShape(22.dp)
    val bg = if (c.isDark) Color(0xFF2C2C2E) else Color(0xFFFDFDFD)
    Column(
        Modifier
            .graphicsLayer {
                val v = progress()
                alpha = (v * 1.4f).coerceIn(0f, 1f)
                scaleX = 0.55f + 0.45f * v; scaleY = scaleX
                transformOrigin = origin
            }
            .width(262.dp)
            .shadow(28.dp, shape, clip = false, ambientColor = Color(0x40000000), spotColor = Color(0x40000000))
            .clip(shape)
            .background(bg)
            .pointerInput(Unit) { detectTapGestures { } }
            .animateContentSize()
            .heightIn(max = 520.dp)
            .verticalScroll(rememberScrollState())
    ) {
        val current = sub
        if (current == null) {
            spec.title?.let { MenuTitle(it) }
            MenuItems(spec.items, onOpenSub = { sub = it }, onDismiss = onDismiss)
        } else {
            Row(
                Modifier.fillMaxWidth().clickable { sub = null }.heightIn(min = 46.dp).padding(horizontal = 14.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(Icons.Rounded.ChevronLeft, "Back", tint = c.label, modifier = Modifier.size(22.dp))
                Spacer(Modifier.width(8.dp))
                Text(current.label, style = OrangeType.headline, color = c.label)
            }
            Box(Modifier.fillMaxWidth().height(8.dp).background(c.separator.copy(alpha = 0.18f)))
            MenuItems(current.submenu.orEmpty(), onOpenSub = { sub = it }, onDismiss = onDismiss)
        }
    }
}

@Composable
private fun MenuTitle(text: String) {
    val c = OrangeTheme.colors
    Text(
        text, style = OrangeType.footnote, color = c.secondaryLabel, maxLines = 2, overflow = TextOverflow.Ellipsis,
        modifier = Modifier.fillMaxWidth().padding(horizontal = 18.dp, vertical = 10.dp),
    )
    Box(Modifier.fillMaxWidth().height(0.5.dp).background(c.separator))
}

@Composable
private fun MenuItems(items: List<MenuEntry>, onOpenSub: (MenuAction) -> Unit, onDismiss: () -> Unit) {
    val c = OrangeTheme.colors
    val hasLeading = items.any { it is MenuAction && (it.icon != null || it.checked != null) }
    items.forEachIndexed { i, e ->
        when (e) {
            MenuSeparator -> Box(Modifier.fillMaxWidth().height(8.dp).background(c.separator.copy(alpha = 0.18f)))
            is MenuAction -> {
                val tint = (if (e.destructive) c.red else c.label).copy(alpha = if (e.enabled) 1f else 0.35f)
                Row(
                    Modifier.fillMaxWidth()
                        .clickable(enabled = e.enabled) { if (e.submenu != null) onOpenSub(e) else { onDismiss(); e.onClick() } }
                        .heightIn(min = 46.dp).padding(horizontal = 16.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    if (hasLeading) {
                        Box(Modifier.width(30.dp), contentAlignment = Alignment.CenterStart) {
                            when {
                                e.checked == true -> Icon(Icons.Rounded.Check, "Selected", tint = tint, modifier = Modifier.size(20.dp))
                                e.checked == null && e.icon != null -> Icon(e.icon, null, tint = tint, modifier = Modifier.size(21.dp))
                            }
                        }
                    }
                    Text(e.label, style = OrangeType.body, color = tint, maxLines = 2, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
                    e.value?.let { Text(it, style = OrangeType.subheadline, color = c.secondaryLabel, maxLines = 1, modifier = Modifier.padding(start = 8.dp)) }
                    if (e.checked != null && e.icon != null) Icon(e.icon, null, tint = tint, modifier = Modifier.padding(start = 8.dp).size(20.dp))
                    if (e.submenu != null) Icon(Icons.Rounded.ChevronRight, null, tint = c.secondaryLabel, modifier = Modifier.padding(start = 4.dp).size(20.dp))
                }
                val next = items.getOrNull(i + 1)
                if (next is MenuAction) Box(Modifier.fillMaxWidth().padding(start = if (hasLeading) 46.dp else 16.dp).height(0.5.dp).background(c.separator))
            }
        }
    }
}
