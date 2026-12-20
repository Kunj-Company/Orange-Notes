package company.kunj.orangenotes.core.data

import android.content.Context
import android.net.Uri
import androidx.room.withTransaction
import company.kunj.orangenotes.core.model.AttachmentBlock
import company.kunj.orangenotes.core.model.DocumentText
import company.kunj.orangenotes.core.model.NoteDocument
import company.kunj.orangenotes.core.model.ParagraphStyle
import company.kunj.orangenotes.core.model.Span
import company.kunj.orangenotes.core.model.TextBlock
import company.kunj.orangenotes.core.model.newId
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import java.io.File
import java.util.Calendar

/** What a notes list shows. */
sealed interface NoteFilter {
    /** Every non-deleted note in every folder ("All Notes"). */
    data object All : NoteFilter
    data class Folder(val folderId: String, val includeSubfolders: Boolean = false) : NoteFilter
    /** Notes carrying any (matchAll=false) or all of the given tags. Empty list = notes with any tag ("All Tags"). */
    data class Tags(val names: List<String>, val matchAll: Boolean = true) : NoteFilter
    /** A Smart Folder, by folder id. */
    data class Smart(val folderId: String) : NoteFilter
    data object RecentlyDeleted : NoteFilter
}

/** Encrypts the content of locked notes. The security feature installs a Keystore-backed implementation. */
interface NoteCrypto {
    fun encrypt(plain: String): String
    fun decrypt(cipher: String): String
}

object PassthroughCrypto : NoteCrypto {
    override fun encrypt(plain: String) = plain
    override fun decrypt(cipher: String) = cipher
}

data class FolderNode(val folder: FolderEntity, val depth: Int, val noteCount: Int, val hasChildren: Boolean) {
    val isSmart get() = folder.smartFilterJson != null
    val isSystem get() = folder.id in SystemFolders.ALL
}

data class TagInfo(val name: String, val noteCount: Int)

/** Hooks other features (version history, reminders) use to follow note changes. Register in NotesRepository.listeners. */
interface NoteChangeListener {
    /** Inside the save transaction, before new content is written. [previous] is the row as stored now. */
    suspend fun beforeSave(previous: NoteEntity, newDoc: NoteDocument) {}
    /** After the save committed. Keep it quick; launch heavy work on AppGraph.appScope. */
    suspend fun afterSave(noteId: String, doc: NoteDocument, locked: Boolean) {}
    /** Inside the transaction, just before a note is permanently deleted. */
    suspend fun beforeDeletePermanently(noteId: String) {}
}

const val RECENTLY_DELETED_DAYS = 30

class NotesRepository(
    private val context: Context,
    private val db: OrangeDatabase,
    private val settings: SettingsStore,
    var crypto: NoteCrypto = PassthroughCrypto,
) {
    private val notes = db.notes()
    private val folders = db.folders()
    private val atts = db.attachments()
    private val json = Json { ignoreUnknownKeys = true; encodeDefaults = false }
    private fun now() = System.currentTimeMillis()

    // ---------- seeding ----------

    suspend fun ensureSeeded() {
        val t = now()
        if (folders.get(SystemFolders.NOTES) == null) folders.upsert(FolderEntity(SystemFolders.NOTES, "Notes", sortIndex = -2, createdAt = t, updatedAt = t))
        if (folders.get(SystemFolders.QUICK_NOTES) == null) folders.upsert(FolderEntity(SystemFolders.QUICK_NOTES, "Quick Notes", sortIndex = -1, createdAt = t, updatedAt = t))
        if (folders.get(SystemFolders.DAILY) == null) folders.upsert(FolderEntity(SystemFolders.DAILY, "Daily Notes", sortIndex = 0, createdAt = t, updatedAt = t))
        purgeExpired()
    }

    // ---------- folders ----------

    fun observeFolders(): Flow<List<FolderEntity>> = folders.observeAll()

    /** Folder tree flattened depth-first with note counts (smart folders get their match count). */
    fun observeFolderTree(): Flow<List<FolderNode>> =
        combine(folders.observeAll(), notes.observeActive()) { fs, ns ->
            val counts = ns.groupingBy { it.folderId }.eachCount()
            val byParent = fs.groupBy { it.parentId }
            val out = ArrayList<FolderNode>()
            fun walk(parent: String?, depth: Int) {
                for (f in byParent[parent].orEmpty()) {
                    val count = f.smartFilterJson?.let { j -> decodeSmart(j)?.let { sf -> ns.count { matches(it, sf) } } } ?: (counts[f.id] ?: 0)
                    out += FolderNode(f, depth, count, byParent[f.id].orEmpty().isNotEmpty())
                    walk(f.id, depth + 1)
                }
            }
            walk(null, 0)
            out
        }

    fun observeDeletedCount(): Flow<Int> = notes.observeDeletedCount()
    suspend fun getFolder(id: String): FolderEntity? = folders.get(id)

    suspend fun createFolder(name: String, parentId: String? = null, smartFilter: SmartFilter? = null): FolderEntity {
        val t = now()
        val f = FolderEntity(newId(), name.trim().ifEmpty { "New Folder" }, parentId, (folders.all().maxOfOrNull { it.sortIndex } ?: 0) + 1,
            smartFilter?.let { json.encodeToString(SmartFilter.serializer(), it) }, t, t)
        folders.upsert(f)
        return f
    }

    suspend fun renameFolder(id: String, name: String) {
        val f = folders.get(id) ?: return
        if (id in SystemFolders.ALL) return
        folders.upsert(f.copy(name = name.trim().ifEmpty { f.name }, updatedAt = now()))
    }

    suspend fun updateSmartFilter(id: String, filter: SmartFilter) {
        val f = folders.get(id) ?: return
        folders.upsert(f.copy(smartFilterJson = json.encodeToString(SmartFilter.serializer(), filter), updatedAt = now()))
    }

    /** Moves a folder under [newParentId] (null = top level). Refuses cycles and system folders. */
    suspend fun moveFolder(id: String, newParentId: String?): Boolean {
        val f = folders.get(id) ?: return false
        if (id in SystemFolders.ALL || newParentId == id) return false
        if (newParentId != null && newParentId in descendantIds(id)) return false
        folders.upsert(f.copy(parentId = newParentId, updatedAt = now()))
        return true
    }

    suspend fun reorderFolders(orderedIds: List<String>) {
        orderedIds.forEachIndexed { i, id -> folders.get(id)?.let { if (it.sortIndex >= 0 || true) folders.upsert(it.copy(sortIndex = if (it.id == SystemFolders.NOTES) -2 else if (it.id == SystemFolders.QUICK_NOTES) -1 else i + 1)) } }
    }

    /** Deletes a folder and its subfolders; their notes go to Recently Deleted (as on iOS). */
    suspend fun deleteFolder(id: String) {
        if (id in SystemFolders.ALL) return
        db.withTransaction {
            val ids = descendantIds(id) + id
            val t = now()
            for (nid in notes.idsInFolders(ids)) notes.get(nid)?.let { n ->
                notes.update(n.copy(folderId = SystemFolders.NOTES, deletedAt = n.deletedAt ?: t, pinned = false, revision = n.revision + 1))
            }
            ids.forEach { folders.deleteHard(it) }
        }
    }

    suspend fun descendantIds(id: String): List<String> {
        val byParent = folders.all().groupBy { it.parentId }
        val out = ArrayList<String>()
        fun walk(p: String) { for (c in byParent[p].orEmpty()) { out += c.id; walk(c.id) } }
        walk(id)
        return out
    }

    fun decodeSmart(jsonStr: String): SmartFilter? = runCatching { json.decodeFromString<SmartFilter>(jsonStr) }.getOrNull()

    // ---------- note lists ----------

    /** Notes for a filter, sorted by the user's Sort By setting. Pinned notes are NOT separated here (UI does that). */
    fun observeNotes(filter: NoteFilter): Flow<List<NoteSummary>> {
        if (filter is NoteFilter.RecentlyDeleted) return notes.observeDeleted()
        return combine(notes.observeActive(), folders.observeAll(), settings.flow) { ns, fs, s ->
            val filtered = when (filter) {
                NoteFilter.All -> ns
                is NoteFilter.Folder -> {
                    val ids = if (filter.includeSubfolders) {
                        val byParent = fs.groupBy { it.parentId }
                        val acc = HashSet<String>(); fun walk(p: String) { acc += p; byParent[p].orEmpty().forEach { walk(it.id) } }
                        walk(filter.folderId); acc
                    } else setOf(filter.folderId)
                    ns.filter { it.folderId in ids }
                }
                is NoteFilter.Tags -> ns.filter { n ->
                    val have = n.tagList.map { it.lowercase() }
                    val want = filter.names.map { it.lowercase() }
                    when {
                        want.isEmpty() -> have.isNotEmpty()
                        filter.matchAll -> have.containsAll(want)
                        else -> want.any { it in have }
                    }
                }
                is NoteFilter.Smart -> {
                    val sf = fs.firstOrNull { it.id == filter.folderId }?.smartFilterJson?.let(::decodeSmart)
                    if (sf == null) emptyList() else ns.filter { matches(it, sf) }
                }
                NoteFilter.RecentlyDeleted -> emptyList()
            }
            sort(filtered, s.sortBy, s.sortDirection)
        }
    }

    fun sort(list: List<NoteSummary>, by: SortBy, dir: SortDirection): List<NoteSummary> {
        val sorted = when (by) {
            SortBy.DATE_EDITED -> list.sortedByDescending { it.updatedAt }
            SortBy.DATE_CREATED -> list.sortedByDescending { it.createdAt }
            SortBy.TITLE -> list.sortedBy { it.title.lowercase() }
        }
        return if (dir == SortDirection.REVERSED) sorted.reversed() else sorted
    }

    fun observeTags(): Flow<List<TagInfo>> = notes.observeActive().map { ns ->
        val counts = LinkedHashMap<String, Pair<String, Int>>()
        for (n in ns) for (t in n.tagList) {
            val k = t.lowercase(); val cur = counts[k]
            counts[k] = (cur?.first ?: t) to ((cur?.second ?: 0) + 1)
        }
        counts.values.map { TagInfo(it.first, it.second) }.sortedBy { it.name.lowercase() }
    }

    fun matches(n: NoteSummary, f: SmartFilter, nowMs: Long = now()): Boolean {
        val checks = ArrayList<Boolean>()
        if (f.tags.isNotEmpty()) {
            val have = n.tagList.map { it.lowercase() }; val want = f.tags.map { it.lowercase() }
            checks += if (f.tagMatch == TagMatch.ALL) have.containsAll(want) else want.any { it in have }
        }
        if (f.created != DateFilterMode.OFF) checks += inRange(n.createdAt, f.created, nowMs)
        if (f.edited != DateFilterMode.OFF) checks += inRange(n.updatedAt, f.edited, nowMs)
        when (f.checklists) {
            ChecklistFilter.OFF -> {}
            ChecklistFilter.ANY -> checks += (n.checkedCount + n.uncheckedCount > 0)
            ChecklistFilter.UNCHECKED -> checks += (n.uncheckedCount > 0)
            ChecklistFilter.CHECKED -> checks += (n.checkedCount > 0 && n.uncheckedCount == 0)
        }
        if (f.attachmentKinds.isNotEmpty()) {
            val have = n.attachmentKindList
            checks += if ("ANY" in f.attachmentKinds) have.isNotEmpty() else f.attachmentKinds.any { it in have }
        }
        if (f.folderIds.isNotEmpty()) checks += (n.folderId in f.folderIds)
        fun tri(t: TriState, v: Boolean) { if (t == TriState.INCLUDE) checks += v else if (t == TriState.EXCLUDE) checks += !v }
        tri(f.quickNotes, n.folderId == SystemFolders.QUICK_NOTES)
        tri(f.pinned, n.pinned)
        tri(f.locked, n.locked)
        if (checks.isEmpty()) return false
        return if (f.matchAll) checks.all { it } else checks.any { it }
    }

    private fun inRange(time: Long, mode: DateFilterMode, nowMs: Long): Boolean {
        val startToday = Calendar.getInstance().apply { timeInMillis = nowMs; set(Calendar.HOUR_OF_DAY, 0); set(Calendar.MINUTE, 0); set(Calendar.SECOND, 0); set(Calendar.MILLISECOND, 0) }.timeInMillis
        val day = 86_400_000L
        return when (mode) {
            DateFilterMode.OFF -> true
            DateFilterMode.TODAY -> time >= startToday
            DateFilterMode.YESTERDAY -> time >= startToday - day && time < startToday
            DateFilterMode.LAST_7_DAYS -> time >= startToday - 6 * day
            DateFilterMode.LAST_30_DAYS -> time >= startToday - 29 * day
            DateFilterMode.LAST_3_MONTHS -> time >= startToday - 90 * day
            DateFilterMode.LAST_12_MONTHS -> time >= startToday - 365 * day
        }
    }

    /** Full-text search (prefix match on every word) over non-deleted, unlocked content; locked notes match by title only. */
    suspend fun search(query: String): List<NoteSummary> {
        val tokens = query.trim().split(Regex("\\s+")).map { it.filter { c -> c.isLetterOrDigit() || c == '_' } }.filter { it.isNotEmpty() }
        if (tokens.isEmpty()) return emptyList()
        return notes.search(tokens.joinToString(" ") { "$it*" })
    }

    // ---------- single note ----------

    fun observeNote(id: String): Flow<NoteEntity?> = notes.observe(id)
    suspend fun getNote(id: String): NoteEntity? = notes.get(id)
    suspend fun getSummary(id: String): NoteSummary? = notes.summary(id)

    /** Decoded document. For a locked note the caller must have authenticated first. */
    suspend fun getDocument(id: String): NoteDocument {
        val n = notes.get(id) ?: return NoteDocument()
        return decodeContent(n)
    }

    private fun decodeContent(n: NoteEntity): NoteDocument =
        NoteDocument.decode(if (n.locked) runCatching { crypto.decrypt(n.contentJson) }.getOrDefault("") else n.contentJson)

    /** Creates an empty note whose first paragraph uses the "New Notes Start With" setting. */
    suspend fun createNote(folderId: String = SystemFolders.NOTES, initial: NoteDocument? = null): NoteEntity {
        val s = settings.flow.first()
        val target = folders.get(folderId)?.takeIf { it.smartFilterJson == null }?.id ?: SystemFolders.NOTES
        val t = now()
        val doc = initial ?: NoteDocument.empty(s.newNotesStartWith)
        val n = NoteEntity(id = newId(), folderId = target, createdAt = t, updatedAt = t, paperStyle = s.defaultPaperStyle.name)
        notes.insert(n)
        saveDocument(n.id, doc, touch = false)
        return notes.get(n.id)!!
    }

    /** Persists the document and refreshes title/snippet/search text/tags/checklist counts/thumbnail. */
    /** Feature hooks (version history, reminder detection). */
    val listeners = java.util.concurrent.CopyOnWriteArrayList<NoteChangeListener>()

    suspend fun saveDocument(id: String, doc: NoteDocument, touch: Boolean = true) {
        var lockedAfter: Boolean? = null
        db.withTransaction {
            val n = notes.get(id) ?: return@withTransaction
            for (l in listeners) runCatching { l.beforeSave(n, doc) }
            val info = DocumentText.derive(doc)
            val present = info.attachmentIds.mapNotNull { atts.get(it) }.filter { !it.deleted }
            val kinds = present.map { it.kind.name }.distinct()
            val thumb = present.firstOrNull { it.kind == AttachmentKind.IMAGE || it.kind == AttachmentKind.SCAN || it.kind == AttachmentKind.DRAWING || it.kind == AttachmentKind.VIDEO }?.id
            val encoded = doc.encode()
            // Text found inside attachments (audio transcripts, OCR of photos and scans) is searchable too.
            val attachmentText = present.mapNotNull { attachmentSearchText(it.extraJson) }.joinToString("\n")
            notes.update(
                n.copy(
                    title = info.title,
                    snippet = if (n.locked) "" else info.snippet,
                    plainText = if (n.locked) "" else if (attachmentText.isEmpty()) info.plainText else info.plainText + "\n" + attachmentText,
                    contentJson = if (n.locked) crypto.encrypt(encoded) else encoded,
                    updatedAt = if (touch) now() else n.updatedAt,
                    tags = wrap(info.tags), attachmentKinds = wrap(kinds),
                    checkedCount = info.checkedCount, uncheckedCount = info.uncheckedCount, hasTable = info.hasTable,
                    thumbnailAttachmentId = thumb, revision = n.revision + 1,
                )
            )
            lockedAfter = n.locked
        }
        val locked = lockedAfter ?: return
        for (l in listeners) runCatching { l.afterSave(id, doc, locked) }
    }

    /** "transcript" and "ocrText" string fields of an attachment's extraJson, if present. */
    private fun attachmentSearchText(extraJson: String): String? {
        if (extraJson.isBlank()) return null
        val obj = runCatching { kotlinx.serialization.json.Json.parseToJsonElement(extraJson) as? kotlinx.serialization.json.JsonObject }.getOrNull() ?: return null
        val parts = listOf("transcript", "ocrText").mapNotNull { k ->
            (obj[k] as? kotlinx.serialization.json.JsonPrimitive)?.takeIf { it.isString }?.content?.trim()?.takeIf { it.isNotEmpty() }
        }
        return parts.joinToString("\n").ifEmpty { null }
    }

    private fun wrap(items: List<String>) = if (items.isEmpty()) "" else items.joinToString(",", ",", ",")

    suspend fun isEmptyNote(id: String): Boolean {
        val n = notes.get(id) ?: return true
        if (n.locked) return false
        val d = decodeContent(n)
        return d.blocks.all { it is TextBlock && it.text.isBlank() }
    }

    /** iOS discards notes that were left empty. Call when leaving the editor. */
    suspend fun discardIfEmpty(id: String): Boolean {
        if (!isEmptyNote(id)) return false
        deletePermanently(id); return true
    }

    suspend fun setPinned(id: String, pinned: Boolean) { notes.get(id)?.let { notes.update(it.copy(pinned = pinned, revision = it.revision + 1)) } }
    suspend fun setPaperStyle(id: String, style: PaperStyle) { notes.get(id)?.let { notes.update(it.copy(paperStyle = style.name, revision = it.revision + 1)) } }

    suspend fun moveNote(id: String, folderId: String) {
        val f = folders.get(folderId) ?: return
        if (f.smartFilterJson != null) return
        notes.get(id)?.let { notes.update(it.copy(folderId = folderId, revision = it.revision + 1)) }
    }

    /** Moves to Recently Deleted. */
    suspend fun deleteNote(id: String) { notes.get(id)?.let { notes.update(it.copy(deletedAt = now(), pinned = false, revision = it.revision + 1)) } }

    suspend fun restoreNote(id: String, folderId: String? = null) {
        val n = notes.get(id) ?: return
        val target = (folderId ?: n.folderId).let { fid -> folders.get(fid)?.takeIf { it.smartFilterJson == null }?.id } ?: SystemFolders.NOTES
        notes.update(n.copy(deletedAt = null, folderId = target, revision = n.revision + 1))
    }

    suspend fun deletePermanently(id: String) = db.withTransaction {
        for (l in listeners) runCatching { l.beforeDeletePermanently(id) }
        for (a in atts.forNote(id)) { attachmentFile(a).delete(); atts.deleteHard(a.id) }
        notes.deleteHard(id)
    }

    suspend fun purgeExpired() {
        for (id in notes.expired(now() - RECENTLY_DELETED_DAYS * 86_400_000L)) deletePermanently(id)
    }

    suspend fun duplicateNote(id: String): NoteEntity? {
        val n = notes.get(id) ?: return null
        if (n.locked) return null
        val src = decodeContent(n)
        val copy = createNote(n.folderId, NoteDocument(emptyList()))
        val blocks = src.blocks.map { b ->
            when (b) {
                is AttachmentBlock -> {
                    val a = atts.get(b.attachmentId)
                    if (a == null) b.copy(id = newId()) else {
                        val f = newAttachmentFile(a.fileName.substringAfterLast('.', ""))
                        withContext(Dispatchers.IO) { runCatching { attachmentFile(a).copyTo(f, overwrite = true) } }
                        val na = a.copy(id = newId(), noteId = copy.id, fileName = f.name, createdAt = now())
                        atts.upsert(na)
                        AttachmentBlock(attachmentId = na.id, large = b.large)
                    }
                }
                is TextBlock -> b.copy(id = newId())
                is company.kunj.orangenotes.core.model.TableBlock -> b.copy(id = newId())
                is company.kunj.orangenotes.core.model.DividerBlock -> b.copy(id = newId())
            }
        }
        saveDocument(copy.id, NoteDocument(blocks))
        return notes.get(copy.id)
    }

    // ---------- locking ----------

    /** Locks/unlocks a note, (de)crypting its content. Caller authenticates the user first. Notes with audio/video/file/scan attachments can be locked too (files are not encrypted). */
    suspend fun setLocked(id: String, locked: Boolean) = db.withTransaction {
        val n = notes.get(id) ?: return@withTransaction
        if (n.locked == locked) return@withTransaction
        val doc = decodeContent(n)
        notes.update(n.copy(locked = locked, revision = n.revision + 1))
        saveDocument(id, doc, touch = false)
    }

    // ---------- tags ----------

    /** Renames #old to #new in every unlocked note. */
    suspend fun renameTag(old: String, new: String) = rewriteTag(old) { "#" + new.trim().trimStart('#').replace(Regex("\\s+"), "-") }

    /** Removes the tag from every unlocked note (the word stays, without '#'), as iOS "Delete Tag" does. */
    suspend fun deleteTag(name: String) = rewriteTag(name) { name }

    private suspend fun rewriteTag(old: String, replacement: () -> String) {
        val target = "#$old"
        for (n in notes.all()) {
            if (n.locked || n.deletedAt != null || !n.tags.split(',').any { it.equals(old, true) }) continue
            val doc = decodeContent(n)
            val rep = replacement()
            val blocks = doc.blocks.map { b ->
                if (b !is TextBlock) b else {
                    var text = b.text; var spans = b.spans; var from = 0
                    while (true) {
                        val i = text.indexOf(target, from, ignoreCase = true)
                        if (i < 0) break
                        val end = i + target.length
                        val boundary = end >= text.length || !(text[end].isLetterOrDigit() || text[end] == '_' || text[end] == '-')
                        if (boundary) {
                            val delta = rep.length - target.length
                            text = text.substring(0, i) + rep + text.substring(end)
                            spans = spans.mapNotNull { s -> shift(s, end, delta) }
                            from = i + rep.length
                        } else from = end
                    }
                    b.copy(text = text, spans = spans)
                }
            }
            saveDocument(n.id, NoteDocument(blocks), touch = false)
        }
    }

    private fun shift(s: Span, at: Int, delta: Int): Span? {
        val ns = if (s.start >= at) s.start + delta else s.start
        val ne = if (s.end >= at) s.end + delta else s.end
        return if (ne > ns) s.copy(start = ns, end = ne) else null
    }

    // ---------- attachments ----------

    val attachmentsDir: File get() = File(context.filesDir, "attachments").apply { mkdirs() }
    fun attachmentFile(a: AttachmentEntity): File = File(attachmentsDir, a.fileName)
    fun newAttachmentFile(extension: String): File = File(attachmentsDir, newId() + if (extension.isBlank()) "" else ".${extension.trimStart('.')}")

    suspend fun getAttachment(id: String): AttachmentEntity? = atts.get(id)
    fun observeAttachment(id: String): Flow<AttachmentEntity?> = atts.observe(id)
    fun observeAttachmentsForNote(noteId: String): Flow<List<AttachmentEntity>> = atts.observeForNote(noteId)
    /** Attachments across all non-deleted, unlocked notes (for the attachments browser). */
    fun observeAllAttachments(): Flow<List<AttachmentEntity>> = atts.observeAllVisible()

    /** Registers (or updates) an attachment whose file already sits in [attachmentsDir]. The caller then inserts an AttachmentBlock. */
    suspend fun saveAttachment(a: AttachmentEntity) = atts.upsert(a)

    /** Copies [uri] into app storage and registers it. Returns null if it cannot be read. */
    suspend fun importAttachment(noteId: String, kind: AttachmentKind, uri: Uri, displayName: String = "", mimeType: String = ""): AttachmentEntity? =
        withContext(Dispatchers.IO) {
            runCatching {
                val mime = mimeType.ifBlank { context.contentResolver.getType(uri) ?: "" }
                val ext = displayName.substringAfterLast('.', "").ifBlank { android.webkit.MimeTypeMap.getSingleton().getExtensionFromMimeType(mime) ?: "" }
                val f = newAttachmentFile(ext)
                context.contentResolver.openInputStream(uri)!!.use { i -> f.outputStream().use { o -> i.copyTo(o) } }
                AttachmentEntity(newId(), noteId, kind, f.name, displayName, mime, f.length(), createdAt = now()).also { atts.upsert(it) }
            }.getOrNull()
        }

    suspend fun deleteAttachment(id: String) { atts.get(id)?.let { attachmentFile(it).delete(); atts.deleteHard(id) } }
}
