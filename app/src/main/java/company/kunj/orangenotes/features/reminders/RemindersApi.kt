package company.kunj.orangenotes.features.reminders

import android.content.Context
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import company.kunj.orangenotes.nav.Navigator

/**
 * CONTRACT for the Reminders feature. Signatures are frozen; bodies are stubs until the reminders feature lands.
 */
object Reminders {
    /** Called from OrangeNotesApp.onCreate after AppGraph.init: notification channel, NoteChangeListener for detection, (re)scheduling. */
    fun install(context: Context) {}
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

/** Renders the New Reminder sheet while [composer] has a request. Place once per screen, above content. STUB. */
@Composable fun ReminderComposerHost(composer: ReminderComposer, bottomInset: Dp = 0.dp) {}

/** Reminders due today or overdue and not done (badge on the Folders screen tile). STUB. */
fun observeDueCount(): kotlinx.coroutines.flow.Flow<Int> = kotlinx.coroutines.flow.flowOf(0)

/** Strip shown under the timestamp in the editor: this note's reminders and suggestions found in it. STUB (renders nothing). */
@Composable fun NoteRemindersStrip(noteId: String, nav: Navigator, modifier: Modifier = Modifier) {}

/** The Reminders tab: Today / Scheduled / All / Completed, suggestions found in notes, add with natural language. STUB. */
@Composable fun RemindersScreen(nav: Navigator) {}
