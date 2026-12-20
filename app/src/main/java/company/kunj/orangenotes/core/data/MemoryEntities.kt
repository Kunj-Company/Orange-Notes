package company.kunj.orangenotes.core.data

import androidx.room.Dao
import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey
import androidx.room.Query
import androidx.room.Upsert
import kotlinx.coroutines.flow.Flow

enum class ReminderRepeat { NONE, DAILY, WEEKDAYS, WEEKLY, MONTHLY, YEARLY }
enum class ReminderSource { MANUAL, DETECTED }
/** SUGGESTED = found in a note, waiting for the user to accept; ACTIVE = scheduled / open; DONE = completed; DISMISSED = suggestion rejected. */
enum class ReminderState { SUGGESTED, ACTIVE, DONE, DISMISSED }

@Entity(tableName = "reminders", indices = [Index("noteId"), Index("dueAt"), Index("state"), Index("detectionKey")])
data class ReminderEntity(
    @PrimaryKey val id: String,
    val title: String,
    val notes: String = "",
    /** Note it came from / belongs to (null = standalone reminder). */
    val noteId: String? = null,
    /** Paragraph (TextBlock id) inside the note it came from, if any. */
    val blockId: String? = null,
    /** Epoch millis; null = no date (a plain task). For allDay reminders: local midnight of that day. */
    val dueAt: Long? = null,
    val allDay: Boolean = false,
    val repeat: ReminderRepeat = ReminderRepeat.NONE,
    val state: ReminderState = ReminderState.ACTIVE,
    val source: ReminderSource = ReminderSource.MANUAL,
    /** The phrase in the note that produced a detected reminder, e.g. "tomorrow at 5pm". */
    val sourceText: String = "",
    /** Stable key of a detected phrase (note + paragraph + normalised text) so accepted/dismissed suggestions are not re-suggested. */
    val detectionKey: String? = null,
    val flagged: Boolean = false,
    val priority: Int = 0,
    val completedAt: Long? = null,
    val snoozedUntil: Long? = null,
    val createdAt: Long,
    val updatedAt: Long,
    /** Tombstone for future sync. */
    val deleted: Boolean = false,
)

enum class VersionReason { AUTO, MANUAL, BEFORE_RESTORE, BEFORE_IMPORT }

@Entity(tableName = "note_versions", indices = [Index(value = ["noteId", "createdAt"])])
data class NoteVersionEntity(
    @PrimaryKey val id: String,
    val noteId: String,
    /** When this snapshot was taken. */
    val createdAt: Long,
    /** The note's updatedAt at the time of the snapshot (i.e. when this content was last edited). */
    val noteUpdatedAt: Long,
    val title: String,
    /** NoteDocument JSON; encrypted with NotesRepository.crypto when [encrypted] (the note was locked). */
    val contentJson: String,
    val encrypted: Boolean = false,
    val reason: VersionReason = VersionReason.AUTO,
    val charCount: Int = 0,
)

/** Basic queries. Feature owners may ADD queries here; entity changes need the lead. */
@Dao
interface RemindersDao {
    @Query("SELECT * FROM reminders WHERE deleted = 0 ORDER BY CASE WHEN dueAt IS NULL THEN 1 ELSE 0 END, dueAt, createdAt")
    fun observeAll(): Flow<List<ReminderEntity>>
    @Query("SELECT * FROM reminders WHERE deleted = 0 AND noteId = :noteId ORDER BY dueAt")
    fun observeForNote(noteId: String): Flow<List<ReminderEntity>>
    @Query("SELECT * FROM reminders WHERE deleted = 0") suspend fun all(): List<ReminderEntity>
    @Query("SELECT * FROM reminders WHERE id = :id") suspend fun get(id: String): ReminderEntity?
    @Query("SELECT * FROM reminders WHERE detectionKey = :key LIMIT 1") suspend fun byDetectionKey(key: String): ReminderEntity?
    @Query("SELECT * FROM reminders WHERE noteId = :noteId") suspend fun forNote(noteId: String): List<ReminderEntity>
    @Upsert suspend fun upsert(r: ReminderEntity)
    @Query("DELETE FROM reminders WHERE id = :id") suspend fun deleteHard(id: String)
}

@Dao
interface VersionsDao {
    @Query("SELECT * FROM note_versions WHERE noteId = :noteId ORDER BY createdAt DESC") fun observeForNote(noteId: String): Flow<List<NoteVersionEntity>>
    @Query("SELECT * FROM note_versions WHERE noteId = :noteId ORDER BY createdAt DESC") suspend fun forNote(noteId: String): List<NoteVersionEntity>
    @Query("SELECT * FROM note_versions WHERE noteId = :noteId ORDER BY createdAt DESC LIMIT 1") suspend fun latest(noteId: String): NoteVersionEntity?
    @Query("SELECT * FROM note_versions WHERE id = :id") suspend fun get(id: String): NoteVersionEntity?
    @Upsert suspend fun upsert(v: NoteVersionEntity)
    @Query("DELETE FROM note_versions WHERE id = :id") suspend fun delete(id: String)
    @Query("DELETE FROM note_versions WHERE noteId = :noteId") suspend fun deleteForNote(noteId: String)
}

enum class LinkKind {
    /** An explicit note link (LINK span "orangenotes://note/<id>", e.g. from ">>" or "[[Title]]"). */
    LINK,
    /** The source note mentions the target note's title in plain text (automatic backlink). */
    MENTION,
}

/** Directed edge source -> target, maintained by the connections feature whenever a note is saved. */
@Entity(tableName = "note_links", primaryKeys = ["sourceId", "targetId", "kind"], indices = [Index("targetId")])
data class NoteLinkEntity(val sourceId: String, val targetId: String, val kind: LinkKind, val createdAt: Long)

@Dao
interface LinksDao {
    @Query("SELECT * FROM note_links WHERE targetId = :noteId") fun observeIncoming(noteId: String): Flow<List<NoteLinkEntity>>
    @Query("SELECT * FROM note_links WHERE sourceId = :noteId") fun observeOutgoing(noteId: String): Flow<List<NoteLinkEntity>>
    @Query("SELECT * FROM note_links WHERE sourceId = :noteId") suspend fun outgoing(noteId: String): List<NoteLinkEntity>
    @Query("SELECT * FROM note_links") suspend fun all(): List<NoteLinkEntity>
    @Query("DELETE FROM note_links WHERE sourceId = :noteId") suspend fun deleteOutgoing(noteId: String)
    @Query("DELETE FROM note_links WHERE sourceId = :noteId OR targetId = :noteId") suspend fun deleteForNote(noteId: String)
    @androidx.room.Insert(onConflict = androidx.room.OnConflictStrategy.REPLACE) suspend fun insertAll(links: List<NoteLinkEntity>)
}
