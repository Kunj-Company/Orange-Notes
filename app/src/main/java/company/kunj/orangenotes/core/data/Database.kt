package company.kunj.orangenotes.core.data

import androidx.room.AutoMigration
import androidx.room.Dao
import androidx.room.Database
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.RoomDatabase
import androidx.room.TypeConverter
import androidx.room.TypeConverters
import androidx.room.Update
import androidx.room.Upsert
import kotlinx.coroutines.flow.Flow

private const val SUMMARY = "id, folderId, title, snippet, createdAt, updatedAt, pinned, locked, deletedAt, tags, " +
    "attachmentKinds, checkedCount, uncheckedCount, hasTable, thumbnailAttachmentId"

data class FolderCount(val folderId: String, val count: Int)

@Dao
interface NotesDao {
    @Query("SELECT $SUMMARY FROM notes WHERE deletedAt IS NULL")
    fun observeActive(): Flow<List<NoteSummary>>

    @Query("SELECT $SUMMARY FROM notes WHERE deletedAt IS NOT NULL ORDER BY deletedAt DESC")
    fun observeDeleted(): Flow<List<NoteSummary>>

    @Query("SELECT * FROM notes WHERE id = :id") suspend fun get(id: String): NoteEntity?
    @Query("SELECT * FROM notes WHERE id = :id") fun observe(id: String): Flow<NoteEntity?>
    @Query("SELECT $SUMMARY FROM notes WHERE id = :id") suspend fun summary(id: String): NoteSummary?
    @Query("SELECT * FROM notes") suspend fun all(): List<NoteEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE) suspend fun insert(note: NoteEntity)
    @Update suspend fun update(note: NoteEntity)
    @Query("DELETE FROM notes WHERE id = :id") suspend fun deleteHard(id: String)
    @Query("SELECT id FROM notes WHERE deletedAt IS NOT NULL AND deletedAt < :before") suspend fun expired(before: Long): List<String>
    @Query("SELECT id FROM notes WHERE folderId IN (:folderIds)") suspend fun idsInFolders(folderIds: List<String>): List<String>

    @Query("SELECT folderId, COUNT(*) AS count FROM notes WHERE deletedAt IS NULL GROUP BY folderId")
    fun observeFolderCounts(): Flow<List<FolderCount>>

    @Query("SELECT COUNT(*) FROM notes WHERE deletedAt IS NOT NULL") fun observeDeletedCount(): Flow<Int>

    /** FTS search over title + text of non-deleted notes. [match] is an FTS4 MATCH expression. */
    @Query(
        "SELECT n.id, n.folderId, n.title, n.snippet, n.createdAt, n.updatedAt, n.pinned, n.locked, n.deletedAt, n.tags, " +
            "n.attachmentKinds, n.checkedCount, n.uncheckedCount, n.hasTable, n.thumbnailAttachmentId " +
            "FROM notes n JOIN notes_fts f ON n.rowid = f.rowid WHERE notes_fts MATCH :match AND n.deletedAt IS NULL " +
            "ORDER BY n.updatedAt DESC LIMIT 200"
    )
    suspend fun search(match: String): List<NoteSummary>
}

@Dao
interface FoldersDao {
    @Query("SELECT * FROM folders WHERE deleted = 0 ORDER BY sortIndex, name COLLATE NOCASE") fun observeAll(): Flow<List<FolderEntity>>
    @Query("SELECT * FROM folders WHERE deleted = 0") suspend fun all(): List<FolderEntity>
    @Query("SELECT * FROM folders WHERE id = :id") suspend fun get(id: String): FolderEntity?
    @Upsert suspend fun upsert(folder: FolderEntity)
    @Query("DELETE FROM folders WHERE id = :id") suspend fun deleteHard(id: String)
}

@Dao
interface AttachmentsDao {
    @Query("SELECT * FROM attachments WHERE id = :id") suspend fun get(id: String): AttachmentEntity?
    @Query("SELECT * FROM attachments WHERE deleted = 0") suspend fun all(): List<AttachmentEntity>
    @Query("SELECT * FROM attachments WHERE id = :id") fun observe(id: String): Flow<AttachmentEntity?>
    @Query("SELECT * FROM attachments WHERE noteId = :noteId AND deleted = 0") suspend fun forNote(noteId: String): List<AttachmentEntity>
    @Query("SELECT * FROM attachments WHERE noteId = :noteId AND deleted = 0") fun observeForNote(noteId: String): Flow<List<AttachmentEntity>>
    @Query(
        "SELECT a.* FROM attachments a JOIN notes n ON n.id = a.noteId " +
            "WHERE a.deleted = 0 AND n.deletedAt IS NULL AND n.locked = 0 ORDER BY a.createdAt DESC"
    )
    fun observeAllVisible(): Flow<List<AttachmentEntity>>
    @Upsert suspend fun upsert(a: AttachmentEntity)
    @Query("DELETE FROM attachments WHERE id = :id") suspend fun deleteHard(id: String)
}

class Converters {
    @TypeConverter fun kindToString(k: AttachmentKind): String = k.name
    @TypeConverter fun stringToKind(s: String): AttachmentKind = runCatching { AttachmentKind.valueOf(s) }.getOrDefault(AttachmentKind.FILE)
}

@Database(
    entities = [NoteEntity::class, NoteFts::class, FolderEntity::class, AttachmentEntity::class, ReminderEntity::class, NoteVersionEntity::class, NoteLinkEntity::class],
    version = 2,
    exportSchema = true,
    autoMigrations = [AutoMigration(from = 1, to = 2)],
)
@TypeConverters(Converters::class)
abstract class OrangeDatabase : RoomDatabase() {
    abstract fun notes(): NotesDao
    abstract fun folders(): FoldersDao
    abstract fun attachments(): AttachmentsDao
    abstract fun reminders(): RemindersDao
    abstract fun versions(): VersionsDao
    abstract fun links(): LinksDao
}
