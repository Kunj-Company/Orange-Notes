package company.kunj.orangenotes.features.timeline

import company.kunj.orangenotes.core.data.AttachmentEntity
import company.kunj.orangenotes.core.data.AttachmentKind
import company.kunj.orangenotes.core.data.NoteSummary
import company.kunj.orangenotes.core.data.ReminderEntity
import company.kunj.orangenotes.core.data.ReminderState
import company.kunj.orangenotes.core.data.VersionReason
import company.kunj.orangenotes.core.data.VersionStamp
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId

/** Folder id of the Daily Notes system folder (owned by the capture feature). */
const val DAILY_NOTES_FOLDER_ID = "system-daily-notes"
const val LOCKED_TITLE = "Locked Note"

enum class TimelineFilter(val label: String) { ALL("All"), NOTES("Notes"), REMINDERS("Reminders"), ATTACHMENTS("Attachments") }

enum class EventKind { CREATED, DAILY_NOTE, EDITED, RESTORED, REMINDER_DUE, REMINDER_DONE, ATTACHMENTS }

data class TimelineEvent(
    val kind: EventKind,
    /** Representative time (latest one for collapsed rows). */
    val time: Long,
    val title: String,
    val noteId: String? = null,
    val reminderId: String? = null,
    val snippet: String = "",
    /** Edits collapsed into this row, or attachments added. */
    val count: Int = 1,
    val attachmentIds: List<String> = emptyList(),
    val attachmentKinds: List<AttachmentKind> = emptyList(),
    val locked: Boolean = false,
) {
    val key: String get() = "$kind:${noteId ?: reminderId}:$time"
}

data class TimelineDay(val date: LocalDate, val events: List<TimelineEvent>)

data class TimelineResult(
    /** Days inside the window, newest first. */
    val days: List<TimelineDay>,
    /** Every day with activity (all time, current filter): calendar dots. */
    val activeDays: Set<LocalDate>,
    /** Activity exists before the window start. */
    val hasEarlier: Boolean,
)

data class TimelineInput(
    val notes: List<NoteSummary> = emptyList(),
    val versions: List<VersionStamp> = emptyList(),
    val reminders: List<ReminderEntity> = emptyList(),
    val attachments: List<AttachmentEntity> = emptyList(),
)

/** Builds the Timeline from plain lists. Pure Kotlin. */
object TimelineAggregator {
    /** Edits this close to a note's creation count as the creation. */
    const val CREATION_GRACE_MS = 60_000L

    fun kindsFor(filter: TimelineFilter): Set<EventKind> = when (filter) {
        TimelineFilter.ALL -> EventKind.entries.toSet()
        TimelineFilter.NOTES -> setOf(EventKind.CREATED, EventKind.DAILY_NOTE, EventKind.EDITED, EventKind.RESTORED)
        TimelineFilter.REMINDERS -> setOf(EventKind.REMINDER_DUE, EventKind.REMINDER_DONE)
        TimelineFilter.ATTACHMENTS -> setOf(EventKind.ATTACHMENTS)
    }

    /**
     * @param windowStart only days on or after this date are returned in [TimelineResult.days] (null = everything).
     * @param now reminders due after the end of today are left out (they have not happened yet).
     */
    fun aggregate(input: TimelineInput, filter: TimelineFilter, now: Long, zone: ZoneId, windowStart: LocalDate? = null): TimelineResult {
        val kinds = kindsFor(filter)
        val events = ArrayList<TimelineEvent>()
        val byId = input.notes.associateBy { it.id }
        fun day(t: Long): LocalDate = Instant.ofEpochMilli(t).atZone(zone).toLocalDate()
        fun titleOf(n: NoteSummary) = if (n.locked) LOCKED_TITLE else n.title.ifBlank { "New Note" }

        if (EventKind.CREATED in kinds || EventKind.DAILY_NOTE in kinds) for (n in input.notes) {
            val daily = n.folderId == DAILY_NOTES_FOLDER_ID
            events += TimelineEvent(
                if (daily) EventKind.DAILY_NOTE else EventKind.CREATED, n.createdAt, titleOf(n), noteId = n.id,
                snippet = if (n.locked) "" else n.snippet, locked = n.locked,
            )
        }

        if (EventKind.EDITED in kinds || EventKind.RESTORED in kinds) {
            val versionsByNote = input.versions.groupBy { it.noteId }
            for (n in input.notes) {
                val vs = versionsByNote[n.id].orEmpty()
                if (EventKind.EDITED in kinds) {
                    val stamps = HashSet<Long>()
                    stamps += n.updatedAt
                    vs.forEach { stamps += it.noteUpdatedAt }
                    stamps.filter { it - n.createdAt > CREATION_GRACE_MS }
                        .groupBy { day(it) }
                        .forEach { (_, ts) -> events += TimelineEvent(EventKind.EDITED, ts.max(), titleOf(n), noteId = n.id, count = ts.size, locked = n.locked) }
                }
                if (EventKind.RESTORED in kinds) for (v in vs) if (v.reason == VersionReason.BEFORE_RESTORE) {
                    events += TimelineEvent(EventKind.RESTORED, v.createdAt, titleOf(n), noteId = n.id, locked = n.locked)
                }
            }
        }

        if (EventKind.REMINDER_DUE in kinds || EventKind.REMINDER_DONE in kinds) {
            val endOfToday = day(now).plusDays(1).atStartOfDay(zone).toInstant().toEpochMilli()
            for (r in input.reminders) {
                if (r.deleted) continue
                val note = r.noteId?.let(byId::get)
                val hidden = note?.locked == true
                val title = if (hidden) "Reminder in $LOCKED_TITLE" else r.title.ifBlank { "Reminder" }
                when (r.state) {
                    ReminderState.ACTIVE -> if (EventKind.REMINDER_DUE in kinds && r.dueAt != null && r.dueAt < endOfToday)
                        events += TimelineEvent(EventKind.REMINDER_DUE, r.dueAt, title, noteId = note?.id, reminderId = r.id, locked = hidden)
                    ReminderState.DONE -> if (EventKind.REMINDER_DONE in kinds)
                        events += TimelineEvent(EventKind.REMINDER_DONE, r.completedAt ?: r.updatedAt, title, noteId = note?.id, reminderId = r.id, locked = hidden)
                    else -> {}
                }
            }
        }

        if (EventKind.ATTACHMENTS in kinds) {
            input.attachments.asSequence()
                .filter { !it.deleted }
                .mapNotNull { a -> byId[a.noteId]?.takeIf { !it.locked }?.let { a to it } }
                .groupBy { (a, n) -> n.id to day(a.createdAt) }
                .forEach { (_, list) ->
                    val sorted = list.sortedByDescending { it.first.createdAt }
                    val n = sorted.first().second
                    events += TimelineEvent(
                        EventKind.ATTACHMENTS, sorted.first().first.createdAt, titleOf(n), noteId = n.id, count = sorted.size,
                        attachmentIds = sorted.map { it.first.id }, attachmentKinds = sorted.map { it.first.kind },
                    )
                }
        }

        val grouped = events.groupBy { day(it.time) }
        val active = grouped.keys
        val days = grouped.entries
            .filter { windowStart == null || !it.key.isBefore(windowStart) }
            .sortedByDescending { it.key }
            .map { (d, es) -> TimelineDay(d, es.sortedWith(compareByDescending<TimelineEvent> { it.time }.thenBy { it.kind.ordinal })) }
        val hasEarlier = windowStart != null && active.any { it.isBefore(windowStart) }
        return TimelineResult(days, active, hasEarlier)
    }

    /** "Created", "Edited 5 times", "3 Photos Added" ... the row's action line. */
    fun actionLabel(e: TimelineEvent): String = when (e.kind) {
        EventKind.CREATED -> "Created"
        EventKind.DAILY_NOTE -> "Daily Note"
        EventKind.EDITED -> if (e.count <= 1) "Edited" else "Edited ${e.count} times"
        EventKind.RESTORED -> "Restored an earlier version"
        EventKind.REMINDER_DUE -> "Reminder due"
        EventKind.REMINDER_DONE -> "Reminder completed"
        EventKind.ATTACHMENTS -> attachmentsLabel(e.attachmentKinds)
    }

    fun attachmentsLabel(kinds: List<AttachmentKind>): String {
        val n = kinds.size
        val distinct = kinds.distinct()
        val noun = if (distinct.size == 1) when (distinct.single()) {
            AttachmentKind.IMAGE -> if (n == 1) "Photo" else "Photos"
            AttachmentKind.VIDEO -> if (n == 1) "Video" else "Videos"
            AttachmentKind.AUDIO -> if (n == 1) "Recording" else "Recordings"
            AttachmentKind.SCAN -> if (n == 1) "Scan" else "Scans"
            AttachmentKind.DRAWING -> if (n == 1) "Drawing" else "Drawings"
            AttachmentKind.FILE -> if (n == 1) "File" else "Files"
        } else "Attachments"
        return if (n == 1) "$noun added" else "$n $noun added"
    }
}
