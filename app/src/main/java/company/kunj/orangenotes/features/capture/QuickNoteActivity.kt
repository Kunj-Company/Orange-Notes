package company.kunj.orangenotes.features.capture

import android.app.KeyguardManager
import android.content.Context
import android.content.Intent
import android.os.Build
import android.os.Bundle
import android.view.WindowManager
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.OpenInNew
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.unit.dp
import androidx.lifecycle.lifecycleScope
import company.kunj.orangenotes.core.AppGraph
import company.kunj.orangenotes.core.data.AppSettings
import company.kunj.orangenotes.core.data.SystemFolders
import company.kunj.orangenotes.core.model.NoteDocument
import company.kunj.orangenotes.core.model.ParagraphStyle
import company.kunj.orangenotes.core.model.TextBlock
import company.kunj.orangenotes.core.ui.OrangeTheme
import company.kunj.orangenotes.core.ui.OrangeType
import company.kunj.orangenotes.features.integration.LaunchAction
import company.kunj.orangenotes.features.integration.NoteLauncher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** Pure: the document a lock-screen Quick Note is saved as. */
object LockScreenNote {
    fun document(text: String, firstStyle: ParagraphStyle): NoteDocument? {
        val lines = text.trimEnd().lines().dropWhile { it.isBlank() }
        if (lines.isEmpty()) return null
        return NoteDocument(lines.mapIndexed { i, l -> TextBlock(text = l, style = if (i == 0) firstStyle else ParagraphStyle.BODY) })
    }
}

/**
 * Quick Note over the lock screen (Quick Settings tile, Android 14+ "Note-taking" lock-screen shortcut / stylus button via
 * android.intent.action.CREATE_NOTE, launcher shortcut). While the phone is locked it ONLY lets you write a NEW note into
 * Quick Notes — no other note is shown or resumed. "Open in Orange Notes" asks to unlock first. When the phone is already
 * unlocked it behaves like the normal Quick Note (opens the editor).
 */
class QuickNoteActivity : ComponentActivity() {
    private val keyguard get() = getSystemService(Context.KEYGUARD_SERVICE) as KeyguardManager

    override fun onCreate(savedInstanceState: Bundle?) {
        if (Build.VERSION.SDK_INT >= 27) { setShowWhenLocked(true); setTurnScreenOn(true) }
        else @Suppress("DEPRECATION") window.addFlags(WindowManager.LayoutParams.FLAG_SHOW_WHEN_LOCKED or WindowManager.LayoutParams.FLAG_TURN_SCREEN_ON)
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        if (!keyguard.isKeyguardLocked) { openUnlocked(); return }
        setContent {
            val settings by AppGraph.settings.flow.collectAsState(AppSettings())
            OrangeTheme(settings.themeMode, settings.colorTheme) {
                LockScreenComposer(
                    onCancel = { finish() },
                    onDone = { text -> save(text, settings) { finish() } },
                    onOpen = { text -> save(text, settings) { id -> openAfterUnlock(id) } },
                )
            }
        }
    }

    /** Unlocked: the regular Quick Note flow (respects "Resume Last Quick Note"). */
    private fun openUnlocked() {
        lifecycleScope.launch {
            val id = runCatching { withContext(Dispatchers.IO) { NoteLauncher.createFor(LaunchAction.QUICK_NOTE) } }.getOrNull()
            if (id != null) startActivity(NoteLauncher.openNoteIntent(this@QuickNoteActivity, id, autoFocus = true))
            finish()
            @Suppress("DEPRECATION") overridePendingTransition(0, 0)
        }
    }

    private fun save(text: String, settings: AppSettings, then: (String?) -> Unit) {
        lifecycleScope.launch {
            val id = withContext(Dispatchers.IO) {
                val doc = LockScreenNote.document(text, settings.newNotesStartWith) ?: return@withContext null
                runCatching { AppGraph.repo.createNote(SystemFolders.QUICK_NOTES, doc).id }.getOrNull()
            }
            if (id != null) Toast.makeText(this@QuickNoteActivity, "Saved to Quick Notes", Toast.LENGTH_SHORT).show()
            then(id)
        }
    }

    private fun openAfterUnlock(noteId: String?) {
        val target = noteId?.let { NoteLauncher.openNoteIntent(this, it, autoFocus = true) } ?: NoteLauncher.openAppIntent(this)
        if (Build.VERSION.SDK_INT >= 26) {
            keyguard.requestDismissKeyguard(this, object : KeyguardManager.KeyguardDismissCallback() {
                override fun onDismissSucceeded() { startActivity(target); finish() }
                override fun onDismissCancelled() { finish() }
                override fun onDismissError() { finish() }
            })
        } else { startActivity(target); finish() }
    }

    companion object {
        const val ACTION = "company.kunj.orangenotes.action.LOCK_SCREEN_NOTE"
        fun intent(context: Context): Intent = Intent(context, QuickNoteActivity::class.java).setAction(ACTION)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
    }
}

@Composable
private fun LockScreenComposer(onCancel: () -> Unit, onDone: (String) -> Unit, onOpen: (String) -> Unit) {
    val c = OrangeTheme.colors
    var text by rememberSaveable { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    val focus = remember { FocusRequester() }
    LaunchedEffect(Unit) { runCatching { focus.requestFocus() } }
    Box(
        Modifier.fillMaxSize().background(c.groupedBackground.copy(alpha = 0.92f))
            .windowInsetsPadding(WindowInsets.safeDrawing.union(WindowInsets.ime)),
        contentAlignment = Alignment.TopCenter,
    ) {
        Column(Modifier.widthIn(max = 560.dp).fillMaxSize().padding(horizontal = 12.dp, vertical = 8.dp)) {
            Row(Modifier.fillMaxWidth().height(52.dp), verticalAlignment = Alignment.CenterVertically) {
                HeaderText("Cancel", bold = false, enabled = !busy, onClick = onCancel)
                Spacer(Modifier.weight(1f))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Rounded.Lock, null, tint = c.secondaryLabel, modifier = Modifier.size(14.dp))
                    Spacer(Modifier.width(4.dp))
                    Text("Quick Note", style = OrangeType.headline, color = c.label)
                }
                Spacer(Modifier.weight(1f))
                HeaderText("Done", bold = true, enabled = !busy) { busy = true; onDone(text) }
            }
            Column(Modifier.fillMaxWidth().weight(1f).clip(RoundedCornerShape(26.dp)).background(c.paper).padding(18.dp)) {
                Box(Modifier.fillMaxWidth().weight(1f)) {
                    if (text.isEmpty()) Text("Write something down…", style = OrangeType.body, color = c.tertiaryLabel)
                    BasicTextField(
                        value = text, onValueChange = { text = it },
                        textStyle = OrangeType.body.copy(color = c.label), cursorBrush = SolidColor(c.accent),
                        keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences),
                        modifier = Modifier.fillMaxSize().focusRequester(focus),
                    )
                }
                Text(
                    "Your phone is locked, so only this new note is shown. It's saved to Quick Notes.",
                    style = OrangeType.caption, color = c.secondaryLabel, modifier = Modifier.padding(top = 8.dp),
                )
            }
            Row(
                Modifier.padding(top = 10.dp).align(Alignment.CenterHorizontally).clip(CircleShape).background(c.card)
                    .clickable(enabled = !busy, role = Role.Button) { busy = true; onOpen(text) }.padding(horizontal = 18.dp, vertical = 11.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(Icons.Rounded.OpenInNew, null, tint = c.accent, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(8.dp))
                Text("Open in Orange Notes", style = OrangeType.subheadline, color = c.accent)
            }
        }
    }
}

@Composable
private fun HeaderText(label: String, bold: Boolean, enabled: Boolean, onClick: () -> Unit) {
    val c = OrangeTheme.colors
    Box(Modifier.clip(RoundedCornerShape(50)).clickable(enabled = enabled, role = Role.Button, onClick = onClick).padding(horizontal = 12.dp, vertical = 10.dp)) {
        Text(label, style = if (bold) OrangeType.headline else OrangeType.body, color = c.accent.copy(alpha = if (enabled) 1f else 0.4f))
    }
}

