package company.kunj.orangenotes.features.reminders

import company.kunj.orangenotes.core.AppGraph
import company.kunj.orangenotes.core.data.NoteChangeListener
import company.kunj.orangenotes.core.data.NoteEntity
import company.kunj.orangenotes.core.data.ReminderEntity
import company.kunj.orangenotes.core.data.ReminderRepeat
import company.kunj.orangenotes.core.data.ReminderSource
import company.kunj.orangenotes.core.data.ReminderState
import company.kunj.orangenotes.core.data.RemindersDao
import company.kunj.orangenotes.core.model.ListKind
import company.kunj.orangenotes.core.model.NoteDocument
import company.kunj.orangenotes.core.model.TextBlock
import company.kunj.orangenotes.core.model.newId
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import java.time.Instant
import java.time.ZoneId
import java.time.ZonedDateTime
import java.util.concurrent.ConcurrentHashMap

/**
 * Data operations on reminders plus the note hooks: suggestion detection after saves and two-way sync between a
 * reminder and the checklist item it came from. Alarm scheduling goes through [ReminderAlarms].
 */
object ReminderStore {
    /** Overridable clock for tests. */
    var clock: () -> Long = { System.currentTimeMillis() }
    var zone: () -> ZoneId = { ZoneId.systemDefault() }
    /** Detection waits this long after the last save of a note (typing saves often). */
    var debounceMs = 1500L

    private val dao: RemindersDao get() = AppGraph.db.reminders()
    private fun now() = clock()
    private fun nowZ(): ZonedDateTime = Instant.ofEpochMilli(now()).atZone(zone())

    fun observeAll(): Flow<List<ReminderEntity>> = dao.observeAll()
    fun observeForNote(noteId: String): Flow<List<ReminderEntity>> = dao.observeForNote(noteId)

    fun observeDueCount(): Flow<Int> = dao.observeAll().map { list ->
        val t = now(); val z = zone()
        list.count { it.state == ReminderState.ACTIVE && ReminderRules.isDueToday(it, t, z) }
    }

    suspend fun get(id: String): ReminderEntity? = dao.get(id)

    // ------------------------------------------------------------------ edits

    suspend fun create(
        title: String, notes: String = "", noteId: String? = null, blockId: String? = null,
        dueAt: Long? = null, allDay: Boolean = false, repeat: ReminderRepeat = ReminderRepeat.NONE, flagged: Boolean = false,
    ): ReminderEntity {
        val t = now()
        val r = ReminderEntity(
            id = newId(), title = title.trim().ifEmpty { "New Reminder" }, notes = notes, noteId = noteId, blockId = blockId,
            dueAt = dueAt, allDay = allDay && dueAt != null, repeat = if (dueAt == null) ReminderRepeat.NONE else repeat,
            flagged = flagged, createdAt = t, updatedAt = t,
        )
        dao.upsert(r)
        ReminderAlarms.schedule(r)
        return r
    }

    /** Saves an edited reminder (detail sheet) and reschedules its alarm. */
    suspend fun save(r: ReminderEntity) {
        val cur = dao.get(r.id)
        val dateChanged = cur == null || cur.dueAt != r.dueAt || cur.allDay != r.allDay
        val fixed = r.copy(
            allDay = r.allDay && r.dueAt != null,
            repeat = if (r.dueAt == null) ReminderRepeat.NONE else r.repeat,
            snoozedUntil = if (dateChanged) null else r.snoozedUntil,
            updatedAt = now(),
        )
        dao.upsert(fixed)
        ReminderAlarms.schedule(fixed)
    }

    suspend fun setFlagged(id: String, flagged: Boolean) { dao.get(id)?.let { dao.upsert(it.copy(flagged = flagged, updatedAt = now())) } }

    /** Moves to the trash tombstone (kept for sync, never shown, never re-suggested). */
    suspend fun delete(id: String) {
        val r = dao.get(id) ?: return
        dao.upsert(r.copy(deleted = true, updatedAt = now()))
        ReminderAlarms.cancel(id)
    }

    suspend fun clearCompleted() { dao.all().filter { it.state == ReminderState.DONE }.forEach { delete(it.id) } }

    /** Accepts a suggestion found in a note. */
    suspend fun accept(id: String) {
        val r = dao.get(id) ?: return
        if (r.state != ReminderState.SUGGESTED) return
        val a = r.copy(state = ReminderState.ACTIVE, updatedAt = now())
        dao.upsert(a)
        ReminderAlarms.schedule(a)
    }

    suspend fun dismiss(id: String) {
        val r = dao.get(id) ?: return
        if (r.state != ReminderState.SUGGESTED) return
        dao.upsert(r.copy(state = ReminderState.DISMISSED, updatedAt = now()))
    }

    suspend fun snooze(id: String, until: Long) {
        val r = dao.get(id) ?: return
        if (r.state != ReminderState.ACTIVE) return
        val s = r.copy(snoozedUntil = until, updatedAt = now())
        dao.upsert(s)
        ReminderAlarms.schedule(s)
    }

    /**
     * Completes a reminder. A repeating one moves to its next occurrence (a completed copy is kept for the Completed
     * list); a one-off one is marked done and, when it came from a checklist item, ticks that item in the note.
     */
    suspend fun complete(id: String, syncChecklist: Boolean = true) {
        val r = dao.get(id) ?: return
        if (r.state != ReminderState.ACTIVE || r.deleted) return
        val t = now()
        ReminderAlarms.cancelNotification(id)
        val next = r.dueAt?.let { ReminderRules.nextOccurrence(it, r.allDay, r.repeat, t, zone()) }
        if (next != null) {
            dao.upsert(r.copy(id = newId(), repeat = ReminderRepeat.NONE, state = ReminderState.DONE, completedAt = t, detectionKey = null, blockId = null, snoozedUntil = null, createdAt = t, updatedAt = t))
            val moved = r.copy(dueAt = next, snoozedUntil = null, updatedAt = t)
            dao.upsert(moved)
            ReminderAlarms.schedule(moved)
        } else {
            dao.upsert(r.copy(state = ReminderState.DONE, completedAt = t, snoozedUntil = null, updatedAt = t))
            ReminderAlarms.cancel(id)
            if (syncChecklist) setChecklistItem(r, true)
        }
    }

    /** Un-completes (the check circle tapped again in the Completed list). */
    suspend fun reopen(id: String, syncChecklist: Boolean = true) {
        val r = dao.get(id) ?: return
        if (r.state != ReminderState.DONE) return
        val a = r.copy(state = ReminderState.ACTIVE, completedAt = null, updatedAt = now())
        dao.upsert(a)
        ReminderAlarms.schedule(a)
        if (syncChecklist) setChecklistItem(r, false)
    }

    private suspend fun setChecklistItem(r: ReminderEntity, checked: Boolean) {
        val noteId = r.noteId ?: return
        val blockId = r.blockId ?: return
        val repo = AppGraph.repo
        val n = repo.getNote(noteId) ?: return
        if (n.locked || n.deletedAt != null) return
        val doc = repo.getDocument(noteId)
        var changed = false
        val blocks = doc.blocks.map { b ->
            if (b is TextBlock && b.id == blockId && b.list == ListKind.CHECK && b.checked != checked) { changed = true; b.copy(checked = checked) } else b
        }
        if (changed) repo.saveDocument(noteId, doc.copy(blocks = blocks))
    }

    // ------------------------------------------------------------------ note hooks

    private val jobs = ConcurrentHashMap<String, Job>()
    private val transitions = ConcurrentHashMap<String, MutableList<Pair<String, Boolean>>>()

    val listener = object : NoteChangeListener {
        override suspend fun beforeSave(previous: NoteEntity, newDoc: NoteDocument) {
            if (previous.locked) return
            val old = NoteDocument.decode(previous.contentJson).blocks.filterIsInstance<TextBlock>().associateBy { it.id }
            val changes = newDoc.blocks.filterIsInstance<TextBlock>().mapNotNull { b ->
                val o = old[b.id] ?: return@mapNotNull null
                if (b.list == ListKind.CHECK && o.list == ListKind.CHECK && b.checked != o.checked) b.id to b.checked else null
            }
            if (changes.isNotEmpty()) transitions.getOrPut(previous.id) { mutableListOf() }.addAll(changes)
        }

        override suspend fun afterSave(noteId: String, doc: NoteDocument, locked: Boolean) {
            transitions.remove(noteId)?.let { runCatching { applyChecklistChanges(noteId, it) } }
            if (locked) return
            jobs.remove(noteId)?.cancel()
            jobs[noteId] = AppGraph.appScope.launch {
                val self = coroutineContext[Job]
                if (debounceMs > 0) delay(debounceMs)
                try { processNote(noteId, doc) } catch (e: kotlinx.coroutines.CancellationException) { throw e } catch (_: Throwable) {}
                if (self != null) jobs.remove(noteId, self)
            }
        }

        override suspend fun beforeDeletePermanently(noteId: String) {
            for (r in dao.forNote(noteId)) {
                if (r.state == ReminderState.SUGGESTED || r.state == ReminderState.DISMISSED) dao.deleteHard(r.id)
                else dao.upsert(r.copy(noteId = null, blockId = null, updatedAt = now()))
            }
        }
    }

    /** Waits for pending debounced detection jobs (tests). */
    suspend fun awaitIdle() {
        while (true) {
            jobs.entries.removeIf { it.value.isCompleted }
            val pending = jobs.values.toList()
            if (pending.isEmpty()) return
            pending.forEach { it.join() }
        }
    }

    internal suspend fun applyChecklistChanges(noteId: String, changes: List<Pair<String, Boolean>>) {
        val rs = dao.forNote(noteId).filter { !it.deleted }
        for ((blockId, checked) in changes) for (r in rs.filter { it.blockId == blockId }) {
            if (checked && r.state == ReminderState.ACTIVE) complete(r.id, syncChecklist = false)
            else if (!checked && r.state == ReminderState.DONE && r.repeat == ReminderRepeat.NONE) reopen(r.id, syncChecklist = false)
            else if (checked && r.state == ReminderState.SUGGESTED) dao.deleteHard(r.id)
        }
    }

    /** Reconciles the SUGGESTED reminders of a note with what [ReminderDetector] finds in [doc] now. */
    suspend fun processNote(noteId: String, doc: NoteDocument) {
        val n = AppGraph.repo.getNote(noteId) ?: return
        if (n.locked || n.deletedAt != null) return
        val enabled = AppGraph.settings.flow.first().detectRemindersInNotes
        val candidates = if (enabled) ReminderDetector.detect(noteId, doc, nowZ()) else emptyList()
        val existing = dao.forNote(noteId)
        val byBlock = candidates.associateBy { it.blockId }
        val handled = HashSet<String>()
        val t = now()

        fun suppressed(c: DetectedCandidate): Boolean = existing.any { r ->
            r.source == ReminderSource.DETECTED && r.state != ReminderState.SUGGESTED && r.blockId == c.blockId &&
                ReminderDetector.normalise(r.sourceText) == ReminderDetector.normalise(c.sourceText)
        }

        for (s in existing.filter { it.state == ReminderState.SUGGESTED && !it.deleted }) {
            val c = s.blockId?.let { byBlock[it] }
            if (c == null || s.blockId in handled) { dao.deleteHard(s.id); continue }
            handled += c.blockId
            if (c.key == s.detectionKey) continue
            val taken = dao.byDetectionKey(c.key)
            if (taken != null && taken.id != s.id || suppressed(c)) { dao.deleteHard(s.id); continue }
            dao.upsert(s.copy(title = c.title, sourceText = c.sourceText, detectionKey = c.key, dueAt = c.parsed?.dueAt, allDay = c.parsed?.allDay ?: false, repeat = c.parsed?.repeat ?: ReminderRepeat.NONE, updatedAt = t))
        }
        for (c in candidates) {
            if (c.blockId in handled) continue
            if (dao.byDetectionKey(c.key) != null || suppressed(c)) continue
            dao.upsert(
                ReminderEntity(
                    id = newId(), title = c.title, noteId = noteId, blockId = c.blockId,
                    dueAt = c.parsed?.dueAt, allDay = c.parsed?.allDay ?: false, repeat = c.parsed?.repeat ?: ReminderRepeat.NONE,
                    state = ReminderState.SUGGESTED, source = ReminderSource.DETECTED, sourceText = c.sourceText,
                    detectionKey = c.key, priority = (c.confidence * 100).toInt(), createdAt = t, updatedAt = t,
                )
            )
        }
    }
}
