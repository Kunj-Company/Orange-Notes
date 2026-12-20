package company.kunj.orangenotes.features.noteslist.ui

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
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import company.kunj.orangenotes.core.ui.OrangeTheme
import company.kunj.orangenotes.core.ui.OrangeType

enum class AlertStyle { DEFAULT, PRIMARY, DESTRUCTIVE, CANCEL }

data class AlertButton(val label: String, val style: AlertStyle = AlertStyle.DEFAULT, val onClick: () -> Unit = {})

class AlertSpec(val title: String, val message: String? = null, val buttons: List<AlertButton>)

/** Alert with a single text field (Rename, New Folder, Rename Tag ...). */
class PromptSpec(
    val title: String,
    val message: String? = null,
    val initial: String = "",
    val placeholder: String = "",
    val confirmLabel: String = "Save",
    /** Masked entry for passwords (value passed through untrimmed). */
    val password: Boolean = false,
    val onConfirm: (String) -> Unit,
)

/** One menu, one alert and one prompt slot per screen; set a field to show it. */
@Stable
class Dialogs {
    var menu by mutableStateOf<MenuSpec?>(null)
    var alert by mutableStateOf<AlertSpec?>(null)
    var prompt by mutableStateOf<PromptSpec?>(null)

    fun confirm(title: String, message: String?, action: String, destructive: Boolean = true, onConfirm: () -> Unit) {
        alert = AlertSpec(title, message, listOf(AlertButton("Cancel", AlertStyle.CANCEL), AlertButton(action, if (destructive) AlertStyle.DESTRUCTIVE else AlertStyle.PRIMARY, onConfirm)))
    }

    fun info(title: String, message: String?) { alert = AlertSpec(title, message, listOf(AlertButton("OK", AlertStyle.PRIMARY))) }
}

@Composable fun rememberDialogs(): Dialogs = remember { Dialogs() }

@Composable
fun DialogsHost(d: Dialogs) {
    IosMenu(d.menu) { d.menu = null }
    IosAlert(d.alert) { d.alert = null }
    IosPrompt(d.prompt) { d.prompt = null }
}

@Composable
private fun AlertFrame(progress: () -> Float, onOutside: () -> Unit, content: @Composable () -> Unit) {
    val c = OrangeTheme.colors
    Scrim(progress, 0.32f, onOutside)
    Box(Modifier.fillMaxSize().windowInsetsPadding(WindowInsets.safeDrawing).imePadding().padding(24.dp), contentAlignment = Alignment.Center) {
        val shape = RoundedCornerShape(32.dp)
        Column(
            Modifier
                .graphicsLayer { val v = progress(); alpha = (v * 1.3f).coerceIn(0f, 1f); scaleX = 1.12f - 0.12f * v; scaleY = scaleX }
                .width(304.dp)
                .shadow(30.dp, shape, clip = false, ambientColor = Color(0x33000000), spotColor = Color(0x33000000))
                .clip(shape)
                .background(if (c.isDark) Color(0xFF2C2C2E) else Color.White)
                .pointerInput(Unit) { detectTapGestures { } }
                .padding(start = 18.dp, end = 18.dp, top = 22.dp, bottom = 18.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) { content() }
    }
}

@Composable
private fun AlertText(title: String, message: String?) {
    val c = OrangeTheme.colors
    Text(title, style = OrangeType.headline, color = c.label, textAlign = TextAlign.Center, modifier = Modifier.padding(horizontal = 6.dp))
    if (!message.isNullOrEmpty()) {
        Spacer(Modifier.height(6.dp))
        Text(message, style = OrangeType.subheadline, color = c.secondaryLabel, textAlign = TextAlign.Center, modifier = Modifier.padding(horizontal = 6.dp))
    }
}

@Composable
private fun AlertButtons(buttons: List<AlertButton>, enabled: (AlertButton) -> Boolean = { true }, onClick: (AlertButton) -> Unit) {
    val c = OrangeTheme.colors
    @Composable
    fun Button(b: AlertButton, modifier: Modifier) {
        val on = enabled(b)
        val bg = if (b.style == AlertStyle.PRIMARY) c.accent else c.fill
        val fg = when (b.style) { AlertStyle.PRIMARY -> c.onAccent; AlertStyle.DESTRUCTIVE -> c.red; else -> c.label }
        Box(
            modifier.height(48.dp).clip(RoundedCornerShape(50)).background(bg.copy(alpha = if (on) 1f else 0.45f)).clickable(enabled = on) { onClick(b) },
            contentAlignment = Alignment.Center,
        ) {
            Text(b.label, style = if (b.style == AlertStyle.CANCEL) OrangeType.body else OrangeType.headline, color = fg.copy(alpha = if (on) 1f else 0.5f), maxLines = 1)
        }
    }
    if (buttons.size == 2) {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) { buttons.forEach { Button(it, Modifier.weight(1f)) } }
    } else {
        Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(8.dp)) { buttons.forEach { Button(it, Modifier.fillMaxWidth()) } }
    }
}

@Composable
fun IosAlert(spec: AlertSpec?, onDismiss: () -> Unit) {
    val shown = rememberLast(spec)
    AnimatedOverlay(visible = spec != null, onBack = onDismiss) { progress ->
        val s = shown ?: return@AnimatedOverlay
        AlertFrame(progress, onOutside = {}) {
            AlertText(s.title, s.message)
            Spacer(Modifier.height(18.dp))
            AlertButtons(s.buttons) { onDismiss(); it.onClick() }
        }
    }
}

@Composable
fun IosPrompt(spec: PromptSpec?, onDismiss: () -> Unit) {
    val shown = rememberLast(spec)
    AnimatedOverlay(visible = spec != null, onBack = onDismiss) { progress ->
        val s = shown ?: return@AnimatedOverlay
        val c = OrangeTheme.colors
        var value by remember(s) { mutableStateOf(TextFieldValue(s.initial, TextRange(0, s.initial.length))) }
        val focus = remember { FocusRequester() }
        LaunchedEffect(s) { runCatching { focus.requestFocus() } }
        val valid = value.text.isNotBlank()
        fun submit() { if (valid) { onDismiss(); s.onConfirm(if (s.password) value.text else value.text.trim()) } }
        AlertFrame(progress, onOutside = {}) {
            AlertText(s.title, s.message)
            Spacer(Modifier.height(14.dp))
            Box(Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).background(c.fill).padding(horizontal = 12.dp, vertical = 11.dp)) {
                if (value.text.isEmpty()) Text(s.placeholder, style = OrangeType.body, color = c.tertiaryLabel)
                BasicTextField(
                    value, { value = it }, singleLine = true,
                    textStyle = OrangeType.body.copy(color = c.label), cursorBrush = SolidColor(c.accent),
                    keyboardOptions = if (s.password) KeyboardOptions(keyboardType = androidx.compose.ui.text.input.KeyboardType.Password, autoCorrectEnabled = false, imeAction = ImeAction.Done)
                    else KeyboardOptions(capitalization = KeyboardCapitalization.Sentences, imeAction = ImeAction.Done),
                    visualTransformation = if (s.password) androidx.compose.ui.text.input.PasswordVisualTransformation() else androidx.compose.ui.text.input.VisualTransformation.None,
                    keyboardActions = KeyboardActions(onDone = { submit() }),
                    modifier = Modifier.fillMaxWidth().focusRequester(focus),
                )
            }
            Spacer(Modifier.height(16.dp))
            val confirm = AlertButton(s.confirmLabel, AlertStyle.PRIMARY)
            AlertButtons(listOf(AlertButton("Cancel", AlertStyle.CANCEL), confirm), enabled = { it !== confirm || valid }) {
                if (it === confirm) submit() else onDismiss()
            }
        }
    }
}
