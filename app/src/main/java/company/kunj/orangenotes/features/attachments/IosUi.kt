package company.kunj.orangenotes.features.attachments

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.spring
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.compose.ui.window.Popup
import androidx.compose.ui.window.PopupProperties
import company.kunj.orangenotes.core.ui.GlassSurface
import company.kunj.orangenotes.core.ui.OrangeTheme
import company.kunj.orangenotes.core.ui.OrangeType

/** iOS-styled menu / sheet / alert pieces private to the attachments feature (built on the shared glass kit). */
internal data class IosMenuItem(val label: String, val icon: ImageVector? = null, val destructive: Boolean = false, val onClick: () -> Unit)

/** Opaque-ish glass tint so menus stay legible over photos. */
@Composable
internal fun menuTint(): Color = if (OrangeTheme.colors.isDark) Color(0xF22C2C2E) else Color(0xF5FAFAFC)

/** Context menu that springs out of its anchor: rounded glass card, label left, glyph right, destructive rows in red. */
@Composable
internal fun IosMenu(
    expanded: Boolean,
    onDismiss: () -> Unit,
    items: List<IosMenuItem>,
    alignment: Alignment = Alignment.TopStart,
    offset: IntOffset = IntOffset.Zero,
    origin: TransformOrigin = TransformOrigin(0.2f, 0f),
) {
    if (!expanded) return
    val c = OrangeTheme.colors
    val progress = remember { Animatable(0f) }
    LaunchedEffect(Unit) { progress.animateTo(1f, spring(dampingRatio = 0.72f, stiffness = 420f)) }
    Popup(alignment = alignment, offset = offset, onDismissRequest = onDismiss, properties = PopupProperties(focusable = true)) {
        GlassSurface(
            Modifier.padding(8.dp).width(250.dp).graphicsLayer {
                val p = progress.value
                scaleX = 0.6f + 0.4f * p; scaleY = 0.6f + 0.4f * p; alpha = p.coerceIn(0f, 1f); transformOrigin = origin
            },
            RoundedCornerShape(24.dp), tint = menuTint(),
        ) {
            Column(Modifier.padding(vertical = 6.dp)) {
                items.forEach { item ->
                    val tint = if (item.destructive) c.red else c.label
                    Row(
                        Modifier.fillMaxWidth().clickable { onDismiss(); item.onClick() }.padding(horizontal = 18.dp, vertical = 12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(item.label, style = OrangeType.body, color = tint, modifier = Modifier.weight(1f), maxLines = 1, overflow = TextOverflow.Ellipsis)
                        if (item.icon != null) Icon(item.icon, null, tint = tint, modifier = Modifier.size(20.dp))
                    }
                }
            }
        }
    }
}

/** Half-height iOS 26 sheet: inset from the screen edges, large radius, grabber. */
@Composable
internal fun IosSheet(onDismiss: () -> Unit, dismissOnOutsideTap: Boolean = true, content: @Composable ColumnScope.() -> Unit) {
    val c = OrangeTheme.colors
    Dialog(onDismissRequest = onDismiss, properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false, dismissOnClickOutside = false)) {
        val slide = remember { Animatable(1f) }
        LaunchedEffect(Unit) { slide.animateTo(0f, spring(dampingRatio = 0.85f, stiffness = 380f)) }
        Box(
            Modifier.fillMaxSize().clickable(remember { MutableInteractionSource() }, indication = null, enabled = dismissOnOutsideTap, onClick = onDismiss),
            contentAlignment = Alignment.BottomCenter,
        ) {
            Column(
                Modifier.navigationBarsPadding().imePadding().padding(8.dp).fillMaxWidth()
                    .graphicsLayer { translationY = slide.value * size.height }
                    .clip(RoundedCornerShape(36.dp)).background(c.card)
                    .clickable(remember { MutableInteractionSource() }, indication = null) {},
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Box(Modifier.padding(top = 6.dp).size(36.dp, 5.dp).clip(CircleShape).background(c.gray3))
                content()
            }
        }
    }
}

/** Full-screen overlay window (viewer) that draws under the system bars. */
@Composable
internal fun FullScreenDialog(onDismiss: () -> Unit, content: @Composable BoxScope.() -> Unit) {
    Dialog(onDismissRequest = onDismiss, properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false)) {
        Box(Modifier.fillMaxSize(), content = content)
    }
}

/** iOS alert with an optional single-line text field (Rename). confirm receives the field text. */
@Composable
internal fun IosAlert(
    title: String,
    message: String? = null,
    initialText: String? = null,
    placeholder: String = "",
    confirmLabel: String = "OK",
    cancelLabel: String? = "Cancel",
    destructive: Boolean = false,
    onDismiss: () -> Unit,
    onConfirm: (String) -> Unit,
) {
    val c = OrangeTheme.colors
    var field by remember { mutableStateOf(TextFieldValue(initialText.orEmpty(), TextRange(0, initialText.orEmpty().length))) }
    val focus = remember { FocusRequester() }
    Dialog(onDismissRequest = onDismiss, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Column(
            Modifier.width(300.dp).clip(RoundedCornerShape(32.dp)).background(c.card).padding(20.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Text(title, style = OrangeType.headline, color = c.label, textAlign = TextAlign.Center)
            if (message != null) Text(message, style = OrangeType.footnote, color = c.secondaryLabel, textAlign = TextAlign.Center, modifier = Modifier.padding(top = 6.dp))
            if (initialText != null) {
                Box(Modifier.padding(top = 14.dp).fillMaxWidth().clip(RoundedCornerShape(12.dp)).background(c.fill).padding(horizontal = 12.dp, vertical = 10.dp)) {
                    if (field.text.isEmpty()) Text(placeholder, style = OrangeType.body, color = c.tertiaryLabel)
                    BasicTextField(
                        field, { field = it }, singleLine = true, textStyle = OrangeType.body.copy(color = c.label), cursorBrush = SolidColor(c.accent),
                        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done), keyboardActions = KeyboardActions(onDone = { onConfirm(field.text) }),
                        modifier = Modifier.fillMaxWidth().focusRequester(focus),
                    )
                }
                LaunchedEffect(Unit) { runCatching { focus.requestFocus() } }
            }
            Spacer(Modifier.height(18.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                if (cancelLabel != null) CapsuleButton(cancelLabel, c.fill, c.label, Modifier.weight(1f), onDismiss)
                CapsuleButton(confirmLabel, if (destructive) c.red else c.accent, c.onAccent, Modifier.weight(1f)) { onConfirm(field.text) }
            }
        }
    }
}

@Composable
internal fun CapsuleButton(label: String, fill: Color, textColor: Color, modifier: Modifier = Modifier, onClick: () -> Unit) {
    Box(modifier.heightIn(min = 46.dp).clip(CircleShape).background(fill).clickable(onClick = onClick).padding(horizontal = 16.dp), contentAlignment = Alignment.Center) {
        Text(label, style = OrangeType.headline, color = textColor, maxLines = 1)
    }
}

/** Large action row used inside sheets (icon in a tinted circle + label). */
@Composable
internal fun SheetRow(icon: ImageVector, label: String, onClick: () -> Unit) {
    val c = OrangeTheme.colors
    Row(Modifier.fillMaxWidth().clickable(onClick = onClick).padding(horizontal = 22.dp, vertical = 13.dp), verticalAlignment = Alignment.CenterVertically) {
        Icon(icon, null, tint = c.accent, modifier = Modifier.size(24.dp))
        Text(label, style = OrangeType.body, color = c.label, modifier = Modifier.padding(start = 16.dp))
    }
}

/** iOS segmented control: grey capsule track, the selected segment lifted on a card-coloured pill. */
@Composable
internal fun IosSegmented(options: List<String>, selected: Int, modifier: Modifier = Modifier, onSelect: (Int) -> Unit) {
    val c = OrangeTheme.colors
    Row(modifier.height(36.dp).clip(CircleShape).background(c.fill).padding(3.dp)) {
        options.forEachIndexed { i, label ->
            val on = i == selected
            Box(
                Modifier.weight(1f).fillMaxSize().clip(CircleShape).background(if (on) (if (c.isDark) c.gray3 else c.card) else Color.Transparent)
                    .clickable(remember { MutableInteractionSource() }, indication = null) { onSelect(i) },
                contentAlignment = Alignment.Center,
            ) { Text(label, style = OrangeType.footnote.copy(fontWeight = if (on) androidx.compose.ui.text.font.FontWeight.SemiBold else androidx.compose.ui.text.font.FontWeight.Normal), color = c.label, maxLines = 1) }
        }
    }
}
