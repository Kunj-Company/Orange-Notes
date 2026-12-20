package company.kunj.orangenotes.features.integration

import android.content.Context
import android.content.Intent
import android.net.Uri
import company.kunj.orangenotes.MainActivity
import company.kunj.orangenotes.core.AppGraph
import company.kunj.orangenotes.core.data.AppSettings
import company.kunj.orangenotes.core.data.NoteFilter
import company.kunj.orangenotes.core.data.NotesRepository
import company.kunj.orangenotes.core.data.SystemFolders
import company.kunj.orangenotes.core.model.ListKind
import company.kunj.orangenotes.core.model.NOTE_LINK_PREFIX
import company.kunj.orangenotes.core.model.NoteDocument
import company.kunj.orangenotes.core.model.ParagraphStyle
import company.kunj.orangenotes.core.model.TextBlock
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.first

/** Entry points from outside the app: launcher shortcuts, widgets, the Quick Settings tile, the notes-role intent. */
enum class LaunchAction(val intentAction: String) {
    NEW_NOTE("company.kunj.orangenotes.action.NEW_NOTE"),
    NEW_CHECKLIST("company.kunj.orangenotes.action.NEW_CHECKLIST"),
    NEW_PHOTO("company.kunj.orangenotes.action.NEW_PHOTO"),
    SCAN_DOCUMENT("company.kunj.orangenotes.action.SCAN_DOCUMENT"),
    QUICK_NOTE("company.kunj.orangenotes.action.QUICK_NOTE");

    /** What the editor should start as soon as the new note is open (null = just the keyboard). */
    val attachmentAction: String? get() = when (this) { NEW_PHOTO -> ATTACH_PHOTO; SCAN_DOCUMENT -> ATTACH_SCAN; else -> null }

    companion object {
        const val ATTACH_PHOTO = "photo"
        const val ATTACH_SCAN = "scan"
        /** android.intent.action.CREATE_NOTE (Android 14 notes role) maps to a Quick Note. */
        const val SYSTEM_CREATE_NOTE = "android.intent.action.CREATE_NOTE"

        fun fromIntentAction(action: String?): LaunchAction? =
            if (action == SYSTEM_CREATE_NOTE) QUICK_NOTE else entries.firstOrNull { it.intentAction == action }
    }
}

/** A capture the editor should begin for a freshly created note ("New Photo" / "Scan Document" shortcuts). */
data class PendingAttachmentAction(val noteId: String, val action: String)

object NoteLauncher {
    const val EXTRA_FOLDER_ID = "company.kunj.orangenotes.FOLDER_ID"

    private val _pending = MutableStateFlow<PendingAttachmentAction?>(null)

    /**
     * Set when a shortcut asked for a capture right after creating the note. The editor / attachments feature should
     * observe this for its noteId, start the camera or scanner, and call [consumePendingAttachmentAction].
     */
    val pendingAttachmentAction: StateFlow<PendingAttachmentAction?> get() = _pending

    fun postPendingAttachmentAction(noteId: String, action: String?) {
        _pending.value = if (action.isNullOrEmpty() || noteId.isEmpty()) null else PendingAttachmentAction(noteId, action)
    }

    fun consumePendingAttachmentAction(noteId: String) { if (_pending.value?.noteId == noteId) _pending.value = null }

    /** The document a brand-new note starts with for [action]. Checklists open on an empty CHECK item. */
    fun initialDocument(action: LaunchAction, settings: AppSettings): NoteDocument = when (action) {
        LaunchAction.NEW_CHECKLIST -> NoteDocument(listOf(TextBlock(style = ParagraphStyle.BODY, list = ListKind.CHECK)))
        else -> NoteDocument.empty(settings.newNotesStartWith)
    }

    /** Creates (or, for Quick Note with "resume" on, finds) the note for [action] and returns its id. */
    suspend fun createFor(action: LaunchAction, folderId: String? = null, repo: NotesRepository = AppGraph.repo, settings: AppSettings? = null): String {
        val s = settings ?: AppGraph.settings.flow.first()
        if (action == LaunchAction.QUICK_NOTE) return quickNote(repo, s)
        return repo.createNote(folderId?.takeIf { it.isNotEmpty() } ?: SystemFolders.NOTES, initialDocument(action, s)).id
    }

    /** Quick Note: resumes the most recently edited unlocked note in Quick Notes when the setting is on, else starts a new one there. */
    suspend fun quickNote(repo: NotesRepository = AppGraph.repo, settings: AppSettings): String {
        repo.ensureSeeded()
        if (settings.resumeLastQuickNote) {
            repo.observeNotes(NoteFilter.Folder(SystemFolders.QUICK_NOTES)).first()
                .filter { !it.locked && it.deletedAt == null }.maxByOrNull { it.updatedAt }?.let { return it.id }
        }
        return repo.createNote(SystemFolders.QUICK_NOTES, NoteDocument.empty(settings.newNotesStartWith)).id
    }

    /** Intent that opens [noteId] in the editor (bringing an existing MainActivity forward). */
    fun openNoteIntent(context: Context, noteId: String, autoFocus: Boolean = false, attachmentAction: String? = null): Intent =
        Intent(context, MainActivity::class.java)
            .setAction(Intent.ACTION_VIEW)
            // Distinct data per note so PendingIntents (widgets) for different notes never collapse into one.
            .setData(Uri.parse(NOTE_LINK_PREFIX + noteId + if (autoFocus) "?focus=1" else ""))
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP)
            .putExtra(MainActivity.EXTRA_NOTE_ID, noteId)
            .putExtra(MainActivity.EXTRA_AUTO_FOCUS, autoFocus)
            .apply { if (attachmentAction != null) putExtra(MainActivity.EXTRA_ATTACHMENT_ACTION, attachmentAction) }

    /** Intent that just brings the app forward. */
    fun openAppIntent(context: Context): Intent =
        Intent(context, MainActivity::class.java).setAction(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP)

    /** Intent for the trampoline that performs [action] (used by shortcuts, widgets, the tile). */
    fun actionIntent(context: Context, action: LaunchAction, folderId: String? = null): Intent =
        Intent(context, ShortcutActivity::class.java)
            .setAction(action.intentAction)
            .setData(Uri.parse("orangenotes://action/${action.name.lowercase()}" + if (folderId.isNullOrEmpty()) "" else "?folder=$folderId"))
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            .apply { if (!folderId.isNullOrEmpty()) putExtra(EXTRA_FOLDER_ID, folderId) }
}
