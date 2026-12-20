package company.kunj.orangenotes.features.integration

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.lifecycle.lifecycleScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * Invisible trampoline behind the launcher shortcuts (New Note, New Checklist, New Photo, Scan Document), the Quick Note
 * tile, the widgets' buttons and android.intent.action.CREATE_NOTE: creates the note through the repository, then opens
 * MainActivity on it with the keyboard up.
 */
class ShortcutActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val action = LaunchAction.fromIntentAction(intent?.action) ?: LaunchAction.NEW_NOTE
        val folderId = intent?.getStringExtra(NoteLauncher.EXTRA_FOLDER_ID)
        lifecycleScope.launch {
            val noteId = runCatching { withContext(Dispatchers.IO) { NoteLauncher.createFor(action, folderId) } }.getOrNull()
            if (noteId != null) startActivity(NoteLauncher.openNoteIntent(this@ShortcutActivity, noteId, autoFocus = true, attachmentAction = action.attachmentAction))
            finish()
            @Suppress("DEPRECATION") overridePendingTransition(0, 0)
        }
    }
}
