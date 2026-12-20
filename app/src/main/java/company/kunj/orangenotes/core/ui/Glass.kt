package company.kunj.orangenotes.core.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/**
 * Shared "Liquid Glass" kit. Every floating control in the app (top-bar buttons, bottom search pill, compose button,
 * editor toolbar, menus) must be built from these so the glass look can be upgraded in one place.
 * Signatures here are a stable contract; only the bodies change.
 */

/** A floating glass surface: translucent tint, hairline highlight stroke, soft shadow. */
@Composable
fun GlassSurface(
    modifier: Modifier = Modifier,
    shape: Shape = CircleShape,
    tint: Color? = null,
    content: @Composable () -> Unit,
) {
    val c = OrangeTheme.colors
    Box(
        modifier
            .shadow(if (c.isDark) 0.dp else 10.dp, shape, clip = false, ambientColor = Color(0x22000000), spotColor = Color(0x22000000))
            .clip(shape)
            .background(tint ?: c.glassTint)
            .border(0.7.dp, c.glassStroke, shape),
        contentAlignment = Alignment.Center,
    ) { content() }
}

/** 44dp circular glass button with a single glyph. [filled] = accent-tinted primary action (e.g. Done checkmark). */
@Composable
fun GlassIconButton(
    icon: ImageVector,
    contentDescription: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    filled: Boolean = false,
    enabled: Boolean = true,
    size: Dp = 44.dp,
    iconTint: Color? = null,
) {
    val c = OrangeTheme.colors
    GlassSurface(modifier.size(size), CircleShape, tint = if (filled) c.accent else null) {
        Box(
            Modifier.size(size).clickable(remember { MutableInteractionSource() }, indication = null, enabled = enabled, onClick = onClick),
            contentAlignment = Alignment.Center,
        ) {
            Icon(icon, contentDescription, tint = (iconTint ?: if (filled) c.onAccent else c.label).copy(alpha = if (enabled) 1f else 0.35f), modifier = Modifier.size(22.dp))
        }
    }
}

/** Capsule that groups several related glass buttons (use [GlassCapsuleItem] inside). */
@Composable
fun GlassCapsule(modifier: Modifier = Modifier, height: Dp = 44.dp, content: @Composable RowScope.() -> Unit) {
    GlassSurface(modifier.height(height), RoundedCornerShape(50)) {
        Row(Modifier.padding(horizontal = 6.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(2.dp), content = content)
    }
}

@Composable
fun GlassCapsuleItem(icon: ImageVector, contentDescription: String, onClick: () -> Unit, enabled: Boolean = true, tint: Color? = null) {
    val c = OrangeTheme.colors
    Box(Modifier.size(40.dp).clip(CircleShape).clickable(enabled = enabled, onClick = onClick), contentAlignment = Alignment.Center) {
        Icon(icon, contentDescription, tint = (tint ?: c.label).copy(alpha = if (enabled) 1f else 0.35f), modifier = Modifier.size(22.dp))
    }
}

/** iOS inset-grouped card: rounded container; put [GroupedRow]s separated by [RowSeparator] inside. */
@Composable
fun GroupedCard(modifier: Modifier = Modifier, content: @Composable ColumnScope.() -> Unit) {
    Column(modifier.fillMaxWidth().clip(RoundedCornerShape(24.dp)).background(OrangeTheme.colors.card), content = content)
}

@Composable
fun RowSeparator(startInset: Dp = 16.dp) {
    Box(Modifier.fillMaxWidth().padding(start = startInset).height(0.5.dp).background(OrangeTheme.colors.separator))
}

/** Bold section header above a grouped card (e.g. "Pinned", "Today", "Tags"). */
@Composable
fun SectionHeader(text: String, modifier: Modifier = Modifier) {
    Text(text, style = OrangeType.title3, color = OrangeTheme.colors.label, modifier = modifier.padding(start = 16.dp, top = 20.dp, bottom = 8.dp))
}
