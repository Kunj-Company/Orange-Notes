package company.kunj.orangenotes.features.security

import android.content.Context
import android.content.ContextWrapper
import android.graphics.Color as AndroidColor
import android.graphics.drawable.ColorDrawable
import android.view.Window
import android.view.WindowManager
import androidx.activity.ComponentDialog
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.fragment.app.FragmentActivity
import company.kunj.orangenotes.core.AppGraph
import company.kunj.orangenotes.core.ui.GlassSurface
import company.kunj.orangenotes.core.ui.GroupedCard
import company.kunj.orangenotes.core.ui.OrangeTheme
import company.kunj.orangenotes.core.ui.OrangeType
import company.kunj.orangenotes.core.ui.RowSeparator
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

// ---------------------------------------------------------------------------------------------------------------------
// Building blocks: an iOS 26-style alert card with capsule buttons and secure fields.
// ---------------------------------------------------------------------------------------------------------------------

@Composable
internal fun LockAlertCard(
    title: String,
    message: String?,
    confirmLabel: String,
    confirmEnabled: Boolean,
    onConfirm: () -> Unit,
    onCancel: () -> Unit,
    error: String? = null,
    busy: Boolean = false,
    fields: @Composable ColumnScope.() -> Unit,
) {
    val c = OrangeTheme.colors
    GlassSurface(Modifier.padding(16.dp).widthIn(max = 320.dp).fillMaxWidth(), RoundedCornerShape(30.dp), tint = if (c.isDark) Color(0xFF2C2C2E) else Color(0xFFF7F7FA)) {
        Column(Modifier.padding(start = 20.dp, end = 20.dp, top = 22.dp, bottom = 16.dp)) {
            Text(title, style = OrangeType.headline, color = c.label)
            if (!message.isNullOrBlank()) Text(message, style = OrangeType.subheadline, color = c.secondaryLabel, modifier = Modifier.padding(top = 4.dp))
            Spacer(Modifier.height(14.dp))
            Column(verticalArrangement = Arrangement.spacedBy(8.dp), content = fields)
            if (error != null) Text(error, style = OrangeType.footnote, color = c.red, modifier = Modifier.padding(top = 8.dp))
            Spacer(Modifier.height(16.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                AlertButton("Cancel", c.fill, c.label, true, Modifier.weight(1f), onCancel)
                AlertButton(if (busy) "…" else confirmLabel, c.accent, c.onAccent, confirmEnabled && !busy, Modifier.weight(1f), onConfirm)
            }
        }
    }
}

@Composable
private fun AlertButton(label: String, fill: Color, textColor: Color, enabled: Boolean, modifier: Modifier, onClick: () -> Unit) {
    Box(
        modifier.height(46.dp).clip(RoundedCornerShape(50)).background(fill.copy(alpha = if (enabled) 1f else 0.4f))
            .clickable(enabled = enabled, role = Role.Button, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) { Text(label, style = OrangeType.headline, color = textColor.copy(alpha = if (enabled) 1f else 0.6f)) }
}

@Composable
internal fun LockField(
    value: String,
    onValueChange: (String) -> Unit,
    placeholder: String,
    secure: Boolean = true,
    imeAction: ImeAction = ImeAction.Next,
    onDone: () -> Unit = {},
    focusRequester: FocusRequester? = null,
) {
    val c = OrangeTheme.colors
    Box(Modifier.fillMaxWidth().heightIn(min = 44.dp).clip(RoundedCornerShape(12.dp)).background(if (c.isDark) Color(0xFF1C1C1E) else Color.White).padding(horizontal = 12.dp), contentAlignment = Alignment.CenterStart) {
        if (value.isEmpty()) Text(placeholder, style = OrangeType.body, color = c.tertiaryLabel)
        BasicTextField(
            value = value, onValueChange = onValueChange, singleLine = true,
            textStyle = OrangeType.body.copy(color = c.label), cursorBrush = SolidColor(c.accent),
            visualTransformation = if (secure) PasswordVisualTransformation() else VisualTransformation.None,
            keyboardOptions = KeyboardOptions(
                capitalization = if (secure) KeyboardCapitalization.None else KeyboardCapitalization.Sentences,
                autoCorrectEnabled = !secure, keyboardType = if (secure) KeyboardType.Password else KeyboardType.Text, imeAction = imeAction,
            ),
            keyboardActions = KeyboardActions(onDone = { onDone() }),
            modifier = Modifier.fillMaxWidth().then(if (focusRequester != null) Modifier.focusRequester(focusRequester) else Modifier),
        )
    }
}

// ---------------------------------------------------------------------------------------------------------------------
// Flows
// ---------------------------------------------------------------------------------------------------------------------

/** "Enter Notes Password" — shown by NoteLock.authenticate when a custom password is set. */
@Composable
internal fun UnlockPasswordAlert(reason: String, store: NotesPasswordStore, onResult: (Boolean) -> Unit) {
    var text by remember { mutableStateOf("") }
    var attempts by remember { mutableIntStateOf(0) }
    var busy by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    val focus = remember { FocusRequester() }
    LaunchedEffect(Unit) { runCatching { focus.requestFocus() } }
    fun submit() {
        if (text.isEmpty() || busy) return
        busy = true
        scope.launch {
            val ok = withContext(Dispatchers.Default) { store.verify(text) }
            busy = false
            if (ok) onResult(true) else { attempts++; text = "" }
        }
    }
    val hint = store.hint
    LockAlertCard(
        title = "Enter Notes Password", message = reason, confirmLabel = "OK", confirmEnabled = text.isNotEmpty(), busy = busy,
        onConfirm = ::submit, onCancel = { onResult(false) },
        error = when {
            attempts == 0 -> null
            hint.isNotEmpty() -> "Incorrect password. Hint: $hint"
            else -> "Incorrect password. Try again."
        },
    ) { LockField(text, { text = it }, "Password", imeAction = ImeAction.Done, onDone = ::submit, focusRequester = focus) }
}

/** Create (requireCurrent = false) or change (requireCurrent = true) the custom notes password. */
@Composable
internal fun SetPasswordAlert(store: NotesPasswordStore, requireCurrent: Boolean, title: String, onDone: (Boolean) -> Unit) {
    var current by rememberSaveable { mutableStateOf("") }
    var password by rememberSaveable { mutableStateOf("") }
    var verify by rememberSaveable { mutableStateOf("") }
    var hint by rememberSaveable { mutableStateOf("") }
    var error by remember { mutableStateOf<String?>(null) }
    var busy by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    val focus = remember { FocusRequester() }
    LaunchedEffect(Unit) { runCatching { focus.requestFocus() } }
    fun submit() {
        if (busy) return
        store.validate(password, verify)?.let { error = it.message; return }
        busy = true
        scope.launch {
            val problem = withContext(Dispatchers.Default) {
                if (requireCurrent) store.change(current, password, verify, hint) else { store.set(password, hint); null }
            }
            busy = false
            if (problem == null) onDone(true) else error = problem.message
        }
    }
    LockAlertCard(
        title = title,
        message = "This password is separate from your device passcode. If you forget it, you can reset it after verifying your device screen lock.",
        confirmLabel = "Done", confirmEnabled = password.isNotEmpty() && verify.isNotEmpty() && (!requireCurrent || current.isNotEmpty()),
        busy = busy, error = error, onConfirm = ::submit, onCancel = { onDone(false) },
    ) {
        if (requireCurrent) LockField(current, { current = it; error = null }, "Current Password", focusRequester = focus)
        LockField(password, { password = it; error = null }, "Password", focusRequester = if (requireCurrent) null else focus)
        LockField(verify, { verify = it; error = null }, "Verify")
        LockField(hint, { hint = it }, "Hint (recommended)", secure = false, imeAction = ImeAction.Done, onDone = ::submit)
    }
}

/** Confirms the current password before a sensitive change (turning the custom password off). */
@Composable
private fun ConfirmPasswordAlert(store: NotesPasswordStore, title: String, message: String, onResult: (Boolean) -> Unit) {
    var text by remember { mutableStateOf("") }
    var error by remember { mutableStateOf<String?>(null) }
    var busy by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    val focus = remember { FocusRequester() }
    LaunchedEffect(Unit) { runCatching { focus.requestFocus() } }
    fun submit() {
        if (text.isEmpty() || busy) return
        busy = true
        scope.launch {
            val ok = withContext(Dispatchers.Default) { store.verify(text) }
            busy = false
            if (ok) onResult(true) else { error = "Incorrect password."; text = "" }
        }
    }
    LockAlertCard(title, message, "OK", text.isNotEmpty(), ::submit, { onResult(false) }, error, busy) {
        LockField(text, { text = it; error = null }, "Password", imeAction = ImeAction.Done, onDone = ::submit, focusRequester = focus)
    }
}

// ---------------------------------------------------------------------------------------------------------------------
// Hosting the alerts from NoteLock.authenticate (no composition of our own there): a transparent dialog window.
// ---------------------------------------------------------------------------------------------------------------------

internal object LockDialogs {
    fun showUnlock(activity: FragmentActivity, reason: String, onResult: (Boolean) -> Unit) =
        show(activity, onResult) { done -> UnlockPasswordAlert(reason, NoteLock.password, done) }

    fun showCreatePassword(activity: FragmentActivity, onResult: (Boolean) -> Unit) =
        show(activity, onResult) { done -> SetPasswordAlert(NoteLock.password, requireCurrent = false, title = "Create a Notes Password", onDone = done) }

    private fun show(activity: FragmentActivity, onResult: (Boolean) -> Unit, content: @Composable (done: (Boolean) -> Unit) -> Unit) {
        if (activity.isFinishing || activity.isDestroyed) { onResult(false); return }
        var result: Boolean? = null
        val dialog = ComponentDialog(activity)
        dialog.requestWindowFeature(Window.FEATURE_NO_TITLE)
        dialog.setContentView(ComposeView(activity).apply {
            setContent {
                OrangeTheme(NoteLock.settings.themeMode) {
                    content { ok -> result = ok; dialog.dismiss() }
                }
            }
        })
        dialog.window?.apply {
            setBackgroundDrawable(ColorDrawable(AndroidColor.TRANSPARENT))
            setLayout(WindowManager.LayoutParams.MATCH_PARENT, WindowManager.LayoutParams.WRAP_CONTENT)
            setDimAmount(0.4f)
            setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_STATE_ALWAYS_VISIBLE or WindowManager.LayoutParams.SOFT_INPUT_ADJUST_PAN)
        }
        dialog.setCanceledOnTouchOutside(false)
        dialog.setOnDismissListener { onResult(result == true) }
        dialog.show()
    }
}

private tailrec fun Context.findFragmentActivity(): FragmentActivity? = when (this) {
    is FragmentActivity -> this
    is ContextWrapper -> baseContext.findFragmentActivity()
    else -> null
}

// ---------------------------------------------------------------------------------------------------------------------
// Settings section (iOS Settings → Notes → Password)
// ---------------------------------------------------------------------------------------------------------------------

private enum class PasswordDialog { CREATE, CHANGE, RESET, TURN_OFF }

/**
 * The "Password" section of Settings: choose between the device passcode and a custom notes password, change / reset the
 * custom password, and toggle biometrics. Self-contained — host it anywhere inside OrangeTheme (it is a Column of grouped cards).
 */
@Composable
fun NotesPasswordSettings(modifier: Modifier = Modifier) {
    val c = OrangeTheme.colors
    val context = LocalContext.current
    val store = NoteLock.password
    val hasPassword by store.isSetFlow.collectAsState()
    val settings by AppGraph.settings.flow.collectAsState(NoteLock.settings)
    val scope = rememberCoroutineScope()
    var dialog by remember { mutableStateOf<PasswordDialog?>(null) }
    var notice by remember { mutableStateOf<String?>(null) }

    Column(modifier.fillMaxWidth()) {
        Text("LOCK NOTES WITH", style = OrangeType.footnote, color = c.secondaryLabel, modifier = Modifier.padding(start = 16.dp, bottom = 6.dp))
        GroupedCard {
            SettingsRow("Use Device Passcode", checked = !hasPassword) { if (hasPassword) dialog = PasswordDialog.TURN_OFF }
            RowSeparator()
            SettingsRow("Use Custom Password", checked = hasPassword) { if (!hasPassword) dialog = PasswordDialog.CREATE }
        }
        Text(
            if (hasPassword) "Locked notes open with your notes password. If you forget it, reset it below after verifying your device screen lock."
            else "Locked notes open with this device's fingerprint, face or screen lock. Nothing extra to remember.",
            style = OrangeType.footnote, color = c.secondaryLabel, modifier = Modifier.padding(start = 16.dp, end = 16.dp, top = 6.dp, bottom = 18.dp),
        )
        GroupedCard {
            Row(Modifier.fillMaxWidth().heightIn(min = 48.dp).padding(horizontal = 16.dp), verticalAlignment = Alignment.CenterVertically) {
                Text("Use Fingerprint or Face", style = OrangeType.body, color = c.label, modifier = Modifier.weight(1f))
                IosSwitch(settings.lockWithBiometrics) { on -> scope.launch { AppGraph.settings.update { it.copy(lockWithBiometrics = on) } } }
            }
            if (hasPassword) {
                RowSeparator()
                SettingsRow("Change Password…", accent = true) { dialog = PasswordDialog.CHANGE }
                RowSeparator()
                SettingsRow("Reset Password…", accent = true) {
                    val activity = context.findFragmentActivity()
                    if (activity == null || !NoteLock.deviceAuthAvailable(context)) {
                        notice = "To reset the notes password, first set up a screen lock on this device."
                    } else NoteLock.authenticateWithDevice(activity, "Reset notes password") { ok -> if (ok) dialog = PasswordDialog.RESET }
                }
            }
        }
        if (notice != null) Text(notice!!, style = OrangeType.footnote, color = c.red, modifier = Modifier.padding(start = 16.dp, end = 16.dp, top = 6.dp))
    }

    val current = dialog
    if (current != null) Dialog(onDismissRequest = { dialog = null }) {
        when (current) {
            PasswordDialog.CREATE -> SetPasswordAlert(store, requireCurrent = false, title = "Set Notes Password") { dialog = null }
            PasswordDialog.CHANGE -> SetPasswordAlert(store, requireCurrent = true, title = "Change Password") { dialog = null }
            PasswordDialog.RESET -> SetPasswordAlert(store, requireCurrent = false, title = "Reset Password") { dialog = null; notice = null }
            PasswordDialog.TURN_OFF -> ConfirmPasswordAlert(store, "Use Device Passcode", "Enter your notes password to stop using it.") { ok ->
                if (ok) { store.clear(); NoteLock.lockNow() }
                dialog = null
            }
        }
    }
}

@Composable
private fun SettingsRow(label: String, checked: Boolean = false, accent: Boolean = false, onClick: () -> Unit) {
    val c = OrangeTheme.colors
    Row(Modifier.fillMaxWidth().heightIn(min = 48.dp).clickable(role = Role.Button, onClick = onClick).padding(horizontal = 16.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(label, style = OrangeType.body, color = if (accent) c.accent else c.label, modifier = Modifier.weight(1f), textAlign = TextAlign.Start)
        if (checked) Icon(Icons.Rounded.Check, "Selected", tint = c.accent, modifier = Modifier.size(22.dp))
        else if (!accent) Icon(Icons.Rounded.ChevronRight, null, tint = c.gray3, modifier = Modifier.size(22.dp))
    }
}

/** Minimal iOS-looking switch (green track, white knob). */
@Composable
private fun IosSwitch(checked: Boolean, onChange: (Boolean) -> Unit) {
    val c = OrangeTheme.colors
    val x by androidx.compose.animation.core.animateDpAsState(if (checked) 22.dp else 2.dp, label = "switch")
    val track by androidx.compose.animation.animateColorAsState(if (checked) c.green else c.fill, label = "track")
    Box(
        Modifier.size(width = 51.dp, height = 31.dp).clip(RoundedCornerShape(50)).background(track)
            .clickable(role = Role.Switch, onClickLabel = if (checked) "Turn off" else "Turn on") { onChange(!checked) },
        contentAlignment = Alignment.CenterStart,
    ) { Box(Modifier.padding(start = x).size(27.dp).clip(RoundedCornerShape(50)).background(Color.White)) }
}
