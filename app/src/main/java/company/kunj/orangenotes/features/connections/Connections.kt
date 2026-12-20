package company.kunj.orangenotes.features.connections

import company.kunj.orangenotes.core.AppGraph
import kotlinx.coroutines.flow.Flow

/*
 * Additional public entry points of the connections feature (beyond the frozen ConnectionsApi.kt contract).
 */

/** Number of distinct notes (not in Recently Deleted) that link to or mention [noteId]. */
fun NoteConnections.observeBacklinkCount(noteId: String): Flow<Int> = AppGraph.db.links().observeIncomingCount(noteId)

/**
 * For "[[Title]]" and the picker's "Create “Title”": the id of an existing note titled [title] (case-insensitive, not
 * deleted, not [excludeId]); otherwise a new note with that title is created in [folderId] and its id returned.
 */
suspend fun NoteConnections.resolveOrCreateNote(title: String, folderId: String, excludeId: String? = null): String =
    ConnectionsEngine.resolveOrCreate(title, folderId, excludeId)

/** Converts the first plain-text mention of [targetId]'s title inside [sourceId] into a real note link. */
suspend fun NoteConnections.linkMention(sourceId: String, targetId: String): Boolean = ConnectionsEngine.linkMention(sourceId, targetId)

/** Re-index one note right away (normally done automatically after every save). */
suspend fun NoteConnections.reindexNote(noteId: String) = ConnectionsEngine.reindex(noteId)

/** Same as [resolveOrCreateNote], callable without importing an extension (used by the editor). */
suspend fun resolveOrCreateLinkedNote(title: String, folderId: String, excludeId: String? = null): String =
    ConnectionsEngine.resolveOrCreate(title, folderId, excludeId)
