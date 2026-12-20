package company.kunj.orangenotes.features.versions

import androidx.compose.runtime.Composable
import company.kunj.orangenotes.core.AppGraph
import company.kunj.orangenotes.core.data.NoteChangeListener
import company.kunj.orangenotes.core.data.NoteEntity
import company.kunj.orangenotes.core.data.NoteVersionEntity
import company.kunj.orangenotes.core.data.VersionReason
import company.kunj.orangenotes.core.model.AttachmentBlock
import company.kunj.orangenotes.core.model.DocumentText
import company.kunj.orangenotes.core.model.NoteDocument
import company.kunj.orangenotes.core.model.newId
import company.kunj.orangenotes.nav.Navigator
import kotlinx.coroutines.flow.Flow

/** CONTRACT for note version history. Signatures are frozen; bodies are stubs until the feature lands. */
object NoteVersions {
    /** Clock (tests replace it). */
    @Volatile var clock: () -> Long = { System.currentTimeMillis() }

    private val dao get() = AppGraph.db.versions()
    private val repo get() = AppGraph.repo
    private var installedOn: Any? = null

    /** Called from OrangeNotesApp.onCreate after AppGraph.init: registers the snapshot NoteChangeListener. */
    fun install() {
        if (!AppGraph.isInitialised) return
        val r = AppGraph.repo
        if (installedOn === r) return
        r.listeners.removeAll { it is SnapshotListener }
        r.listeners += SnapshotListener
        installedOn = r
    }

    /** Takes one automatic snapshot per editing session, keeps locked notes' versions encrypted, cleans up on delete. */
    private object SnapshotListener : NoteChangeListener {
        override suspend fun beforeSave(previous: NoteEntity, newDoc: NoteDocument) {
            val stored = storedDocument(previous) ?: return
            val now = clock()
            if (!SnapshotPolicy.shouldSnapshot(stored, newDoc, dao.latest(previous.id)?.createdAt, now)) return
            write(previous, stored, VersionReason.AUTO, now)
        }

        override suspend fun afterSave(noteId: String, doc: NoteDocument, locked: Boolean) {
            // A note that was just locked: its older plaintext versions get encrypted too.
            if (locked) for (v in dao.plainForNote(noteId)) {
                dao.upsert(v.copy(contentJson = repo.crypto.encrypt(v.contentJson), encrypted = true, title = ""))
            }
        }

        override suspend fun beforeDeletePermanently(noteId: String) = dao.deleteForNote(noteId)
    }

    /** The stored content of [n], decrypted; null when it cannot be read. */
    private fun storedDocument(n: NoteEntity): NoteDocument? {
        if (n.contentJson.isBlank()) return NoteDocument()
        val plain = if (n.locked) {
            // While a note is being locked its row is flagged before the content is encrypted: fall back to the raw JSON.
            runCatching { repo.crypto.decrypt(n.contentJson) }.getOrNull()
                ?: n.contentJson.takeIf { it.trimStart().startsWith("{") }
                ?: return null
        } else n.contentJson
        return NoteDocument.decode(plain)
    }

    private suspend fun write(n: NoteEntity, doc: NoteDocument, reason: VersionReason, now: Long): NoteVersionEntity {
        val json = doc.encode()
        val info = DocumentText.derive(doc)
        val v = NoteVersionEntity(
            id = newId(), noteId = n.id, createdAt = now, noteUpdatedAt = n.updatedAt,
            title = if (n.locked) "" else info.title,
            contentJson = if (n.locked) repo.crypto.encrypt(json) else json,
            encrypted = n.locked, reason = reason, charCount = info.plainText.length,
        )
        dao.upsert(v)
        prune(n.id, now)
        return v
    }

    private suspend fun prune(noteId: String, now: Long) {
        val stamps = dao.stampsForNote(noteId).map { SnapshotPolicy.Stamp(it.id, it.createdAt) }
        for (id in SnapshotPolicy.prune(stamps, now)) dao.delete(id)
    }

    // ---------------------------------------------------------------------------------------------
    // API
    // ---------------------------------------------------------------------------------------------

    /**
     * Snapshots the note's stored content now (Save Version Now, before an import ...). Returns null when the note is
     * missing, empty, unreadable, or identical to its newest version.
     */
    suspend fun snapshotNow(noteId: String, reason: VersionReason = VersionReason.MANUAL): NoteVersionEntity? {
        val n = repo.getNote(noteId) ?: return null
        val doc = storedDocument(n) ?: return null
        if (SnapshotPolicy.isEmpty(doc)) return null
        val latest = dao.latest(noteId)
        if (latest != null && reason != VersionReason.BEFORE_RESTORE && decode(latest)?.blocks == doc.blocks) return null
        return write(n, doc, reason, clock())
    }

    fun observeVersions(noteId: String): Flow<List<NoteVersionEntity>> = dao.observeForNote(noteId)

    /** The version's document (decrypted for locked notes; the caller authenticates first). Null when missing. */
    suspend fun getVersionDocument(versionId: String): NoteDocument? = dao.get(versionId)?.let(::decode)

    fun decode(v: NoteVersionEntity): NoteDocument? =
        if (!v.encrypted) NoteDocument.decode(v.contentJson)
        else runCatching { repo.crypto.decrypt(v.contentJson) }.getOrNull()?.let(NoteDocument::decode)

    /**
     * Replaces the note's content with the version's. The current content is snapshotted first (BEFORE_RESTORE) so the
     * restore can be undone. Attachment blocks whose attachment no longer exists are dropped. Returns false on failure.
     */
    suspend fun restore(versionId: String): Boolean {
        val v = dao.get(versionId) ?: return false
        val doc = decode(v) ?: return false
        val n = repo.getNote(v.noteId) ?: return false
        val current = storedDocument(n)
        if (current != null && current.blocks == doc.blocks) return true
        if (current != null && !SnapshotPolicy.isEmpty(current)) write(n, current, VersionReason.BEFORE_RESTORE, clock())
        val blocks = doc.blocks.filter { b -> b !is AttachmentBlock || repo.getAttachment(b.attachmentId)?.deleted == false }
        repo.saveDocument(v.noteId, NoteDocument(blocks.ifEmpty { NoteDocument.empty().blocks }))
        return true
    }

    suspend fun deleteVersion(versionId: String) = dao.delete(versionId)
}

/** Version history of one note: list by date, preview with changes highlighted, restore / copy. */
@Composable fun VersionHistoryScreen(noteId: String, nav: Navigator) = VersionHistoryImpl(noteId, nav)
