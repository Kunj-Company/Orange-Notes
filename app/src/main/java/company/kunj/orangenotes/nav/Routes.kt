package company.kunj.orangenotes.nav

import company.kunj.orangenotes.core.data.NoteFilter
import kotlinx.serialization.Serializable

/** Type-safe navigation routes. */
@Serializable data object FoldersRoute

/** kind: ALL | FOLDER | TAGS | SMART | DELETED. arg: folder id, or comma-separated tag names. */
@Serializable data class NotesListRoute(val kind: String, val arg: String = "", val title: String = "")

/** autoFocus = open with keyboard up (new note). */
@Serializable data class EditorRoute(val noteId: String, val autoFocus: Boolean = false)

@Serializable data object SettingsRoute
@Serializable data object AboutRoute
@Serializable data object RemindersRoute
@Serializable data class VersionHistoryRoute(val noteId: String)
@Serializable data object TimelineRoute
@Serializable data object ThemesRoute
@Serializable data object AttachmentsBrowserRoute

/** Full-screen drawing canvas. attachmentId empty = new drawing appended to the note. */
@Serializable data class DrawingRoute(val noteId: String, val attachmentId: String = "")

fun NoteFilter.toRoute(title: String = ""): NotesListRoute = when (this) {
    NoteFilter.All -> NotesListRoute("ALL", title = title)
    is NoteFilter.Folder -> NotesListRoute("FOLDER", folderId, title)
    is NoteFilter.Tags -> NotesListRoute("TAGS", names.joinToString(","), title)
    is NoteFilter.Smart -> NotesListRoute("SMART", folderId, title)
    NoteFilter.RecentlyDeleted -> NotesListRoute("DELETED", title = title)
}

fun NotesListRoute.toFilter(): NoteFilter = when (kind) {
    "FOLDER" -> NoteFilter.Folder(arg)
    "TAGS" -> NoteFilter.Tags(arg.split(',').filter { it.isNotEmpty() })
    "SMART" -> NoteFilter.Smart(arg)
    "DELETED" -> NoteFilter.RecentlyDeleted
    else -> NoteFilter.All
}

/** Navigation actions handed to every screen. */
class Navigator(
    val back: () -> Unit,
    val openList: (NoteFilter, String) -> Unit,
    val openNote: (noteId: String, autoFocus: Boolean) -> Unit,
    val openSettings: () -> Unit,
    val openAttachmentsBrowser: () -> Unit,
    val openDrawing: (noteId: String, attachmentId: String) -> Unit,
    val openAbout: () -> Unit = {},
    val openReminders: () -> Unit = {},
    val openVersionHistory: (noteId: String) -> Unit = {},
    val openTimeline: () -> Unit = {},
    val openThemes: () -> Unit = {},
)
