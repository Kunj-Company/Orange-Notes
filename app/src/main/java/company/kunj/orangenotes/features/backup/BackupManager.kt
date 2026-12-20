package company.kunj.orangenotes.features.backup

import androidx.room.withTransaction
import company.kunj.orangenotes.core.AppGraph
import company.kunj.orangenotes.core.data.AppSettings
import company.kunj.orangenotes.core.data.AttachmentEntity
import company.kunj.orangenotes.core.data.AttachmentKind
import company.kunj.orangenotes.core.data.FolderEntity
import company.kunj.orangenotes.core.data.NoteEntity
import company.kunj.orangenotes.core.data.ReminderEntity
import company.kunj.orangenotes.core.data.ReminderRepeat
import company.kunj.orangenotes.core.data.ReminderSource
import company.kunj.orangenotes.core.data.ReminderState
import company.kunj.orangenotes.core.data.SystemFolders
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import java.io.File
import java.io.OutputStream
import java.security.SecureRandom
import java.util.Base64
import java.util.zip.ZipEntry
import java.util.zip.ZipFile
import java.util.zip.ZipOutputStream
import javax.crypto.Cipher
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.PBEKeySpec
import javax.crypto.spec.SecretKeySpec

/**
 * Whole-app backup: one .zip holding `manifest.json`, `data.json` (folders, notes, attachment records, settings) and
 * `attachments/<file>`. Locked notes are re-encrypted with a backup password (PBKDF2-SHA256 + AES-256-GCM), because the
 * device key that protects them in the app cannot leave this phone. Everything else is plain JSON so a backup stays readable.
 */
object BackupManager {
    const val FORMAT = 1
    const val MANIFEST = "manifest.json"
    const val DATA = "data.json"
    const val ATTACHMENT_DIR = "attachments/"
    private const val CHECK_PLAIN = "orange-notes-backup"
    private const val ITERATIONS = 120_000

    internal val json = Json { ignoreUnknownKeys = true; encodeDefaults = true }

    @Serializable
    data class Manifest(
        val format: Int = FORMAT,
        val app: String = "Orange Notes",
        val appVersion: String = "",
        val createdAt: Long = 0,
        val notes: Int = 0,
        val folders: Int = 0,
        val attachments: Int = 0,
        /** Locked notes contained in this backup (0 when they were skipped). */
        val lockedNotes: Int = 0,
        val kdfSalt: String? = null,
        val kdfIterations: Int = 0,
        /** CHECK_PLAIN encrypted with the backup password, to verify the password before importing. */
        val passwordCheck: String? = null,
        val reminders: Int = 0,
    )

    @Serializable
    data class BFolder(
        val id: String, val name: String, val parentId: String? = null, val sortIndex: Int = 0,
        val smartFilterJson: String? = null, val createdAt: Long = 0, val updatedAt: Long = 0,
    )

    @Serializable
    data class BNote(
        val id: String, val folderId: String, val createdAt: Long, val updatedAt: Long,
        val pinned: Boolean = false, val locked: Boolean = false, val deletedAt: Long? = null, val paperStyle: String = "NONE",
        /** Document JSON for unlocked notes. */
        val content: String? = null,
        /** Password-encrypted document JSON for locked notes. */
        val lockedContent: String? = null,
        /** Title kept in clear for locked notes (the app shows it in lists too). */
        val title: String = "",
    )

    @Serializable
    data class BAttachment(
        val id: String, val noteId: String, val kind: String, val fileName: String, val displayName: String = "",
        val mimeType: String = "", val sizeBytes: Long = 0, val width: Int = 0, val height: Int = 0, val durationMs: Long = 0,
        val extraJson: String = "", val createdAt: Long = 0,
    )

    @Serializable
    data class Data(
        val folders: List<BFolder> = emptyList(),
        val notes: List<BNote> = emptyList(),
        val attachments: List<BAttachment> = emptyList(),
        val settings: AppSettings? = null,
        /** Reminders (incl. suggestions and dismissed ones, so they are not suggested again). Absent in older backups. */
        val reminders: List<BReminder> = emptyList(),
    )

    @Serializable
    data class BReminder(
        val id: String, val title: String, val notes: String = "", val noteId: String? = null, val blockId: String? = null,
        val dueAt: Long? = null, val allDay: Boolean = false, val repeat: String = "NONE", val state: String = "ACTIVE",
        val source: String = "MANUAL", val sourceText: String = "", val detectionKey: String? = null, val flagged: Boolean = false,
        val priority: Int = 0, val completedAt: Long? = null, val snoozedUntil: Long? = null, val createdAt: Long = 0, val updatedAt: Long = 0,
    ) {
        fun toEntity() = ReminderEntity(
            id, title, notes, noteId, blockId, dueAt, allDay,
            runCatching { ReminderRepeat.valueOf(repeat) }.getOrDefault(ReminderRepeat.NONE),
            runCatching { ReminderState.valueOf(state) }.getOrDefault(ReminderState.ACTIVE),
            runCatching { ReminderSource.valueOf(source) }.getOrDefault(ReminderSource.MANUAL),
            sourceText, detectionKey, flagged, priority, completedAt, snoozedUntil, createdAt, updatedAt,
        )
        companion object {
            fun of(r: ReminderEntity) = BReminder(
                r.id, r.title, r.notes, r.noteId, r.blockId, r.dueAt, r.allDay, r.repeat.name, r.state.name, r.source.name,
                r.sourceText, r.detectionKey, r.flagged, r.priority, r.completedAt, r.snoozedUntil, r.createdAt, r.updatedAt,
            )
        }
    }

    data class ExportResult(val notes: Int, val folders: Int, val attachments: Int, val lockedIncluded: Int, val lockedSkipped: Int, val reminders: Int = 0)

    enum class ImportMode { MERGE, REPLACE }

    data class ImportResult(val added: Int, val updated: Int, val unchanged: Int, val lockedSkipped: Int, val folders: Int, val attachments: Int, val reminders: Int = 0)

    class BadBackupException(message: String) : Exception(message)
    class WrongPasswordException : Exception("Incorrect backup password")

    // ------------------------------------------------------------------ export

    suspend fun countLocked(): Int = AppGraph.db.notes().all().count { it.locked }

    /**
     * Writes a backup to [out]. Locked notes are included only when [password] is given (the caller must have authenticated
     * the user first); otherwise they are left out. Notes in Recently Deleted are included and keep their deletion date.
     */
    suspend fun export(out: OutputStream, appVersion: String, password: CharArray?): ExportResult = withContext(Dispatchers.IO) {
        val repo = AppGraph.repo
        val folders = AppGraph.db.folders().all()
        val notes = AppGraph.db.notes().all()
        val atts = AppGraph.db.attachments().all()
        val settings = AppGraph.settings.flow.first()
        val reminders = AppGraph.db.reminders().all().filter { !it.deleted }.map { BReminder.of(it) }

        val salt = password?.let { ByteArray(16).also { SecureRandom().nextBytes(it) } }
        val key = if (password != null && salt != null) deriveKey(password, salt, ITERATIONS) else null

        var lockedIncluded = 0; var lockedSkipped = 0
        val bNotes = ArrayList<BNote>()
        for (n in notes) {
            if (n.locked) {
                if (key == null) { lockedSkipped++; continue }
                val plain = repo.crypto.decrypt(n.contentJson)
                bNotes += n.toB(content = null, lockedContent = encrypt(key, plain))
                lockedIncluded++
            } else bNotes += n.toB(content = n.contentJson, lockedContent = null)
        }
        val keptIds = bNotes.mapTo(HashSet()) { it.id }
        val bAtts = atts.filter { it.noteId in keptIds && repo.attachmentFile(it).isFile }.map { it.toB() }
        val bFolders = folders.map { it.toB() }

        val manifest = Manifest(
            appVersion = appVersion, createdAt = System.currentTimeMillis(),
            notes = bNotes.size, folders = bFolders.size, attachments = bAtts.size, lockedNotes = lockedIncluded, reminders = reminders.size,
            kdfSalt = salt?.let { b64(it) }, kdfIterations = if (key != null) ITERATIONS else 0,
            passwordCheck = key?.let { encrypt(it, CHECK_PLAIN) },
        )
        ZipOutputStream(out.buffered()).use { zip ->
            zip.putNextEntry(ZipEntry(MANIFEST)); zip.write(json.encodeToString(Manifest.serializer(), manifest).toByteArray()); zip.closeEntry()
            zip.putNextEntry(ZipEntry(DATA)); zip.write(json.encodeToString(Data.serializer(), Data(bFolders, bNotes, bAtts, settings, reminders)).toByteArray()); zip.closeEntry()
            for (a in bAtts) {
                val f = File(repo.attachmentsDir, a.fileName)
                zip.putNextEntry(ZipEntry(ATTACHMENT_DIR + a.fileName).apply { method = ZipEntry.DEFLATED })
                f.inputStream().use { it.copyTo(zip) }
                zip.closeEntry()
            }
        }
        ExportResult(bNotes.size, bFolders.size, bAtts.size, lockedIncluded, lockedSkipped, reminders.size)
    }

    // ------------------------------------------------------------------ import

    /** Reads the manifest of a backup file; throws [BadBackupException] if it is not an Orange Notes backup. */
    fun inspect(file: File): Manifest = runCatching {
        ZipFile(file).use { zip ->
            val e = zip.getEntry(MANIFEST) ?: throw BadBackupException("This file isn't an Orange Notes backup.")
            val m = json.decodeFromString(Manifest.serializer(), zip.getInputStream(e).bufferedReader().readText())
            if (m.format > FORMAT) throw BadBackupException("This backup was made by a newer version of Orange Notes. Update the app and try again.")
            if (zip.getEntry(DATA) == null) throw BadBackupException("This backup is incomplete.")
            m
        }
    }.getOrElse { if (it is BadBackupException) throw it else throw BadBackupException("This file isn't an Orange Notes backup.") }

    /** True when [password] opens the locked notes of the backup described by [m]. */
    fun checkPassword(m: Manifest, password: CharArray): Boolean {
        val salt = m.kdfSalt ?: return false
        val check = m.passwordCheck ?: return false
        return runCatching { decrypt(deriveKey(password, unb64(salt), m.kdfIterations), check) == CHECK_PLAIN }.getOrDefault(false)
    }

    /**
     * Imports [file]. MERGE adds notes that are new and replaces ones that are older here than in the backup; REPLACE first
     * deletes every note, folder and attachment on this phone and also restores settings. Locked notes are imported (and
     * re-locked with this phone's key) only when [password] is correct; otherwise they are skipped.
     */
    suspend fun import(file: File, mode: ImportMode, password: CharArray?): ImportResult = withContext(Dispatchers.IO) {
        val m = inspect(file)
        val repo = AppGraph.repo
        val db = AppGraph.db
        ZipFile(file).use { zip ->
            val data = json.decodeFromString(Data.serializer(), zip.getInputStream(zip.getEntry(DATA)).bufferedReader().readText())
            val key = if (password != null && m.kdfSalt != null && checkPassword(m, password)) deriveKey(password, unb64(m.kdfSalt), m.kdfIterations) else null
            if (password != null && m.lockedNotes > 0 && key == null) throw WrongPasswordException()

            if (mode == ImportMode.REPLACE) {
                for (n in db.notes().all()) repo.deletePermanently(n.id)
                for (f in db.folders().all()) if (f.id != SystemFolders.NOTES && f.id != SystemFolders.QUICK_NOTES) db.folders().deleteHard(f.id)
                for (r in db.reminders().allIncludingDeleted()) company.kunj.orangenotes.features.reminders.ReminderAlarms.cancel(r.id)
                db.reminders().deleteAllHard()
                data.settings?.let { s -> AppGraph.settings.update { s.copy(seeded = true) } }
            }
            repo.ensureSeeded()

            var folders = 0
            db.withTransaction {
                val existing = db.folders().all().associateBy { it.id }
                val known = existing.keys + data.folders.map { it.id }
                for (bf in data.folders) {
                    val cur = existing[bf.id]
                    if (bf.id == SystemFolders.NOTES || bf.id == SystemFolders.QUICK_NOTES) continue
                    if (cur != null && cur.updatedAt >= bf.updatedAt) continue
                    val parent = bf.parentId?.takeIf { it in known && it != bf.id }
                    db.folders().upsert(FolderEntity(bf.id, bf.name, parent, bf.sortIndex, bf.smartFilterJson, bf.createdAt, bf.updatedAt))
                    folders++
                }
            }

            val folderIds = db.folders().all().filter { it.smartFilterJson == null }.mapTo(HashSet()) { it.id }
            var added = 0; var updated = 0; var unchanged = 0; var lockedSkipped = 0
            val importedNoteIds = HashSet<String>()
            for (bn in data.notes) {
                val docJson: String = when {
                    !bn.locked -> bn.content ?: continue
                    key == null || bn.lockedContent == null -> { lockedSkipped++; continue }
                    else -> runCatching { decrypt(key, bn.lockedContent) }.getOrNull() ?: run { lockedSkipped++; null } ?: continue
                }
                val cur = db.notes().get(bn.id)
                if (cur != null && cur.updatedAt >= bn.updatedAt) { unchanged++; continue }
                val folderId = bn.folderId.takeIf { it in folderIds } ?: SystemFolders.NOTES
                // Insert unlocked first so saveDocument derives title/snippet/search text, then lock with this phone's key.
                db.notes().insert(
                    NoteEntity(
                        id = bn.id, folderId = folderId, contentJson = docJson, createdAt = bn.createdAt, updatedAt = bn.updatedAt,
                        pinned = bn.pinned, locked = false, deletedAt = bn.deletedAt, paperStyle = bn.paperStyle,
                    )
                )
                if (cur == null) added++ else updated++
                importedNoteIds += bn.id
            }

            var attachments = 0
            val dir = repo.attachmentsDir
            for (ba in data.attachments) {
                if (ba.noteId !in importedNoteIds) continue
                val safe = File(ba.fileName).name
                if (safe != ba.fileName || safe.isBlank() || safe.startsWith(".")) continue
                val entry = zip.getEntry(ATTACHMENT_DIR + safe) ?: continue
                val target = File(dir, safe)
                zip.getInputStream(entry).use { i -> target.outputStream().use { o -> i.copyTo(o) } }
                val kind = runCatching { AttachmentKind.valueOf(ba.kind) }.getOrDefault(AttachmentKind.FILE)
                db.attachments().upsert(
                    AttachmentEntity(ba.id, ba.noteId, kind, safe, ba.displayName, ba.mimeType, target.length(), ba.width, ba.height, ba.durationMs, ba.extraJson, ba.createdAt)
                )
                attachments++
            }

            // Derive list/search fields now that attachments exist, keep the backup's edit date, then re-lock.
            for (bn in data.notes) {
                if (bn.id !in importedNoteIds) continue
                val doc = repo.getDocument(bn.id)
                repo.saveDocument(bn.id, doc, touch = false)
                if (bn.locked) repo.setLocked(bn.id, true)
            }
            // Reminders: newer copy wins (MERGE); links to notes that did not come over are dropped.
            var reminders = 0
            for (br in data.reminders) {
                val cur = db.reminders().get(br.id)
                if (cur != null && cur.updatedAt >= br.updatedAt) continue
                val linked = br.noteId?.let { db.notes().get(it) } != null
                val r = (if (linked) br else br.copy(noteId = null, blockId = null)).toEntity()
                db.reminders().upsert(r)
                company.kunj.orangenotes.features.reminders.ReminderAlarms.schedule(r)
                reminders++
            }
            ImportResult(added, updated, unchanged, lockedSkipped, folders, attachments, reminders)
        }
    }

    // ------------------------------------------------------------------ helpers

    private fun NoteEntity.toB(content: String?, lockedContent: String?) =
        BNote(id, folderId, createdAt, updatedAt, pinned, locked, deletedAt, paperStyle, content, lockedContent, title)

    private fun FolderEntity.toB() = BFolder(id, name, parentId, sortIndex, smartFilterJson, createdAt, updatedAt)

    private fun AttachmentEntity.toB() =
        BAttachment(id, noteId, kind.name, fileName, displayName, mimeType, sizeBytes, width, height, durationMs, extraJson, createdAt)

    internal fun deriveKey(password: CharArray, salt: ByteArray, iterations: Int): SecretKeySpec {
        val spec = PBEKeySpec(password, salt, iterations, 256)
        val bytes = SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256").generateSecret(spec).encoded
        spec.clearPassword()
        return SecretKeySpec(bytes, "AES")
    }

    internal fun encrypt(key: SecretKeySpec, plain: String): String {
        val iv = ByteArray(12).also { SecureRandom().nextBytes(it) }
        val c = Cipher.getInstance("AES/GCM/NoPadding").apply { init(Cipher.ENCRYPT_MODE, key, GCMParameterSpec(128, iv)) }
        return b64(iv + c.doFinal(plain.toByteArray()))
    }

    internal fun decrypt(key: SecretKeySpec, data: String): String {
        val all = unb64(data)
        val c = Cipher.getInstance("AES/GCM/NoPadding").apply { init(Cipher.DECRYPT_MODE, key, GCMParameterSpec(128, all, 0, 12)) }
        return String(c.doFinal(all, 12, all.size - 12))
    }

    private fun b64(b: ByteArray) = Base64.getEncoder().encodeToString(b)
    private fun unb64(s: String) = Base64.getDecoder().decode(s)

    /** Suggested file name, e.g. "Orange Notes Backup 2026-12-20.zip". */
    fun suggestedFileName(now: java.time.LocalDate = java.time.LocalDate.now()) = "Orange Notes Backup $now.zip"
}
