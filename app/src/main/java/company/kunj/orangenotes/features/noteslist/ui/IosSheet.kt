package company.kunj.orangenotes.features.noteslist.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import company.kunj.orangenotes.core.ui.GlassIconButton
import company.kunj.orangenotes.core.ui.OrangeTheme
import company.kunj.orangenotes.core.ui.OrangeType

/**
 * iOS sheet: slides up from the bottom, large top corners, glass close (X) at top-left, title centred and an optional
 * accent checkmark (Done) at top-right. [fullHeight] = false hugs its content (half-sheet style).
 */
@Composable
fun IosSheet(
    visible: Boolean,
    onDismiss: () -> Unit,
    title: String,
    onDone: (() -> Unit)? = null,
    doneEnabled: Boolean = true,
    doneIcon: ImageVector = Icons.Rounded.Check,
    fullHeight: Boolean = true,
    scrollable: Boolean = true,
    content: @Composable ColumnScope.() -> Unit,
) {
    AnimatedOverlay(visible = visible, onBack = onDismiss) { progress ->
        val c = OrangeTheme.colors
        Scrim(progress, 0.3f, onDismiss)
        Box(Modifier.fillMaxSize().windowInsetsPadding(WindowInsets.statusBars).padding(top = 10.dp), contentAlignment = Alignment.BottomCenter) {
            val shape = RoundedCornerShape(topStart = 34.dp, topEnd = 34.dp)
            Column(
                Modifier
                    .graphicsLayer { translationY = (1f - progress().coerceIn(0f, 1f)) * size.height }
                    .fillMaxWidth()
                    .then(if (fullHeight) Modifier.fillMaxHeight() else Modifier)
                    .clip(shape)
                    .background(c.groupedBackground)
                    .then(if (c.isDark) Modifier.border(0.5.dp, c.separator, shape) else Modifier)
                    .pointerInput(Unit) { detectTapGestures { } }
                    .imePadding()
                    .navigationBarsPadding()
            ) {
                Box(Modifier.fillMaxWidth().height(68.dp).padding(horizontal = 16.dp)) {
                    GlassIconButton(Icons.Rounded.Close, "Close", onDismiss, Modifier.align(Alignment.CenterStart))
                    Text(
                        title, style = OrangeType.headline, color = c.label, maxLines = 1, overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.align(Alignment.Center).padding(horizontal = 56.dp),
                    )
                    if (onDone != null) GlassIconButton(doneIcon, "Done", onDone, Modifier.align(Alignment.CenterEnd), filled = true, enabled = doneEnabled)
                }
                Column(
                    Modifier.fillMaxWidth()
                        .then(if (fullHeight) Modifier.weight(1f) else Modifier)
                        .then(if (scrollable) Modifier.verticalScroll(rememberScrollState()) else Modifier)
                        .padding(bottom = 16.dp),
                    content = content,
                )
            }
        }
    }
}
