package company.kunj.orangenotes.core.data

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.Fts4
import androidx.room.Index
import androidx.room.PrimaryKey
import kotlinx.serialization.Serializable

object SystemFolders {
    /** The default folder ("Notes"). Always exists, cannot be deleted or renamed. */
    const val NOTES = "system-notes"
    /** Quick Notes folder. Always exists. */
    const val QUICK_NOTES = "system-quick-notes"
    /** Daily Notes folder (one note per day, see features/capture DailyNotes). Seeded with the others. */
    const val DAILY = "system-daily-notes"
    /** System folders cannot be renamed, moved or deleted. */
    val ALL = setOf(NOTES, QUICK_NOTES, DAILY)
}

@Entity(tableName = "folders", indices = [Index("parentId")])
data class FolderEntity(
    @PrimaryKey val id: String,
    val name: String,
    val parentId: String? = null,
    val sortIndex: Int = 0,
    /** Non-null = Smart Folder; JSON of [SmartFilter]. Smart folders hold no notes of their own. */
    val smartFilterJson: String? = null,
    val createdAt: Long,
    val updatedAt: Long,
    /** Tombstone for future sync. */
    val deleted: Boolean = false,
)

@Entity(tableName = "notes", indices = [Index("folderId"), Index("updatedAt"), Index("deletedAt")])
data class NoteEntity(
    @PrimaryKey val id: String,
    val folderId: String = SystemFolders.NOTES,
    val title: String = "",
    val snippet: String = "",
    /** Searchable text. Empty while the note is locked. */
    val plainText: String = "",
    /** [company.kunj.orangenotes.core.model.NoteDocument] JSON; ciphertext (see NoteCrypto) while locked == true. */
    val contentJson: String = "",
    val createdAt: Long,
    val updatedAt: Long,
    val pinned: Boolean = false,
    val locked: Boolean = false,
    /** Non-null = in Recently Deleted since this time (purged after 30 days). */
    val deletedAt: Long? = null,
    /** Comma-wrapped tags as typed (compare case-insensitively), e.g. ",work,ideas," ("" when none) so LIKE '%,work,%' works. */
    val tags: String = "",
    /** Comma-wrapped attachment kinds present, e.g. ",IMAGE,AUDIO,". */
    val attachmentKinds: String = "",
    val checkedCount: Int = 0,
    val uncheckedCount: Int = 0,
    val hasTable: Boolean = false,
    /** Attachment id used as the list / gallery thumbnail (first image, scan or drawing), if any. */
    val thumbnailAttachmentId: String? = null,
    /** Per-note "Lines & Grids": one of [PaperStyle] names. */
    val paperStyle: String = "NONE",
    /** Monotonic local revision, bumped on every write; for future sync. */
    val revision: Long = 0,
)

/** Row projection for lists: everything except the heavy content column. */
data class NoteSummary(
    val id: String,
    val folderId: String,
    val title: String,
    val snippet: String,
    val createdAt: Long,
    val updatedAt: Long,
    val pinned: Boolean,
    val locked: Boolean,
    val deletedAt: Long?,
    val tags: String,
    val attachmentKinds: String,
    val checkedCount: Int,
    val uncheckedCount: Int,
    val hasTable: Boolean,
    val thumbnailAttachmentId: String?,
) {
    val tagList: List<String> get() = tags.split(',').filter { it.isNotEmpty() }
    val attachmentKindList: List<String> get() = attachmentKinds.split(',').filter { it.isNotEmpty() }
}

@Fts4(contentEntity = NoteEntity::class)
@Entity(tableName = "notes_fts")
data class NoteFts(val title: String, val plainText: String)

enum class AttachmentKind { IMAGE, VIDEO, AUDIO, SCAN, DRAWING, FILE }

@Entity(tableName = "attachments", indices = [Index("noteId")])
data class AttachmentEntity(
    @PrimaryKey val id: String,
    val noteId: String,
    val kind: AttachmentKind,
    /** File name inside filesDir/attachments/ (the binary: jpg, mp4, m4a, pdf, png for a drawing's render, any file). */
    val fileName: String,
    val displayName: String = "",
    val mimeType: String = "",
    val sizeBytes: Long = 0,
    val width: Int = 0,
    val height: Int = 0,
    val durationMs: Long = 0,
    /** Free-form JSON owned by the attachments feature: drawing strokes, audio transcript, scan page count ... */
    val extraJson: String = "",
    val createdAt: Long,
    @ColumnInfo(defaultValue = "0") val deleted: Boolean = false,
)

enum class PaperStyle { NONE, LINES_SMALL, LINES_MEDIUM, LINES_LARGE, GRID_SMALL, GRID_MEDIUM, GRID_LARGE }

enum class TagMatch { ANY, ALL }
enum class ChecklistFilter { OFF, ANY, UNCHECKED, CHECKED }
enum class DateFilterMode { OFF, TODAY, YESTERDAY, LAST_7_DAYS, LAST_30_DAYS, LAST_3_MONTHS, LAST_12_MONTHS }
enum class TriState { OFF, INCLUDE, EXCLUDE }

/** Smart Folder rules; a note must match every enabled rule (or any, when matchAll == false). */
@Serializable
data class SmartFilter(
    val matchAll: Boolean = true,
    val tags: List<String> = emptyList(),
    val tagMatch: TagMatch = TagMatch.ANY,
    val created: DateFilterMode = DateFilterMode.OFF,
    val edited: DateFilterMode = DateFilterMode.OFF,
    val checklists: ChecklistFilter = ChecklistFilter.OFF,
    /** Empty = off; otherwise note must contain an attachment of one of these kinds ("ANY" = any kind). */
    val attachmentKinds: List<String> = emptyList(),
    val folderIds: List<String> = emptyList(),
    val quickNotes: TriState = TriState.OFF,
    val pinned: TriState = TriState.OFF,
    val locked: TriState = TriState.OFF,
)
