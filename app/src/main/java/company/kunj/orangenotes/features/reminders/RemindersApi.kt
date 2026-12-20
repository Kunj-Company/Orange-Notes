package company.kunj.orangenotes.features.reminders

import android.content.Context
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Alarm
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Repeat
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import company.kunj.orangenotes.core.AppGraph
import company.kunj.orangenotes.core.data.ReminderEntity
import company.kunj.orangenotes.core.data.ReminderRepeat
import company.kunj.orangenotes.core.data.ReminderState
import company.kunj.orangenotes.core.model.TextBlock
import company.kunj.orangenotes.core.ui.OrangeTheme
import company.kunj.orangenotes.core.ui.OrangeType
import company.kunj.orangenotes.nav.Navigator
import kotlinx.coroutines.launch

/**
 * CONTRACT for the Reminders feature. Signatures are frozen.
 */
object Reminders {
    /** Called from OrangeNotesApp.onCreate after AppGraph.init: notification channel, NoteChangeListener for detection, (re)scheduling. */
    fun install(context: Context) {
        ReminderAlarms.createChannel(context.applicationContext)
        val listeners = AppGraph.repo.listeners
        if (ReminderStore.listener !in listeners) listeners += ReminderStore.listener
        AppGraph.appScope.launch { runCatching { ReminderAlarms.rescheduleAll() } }
    }
}

/** Opens the "New Reminder" sheet from anywhere (e.g. the editor's "Add Reminder…" item). */
@Stable
class ReminderComposer {
    data class Request(val noteId: String?, val text: String, val blockId: String?)
    var request by mutableStateOf<Request?>(null)
    fun open(noteId: String?, text: String = "", blockId: String? = null) { request = Request(noteId, text, blockId) }
    fun close() { request = null }
}

@Composable fun rememberReminderComposer(): ReminderComposer = remember { ReminderComposer() }

/** Renders the New Reminder sheet while [composer] has a request. Place once per screen, above content. */
@Composable fun ReminderComposerHost(composer: ReminderComposer, bottomInset: Dp = 0.dp) {
    val scope = rememberCoroutineScope()
    val gate = rememberNotificationGate()
    val req = composer.request
    var last by remember { mutableStateOf<ReminderComposer.Request?>(null) }
    if (req != null && req !== last) last = req
    val shown = last ?: return
    var prefill by remember(shown) { mutableStateOf(shown.text) }
    var noteTitle by remember(shown) { mutableStateOf<String?>(null) }
    LaunchedEffect(shown) {
        val n = shown.noteId?.let { AppGraph.repo.getNote(it) } ?: return@LaunchedEffect
        noteTitle = if (n.locked) "Locked Note" else n.title.ifBlank { "New Note" }
        // No text given but a paragraph is known: offer that line (never for locked notes).
        if (shown.text.isBlank() && shown.blockId != null && !n.locked) {
            (AppGraph.repo.getDocument(n.id).blocks.firstOrNull { it.id == shown.blockId } as? TextBlock)?.text?.trim()?.let { prefill = it }
        }
    }
    val initial = remember(shown, prefill) { ReminderDraft(title = prefill) }
    ReminderEditorSheet(
        visible = req != null, initial = initial, isNew = true, noteTitle = noteTitle,
        onDismiss = { composer.close() },
        onSave = { d ->
            composer.close()
            scope.launch {
                ReminderStore.create(d.title, d.notes, shown.noteId, shown.blockId, d.dueAt(), d.hasDate && !d.hasTime, d.repeat, d.flagged)
            }
            if (d.hasDate) gate.ensure()
        },
    )
}

/** Reminders due today or overdue and not done (badge on the Folders screen tile). */
fun observeDueCount(): kotlinx.coroutines.flow.Flow<Int> = ReminderStore.observeDueCount()

/** Strip shown under the timestamp in the editor: this note's reminders and suggestions found in it. Renders nothing when empty. */
@Composable fun NoteRemindersStrip(noteId: String, nav: Navigator, modifier: Modifier = Modifier) {
    val rs by remember(noteId) { ReminderStore.observeForNote(noteId) }.collectAsState(emptyList())
    val active = rs.filter { it.state == ReminderState.ACTIVE && !it.deleted }
    val suggestions = rs.filter { it.state == ReminderState.SUGGESTED && !it.deleted }
    val detail = remember { ReminderDetailState() }
    if (active.isNotEmpty() || suggestions.isNotEmpty()) {
        val scope = rememberCoroutineScope()
        val gate = rememberNotificationGate()
        val context = LocalContext.current
        val is24h = remember { android.text.format.DateFormat.is24HourFormat(context) }
        val now = ReminderStore.clock()
        Row(
            modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = 16.dp).padding(bottom = 10.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically,
        ) {
            for (r in active) ActiveChip(r, now, is24h) { detail.open(r) }
            for (s in suggestions) SuggestionChip(
                s, now, is24h,
                onAccept = { scope.launch { ReminderStore.accept(s.id) }; if (s.dueAt != null) gate.ensure() },
                onDismiss = { scope.launch { ReminderStore.dismiss(s.id) } },
            )
        }
    }
    ReminderDetailHost(detail, null) { if (it != noteId) nav.openNote(it, false) }
}

@Composable
private fun ActiveChip(r: ReminderEntity, now: Long, is24h: Boolean, onClick: () -> Unit) {
    val c = OrangeTheme.colors
    val overdue = ReminderRules.isOverdue(r, now)
    val tint = if (overdue) c.red else c.accent
    Row(
        Modifier.height(30.dp).clip(RoundedCornerShape(50)).background(tint.copy(alpha = 0.13f)).clickable(onClick = onClick).padding(start = 9.dp, end = 11.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(Icons.Rounded.Alarm, "Reminder", tint = tint, modifier = Modifier.size(15.dp))
        Spacer(Modifier.width(5.dp))
        r.dueAt?.let { Text(ReminderRules.shortLabel(it, r.allDay, now, is24h = is24h), style = OrangeType.footnote.copy(fontWeight = FontWeight.SemiBold), color = tint, maxLines = 1) }
        if (r.repeat != ReminderRepeat.NONE) { Spacer(Modifier.width(3.dp)); Icon(Icons.Rounded.Repeat, null, tint = tint, modifier = Modifier.size(13.dp)) }
        Spacer(Modifier.width(if (r.dueAt != null) 6.dp else 0.dp))
        Text(r.title, style = OrangeType.footnote, color = c.label, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.widthIn(max = 160.dp))
    }
}

@Composable
private fun SuggestionChip(s: ReminderEntity, now: Long, is24h: Boolean, onAccept: () -> Unit, onDismiss: () -> Unit) {
    val c = OrangeTheme.colors
    Row(
        Modifier.height(30.dp).clip(RoundedCornerShape(50)).background(c.fill.copy(alpha = if (c.isDark) 0.8f else 0.7f)).padding(start = 10.dp, end = 3.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        val what = s.dueAt?.let { ReminderRules.shortLabel(it, s.allDay, now, is24h = is24h) } ?: s.title
        Text("Add reminder: ", style = OrangeType.footnote, color = c.secondaryLabel, maxLines = 1)
        Text("$what?", style = OrangeType.footnote.copy(fontWeight = FontWeight.SemiBold), color = c.label, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.widthIn(max = 170.dp))
        Spacer(Modifier.width(6.dp))
        Box(Modifier.size(24.dp).clip(CircleShape).background(c.accent).clickable(onClick = onAccept), contentAlignment = Alignment.Center) {
            Icon(Icons.Rounded.Check, "Add Reminder", tint = c.onAccent, modifier = Modifier.size(15.dp))
        }
        Spacer(Modifier.width(3.dp))
        Box(Modifier.size(24.dp).clip(CircleShape).clickable(onClick = onDismiss), contentAlignment = Alignment.Center) {
            Icon(Icons.Rounded.Close, "Dismiss Suggestion", tint = c.secondaryLabel, modifier = Modifier.size(15.dp))
        }
    }
}

/** The Reminders tab: Today / Scheduled / All / Flagged / Completed, suggestions found in notes, add with natural language. */
@Composable fun RemindersScreen(nav: Navigator) = RemindersScreenContent(nav)
