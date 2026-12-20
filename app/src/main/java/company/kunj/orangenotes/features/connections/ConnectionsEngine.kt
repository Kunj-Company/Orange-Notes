package company.kunj.orangenotes.features.connections

import android.content.Context
import androidx.room.withTransaction
import company.kunj.orangenotes.core.AppGraph
import company.kunj.orangenotes.core.data.LinkKind
import company.kunj.orangenotes.core.data.NoteChangeListener
import company.kunj.orangenotes.core.data.NoteEntity
import company.kunj.orangenotes.core.data.NoteLinkEntity
import company.kunj.orangenotes.core.data.NotesRepository
import company.kunj.orangenotes.core.data.SystemFolders
import company.kunj.orangenotes.core.model.NoteDocument
import company.kunj.orangenotes.core.model.ParagraphStyle
import company.kunj.orangenotes.core.model.TextBlock
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.util.concurrent.ConcurrentHashMap

/**
 * Keeps `note_links` and the in-memory title / related-notes indexes in step with the notes. Everything runs on the
 * device, in plain Kotlin: no note text ever leaves the phone.
 */
internal object ConnectionsEngine : NoteChangeListener {
    private var repo: NotesRepository? = null
    private val links get() = AppGraph.db.links()

    val titles = TitleIndex()
    val related = RelatedIndex()

    private val mutex = Mutex()
    private val pending = ConcurrentHashMap<String, Job>()
    private val titleJobs = ConcurrentHashMap<String, Job>()
    private var loaded = CompletableDeferred<Unit>()
    private var installJob: Job? = null

    /** Bumped whenever edges or indexes change; the footer recomputes on it. */
    private val _version = MutableStateFlow(0L)
    val version: StateFlow<Long> = _version

    /** Delay before a saved note is re-indexed (the editor saves while typing). */
    @Volatile var debounceMs = 600L
    @Volatile var titleRescanDelayMs = 1500L

    private const val PREFS = "connections"
    private const val KEY_EDGES = "edgesVersion"
    private const val EDGES_VERSION = 1

    @Synchronized fun install() {
        val r = AppGraph.repo
        if (repo === r) return
        repo?.listeners?.remove(this)
        installJob?.cancel()
        pending.values.forEach { it.cancel() }; pending.clear()
        titleJobs.values.forEach { it.cancel() }; titleJobs.clear()
        titles.clear(); related.clear()
        loaded = CompletableDeferred()
        repo = r
        r.listeners += this
        installJob = AppGraph.appScope.launch { runCatching { backfill() }; loaded.complete(Unit) }
    }

    /** Detaches from the repository (tests simulate notes written before the feature existed). */
    @Synchronized internal fun uninstall() {
        repo?.listeners?.remove(this)
        installJob?.cancel()
        repo = null
    }

    /** Waits until the startup index build finished (tests, and edge computation that needs every title). */
    suspend fun awaitLoaded() = loaded.await()

    private fun bump() { _version.value = _version.value + 1 }

    // ------------------------------------------------------------------ listener

    override suspend fun afterSave(noteId: String, doc: NoteDocument, locked: Boolean) {
        schedule(noteId)
    }

    override suspend fun beforeDeletePermanently(noteId: String) {
        pending.remove(noteId)?.cancel()
        runCatching { links.deleteForNote(noteId) }
        titles.remove(noteId)
        related.remove(noteId)
        bump()
    }

    private fun schedule(noteId: String) {
        pending.remove(noteId)?.cancel()
        pending[noteId] = AppGraph.appScope.launch {
            delay(debounceMs)
            pending.remove(noteId)
            runCatching { reindex(noteId) }
        }
    }

    /** Re-indexes every note whose save is still waiting for its debounce (tests; before showing fresh data). */
    suspend fun flushPending() {
        val ids = pending.keys.toList()
        ids.forEach { pending.remove(it)?.cancel() }
        ids.forEach { runCatching { reindex(it) } }
        // Title changes found above rescan other notes in the background: wait for them too.
        titleJobs.values.toList().forEach { it.join() }
        if (pending.isNotEmpty()) flushPending()
    }

    // ------------------------------------------------------------------ indexing

    private suspend fun backfill() {
        val r = repo ?: return
        val ids = links.allNoteIds()
        // Pass 1: titles and related-notes vectors (in memory, every launch).
        for (id in ids) {
            val n = r.getNote(id) ?: continue
            titles.put(id, n.title)
            indexRelated(n)
        }
        // Pass 2: stored edges, once (or when the table was emptied, e.g. a fresh database).
        val prefs = AppGraph.appContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        if (prefs.getInt(KEY_EDGES, 0) != EDGES_VERSION || links.count() == 0) {
            for (id in ids) mutex.withLock { r.getNote(id)?.let { writeEdges(it) } }
            prefs.edit().putInt(KEY_EDGES, EDGES_VERSION).apply()
        }
        bump()
    }

    private fun indexRelated(n: NoteEntity) {
        if (n.locked || n.deletedAt != null) { related.remove(n.id); return }
        related.update(n.id, n.title, n.plainText, n.tags.split(',').filter { it.isNotEmpty() }, n.folderId)
    }

    private suspend fun writeEdges(n: NoteEntity) {
        if (n.locked) { links.deleteOutgoing(n.id); return }
        val doc = NoteDocument.decode(n.contentJson)
        val edges = LinkExtractor.edges(n.id, doc, titles)
        val existing = links.outgoing(n.id)
        val now = System.currentTimeMillis()
        val created = existing.associate { (it.targetId to it.kind) to it.createdAt }
        val rows = edges.map { (t, k) -> NoteLinkEntity(n.id, t, k, created[t to k] ?: now) }
        if (rows.toSet() == existing.toSet()) return
        AppGraph.db.withTransaction {
            links.deleteOutgoing(n.id)
            if (rows.isNotEmpty()) links.insertAll(rows)
        }
    }

    /** Rewrites one note's edges and index entries now. */
    suspend fun reindex(noteId: String) {
        val r = repo ?: return
        loaded.await()
        var oldKey: String? = null
        var newKey: String? = null
        mutex.withLock {
            val n = r.getNote(noteId)
            if (n == null) { titles.remove(noteId); related.remove(noteId); links.deleteForNote(noteId); return@withLock }
            oldKey = titles.keyOf(noteId)
            titles.put(noteId, n.title)
            newKey = titles.keyOf(noteId)
            writeEdges(n)
            indexRelated(n)
        }
        bump()
        if (oldKey != newKey) scheduleTitleRescan(noteId, oldKey, newKey)
    }

    /** A title changed: notes that mentioned the old title, or contain the new one, need their mention edges redone. */
    private fun scheduleTitleRescan(noteId: String, oldKey: String?, newKey: String?) {
        val job = AppGraph.appScope.launch(start = CoroutineStart.LAZY) {
            delay(titleRescanDelayMs)
            runCatching { rescanForTitle(noteId, newKey) }
        }
        titleJobs.put(noteId, job)?.cancel()
        job.invokeOnCompletion { titleJobs.remove(noteId, job) }
        job.start()
    }

    private suspend fun rescanForTitle(noteId: String, newKey: String?) {
        val r = repo ?: return
        val affected = LinkedHashSet<String>()
        links.incoming(noteId).filter { it.kind == LinkKind.MENTION }.forEach { affected += it.sourceId }
        if (newKey != null) affected += links.idsContaining(escapeLike(newKey), noteId)
        affected -= noteId
        for (id in affected) mutex.withLock { r.getNote(id)?.let { writeEdges(it) } }
        if (affected.isNotEmpty()) bump()
    }

    private fun escapeLike(s: String) = s.replace("\\", "\\\\").replace("%", "\\%").replace("_", "\\_")

    // ------------------------------------------------------------------ actions

    /** Turns the first plain mention of [targetId]'s title in [sourceId] into a real link. */
    suspend fun linkMention(sourceId: String, targetId: String): Boolean {
        val r = repo ?: return false
        val src = r.getNote(sourceId) ?: return false
        if (src.locked) return false
        val key = titles.keyOf(targetId) ?: return false
        val doc = r.getDocument(sourceId)
        val updated = MentionLinker.linkFirst(doc, key, targetId) ?: return false
        r.saveDocument(sourceId, updated, touch = false)
        pending.remove(sourceId)?.cancel()
        reindex(sourceId)
        return true
    }

    /** Id of an existing (not deleted) note titled [title], other than [excludeId]; else creates one in [folderId]. */
    suspend fun resolveOrCreate(title: String, folderId: String, excludeId: String?): String {
        val r = repo ?: AppGraph.repo
        findByTitle(title, excludeId)?.let { return it }
        val clean = title.trim().replace(Regex("\\s+"), " ")
        val folder = r.getFolder(folderId)?.takeIf { it.smartFilterJson == null }?.id ?: SystemFolders.NOTES
        val n = r.createNote(folder, NoteDocument(listOf(TextBlock(text = clean, style = ParagraphStyle.TITLE))))
        titles.put(n.id, n.title)
        return n.id
    }

    suspend fun findByTitle(title: String, excludeId: String?): String? {
        val r = repo ?: AppGraph.repo
        val candidates = titles.idsWithTitle(title).filter { it != excludeId }
        return candidates.mapNotNull { r.getNote(it) }.filter { it.deletedAt == null }.maxByOrNull { it.updatedAt }?.id
    }

    /** Undirected link adjacency (for "shared neighbours"), from the stored edges. */
    suspend fun adjacency(): Map<String, Set<String>> {
        val m = HashMap<String, MutableSet<String>>()
        for (e in links.all()) {
            if (e.sourceId == e.targetId) continue
            m.getOrPut(e.sourceId) { HashSet() } += e.targetId
            m.getOrPut(e.targetId) { HashSet() } += e.sourceId
        }
        return m
    }
}
